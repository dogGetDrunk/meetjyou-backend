package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.auth.CustomUserPrincipal
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.party.PartyService
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.support.PlanFixtures
import com.dogGetDrunk.meetjyou.post.view.PostViewService
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Post responses embed a public plan: the author (its owner) sees it whole, anyone else the post's
 * party's itinerary with day 1 = the party's first day (AT-004), and a COMPLETED party shows its
 * completion snapshot.
 */
class GetAllPostsPlanResolutionTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val compPreferenceRepository = mockk<CompPreferenceRepository>(relaxed = true)
    private val preferenceRepository = mockk<PreferenceRepository>(relaxed = true)
    private val partyService = mockk<PartyService>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val markerRepository = mockk<MarkerRepository>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val postViewService = mockk<PostViewService>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val idempotencyKeyService = mockk<IdempotencyKeyService>(relaxed = true)
    private val sut = PostService(
        postRepository, userRepository, compPreferenceRepository, preferenceRepository,
        partyService, partyRepository, planRepository, markerRepository, userPartyRepository, postViewService,
        currentUserProvider, chatRoomRepository, idempotencyKeyService, PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private companion object {
        const val MEMO = "private memo"
    }

    private fun kst(date: String, hour: Int = 0): Instant =
        LocalDate.parse(date).atTime(hour, 0).atZone(PlanPartyWindow.ZONE).toInstant()

    // A public plan 11/1 ~ 11/30 (markers on 11/2, 11/16, 11/20) on the post of party b (11/15 ~ 11/17).
    private inner class November(partyStart: String = "2026-11-15", partyFinish: String = "2026-11-17") {
        val owner = UserFixtures.user()
        val viewer = UserFixtures.user()
        val plan = Plan(
            title = "11월", itinStart = kst("2026-11-01"), itinFinish = kst("2026-11-30"), destination = "제주",
            centerLat = 33.0, centerLng = 126.0, memo = MEMO, owner = owner,
        )
        val markers = listOf(2, 16, 20).map { day ->
            Marker(
                lat = 33.0, lng = 126.0, date = kst("2026-11-%02d".format(day), 10), dayNum = day, idx = 0,
                place = "live-$day", plan = plan,
            )
        }
        val party = Party(
            itinStart = kst(partyStart), itinFinish = kst(partyFinish), destination = "제주",
            joined = 1, capacity = 4, name = "b",
        )
        val post = NotificationCenterFixtures.post(party, owner).also {
            it.plan = plan
            it.isPlanPublic = true
        }

        fun stubAs(viewerUuid: UUID) {
            every { currentUserProvider.uuid } returns viewerUuid
            every { postRepository.findPageIds(any<Pageable>()) } returns PageImpl(listOf(post.id))
            every { postRepository.findAllWithAuthorByIdIn(listOf(post.id)) } returns listOf(post)
            every { postRepository.findByUuid(post.uuid) } returns post
            every { compPreferenceRepository.findAllByPostIn(listOf(post)) } returns emptyList()
            every { markerRepository.findAllByPlan_UuidIn(listOf(plan.uuid)) } returns markers
            every { markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(plan.uuid) } returns markers
            every { planRepository.findByUuid(plan.uuid) } returns plan
        }
    }

    init {
        val user = UserFixtures.user()
        val party = NotificationCenterFixtures.party()
        val plan = PlanFixtures.plan(user).also { it.memo = MEMO }
        val post = NotificationCenterFixtures.post(party, user).also {
            it.plan = plan
            it.isPlanPublic = true
        }

        beforeEach {
            clearAllMocks()
            val principal = CustomUserPrincipal(user.uuid)
            SecurityContextHolder.getContext().authentication =
                UsernamePasswordAuthenticationToken(principal, null, emptyList())
            every { currentUserProvider.uuid } returns user.uuid
            every { postRepository.findPageIds(any<Pageable>()) } returns PageImpl(listOf(post.id))
            every { postRepository.findAllWithAuthorByIdIn(listOf(post.id)) } returns listOf(post)
            every { compPreferenceRepository.findAllByPostIn(listOf(post)) } returns emptyList()
            every { markerRepository.findAllByPlan_UuidIn(listOf(plan.uuid)) } returns emptyList()
            every {
                userPartyRepository.findAllByParty_UuidInAndUser_Uuid(listOf(party.uuid), user.uuid)
            } returns emptyList()
        }

        afterEach { SecurityContextHolder.clearContext() }

        given("공개된 plan이 연결된 게시글 목록을 작성자 본인이 조회 시") {
            `when`("getAllPosts를 호출하면") {
                then("planRepository를 다시 조회하지 않고 post.plan을 메모까지 그대로 사용해 응답에 포함한다") {
                    val result = sut.getAllPosts(PageRequest.of(0, 10))

                    result.content.single().plan?.uuid shouldBe plan.uuid
                    result.content.single().plan?.memo shouldBe MEMO
                    result.content.single().partyName shouldBe party.name
                    verify(exactly = 0) { planRepository.findByUuid(any()) }
                }
            }
        }

        given("다른 사용자가 계획 공개 모집글을 조회하면") {
            `when`("목록으로 조회하면") {
                then("모집글 파티 기간으로 잘리고 장소는 한 번에 조회한다") {
                    val nov = November()
                    nov.stubAs(nov.viewer.uuid)

                    val plan = sut.getAllPosts(PageRequest.of(0, 10)).content.single().plan.shouldNotBeNull()

                    plan.itinStart shouldBe kst("2026-11-15")
                    plan.itinFinish shouldBe kst("2026-11-17")
                    plan.markers.map { it.place } shouldContainExactly listOf("live-16")
                    plan.markers.single().dayNum shouldBe 2
                    plan.memo.shouldBeNull()
                    verify(exactly = 1) { markerRepository.findAllByPlan_UuidIn(any()) }
                }
            }
            `when`("단건으로 조회하면") {
                then("모집글 파티 일정 기간으로 잘리고 파티 첫날부터 일차가 매겨진다") {
                    // Party 10/30 ~ 12/05: the plan (11/1 ~ 11/30) starts after and ends before it.
                    val nov = November(partyStart = "2026-10-30", partyFinish = "2026-12-05")
                    nov.stubAs(nov.viewer.uuid)

                    val plan = sut.getPostByUuid(nov.post.uuid).plan.shouldNotBeNull()

                    plan.itinStart shouldBe kst("2026-10-30")
                    plan.itinFinish shouldBe kst("2026-12-05")
                    plan.markers.map { it.place } shouldContainExactly listOf("live-2", "live-16", "live-20")
                    plan.markers.map { it.dayNum } shouldContainExactly listOf(4, 18, 22)
                    plan.memo.shouldBeNull()
                }
            }
            `when`("작성자(계획서 소유자)가 단건으로 조회하면") {
                then("자르지 않은 전체를 받는다") {
                    val nov = November()
                    nov.stubAs(nov.owner.uuid)

                    val plan = sut.getPostByUuid(nov.post.uuid).plan.shouldNotBeNull()

                    plan.markers.map { it.place } shouldContainExactly listOf("live-2", "live-16", "live-20")
                    plan.memo shouldBe MEMO
                }
            }
            `when`("계획서와 파티 일정이 겹치지 않으면") {
                then("목록과 단건 모두 plan은 파티 일정 기간의 장소 없는 계획서다") {
                    val nov = November(partyStart = "2026-12-01", partyFinish = "2026-12-03")
                    nov.stubAs(nov.viewer.uuid)

                    val listed = sut.getAllPosts(PageRequest.of(0, 10)).content.single().plan.shouldNotBeNull()
                    val single = sut.getPostByUuid(nov.post.uuid).plan.shouldNotBeNull()
                    listOf(listed, single).forEach {
                        it.itinStart shouldBe kst("2026-12-01")
                        it.itinFinish shouldBe kst("2026-12-03")
                        it.markers.shouldBeEmpty()
                        it.memo.shouldBeNull()
                    }
                }
            }
        }

        given("완료된 파티의 모집글") {
            `when`("다른 사용자가 조회하면") {
                then("종료 뒤 바뀐 현재 계획서가 아니라 스냅샷을 잘라 받는다") {
                    val nov = November()
                    nov.party.complete()
                    val snapshotMarker = nov.markers[1].let { live ->
                        Marker(
                            lat = 33.0, lng = 126.0, date = kst("2026-11-17", 9), dayNum = 17, idx = 0,
                            place = "snap-17", plan = live.plan,
                        )
                    }
                    val snapshot = GetPlanResponse.of(nov.plan, listOf(snapshotMarker), null)
                    nov.stubAs(nov.viewer.uuid)
                    every { partyService.readPlanSnapshot(nov.party) } returns snapshot

                    val listed = sut.getAllPosts(PageRequest.of(0, 10)).content.single().plan.shouldNotBeNull()
                    val single = sut.getPostByUuid(nov.post.uuid).plan.shouldNotBeNull()

                    listed.markers.map { it.place } shouldContainExactly listOf("snap-17")
                    listed.markers.single().dayNum shouldBe 3
                    single.markers.map { it.place } shouldContainExactly listOf("snap-17")
                    snapshot.memo shouldBe MEMO
                    listed.memo.shouldBeNull()
                    single.memo.shouldBeNull()
                    verify(exactly = 0) { markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(any()) }
                }
            }
        }
    }
}
