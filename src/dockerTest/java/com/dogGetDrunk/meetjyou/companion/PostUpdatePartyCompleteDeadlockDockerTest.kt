package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostService
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.post.view.PostViewCountRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewLogRepository
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.assertWaitedOnLock
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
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
 * Completion and every other party-aggregate write (edit, post delete) serialize on the post row:
 * the write that comes second waits and then sees the committed completion, so a completed party
 * is never edited and its post is never deleted.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PostUpdatePartyCompleteDeadlockDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var planRepository: PlanRepository
    @Autowired private lateinit var markerRepository: MarkerRepository
    @Autowired private lateinit var placeRepository: PlaceRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var companionPlanMarkerRepository: CompanionPlanMarkerRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var companionMemberRepository: CompanionMemberRepository
    @Autowired private lateinit var companionApplications: CompanionApplicationRepository
    @Autowired private lateinit var applicationInbox: ApplicationInboxRepository
    @Autowired private lateinit var compPreferenceRepository: CompPreferenceRepository
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var chatParticipantRepository: ChatParticipantRepository
    @Autowired private lateinit var postViewCountRepository: PostViewCountRepository
    @Autowired private lateinit var postViewLogRepository: PostViewLogRepository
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
            mockk(relaxed = true), currentUserProvider, PlaceTestDoubles.regionCatalog(),
        )
    }

    private val postService by lazy {
        PostService(
            postRepository, userRepository, compPreferenceRepository, preferenceRepository, companionService,
            companionPlanReader, companionMemberRepository, mockk(relaxed = true), currentUserProvider,
            chatRoomRepository, mockk(relaxed = true), PlaceTestDoubles.regionCatalog(),
        )
    }

    private val companionExitService by lazy {
        val chat = ChatParticipantService(
            chatParticipantRepository, chatMessageRepository, chatRoomRepository, userRepository,
            companionMemberRepository, mockk(relaxed = true),
        )
        val deleter = CompanionBulkDeleter(
            chat, chatRoomRepository, compPreferenceRepository, postViewCountRepository, postViewLogRepository,
            postRepository, companionApplications, companionMemberRepository, companionPlanMarkerRepository,
            companionPlanRepository, mockk(relaxed = true),
        )
        val processor = CompanionExitProcessor(companionApplications, chatRoomRepository, userRepository, deleter)
        CompanionExitService(
            postRepository, companionMemberRepository, companionApplications, processor,
            CompanionExitEvents(chat, mockk(relaxed = true), mockk(relaxed = true)), currentUserProvider,
        )
    }

    private val companionInfoService by lazy {
        CompanionInfoService(
            postRepository, planRepository, companionPlanReader,
            CompanionPlanLinker(markerRepository, placeRepository, companionPlanRepository, companionPlanMarkerRepository),
            companionMemberRepository, userRepository, chatRoomRepository, currentUserProvider, mockk(relaxed = true),
            PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
        )
    }

    // companionPlan = the party's own plan; newPlan = a personal plan of the host the edit switches to.
    private class Seed(val host: User, val partyUuid: UUID, val postUuid: UUID, val companionPlan: UUID, val newPlan: UUID)

    private fun seed(): Seed = tx.execute {
        val host = userRepository.save(buildUser())
        val newPlan = planRepository.save(buildPlan(host))
        val party = postRepository.save(buildParty(host))
        val companionPlan = companionPlanRepository.save(CompanionPlan("Plan", LOCATION, 0.0, 0.0, post = party))
        companionMemberRepository.save(CompanionMember(party, host, CompanionRole.HOST))
        chatRoomRepository.save(ChatRoom(post = party))
        val post = buildPost(party, host)
        post.isPlanPublic = true
        postRepository.save(post)
        Seed(host, party.legacyPartyUuid, post.uuid, companionPlan.uuid, newPlan.uuid)
    } ?: error("seed failed")

    private fun buildUser(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return User(email = "$tag@example.com", nickname = "h$tag", authProvider = AuthProvider.KAKAO, externalId = tag)
    }

    private fun buildPlan(owner: User): Plan {
        val now = Instant.now()
        return Plan(
            title = "Plan", itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
            destination = LOCATION, centerLat = 0.0, centerLng = 0.0, owner = owner,
        )
    }

    private fun buildParty(host: User): Post {
        val now = Instant.now()
        return Post(
            itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
            destination = LOCATION, joined = 1, capacity = CAPACITY, title = "Party",
        ).also { it.author = host }
    }

    private fun buildPost(party: Post, host: User) = party.also { it.publish(host, "Old title", "content", isInstant = false) }

    private enum class Writer(val label: String) {
        POST_EDIT("모집글 수정"),
        PARTY_INFO_EDIT("파티 정보 수정(계획서 교체 포함)"),
        POST_DELETE("모집글 삭제"),
    }

    // The writers a completion can race: the post edit (title only), the party info edit (capacity,
    // itinerary, destination and a plan switch) and the post delete.
    private fun writerOf(seed: Seed, writer: Writer): () -> Unit = when (writer) {
        Writer.POST_EDIT -> {
            val request = UpdatePostRequest(title = "New title", content = "content", isInstant = false, companionSpec = null)
            ({ postService.updatePost(seed.postUuid, request) })
        }
        Writer.PARTY_INFO_EDIT -> partyInfoEdit(seed)
        Writer.POST_DELETE -> ({ companionExitService.deleteCompanion(seed.partyUuid) })
    }

    private fun partyInfoEdit(seed: Seed): () -> Unit {
        val party = postRepository.findByLegacyPartyUuid(seed.partyUuid) ?: error("party missing")
        val request = UpdatePartyInfoRequest(
            capacity = NEW_CAPACITY,
            itinStart = party.itinStart.plus(EDIT_OFFSET_DAYS, ChronoUnit.DAYS),
            itinFinish = party.itinFinish.plus(EDIT_OFFSET_DAYS, ChronoUnit.DAYS),
            location = "Jeju", planUuid = seed.newPlan,
        )
        return { companionInfoService.updatePartyInfo(seed.partyUuid, request) }
    }

    private fun complete(seed: Seed): () -> Unit = { companionService.completeParty(seed.partyUuid) }

    private class Outcome(val holder: Result<Unit>, val contender: Result<Unit>, val contenderWaitedOnLock: Boolean)

    /** [holder] runs and keeps its locks until [contender] is seen waiting on a lock, then commits. */
    private fun race(seed: Seed, holder: () -> Unit, contender: () -> Unit): Outcome {
        val locked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val holderResult = executor.submit<Result<Unit>> {
                runAs(seed.host) {
                    holder()
                    locked.countDown()
                    check(release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "holder release timed out" }
                }
            }
            locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
            val contenderResult = executor.submit<Result<Unit>> { runAs(seed.host, contender) }
            val waited = awaitLockWait()
            release.countDown()
            return Outcome(
                holderResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                contenderResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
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

    // performance_schema needs more than the app user's privileges. data_lock_waits, not
    // innodb_trx.trx_state: the latter is a cached view and was seen reporting RUNNING for a
    // whole 10s wait while data_lock_waits already listed it.
    private fun awaitLockWait(): Boolean {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            if (mysql.countLockWaits() == 1) return true
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
        return false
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
        private const val NEW_CAPACITY = 6
        private const val TRIP_DAYS = 3L
        private const val EDIT_OFFSET_DAYS = 30L
        private const val LOCATION = "Busan"
        private const val TIMEOUT_SECONDS = 30L
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 10_000L
        private const val POLL_INTERVAL_MILLIS = 50L
    }

    init {
        extensions(SpringExtension())

        beforeSpec {
            every { currentUserProvider.uuid } answers { currentUserUuid.get() }
            every { currentUserProvider.user } answers {
                userRepository.findByUuid(currentUserUuid.get()) ?: error("user missing")
            }
        }

        given("완료 트랜잭션이 파티 락을 보유한 경우") {
            Writer.entries.forEach { writer ->
                `when`("AT-004-1 AT-003-8 AT-001 AT-002 ${writer.label} 이 대기하면") {
                    then("완료 후 그 쓰기는 거부되고 기존 데이터가 유지된다") {
                        val seed = seed()
                        val original = tx.execute {
                            val party = postRepository.findByLegacyPartyUuid(seed.partyUuid) ?: error("party missing")
                            party.itinStart to party.itinFinish
                        } ?: error("snapshot missing")
                        val outcome = race(seed, complete(seed), writerOf(seed, writer))
                        assertWaitedOnLock(outcome.contenderWaitedOnLock, outcome.contender)
                        outcome.holder.exceptionOrNull().shouldBeNull()
                        outcome.contender.exceptionOrNull().shouldBeInstanceOf<PartyCompletedException>()
                        tx.executeWithoutResult {
                            val post = postRepository.findVisibleByUuid(seed.postUuid) ?: error("post missing")
                            val party = postRepository.findByLegacyPartyUuid(seed.partyUuid) ?: error("party missing")
                            party.progressStatus shouldBe CompanionProgressStatus.COMPLETED
                            post.status shouldBe PostStatus.RECRUITMENT_COMPLETED
                            post.title shouldBe "Old title"
                            party.capacity shouldBe CAPACITY
                            party.destination shouldBe LOCATION
                            party.itinStart shouldBe original.first
                            party.itinFinish shouldBe original.second
                            companionPlanRepository.findByPostLegacyPartyUuid(seed.partyUuid)?.uuid shouldBe seed.companionPlan
                            post.isPlanPublic shouldBe true
                            chatRoomRepository.findByPostLegacyPartyUuid(seed.partyUuid).shouldNotBeNull()
                            companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(seed.partyUuid, seed.host.uuid)
                                ?.memberStatus shouldBe MemberStatus.JOINED
                        }
                    }
                }
            }
        }
    }
}
