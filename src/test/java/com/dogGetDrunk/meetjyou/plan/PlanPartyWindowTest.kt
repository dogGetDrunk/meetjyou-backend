package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.MarkerResponse
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** AT-001: the cut rule (G7 example, day renumbering, no overlap, KST day boundary, owner view, memo dropped). */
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

    given("계획서 11/1~11/30과 파티 a 10/25~11/3") {
        `when`("자르면") {
            val cut = PlanPartyWindow.cut(november, kst("2026-10-25"), kst("2026-11-03")).shouldNotBeNull()

            then("기간은 11/1~11/3, 11/1 장소가 1일차, 11/3 장소가 3일차이고 11/4 이후 장소와 메모는 빠진다") {
                cut.memo.shouldBeNull()
                cut.itinStart shouldBe kst("2026-11-01")
                cut.itinFinish shouldBe kst("2026-11-03")
                cut.markers.map { it.place } shouldContainExactly listOf("place-1-0", "place-2-0", "place-3-0")
                cut.markers.map { it.dayNum } shouldContainExactly listOf(1, 2, 3)
            }
        }
    }

    given("계획서 11/1~11/30과 파티 b 11/15~11/17") {
        `when`("자르면") {
            val cut = PlanPartyWindow.cut(november, kst("2026-11-15"), kst("2026-11-17")).shouldNotBeNull()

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
            val cut = PlanPartyWindow.cut(sameDay, kst("2026-11-15"), kst("2026-11-17")).shouldNotBeNull()

            then("idx는 그대로 두고 일차, idx 순으로 정렬한다") {
                cut.markers.map { it.place } shouldContainExactly listOf("early", "late")
                cut.markers.map { it.idx } shouldContainExactly listOf(0, 1)
                cut.markers.map { it.dayNum } shouldContainExactly listOf(2, 2)
            }
        }
    }

    given("겹치는 날이 없는 파티") {
        `when`("자르면") {
            then("메모가 있어도 응답 없이 null을 돌려준다") {
                PlanPartyWindow.cut(november, kst("2026-12-01"), kst("2026-12-03")).shouldBeNull()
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
            val cut = PlanPartyWindow.cut(edges, kst("2026-11-15"), kst("2026-11-17")).shouldNotBeNull()

            then("UTC 11/14 15:00은 KST 11/15로, 그 1초 전은 11/14로 판정한다") {
                cut.markers.map { it.place } shouldContainExactly listOf("kst-11-15-00:00")
                cut.markers.single().dayNum shouldBe 1
            }
        }
    }

    given("같은 날 안에서 계획서 끝이 파티 시작보다 이른 경우") {
        `when`("자르면") {
            val endsMorning = plan(kst("2026-11-01"), kst("2026-11-03", "09:00"), emptyList())
            val cut = PlanPartyWindow.cut(endsMorning, kst("2026-11-03", "15:00"), kst("2026-11-05"))
                .shouldNotBeNull()

            then("하루가 겹친 것으로 보고 끝을 시작에 맞춘다") {
                cut.itinStart shouldBe kst("2026-11-03", "15:00")
                cut.itinFinish shouldBe kst("2026-11-03", "15:00")
            }
        }
    }

    given("forViewer") {
        `when`("보는 사람이 소유자면") {
            then("자르지 않은 원본을 메모까지 그대로 돌려준다") {
                val view = PlanPartyWindow.forViewer(november, ownerUuid, kst("2026-11-15"), kst("2026-11-17"))
                view.shouldBeSameInstanceAs(november)
                view.shouldNotBeNull().memo shouldBe memo
            }
        }
        `when`("보는 사람이 소유자가 아니면") {
            then("파티 기간으로 자르고 메모를 비운다") {
                val cut = PlanPartyWindow.forViewer(november, UUID.randomUUID(), kst("2026-11-15"), kst("2026-11-17"))
                    .shouldNotBeNull()
                cut.markers.size shouldBe 3
                cut.memo.shouldBeNull()
            }
        }
    }
})
