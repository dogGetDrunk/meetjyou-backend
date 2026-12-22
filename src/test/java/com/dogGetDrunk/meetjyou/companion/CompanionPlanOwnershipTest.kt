package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.support.FakeCompanionPlanReader
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.support.PlanFixtures
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanUpdateAccessDeniedException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID

/**
 * Linking a plan to a party requires owning it: its copy would show someone else's plan through the
 * public post and GET /parties/{uuid}/plan. A party plan uuid is not a personal plan (404).
 * Re-sending the party's own plan uuid keeps it with no check (delegated host).
 */
class CompanionPlanOwnershipTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val companionPlanReader = FakeCompanionPlanReader()
    private val companionPlanLinker = mockk<CompanionPlanLinker>(relaxed = true)
    private val sut = CompanionInfoService(
        partyRepository, postRepository, planRepository, companionPlanReader, companionPlanLinker, companionMemberRepository,
        mockk<UserRepository>(relaxed = true), mockk<ChatRoomRepository>(relaxed = true), currentUserProvider,
        mockk<IdempotencyKeyService>(relaxed = true),
        PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun request(party: Party, planUuid: UUID?) = UpdatePartyInfoRequest(
        capacity = party.capacity, itinStart = party.itinStart, itinFinish = party.itinFinish,
        location = party.destination, planUuid = planUuid,
    )

    init {
        val host = UserFixtures.user()
        val party = NotificationCenterFixtures.party()
        val post = NotificationCenterFixtures.post(party, host)

        beforeEach {
            clearAllMocks()
            every { currentUserProvider.uuid } returns host.uuid
            every { partyRepository.lockByUuid(party.uuid) } returns party
            every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns
                CompanionMember(party, host, CompanionRole.HOST)
            every { postRepository.findUuidByPartyUuid(party.uuid) } returns post.uuid
            every { postRepository.lockByUuid(post.uuid) } returns post
        }

        given("AT-003-4 파티 정보 수정에 다른 유저가 소유한 planUuid가 오면") {
            `when`("소유권 없는 계획서로 바꾸려 하면") {
                then("PlanUpdateAccessDeniedException(403)이고 사본을 만들지 않으며 모집글 공개 여부는 그대로다") {
                    val other = UserFixtures.user(email = "other@example.com", nickname = "other")
                    val otherPlan = PlanFixtures.plan(owner = other)
                    every { planRepository.findByUuid(otherPlan.uuid) } returns otherPlan

                    shouldThrow<PlanUpdateAccessDeniedException> {
                        sut.updatePartyInfo(party.uuid, request(party, otherPlan.uuid))
                    }

                    verify(exactly = 0) { companionPlanLinker.copyInto(any(), any()) }
                    post.isPlanPublic shouldBe null
                }
            }
        }

        given("파티 정보 수정에 다른 파티의 계획서 uuid가 오면") {
            `when`("개인 계획서가 아닌 uuid로 바꾸려 하면") {
                then("PlanNotFoundException(404)이고 사본을 만들지 않는다") {
                    val otherParty = NotificationCenterFixtures.party()
                    val otherCompanionPlan = CompanionPlan("Plan", "Seoul", 37.5, 127.0, party = otherParty)
                    every { planRepository.findByUuid(otherCompanionPlan.uuid) } returns null

                    shouldThrow<PlanNotFoundException> {
                        sut.updatePartyInfo(party.uuid, request(party, otherCompanionPlan.uuid))
                    }

                    verify(exactly = 0) { companionPlanLinker.copyInto(any(), any()) }
                }
            }
        }

        given("AT-003-4 위임받은 파티장이 전 파티장이 연결한 계획서가 있는 파티를 수정할 때") {
            `when`("저장된 같은 planUuid를 그대로 보내면") {
                then("소유권 검사도 새 사본도 없이 다른 값 수정이 성공한다") {
                    val companionPlan = companionPlanReader.link(party)

                    val response = sut.updatePartyInfo(party.uuid, request(party, companionPlan.uuid))

                    verify(exactly = 0) { planRepository.findByUuid(any()) }
                    verify(exactly = 0) { companionPlanLinker.copyInto(any(), any()) }
                    verify(exactly = 0) { companionPlanLinker.remove(any()) }
                    response.planUuid shouldBe companionPlan.uuid
                }
            }
        }
    }
}
