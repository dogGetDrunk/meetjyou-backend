package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinAlreadyMemberException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinBannedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinCancelledCooldownException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinReapplyExhaustedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRejectedCooldownException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.MockKMatcherScope
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import org.springframework.test.util.ReflectionTestUtils
import java.time.Instant
import java.time.temporal.ChronoUnit

class RequestJoinPartyTest : BehaviorSpec() {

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

    init {
        beforeEach { clearAllMocks() }

        given("requestJoinParty 호출 시") {
            val applicant = UserFixtures.user()
            val post = NotificationCenterFixtures.party()
            val partyUuid = post.legacyPartyUuid
            val applicantUuid = applicant.uuid

            beforeEach {
                every { currentUserProvider.uuid } returns applicantUuid
                every { postRepository.lockByLegacyPartyUuid(partyUuid) } returns post
                every { userRepository.findByUuid(applicantUuid) } returns applicant
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, applicantUuid)
                } returns null
                every { history() } returns emptyList()
            }

            fun pendingApplication(appliedAt: Instant = Instant.now()) =
                NotificationCenterFixtures.pendingApplication(post, applicant, id = PENDING_ID, appliedAt = appliedAt)

            fun givenHost() {
                val host = UserFixtures.user(email = "host@test.com", nickname = "host", externalId = "host-ext")
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndRole(partyUuid, CompanionRole.HOST)
                } returns NotificationCenterFixtures.hostCompanionMember(post, host)
            }

            fun publishedPayload(): NotificationPayload {
                val event = slot<Any>()
                verify(exactly = 1) { publisher.publishEvent(capture(event)) }
                return (event.captured as NotificationEvent).payload
            }

            `when`("신청 이력이 없으면") {
                then("PENDING 신청 행이 새로 저장된다") {
                    every { companionApplicationRepository.save(any()) } answers { firstArg() }

                    val response = sut.requestJoinParty(partyUuid, "hi")

                    response.status shouldBe "PENDING"
                    val saved = slot<CompanionApplication>()
                    verify(exactly = 1) { companionApplicationRepository.save(capture(saved)) }
                    saved.captured.status shouldBe ApplicationStatus.PENDING
                    saved.captured.note shouldBe "hi"
                }

                // A FOR UPDATE that matches no row gap-locks the applicant index and deadlocks first
                // applications to other parties; the post lock alone decides (spec C-r1-01).
                then("파티만 행 잠금으로 읽고 신청 테이블은 잠그지 않는다") {
                    every { companionApplicationRepository.save(any()) } answers { firstArg() }

                    sut.requestJoinParty(partyUuid, "hi")

                    verify(exactly = 1) { postRepository.lockByLegacyPartyUuid(partyUuid) }
                    verify(exactly = 0) { postRepository.findByLegacyPartyUuid(any()) }
                    verify(exactly = 0) { companionApplicationRepository.lockById(any()) }
                }
            }

            `when`("이미 PENDING 상태인 신청을 다시 제출하면(응답 유실 재시도)") {
                then("예외 없이 동일한 PENDING 응답을 반환하고 새 행을 만들지 않으며 신청 시각도 그대로다") {
                    val pending = pendingApplication(appliedAt = EARLIER_APPLICATION)
                    every { history() } returns listOf(pending)

                    val response = sut.requestJoinParty(partyUuid, "hi")

                    response.status shouldBe "PENDING"
                    verify(exactly = 0) { companionApplicationRepository.save(any()) }
                    pending.appliedAt shouldBe EARLIER_APPLICATION
                }

                // The push carries the application's time, not a fresh clock read: the fixed past
                // instant tells them apart regardless of clock or column precision. The dedupKey names
                // the same application, so the outbox drops the repeat.
                then("호스트 알림의 appliedAt, requestedAt은 신청 시각이고 dedupKey는 같은 신청 id다") {
                    givenHost()
                    every { history() } returns listOf(pendingApplication(appliedAt = EARLIER_APPLICATION))

                    sut.requestJoinParty(partyUuid, "hi")

                    val payload = publishedPayload()
                    payload.data["appliedAt"] shouldBe EARLIER_APPLICATION.toString()
                    payload.data["requestedAt"] shouldBe EARLIER_APPLICATION.toString()
                    payload.dedupKey shouldBe "join_request:$partyUuid:$applicantUuid:$PENDING_ID"
                }
            }

            `when`("거절된 지 3일이 지난 신청자가 다시 신청하면") {
                then("이전 신청은 그대로 두고 새 PENDING 행을 저장하며 알림 dedupKey도 새 신청 기준이다") {
                    givenHost()
                    val rejected = pendingApplication(appliedAt = EARLIER_APPLICATION)
                    rejected.reject(Instant.now().minus(REJECTION_AGE_HOURS, ChronoUnit.HOURS))
                    every { history() } returns listOf(rejected)
                    every { companionApplicationRepository.save(any()) } answers {
                        firstArg<CompanionApplication>().also { ReflectionTestUtils.setField(it, "id", NEW_ID) }
                    }

                    sut.requestJoinParty(partyUuid, "again")

                    val saved = slot<CompanionApplication>()
                    verify(exactly = 1) { companionApplicationRepository.save(capture(saved)) }
                    saved.captured.status shouldBe ApplicationStatus.PENDING
                    saved.captured.note shouldBe "again"
                    saved.captured.appliedAt shouldNotBe EARLIER_APPLICATION
                    rejected.status shouldBe ApplicationStatus.REJECTED
                    rejected.appliedAt shouldBe EARLIER_APPLICATION
                    publishedPayload().dedupKey shouldBe "join_request:$partyUuid:$applicantUuid:$NEW_ID"
                }
            }

            `when`("거절된 지 3일이 안 된 신청자가 다시 신청하면") {
                then("PartyJoinRejectedCooldownException을 던지고 새 행을 만들지 않는다") {
                    val rejected = pendingApplication()
                    rejected.reject(Instant.now().minus(1, ChronoUnit.HOURS))
                    every { history() } returns listOf(rejected)

                    shouldThrow<PartyJoinRejectedCooldownException> {
                        sut.requestJoinParty(partyUuid, "again")
                    }
                    verify(exactly = 0) { companionApplicationRepository.save(any()) }
                }
            }

            `when`("취소한 지 30분이 안 된 신청자가 다시 신청하면") {
                then("PartyJoinCancelledCooldownException을 던지고 새 행도 알림도 만들지 않는다") {
                    val cancelled = pendingApplication()
                    cancelled.cancel(Instant.now().minus(29, ChronoUnit.MINUTES))
                    every { history() } returns listOf(cancelled)

                    shouldThrow<PartyJoinCancelledCooldownException> {
                        sut.requestJoinParty(partyUuid, "again")
                    }
                    verify(exactly = 0) { companionApplicationRepository.save(any()) }
                    verify(exactly = 0) { publisher.publishEvent(any<NotificationEvent>()) }
                }
            }

            `when`("두 번 거절된 신청자가 다시 신청하면") {
                then("PartyJoinReapplyExhaustedException을 던지고 새 행도 알림도 만들지 않는다") {
                    val rejections = List(2) {
                        pendingApplication().also {
                            it.reject(Instant.now().minus(REJECTION_AGE_HOURS, ChronoUnit.HOURS))
                        }
                    }
                    every { history() } returns rejections

                    shouldThrow<PartyJoinReapplyExhaustedException> {
                        sut.requestJoinParty(partyUuid, "again")
                    }
                    verify(exactly = 0) { companionApplicationRepository.save(any()) }
                    verify(exactly = 0) { publisher.publishEvent(any<NotificationEvent>()) }
                }
            }

            `when`("이미 JOINED 상태인 유저가 신청하면") {
                then("PartyJoinAlreadyMemberException을 던진다") {
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, applicantUuid)
                    } returns NotificationCenterFixtures.memberCompanionMember(post, applicant)

                    shouldThrow<PartyJoinAlreadyMemberException> {
                        sut.requestJoinParty(partyUuid, "hi")
                    }
                }
            }

            `when`("강퇴된 유저가 신청하면") {
                then("PartyJoinBannedException을 던진다") {
                    val banned = NotificationCenterFixtures.memberCompanionMember(post, applicant).also { it.ban() }
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, applicantUuid)
                    } returns banned

                    shouldThrow<PartyJoinBannedException> {
                        sut.requestJoinParty(partyUuid, "hi")
                    }
                }
            }

            `when`("탈퇴한 멤버가 다시 신청하면") {
                then("PartyJoinNotAllowedException을 던진다") {
                    val left = NotificationCenterFixtures.memberCompanionMember(post, applicant).also { it.leave() }
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, applicantUuid)
                    } returns left

                    shouldThrow<PartyJoinNotAllowedException> {
                        sut.requestJoinParty(partyUuid, "hi")
                    }
                }
            }
        }
    }

    private fun MockKMatcherScope.history() =
        companionApplicationRepository.findAllByPostLegacyPartyUuidAndApplicantUuid(any(), any())

    private companion object {
        val EARLIER_APPLICATION: Instant = Instant.parse("2026-11-01T00:00:00Z")
        const val REJECTION_AGE_HOURS = 73L
        const val PENDING_ID = 7L
        const val NEW_ID = 8L
    }
}
