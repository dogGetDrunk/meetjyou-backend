package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.support.PlanFixtures
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.context.ApplicationEventPublisher
import java.time.Instant
import java.util.UUID

class PartyImageAndPlanTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val markerRepository = mockk<MarkerRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val chatParticipantService = mockk<ChatParticipantService>(relaxed = true)
    private val chatRoomEventBroadcaster = mockk<ChatRoomEventBroadcaster>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val objectMapper = ObjectMapper().findAndRegisterModules()
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val partyApplicationRepository = mockk<PartyApplicationRepository>(relaxed = true)
    private val applicationInboxRepository = mockk<ApplicationInboxRepository>(relaxed = true)
    private val sut = PartyService(
        partyRepository, postRepository, markerRepository, chatRoomRepository,
        chatParticipantService, chatRoomEventBroadcaster, userPartyRepository, partyApplicationRepository,
        applicationInboxRepository,
        userRepository, publisher, objectMapper, currentUserProvider,
            PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun party() = Party(
        itinStart = Instant.parse("2026-05-01T00:00:00Z"),
        itinFinish = Instant.parse("2026-05-05T00:00:00Z"),
        destination = "Seoul",
        joined = 1,
        capacity = 4,
        name = "Trip",
    )

    private fun hostMembership(party: Party, host: com.dogGetDrunk.meetjyou.user.User) =
        UserParty(party, host, PartyRole.HOST)

    init {
        given("파티 이미지 상태 전환") {
            `when`("호스트가 이미지 업로드를 확인하면") {
                val host = UserFixtures.user()
                val party = party()
                every { partyRepository.findByUuid(party.uuid) } returns party
                every { currentUserProvider.uuid } returns host.uuid
                every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns hostMembership(party, host)

                then("imageState가 CUSTOM으로 바뀐다") {
                    sut.confirmPartyImage(party.uuid)
                    party.imageState shouldBe PartyImageState.CUSTOM
                }
            }

            `when`("파티 이미지가 삭제되면") {
                val party = party().apply { imageState = PartyImageState.CUSTOM }
                every { partyRepository.findByUuid(party.uuid) } returns party

                then("imageState가 NONE으로 바뀌어 기본 이미지를 표시한다") {
                    sut.clearPartyImageState(party.uuid)
                    party.imageState shouldBe PartyImageState.NONE
                }
            }
        }

        given("완료된 파티의 이미지 쓰기") {
            val host = UserFixtures.user()
            val member = UserFixtures.user(email = "member@test.com", nickname = "member", externalId = "ext-member")
            val party = party().apply { complete() }
            every { partyRepository.findByUuid(party.uuid) } returns party
            every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns
                hostMembership(party, host)
            every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, member.uuid) } returns
                UserParty(party, member, PartyRole.MEMBER)

            `when`("파티장이 업로드를 확인하면") {
                every { currentUserProvider.uuid } returns host.uuid

                then("PartyCompletedException(409)이고 imageState는 그대로다") {
                    val before = party.imageState
                    shouldThrow<PartyCompletedException> { sut.confirmPartyImage(party.uuid) }
                    party.imageState shouldBe before
                }
            }

            `when`("업로드 URL 발급이나 이미지 삭제 전 파티장 확인(assertCurrentUserIsHost)을 하면") {
                then("파티장은 PartyCompletedException(409)") {
                    every { currentUserProvider.uuid } returns host.uuid
                    shouldThrow<PartyCompletedException> { sut.assertCurrentUserIsHost(party.uuid) }
                }
                then("파티장이 아니면 완료 여부보다 먼저 PartyUpdateAccessDeniedException(403)") {
                    every { currentUserProvider.uuid } returns member.uuid
                    shouldThrow<PartyUpdateAccessDeniedException> { sut.assertCurrentUserIsHost(party.uuid) }
                }
            }
        }

        given("lockPartyOfPost 호출 시") {
            val postUuid = UUID.randomUUID()

            `when`("게시글의 파티가 있으면") {
                val party = party()
                every { partyRepository.findUuidByPostUuid(postUuid) } returns party.uuid
                every { partyRepository.lockByUuid(party.uuid) } returns party

                then("파티 uuid를 스칼라로 찾은 뒤 그 파티 행을 잠근다") {
                    sut.lockPartyOfPost(postUuid)
                    verifyOrder {
                        partyRepository.findUuidByPostUuid(postUuid)
                        partyRepository.lockByUuid(party.uuid)
                    }
                }
            }

            `when`("게시글이 없으면") {
                every { partyRepository.findUuidByPostUuid(postUuid) } returns null

                then("PostNotFoundException을 던지고 잠그지 않는다") {
                    shouldThrow<PostNotFoundException> { sut.lockPartyOfPost(postUuid) }
                    verify(exactly = 0) { partyRepository.lockByUuid(any()) }
                }
            }

            `when`("파티 행이 사라졌으면") {
                val partyUuid = UUID.randomUUID()
                every { partyRepository.findUuidByPostUuid(postUuid) } returns partyUuid
                every { partyRepository.lockByUuid(partyUuid) } returns null

                then("PartyNotFoundException을 던진다") {
                    shouldThrow<PartyNotFoundException> { sut.lockPartyOfPost(postUuid) }
                }
            }
        }

        given("파티 종료 시") {
            `when`("연결된 plan이 있으면") {
                val host = UserFixtures.user()
                val party = party()
                val plan = PlanFixtures.plan(owner = host)
                val marker = PlanFixtures.marker(plan)
                party.plan = plan
                every { partyRepository.lockByUuid(party.uuid) } returns party
                every { currentUserProvider.uuid } returns host.uuid
                every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns hostMembership(party, host)
                every { markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(plan.uuid) } returns listOf(marker)

                then("planSnapshot이 JSON으로 저장된다") {
                    sut.completeParty(party.uuid)
                    party.planSnapshot shouldNotBe null
                    party.planSnapshot!!.contains(plan.destination) shouldBe true
                }

                then("파티 행 잠금으로 조회하고 잠금 없는 조회는 하지 않는다") {
                    sut.completeParty(party.uuid)
                    verify(exactly = 1) { partyRepository.lockByUuid(party.uuid) }
                    verify(exactly = 0) { partyRepository.findByUuid(party.uuid) }
                }
            }
        }
    }
}
