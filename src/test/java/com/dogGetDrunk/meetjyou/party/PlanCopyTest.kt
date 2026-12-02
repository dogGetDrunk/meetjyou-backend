package com.dogGetDrunk.meetjyou.party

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
 */
class PlanCopyTest : BehaviorSpec({
    val leaver = UserFixtures.user()
    val newHost = UserFixtures.user()
    val start = Instant.parse("2027-11-01T00:00:00Z")
    val finish = Instant.parse("2027-11-30T00:00:00Z")

    fun source(): Plan {
        val plan = Plan("제주 계획", start, finish, "제주", 33.4, 126.5, memo = "내 메모", owner = leaver)
        plan.applyTravelDestination(TravelDestination("39", null, "tour-1"))
        return plan
    }

    given("파티 기간으로 잘린 계획서") {
        val plan = source()
        val markers = listOf(
            Marker(33.1, 126.1, start.plusSeconds(DAY), 2, 0, "성산", memo = "장소 메모", plan = plan),
            Marker(33.2, 126.2, start.plusSeconds(2 * DAY), 3, 1, "우도", memo = null, plan = plan),
        )
        val cutStart = start.plusSeconds(DAY)
        val cutFinish = start.plusSeconds(2 * DAY)
        val cut = PlanPartyWindow.cut(GetPlanResponse.of(plan, markers, null), cutStart, cutFinish)
            ?: error("expected an overlap")

        `when`("새 파티장 사본을 만들면") {
            val copy = PlanCopy.forNewHost(plan, cut, newHost)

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
