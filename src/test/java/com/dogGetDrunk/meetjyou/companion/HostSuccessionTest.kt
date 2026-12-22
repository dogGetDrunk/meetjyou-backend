package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.time.Instant

/** AT-001-U: the successor is the member who joined (was accepted) first; a tie goes to the smaller membership id. */
class HostSuccessionTest : BehaviorSpec({
    val party = NotificationCenterFixtures.party()
    val accepted = Instant.parse("2027-01-01T00:00:00Z")
    val latestChange = Instant.parse("2027-02-01T00:00:00Z")

    fun member(id: Long, acceptedAt: Instant): CompanionMember {
        val membership = CompanionMember.acceptedMember(party, UserFixtures.user(), acceptedAt)
        // statusChangedAt runs the other way, so the old statusChangedAt rule would pick the wrong one.
        membership.statusChangedAt = latestChange.minusSeconds(acceptedAt.epochSecond - accepted.epochSecond)
        CompanionMember::class.java.getDeclaredField("id").apply { isAccessible = true }.setLong(membership, id)
        return membership
    }

    given("남은 파티원의 수락 시각이 다르면") {
        `when`("후임을 고르면") {
            then("가장 먼저 수락된 파티원이다 (id 순서와 무관)") {
                val later = member(id = 1, acceptedAt = accepted.plusSeconds(1))
                val first = member(id = 2, acceptedAt = accepted)

                HostSuccession.pick(listOf(later, first)) shouldBeSameInstanceAs first
            }
        }
    }

    given("수락 시각이 같은 파티원이 둘이면") {
        `when`("후임을 고르면") {
            then("멤버십 id가 작은 쪽(먼저 합류 행이 생긴 사람)이다") {
                val laterApplication = member(id = 8, acceptedAt = accepted)
                val earlierApplication = member(id = 7, acceptedAt = accepted)

                val picked = HostSuccession.pick(listOf(laterApplication, earlierApplication))
                picked shouldBeSameInstanceAs earlierApplication
            }
        }
    }

    given("남은 파티원이 없으면") {
        `when`("후임을 고르면") {
            then("없다") {
                HostSuccession.pick(emptyList()) shouldBe null
            }
        }
    }
})
