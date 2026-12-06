package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.partyapplication.ApplicationStatus
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplication
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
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

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val markerRepository = mockk<MarkerRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val chatParticipantService = mockk<ChatParticipantService>(relaxed = true)
    private val chatRoomEventBroadcaster = mockk<ChatRoomEventBroadcaster>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val objectMapper = ObjectMapper()
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val partyApplicationRepository = mockk<PartyApplicationRepository>(relaxed = true)
    private val applicationInboxRepository = mockk<ApplicationInboxRepository>(relaxed = true)
    private val sut = PartyService(
        partyRepository, postRepository, markerRepository, chatRoomRepository,
        chatParticipantService, chatRoomEventBroadcaster, userPartyRepository, partyApplicationRepository,
        applicationInboxRepository,
        userRepository, publisher, objectMapper, currentUserProvider,
            PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        given("rejectJoinRequest 호출 시") {
            val host = UserFixtures.user()
            val applicant = UserFixtures.user(email = "app@test.com", nickname = "applicant", externalId = "ext2")
            val party = NotificationCenterFixtures.party()
            val hostMembership = NotificationCenterFixtures.hostUserParty(party, host)

            beforeEach {
                every { currentUserProvider.uuid } returns host.uuid
                every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns hostMembership
            }

            fun givenLatest(application: PartyApplication): PartyApplication {
                every {
                    partyApplicationRepository.findFirstByPartyUuidAndApplicantUuidOrderByIdDesc(
                        party.uuid, applicant.uuid,
                    )
                } returns application
                every { partyApplicationRepository.lockById(application.id) } returns application
                return application
            }

            `when`("PENDING 상태의 신청을 거절하면") {
                then("REJECTED로 전이되고 그 신청 id가 든 dedup 키로 알림 이벤트가 발행된다") {
                    val pending = givenLatest(
                        NotificationCenterFixtures.pendingApplication(party, applicant, id = LARGE_APPLICATION_ID),
                    )

                    sut.rejectJoinRequest(party.uuid, applicant.uuid)

                    pending.status shouldBe ApplicationStatus.REJECTED
                    val event = slot<Any>()
                    verify(exactly = 1) { publisher.publishEvent(capture(event)) }
                    // Per application: a re-application is a new row, so its rejection is not deduped away.
                    val dedupKey = (event.captured as NotificationEvent).payload.dedupKey ?: error("dedupKey missing")
                    dedupKey shouldBe "join_rejected:${party.uuid}:${applicant.uuid}:$LARGE_APPLICATION_ID"
                    dedupKey.length shouldBeLessThanOrEqual DEDUP_KEY_MAX_LENGTH
                }
            }

            `when`("이미 REJECTED 상태인 신청을 재거절 시도하면(응답 유실 재시도)") {
                then("예외 없이 조용히 종료하고 알림을 재발행하지 않는다") {
                    givenLatest(
                        NotificationCenterFixtures.pendingApplication(party, applicant, id = 1).also { it.reject() },
                    )

                    sut.rejectJoinRequest(party.uuid, applicant.uuid)

                    verify(exactly = 0) { publisher.publishEvent(any<Any>()) }
                }
            }

            `when`("수락된 신청을 거절 시도하면(멤버가 남아 있든 나갔든)") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    givenLatest(
                        NotificationCenterFixtures.pendingApplication(party, applicant, id = 1).also { it.accept() },
                    )

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.rejectJoinRequest(party.uuid, applicant.uuid)
                    }
                }
            }

            `when`("신청이 없으면") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    every {
                        partyApplicationRepository.findFirstByPartyUuidAndApplicantUuidOrderByIdDesc(
                            party.uuid, applicant.uuid,
                        )
                    } returns null

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.rejectJoinRequest(party.uuid, applicant.uuid)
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
