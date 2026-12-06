package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanReadAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.assertions.throwables.shouldThrow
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
import org.springframework.context.ApplicationEventPublisher
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * AT-003 (GET /parties/{uuid}/plan) and AT-005 (party detail snapshot): owner sees all, members and
 * public-post viewers see the party's days only, everyone else is refused; a completed party uses its
 * completion snapshot (also in the shape stored before this change) and never the live plan.
 * Non-owners never get the plan memo, the owner always does.
 */
class PartyPlanViewTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val markerRepository = mockk<MarkerRepository>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)

    // A real mapper (Kotlin + JavaTime modules), so stored snapshot JSON is actually parsed.
    private val objectMapper = ObjectMapper().findAndRegisterModules()
    private val partyApplicationRepository = mockk<PartyApplicationRepository>(relaxed = true)
    private val applicationInboxRepository = mockk<ApplicationInboxRepository>(relaxed = true)
    private val sut = PartyService(
        partyRepository, postRepository, markerRepository,
        mockk<ChatRoomRepository>(relaxed = true), mockk<ChatParticipantService>(relaxed = true),
        mockk<ChatRoomEventBroadcaster>(relaxed = true), userPartyRepository, partyApplicationRepository,
        applicationInboxRepository,
        mockk<UserRepository>(relaxed = true), mockk<ApplicationEventPublisher>(relaxed = true),
        objectMapper, currentUserProvider, PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private companion object {
        const val MEMO = "private memo"
    }

    private fun kst(date: String, hour: Int = 0): Instant =
        LocalDate.parse(date).atTime(hour, 0).atZone(PlanPartyWindow.ZONE).toInstant()

    private val owner = UserFixtures.user()
    private val viewer = UserFixtures.user()

    // Plan 11/1 ~ 11/30 with markers on 11/2, 11/16 and 11/20 (dayNum = day of the month).
    private val plan = Plan(
        title = "11월", itinStart = kst("2026-11-01"), itinFinish = kst("2026-11-30"), destination = "제주",
        centerLat = 33.0, centerLng = 126.0, memo = MEMO, owner = owner,
    )
    private val liveMarkers = listOf(2, 16, 20).map { day ->
        Marker(
            lat = 33.0, lng = 126.0, date = kst("2026-11-%02d".format(day), 10), dayNum = day, idx = 0,
            place = "live-$day", plan = plan,
        )
    }

    // Party b: 11/15 ~ 11/17
    private val party = Party(
        itinStart = kst("2026-11-15"), itinFinish = kst("2026-11-17"), destination = "제주",
        joined = 2, capacity = 4, name = "b",
    ).also { it.plan = plan }

    // Snapshot in the shape stored before travel destinations existed (no region, place, tourContentId).
    private fun legacySnapshot(ownerUuid: UUID) = """
        {"uuid":"${plan.uuid}","title":"11월","itinStart":"${kst("2026-11-01")}","itinFinish":"${kst("2026-11-30")}",
         "destination":"제주","centerLat":33.0,"centerLng":126.0,"memo":"$MEMO","favorite":false,
         "userUuid":"$ownerUuid","markers":[
           {"uuid":"${UUID.randomUUID()}","lat":33.0,"lng":126.0,"date":"${kst("2026-11-15", 9)}","dayNum":15,
            "idx":0,"place":"snap-15","memo":null,"planUuid":"${plan.uuid}"},
           {"uuid":"${UUID.randomUUID()}","lat":33.0,"lng":126.0,"date":"${kst("2026-11-17", 9)}","dayNum":17,
            "idx":0,"place":"snap-17","memo":null,"planUuid":"${plan.uuid}"},
           {"uuid":"${UUID.randomUUID()}","lat":33.0,"lng":126.0,"date":"${kst("2026-11-25", 9)}","dayNum":25,
            "idx":0,"place":"snap-25","memo":null,"planUuid":"${plan.uuid}"}]}
    """.trimIndent()

    private fun membership(user: User, join: UserParty.() -> Unit = {}) =
        UserParty(party, user, PartyRole.MEMBER).apply(join)

    private fun arrange(viewerUuid: UUID, membership: UserParty? = null, publicPost: Boolean? = null) {
        every { partyRepository.findByUuid(party.uuid) } returns party
        every { currentUserProvider.uuid } returns viewerUuid
        every { markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(plan.uuid) } returns liveMarkers
        every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, viewerUuid) } returns membership
        every { postRepository.findByParty_Uuid(party.uuid) } returns publicPost?.let { isPublic ->
            NotificationCenterFixtures.post(party, owner).also {
                it.plan = plan
                it.isPlanPublic = isPublic
            }
        }
    }

    private fun complete(snapshot: String?) {
        party.complete()
        party.planSnapshot = snapshot
    }

    init {
        beforeEach { clearAllMocks() }

        given("진행 중인 파티의 계획서 조회") {
            `when`("소유자가 조회하면") {
                then("자르지 않은 전체를 받는다") {
                    arrange(owner.uuid)
                    val result = sut.getPartyPlan(party.uuid)
                    result.markers.map { it.place } shouldContainExactly listOf("live-2", "live-16", "live-20")
                    result.itinStart shouldBe kst("2026-11-01")
                    result.memo shouldBe MEMO
                }
            }
            `when`("JOINED 파티원이 조회하면") {
                then("기간은 파티 일정 그대로이고 파티 첫날부터 일차가 매겨진다") {
                    // Party 10/30 ~ 12/05: the plan (11/1 ~ 11/30) starts after and ends before it.
                    party.itinStart = kst("2026-10-30")
                    party.itinFinish = kst("2026-12-05")
                    arrange(viewer.uuid, membership(viewer), publicPost = false)
                    val result = sut.getPartyPlan(party.uuid)
                    result.itinStart shouldBe kst("2026-10-30")
                    result.itinFinish shouldBe kst("2026-12-05")
                    result.markers.map { it.place } shouldContainExactly listOf("live-2", "live-16", "live-20")
                    result.markers.map { it.dayNum } shouldContainExactly listOf(4, 18, 22)
                    result.memo.shouldBeNull()
                }
            }
            `when`("파티원이 아니지만 그 파티 모집글이 계획 공개면") {
                then("잘린 계획서를 받는다") {
                    arrange(viewer.uuid, publicPost = true)
                    sut.getPartyPlan(party.uuid).markers.map { it.place } shouldContainExactly listOf("live-16")
                }
            }
            `when`("파티원이 아니고 모집글이 비공개면") {
                then("PlanReadAccessDeniedException") {
                    arrange(viewer.uuid, publicPost = false)
                    shouldThrow<PlanReadAccessDeniedException> { sut.getPartyPlan(party.uuid) }
                }
            }
            `when`("모집글이 삭제된 파티에서 JOINED 파티원이 조회하면") {
                then("멤버십만으로 잘린 계획서를 받는다") {
                    arrange(viewer.uuid, membership(viewer), publicPost = null)
                    sut.getPartyPlan(party.uuid).markers.map { it.place } shouldContainExactly listOf("live-16")
                }
            }
            `when`("모집글이 삭제된 파티에서 파티원이 아닌 사람이 조회하면") {
                then("PlanReadAccessDeniedException") {
                    arrange(viewer.uuid, publicPost = null)
                    shouldThrow<PlanReadAccessDeniedException> { sut.getPartyPlan(party.uuid) }
                }
            }
            `when`("계획서와 파티 일정이 겹치지 않으면") {
                then("파티 계획서 조회와 종료 뒤 파티 상세 스냅샷 모두 파티 일정 기간의 장소 없는 계획서다") {
                    party.itinStart = kst("2026-12-01")
                    party.itinFinish = kst("2026-12-03")
                    arrange(viewer.uuid, membership(viewer))
                    val live = sut.getPartyPlan(party.uuid)
                    live.itinStart shouldBe kst("2026-12-01")
                    live.itinFinish shouldBe kst("2026-12-03")
                    live.markers.shouldBeEmpty()
                    live.memo.shouldBeNull()

                    complete(legacySnapshot(owner.uuid))
                    val snapshot = sut.getPartyByUuid(party.uuid).planSnapshot.shouldNotBeNull()
                    snapshot.itinStart shouldBe kst("2026-12-01")
                    snapshot.itinFinish shouldBe kst("2026-12-03")
                    snapshot.markers.shouldBeEmpty()
                    snapshot.memo.shouldBeNull()
                }
            }
            `when`("연결된 계획서가 없으면") {
                then("PlanNotFoundException") {
                    party.plan = null
                    arrange(viewer.uuid, membership(viewer))
                    shouldThrow<PlanNotFoundException> { sut.getPartyPlan(party.uuid) }
                }
            }
            `when`("파티가 없으면") {
                then("PartyNotFoundException") {
                    val unknown = UUID.randomUUID()
                    every { partyRepository.findByUuid(unknown) } returns null
                    shouldThrow<PartyNotFoundException> { sut.getPartyPlan(unknown) }
                }
            }
        }

        given("완료된 파티의 계획서 조회") {
            `when`("이 변경 전 형태의 스냅샷이 있고 현재 계획서는 종료 뒤 바뀌었으면") {
                then("파티원은 현재 계획서가 아니라 스냅샷을 잘라 받는다") {
                    complete(legacySnapshot(owner.uuid))
                    arrange(viewer.uuid, membership(viewer))
                    val result = sut.getPartyPlan(party.uuid)
                    result.markers.map { it.place } shouldContainExactly listOf("snap-15", "snap-17")
                    result.markers.map { it.dayNum } shouldContainExactly listOf(1, 3)
                    result.region.shouldBeNull()
                    result.memo.shouldBeNull()
                    verify(exactly = 0) { markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(any()) }
                }
                then("소유자는 스냅샷 전체를 받는다") {
                    complete(legacySnapshot(owner.uuid))
                    arrange(owner.uuid)
                    val result = sut.getPartyPlan(party.uuid)
                    result.markers.map { it.place } shouldContainExactly listOf("snap-15", "snap-17", "snap-25")
                    result.memo shouldBe MEMO
                }
            }
            `when`("스냅샷이 없으면 현재 계획서가 연결돼 있어도") {
                then("PlanNotFoundException") {
                    complete(null)
                    arrange(viewer.uuid, membership(viewer))
                    shouldThrow<PlanNotFoundException> { sut.getPartyPlan(party.uuid) }
                }
            }
            `when`("스냅샷 JSON을 읽을 수 없으면 현재 계획서가 연결돼 있어도") {
                then("PlanNotFoundException") {
                    complete("{not json")
                    arrange(viewer.uuid, membership(viewer))
                    shouldThrow<PlanNotFoundException> { sut.getPartyPlan(party.uuid) }
                }
            }
        }

        given("파티 상세(관리자 경로)의 스냅샷") {
            `when`("계획서 소유자가 조회하면") {
                then("스냅샷 전체") {
                    complete(legacySnapshot(owner.uuid))
                    arrange(owner.uuid)
                    val snapshot = sut.getPartyByUuid(party.uuid).planSnapshot.shouldNotBeNull()
                    snapshot.markers.size shouldBe 3
                    snapshot.memo shouldBe MEMO
                }
            }
            `when`("JOINED 파티원이 조회하면") {
                then("옛 형태 스냅샷도 파티 일정 기간으로 잘리고 파티 첫날부터 일차가 매겨진다") {
                    // Party 10/30 ~ 12/05: the snapshot plan (11/1 ~ 11/30) starts after and ends before it.
                    party.itinStart = kst("2026-10-30")
                    party.itinFinish = kst("2026-12-05")
                    complete(legacySnapshot(owner.uuid))
                    arrange(viewer.uuid, membership(viewer))
                    val snapshot = sut.getPartyByUuid(party.uuid).planSnapshot.shouldNotBeNull()
                    snapshot.itinStart shouldBe kst("2026-10-30")
                    snapshot.itinFinish shouldBe kst("2026-12-05")
                    snapshot.markers.map { it.place } shouldContainExactly listOf("snap-15", "snap-17", "snap-25")
                    snapshot.markers.map { it.dayNum } shouldContainExactly listOf(17, 19, 27)
                    snapshot.memo.shouldBeNull()
                }
            }
            `when`("파티원도 아니고 계획 공개 모집글도 없는 사람(관리자 포함)이 조회하면") {
                then("스냅샷은 null") {
                    complete(legacySnapshot(owner.uuid))
                    arrange(viewer.uuid, publicPost = false)
                    sut.getPartyByUuid(party.uuid).planSnapshot.shouldBeNull()
                }
            }
        }
    }
}
