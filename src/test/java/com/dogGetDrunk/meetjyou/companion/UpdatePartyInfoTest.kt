package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCapacityBelowJoinedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanRepository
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
import io.mockk.verify
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The party-info update is the only writer of capacity, itinerary and destination (the post edit no
 * longer syncs them). Moved from UpdatePostPartySyncServiceTest with its capacity boundaries.
 */
class UpdatePartyInfoTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val idempotencyKeyService = mockk<IdempotencyKeyService>(relaxed = true)
    private val sut = CompanionInfoService(
        postRepository, planRepository, CompanionPlanTestDoubles.noPlanReader(),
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
        val post = Post(
            itinStart = OLD_START, itinFinish = OLD_FINISH, destination = OLD_LOCATION,
            joined = JOINED, capacity = INITIAL_CAPACITY, title = "Party",
        )
        val hostMembership = CompanionMember(post, host, CompanionRole.HOST)

        beforeEach {
            clearAllMocks()
            every { currentUserProvider.uuid } returns host.uuid
            every { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) } returns post
            every {
                companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
            } returns hostMembership
        }

        given("AT-003-3 현재 파티장이 파티 정보를 수정할 때") {
            `when`("정원과 일정 및 목적지를 바꾸면") {
                then("파티 행을 잠근 뒤 네 값을 파티에 반영한다") {
                    sut.updatePartyInfo(post.legacyPartyUuid, request(INCREASED_CAPACITY, NEW_START, NEW_FINISH))

                    verify(exactly = 1) { postRepository.lockByLegacyPartyUuid(post.legacyPartyUuid) }
                    verify(exactly = 0) { postRepository.findByLegacyPartyUuid(post.legacyPartyUuid) }
                    post.capacity shouldBe INCREASED_CAPACITY
                    post.itinStart shouldBe NEW_START
                    post.itinFinish shouldBe NEW_FINISH
                    post.destination shouldBe NEW_LOCATION
                    post.joined shouldBe JOINED
                }
            }

            `when`("정원을 현재 참여 인원과 같게 줄이면") {
                then("경계값을 허용한다") {
                    sut.updatePartyInfo(post.legacyPartyUuid, request(JOINED))
                    post.capacity shouldBe JOINED
                }
            }

            `when`("정원을 현재 참여 인원보다 작게 줄이면") {
                then("409로 거부하고 계획서 조회 전이며 아무 값도 바꾸지 않는다") {
                    shouldThrow<PartyCapacityBelowJoinedException> {
                        sut.updatePartyInfo(post.legacyPartyUuid, request(BELOW_JOINED, NEW_START, NEW_FINISH))
                    }
                    verify(exactly = 0) { planRepository.findByUuid(any()) }
                    post.capacity shouldBe INITIAL_CAPACITY
                    post.itinStart shouldBe OLD_START
                    post.destination shouldBe OLD_LOCATION
                }
            }
        }

        given("AT-003-5 수정할 수 없는 호출자나 파티일 때") {
            `when`("파티원(MEMBER)이 호출하면") {
                then("403이고 값이 바뀌지 않는다") {
                    val member = UserFixtures.user(email = "member@example.com", nickname = "member")
                    every { currentUserProvider.uuid } returns member.uuid
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(
                            post.legacyPartyUuid, member.uuid,
                        )
                    } returns
                        CompanionMember(post, member, CompanionRole.MEMBER)
                    val before = post.capacity

                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.updatePartyInfo(post.legacyPartyUuid, request(before + 1))
                    }
                    post.capacity shouldBe before
                }
            }

            `when`("파티장 행이 JOINED가 아니면") {
                then("현재 파티장이 아니므로 403") {
                    val leftHost = CompanionMember(post, host, CompanionRole.HOST)
                    leftHost.leave()
                    every {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, host.uuid)
                    } returns leftHost

                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.updatePartyInfo(post.legacyPartyUuid, request(INCREASED_CAPACITY))
                    }
                }
            }

            `when`("파티가 완료되었으면") {
                then("409 PARTY_COMPLETED") {
                    post.complete()
                    val before = post.capacity
                    shouldThrow<PartyCompletedException> {
                        sut.updatePartyInfo(post.legacyPartyUuid, request(before + 1))
                    }
                    post.capacity shouldBe before
                }
            }

            `when`("파티가 없으면") {
                then("404") {
                    val missing = UUID.randomUUID()
                    every { postRepository.lockByLegacyPartyUuid(missing) } returns null
                    shouldThrow<PartyNotFoundException> { sut.updatePartyInfo(missing, request()) }
                }
            }
        }

        given("AT-003-7 시작 시각 검사") {
            val pastStart = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)

            `when`("이미 시작한 여행이 저장된 시작 시각을 그대로 보내면") {
                then("과거여도 통과하고 정원을 바꿀 수 있다") {
                    post.itinStart = pastStart
                    sut.updatePartyInfo(post.legacyPartyUuid, request(INCREASED_CAPACITY, pastStart, OLD_FINISH))
                    post.capacity shouldBe INCREASED_CAPACITY
                }
            }

            `when`("시작 시각을 2분 넘게 과거인 다른 값으로 바꾸면") {
                then("400이고 값이 바뀌지 않는다") {
                    post.itinStart = OLD_START
                    val before = post.capacity
                    shouldThrow<InvalidInputException> {
                        sut.updatePartyInfo(post.legacyPartyUuid, request(before + 1, pastStart, OLD_FINISH))
                    }
                    post.itinStart shouldBe OLD_START
                    post.capacity shouldBe before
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
