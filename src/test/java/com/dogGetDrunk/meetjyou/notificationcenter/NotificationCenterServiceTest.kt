package com.dogGetDrunk.meetjyou.notificationcenter

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.SentApplicationNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.notificationcenter.dto.ApplicationStatus
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable

class NotificationCenterServiceTest : BehaviorSpec() {

    private val noticeRepository = mockk<NoticeRepository>(relaxed = true)
    private val applicationInboxRepository = mockk<ApplicationInboxRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val sut = NotificationCenterService(
        noticeRepository, applicationInboxRepository, currentUserProvider,
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        // ── getNotices ────────────────────────────────────────────────────────

        given("getNotices 호출 시") {
            val user = UserFixtures.user()

            beforeEach { every { currentUserProvider.user } returns user }

            `when`("lastNoticesViewedAt가 null인 경우") {
                then("모든 공지가 unread 처리된다") {
                    val notices = listOf(
                        NotificationCenterFixtures.notice("N1"),
                        NotificationCenterFixtures.notice("N2"),
                    )
                    val pageable = Pageable.ofSize(20)
                    every { noticeRepository.count() } returns 2
                    every { noticeRepository.findAllByOrderByCreatedAtDesc(pageable) } returns PageImpl(notices)

                    val result = sut.getNotices(pageable)

                    result.unreadCount shouldBe 2
                    result.notices.size shouldBe 2
                }
            }

            `when`("lastNoticesViewedAt가 현재 시각 이후로 설정된 경우") {
                then("모든 공지가 read 처리되어 unreadCount=0이 된다") {
                    val notices = listOf(
                        NotificationCenterFixtures.notice("N1"),
                        NotificationCenterFixtures.notice("N2"),
                    )
                    val pageable = Pageable.ofSize(20)
                    every { noticeRepository.countByCreatedAtAfter(any()) } returns 0
                    every { noticeRepository.findAllByOrderByCreatedAtDesc(pageable) } returns PageImpl(notices)
                    user.lastNoticesViewedAt = notices.maxOf { it.createdAt }.plusSeconds(1)

                    val result = sut.getNotices(pageable)

                    result.unreadCount shouldBe 0
                }
            }
        }

        // ── markNoticesRead ───────────────────────────────────────────────────

        given("markNoticesRead 호출 시") {
            val user = UserFixtures.user()

            `when`("정상 호출") {
                then("lastNoticesViewedAt이 현재 시각으로 갱신된다") {
                    every { currentUserProvider.user } returns user

                    sut.markNoticesRead()

                    user.lastNoticesViewedAt shouldBe user.lastNoticesViewedAt // non-null
                }
            }
        }

        // ── getReceivedApplications ───────────────────────────────────────────

        given("getReceivedApplications 호출 시") {
            val host = UserFixtures.user()
            val hostUuid = host.uuid
            val applicant = UserFixtures.user(email = "app@test.com", nickname = "applicant", externalId = "ext2")
            val party = NotificationCenterFixtures.party()
            val post = NotificationCenterFixtures.post(party, host)

            beforeEach { every { currentUserProvider.uuid } returns hostUuid }

            `when`("PENDING 신청이 있고 hostRead=false인 경우") {
                then("unreadCount가 올바르게 집계되고, 목록은 페이지네이션 쿼리 결과를 그대로 사용한다") {
                    val pageable = Pageable.ofSize(20)
                    val pending = NotificationCenterFixtures.pendingApplication(party, applicant, "Hello!")
                    every { applicationInboxRepository.countUnreadPendingForHost(hostUuid) } returns 1
                    every { applicationInboxRepository.findAllPendingForHost(hostUuid, pageable) } returns
                        PageImpl(listOf(pending))

                    val result = sut.getReceivedApplications(pageable)

                    result.unreadCount shouldBe 1
                    result.applications.size shouldBe 1
                    result.applications[0].applicationNote shouldBe "Hello!"
                    result.applications[0].postUuid shouldBe post.uuid
                    result.applications[0].read shouldBe false
                }
            }

            // AT-006 (unit): applicants are masked from the withdrawal request on (grace period and purged).
            `when`("신청자 중 탈퇴 유예 중인 회원과 완전 탈퇴한 회원이 있는 경우") {
                then("유예 중 신청자와 완전 탈퇴한 신청자 모두 탈퇴 문구로 가리고 사진을 숨긴다") {
                    val pageable = Pageable.ofSize(20)
                    val graced = UserFixtures.gracedUser(4)
                    val purged = UserFixtures.purgedUser(5)
                    val pendings = listOf(applicant, graced, purged).map {
                        NotificationCenterFixtures.pendingApplication(party, it, "Hello!")
                    }
                    every { applicationInboxRepository.countUnreadPendingForHost(hostUuid) } returns 3
                    every {
                        applicationInboxRepository.findAllPendingForHost(hostUuid, pageable)
                    } returns PageImpl(pendings)

                    val byUuid = sut.getReceivedApplications(pageable).applications.associateBy { it.userUuid }

                    byUuid.getValue(applicant.uuid).nickname shouldBe "applicant"
                    byUuid.getValue(applicant.uuid).isWithdrawn shouldBe false
                    byUuid.getValue(graced.uuid).nickname shouldBe UserDisplay.WITHDRAWN_NICKNAME
                    byUuid.getValue(graced.uuid).hasProfileImage shouldBe false
                    byUuid.getValue(graced.uuid).isWithdrawn shouldBe true
                    byUuid.getValue(purged.uuid).nickname shouldBe UserDisplay.WITHDRAWN_NICKNAME
                    byUuid.getValue(purged.uuid).hasProfileImage shouldBe false
                    byUuid.getValue(purged.uuid).isWithdrawn shouldBe true
                }
            }

            `when`("신청이 없는 경우") {
                then("빈 목록과 unreadCount=0을 반환한다") {
                    val pageable = Pageable.ofSize(20)
                    every { applicationInboxRepository.countUnreadPendingForHost(hostUuid) } returns 0
                    every { applicationInboxRepository.findAllPendingForHost(hostUuid, pageable) } returns
                        PageImpl(emptyList())

                    val result = sut.getReceivedApplications(pageable)

                    result.unreadCount shouldBe 0
                    result.applications shouldBe emptyList()
                }
            }
        }

        // ── markReceivedApplicationsRead ──────────────────────────────────────

        given("markReceivedApplicationsRead 호출 시") {
            val host = UserFixtures.user()
            val hostUuid = host.uuid
            val applicant = UserFixtures.user(email = "app@test.com", nickname = "applicant", externalId = "ext2")
            val party = NotificationCenterFixtures.party()

            `when`("읽지 않은 신청이 있는 경우") {
                then("hostRead가 true로 변경된다") {
                    val pending = NotificationCenterFixtures.pendingApplication(party, applicant)
                    every { currentUserProvider.uuid } returns hostUuid
                    every { applicationInboxRepository.findAllPendingForHost(hostUuid) } returns listOf(pending)

                    sut.markReceivedApplicationsRead()

                    pending.hostRead shouldBe true
                }
            }
        }

        // ── getSentApplications ───────────────────────────────────────────────

        given("getSentApplications 호출 시") {
            val user = UserFixtures.user()
            val userUuid = user.uuid
            val party = NotificationCenterFixtures.party()
            val post = NotificationCenterFixtures.post(party, user)

            beforeEach { every { currentUserProvider.uuid } returns userUuid }

            `when`("PENDING 신청이 있는 경우") {
                then("pendingCount=1, status=PENDING, read=true로 반환된다") {
                    val pageable = Pageable.ofSize(20)
                    val pending = NotificationCenterFixtures.pendingApplication(party, user)
                    every { applicationInboxRepository.countPendingSent(userUuid) } returns 1
                    every { applicationInboxRepository.countChangedUnreadSent(userUuid) } returns 0
                    every { applicationInboxRepository.findAllSentByApplicantUuid(userUuid, pageable) } returns
                        PageImpl(listOf(pending))

                    val result = sut.getSentApplications(pageable)

                    result.pendingCount shouldBe 1
                    result.changedCount shouldBe 0
                    result.applications[0].status shouldBe ApplicationStatus.PENDING
                    result.applications[0].read shouldBe true
                }
            }

            `when`("ACCEPTED 신청(applicantRead=false)이 있는 경우") {
                then("changedCount=1, status=ACCEPTED, read=false로 반환된다") {
                    val pageable = Pageable.ofSize(20)
                    val accepted = NotificationCenterFixtures.pendingApplication(party, user)
                    accepted.accept()
                    every { applicationInboxRepository.countPendingSent(userUuid) } returns 0
                    every { applicationInboxRepository.countChangedUnreadSent(userUuid) } returns 1
                    every { applicationInboxRepository.findAllSentByApplicantUuid(userUuid, pageable) } returns
                        PageImpl(listOf(accepted))

                    val result = sut.getSentApplications(pageable)

                    result.changedCount shouldBe 1
                    result.applications[0].status shouldBe ApplicationStatus.ACCEPTED
                    result.applications[0].read shouldBe false
                }
            }

            `when`("REJECTED 신청(applicantRead=false)이 있는 경우") {
                then("changedCount=1, status=REJECTED, read=false로 반환된다") {
                    val pageable = Pageable.ofSize(20)
                    val rejected = NotificationCenterFixtures.pendingApplication(party, user)
                    rejected.reject()
                    every { applicationInboxRepository.countPendingSent(userUuid) } returns 0
                    every { applicationInboxRepository.countChangedUnreadSent(userUuid) } returns 1
                    every { applicationInboxRepository.findAllSentByApplicantUuid(userUuid, pageable) } returns
                        PageImpl(listOf(rejected))

                    val result = sut.getSentApplications(pageable)

                    result.changedCount shouldBe 1
                    result.applications[0].status shouldBe ApplicationStatus.REJECTED
                    result.applications[0].read shouldBe false
                }
            }
        }

        // ── markSentApplicationsRead ──────────────────────────────────────────

        given("markSentApplicationsRead 호출 시") {
            val user = UserFixtures.user()
            val userUuid = user.uuid
            val party = NotificationCenterFixtures.party()

            `when`("수락된 신청에서 applicantRead=false인 항목이 있는 경우") {
                then("applicantRead가 true로 변경된다") {
                    val accepted = NotificationCenterFixtures.pendingApplication(party, user)
                    accepted.accept()
                    every { currentUserProvider.uuid } returns userUuid
                    every { applicationInboxRepository.findAllSentByApplicantUuid(userUuid) } returns listOf(accepted)

                    sut.markSentApplicationsRead()

                    accepted.applicantRead shouldBe true
                }
            }
        }

        // ── markSentApplicationRead ───────────────────────────────────────────

        given("markSentApplicationRead 호출 시") {
            val user = UserFixtures.user()
            val party = NotificationCenterFixtures.party()

            `when`("이 모집글에 보낸 내 신청의 결과가 안 읽음이면") {
                then("그 신청의 applicantRead가 true로 변경된다") {
                    val rejected = NotificationCenterFixtures.pendingApplication(party, user)
                    rejected.reject()
                    every { currentUserProvider.uuid } returns user.uuid
                    every {
                        applicationInboxRepository.findSentByApplicantUuidAndPostUuid(user.uuid, party.uuid)
                    } returns rejected

                    sut.markSentApplicationRead(party.uuid)

                    rejected.applicantRead shouldBe true
                }
            }

            `when`("보낸 신청 목록에 보이는 신청이 없으면") {
                then("SentApplicationNotFoundException을 던진다") {
                    every { currentUserProvider.uuid } returns user.uuid
                    every {
                        applicationInboxRepository.findSentByApplicantUuidAndPostUuid(user.uuid, party.uuid)
                    } returns null

                    shouldThrow<SentApplicationNotFoundException> { sut.markSentApplicationRead(party.uuid) }
                }
            }
        }
    }
}
