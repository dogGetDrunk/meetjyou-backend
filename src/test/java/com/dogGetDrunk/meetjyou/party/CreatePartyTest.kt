package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.party.plan.PartyPlan
import com.dogGetDrunk.meetjyou.party.plan.PartyPlanLinker
import com.dogGetDrunk.meetjyou.party.plan.support.PartyPlanTestDoubles
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.party.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.support.PlanFixtures
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.Instant
import java.util.UUID

/** AT-001-1 AT-001-2: the party create branches (no plan, own plan, someone else's plan). */
class CreatePartyTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val partyPlanLinker = mockk<PartyPlanLinker>(relaxed = true)
    private val sut = PartyInfoService(
        partyRepository, mockk<PostRepository>(relaxed = true), planRepository, PartyPlanTestDoubles.noPlanReader(),
        partyPlanLinker, userPartyRepository, userRepository, chatRoomRepository, currentUserProvider,
        mockk<IdempotencyKeyService>(relaxed = true),
        PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun request(planUuid: UUID? = null) = CreatePartyRequest(
        name = "Trip", capacity = CAPACITY, itinStart = START, itinFinish = START.plusSeconds(HOUR), location = "Seoul",
        planUuid = planUuid,
    )

    init {
        val host = UserFixtures.user()
        val savedParty = slot<Party>()
        val savedMembership = slot<UserParty>()

        beforeEach {
            clearAllMocks()
            every { currentUserProvider.uuid } returns host.uuid
            every { userRepository.findByUuid(host.uuid) } returns host
            every { partyRepository.save(capture(savedParty)) } answers { firstArg() }
            every { userPartyRepository.save(capture(savedMembership)) } answers { firstArg() }
            every { chatRoomRepository.save(any<ChatRoom>()) } answers { firstArg() }
        }

        given("파티 생성 요청이 오면") {
            `when`("계획서 없이 만들면") {
                then("참여 1명인 파티, 호출자의 HOST JOINED 멤버십, 채팅방을 저장한다") {
                    val response = sut.createParty(request())

                    response.uuid shouldBe savedParty.captured.uuid
                    savedParty.captured.joined shouldBe 1
                    savedParty.captured.capacity shouldBe CAPACITY
                    response.planUuid shouldBe null
                    verify(exactly = 0) { partyPlanLinker.copyInto(any(), any()) }
                    savedMembership.captured.user shouldBe host
                    savedMembership.captured.role shouldBe PartyRole.HOST
                    savedMembership.captured.memberStatus shouldBe MemberStatus.JOINED
                    verify(exactly = 1) { chatRoomRepository.save(any<ChatRoom>()) }
                }
            }

            `when`("본인 계획서를 고르면") {
                then("저장한 파티에 그 계획서의 사본이 만들어지고 응답의 planUuid는 사본이다") {
                    val plan = PlanFixtures.plan(owner = host)
                    every { planRepository.findByUuid(plan.uuid) } returns plan
                    every { partyPlanLinker.copyInto(any(), plan) } answers {
                        PartyPlan(plan.title, plan.destination, plan.centerLat, plan.centerLng, party = firstArg())
                    }

                    val response = sut.createParty(request(plan.uuid))

                    verify(exactly = 1) { partyPlanLinker.copyInto(savedParty.captured, plan) }
                    response.planUuid shouldNotBe null
                    response.planUuid shouldNotBe plan.uuid
                }
            }

            `when`("다른 사람 계획서를 고르면") {
                then("403이고 아무것도 저장하지 않는다") {
                    val other = UserFixtures.user(email = "other@example.com", nickname = "other")
                    val plan = PlanFixtures.plan(owner = other)
                    every { planRepository.findByUuid(plan.uuid) } returns plan

                    shouldThrow<PlanUpdateAccessDeniedException> { sut.createParty(request(plan.uuid)) }

                    verify(exactly = 0) { partyRepository.save(any()) }
                    verify(exactly = 0) { userPartyRepository.save(any()) }
                    verify(exactly = 0) { chatRoomRepository.save(any<ChatRoom>()) }
                    verify(exactly = 0) { partyPlanLinker.copyInto(any(), any()) }
                }
            }
        }
    }

    companion object {
        private const val CAPACITY = 4
        private const val HOUR = 3600L
        private val START = Instant.parse("2030-05-01T00:00:00Z")
    }
}
