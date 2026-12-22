package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.HostBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher

class BanMemberTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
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
        partyRepository, postRepository, CompanionPlanTestDoubles.noPlanReader(), chatRoomRepository,
        chatParticipantService, chatRoomEventBroadcaster, companionMemberRepository, companionApplicationRepository,
        applicationInboxRepository,
        userRepository, publisher, currentUserProvider,
            PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        given("banMember 호출 시") {
            val host = UserFixtures.user()
            val target = UserFixtures.user(email = "target@test.com", nickname = "target", externalId = "ext-target")
            val party = NotificationCenterFixtures.party()
            val hostMembership = NotificationCenterFixtures.hostCompanionMember(party, host)
            val targetMembership = CompanionMember(party, target, CompanionRole.MEMBER)

            beforeEach {
                every { currentUserProvider.uuid } returns host.uuid
                every { partyRepository.lockByUuid(party.uuid) } returns party
                every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns hostMembership
                every {
                    companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, target.uuid)
                } returns targetMembership
            }

            `when`("정상적으로 강퇴하면") {
                then("joined 카운터가 1 감소하고 대상은 BANNED 상태가 된다") {
                    val joinedBefore = party.joined
                    sut.banMember(party.uuid, target.uuid)

                    party.joined shouldBe joinedBefore - 1
                    targetMembership.memberStatus.name shouldBe "BANNED"
                    verify(exactly = 1) { partyRepository.lockByUuid(party.uuid) }
                }
            }

            `when`("HOST를 강퇴 시도하면") {
                then("HostBanNotAllowedException을 던지고 joined는 변하지 않는다") {
                    val otherHost =
                        UserFixtures.user(email = "host2@test.com", nickname = "host2", externalId = "ext-host2")
                    val otherHostMembership = NotificationCenterFixtures.hostCompanionMember(party, otherHost)
                    every {
                        companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, otherHost.uuid)
                    } returns otherHostMembership

                    val joinedBefore = party.joined
                    shouldThrow<HostBanNotAllowedException> {
                        sut.banMember(party.uuid, otherHost.uuid)
                    }
                    party.joined shouldBe joinedBefore
                }
            }

            `when`("이미 BANNED 상태인 대상을 재차 강퇴 시도하면(응답 유실 재시도)") {
                then("예외 없이 조용히 종료하고 joined를 다시 감소시키지 않는다") {
                    val bannedMembership = CompanionMember(party, target, CompanionRole.MEMBER).also { it.ban() }
                    every {
                        companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, target.uuid)
                    } returns bannedMembership

                    val joinedBefore = party.joined
                    sut.banMember(party.uuid, target.uuid)

                    party.joined shouldBe joinedBefore
                }
            }

            `when`("완료된 파티에서 파티장이 강퇴하면") {
                then("PartyCompletedException(409)이고 대상과 joined는 그대로다") {
                    party.complete()
                    val joinedBefore = party.joined

                    shouldThrow<PartyCompletedException> { sut.banMember(party.uuid, target.uuid) }

                    party.joined shouldBe joinedBefore
                    targetMembership.memberStatus shouldBe MemberStatus.JOINED
                }
            }

            `when`("완료된 파티에서 파티장이 아닌 사람이 강퇴하면") {
                then("완료 여부보다 권한을 먼저 보고 PartyUpdateAccessDeniedException(403)") {
                    party.complete()
                    every { currentUserProvider.uuid } returns target.uuid

                    shouldThrow<PartyUpdateAccessDeniedException> { sut.banMember(party.uuid, host.uuid) }
                }
            }
        }
    }
}
