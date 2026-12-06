package com.dogGetDrunk.meetjyou.partyapplication

import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class ViewerApplicationStatusTest : BehaviorSpec({
    given("멤버십이 있으면") {
        MemberStatus.entries.forEach { memberStatus ->
            ApplicationStatus.entries.forEach { application ->
                `when`("멤버십 $memberStatus, 최근 신청 ${application}이면") {
                    then("멤버십 상태를 그대로 보여준다") {
                        ViewerApplicationStatus.of(memberStatus, application) shouldBe
                            ViewerApplicationStatus.valueOf(memberStatus.name)
                    }
                }
            }
        }
    }

    given("멤버십이 없으면") {
        `when`("신청도 없으면") {
            then("null이다") {
                ViewerApplicationStatus.of(null, null) shouldBe null
            }
        }
        `when`("최근 신청이 대기 중이면") {
            then("PENDING이다") {
                ViewerApplicationStatus.of(null, ApplicationStatus.PENDING) shouldBe ViewerApplicationStatus.PENDING
            }
        }
        `when`("최근 신청이 거절됐으면") {
            then("REJECTED다") {
                ViewerApplicationStatus.of(null, ApplicationStatus.REJECTED) shouldBe ViewerApplicationStatus.REJECTED
            }
        }
        // Only reachable if the membership row is gone (a deleted party's leftovers): nothing to show.
        `when`("최근 신청이 수락됐으면") {
            then("null이다") {
                ViewerApplicationStatus.of(null, ApplicationStatus.ACCEPTED) shouldBe null
            }
        }
    }
})
