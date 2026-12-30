package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyFullException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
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
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.Post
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
import io.mockk.slot
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher

class ApproveJoinRequestTest : BehaviorSpec() {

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

        given("approveJoinRequest 호출 시") {
            val host = UserFixtures.user()
            val applicant = UserFixtures.user(email = "app@test.com", nickname = "applicant", externalId = "ext2")
            val post = NotificationCenterFixtures.party()
            val hostMembership = NotificationCenterFixtures.hostCompanionMember(post, host)

            beforeEach {
                every { currentUserProvider.uuid } returns host.uuid
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                } returns hostMembership
                every { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) } returns post
                every { userRepository.findByUuid(applicant.uuid) } returns applicant
                every { companionMemberRepository.save(any()) } answers { firstArg() }
                every {
                    companionApplicationRepository.findLatestNotCancelled(
                        post.legacyPartyUuid, applicant.uuid,
                    )
                } returns null
            }

            fun givenLatest(application: CompanionApplication): CompanionApplication {
                every {
                    companionApplicationRepository.findLatestNotCancelled(
                        post.legacyPartyUuid, applicant.uuid,
                    )
                } returns application
                every { companionApplicationRepository.lockById(APPLICATION_ID) } returns application
                return application
            }

            fun givenAccepted(membership: CompanionMember) {
                givenLatest(
                    NotificationCenterFixtures.pendingApplication(post, applicant, id = APPLICATION_ID)
                        .also { it.accept() },
                )
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, applicant.uuid)
                } returns
                    membership
            }

            fun fullParty() = Post(
                itinStart = post.itinStart,
                itinFinish = post.itinFinish,
                destination = post.destination,
                joined = 5,
                capacity = 5,
                title = post.title,
            )

            `when`("정상적으로 승인하면") {
                then("신청이 ACCEPTED가 되고 수락 시각에 합류한 멤버 행이 생기며 joined가 1 증가하고 알림이 발행된다") {
                    val pending =
                        givenLatest(
                            NotificationCenterFixtures.pendingApplication(post, applicant, id = APPLICATION_ID),
                        )
                    every {
                        companionMemberRepository.findAllWithUserByPartyUuidAndMemberStatus(
                            post.legacyPartyUuid, MemberStatus.JOINED,
                        )
                    } returns listOf(hostMembership)

                    val joinedBefore = post.joined
                    sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)

                    post.joined shouldBe joinedBefore + 1
                    pending.status shouldBe ApplicationStatus.ACCEPTED
                    val member = slot<CompanionMember>()
                    verify(exactly = 1) { companionMemberRepository.save(capture(member)) }
                    member.captured.user shouldBe applicant
                    member.captured.role shouldBe CompanionRole.MEMBER
                    member.captured.memberStatus shouldBe MemberStatus.JOINED
                    member.captured.joinedAt shouldBe pending.statusChangedAt
                    verify(exactly = 2) { publisher.publishEvent(any<Any>()) } // applicant: JOIN_ACCEPTED, host: MEMBER_JOINED
                }
            }

            `when`("정원이 꽉 찬 파티에서 승인 시도하면") {
                then("PartyFullException을 던지고 멤버 행을 만들지 않는다") {
                    givenLatest(NotificationCenterFixtures.pendingApplication(post, applicant, id = APPLICATION_ID))
                    every { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) } returns fullParty()

                    shouldThrow<PartyFullException> {
                        sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                    verify(exactly = 0) { companionMemberRepository.save(any()) }
                }
            }

            `when`("신청이 없으면") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                }
            }

            `when`("거절된 신청을 승인 시도하면") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    givenLatest(
                        NotificationCenterFixtures.pendingApplication(post, applicant, id = APPLICATION_ID)
                            .also { it.reject() },
                    )

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                }
            }

            `when`("신청을 읽은 뒤 잠글 때 신청자가 먼저 취소했으면") {
                then("PartyJoinRequestNotFoundException을 던지고 멤버를 만들지 않는다") {
                    val cancelled = givenLatest(
                        NotificationCenterFixtures.pendingApplication(post, applicant, id = APPLICATION_ID)
                            .also { it.cancel() },
                    )

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                    cancelled.status shouldBe ApplicationStatus.CANCELLED
                    verify(exactly = 0) { companionMemberRepository.save(any()) }
                }
            }

            `when`("이미 수락된 신청을 재승인 시도하면(응답 유실 재시도)") {
                then("예외 없이 조용히 종료하고 joined 카운터와 멤버 행을 다시 만들지 않는다") {
                    givenAccepted(NotificationCenterFixtures.memberCompanionMember(post, applicant))

                    val joinedBefore = post.joined
                    sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)

                    post.joined shouldBe joinedBefore
                    verify(exactly = 0) { companionMemberRepository.save(any()) }
                    verify(exactly = 0) { publisher.publishEvent(any<Any>()) }
                }
            }

            `when`("파티 정원이 꽉 찬 상태에서 이미 수락된 신청을 재승인 시도하면") {
                then("PartyFullException 대신 예외 없이 종료된다") {
                    givenAccepted(NotificationCenterFixtures.memberCompanionMember(post, applicant))
                    every { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) } returns fullParty()

                    sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)
                }
            }

            // Before the split the member's own row was LEFT/BANNED there, which approve answered as
            // "no such request"; an accepted application must not turn that into a success.
            `when`("수락된 뒤 강퇴된 멤버의 신청을 승인 시도하면") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    givenAccepted(NotificationCenterFixtures.memberCompanionMember(post, applicant).also { it.ban() })

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                }
            }

            `when`("수락된 뒤 탈퇴한 멤버의 신청을 승인 시도하면") {
                then("PartyJoinRequestNotFoundException을 던진다") {
                    givenAccepted(NotificationCenterFixtures.memberCompanionMember(post, applicant).also { it.leave() })

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                }
            }

            `when`("호스트가 아닌 유저가 승인 시도하면") {
                then("PartyUpdateAccessDeniedException을 던진다") {
                    val nonHost = UserFixtures.user(email = "other@test.com", nickname = "other", externalId = "ext3")
                    every { currentUserProvider.uuid } returns nonHost.uuid
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(
                            post.legacyPartyUuid, nonHost.uuid,
                        )
                    } returns NotificationCenterFixtures.memberCompanionMember(post, nonHost)

                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.approveJoinRequest(post.legacyPartyUuid, applicant.uuid)
                    }
                }
            }
        }
    }

    private companion object {
        const val APPLICATION_ID = 11L
    }
}
