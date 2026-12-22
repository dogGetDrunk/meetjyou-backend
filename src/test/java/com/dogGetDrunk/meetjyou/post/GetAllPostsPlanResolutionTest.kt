package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.PartyRepository
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarker
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.post.view.PostViewService
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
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
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Post responses embed the party's own plan when the post shows it: cut to the party's itinerary with
 * day 1 = the party's first day for every viewer, the writer included (AT-004). Lists carry no markers.
 * A completed party shows the same plan: there is no completion snapshot.
 */
class GetAllPostsPlanResolutionTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val compPreferenceRepository = mockk<CompPreferenceRepository>(relaxed = true)
    private val companionPlanRepository = mockk<CompanionPlanRepository>(relaxed = true)
    private val companionPlanMarkerRepository = mockk<CompanionPlanMarkerRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val sut = PostService(
        postRepository, mockk<UserRepository>(relaxed = true), compPreferenceRepository,
        mockk<PreferenceRepository>(relaxed = true), mockk<CompanionService>(relaxed = true),
        mockk<PartyRepository>(relaxed = true),
        CompanionPlanReader(companionPlanRepository, companionPlanMarkerRepository, PlaceTestDoubles.regionCatalog()),
        mockk<CompanionMemberRepository>(relaxed = true), mockk<PostViewService>(relaxed = true), currentUserProvider,
        mockk<ChatRoomRepository>(relaxed = true), mockk<IdempotencyKeyService>(relaxed = true),
        PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun kst(date: String, hour: Int = 0): Instant =
        LocalDate.parse(date).atTime(hour, 0).atZone(PlanPartyWindow.ZONE).toInstant()

    // A party plan with markers on 11/2, 11/16, 11/20 on the post of a party (default 11/15 ~ 11/17).
    private inner class November(
        partyStart: String = "2026-11-15",
        partyFinish: String = "2026-11-17",
        isPlanPublic: Boolean = true,
    ) {
        val writer = UserFixtures.user()
        val viewer = UserFixtures.user()
        val party = Party(
            itinStart = kst(partyStart), itinFinish = kst(partyFinish), destination = "제주",
            joined = 1, capacity = 4, name = "b",
        )
        val companionPlan = CompanionPlan("11월", "제주", 33.0, 126.0, party = party)
        val markers = listOf(2, 16, 20).map { day ->
            CompanionPlanMarker(
                lat = 33.0, lng = 126.0, date = kst("2026-11-%02d".format(day), 10), dayNum = day, idx = 0,
                place = "live-$day", companionPlan = companionPlan,
            )
        }
        val post = NotificationCenterFixtures.post(party, writer).also { it.isPlanPublic = isPlanPublic }

        fun stubAs(viewerUuid: UUID) {
            every { currentUserProvider.uuid } returns viewerUuid
            every { postRepository.findPageIds(any<Pageable>()) } returns PageImpl(listOf(post.id))
            every { postRepository.findAllWithAuthorByIdIn(listOf(post.id)) } returns listOf(post)
            every { postRepository.findByUuid(post.uuid) } returns post
            every { compPreferenceRepository.findAllByPostIn(listOf(post)) } returns emptyList()
            every { companionPlanRepository.findAllByPartyIdIn(listOf(party.id)) } returns listOf(companionPlan)
            every { companionPlanRepository.findByPartyUuid(party.uuid) } returns companionPlan
            every { companionPlanMarkerRepository.findAllByCompanionPlanUuidOrderByDayNumAscIdxAsc(companionPlan.uuid) } returns
                markers
        }
    }

    init {
        beforeEach { clearAllMocks() }

        given("계획 공개 모집글") {
            `when`("다른 사용자가 목록으로 조회하면") {
                then("모집글 파티 기간으로 잘리고 마커는 빈 목록이며 마커를 읽지 않는다") {
                    val nov = November()
                    nov.stubAs(nov.viewer.uuid)

                    val response = sut.getAllPosts(PageRequest.of(0, 10)).content.single()
                    val plan = response.plan.shouldNotBeNull()

                    response.planUuid shouldBe nov.companionPlan.uuid
                    plan.uuid shouldBe nov.companionPlan.uuid
                    plan.itinStart shouldBe kst("2026-11-15")
                    plan.itinFinish shouldBe kst("2026-11-17")
                    plan.markers.shouldBeEmpty()
                    plan.memo.shouldBeNull()
                    plan.userUuid.shouldBeNull()
                    verify(exactly = 0) {
                        companionPlanMarkerRepository.findAllByCompanionPlanUuidOrderByDayNumAscIdxAsc(any())
                    }
                }
            }
            `when`("단건으로 조회하면") {
                then("모집글 파티 일정 기간으로 잘리고 파티 첫날부터 일차가 매겨진다") {
                    // Party 10/30 ~ 12/05: every marker falls inside it.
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
            `when`("모집글을 쓴 사람이 단건으로 조회해도") {
                then("다른 사람과 같은, 파티 기간으로 잘린 계획서를 받는다") {
                    val nov = November()
                    nov.stubAs(nov.writer.uuid)

                    val plan = sut.getPostByUuid(nov.post.uuid).plan.shouldNotBeNull()

                    plan.markers.map { it.place } shouldContainExactly listOf("live-16")
                    plan.markers.map { it.dayNum } shouldContainExactly listOf(2)
                }
            }
            `when`("장소가 하나도 파티 일정에 들지 않으면") {
                then("목록과 단건 모두 plan은 파티 일정 기간의 장소 없는 계획서다") {
                    val nov = November(partyStart = "2026-12-01", partyFinish = "2026-12-03")
                    nov.stubAs(nov.viewer.uuid)

                    val listed = sut.getAllPosts(PageRequest.of(0, 10)).content.single().plan.shouldNotBeNull()
                    val single = sut.getPostByUuid(nov.post.uuid).plan.shouldNotBeNull()
                    listOf(listed, single).forEach {
                        it.itinStart shouldBe kst("2026-12-01")
                        it.itinFinish shouldBe kst("2026-12-03")
                        it.markers.shouldBeEmpty()
                    }
                }
            }
        }

        given("계획을 공개하지 않은 모집글") {
            `when`("조회하면") {
                then("plan은 null이고 planUuid는 파티 계획서다") {
                    val nov = November(isPlanPublic = false)
                    nov.stubAs(nov.viewer.uuid)

                    val listed = sut.getAllPosts(PageRequest.of(0, 10)).content.single()
                    val single = sut.getPostByUuid(nov.post.uuid)

                    listOf(listed, single).forEach {
                        it.plan.shouldBeNull()
                        it.planUuid shouldBe nov.companionPlan.uuid
                    }
                }
            }
        }

        given("완료된 파티의 모집글") {
            `when`("다른 사용자가 조회하면") {
                then("파티 계획서를 그대로 잘라 받고 목록은 마커를 빼고 받는다") {
                    val nov = November()
                    nov.party.complete()
                    nov.stubAs(nov.viewer.uuid)

                    val listed = sut.getAllPosts(PageRequest.of(0, 10)).content.single().plan.shouldNotBeNull()
                    val single = sut.getPostByUuid(nov.post.uuid).plan.shouldNotBeNull()

                    listed.itinStart shouldBe nov.party.itinStart
                    listed.markers.shouldBeEmpty()
                    single.markers.map { it.place } shouldContainExactly listOf("live-16")
                }
            }
        }
    }
}
