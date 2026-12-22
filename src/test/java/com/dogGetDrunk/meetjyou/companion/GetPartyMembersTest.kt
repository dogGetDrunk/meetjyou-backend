package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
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
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import org.springframework.test.util.ReflectionTestUtils
import java.time.Instant

class GetPartyMembersTest : BehaviorSpec() {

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

        given("getPartyMembers 호출 시") {
            val host = UserFixtures.user()
            val member = UserFixtures.user(email = "member@test.com", nickname = "member", externalId = "ext2")
            val outsider = UserFixtures.user(email = "outsider@test.com", nickname = "outsider", externalId = "ext3")
            val post = NotificationCenterFixtures.party()

            `when`("요청자가 파티에 가입된 멤버인 경우") {
                then("HOST와 MEMBER를 포함한 전체 멤버 목록을 반환한다") {
                    val hostMembership = NotificationCenterFixtures.hostCompanionMember(post, host)
                    val memberMembership = CompanionMember(post, member, CompanionRole.MEMBER)
                    every { currentUserProvider.uuid } returns member.uuid
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(
                            post.legacyPartyUuid, member.uuid,
                        )
                    } returns memberMembership
                    every {
                        companionMemberRepository.findAllWithUserByPartyUuidAndMemberStatus(
                            post.legacyPartyUuid, MemberStatus.JOINED,
                        )
                    } returns listOf(hostMembership, memberMembership)

                    val result = sut.getPartyMembers(post.legacyPartyUuid)

                    result.size shouldBe 2
                    result.map { it.userUuid } shouldBe listOf(host.uuid, member.uuid)
                    result.first { it.userUuid == host.uuid }.role shouldBe CompanionRole.HOST
                }
            }

            // The list follows join (acceptance) order, not application order, while each item still
            // shows the time of the application that was accepted.
            `when`("먼저 신청했지만 늦게 수락된 멤버가 있는 경우") {
                then("합류 시각 순으로 반환하고 각 항목의 appliedAt은 수락된 신청의 시각이다") {
                    val early =
                        withId(UserFixtures.user(email = "early@test.com", nickname = "early", externalId = "e1"), 11)
                    val late =
                        withId(UserFixtures.user(email = "late@test.com", nickname = "late", externalId = "e2"), 12)
                    val hostMembership = CompanionMember(post, withId(host, 10), CompanionRole.HOST, BASE)
                    val earlyApplicantJoinedLate = CompanionMember.acceptedMember(post, early, BASE.plusSeconds(300))
                    val lateApplicantJoinedEarly = CompanionMember.acceptedMember(post, late, BASE.plusSeconds(200))
                    every { currentUserProvider.uuid } returns host.uuid
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                    } returns
                        hostMembership
                    every {
                        companionMemberRepository.findAllWithUserByPartyUuidAndMemberStatus(
                            post.legacyPartyUuid, MemberStatus.JOINED,
                        )
                    } returns listOf(earlyApplicantJoinedLate, hostMembership, lateApplicantJoinedEarly)
                    every {
                        companionApplicationRepository.findAllByPostIdInAndApplicantIdInAndStatus(
                            any(), any(), ApplicationStatus.ACCEPTED,
                        )
                    } returns listOf(
                        accepted(post, early, BASE.plusSeconds(10)),
                        accepted(post, late, BASE.plusSeconds(100)),
                    )

                    val result = sut.getPartyMembers(post.legacyPartyUuid)

                    result.map { it.userUuid } shouldBe listOf(host.uuid, late.uuid, early.uuid)
                    result.map { it.appliedAt } shouldBe listOf(BASE, BASE.plusSeconds(100), BASE.plusSeconds(10))
                    verify(exactly = 1) {
                        companionApplicationRepository.findAllByPostIdInAndApplicantIdInAndStatus(any(), any(), any())
                    }
                }
            }

            // AT-004 (unit): members are masked from the withdrawal request on (grace period and purged).
            `when`("멤버 중 탈퇴 유예 중인 회원과 완전 탈퇴한 회원이 있는 경우") {
                then("유예 중 회원과 완전 탈퇴한 회원 모두 탈퇴 문구로 가리고 사진을 숨긴다") {
                    val graced = UserFixtures.gracedUser(4)
                    val purged = UserFixtures.purgedUser(5)
                    val hostMembership = NotificationCenterFixtures.hostCompanionMember(post, host)
                    every { currentUserProvider.uuid } returns host.uuid
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                    } returns hostMembership
                    every {
                        companionMemberRepository.findAllWithUserByPartyUuidAndMemberStatus(
                            post.legacyPartyUuid, MemberStatus.JOINED,
                        )
                    } returns listOf(
                        hostMembership,
                        CompanionMember(post, graced, CompanionRole.MEMBER),
                        CompanionMember(post, purged, CompanionRole.MEMBER),
                    )

                    val byUuid = sut.getPartyMembers(post.legacyPartyUuid).associateBy { it.userUuid }

                    byUuid.getValue(graced.uuid).nickname shouldBe UserDisplay.WITHDRAWN_NICKNAME
                    byUuid.getValue(graced.uuid).hasProfileImage shouldBe false
                    byUuid.getValue(graced.uuid).isWithdrawn shouldBe true
                    byUuid.getValue(purged.uuid).nickname shouldBe UserDisplay.WITHDRAWN_NICKNAME
                    byUuid.getValue(purged.uuid).hasProfileImage shouldBe false
                    byUuid.getValue(purged.uuid).isWithdrawn shouldBe true
                    byUuid.getValue(host.uuid).isWithdrawn shouldBe false
                }
            }

            `when`("요청자가 파티 멤버가 아닌 경우") {
                then("PartyMemberAccessDeniedException을 던진다") {
                    every { currentUserProvider.uuid } returns outsider.uuid
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(
                            post.legacyPartyUuid, outsider.uuid,
                        )
                    } returns null

                    shouldThrow<PartyMemberAccessDeniedException> {
                        sut.getPartyMembers(post.legacyPartyUuid)
                    }
                }
            }

            `when`("요청자가 BANNED 상태인 경우") {
                then("PartyMemberAccessDeniedException을 던진다") {
                    val bannedMembership = CompanionMember(post, outsider, CompanionRole.MEMBER).also { it.ban() }
                    every { currentUserProvider.uuid } returns outsider.uuid
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(
                            post.legacyPartyUuid, outsider.uuid,
                        )
                    } returns bannedMembership

                    shouldThrow<PartyMemberAccessDeniedException> {
                        sut.getPartyMembers(post.legacyPartyUuid)
                    }
                }
            }
        }
    }

    private fun withId(user: User, id: Long): User {
        ReflectionTestUtils.setField(user, "id", id)
        return user
    }

    private fun accepted(post: Post, user: User, appliedAt: Instant): CompanionApplication {
        val application = CompanionApplication.submit(post, user, null, appliedAt)
        application.accept()
        return application
    }

    private companion object {
        val BASE: Instant = Instant.parse("2026-12-01T00:00:00Z")
    }
}
