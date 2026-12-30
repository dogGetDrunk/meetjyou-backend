package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCapacityBelowJoinedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyRecruitmentClosedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.CompanionInfoService
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostService
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.post.dto.CompanionSpec
import com.dogGetDrunk.meetjyou.post.dto.PostListFilter
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostStatusRequest
import com.dogGetDrunk.meetjyou.preference.CompPreference
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.test.context.ActiveProfiles
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

// Services use real repositories inside TransactionTemplate to reproduce commit boundaries.
@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class PostPartySyncIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var plans: PlanRepository
    @Autowired private lateinit var companionPlanReader: CompanionPlanReader
    @Autowired private lateinit var companionPlanLinker: CompanionPlanLinker
    @Autowired private lateinit var companionPlans: CompanionPlanRepository
    @Autowired private lateinit var rooms: ChatRoomRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository
    @Autowired private lateinit var companionApplications: CompanionApplicationRepository
    @Autowired private lateinit var applicationInbox: ApplicationInboxRepository
    @Autowired private lateinit var compPreferences: CompPreferenceRepository
    @Autowired private lateinit var preferences: PreferenceRepository
    @Autowired private lateinit var manager: PlatformTransactionManager
    private val current = ThreadLocal<UUID>()
    private val provider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(manager) }
    private val companionService by lazy {
        CompanionService(parties, companionPlanReader, rooms, mockk(relaxed = true), mockk(relaxed = true),
            memberships, companionApplications, applicationInbox, users, mockk(relaxed = true),
            provider, PlaceTestDoubles.regionCatalog())
    }
    private val service by lazy {
        PostService(posts, users, compPreferences, preferences, companionService, companionPlanReader, memberships,
            mockk(relaxed = true), provider, rooms, mockk(relaxed = true), PlaceTestDoubles.regionCatalog())
    }
    private val companionInfoService by lazy {
        CompanionInfoService(
            parties, plans, companionPlanReader, companionPlanLinker, memberships, users, rooms, provider,
            mockk(relaxed = true), PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
        )
    }
    private data class Seed(val host: UUID, val applicant: UUID, val party: UUID, val post: UUID)
    private fun user(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        val user = User(
            email = "$tag@example.com", nickname = "h$tag", authProvider = AuthProvider.KAKAO, externalId = tag,
        )
        return users.save(user)
    }
    private fun seed(joined: Int = INITIAL_JOINED, capacity: Int = INITIAL_CAPACITY): Seed = tx.execute {
        val host = user()
        val applicant = user()
        val party = parties.save(Post(itinStart = START, itinFinish = FINISH, destination = LOCATION,
            joined = joined, capacity = capacity, title = "Party"))
        memberships.save(CompanionMember(party, host, CompanionRole.HOST))
        val post = party.also { it.publish(host, "Old title", "content", isInstant = false) }
        posts.save(post)
        Seed(host.uuid, applicant.uuid, party.legacyPartyUuid, post.uuid)
    } ?: error("seed failed")
    private data class LinkedSeed(
        val seed: Seed, val companionPlan: UUID, val preference: Long, val newName: String,
    )

    private fun linkedSeed(joined: Int, capacity: Int): LinkedSeed {
        val seed = seed(joined, capacity)
        return tx.execute {
            val post = posts.findVisibleByUuid(seed.post) ?: error("post missing")
            val host = post.author
            val source = plans.save(Plan("Old plan", START, FINISH, LOCATION, 0.0, 0.0, owner = host))
            val companionPlan = companionPlanLinker.copyInto(post, source)
            post.isPlanPublic = true
            val oldPreference = preferences.save(Preference(PreferenceType.GENDER, uniquePreferenceName()))
            val newName = uniquePreferenceName()
            preferences.save(Preference(PreferenceType.GENDER, newName))
            compPreferences.save(CompPreference(post, oldPreference))
            LinkedSeed(seed, companionPlan.uuid, oldPreference.id, newName)
        } ?: error("linked seed failed")
    }

    private fun changedPostRequest(linked: LinkedSeed): UpdatePostRequest {
        val companion = mockk<CompanionSpec>()
        every { companion.formalizeTypesToNames() } returns mapOf(PreferenceType.GENDER to listOf(linked.newName))
        return UpdatePostRequest("New title", "New content", true, companion, isPlanPublic = false)
    }

    private fun partyRequest(capacity: Int, plan: UUID? = null) = UpdatePartyInfoRequest(
        capacity = capacity, itinStart = NEW_START, itinFinish = NEW_FINISH, location = "Jeju", planUuid = plan,
    )

    private fun inspectPreserved(linked: LinkedSeed) = tx.executeWithoutResult {
        val post = posts.findVisibleByUuid(linked.seed.post) ?: error("post missing")
        val party = parties.findByLegacyPartyUuid(linked.seed.party) ?: error("party missing")
        companionPlans.findByPostLegacyPartyUuid(party.legacyPartyUuid)?.uuid shouldBe linked.companionPlan
        post.isPlanPublic shouldBe true
        compPreferences.findAllByPost(post).map { it.preference.id }.toSet() shouldBe setOf(linked.preference)
        post.content shouldBe "content"
        post.isInstant shouldBe false
        party.itinStart shouldBe START
        party.itinFinish shouldBe FINISH
        party.destination shouldBe LOCATION
    }

    private class FailingCompPreferences(delegate: CompPreferenceRepository) : CompPreferenceRepository by delegate {
        override fun <S : CompPreference> saveAll(entities: Iterable<S>): MutableList<S> =
            error(FORCED_FAILURE)
    }
    private fun runAs(uuid: UUID, action: () -> Unit): Result<Unit> = runCatching {
        current.set(uuid)
        try { tx.executeWithoutResult { action() } } finally { current.remove() }
    }

    private fun inspect(seed: Seed, capacity: Int, joined: Int, title: String) = tx.executeWithoutResult {
        val post = posts.findVisibleByUuid(seed.post) ?: error("post missing")
        val party = parties.findByLegacyPartyUuid(seed.party) ?: error("party missing")
        party.capacity shouldBe capacity
        party.joined shouldBe joined
        post.title shouldBe title
    }
    private fun editParty(seed: Seed, capacity: Int) =
        runAs(seed.host) { companionInfoService.updatePartyInfo(seed.party, partyRequest(capacity)) }
    private fun editPost(seed: Seed) = runAs(seed.host) {
        service.updatePost(seed.post, UpdatePostRequest("New title", "content", false, null))
    }
    private fun status(seed: Seed, value: PostStatus) = runAs(seed.host) {
        service.updatePostStatus(seed.post, UpdatePostStatusRequest(value))
    }
    private fun requestJoin(seed: Seed, note: String = "Jeju trip") =
        runAs(seed.applicant) { companionService.requestJoinParty(seed.party, note) }
    private fun approve(seed: Seed) =
        runAs(seed.host) { companionService.approveJoinRequest(seed.party, seed.applicant) }
    private fun memberStatus(seed: Seed) =
        memberships.findByPostLegacyPartyUuidAndUserUuid(seed.party, seed.applicant)?.memberStatus

    init {
        extensions(SpringExtension())
        beforeSpec { every { provider.uuid } answers { current.get() } }
        given("AT-003-3 파티 정보 수정이 정원과 일정의 원본일 때") {
            `when`("파티 정보를 바꾸거나 정원을 참여 인원과 같게 줄이면") {
                then("파티에 반영되고 경계값을 허용한다") {
                    val seed = seed(JOINED_BEFORE_APPROVAL, INITIAL_CAPACITY)
                    editParty(seed, INCREASED_CAPACITY).isSuccess shouldBe true
                    inspect(seed, INCREASED_CAPACITY, JOINED_BEFORE_APPROVAL, "Old title")
                    tx.executeWithoutResult {
                        val party = parties.findByLegacyPartyUuid(seed.party) ?: error("party missing")
                        party.itinStart shouldBe NEW_START
                        party.itinFinish shouldBe NEW_FINISH
                        party.destination shouldBe "Jeju"
                    }
                    editParty(seed, JOINED_BEFORE_APPROVAL).isSuccess shouldBe true
                    inspect(seed, JOINED_BEFORE_APPROVAL, JOINED_BEFORE_APPROVAL, "Old title")
                }
            }
        }
        given("AT-003-2 모집글만 수정할 때") {
            `when`("제목을 바꾸면") {
                then("파티의 정원, 일정, 목적지는 그대로다") {
                    val seed = seed(JOINED_BEFORE_APPROVAL, INITIAL_CAPACITY)
                    editPost(seed).isSuccess shouldBe true
                    inspect(seed, INITIAL_CAPACITY, JOINED_BEFORE_APPROVAL, "New title")
                    tx.executeWithoutResult {
                        val party = parties.findByLegacyPartyUuid(seed.party) ?: error("party missing")
                        party.itinStart shouldBe START
                        party.itinFinish shouldBe FINISH
                        party.destination shouldBe LOCATION
                    }
                }
            }
            `when`("계획서 없는 파티의 모집글에 계획서 공개를 켜 달라고 보내면") {
                then("공개 여부는 정할 계획서가 없으니 null로 남는다") {
                    val seed = seed(JOINED_BEFORE_APPROVAL, INITIAL_CAPACITY)
                    val request = UpdatePostRequest("New title", "content", false, null, isPlanPublic = true)
                    runAs(seed.host) { service.updatePost(seed.post, request) }.isSuccess shouldBe true
                    tx.executeWithoutResult {
                        val post = posts.findVisibleByUuid(seed.post) ?: error("post missing")
                        post.isPlanPublic shouldBe null
                    }
                }
            }
        }
        given("AT-003-3 파티 정보 수정으로 증원된 파티가 있을 때") {
            `when`("새 사용자가 신청하고 호스트가 승인하면") {
                then("신청과 승인이 성공하고 참여 인원이 증가한다") {
                    val seed = seed(INITIAL_CAPACITY)
                    editParty(seed, INCREASED_CAPACITY).isSuccess shouldBe true
                    requestJoin(seed).isSuccess shouldBe true
                    approve(seed).isSuccess shouldBe true
                    inspect(seed, INCREASED_CAPACITY, INITIAL_CAPACITY + 1, "Old title")
                    tx.executeWithoutResult {
                        memberStatus(seed) shouldBe MemberStatus.JOINED
                    }
                }
            }
        }
        given("AT-003-2 모집글 수정 중 선호도 저장이 실패할 때") {
            `when`("제목, 내용, 공개 여부, 동행 조건을 함께 바꾸면") {
                then("트랜잭션 전체가 롤백되고 파티와 계획서 연결도 그대로다") {
                    val linked = linkedSeed(JOINED_BEFORE_APPROVAL, INITIAL_CAPACITY)
                    val failingService = PostService(
                        posts, users, FailingCompPreferences(compPreferences), preferences, companionService,
                        companionPlanReader, memberships, mockk(relaxed = true), provider, rooms, mockk(relaxed = true),
                        PlaceTestDoubles.regionCatalog(),
                    )
                    val failure = runAs(linked.seed.host) {
                        failingService.updatePost(linked.seed.post, changedPostRequest(linked))
                    }
                    failure.exceptionOrNull()?.message shouldBe FORCED_FAILURE
                    inspect(linked.seed, INITIAL_CAPACITY, JOINED_BEFORE_APPROVAL, "Old title")
                    inspectPreserved(linked)
                }
            }
        }
        given("AT-003-3 참여 인원보다 작은 정원으로 파티를 수정하면") {
            `when`("없는 계획서를 함께 보내도") {
                then("계획서 조회 전에 정원 예외로 거부되고 파티와 모집글은 유지된다") {
                    val linked = linkedSeed(INITIAL_CAPACITY, INCREASED_CAPACITY)
                    val missingPlan = UUID.fromString("00000000-0000-0000-0000-000000000099")
                    val rejected = runAs(linked.seed.host) {
                        companionInfoService.updatePartyInfo(
                            linked.seed.party, partyRequest(JOINED_BEFORE_APPROVAL, missingPlan),
                        )
                    }
                    val failure = rejected.exceptionOrNull() as? PartyCapacityBelowJoinedException
                        ?: error("capacity exception missing")
                    val details = failure.message ?: error("capacity exception message missing")
                    details shouldContain "partyUuid=${linked.seed.party}"
                    details shouldContain "capacity=$JOINED_BEFORE_APPROVAL"
                    details shouldContain "joined=$INITIAL_CAPACITY"
                    inspect(linked.seed, INCREASED_CAPACITY, INITIAL_CAPACITY, "Old title")
                    inspectPreserved(linked)
                }
            }
        }
        given("AT-003-1 AT-003-2 모집 상태를 변경할 때") {
            `when`("완료와 재개를 각각 반복하면") {
                then("상태가 멱등이고 신규 신청은 완료 후 거부 재개 후 허용된다") {
                    val seed = seed()
                    repeat(2) { status(seed, PostStatus.RECRUITMENT_COMPLETED).isSuccess shouldBe true }
                    val closed = runAs(seed.applicant) { companionService.requestJoinParty(seed.party, "Closed") }
                    (closed.exceptionOrNull() is PartyRecruitmentClosedException) shouldBe true
                    tx.executeWithoutResult {
                        parties.findByLegacyPartyUuid(seed.party)?.status shouldBe PostStatus.RECRUITMENT_COMPLETED
                    }
                    repeat(2) { status(seed, PostStatus.RECRUITING).isSuccess shouldBe true }
                    requestJoin(seed, "Reopened").isSuccess shouldBe true
                    tx.executeWithoutResult {
                        posts.findVisibleByUuid(seed.post)?.status shouldBe PostStatus.RECRUITING
                        parties.findByLegacyPartyUuid(seed.party)?.status shouldBe PostStatus.RECRUITING
                        companionApplications.findFirstByPostLegacyPartyUuidAndApplicantUuidOrderByIdDesc(
                            seed.party, seed.applicant,
                        )
                            ?.status shouldBe ApplicationStatus.PENDING
                    }
                }
            }
        }
        given("AT-003-3 모집 완료 전 신청이 있을 때") {
            `when`("모집 완료 후 기존 신청을 승인하면") {
                then("승인이 성공하고 모집은 닫힌 상태로 유지된다") {
                    val seed = seed()
                    requestJoin(seed, "Pending").isSuccess shouldBe true
                    status(seed, PostStatus.RECRUITMENT_COMPLETED).isSuccess shouldBe true
                    approve(seed).isSuccess shouldBe true
                    tx.executeWithoutResult {
                        parties.findByLegacyPartyUuid(seed.party)?.joined shouldBe JOINED_BEFORE_APPROVAL
                        parties.findByLegacyPartyUuid(seed.party)?.status shouldBe PostStatus.RECRUITMENT_COMPLETED
                        memberStatus(seed) shouldBe MemberStatus.JOINED
                    }
                }
            }
            `when`("완료된 파티의 게시글 상태를 변경하면") {
                then("두 상태 요청 모두 거부된다") {
                    val seed = seed()
                    tx.executeWithoutResult { parties.findByLegacyPartyUuid(seed.party)?.complete() }
                    listOf(PostStatus.RECRUITING, PostStatus.RECRUITMENT_COMPLETED).forEach {
                        (status(seed, it).exceptionOrNull() is PartyCompletedException) shouldBe true
                    }
                    tx.executeWithoutResult {
                        parties.findByLegacyPartyUuid(seed.party)?.progressStatus shouldBe
                            CompanionProgressStatus.COMPLETED
                    }
                }
            }
        }

        given("상태와 시작일이 같은 모집글이 여러 개일 때") {
            `when`("라운지 목록을 상태로 정렬하면") {
                then("같은 상태의 글은 마지막 정렬과 같은 방향의 작성 순서로 나온다") {
                    val oldestFirst = List(3) { seed() }
                    // Other cases leave posts whose preferences no response can show.
                    val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
                    tx.executeWithoutResult {
                        oldestFirst.forEach { posts.findVisibleByUuid(it.post)?.title = tag }
                    }
                    val newestFirst = oldestFirst.reversed()
                    mapOf(
                        listOf(Sort.Order.desc("status")) to newestFirst,
                        listOf(Sort.Order.asc("status")) to oldestFirst,
                        listOf(Sort.Order.desc("progressStatus")) to newestFirst,
                        // The old party name runs the other way round on the post, and the tie-break with it.
                        listOf(Sort.Order.asc("party.recruitmentStatus")) to newestFirst,
                        listOf(Sort.Order.asc("status"), Sort.Order.desc("itinStart")) to newestFirst,
                    ).forEach { (orders, expected) ->
                        withClue(orders) {
                            val page = PageRequest.of(0, oldestFirst.size, Sort.by(orders))
                            var listed = emptyList<UUID>()
                            runAs(oldestFirst.first().host) {
                                listed = service.getAllPosts(page, PostListFilter(keyword = tag))
                                    .content.map { it.uuid }
                            }.getOrThrow()
                            listed shouldBe expected.map { it.post }
                        }
                    }
                }
            }
        }
    }
    companion object {
        private const val TAG_LENGTH = 8
        private const val INITIAL_JOINED = 1
        private const val JOINED_BEFORE_APPROVAL = 2
        private const val INITIAL_CAPACITY = 3
        private const val INCREASED_CAPACITY = 10
        private const val LOCATION = "Busan"
        private const val FORCED_FAILURE = "forced-comp-preference-failure"
        private val START = Instant.parse("2030-05-01T00:00:00Z")
        private val FINISH = Instant.parse("2030-05-03T00:00:00Z")
        private val NEW_START = Instant.parse("2030-06-01T00:00:00Z")
        private val NEW_FINISH = Instant.parse("2030-06-05T00:00:00Z")
    }
}

private const val PREFERENCE_NAME_LENGTH = 20

private fun uniquePreferenceName(): String = UUID.randomUUID().toString().take(PREFERENCE_NAME_LENGTH)
