package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.plan.support.FakeCompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.every
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest

// Regression tests for the party-module N+1 fixes: getAllParties / getPartiesByPlanUuid /
// getPartiesByUserUuid must go through the join-fetch repository methods, not the plain
// findAll ones that force a lazy load of party.plan per row.
class PartyQueryOptimizationTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val companionPlanReader = FakeCompanionPlanReader()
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
        partyRepository, postRepository, companionPlanReader, chatRoomRepository,
        chatParticipantService, chatRoomEventBroadcaster, companionMemberRepository, companionApplicationRepository,
        applicationInboxRepository, userRepository,
        publisher, currentUserProvider, PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        val user = UserFixtures.user()
        val party = NotificationCenterFixtures.party()
        val pageable = PageRequest.of(0, 10)

        given("전체 파티 목록 조회 시") {
            `when`("getAllParties를 호출하면") {
                then("한 페이지를 읽고 파티 계획서 uuid는 페이지 단위로 함께 채운다") {
                    val companionPlan = companionPlanReader.link(party)
                    every { partyRepository.findAll(pageable) } returns PageImpl(listOf(party))

                    val page = sut.getAllParties(pageable)

                    verify(exactly = 1) { partyRepository.findAll(pageable) }
                    page.content.single().planUuid shouldBe companionPlan.uuid
                }
            }
        }

        given("plan 기준 파티 목록 조회 시") {
            `when`("getPartiesByPlanUuid를 호출하면") {
                then("그 파티 계획서를 가진 파티를 찾는다") {
                    val companionPlan = companionPlanReader.link(party)
                    every { partyRepository.findAllByCompanionPlanUuid(companionPlan.uuid, pageable) } returns
                        PageImpl(listOf(party))

                    val page = sut.getPartiesByPlanUuid(companionPlan.uuid, pageable)

                    verify(exactly = 1) { partyRepository.findAllByCompanionPlanUuid(companionPlan.uuid, pageable) }
                    page.content.single().planUuid shouldBe companionPlan.uuid
                }
            }
        }

        given("유저 기준 파티 목록 조회 시") {
            `when`("getPartiesByUserUuid를 호출하면") {
                then("party를 JOIN FETCH하는 findAllWithPartyByUserUuid를 사용한다") {
                    val companionMember = CompanionMember(party, user, CompanionRole.MEMBER)
                    every { companionMemberRepository.findAllWithPartyByUserUuid(user.uuid, pageable) } returns PageImpl(listOf(companionMember))

                    val result = sut.getPartiesByUserUuid(user.uuid, pageable)

                    result.content.single().uuid shouldBe party.uuid
                    verify(exactly = 1) { companionMemberRepository.findAllWithPartyByUserUuid(user.uuid, pageable) }
                }
            }
        }
    }
}
