package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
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
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Join requests read the applicant's latest application without a row lock. The post lock is the
 * request's first read, so a same-pair duplicate waits on it and then sees the PENDING row the first
 * one committed (one PENDING, no unique index needed). And because nothing locks an empty match on the
 * applicant index, one user's first applications to two parties never wait on each other: a
 * `FOR UPDATE` there would gap-lock and deadlock the two inserts. MySQL only: H2 is READ COMMITTED
 * and takes no gap locks.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JoinRequestRaceDockerTest : BehaviorSpec() {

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
            mockk(relaxed = true), mockk(relaxed = true), companionMemberRepository, companionApplications, applicationInbox,
            userRepository, mockk(relaxed = true),
            currentUserProvider, PlaceTestDoubles.regionCatalog(),
        )
    }

    private fun newUser(): User = tx.execute {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        userRepository.save(
            User(email = "$tag@example.com", nickname = "u$tag", authProvider = AuthProvider.KAKAO, externalId = tag),
        )
    } ?: error("user not saved")

    private fun hostedParty(): UUID = tx.execute {
        val now = Instant.now()
        val host = newUser()
        val post = postRepository.save(
            Post(
                itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                destination = LOCATION, joined = 1, capacity = CAPACITY, title = "Party",
            ).also { it.author = host }
        )
        companionMemberRepository.save(CompanionMember(post, host, CompanionRole.HOST))
        post.legacyPartyUuid
    } ?: error("party not saved")

    private fun request(partyUuid: UUID): () -> Unit = { companionService.requestJoinParty(partyUuid, "hi") }

    private fun runAs(user: User, block: () -> Unit): Result<Unit> = runCatching {
        currentUserUuid.set(user.uuid)
        try { tx.executeWithoutResult { block() } } finally { currentUserUuid.remove() }
    }

    private class Held(val result: Future<Result<Unit>>, private val release: CountDownLatch) {
        fun release() = release.countDown()
    }

    /** Runs [block] and keeps its transaction open, locks held, until [Held.release]. */
    private fun holdOpen(user: User, block: () -> Unit, executor: java.util.concurrent.ExecutorService): Held {
        val done = CountDownLatch(1)
        val release = CountDownLatch(1)
        val result = executor.submit<Result<Unit>> {
            runAs(user) {
                block()
                done.countDown()
                check(release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "release timed out" }
            }
        }
        done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
        return Held(result, release)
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

    private fun statuses(partyUuid: UUID, user: User): List<ApplicationStatus> = tx.execute {
        companionApplications.findAll()
            .filter { it.post.legacyPartyUuid == partyUuid && it.applicant.id == user.id }
            .map { it.status }
    } ?: emptyList()

    init {
        extensions(SpringExtension())

        beforeSpec {
            every { currentUserProvider.uuid } answers { currentUserUuid.get() }
        }

        given("같은 사람의 같은 파티 가입 신청이 거의 동시에 두 번 들어올 때") {
            `when`("첫 신청이 파티 잠금을 쥔 채 신청 행을 넣은 동안 두 번째가 들어오면") {
                then("두 번째는 잠금을 기다린 뒤 첫 신청을 그대로 돌려주고 대기 신청은 하나다") {
                    val partyUuid = hostedParty()
                    val applicant = newUser()
                    val executor = Executors.newFixedThreadPool(2)
                    try {
                        val first = holdOpen(applicant, request(partyUuid), executor)
                        val second = executor.submit<Result<Unit>> { runAs(applicant, request(partyUuid)) }
                        val waited = awaitLockWait()
                        first.release()

                        val secondResult = second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        assertWaitedOnLock(waited, secondResult)
                        first.result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).exceptionOrNull().shouldBeNull()
                        secondResult.exceptionOrNull().shouldBeNull()
                        statuses(partyUuid, applicant) shouldBe listOf(ApplicationStatus.PENDING)
                    } finally {
                        executor.shutdownNow()
                    }
                }
            }
        }

        given("한 사람이 처음 신청하는 두 파티에 거의 동시에 신청할 때") {
            `when`("첫 신청이 열린 채로 두 번째 파티에 신청하면") {
                then("두 번째는 기다리지 않고 끝나며 두 파티 모두 대기 신청이 하나씩 생긴다") {
                    val firstParty = hostedParty()
                    val secondParty = hostedParty()
                    val applicant = newUser()
                    val executor = Executors.newFixedThreadPool(2)
                    try {
                        val first = holdOpen(applicant, request(firstParty), executor)
                        val second = executor.submit<Result<Unit>> { runAs(applicant, request(secondParty)) }

                        // A gap lock on the applicant index would park this insert behind the open one.
                        val secondResult = second.get(NO_WAIT_SECONDS, TimeUnit.SECONDS)
                        mysql.countLockWaits() shouldBe 0
                        first.release()

                        secondResult.exceptionOrNull().shouldBeNull()
                        first.result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).exceptionOrNull().shouldBeNull()
                        statuses(firstParty, applicant) shouldBe listOf(ApplicationStatus.PENDING)
                        statuses(secondParty, applicant) shouldBe listOf(ApplicationStatus.PENDING)
                    } finally {
                        executor.shutdownNow()
                    }
                }
            }
        }

        given("서로 다른 두 사람이 각자 처음 신청하는 다른 파티에 거의 동시에 신청할 때") {
            `when`("첫 신청이 열린 채로 두 번째 사람이 신청하면") {
                then("두 번째는 기다리지 않고 끝나며 각 파티에 대기 신청이 하나씩 생긴다") {
                    val firstParty = hostedParty()
                    val secondParty = hostedParty()
                    // Consecutive ids: no application rows lie between them on the applicant index.
                    val firstApplicant = newUser()
                    val secondApplicant = newUser()
                    val executor = Executors.newFixedThreadPool(2)
                    try {
                        val first = holdOpen(firstApplicant, request(firstParty), executor)
                        val second = executor.submit<Result<Unit>> { runAs(secondApplicant, request(secondParty)) }

                        val secondResult = second.get(NO_WAIT_SECONDS, TimeUnit.SECONDS)
                        mysql.countLockWaits() shouldBe 0
                        first.release()

                        secondResult.exceptionOrNull().shouldBeNull()
                        first.result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).exceptionOrNull().shouldBeNull()
                        statuses(firstParty, firstApplicant) shouldBe listOf(ApplicationStatus.PENDING)
                        statuses(secondParty, secondApplicant) shouldBe listOf(ApplicationStatus.PENDING)
                    } finally {
                        executor.shutdownNow()
                    }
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
        private const val NO_WAIT_SECONDS = 10L
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 10_000L
        private const val POLL_INTERVAL_MILLIS = 50L
    }
}
