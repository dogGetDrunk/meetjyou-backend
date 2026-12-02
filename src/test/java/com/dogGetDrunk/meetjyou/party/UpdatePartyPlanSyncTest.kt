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
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import java.util.UUID

/** The party owns the plan link; its post follows it under the party -> post lock order. */
class UpdatePartyPlanSyncTest : BehaviorSpec() {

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

        given("AT-003-4 파티 정보 수정에 planUuid가 오면") {
            `when`("본인 계획서로 교체하면") {
                then("파티를 잠근 뒤 모집글을 잠그고, 모집글 plan이 파티를 따른다") {
                    val newPlan = PlanFixtures.plan(owner = host)
                    every { planRepository.findByUuid(newPlan.uuid) } returns newPlan

                    sut.updatePartyInfo(party.uuid, request(party, newPlan.uuid))

                    verifyOrder {
                        partyRepository.lockByUuid(party.uuid)
                        postRepository.lockByUuid(post.uuid)
                    }
                    party.plan shouldBe newPlan
                    post.plan shouldBe newPlan
                    post.isPlanPublic shouldBe false
                }
            }

            `when`("모집글이 공개로 연결된 상태에서 다른 계획서로 바꾸면") {
                then("공개 여부는 유지된다") {
                    val oldPlan = PlanFixtures.plan(owner = host)
                    val newPlan = PlanFixtures.plan(owner = host)
                    party.plan = oldPlan
                    post.plan = oldPlan
                    post.isPlanPublic = true
                    every { planRepository.findByUuid(newPlan.uuid) } returns newPlan

                    sut.updatePartyInfo(party.uuid, request(party, newPlan.uuid))

                    post.plan shouldBe newPlan
                    post.isPlanPublic shouldBe true
                }
            }

            `when`("같은 계획서를 다시 보내면") {
                then("모집글을 잠그지 않고 연결을 유지한다") {
                    val existingPlan = PlanFixtures.plan(owner = host)
                    party.plan = existingPlan
                    post.plan = existingPlan

                    sut.updatePartyInfo(party.uuid, request(party, existingPlan.uuid))

                    verify(exactly = 0) { postRepository.lockByUuid(any()) }
                    party.plan shouldBe existingPlan
                    post.plan shouldBe existingPlan
                }
            }

            `when`("planUuid가 null이면") {
                then("파티와 모집글의 plan이 함께 해제되고 공개 여부도 비운다") {
                    val existingPlan = PlanFixtures.plan(owner = host)
                    party.plan = existingPlan
                    post.plan = existingPlan
                    post.isPlanPublic = true

                    sut.updatePartyInfo(party.uuid, request(party, null))

                    party.plan shouldBe null
                    post.plan shouldBe null
                    post.isPlanPublic shouldBe null
                }
            }

            `when`("파티에 모집글이 없으면") {
                then("파티 plan만 바뀐다") {
                    val newPlan = PlanFixtures.plan(owner = host)
                    every { planRepository.findByUuid(newPlan.uuid) } returns newPlan
                    every { postRepository.findUuidByPartyUuid(party.uuid) } returns null

                    sut.updatePartyInfo(party.uuid, request(party, newPlan.uuid))

                    party.plan shouldBe newPlan
                    verify(exactly = 0) { postRepository.lockByUuid(any()) }
                }
            }
        }
    }
}
