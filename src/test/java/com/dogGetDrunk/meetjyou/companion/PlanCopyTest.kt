package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.companion.plan.PlanCopy
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.PlaceSource
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.time.Instant

/**
 * The party's copy of a personal plan (SC1, SC2): it takes the markers of the cut to the party's days
 * as given (PlanPartyWindow is tested on its own), keeps the plan's descriptive fields, belongs to the
 * party and carries no memo at all. Reading it through the party cut again keeps its day numbers.
 */
class PlanCopyTest : BehaviorSpec({
    val host = UserFixtures.user()
    val start = Instant.parse("2027-11-01T00:00:00Z")
    val finish = Instant.parse("2027-11-30T00:00:00Z")

    val store = Place(
        source = PlaceSource.SBIZ, sourceKey = "K7", name = "카페", branchName = null, searchName = "카페",
        categoryCode = "I21201", categoryName = "카페", regionCode = "39", roadAddress = "제주특별자치도 제주시 1",
        lat = 33.5, lng = 126.5, active = true,
    ).also { Place::class.java.getDeclaredField("id").apply { isAccessible = true }.set(it, 7L) }

    fun source(): Plan {
        val plan = Plan("제주 계획", start, finish, "제주", 33.4, 126.5, memo = "내 메모", owner = host)
        plan.applyTravelDestination(TravelDestination("39", null, "tour-1"))
        return plan
    }

    given("계획서보다 먼저 시작하는 파티 기간으로 잘린 계획서") {
        val plan = source()
        val markers = listOf(
            Marker(33.1, 126.1, start.plusSeconds(DAY), 2, 0, "성산", memo = "장소 메모", plan = plan),
            Marker(33.2, 126.2, start.plusSeconds(2 * DAY), 3, 1, "우도", memo = null, plan = plan),
            Marker(33.3, 126.3, start.plusSeconds(5 * DAY), 6, 0, "한라산", memo = null, plan = plan),
        )
        markers[0].pointAt(store, null)
        markers[1].pointAt(null, "126508")
        // The party starts two days before the plan, so the first two markers are days 4 and 5 of the
        // party; the third falls after the party's last day.
        val partyStart = start.minusSeconds(2 * DAY)
        val partyFinish = start.plusSeconds(2 * DAY)
        val post = Post(partyStart, partyFinish, "제주", 1, 4, "제주 여행")
        val cut = PlanPartyWindow.cut(GetPlanResponse.of(plan, markers, null), partyStart, partyFinish)

        `when`("파티 사본을 만들면") {
            val storesById = mapOf(store.id to store)
            val copy = PlanCopy.toParty(plan, cut, post, storesById::getValue)

            then("파티 소유이고 메모가 없으며 나머지 필드는 원본과 같다") {
                copy.plan.post shouldBeSameInstanceAs post
                copy.plan.title shouldBe plan.title
                copy.plan.destination shouldBe plan.destination
                copy.plan.centerLat shouldBe plan.centerLat
                copy.plan.centerLng shouldBe plan.centerLng
                copy.plan.travelDestination() shouldBe plan.travelDestination()
                copy.plan.uuid shouldNotBe plan.uuid
            }
            then("마커는 파티 일정 안의 것만 잘린 목록 그대로(재번호된 일차) 사본에 붙고 메모는 없다") {
                copy.markers.map { it.place } shouldContainExactly listOf("성산", "우도")
                copy.markers.map { it.dayNum } shouldContainExactly cut.markers.map { it.dayNum }
                copy.markers.map { it.date } shouldContainExactly cut.markers.map { it.date }
                copy.markers.forEach { it.companionPlan shouldBeSameInstanceAs copy.plan }
                val response = GetPlanResponse.ofParty(copy.plan, post, copy.markers, null)
                response.memo shouldBe null
                response.markers.map { it.memo } shouldContainExactly listOf(null, null)
            }
            then("마커가 가리키던 가게와 관광지를 그대로 가리킨다") {
                copy.markers[0].placeRef shouldBeSameInstanceAs store
                copy.markers[0].tourContentId shouldBe null
                copy.markers[1].placeRef shouldBe null
                copy.markers[1].tourContentId shouldBe "126508"
            }
            then("파티 시작일 + 일차 - 1 = 장소 날짜이고, 파티 조회처럼 다시 잘라도 일차가 같다") {
                copy.markers.map { it.dayNum } shouldContainExactly listOf(4, 5)
                val partyStartDate = partyStart.atZone(PlanPartyWindow.ZONE).toLocalDate()
                copy.markers.forEach {
                    partyStartDate.plusDays(it.dayNum - 1L) shouldBe it.date.atZone(PlanPartyWindow.ZONE).toLocalDate()
                }
                val stored = GetPlanResponse.ofParty(copy.plan, post, copy.markers, null)
                val read = PlanPartyWindow.cut(stored, partyStart, partyFinish)
                read.markers.map { it.dayNum } shouldContainExactly stored.markers.map { it.dayNum }
            }
            then("원본 계획서와 마커는 그대로다") {
                plan.memo shouldBe "내 메모"
                plan.owner shouldBeSameInstanceAs host
                markers.size shouldBe 3
                markers.first().memo shouldBe "장소 메모"
            }
        }
    }
}) {
    private companion object {
        const val DAY = 86_400L
    }
}
