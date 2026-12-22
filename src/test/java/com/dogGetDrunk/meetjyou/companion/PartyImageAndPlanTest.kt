package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.context.ApplicationEventPublisher
import java.time.Instant
import java.util.UUID

class PartyImageAndPlanTest : BehaviorSpec() {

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

    private fun party() = Post(
        itinStart = Instant.parse("2026-05-01T00:00:00Z"),
        itinFinish = Instant.parse("2026-05-05T00:00:00Z"),
        destination = "Seoul",
        joined = 1,
        capacity = 4,
        title = "Trip",
    )

    private fun hostMembership(party: Post, host: com.dogGetDrunk.meetjyou.user.User) =
        CompanionMember(party, host, CompanionRole.HOST)

    init {
        given("파티 이미지 상태 전환") {
            `when`("호스트가 이미지 업로드를 확인하면") {
                val host = UserFixtures.user()
                val party = party()
                every { postRepository.findByLegacyPartyUuid(party.legacyPartyUuid) } returns party
                every { currentUserProvider.uuid } returns host.uuid
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, host.uuid)
                } returns hostMembership(party, host)

                then("검사만 통과하고 모집글은 그대로다 (이미지의 주인은 모집글이라 확인할 상태가 없다)") {
                    val editedAt = party.lastEditedAt
                    shouldNotThrowAny { sut.confirmPartyImage(party.legacyPartyUuid) }
                    party.lastEditedAt shouldBe editedAt
                }
            }
        }

        given("완료된 파티의 이미지 쓰기") {
            val host = UserFixtures.user()
            val member = UserFixtures.user(email = "member@test.com", nickname = "member", externalId = "ext-member")
            val party = party().apply { complete() }
            every { postRepository.findByLegacyPartyUuid(party.legacyPartyUuid) } returns party
            every {
                companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, host.uuid)
            } returns
                hostMembership(party, host)
            every {
                companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, member.uuid)
            } returns
                CompanionMember(party, member, CompanionRole.MEMBER)

            `when`("파티장이 업로드를 확인하면") {
                every { currentUserProvider.uuid } returns host.uuid

                then("PartyCompletedException(409)이다") {
                    shouldThrow<PartyCompletedException> { sut.confirmPartyImage(party.legacyPartyUuid) }
                }
            }

            `when`("업로드 URL 발급이나 이미지 삭제 전 파티장 확인(requireHostedImageOwner)을 하면") {
                then("파티장은 PartyCompletedException(409)") {
                    every { currentUserProvider.uuid } returns host.uuid
                    shouldThrow<PartyCompletedException> { sut.requireHostedImageOwner(party.legacyPartyUuid) }
                }
                then("파티장이 아니면 완료 여부보다 먼저 PartyUpdateAccessDeniedException(403)") {
                    every { currentUserProvider.uuid } returns member.uuid
                    shouldThrow<PartyUpdateAccessDeniedException> { sut.requireHostedImageOwner(party.legacyPartyUuid) }
                }
            }
        }

        given("파티 종료 시") {
            `when`("파티장이 종료하면") {
                val host = UserFixtures.user()
                val party = party()
                every { postRepository.lockByLegacyPartyUuid(party.legacyPartyUuid) } returns party
                every { currentUserProvider.uuid } returns host.uuid
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, host.uuid)
                } returns hostMembership(party, host)

                then("파티 행 잠금으로 조회하고 잠금 없는 조회는 하지 않는다") {
                    sut.completeParty(party.legacyPartyUuid)
                    verify(exactly = 1) { postRepository.lockByLegacyPartyUuid(party.legacyPartyUuid) }
                    verify(exactly = 0) { postRepository.findByLegacyPartyUuid(party.legacyPartyUuid) }
                }
            }
        }
    }
}
