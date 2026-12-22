package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.ConcurrentRequestConflictException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewCountRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewLogRepository
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.SqlPausePoint
import com.dogGetDrunk.meetjyou.support.assertWaitedOnLock
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserStatus
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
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

/**
 * A host approves the application of a user who is withdrawing at that moment. Both take the
 * application row before the membership (approve: party → application → membership insert; withdrawal:
 * its parties → own pending applications → own memberships), so whichever comes second waits on the
 * application row instead of the two deadlocking. Withdrawal then runs before `user.withdraw`, as in
 * `UserService.withdrawUser`, so the approve's foreign-key lock on the user row cannot close a cycle.
 * MySQL only: H2 neither gap-locks nor reports lock waits.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WithdrawalApproveRaceDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var partyRepository: PartyRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var companionPlanMarkerRepository: CompanionPlanMarkerRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var chatParticipantRepository: ChatParticipantRepository
    @Autowired private lateinit var companionMemberRepository: CompanionMemberRepository
    @Autowired private lateinit var companionApplicationRepository: CompanionApplicationRepository
    @Autowired private lateinit var applicationInboxRepository: ApplicationInboxRepository
    @Autowired private lateinit var compPreferenceRepository: CompPreferenceRepository
    @Autowired private lateinit var postViewCountRepository: PostViewCountRepository
    @Autowired private lateinit var postViewLogRepository: PostViewLogRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val currentUserUuid = ThreadLocal<UUID>()
    private val currentUserProvider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(transactionManager) }

    private val companionService by lazy {
        CompanionService(
            partyRepository, postRepository,
            CompanionPlanReader(companionPlanRepository, companionPlanMarkerRepository, PlaceTestDoubles.regionCatalog()),
            chatRoomRepository, mockk(relaxed = true), mockk(relaxed = true), companionMemberRepository,
            companionApplicationRepository, applicationInboxRepository, userRepository, mockk(relaxed = true),
            currentUserProvider, PlaceTestDoubles.regionCatalog(),
        )
    }

    private val companionExitService by lazy {
        val chat = ChatParticipantService(
            chatParticipantRepository, chatMessageRepository, chatRoomRepository, userRepository,
            companionMemberRepository, mockk(relaxed = true),
        )
        val deleter = CompanionBulkDeleter(
            chat, chatRoomRepository, compPreferenceRepository, postViewCountRepository, postViewLogRepository,
            postRepository, companionApplicationRepository, companionMemberRepository, companionPlanMarkerRepository,
            companionPlanRepository, partyRepository, mockk(relaxed = true),
        )
        val processor = CompanionExitProcessor(
            companionApplicationRepository, postRepository, chatRoomRepository, userRepository, deleter,
        )
        CompanionExitService(
            partyRepository, companionMemberRepository, companionApplicationRepository, processor,
            CompanionExitEvents(chat, mockk(relaxed = true), mockk(relaxed = true)), mockk(relaxed = true),
        )
    }

    private class Seed(val host: User, val applicant: User, val partyUuid: UUID)

    private fun seed(): Seed = tx.execute {
        val host = userRepository.save(buildUser())
        val applicant = userRepository.save(buildUser())
        val now = Instant.now()
        val party = partyRepository.save(
            Party(
                itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                destination = "Busan", joined = 1, capacity = CAPACITY, name = "Party",
            )
        )
        companionMemberRepository.save(CompanionMember(party, host, CompanionRole.HOST))
        companionApplicationRepository.save(CompanionApplication.submit(party, applicant, null))
        Seed(host, applicant, party.uuid)
    } ?: error("seed failed")

    private fun buildUser(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return User(email = "$tag@example.com", nickname = "u$tag", authProvider = AuthProvider.KAKAO, externalId = tag)
    }

    private fun approve(seed: Seed): () -> Unit = { companionService.approveJoinRequest(seed.partyUuid, seed.applicant.uuid) }

    // Same order as UserService.withdrawUser: leave every party first, then mark the account.
    private fun withdraw(seed: Seed): () -> Unit = {
        val user = userRepository.findById(seed.applicant.id).orElseThrow()
        companionExitService.exitAllParties(user)
        user.withdraw(Instant.now())
    }

    private fun runAs(user: User, block: () -> Unit): Result<Unit> = runCatching {
        currentUserUuid.set(user.uuid)
        try { tx.executeWithoutResult { block() } } finally { currentUserUuid.remove() }
    }

    private class Outcome(val first: Result<Unit>, val second: Result<Unit>)

    /** [first] runs and keeps its locks until [second] is seen waiting on a lock, then commits. */
    private fun race(firstUser: User, first: () -> Unit, secondUser: User, second: () -> Unit): Outcome {
        val executor = Executors.newFixedThreadPool(2)
        try {
            val held = holdOpen(firstUser, first, executor)
            val contender = executor.submit<Result<Unit>> { runAs(secondUser, second) }
            val waited = awaitLockWait()
            held.second.countDown()
            val secondResult = contender.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            assertWaitedOnLock(waited, secondResult)
            return Outcome(held.first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), secondResult)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun holdOpen(
        user: User,
        block: () -> Unit,
        executor: ExecutorService,
    ): Pair<Future<Result<Unit>>, CountDownLatch> {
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
        return result to release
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

    private fun membershipStatus(seed: Seed): MemberStatus? = tx.execute {
        companionMemberRepository.findByParty_UuidAndUser_Uuid(seed.partyUuid, seed.applicant.uuid)?.memberStatus
    }

    private fun applicationStatus(seed: Seed): ApplicationStatus? = tx.execute {
        companionApplicationRepository.findFirstByPartyUuidAndApplicantUuidOrderByIdDesc(seed.partyUuid, seed.applicant.uuid)
            ?.status
    }

    private fun joined(seed: Seed): Int? = tx.execute { partyRepository.findByUuid(seed.partyUuid)?.joined }

    private fun status(user: User): UserStatus? = tx.execute { userRepository.findById(user.id).orElseThrow().status }

    init {
        extensions(SpringExtension())

        beforeSpec {
            every { currentUserProvider.uuid } answers { currentUserUuid.get() }
        }

        given("파티장이 신청을 승인하며 잠금을 쥔 동안") {
            `when`("그 신청자가 회원 탈퇴하면") {
                then("탈퇴는 신청 행에서 기다렸다가 409로 롤백되고 승인된 멤버십이 남는다") {
                    val seed = seed()

                    val outcome = race(seed.host, approve(seed), seed.applicant, withdraw(seed))

                    outcome.first.exceptionOrNull().shouldBeNull()
                    outcome.second.exceptionOrNull().shouldBeInstanceOf<ConcurrentRequestConflictException>()
                    membershipStatus(seed) shouldBe MemberStatus.JOINED
                    applicationStatus(seed) shouldBe ApplicationStatus.ACCEPTED
                    joined(seed) shouldBe 2
                    status(seed.applicant) shouldBe UserStatus.NORMAL
                }
            }
        }

        given("신청자가 회원 탈퇴하며 잠금을 쥔 동안") {
            `when`("파티장이 그 신청을 승인하면") {
                then("승인은 신청 행에서 기다렸다가 신청 없음으로 끝나고 멤버십은 생기지 않는다") {
                    val seed = seed()

                    val outcome = race(seed.applicant, withdraw(seed), seed.host, approve(seed))

                    outcome.first.exceptionOrNull().shouldBeNull()
                    outcome.second.exceptionOrNull().shouldBeInstanceOf<PartyJoinRequestNotFoundException>()
                    membershipStatus(seed).shouldBeNull()
                    applicationStatus(seed).shouldBeNull()
                    joined(seed) shouldBe 1
                    status(seed.applicant) shouldBe UserStatus.DELETED
                }
            }
        }

        // The interleaving a membership-first withdrawal deadlocks on: the withdrawal stops right before
        // its application lock, the approve runs in between. Locking memberships first would leave a
        // gap lock that parks the approve's membership insert, and the withdrawal's application lock
        // would then close the cycle (one side rolled back as a deadlock victim).
        given("회원 탈퇴가 자기 신청 행을 잠그기 직전에 멈춘 동안") {
            `when`("파티장이 그 신청을 승인하고 탈퇴가 이어지면") {
                then("교착 없이 승인은 끝나고 탈퇴는 409로 롤백된다") {
                    val seed = seed()
                    val executor = Executors.newFixedThreadPool(2)
                    try {
                        val point = SqlPausePoint.Point(APPLICATION_LOCK_SQL_PREFIX)
                        val withdrawal = executor.submit<Result<Unit>> {
                            SqlPausePoint.arm(point)
                            try { runAs(seed.applicant, withdraw(seed)) } finally { SqlPausePoint.disarm() }
                        }
                        point.reached.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
                        val approval = executor.submit<Result<Unit>> { runAs(seed.host, approve(seed)) }
                        // Correct order: nothing of the withdrawal blocks the approve, so it commits here.
                        val approvalResult = runCatching { approval.get(APPROVE_GRACE_SECONDS, TimeUnit.SECONDS) }
                        point.release.countDown()

                        approvalResult.getOrNull()?.exceptionOrNull().shouldBeNull()
                        approvalResult.exceptionOrNull().shouldBeNull()
                        withdrawal.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).exceptionOrNull()
                            .shouldBeInstanceOf<ConcurrentRequestConflictException>()
                        membershipStatus(seed) shouldBe MemberStatus.JOINED
                        joined(seed) shouldBe 2
                        status(seed.applicant) shouldBe UserStatus.NORMAL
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
            registry.add("spring.jpa.properties.hibernate.session_factory.statement_inspector") {
                SqlPausePoint::class.java.name
            }
        }

        private const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"
        private const val POOL_SIZE = 5
        private const val TAG_LENGTH = 8
        private const val CAPACITY = 4
        private const val TRIP_DAYS = 3L
        private const val TIMEOUT_SECONDS = 30L
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 10_000L
        private const val POLL_INTERVAL_MILLIS = 50L
        private const val APPROVE_GRACE_SECONDS = 5L

        // Hibernate's alias for CompanionApplication: the withdrawal's first statement on that table is its lock.
        private const val APPLICATION_LOCK_SQL_PREFIX = "select pa1_0."
    }
}
