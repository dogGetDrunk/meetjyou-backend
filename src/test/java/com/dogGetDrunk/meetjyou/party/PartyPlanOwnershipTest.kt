package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.support.PlanFixtures
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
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
 * Switching the party plan requires owning the new plan: someone else's plan would leak through the
 * public post and GET /parties/{uuid}/plan. Re-sending the stored one does not (delegated host).
 */
class PartyPlanOwnershipTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val sut = PartyInfoService(
        partyRepository, postRepository, planRepository, userPartyRepository, mockk<UserRepository>(relaxed = true),
        mockk<ChatRoomRepository>(relaxed = true), currentUserProvider, mockk<IdempotencyKeyService>(relaxed = true),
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
            every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns
                UserParty(party, host, PartyRole.HOST)
            every { postRepository.findUuidByPartyUuid(party.uuid) } returns post.uuid
            every { postRepository.lockByUuid(post.uuid) } returns post
        }

        given("AT-003-6 파티 정보 수정에 다른 유저가 소유한 planUuid가 오면") {
            `when`("소유권 없는 계획서로 바꾸려 하면") {
                then("PlanUpdateAccessDeniedException(403)이고 파티와 모집글 plan은 그대로다") {
                    val other = UserFixtures.user(email = "other@example.com", nickname = "other")
                    val otherPlan = PlanFixtures.plan(owner = other)
                    every { planRepository.findByUuid(otherPlan.uuid) } returns otherPlan

                    shouldThrow<PlanUpdateAccessDeniedException> {
                        sut.updatePartyInfo(party.uuid, request(party, otherPlan.uuid))
                    }

                    party.plan shouldBe null
                    post.plan shouldBe null
                }
            }
        }

        given("AT-003-6 위임받은 파티장이 남의 계획서가 연결된 파티를 수정할 때") {
            `when`("저장된 같은 planUuid를 그대로 보내면") {
                then("소유권 검사 없이 다른 값 수정이 성공한다") {
                    val other = UserFixtures.user(email = "former@example.com", nickname = "former")
                    val formerHostPlan = PlanFixtures.plan(owner = other)
                    party.plan = formerHostPlan

                    sut.updatePartyInfo(party.uuid, request(party, formerHostPlan.uuid))

                    verify(exactly = 0) { planRepository.findByUuid(any()) }
                    party.plan shouldBe formerHostPlan
                }
            }
        }
    }
}
