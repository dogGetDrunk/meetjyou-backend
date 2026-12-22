package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.context.ApplicationEventPublisher
import org.springframework.test.util.ReflectionTestUtils
import java.time.Instant

/** AT-001: completing a party rejects its pending requests and notifies only those applicants (G11). */
class CompletePartyAutoRejectTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val chatParticipantService = mockk<ChatParticipantService>(relaxed = true)
    private val chatRoomEventBroadcaster = mockk<ChatRoomEventBroadcaster>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val companionApplicationRepository = mockk<CompanionApplicationRepository>(relaxed = true)
    private val applicationInboxRepository = mockk<ApplicationInboxRepository>(relaxed = true)
    private val sut = CompanionService(
        postRepository, CompanionPlanTestDoubles.noPlanReader(), chatRoomRepository,
        chatParticipantService, chatRoomEventBroadcaster, companionMemberRepository, companionApplicationRepository,
        applicationInboxRepository,
        userRepository, publisher, currentUserProvider,
        PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun user(i: Int): User {
        val user = UserFixtures.user(
            email = UserFixtures.email(i), nickname = UserFixtures.nickname(i), externalId = UserFixtures.externalId(i),
        )
        ReflectionTestUtils.setField(user, "id", i.toLong())
        return user
    }

    private fun publishedEvents(): List<NotificationEvent> {
        val events = mutableListOf<Any>()
        verify { publisher.publishEvent(capture(events)) }
        return events.filterIsInstance<NotificationEvent>()
    }

    init {
        beforeEach { clearAllMocks() }

        given("대기 신청 2건, 파티원 1명, 이미 거절된 신청 1건이 있는 파티를 완료할 때") {
            val host = user(HOST_ID)
            val member = user(MEMBER_ID)
            val applicantA = user(APPLICANT_A_ID)
            val applicantB = user(APPLICANT_B_ID)
            val rejectedUser = user(REJECTED_ID)
            val post = NotificationCenterFixtures.party()
            val hostMembership = CompanionMember(post, host, CompanionRole.HOST)
            val memberMembership = CompanionMember(post, member, CompanionRole.MEMBER)
            lateinit var pendingA: CompanionApplication
            lateinit var pendingB: CompanionApplication
            lateinit var rejected: CompanionApplication
            val pendingSince = Instant.now().minusSeconds(PENDING_AGE_SECONDS)

            // Fresh rows per leaf: the spec instance is reused, and these rows are mutated by the run.
            beforeEach {
                pendingA =
                    NotificationCenterFixtures.pendingApplication(post, applicantA, id = 31, appliedAt = pendingSince)
                pendingB =
                    NotificationCenterFixtures.pendingApplication(post, applicantB, id = 32, appliedAt = pendingSince)
                rejected =
                    NotificationCenterFixtures.pendingApplication(post, rejectedUser, id = 33).also { it.reject() }
                every { currentUserProvider.uuid } returns host.uuid
                every { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) } returns post
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                } returns hostMembership
                every {
                    companionApplicationRepository.lockAllByPartyUuidAndStatus(
                        post.legacyPartyUuid, ApplicationStatus.PENDING,
                    )
                } returns listOf(pendingA, pendingB)
                every { userRepository.findAllById(any()) } returns listOf(applicantA, applicantB)
            }

            `when`("completeParty를 호출하면") {
                then("대기 신청만 REJECTED가 되고 거절 시각과 신청자 읽음 표시가 바뀐다") {
                    pendingA.markApplicantRead()
                    pendingB.markApplicantRead()

                    sut.completeParty(post.legacyPartyUuid)

                    pendingA.status shouldBe ApplicationStatus.REJECTED
                    pendingB.status shouldBe ApplicationStatus.REJECTED
                    (pendingA.statusChangedAt > pendingSince) shouldBe true
                    pendingA.applicantRead shouldBe false
                    pendingB.applicantRead shouldBe false
                    hostMembership.memberStatus shouldBe MemberStatus.JOINED
                    memberMembership.memberStatus shouldBe MemberStatus.JOINED
                    rejected.status shouldBe ApplicationStatus.REJECTED
                }

                then("두 신청자에게만 자동 거절 알림이 한 건씩 발행된다") {
                    sut.completeParty(post.legacyPartyUuid)

                    val events = publishedEvents()
                    events.map { it.userUuid } shouldContainExactlyInAnyOrder listOf(applicantA.uuid, applicantB.uuid)
                    events.map { it.payload.type }.toSet() shouldBe setOf(NotificationType.PARTY_JOIN_AUTO_REJECTED)
                    events.first { it.userUuid == applicantA.uuid }.payload.dedupKey shouldBe
                        "join_rejected:${post.legacyPartyUuid}:${applicantA.uuid}:${pendingA.id}"
                }

                then("파티 행을 먼저 잠그고 대기 행은 한 번의 잠금 조회로 읽는다") {
                    sut.completeParty(post.legacyPartyUuid)

                    verifyOrder {
                        postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid)
                        companionApplicationRepository.lockAllByPartyUuidAndStatus(
                            post.legacyPartyUuid, ApplicationStatus.PENDING,
                        )
                    }
                    verify(exactly = 1) {
                        companionApplicationRepository.lockAllByPartyUuidAndStatus(
                            post.legacyPartyUuid, ApplicationStatus.PENDING,
                        )
                    }
                    verify(exactly = 1) { userRepository.findAllById(any()) }
                }
            }
        }

        given("대기 신청이 없는 파티를 완료할 때") {
            val host = user(HOST_ID)
            val post = NotificationCenterFixtures.party()

            beforeEach {
                every { currentUserProvider.uuid } returns host.uuid
                every { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) } returns post
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                } returns CompanionMember(post, host, CompanionRole.HOST)
                every {
                    companionApplicationRepository.lockAllByPartyUuidAndStatus(
                        post.legacyPartyUuid, ApplicationStatus.PENDING,
                    )
                } returns emptyList()
            }

            `when`("completeParty를 호출하면") {
                then("알림을 발행하지 않고 신청자 조회도 하지 않는다") {
                    sut.completeParty(post.legacyPartyUuid)

                    verify(exactly = 0) { publisher.publishEvent(any<Any>()) }
                    verify(exactly = 0) { userRepository.findAllById(any()) }
                }
            }
        }

        given("이미 완료된 파티에 완료를 다시 요청할 때(응답 유실 재시도)") {
            val host = user(HOST_ID)
            val post = NotificationCenterFixtures.party().also { it.complete() }

            beforeEach {
                every { currentUserProvider.uuid } returns host.uuid
                every { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) } returns post
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                } returns CompanionMember(post, host, CompanionRole.HOST)
            }

            `when`("completeParty를 호출하면") {
                then("성공하고 대기 행 조회와 알림이 다시 일어나지 않는다") {
                    sut.completeParty(post.legacyPartyUuid)

                    verify(exactly = 0) { companionApplicationRepository.lockAllByPartyUuidAndStatus(any(), any()) }
                    verify(exactly = 0) { publisher.publishEvent(any<Any>()) }
                }
            }
        }
    }

    private companion object {
        const val HOST_ID = 1
        const val MEMBER_ID = 2
        const val APPLICANT_A_ID = 3
        const val APPLICANT_B_ID = 4
        const val REJECTED_ID = 5
        const val PENDING_AGE_SECONDS = 3_600L
    }
}
