package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.partyapplication.ViewerApplicationStatus
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher

/** Post responses' `myApplicationStatus`: the viewer's standing per party, from two batch queries. */
class ViewerApplicationStatusesTest : BehaviorSpec() {

    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val partyApplicationRepository = mockk<PartyApplicationRepository>(relaxed = true)
    private val sut = PartyService(
        mockk<PartyRepository>(relaxed = true), mockk<PostRepository>(relaxed = true),
        mockk<MarkerRepository>(relaxed = true), mockk<ChatRoomRepository>(relaxed = true),
        mockk<ChatParticipantService>(relaxed = true), mockk<ChatRoomEventBroadcaster>(relaxed = true),
        userPartyRepository, partyApplicationRepository, mockk<ApplicationInboxRepository>(relaxed = true),
        mockk<UserRepository>(relaxed = true), mockk<ApplicationEventPublisher>(relaxed = true), ObjectMapper(),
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
            val partyUuids = listOf(joined, left, rejected, acceptedOnly, unrelated).map { it.uuid }

            every { userPartyRepository.findAllByParty_UuidInAndUser_Uuid(partyUuids, viewer.uuid) } returns listOf(
                NotificationCenterFixtures.memberUserParty(joined, viewer),
                NotificationCenterFixtures.memberUserParty(left, viewer).also { it.leave() },
            )
            every {
                partyApplicationRepository.findLatestByApplicantUuidAndPartyUuidIn(viewer.uuid, partyUuids)
            } returns listOf(
                NotificationCenterFixtures.pendingApplication(joined, viewer).also { it.accept() },
                NotificationCenterFixtures.pendingApplication(left, viewer).also { it.accept() },
                NotificationCenterFixtures.pendingApplication(rejected, viewer).also { it.reject() },
                NotificationCenterFixtures.pendingApplication(acceptedOnly, viewer).also { it.accept() },
            )

            `when`("viewerApplicationStatuses를 부르면") {
                then("멤버십이 있으면 그 상태, 없으면 최근 신청 상태이고 보여 줄 것이 없는 파티는 빠진다") {
                    sut.viewerApplicationStatuses(partyUuids, viewer.uuid) shouldBe mapOf(
                        joined.uuid to ViewerApplicationStatus.JOINED,
                        left.uuid to ViewerApplicationStatus.LEFT,
                        rejected.uuid to ViewerApplicationStatus.REJECTED,
                    )
                }

                then("파티 수와 무관하게 멤버십과 신청을 한 번씩만 조회한다") {
                    sut.viewerApplicationStatuses(partyUuids, viewer.uuid)

                    verify(exactly = 1) { userPartyRepository.findAllByParty_UuidInAndUser_Uuid(any(), any()) }
                    verify(exactly = 1) {
                        partyApplicationRepository.findLatestByApplicantUuidAndPartyUuidIn(any(), any())
                    }
                }
            }
        }
    }
}
