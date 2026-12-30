package com.dogGetDrunk.meetjyou.companion.application

import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import java.time.Instant

class CompanionApplicationTest : BehaviorSpec() {

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun submit(note: String? = NOTE): CompanionApplication =
        CompanionApplication.submit(mockk<Post>(relaxed = true), mockk<User>(relaxed = true), note, APPLIED_AT)

    init {
        given("새로 제출한 신청은") {
            `when`("상태를 확인하면") {
                then("PENDING이고 신청 시각이 상태 변경 시각이며 파티장만 안 읽은 상태다") {
                    val application = submit()

                    application.status shouldBe ApplicationStatus.PENDING
                    application.isPending() shouldBe true
                    application.note shouldBe NOTE
                    application.appliedAt shouldBe APPLIED_AT
                    application.statusChangedAt shouldBe APPLIED_AT
                    application.hostRead shouldBe false
                    application.applicantRead shouldBe true
                }
            }
        }

        given("대기 중인 신청을 결정할 때") {
            `when`("accept()를 호출하면") {
                then("ACCEPTED가 되고 결정 시각이 기록되며 신청자의 안읽음 표시가 켜진다") {
                    val application = submit()

                    application.accept(DECIDED_AT)

                    application.status shouldBe ApplicationStatus.ACCEPTED
                    application.statusChangedAt shouldBe DECIDED_AT
                    application.appliedAt shouldBe APPLIED_AT
                    application.applicantRead shouldBe false
                }
            }

            `when`("reject()를 호출하면") {
                then("REJECTED가 되고 결정 시각이 기록되며 신청자의 안읽음 표시가 켜진다") {
                    val application = submit()

                    application.reject(DECIDED_AT)

                    application.status shouldBe ApplicationStatus.REJECTED
                    application.statusChangedAt shouldBe DECIDED_AT
                    application.applicantRead shouldBe false
                }
            }
        }

        given("대기 중인 신청을 취소할 때") {
            `when`("cancel()을 호출하면") {
                then("CANCELLED가 되고 취소 시각만 기록되며 메모, 신청 시각, 읽음 표시는 그대로다") {
                    val application = submit()
                    application.cancel(DECIDED_AT)

                    application.status shouldBe ApplicationStatus.CANCELLED
                    application.statusChangedAt shouldBe DECIDED_AT
                    application.note shouldBe NOTE
                    application.appliedAt shouldBe APPLIED_AT
                    application.hostRead shouldBe false
                    application.applicantRead shouldBe true
                }
            }
        }

        given("읽음 표시를 바꿀 때") {
            `when`("markHostRead()를 호출하면") {
                then("파티장 읽음이 켜진다") {
                    val application = submit()

                    application.markHostRead()

                    application.hostRead shouldBe true
                }
            }

            `when`("파티장이 바뀌어 markHostUnread()를 호출하면") {
                then("파티장 읽음이 꺼진다") {
                    val application = submit()
                    application.markHostRead()

                    application.markHostUnread()

                    application.hostRead shouldBe false
                }
            }

            `when`("결정된 신청에 markApplicantRead()를 호출하면") {
                then("신청자 읽음이 켜진다") {
                    val application = submit()
                    application.reject(DECIDED_AT)

                    application.markApplicantRead()

                    application.applicantRead shouldBe true
                }
            }
        }
    }

    private companion object {
        const val NOTE = "같이 가요"
        val APPLIED_AT: Instant = Instant.parse("2026-12-06T01:00:00Z")
        val DECIDED_AT: Instant = Instant.parse("2026-12-06T02:00:00Z")
    }
}
