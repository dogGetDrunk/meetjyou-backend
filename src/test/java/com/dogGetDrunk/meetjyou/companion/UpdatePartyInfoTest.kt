package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCapacityBelowJoinedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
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
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The party-info update is the only writer of capacity, itinerary and destination (the post edit no
 * longer syncs them). Moved from UpdatePostPartySyncServiceTest with its capacity boundaries.
 */
class UpdatePartyInfoTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val idempotencyKeyService = mockk<IdempotencyKeyService>(relaxed = true)
    private val sut = CompanionInfoService(
        partyRepository, postRepository, planRepository, CompanionPlanTestDoubles.noPlanReader(),
        mockk<CompanionPlanLinker>(relaxed = true), companionMemberRepository, userRepository, chatRoomRepository,
        currentUserProvider, idempotencyKeyService, PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun request(
        capacity: Int = INITIAL_CAPACITY,
        itinStart: Instant = OLD_START,
        itinFinish: Instant = OLD_FINISH,
    ) = UpdatePartyInfoRequest(
        capacity = capacity, itinStart = itinStart, itinFinish = itinFinish, location = NEW_LOCATION,
    )

    init {
        val host = UserFixtures.user()
        val party = Party(
            itinStart = OLD_START, itinFinish = OLD_FINISH, destination = OLD_LOCATION,
            joined = JOINED, capacity = INITIAL_CAPACITY, name = "Party",
        )
        val hostMembership = CompanionMember(party, host, CompanionRole.HOST)

        beforeEach {
            clearAllMocks()
            every { currentUserProvider.uuid } returns host.uuid
            every { partyRepository.lockByUuid(party.uuid) } returns party
            every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns hostMembership
        }

        given("AT-003-3 현재 파티장이 파티 정보를 수정할 때") {
            `when`("정원과 일정 및 목적지를 바꾸면") {
                then("파티 행을 잠근 뒤 네 값을 파티에 반영한다") {
                    sut.updatePartyInfo(party.uuid, request(INCREASED_CAPACITY, NEW_START, NEW_FINISH))

                    verify(exactly = 1) { partyRepository.lockByUuid(party.uuid) }
                    verify(exactly = 0) { partyRepository.findByUuid(party.uuid) }
                    party.capacity shouldBe INCREASED_CAPACITY
                    party.itinStart shouldBe NEW_START
                    party.itinFinish shouldBe NEW_FINISH
                    party.destination shouldBe NEW_LOCATION
                    party.joined shouldBe JOINED
                }
            }

            `when`("정원을 현재 참여 인원과 같게 줄이면") {
                then("경계값을 허용한다") {
                    sut.updatePartyInfo(party.uuid, request(JOINED))
                    party.capacity shouldBe JOINED
                }
            }

            `when`("정원을 현재 참여 인원보다 작게 줄이면") {
                then("409로 거부하고 계획서 조회 전이며 아무 값도 바꾸지 않는다") {
                    shouldThrow<PartyCapacityBelowJoinedException> {
                        sut.updatePartyInfo(party.uuid, request(BELOW_JOINED, NEW_START, NEW_FINISH))
                    }
                    verify(exactly = 0) { planRepository.findByUuid(any()) }
                    party.capacity shouldBe INITIAL_CAPACITY
                    party.itinStart shouldBe OLD_START
                    party.destination shouldBe OLD_LOCATION
                }
            }
        }

        given("AT-003-5 수정할 수 없는 호출자나 파티일 때") {
            `when`("파티원(MEMBER)이 호출하면") {
                then("403이고 값이 바뀌지 않는다") {
                    val member = UserFixtures.user(email = "member@example.com", nickname = "member")
                    every { currentUserProvider.uuid } returns member.uuid
                    every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, member.uuid) } returns
                        CompanionMember(party, member, CompanionRole.MEMBER)
                    val before = party.capacity

                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.updatePartyInfo(party.uuid, request(before + 1))
                    }
                    party.capacity shouldBe before
                }
            }

            `when`("파티장 행이 JOINED가 아니면") {
                then("현재 파티장이 아니므로 403") {
                    val leftHost = CompanionMember(party, host, CompanionRole.HOST)
                    leftHost.leave()
                    every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns leftHost

                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.updatePartyInfo(party.uuid, request(INCREASED_CAPACITY))
                    }
                }
            }

            `when`("파티가 완료되었으면") {
                then("409 PARTY_COMPLETED") {
                    party.complete()
                    val before = party.capacity
                    shouldThrow<PartyCompletedException> {
                        sut.updatePartyInfo(party.uuid, request(before + 1))
                    }
                    party.capacity shouldBe before
                }
            }

            `when`("파티가 없으면") {
                then("404") {
                    val missing = UUID.randomUUID()
                    every { partyRepository.lockByUuid(missing) } returns null
                    shouldThrow<PartyNotFoundException> { sut.updatePartyInfo(missing, request()) }
                }
            }
        }

        given("AT-003-7 시작 시각 검사") {
            val pastStart = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)

            `when`("이미 시작한 여행이 저장된 시작 시각을 그대로 보내면") {
                then("과거여도 통과하고 정원을 바꿀 수 있다") {
                    party.itinStart = pastStart
                    sut.updatePartyInfo(party.uuid, request(INCREASED_CAPACITY, pastStart, OLD_FINISH))
                    party.capacity shouldBe INCREASED_CAPACITY
                }
            }

            `when`("시작 시각을 2분 넘게 과거인 다른 값으로 바꾸면") {
                then("400이고 값이 바뀌지 않는다") {
                    party.itinStart = OLD_START
                    val before = party.capacity
                    shouldThrow<InvalidInputException> {
                        sut.updatePartyInfo(party.uuid, request(before + 1, pastStart, OLD_FINISH))
                    }
                    party.itinStart shouldBe OLD_START
                    party.capacity shouldBe before
                }
            }
        }
    }

    companion object {
        private const val JOINED = 3
        private const val INITIAL_CAPACITY = 5
        private const val INCREASED_CAPACITY = 10
        private const val BELOW_JOINED = 2
        private const val OLD_LOCATION = "Busan"
        private const val NEW_LOCATION = "Jeju"
        private val OLD_START = Instant.parse("2030-05-01T00:00:00Z")
        private val OLD_FINISH = Instant.parse("2030-05-03T00:00:00Z")
        private val NEW_START = Instant.parse("2030-06-01T00:00:00Z")
        private val NEW_FINISH = Instant.parse("2030-06-05T00:00:00Z")
    }
}
