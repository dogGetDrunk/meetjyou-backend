package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinCancelNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.context.ApplicationEventPublisher
import java.time.Instant

class CancelJoinRequestTest : BehaviorSpec() {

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

        given("cancelJoinRequest 호출 시") {
            val user = UserFixtures.user()
            val post = NotificationCenterFixtures.party()
            val partyUuid = post.legacyPartyUuid
            val userUuid = user.uuid

            beforeEach {
                every { currentUserProvider.uuid } returns userUuid
                every { postRepository.lockByLegacyPartyUuid(partyUuid) } returns post
            }

            fun givenLatest(application: CompanionApplication?) {
                every {
                    companionApplicationRepository.findLatestNotCancelled(
                        partyUuid, userUuid,
                    )
                } returns application
                every { companionApplicationRepository.lockById(APPLICATION_ID) } returns application
            }

            `when`("PENDING 상태인 신청이 존재하는 경우") {
                then("그 신청이 취소로 바뀌고 행은 지우지 않는다") {
                    val application = NotificationCenterFixtures.pendingApplication(post, user, id = APPLICATION_ID)
                    givenLatest(application)

                    sut.cancelJoinRequest(partyUuid)

                    application.status shouldBe ApplicationStatus.CANCELLED
                    verify(exactly = 0) { companionApplicationRepository.deleteAllByIdIn(any()) }
                }
                then("파티 잠금을 신청 읽기보다 먼저 잡는다") {
                    givenLatest(NotificationCenterFixtures.pendingApplication(post, user, id = APPLICATION_ID))

                    sut.cancelJoinRequest(partyUuid)

                    verifyOrder {
                        postRepository.lockByLegacyPartyUuid(partyUuid)
                        companionApplicationRepository
                            .findLatestNotCancelled(partyUuid, userUuid)
                        companionApplicationRepository.lockById(APPLICATION_ID)
                    }
                }
            }

            `when`("파티가 종료된 경우") {
                then("PartyCompletedException을 던지고 신청을 읽지 않는다") {
                    val completed = NotificationCenterFixtures.party().also { it.complete() }
                    every { postRepository.lockByLegacyPartyUuid(partyUuid) } returns completed

                    shouldThrow<PartyCompletedException> {
                        sut.cancelJoinRequest(partyUuid)
                    }
                    verify(exactly = 0) { companionApplicationRepository.lockById(any()) }
                    verify(exactly = 0) { companionApplicationRepository.deleteAllByIdIn(any()) }
                }
            }

            `when`("파티가 없는 경우") {
                then("지금처럼 PartyJoinRequestNotFoundException을 던진다") {
                    every { postRepository.lockByLegacyPartyUuid(partyUuid) } returns null

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.cancelJoinRequest(partyUuid)
                    }
                }
            }

            `when`("신청이 존재하지 않는 경우") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    givenLatest(null)

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.cancelJoinRequest(partyUuid)
                    }
                }
            }

            `when`("신청을 읽은 뒤 동시 취소로 잠글 때 이미 지워진 경우") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    givenLatest(NotificationCenterFixtures.pendingApplication(post, user, id = APPLICATION_ID))
                    every { companionApplicationRepository.lockById(APPLICATION_ID) } returns null

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.cancelJoinRequest(partyUuid)
                    }
                }
            }

            `when`("신청을 읽은 뒤 동시 취소로 잠글 때 이미 취소된 경우") {
                then("PartyJoinRequestNotFoundException을 던지고 취소 시각을 바꾸지 않는다") {
                    val cancelled = NotificationCenterFixtures.pendingApplication(post, user, id = APPLICATION_ID)
                        .also { it.cancel(CANCELLED_AT) }
                    givenLatest(cancelled)

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.cancelJoinRequest(partyUuid)
                    }
                    cancelled.statusChangedAt shouldBe CANCELLED_AT
                }
            }

            `when`("신청이 이미 수락된 경우") {
                then("PartyJoinCancelNotAllowedException을 던지고 지우지 않는다") {
                    givenLatest(
                        NotificationCenterFixtures.pendingApplication(post, user, id = APPLICATION_ID)
                            .also { it.accept() },
                    )

                    shouldThrow<PartyJoinCancelNotAllowedException> {
                        sut.cancelJoinRequest(partyUuid)
                    }
                    verify(exactly = 0) { companionApplicationRepository.deleteAllByIdIn(any()) }
                }
            }
        }
    }

    private companion object {
        const val APPLICATION_ID = 21L
        val CANCELLED_AT: Instant = Instant.parse("2026-11-01T00:00:00Z")
    }
}
