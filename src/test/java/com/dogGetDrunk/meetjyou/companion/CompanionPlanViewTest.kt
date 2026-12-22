package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanReadAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarker
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import org.springframework.context.ApplicationEventPublisher
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * GET /parties/{uuid}/plan and the party detail's planUuid (SC9): JOINED members and viewers of a
 * plan-public post see the party's own plan cut to the party's current days, with no memo and no owner;
 * everyone else is refused. The host who linked it is no exception. A completed party shows the same
 * plan. Markers outside the party's days are hidden, not deleted, so wider dates show them again.
 */
class CompanionPlanViewTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val companionPlanRepository = mockk<CompanionPlanRepository>(relaxed = true)
    private val companionPlanMarkerRepository = mockk<CompanionPlanMarkerRepository>(relaxed = true)
    private val sut = CompanionService(
        postRepository,
        CompanionPlanReader(companionPlanRepository, companionPlanMarkerRepository, PlaceTestDoubles.regionCatalog()),
        mockk<ChatRoomRepository>(relaxed = true), mockk<ChatParticipantService>(relaxed = true),
        mockk<ChatRoomEventBroadcaster>(relaxed = true), companionMemberRepository,
        mockk<CompanionApplicationRepository>(relaxed = true), mockk<ApplicationInboxRepository>(relaxed = true),
        mockk<UserRepository>(relaxed = true), mockk<ApplicationEventPublisher>(relaxed = true), currentUserProvider,
        PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun kst(date: String, hour: Int = 0): Instant =
        LocalDate.parse(date).atTime(hour, 0).atZone(PlanPartyWindow.ZONE).toInstant()

    private val host = UserFixtures.user()
    private val viewer = UserFixtures.user()

    // Party b: 11/15 ~ 11/17
    private val party = Post(
        itinStart = kst("2026-11-15"), itinFinish = kst("2026-11-17"), destination = "제주",
        joined = 2, capacity = 4, title = "b",
    )
    private val companionPlan = CompanionPlan("11월", "제주", 33.0, 126.0, post = party)

    // Markers on 11/2, 11/16 and 11/20, as stored before a party date change.
    private val storedMarkers = listOf(2, 16, 20).map { day ->
        CompanionPlanMarker(
            lat = 33.0, lng = 126.0, date = kst("2026-11-%02d".format(day), 10), dayNum = day, idx = 0,
            place = "live-$day", companionPlan = companionPlan,
        )
    }

    private fun membership(user: User, role: CompanionRole = CompanionRole.MEMBER) = CompanionMember(party, user, role)

    private fun arrange(
        viewerUuid: UUID,
        membership: CompanionMember? = null,
        publicPost: Boolean? = null,
        hasPlan: Boolean = true,
    ) {
        every { postRepository.findByLegacyPartyUuid(party.legacyPartyUuid) } returns party
        every { currentUserProvider.uuid } returns viewerUuid
        every {
            companionPlanRepository.findByPostLegacyPartyUuid(party.legacyPartyUuid)
        } returns companionPlan.takeIf { hasPlan }
        every {
            companionPlanMarkerRepository.findAllByCompanionPlanUuidOrderByDayNumAscIdxAsc(companionPlan.uuid)
        } returns
            storedMarkers
        every {
            companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, viewerUuid)
        } returns membership
        if (publicPost != null) NotificationCenterFixtures.post(party, host).isPlanPublic = publicPost
    }

    init {
        beforeEach { clearAllMocks() }

        given("진행 중인 파티의 계획서 조회") {
            `when`("계획서를 연결한 파티장이 조회해도") {
                then("다른 파티원과 같이 파티 일정으로 잘린 계획서를 받고 메모와 소유자는 없다") {
                    arrange(host.uuid, membership(host, CompanionRole.HOST))
                    val result = sut.getPartyPlan(party.legacyPartyUuid)
                    result.uuid shouldBe companionPlan.uuid
                    result.markers.map { it.place } shouldContainExactly listOf("live-16")
                    result.itinStart shouldBe kst("2026-11-15")
                    result.memo.shouldBeNull()
                    result.userUuid.shouldBeNull()
                }
            }
            `when`("JOINED 파티원이 조회하면") {
                then("기간은 파티 일정 그대로이고 파티 첫날부터 일차가 매겨진다") {
                    // Party 10/30 ~ 12/05: every stored marker falls inside it.
                    party.itinStart = kst("2026-10-30")
                    party.itinFinish = kst("2026-12-05")
                    arrange(viewer.uuid, membership(viewer), publicPost = false)
                    val result = sut.getPartyPlan(party.legacyPartyUuid)
                    result.itinStart shouldBe kst("2026-10-30")
                    result.itinFinish shouldBe kst("2026-12-05")
                    result.markers.map { it.place } shouldContainExactly listOf("live-2", "live-16", "live-20")
                    result.markers.map { it.dayNum } shouldContainExactly listOf(4, 18, 22)
                }
            }
            `when`("파티 일정이 줄었다가 다시 늘면") {
                then("줄었을 때 숨은 장소가 늘린 뒤 다시 보인다") {
                    arrange(viewer.uuid, membership(viewer))
                    sut.getPartyPlan(party.legacyPartyUuid).markers.map { it.place } shouldContainExactly listOf(
                        "live-16",
                    )

                    party.itinStart = kst("2026-11-01")
                    party.itinFinish = kst("2026-11-30")
                    sut.getPartyPlan(party.legacyPartyUuid).markers.map { it.place } shouldContainExactly
                        listOf("live-2", "live-16", "live-20")
                }
            }
            `when`("파티원이 아니지만 그 파티 모집글이 계획 공개면") {
                then("잘린 계획서를 받는다") {
                    arrange(viewer.uuid, publicPost = true)
                    sut.getPartyPlan(party.legacyPartyUuid).markers.map { it.place } shouldContainExactly listOf(
                        "live-16",
                    )
                }
            }
            `when`("파티원이 아니고 모집글이 비공개면") {
                then("PlanReadAccessDeniedException") {
                    arrange(viewer.uuid, publicPost = false)
                    shouldThrow<PlanReadAccessDeniedException> { sut.getPartyPlan(party.legacyPartyUuid) }
                }
            }
            `when`("모집글이 삭제된 파티에서 JOINED 파티원이 조회하면") {
                then("멤버십만으로 잘린 계획서를 받는다") {
                    arrange(viewer.uuid, membership(viewer), publicPost = null)
                    sut.getPartyPlan(party.legacyPartyUuid).markers.map { it.place } shouldContainExactly listOf(
                        "live-16",
                    )
                }
            }
            `when`("모집글이 삭제된 파티에서 파티원이 아닌 사람이 조회하면") {
                then("PlanReadAccessDeniedException") {
                    arrange(viewer.uuid, publicPost = null)
                    shouldThrow<PlanReadAccessDeniedException> { sut.getPartyPlan(party.legacyPartyUuid) }
                }
            }
            `when`("장소가 하나도 파티 일정에 들지 않으면") {
                then("파티 일정 기간의 장소 없는 계획서다") {
                    party.itinStart = kst("2026-12-01")
                    party.itinFinish = kst("2026-12-03")
                    arrange(viewer.uuid, membership(viewer))
                    val result = sut.getPartyPlan(party.legacyPartyUuid)
                    result.itinStart shouldBe kst("2026-12-01")
                    result.itinFinish shouldBe kst("2026-12-03")
                    result.markers.shouldBeEmpty()
                }
            }
            `when`("파티 계획서가 없으면") {
                then("PlanNotFoundException") {
                    arrange(viewer.uuid, membership(viewer), hasPlan = false)
                    shouldThrow<PlanNotFoundException> { sut.getPartyPlan(party.legacyPartyUuid) }
                }
            }
            `when`("파티가 없으면") {
                then("PartyNotFoundException") {
                    val unknown = UUID.randomUUID()
                    every { postRepository.findByLegacyPartyUuid(unknown) } returns null
                    shouldThrow<PartyNotFoundException> { sut.getPartyPlan(unknown) }
                }
            }
        }

        given("완료된 파티의 계획서 조회") {
            `when`("파티원이 조회하면") {
                then("같은 파티 계획서를 파티 일정으로 잘라 받는다") {
                    party.complete()
                    arrange(viewer.uuid, membership(viewer))
                    sut.getPartyPlan(party.legacyPartyUuid).markers.map { it.place } shouldContainExactly listOf(
                        "live-16",
                    )
                }
            }
        }

        given("파티 상세") {
            `when`("파티 계획서가 있으면") {
                then("planUuid는 파티 계획서 uuid다") {
                    arrange(viewer.uuid)
                    sut.getPartyByUuid(party.legacyPartyUuid).planUuid shouldBe companionPlan.uuid
                }
            }
            `when`("파티 계획서가 없으면") {
                then("planUuid는 null이다") {
                    arrange(viewer.uuid, hasPlan = false)
                    sut.getPartyByUuid(party.legacyPartyUuid).planUuid.shouldBeNull()
                }
            }
        }
    }
}
