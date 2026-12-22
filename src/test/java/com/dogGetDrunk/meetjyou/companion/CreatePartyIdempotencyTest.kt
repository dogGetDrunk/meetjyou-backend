package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.idempotency.IdempotencyKeyConflictException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyScope
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.PlanRepository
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

/** AT-001-3: sequential retries with the same key, and a different body under one key. */
class CreatePartyIdempotencyTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val idempotencyKeyService = mockk<IdempotencyKeyService>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val sut = CompanionInfoService(
        postRepository, mockk<PlanRepository>(relaxed = true),
        CompanionPlanTestDoubles.noPlanReader(), mockk<CompanionPlanLinker>(relaxed = true),
        companionMemberRepository, userRepository, chatRoomRepository, currentUserProvider,
        idempotencyKeyService, PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun request() = CreatePartyRequest(
        name = "Trip", capacity = 4, itinStart = START, itinFinish = START.plusSeconds(3600), location = "Seoul",
    )

    init {
        val user = UserFixtures.user()
        val party = NotificationCenterFixtures.party()
        val chatRoom = ChatRoom(post = party)

        beforeEach {
            clearAllMocks()
            every { currentUserProvider.uuid } returns user.uuid
            every { userRepository.findByUuid(user.uuid) } returns user
            every { postRepository.save(any()) } answers { firstArg() }
            every { chatRoomRepository.save(any<ChatRoom>()) } answers { firstArg() }
            every { companionMemberRepository.save(any<CompanionMember>()) } answers { firstArg() }
        }

        given("createParty 호출 시") {
            `when`("키가 없으면") {
                then("생성하고 키 서비스와는 상호작용하지 않는다") {
                    sut.createParty(request(), null)

                    verify(exactly = 1) { postRepository.save(any()) }
                    verify(exactly = 0) { idempotencyKeyService.resolveExisting(any(), any(), any(), any()) }
                    verify(exactly = 0) { idempotencyKeyService.record(any(), any(), any(), any(), any()) }
                }
            }

            `when`("키가 있고 기존 매치가 없으면") {
                then("생성 후 CREATE_PARTY 범위로 record()를 1회 부른다") {
                    every { idempotencyKeyService.hashRequest(any()) } returns "hash-1"
                    every {
                        idempotencyKeyService.resolveExisting(IdempotencyScope.CREATE_PARTY, user, "key-1", "hash-1")
                    } returns null

                    val response = sut.createParty(request(), "key-1")

                    verify(exactly = 1) {
                        idempotencyKeyService.record(
                            IdempotencyScope.CREATE_PARTY, user, "key-1", response.uuid, "hash-1",
                        )
                    }
                }
            }

            `when`("같은 키와 같은 본문이 이미 처리됐으면") {
                then("만들지 않고 같은 파티로 응답한다") {
                    every { idempotencyKeyService.hashRequest(any()) } returns "hash-2"
                    every {
                        idempotencyKeyService.resolveExisting(IdempotencyScope.CREATE_PARTY, user, "key-2", "hash-2")
                    } returns party.legacyPartyUuid
                    every { postRepository.findByLegacyPartyUuid(party.legacyPartyUuid) } returns party
                    every { chatRoomRepository.findByPostLegacyPartyUuid(party.legacyPartyUuid) } returns chatRoom

                    sut.createParty(request(), "key-2").uuid shouldBe party.legacyPartyUuid

                    verify(exactly = 0) { postRepository.save(any()) }
                    verify(exactly = 0) { idempotencyKeyService.record(any(), any(), any(), any(), any()) }
                }
            }

            `when`("같은 키에 다른 본문이면") {
                then("409 예외이고 만들지 않는다") {
                    every { idempotencyKeyService.hashRequest(any()) } returns "hash-3"
                    every {
                        idempotencyKeyService.resolveExisting(IdempotencyScope.CREATE_PARTY, user, "key-3", "hash-3")
                    } throws IdempotencyKeyConflictException("key-3")

                    shouldThrow<IdempotencyKeyConflictException> { sut.createParty(request(), "key-3") }

                    verify(exactly = 0) { postRepository.save(any()) }
                }
            }
        }
    }

    companion object {
        private val START = Instant.parse("2030-05-01T00:00:00Z")
    }
}
