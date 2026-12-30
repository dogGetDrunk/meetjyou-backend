package com.dogGetDrunk.meetjyou.companion.application

import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import java.time.Duration
import java.time.Instant

class ReapplicationRuleTest : BehaviorSpec({
    fun application(): CompanionApplication =
        CompanionApplication.submit(mockk<Post>(), mockk<User>(), null, NOW.minus(Duration.ofDays(10)))

    fun rejected(ago: Duration) = application().also { it.reject(NOW.minus(ago)) }
    fun cancelled(ago: Duration) = application().also { it.cancel(NOW.minus(ago)) }
    fun blockOf(vararg history: CompanionApplication) = ReapplicationRule.blockOf(history.toList(), NOW)

    given("신청 이력이 하나일 때") {
        `when`("이력이 없으면") {
            then("막지 않는다") { blockOf() shouldBe null }
        }
        `when`("취소한 지 30분에서 1초 모자라면") {
            then("취소 제한이다") {
                blockOf(cancelled(CANCEL_LIMIT.minus(SECOND))) shouldBe ReapplicationBlock.CANCELLED_COOLDOWN
            }
        }
        `when`("취소한 지 정확히 30분이면") {
            then("막지 않는다") { blockOf(cancelled(CANCEL_LIMIT)) shouldBe null }
        }
        `when`("거절된 지 3일에서 1초 모자라면") {
            then("거절 제한이다") {
                blockOf(rejected(REJECTION_LIMIT.minus(SECOND))) shouldBe ReapplicationBlock.REJECTED_COOLDOWN
            }
        }
        `when`("거절된 지 정확히 3일이면") {
            then("막지 않는다") { blockOf(rejected(REJECTION_LIMIT)) shouldBe null }
        }
    }

    given("이력이 여럿일 때") {
        `when`("오래전에 두 번 거절됐으면") {
            then("기회를 다 쓴 것이다") {
                blockOf(rejected(LONG_AGO), rejected(LONG_AGO)) shouldBe ReapplicationBlock.EXHAUSTED
            }
        }
        `when`("두 번 거절된 뒤 방금 취소했으면") {
            then("기회를 다 쓴 것이 먼저다") {
                blockOf(rejected(LONG_AGO), rejected(SECOND), cancelled(SECOND)) shouldBe
                    ReapplicationBlock.EXHAUSTED
            }
        }
        `when`("거절된 지 3일이 안 됐는데 더 최근 신청을 취소했으면") {
            then("거절 제한이 먼저다") {
                blockOf(rejected(CANCEL_LIMIT), cancelled(SECOND)) shouldBe ReapplicationBlock.REJECTED_COOLDOWN
            }
        }
        `when`("거절 제한이 끝난 뒤 넣은 신청을 취소했으면") {
            then("취소 제한만 받고 기회는 남아 있다") {
                blockOf(rejected(REJECTION_LIMIT), cancelled(SECOND)) shouldBe ReapplicationBlock.CANCELLED_COOLDOWN
                blockOf(rejected(REJECTION_LIMIT), cancelled(CANCEL_LIMIT)) shouldBe null
            }
        }
        `when`("취소만 여러 번 했으면") {
            then("횟수로는 막지 않는다") {
                blockOf(*Array(5) { cancelled(CANCEL_LIMIT) }) shouldBe null
            }
        }
    }
}) {
    private companion object {
        val NOW: Instant = Instant.parse("2026-12-30T00:00:00Z")
        val SECOND: Duration = Duration.ofSeconds(1)

        // Written out, not taken from the rule: a changed limit must fail here.
        val CANCEL_LIMIT: Duration = Duration.ofMinutes(30)
        val REJECTION_LIMIT: Duration = Duration.ofDays(3)
        val LONG_AGO: Duration = Duration.ofDays(9)
    }
}
