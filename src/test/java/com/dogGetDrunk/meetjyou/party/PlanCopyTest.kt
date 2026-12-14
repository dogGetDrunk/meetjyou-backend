package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.PlaceSource
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanCopy
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.time.Instant

/**
 * AT-002-U: the copy takes the cut period and markers as given (PlanPartyWindow is tested on its
 * own), keeps the plan's descriptive fields, belongs to the new host and carries no memo at all.
 * Its own start date and dayNums agree, so its owner and the members see the same day numbers.
 */
class PlanCopyTest : BehaviorSpec({
    val leaver = UserFixtures.user()
    val newHost = UserFixtures.user()
    val start = Instant.parse("2027-11-01T00:00:00Z")
    val finish = Instant.parse("2027-11-30T00:00:00Z")

    val store = Place(
        source = PlaceSource.SBIZ, sourceKey = "K7", name = "카페", branchName = null, searchName = "카페",
        categoryCode = "I21201", categoryName = "카페", regionCode = "39", roadAddress = "제주특별자치도 제주시 1",
        lat = 33.5, lng = 126.5, active = true,
    ).also { Place::class.java.getDeclaredField("id").apply { isAccessible = true }.set(it, 7L) }

    fun source(): Plan {
        val plan = Plan("제주 계획", start, finish, "제주", 33.4, 126.5, memo = "내 메모", owner = leaver)
        plan.applyTravelDestination(TravelDestination("39", null, "tour-1"))
        return plan
    }

    given("계획서보다 먼저 시작하는 파티 기간으로 잘린 계획서") {
        val plan = source()
        val markers = listOf(
            Marker(33.1, 126.1, start.plusSeconds(DAY), 2, 0, "성산", memo = "장소 메모", plan = plan),
            Marker(33.2, 126.2, start.plusSeconds(2 * DAY), 3, 1, "우도", memo = null, plan = plan),
        )
        markers[0].pointAt(store, null)
        markers[1].pointAt(null, "126508")
        // The party starts two days before the plan, so the markers are days 4 and 5 of the party.
        val partyStart = start.minusSeconds(2 * DAY)
        val partyFinish = start.plusSeconds(2 * DAY)
        val cut = PlanPartyWindow.cut(GetPlanResponse.of(plan, markers, null), partyStart, partyFinish)

        `when`("새 파티장 사본을 만들면") {
            val storesById = mapOf(store.id to store)
            val copy = PlanCopy.forNewHost(plan, cut, newHost, storesById::getValue)

            then("기간은 잘린 기간, 소유자는 새 파티장, 계획서 메모는 없고 나머지 필드는 원본과 같다") {
                copy.plan.owner shouldBeSameInstanceAs newHost
                copy.plan.itinStart shouldBe cut.itinStart
                copy.plan.itinFinish shouldBe cut.itinFinish
                copy.plan.memo shouldBe null
                copy.plan.favorite shouldBe false
                copy.plan.title shouldBe plan.title
                copy.plan.destination shouldBe plan.destination
                copy.plan.centerLat shouldBe plan.centerLat
                copy.plan.centerLng shouldBe plan.centerLng
                copy.plan.travelDestination() shouldBe plan.travelDestination()
                copy.plan.uuid shouldNotBe plan.uuid
            }
            then("마커는 잘린 목록 그대로(재번호된 일차)이고 장소 메모는 없고 사본에 붙는다") {
                copy.markers.map { it.place } shouldContainExactly cut.markers.map { it.place }
                copy.markers.map { it.dayNum } shouldContainExactly cut.markers.map { it.dayNum }
                copy.markers.map { it.date } shouldContainExactly cut.markers.map { it.date }
                copy.markers.map { it.memo } shouldContainExactly listOf(null, null)
                copy.markers.forEach { it.plan shouldBeSameInstanceAs copy.plan }
            }
            then("마커가 가리키던 가게와 관광지를 그대로 가리킨다") {
                copy.markers[0].placeRef shouldBeSameInstanceAs store
                copy.markers[0].tourContentId shouldBe null
                copy.markers[1].placeRef shouldBe null
                copy.markers[1].tourContentId shouldBe "126508"
            }
            then("사본 시작일 + 일차 - 1 = 장소 날짜이고, 사본을 같은 파티로 다시 잘라도 일차가 같다") {
                copy.markers.map { it.dayNum } shouldContainExactly listOf(4, 5)
                val copyStartDate = copy.plan.itinStart.atZone(PlanPartyWindow.ZONE).toLocalDate()
                copy.markers.forEach {
                    copyStartDate.plusDays(it.dayNum - 1L) shouldBe it.date.atZone(PlanPartyWindow.ZONE).toLocalDate()
                }
                val ownerView = GetPlanResponse.of(copy.plan, copy.markers, null)
                val memberView = PlanPartyWindow.cut(ownerView, partyStart, partyFinish)
                memberView.markers.map { it.dayNum } shouldContainExactly ownerView.markers.map { it.dayNum }
            }
            then("원본 계획서와 마커는 그대로다") {
                plan.memo shouldBe "내 메모"
                plan.owner shouldBeSameInstanceAs leaver
                markers.first().memo shouldBe "장소 메모"
            }
        }
    }
}) {
    private companion object {
        const val DAY = 86_400L
    }
}
