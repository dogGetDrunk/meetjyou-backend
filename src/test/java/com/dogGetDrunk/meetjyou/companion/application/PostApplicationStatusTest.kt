package com.dogGetDrunk.meetjyou.companion.application

import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class PostApplicationStatusTest : BehaviorSpec({
    given("멤버십이 있으면") {
        MemberStatus.entries.forEach { memberStatus ->
            ApplicationStatus.entries.forEach { application ->
                `when`("멤버십 $memberStatus, 최근 신청 ${application}이면") {
                    then("멤버십 상태를 그대로 보여준다") {
                        PostApplicationStatus.of(memberStatus, application) shouldBe
                            PostApplicationStatus.valueOf(memberStatus.name)
                    }
                }
            }
        }
    }

    given("멤버십이 없으면") {
        `when`("신청도 없으면") {
            then("null이다") {
                PostApplicationStatus.of(null, null) shouldBe null
            }
        }
        `when`("최근 신청이 대기 중이면") {
            then("PENDING이다") {
                PostApplicationStatus.of(null, ApplicationStatus.PENDING) shouldBe PostApplicationStatus.PENDING
            }
        }
        `when`("최근 신청이 취소됐으면") {
            then("null이다") {
                PostApplicationStatus.of(null, ApplicationStatus.CANCELLED) shouldBe null
            }
        }
        `when`("최근 신청이 거절됐으면") {
            then("REJECTED다") {
                PostApplicationStatus.of(null, ApplicationStatus.REJECTED) shouldBe PostApplicationStatus.REJECTED
            }
        }
        // Only reachable if the membership row is gone (a deleted party's leftovers): nothing to show.
        `when`("최근 신청이 수락됐으면") {
            then("null이다") {
                PostApplicationStatus.of(null, ApplicationStatus.ACCEPTED) shouldBe null
            }
        }
    }
})
