package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.MarkerResponse
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/**
 * AT-001: the cut rule — the party's itinerary with day 1 = the party's first KST day (plan before, after,
 * ending early, no overlap, KST day boundaries of markers and of the party start), owner view, memo dropped.
 */
class PlanPartyWindowTest : BehaviorSpec({

    fun kst(date: String, time: String = "00:00"): Instant =
        LocalDate.parse(date).atTime(LocalTime.parse(time)).atZone(PlanPartyWindow.ZONE).toInstant()

    val ownerUuid = UUID.randomUUID()
    val memo = "private memo"
    val planUuid = UUID.randomUUID()

    fun marker(date: Instant, dayNum: Int, idx: Int = 0, place: String = "place-$dayNum-$idx") = MarkerResponse(
        uuid = UUID.randomUUID(), lat = 37.0, lng = 127.0, date = date, dayNum = dayNum, idx = idx,
        place = place, memo = null, planUuid = planUuid,
    )

    fun plan(start: Instant, finish: Instant, markers: List<MarkerResponse>) = GetPlanResponse(
        uuid = planUuid, title = "11월 여행", itinStart = start, itinFinish = finish, destination = "제주",
        centerLat = 37.0, centerLng = 127.0, memo = memo, favorite = false, userUuid = ownerUuid,
        markers = markers,
    )

    // Plan 11/1 ~ 11/30 with one marker per day at 10:00 KST; dayNum matches the day of the month.
    val novemberMarkers = (1..30).map { day -> marker(kst("2026-11-%02d".format(day), "10:00"), dayNum = day) }
    val november = plan(kst("2026-11-01"), kst("2026-11-30"), novemberMarkers)

    // The response's start date and every dayNum must agree: start date + dayNum - 1 = marker date.
    fun startDatePlusDayNumIsMarkerDate(cut: GetPlanResponse) {
        val startDate = cut.itinStart.atZone(PlanPartyWindow.ZONE).toLocalDate()
        cut.markers.forEach {
            startDate.plusDays(it.dayNum - 1L) shouldBe it.date.atZone(PlanPartyWindow.ZONE).toLocalDate()
        }
    }

    given("계획서 11/1~11/30과 파티 a 10/25~11/3") {
        `when`("자르면") {
            val cut = PlanPartyWindow.cut(november, kst("2026-10-25"), kst("2026-11-03"))

            then("기간은 파티 일정 10/25~11/3, 파티 첫날이 1일차라 11/1 장소가 8일차이고 11/4 이후 장소와 메모는 빠진다") {
                cut.memo.shouldBeNull()
                cut.itinStart shouldBe kst("2026-10-25")
                cut.itinFinish shouldBe kst("2026-11-03")
                cut.markers.map { it.place } shouldContainExactly listOf("place-1-0", "place-2-0", "place-3-0")
                cut.markers.map { it.dayNum } shouldContainExactly listOf(8, 9, 10)
                startDatePlusDayNumIsMarkerDate(cut)
            }
        }
    }

    given("계획서 11/1~11/30과 파티 b 11/15~11/17") {
        `when`("자르면") {
            val cut = PlanPartyWindow.cut(november, kst("2026-11-15"), kst("2026-11-17"))

            then("기간은 11/15~11/17, 11/15 장소가 1일차이고 범위 밖 장소와 메모는 빠진다") {
                cut.memo.shouldBeNull()
                cut.itinStart shouldBe kst("2026-11-15")
                cut.itinFinish shouldBe kst("2026-11-17")
                cut.markers.map { it.place } shouldContainExactly listOf("place-15-0", "place-16-0", "place-17-0")
                cut.markers.map { it.dayNum } shouldContainExactly listOf(1, 2, 3)
            }
        }
    }

    given("같은 날 장소가 여러 개") {
        `when`("자르면") {
            val sameDay = plan(
                kst("2026-11-01"), kst("2026-11-30"),
                listOf(
                    marker(kst("2026-11-16", "15:00"), dayNum = 16, idx = 1, place = "late"),
                    marker(kst("2026-11-16", "09:00"), dayNum = 16, idx = 0, place = "early"),
                ),
            )
            val cut = PlanPartyWindow.cut(sameDay, kst("2026-11-15"), kst("2026-11-17"))

            then("idx는 그대로 두고 일차, idx 순으로 정렬한다") {
                cut.markers.map { it.place } shouldContainExactly listOf("early", "late")
                cut.markers.map { it.idx } shouldContainExactly listOf(0, 1)
                cut.markers.map { it.dayNum } shouldContainExactly listOf(2, 2)
            }
        }
    }

    given("겹치는 날이 없는 파티") {
        `when`("파티가 계획서 뒤(12/1~12/3)나 앞(10/1~10/3)이면") {
            then("null이 아니라 파티 일정 기간의 장소 없는 계획서를 메모 없이 돌려준다") {
                listOf(kst("2026-12-01") to kst("2026-12-03"), kst("2026-10-01") to kst("2026-10-03"))
                    .forEach { (start, finish) ->
                        val cut = PlanPartyWindow.cut(november, start, finish)
                        cut.itinStart shouldBe start
                        cut.itinFinish shouldBe finish
                        cut.markers.shouldBeEmpty()
                        cut.memo.shouldBeNull()
                    }
            }
        }
    }

    given("KST 자정 경계의 장소") {
        `when`("파티가 11/15~11/17이면") {
            val edges = plan(
                kst("2026-11-01"), kst("2026-11-30"),
                listOf(
                    marker(Instant.parse("2026-11-14T14:59:59Z"), dayNum = 14, place = "kst-11-14-23:59:59"),
                    marker(Instant.parse("2026-11-14T15:00:00Z"), dayNum = 15, place = "kst-11-15-00:00"),
                ),
            )
            val cut = PlanPartyWindow.cut(edges, kst("2026-11-15"), kst("2026-11-17"))

            then("UTC 11/14 15:00은 KST 11/15로, 그 1초 전은 11/14로 판정한다") {
                cut.markers.map { it.place } shouldContainExactly listOf("kst-11-15-00:00")
                cut.markers.single().dayNum shouldBe 1
            }
        }
    }

    given("계획서가 파티보다 먼저 끝나고, 같은 날 안에서 계획서 끝이 파티 시작보다 이른 경우") {
        `when`("자르면") {
            val endsMorning = plan(
                kst("2026-11-01"), kst("2026-11-03", "09:00"), listOf(marker(kst("2026-11-03", "08:00"), dayNum = 3)),
            )
            val cut = PlanPartyWindow.cut(endsMorning, kst("2026-11-03", "15:00"), kst("2026-11-05"))

            then("기간은 파티 일정 그대로(파티 끝날까지)이고 하루 겹친 11/3 장소가 1일차다") {
                cut.itinStart shouldBe kst("2026-11-03", "15:00")
                cut.itinFinish shouldBe kst("2026-11-05")
                cut.markers.map { it.dayNum } shouldContainExactly listOf(1)
                startDatePlusDayNumIsMarkerDate(cut)
            }
        }
    }

    given("파티 시작 시각의 KST 날짜") {
        `when`("파티가 KST 11/15 00:30(UTC 11/14)에 시작하고 계획서는 같은 날 12:00에 시작하면") {
            val fromNoon = plan(
                kst("2026-11-15", "12:00"), kst("2026-11-30"),
                listOf(marker(kst("2026-11-15", "13:00"), dayNum = 1, place = "11-15")),
            )
            val cut = PlanPartyWindow.cut(fromNoon, Instant.parse("2026-11-14T15:30:00Z"), kst("2026-11-17"))

            then("KST 11/15가 1일차라 계획서의 11/15 장소가 1일차다") {
                cut.itinStart shouldBe kst("2026-11-15", "00:30")
                cut.markers.map { it.place to it.dayNum } shouldContainExactly listOf("11-15" to 1)
                startDatePlusDayNumIsMarkerDate(cut)
            }
        }
        `when`("파티가 KST 11/14 23:30에 시작하면") {
            val cut = PlanPartyWindow.cut(november, kst("2026-11-14", "23:30"), kst("2026-11-17"))

            then("시각이 아니라 날짜로 세어 시작 시각보다 이른 11/14 10:00 장소가 1일차, 11/15 장소가 2일차다") {
                cut.markers.map { it.place } shouldContainExactly
                    listOf("place-14-0", "place-15-0", "place-16-0", "place-17-0")
                cut.markers.map { it.dayNum } shouldContainExactly listOf(1, 2, 3, 4)
                startDatePlusDayNumIsMarkerDate(cut)
            }
        }
    }

    given("forViewer") {
        `when`("보는 사람이 소유자면") {
            then("자르지 않은 원본을 메모까지 그대로 돌려준다") {
                val view = PlanPartyWindow.forViewer(november, ownerUuid, kst("2026-11-15"), kst("2026-11-17"))
                view.shouldBeSameInstanceAs(november)
                view.memo shouldBe memo
            }
        }
        `when`("보는 사람이 소유자가 아니면") {
            then("파티 기간으로 자르고 메모를 비운다") {
                val cut = PlanPartyWindow.forViewer(november, UUID.randomUUID(), kst("2026-11-15"), kst("2026-11-17"))
                cut.markers.size shouldBe 3
                cut.memo.shouldBeNull()
            }
        }
    }
})
