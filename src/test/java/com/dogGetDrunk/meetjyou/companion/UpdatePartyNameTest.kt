package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyNameRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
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
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import java.util.UUID

class UpdatePartyNameTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val companionPlanReader = CompanionPlanTestDoubles.noPlanReader()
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
        postRepository, companionPlanReader, chatRoomRepository,
        chatParticipantService, chatRoomEventBroadcaster, companionMemberRepository, companionApplicationRepository,
        applicationInboxRepository,
        userRepository, publisher, currentUserProvider,
            PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        // No clearAllMocks(): InstancePerLeaf already builds fresh mocks per leaf, and clearing in
        // beforeEach would wipe the stubs registered in the `when` blocks below.
        given("updatePartyName으로 파티 이름을 변경할 때") {
            val host = UserFixtures.user()
            val post = NotificationCenterFixtures.party(name = "Old name")
            val companionPlan = companionPlanReader.link(post)

            beforeEach {
                every { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) } returns post
                every { postRepository.findByLegacyPartyUuid(post.legacyPartyUuid) } returns post
            }

            `when`("HOST가 요청하면") {
                every { currentUserProvider.uuid } returns host.uuid
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                } returns
                    NotificationCenterFixtures.hostCompanionMember(post, host)

                then("이름만 바뀌고 일정·인원·목적지·연결된 계획서는 그대로다") {
                    val itinStart = post.itinStart
                    val itinFinish = post.itinFinish
                    val capacity = post.capacity
                    val destination = post.destination

                    val response = sut.updatePartyName(post.legacyPartyUuid, UpdatePartyNameRequest("New name"))

                    response.name shouldBe "New name"
                    post.title shouldBe "New name"
                    post.itinStart shouldBe itinStart
                    post.itinFinish shouldBe itinFinish
                    post.capacity shouldBe capacity
                    post.destination shouldBe destination
                    response.planUuid shouldBe companionPlan.uuid
                    verify(exactly = 1) { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) }
                    // No unlocked party read at all: one before the lock would leave a stale entity in the
                    // persistence context whose full-column flush could revert a concurrent `joined` change.
                    verify(exactly = 0) { postRepository.findByLegacyPartyUuid(any()) }
                }
            }

            `when`("HOST가 아닌 MEMBER가 요청하면") {
                val member = UserFixtures.user(
                    email = "member@test.com",
                    nickname = "member",
                    externalId = "ext-member",
                )
                every { currentUserProvider.uuid } returns member.uuid
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, member.uuid)
                } returns
                    CompanionMember(post, member, CompanionRole.MEMBER)

                then("PartyUpdateAccessDeniedException을 던지고 이름은 그대로다") {
                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.updatePartyName(post.legacyPartyUuid, UpdatePartyNameRequest("Hijacked"))
                    }
                    post.title shouldBe "Old name"
                }
            }

            `when`("파티가 이미 종료(COMPLETED)되었으면") {
                post.complete()
                every { currentUserProvider.uuid } returns host.uuid
                every {
                    companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                } returns
                    NotificationCenterFixtures.hostCompanionMember(post, host)

                then("HOST면 PartyCompletedException(409)을 던진다") {
                    shouldThrow<PartyCompletedException> {
                        sut.updatePartyName(post.legacyPartyUuid, UpdatePartyNameRequest("New name"))
                    }
                    post.title shouldBe "Old name"
                }
                then("HOST가 아니면 완료 여부보다 먼저 PartyUpdateAccessDeniedException(403)을 던진다") {
                    val member = UserFixtures.user(email = "m2@test.com", nickname = "m2", externalId = "ext-m2")
                    every { currentUserProvider.uuid } returns member.uuid
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(
                            post.legacyPartyUuid, member.uuid,
                        )
                    } returns
                        CompanionMember(post, member, CompanionRole.MEMBER)

                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.updatePartyName(post.legacyPartyUuid, UpdatePartyNameRequest("New name"))
                    }
                    post.title shouldBe "Old name"
                }
            }
        }

        given("존재하지 않는 파티의 이름을 변경하면") {
            val missingUuid = UUID.randomUUID()
            every { currentUserProvider.uuid } returns UUID.randomUUID()
            every { postRepository.lockByLegacyPartyUuid(missingUuid) } returns null

            then("PartyNotFoundException을 던진다") {
                shouldThrow<PartyNotFoundException> {
                    sut.updatePartyName(missingUuid, UpdatePartyNameRequest("New name"))
                }
            }
        }
    }
}
