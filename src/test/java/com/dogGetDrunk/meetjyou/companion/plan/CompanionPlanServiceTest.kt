package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.PartyRepository
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyNoticeRequest
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.CreateMarkerRequest
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * The party plan write routes (PUT /parties/{uuid}/plan, /plan/markers and /plan/notice): only the
 * current host writes, a non-host gets 403 before a completed party's 409, a party without a plan gets 404,
 * and the party row is locked before the party plan row. The notice cases are brick
 * 20261218-notice-requires-plan AT-004; the write lock reads the party only through the lock, so the
 * completed case also shows a notice write is decided on the locked row.
 */
class CompanionPlanServiceTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val companionPlanRepository = mockk<CompanionPlanRepository>(relaxed = true)
    private val companionPlanMarkerRepository = mockk<CompanionPlanMarkerRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val writeLock =
        CompanionPlanWriteLock(partyRepository, companionMemberRepository, companionPlanRepository, currentUserProvider)
    private val companionPlanReader =
        CompanionPlanReader(companionPlanRepository, companionPlanMarkerRepository, PlaceTestDoubles.regionCatalog())
    private val sut = CompanionPlanService(
        writeLock, companionPlanMarkerRepository, companionPlanReader, PlaceTestDoubles.resolver(),
    )
    private val noticeService = CompanionPlanNoticeService(
        writeLock, partyRepository, companionPlanReader, companionMemberRepository, currentUserProvider,
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun kst(date: String, hour: Int = 0): Instant =
        LocalDate.parse(date).atTime(hour, 0).atZone(PlanPartyWindow.ZONE).toInstant()

    private val host = UserFixtures.user()
    private val member = UserFixtures.user()
    private val party = Party(
        itinStart = kst("2026-11-15"), itinFinish = kst("2026-11-17"), destination = "제주",
        joined = 2, capacity = 4, name = "b",
    )
    private val companionPlan = CompanionPlan("11월", "제주", 33.0, 126.0, party = party).also { it.notice = OLD_NOTICE }

    private val planRequest =
        UpdatePartyPlanRequest(title = "새 계획", location = "서귀포", centerLat = 33.2, centerLng = 126.5)

    private fun marker(day: Int, idx: Int = 0, memo: String? = null) = CreateMarkerRequest(
        lat = 33.0, lng = 126.0, date = kst("2026-11-%02d".format(day), 10), dayNum = day - 14, idx = idx,
        place = "p$day-$idx", memo = memo,
    )

    private fun arrange(caller: UUID, membership: CompanionMember?, hasPlan: Boolean = true) {
        every { currentUserProvider.uuid } returns caller
        every { partyRepository.lockByUuid(party.uuid) } returns party
        every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, caller) } returns membership
        every { companionPlanRepository.findForUpdateByPartyUuid(party.uuid) } returns companionPlan.takeIf { hasPlan }
        every { companionPlanMarkerRepository.findAllByCompanionPlanUuidOrderByDayNumAscIdxAsc(companionPlan.uuid) } returns
            emptyList()
    }

    private fun arrangeHost(hasPlan: Boolean = true) =
        arrange(host.uuid, CompanionMember(party, host, CompanionRole.HOST), hasPlan)

    // Every way a write can be refused, for both routes.
    private val writes: Map<String, () -> Unit> = mapOf(
        "계획서 수정" to { sut.updatePlan(party.uuid, planRequest) },
        "장소 교체" to { sut.replaceMarkers(party.uuid, listOf(marker(15))) },
        "공지" to { noticeService.updateNotice(party.uuid, UpdatePartyNoticeRequest("바꾼 공지")) },
    )

    private companion object {
        const val OLD_NOTICE = "기존 공지"
    }

    init {
        beforeEach { clearAllMocks() }

        given("현재 파티장이") {
            `when`("계획서를 수정하면") {
                then("파티를 잠근 뒤 파티 계획서를 잠그고 바꾼 값을 파티 일정으로 잘라 돌려준다") {
                    arrangeHost()

                    val response = sut.updatePlan(party.uuid, planRequest)

                    verifyOrder {
                        partyRepository.lockByUuid(party.uuid)
                        companionPlanRepository.findForUpdateByPartyUuid(party.uuid)
                    }
                    companionPlan.title shouldBe "새 계획"
                    companionPlan.destination shouldBe "서귀포"
                    response.uuid shouldBe companionPlan.uuid
                    response.itinStart shouldBe party.itinStart
                    response.itinFinish shouldBe party.itinFinish
                    response.userUuid.shouldBeNull()
                    response.memo.shouldBeNull()
                }
            }
            `when`("장소를 교체하면") {
                then("요청한 장소만 저장하고(메모는 버림) 일차와 순서대로 돌려준다") {
                    arrangeHost()
                    val saved = slot<List<CompanionPlanMarker>>()
                    every { companionPlanMarkerRepository.saveAll(capture(saved)) } answers { firstArg() }

                    val requests = listOf(marker(16), marker(15, 1), marker(15, memo = "메모"))
                    val response = sut.replaceMarkers(party.uuid, requests)

                    verifyOrder {
                        partyRepository.lockByUuid(party.uuid)
                        companionPlanRepository.findForUpdateByPartyUuid(party.uuid)
                        companionPlanMarkerRepository.deleteAllByCompanionPlan(companionPlan)
                        companionPlanMarkerRepository.saveAll(any<List<CompanionPlanMarker>>())
                    }
                    saved.captured.map { it.place } shouldContainExactly listOf("p16-0", "p15-1", "p15-0")
                    saved.captured.forEach { it.companionPlan shouldBe companionPlan }
                    response.map { it.place } shouldContainExactly listOf("p15-0", "p15-1", "p16-0")
                    response.map { it.memo } shouldContainExactly listOf(null, null, null)
                }
            }
            `when`("공지를 저장하면") {
                then("파티를 잠근 뒤 파티 계획서를 잠그고 그 계획서의 공지를 덮어쓴다") {
                    arrangeHost()

                    val response = noticeService.updateNotice(party.uuid, UpdatePartyNoticeRequest("준비물: 우산"))

                    verifyOrder {
                        partyRepository.lockByUuid(party.uuid)
                        companionPlanRepository.findForUpdateByPartyUuid(party.uuid)
                    }
                    companionPlan.notice shouldBe "준비물: 우산"
                    response.partyUuid shouldBe party.uuid
                    response.content shouldBe "준비물: 우산"
                }
            }
            listOf(null, "", "   \n").forEach { blank ->
                `when`("빈 값(${blank?.let { "\"${it.replace("\n", "\\n")}\"" } ?: "null"})으로 공지를 저장하면") {
                    then("공지를 비운다") {
                        arrangeHost()
                        noticeService.updateNotice(party.uuid, UpdatePartyNoticeRequest(blank)).content.shouldBeNull()
                        companionPlan.notice.shouldBeNull()
                    }
                }
            }
        }

        writes.forEach { (name, write) ->
            given("$name 요청") {
                `when`("파티장이 아닌 파티원이 보내면") {
                    then("PartyUpdateAccessDeniedException(403)이고 아무것도 바꾸지 않는다") {
                        arrange(member.uuid, CompanionMember(party, member, CompanionRole.MEMBER))
                        shouldThrow<PartyUpdateAccessDeniedException> { write() }
                        companionPlan.notice shouldBe OLD_NOTICE
                        verify(exactly = 0) { companionPlanRepository.findForUpdateByPartyUuid(any()) }
                        verify(exactly = 0) { companionPlanMarkerRepository.deleteAllByCompanionPlan(any()) }
                    }
                }
                `when`("파티와 관계없는 사용자가 종료된 파티에 보내면") {
                    then("종료 409보다 권한 403이 먼저다") {
                        party.complete()
                        arrange(member.uuid, null)
                        shouldThrow<PartyUpdateAccessDeniedException> { write() }
                    }
                }
                `when`("파티장이 종료된 파티에 보내면") {
                    then("PartyCompletedException(409)이고 아무것도 바꾸지 않는다") {
                        party.complete()
                        arrangeHost()
                        shouldThrow<PartyCompletedException> { write() }
                        companionPlan.title shouldBe "11월"
                        companionPlan.notice shouldBe OLD_NOTICE
                        verify(exactly = 0) { companionPlanMarkerRepository.deleteAllByCompanionPlan(any()) }
                    }
                }
                `when`("파티 계획서가 없는 파티에 보내면") {
                    then("PlanNotFoundException(404)") {
                        arrangeHost(hasPlan = false)
                        shouldThrow<PlanNotFoundException> { write() }
                    }
                }
                `when`("파티가 없으면") {
                    then("PartyNotFoundException(404)") {
                        arrangeHost()
                        every { partyRepository.lockByUuid(party.uuid) } returns null
                        shouldThrow<PartyNotFoundException> { write() }
                    }
                }
            }
        }
    }
}
