package com.dogGetDrunk.meetjyou.companion.member

import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import java.time.Instant

class CompanionMemberTest : BehaviorSpec() {

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun newCompanionMember(role: CompanionRole = CompanionRole.MEMBER): CompanionMember =
        CompanionMember(post = mockk<Post>(relaxed = true), user = mockk<User>(relaxed = true), role = role)

    init {
        given("새로 생성된 CompanionMember는") {
            `when`("기본 상태를 확인하면") {
                then("JOINED 상태다") {
                    val companionMember = newCompanionMember()

                    companionMember.memberStatus shouldBe MemberStatus.JOINED
                    companionMember.isActiveMember() shouldBe true
                }
            }
        }

        given("수락된 신청으로 멤버를 만들 때") {
            `when`("acceptedMember()를 호출하면") {
                then("수락 시각이 합류 시각과 상태 변경 시각인 JOINED MEMBER가 된다") {
                    val acceptedAt = Instant.parse("2026-12-06T03:00:00Z")

                    val member =
                        CompanionMember.acceptedMember(mockk(relaxed = true), mockk(relaxed = true), acceptedAt)

                    member.role shouldBe CompanionRole.MEMBER
                    member.memberStatus shouldBe MemberStatus.JOINED
                    member.joinedAt shouldBe acceptedAt
                    member.statusChangedAt shouldBe acceptedAt
                }
            }
        }

        given("멤버 상태 변경 흐름에서") {
            `when`("ban()을 호출하면") {
                then("BANNED 상태가 된다") {
                    val companionMember = newCompanionMember()

                    companionMember.ban()

                    companionMember.memberStatus shouldBe MemberStatus.BANNED
                    companionMember.isActiveMember() shouldBe false
                }
            }

            `when`("leave()를 호출하면") {
                then("LEFT 상태가 된다") {
                    val companionMember = newCompanionMember()

                    companionMember.leave()

                    companionMember.memberStatus shouldBe MemberStatus.LEFT
                    companionMember.isActiveMember() shouldBe false
                }
            }
        }
    }
}
