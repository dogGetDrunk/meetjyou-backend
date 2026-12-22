package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.application.PostApplicationStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher

/** Post responses' `myApplicationStatus`: the viewer's standing per party, from two batch queries. */
class ViewerApplicationStatusesTest : BehaviorSpec() {

    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val companionApplicationRepository = mockk<CompanionApplicationRepository>(relaxed = true)
    private val sut = CompanionService(
        mockk<PostRepository>(relaxed = true),
        CompanionPlanTestDoubles.noPlanReader(), mockk<ChatRoomRepository>(relaxed = true),
        mockk<ChatParticipantService>(relaxed = true), mockk<ChatRoomEventBroadcaster>(relaxed = true),
        companionMemberRepository, companionApplicationRepository, mockk<ApplicationInboxRepository>(relaxed = true),
        mockk<UserRepository>(relaxed = true), mockk<ApplicationEventPublisher>(relaxed = true),
        mockk<CurrentUserProvider>(relaxed = true), PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        given("가입한 파티, 탈퇴한 파티, 거절된 파티, 수락만 남은 파티, 관계없는 파티를 함께 조회하면") {
            val viewer = UserFixtures.user()
            val joined = NotificationCenterFixtures.party("joined")
            val left = NotificationCenterFixtures.party("left")
            val rejected = NotificationCenterFixtures.party("rejected")
            val acceptedOnly = NotificationCenterFixtures.party("accepted")
            val unrelated = NotificationCenterFixtures.party("unrelated")
            val partyUuids = listOf(joined, left, rejected, acceptedOnly, unrelated).map { it.legacyPartyUuid }

            every {
                companionMemberRepository.findAllByPostLegacyPartyUuidInAndUserUuid(partyUuids, viewer.uuid)
            } returns listOf(
                NotificationCenterFixtures.memberCompanionMember(joined, viewer),
                NotificationCenterFixtures.memberCompanionMember(left, viewer).also { it.leave() },
            )
            every {
                companionApplicationRepository.findLatestByApplicantUuidAndPartyUuidIn(viewer.uuid, partyUuids)
            } returns listOf(
                NotificationCenterFixtures.pendingApplication(joined, viewer).also { it.accept() },
                NotificationCenterFixtures.pendingApplication(left, viewer).also { it.accept() },
                NotificationCenterFixtures.pendingApplication(rejected, viewer).also { it.reject() },
                NotificationCenterFixtures.pendingApplication(acceptedOnly, viewer).also { it.accept() },
            )

            `when`("viewerApplicationStatuses를 부르면") {
                then("멤버십이 있으면 그 상태, 없으면 최근 신청 상태이고 보여 줄 것이 없는 파티는 빠진다") {
                    sut.viewerApplicationStatuses(partyUuids, viewer.uuid) shouldBe mapOf(
                        joined.legacyPartyUuid to PostApplicationStatus.JOINED,
                        left.legacyPartyUuid to PostApplicationStatus.LEFT,
                        rejected.legacyPartyUuid to PostApplicationStatus.REJECTED,
                    )
                }

                then("파티 수와 무관하게 멤버십과 신청을 한 번씩만 조회한다") {
                    sut.viewerApplicationStatuses(partyUuids, viewer.uuid)

                    verify(exactly = 1) {
                        companionMemberRepository.findAllByPostLegacyPartyUuidInAndUserUuid(any(), any())
                    }
                    verify(exactly = 1) {
                        companionApplicationRepository.findLatestByApplicantUuidAndPartyUuidIn(any(), any())
                    }
                }
            }
        }
    }
}
