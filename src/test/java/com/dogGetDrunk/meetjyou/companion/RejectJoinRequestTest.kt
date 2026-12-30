package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher

class RejectJoinRequestTest : BehaviorSpec() {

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

        given("rejectJoinRequest 호출 시") {
            val host = UserFixtures.user()
            val applicant = UserFixtures.user(email = "app@test.com", nickname = "applicant", externalId = "ext2")
            val post = NotificationCenterFixtures.party()
            val hostMembership = NotificationCenterFixtures.hostCompanionMember(post, host)

            beforeEach {
                every { currentUserProvider.uuid } returns host.uuid
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                } returns hostMembership
            }

            fun givenLatest(application: CompanionApplication): CompanionApplication {
                every {
                    companionApplicationRepository.findLatestNotCancelled(
                        post.legacyPartyUuid, applicant.uuid,
                    )
                } returns application
                every { companionApplicationRepository.lockById(application.id) } returns application
                return application
            }

            `when`("PENDING 상태의 신청을 거절하면") {
                then("REJECTED로 전이되고 그 신청 id가 든 dedup 키로 알림 이벤트가 발행된다") {
                    val pending = givenLatest(
                        NotificationCenterFixtures.pendingApplication(post, applicant, id = LARGE_APPLICATION_ID),
                    )

                    sut.rejectJoinRequest(post.legacyPartyUuid, applicant.uuid)

                    pending.status shouldBe ApplicationStatus.REJECTED
                    val event = slot<Any>()
                    verify(exactly = 1) { publisher.publishEvent(capture(event)) }
                    // Per application: a re-application is a new row, so its rejection is not deduped away.
                    val dedupKey = (event.captured as NotificationEvent).payload.dedupKey ?: error("dedupKey missing")
                    dedupKey shouldBe "join_rejected:${post.legacyPartyUuid}:${applicant.uuid}:$LARGE_APPLICATION_ID"
                    dedupKey.length shouldBeLessThanOrEqual DEDUP_KEY_MAX_LENGTH
                }
            }

            `when`("이미 REJECTED 상태인 신청을 재거절 시도하면(응답 유실 재시도)") {
                then("예외 없이 조용히 종료하고 알림을 재발행하지 않는다") {
                    givenLatest(
                        NotificationCenterFixtures.pendingApplication(post, applicant, id = 1).also { it.reject() },
                    )

                    sut.rejectJoinRequest(post.legacyPartyUuid, applicant.uuid)

                    verify(exactly = 0) { publisher.publishEvent(any<Any>()) }
                }
            }

            `when`("수락된 신청을 거절 시도하면(멤버가 남아 있든 나갔든)") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    givenLatest(
                        NotificationCenterFixtures.pendingApplication(post, applicant, id = 1).also { it.accept() },
                    )

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.rejectJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                }
            }

            `when`("신청을 읽은 뒤 잠글 때 신청자가 먼저 취소했으면") {
                then("PartyJoinRequestNotFoundException을 던지고 거절로 바꾸지도 알리지도 않는다") {
                    val cancelled = givenLatest(
                        NotificationCenterFixtures.pendingApplication(post, applicant, id = 1).also { it.cancel() },
                    )

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.rejectJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                    cancelled.status shouldBe ApplicationStatus.CANCELLED
                    verify(exactly = 0) { publisher.publishEvent(any<Any>()) }
                }
            }

            `when`("신청이 없으면") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    every {
                        companionApplicationRepository.findLatestNotCancelled(
                            post.legacyPartyUuid, applicant.uuid,
                        )
                    } returns null

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.rejectJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                }
            }
        }
    }

    private companion object {
        const val DEDUP_KEY_MAX_LENGTH = 100 // notification_outbox.dedup_key VARCHAR(100)
        const val LARGE_APPLICATION_ID = 9_999_999_999L // ten digits still fit the key
    }
}
