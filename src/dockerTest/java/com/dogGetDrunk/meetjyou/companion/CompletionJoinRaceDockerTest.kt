package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.assertWaitedOnLock
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * AT-005: a join request and a party completion that overlap never leave a PENDING row on a
 * completed party (G11). Both take the post row lock, so whichever comes second waits and then
 * sees the other's committed result: a late request is refused as completed, a late completion rejects
 * the request that got in first. MySQL only: H2 is READ COMMITTED and shows no lock wait.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CompletionJoinRaceDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var companionPlanMarkerRepository: CompanionPlanMarkerRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var companionMemberRepository: CompanionMemberRepository
    @Autowired private lateinit var companionApplications: CompanionApplicationRepository
    @Autowired private lateinit var applicationInbox: ApplicationInboxRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val currentUserUuid = ThreadLocal<UUID>()
    private val currentUserProvider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(transactionManager) }

    private val companionPlanReader by lazy {
        CompanionPlanReader(companionPlanRepository, companionPlanMarkerRepository, PlaceTestDoubles.regionCatalog())
    }
    private val companionService by lazy {
        CompanionService(
            postRepository, companionPlanReader, chatRoomRepository,
            mockk(relaxed = true), mockk(relaxed = true), companionMemberRepository, companionApplications, applicationInbox, userRepository,
            mockk(relaxed = true),
            currentUserProvider, PlaceTestDoubles.regionCatalog(),
        )
    }

    private class Seed(val host: User, val applicant: User, val partyUuid: UUID)

    private class Outcome(val first: Result<Unit>, val second: Result<Unit>, val secondWaitedOnLock: Boolean)

    private fun seed(): Seed = tx.execute {
        val host = userRepository.save(buildUser())
        val applicant = userRepository.save(buildUser())
        val now = Instant.now()
        val post = postRepository.save(
            Post(
                itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                destination = LOCATION, joined = 1, capacity = CAPACITY, title = "Party",
            ).also { it.author = host }
        )
        companionMemberRepository.save(CompanionMember(post, host, CompanionRole.HOST))
        Seed(host, applicant, post.legacyPartyUuid)
    } ?: error("seed failed")

    private fun buildUser(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return User(email = "$tag@example.com", nickname = "u$tag", authProvider = AuthProvider.KAKAO, externalId = tag)
    }

    private fun complete(seed: Seed): () -> Unit = { companionService.completeParty(seed.partyUuid) }

    private fun join(seed: Seed): () -> Unit = { companionService.requestJoinParty(seed.partyUuid, "hi") }

    /** [first] runs and holds its locks until [second] is seen waiting on a lock, then commits. */
    private fun race(firstUser: User, first: () -> Unit, secondUser: User, second: () -> Unit): Outcome {
        val locked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val firstResult = executor.submit<Result<Unit>> {
                runAs(firstUser) {
                    first()
                    locked.countDown()
                    check(release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "first release timed out" }
                }
            }
            locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
            val secondResult = executor.submit<Result<Unit>> { runAs(secondUser, second) }
            val waited = awaitLockWait()
            release.countDown()
            return Outcome(
                firstResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                secondResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                waited,
            )
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    private fun runAs(user: User, block: () -> Unit): Result<Unit> = runCatching {
        currentUserUuid.set(user.uuid)
        tx.executeWithoutResult { block() }
    }

    // data_lock_waits, not innodb_trx.trx_state: the latter is a cached view (see CLAUDE.md).
    private fun awaitLockWait(): Boolean {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            if (mysql.countLockWaits() == 1) return true
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
        return false
    }

    private fun applicationStatus(seed: Seed): ApplicationStatus? =
        companionApplications.findFirstByPostLegacyPartyUuidAndApplicantUuidOrderByIdDesc(seed.partyUuid, seed.applicant.uuid)
            ?.status

    private fun pendingCount(seed: Seed): Int =
        companionApplications.findAllWithApplicantByPartyUuidAndStatus(seed.partyUuid, ApplicationStatus.PENDING).size

    init {
        extensions(SpringExtension())

        beforeSpec {
            every { currentUserProvider.uuid } answers { currentUserUuid.get() }
        }

        given("완료 트랜잭션이 파티 잠금을 쥔 동안") {
            `when`("가입 신청이 들어오면") {
                then("신청은 잠금을 기다린 뒤 종료된 파티로 거절되고 대기 행이 남지 않는다") {
                    val seed = seed()

                    val outcome = race(seed.host, complete(seed), seed.applicant, join(seed))

                    assertWaitedOnLock(outcome.secondWaitedOnLock, outcome.second)
                    outcome.first.exceptionOrNull().shouldBeNull()
                    outcome.second.exceptionOrNull().shouldBeInstanceOf<PartyCompletedException>()
                    applicationStatus(seed).shouldBeNull()
                    pendingCount(seed) shouldBe 0
                }
            }
        }

        given("가입 신청 트랜잭션이 파티 잠금을 쥔 동안") {
            `when`("파티장이 완료하면") {
                then("완료는 잠금을 기다린 뒤 그 신청을 거절하고 대기 행이 남지 않는다") {
                    val seed = seed()

                    val outcome = race(seed.applicant, join(seed), seed.host, complete(seed))

                    assertWaitedOnLock(outcome.secondWaitedOnLock, outcome.second)
                    outcome.first.exceptionOrNull().shouldBeNull()
                    outcome.second.exceptionOrNull().shouldBeNull()
                    applicationStatus(seed) shouldBe ApplicationStatus.REJECTED
                    pendingCount(seed) shouldBe 0
                    tx.execute { postRepository.findByLegacyPartyUuid(seed.partyUuid)?.progressStatus } shouldBe
                        CompanionProgressStatus.COMPLETED
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newDatabase()

        @JvmStatic
        @DynamicPropertySource
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.datasource.hikari.minimum-idle") { POOL_SIZE }
        }

        private const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"
        private const val POOL_SIZE = 5
        private const val TAG_LENGTH = 8
        private const val CAPACITY = 4
        private const val TRIP_DAYS = 3L
        private const val LOCATION = "Busan"
        private const val TIMEOUT_SECONDS = 30L
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 10_000L
        private const val POLL_INTERVAL_MILLIS = 50L
    }
}
