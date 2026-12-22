package com.dogGetDrunk.meetjyou.companion

import io.mockk.MockKMatcherScope
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.companion.dto.JoinRequestStatus
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable
import java.time.Instant
import java.time.temporal.ChronoUnit

class GetPendingJoinRequestsTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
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
        partyRepository, postRepository, CompanionPlanTestDoubles.noPlanReader(), chatRoomRepository,
        chatParticipantService, chatRoomEventBroadcaster, companionMemberRepository, companionApplicationRepository,
        applicationInboxRepository,
        userRepository, publisher, currentUserProvider,
            PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        given("getPendingJoinRequests 호출 시") {
            val host = UserFixtures.user()
            val applicant = UserFixtures.user(email = "app@test.com", nickname = "applicant", externalId = "ext2")
            val party = NotificationCenterFixtures.party()
            val post = NotificationCenterFixtures.post(party, host)

            `when`("PENDING 신청이 존재하는 경우") {
                then("hasProfileImage, applicationNote, postUuid가 포함된 응답을 반환한다") {
                    val hostMembership = NotificationCenterFixtures.hostCompanionMember(party, host)
                    val pending = NotificationCenterFixtures.pendingApplication(party, applicant, "Hi!")
                    every { currentUserProvider.uuid } returns host.uuid
                    every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns hostMembership
                    every { pendingQuery() } returns listOf(pending)
                    every { postRepository.findByParty_Uuid(party.uuid) } returns post

                    val result = sut.getPendingJoinRequests(party.uuid)

                    result.postUuid shouldBe post.uuid
                    result.requests.size shouldBe 1
                    result.requests[0].applicationNote shouldBe "Hi!"
                    result.requests[0].hasProfileImage shouldBe applicant.hasProfileImage
                }
            }

            `when`("대기 신청이 신청 시각과 무관한 순서로 조회되고 두 건의 신청 시각이 같으면") {
                then("신청 시각 오래된순, 같은 시각은 행 id 오름차순으로 반환한다") {
                    val hostMembership = NotificationCenterFixtures.hostCompanionMember(party, host)
                    val base = Instant.parse("2026-12-01T00:00:00Z")
                    val latest = pendingAt(party, "latest", base.plus(2, ChronoUnit.HOURS), id = 1L)
                    val tiedLater = pendingAt(party, "tied-later", base, id = 7L)
                    val tiedEarlier = pendingAt(party, "tied-earlier", base, id = 3L)
                    val oldest = pendingAt(party, "oldest", base.minus(1, ChronoUnit.HOURS), id = 9L)
                    every { currentUserProvider.uuid } returns host.uuid
                    every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns hostMembership
                    every { pendingQuery() } returns listOf(latest, tiedLater, oldest, tiedEarlier)

                    val requests = sut.getPendingJoinRequests(party.uuid).requests

                    val expected = listOf(oldest, tiedEarlier, tiedLater, latest)
                    requests.map { it.userUuid } shouldBe expected.map { it.applicant.uuid }
                    requests.map { it.appliedAt } shouldBe expected.map { it.appliedAt }
                }
            }

            // AT-005 (unit): applicants are masked from the withdrawal request on (grace period and purged).
            `when`("신청자 중 탈퇴 유예 중인 회원과 완전 탈퇴한 회원이 있는 경우") {
                then("유예 중 신청자와 완전 탈퇴한 신청자 모두 탈퇴 문구로 가리고 사진을 숨긴다") {
                    val graced = UserFixtures.gracedUser(4)
                    val purged = UserFixtures.purgedUser(5)
                    val hostMembership = NotificationCenterFixtures.hostCompanionMember(party, host)
                    every { currentUserProvider.uuid } returns host.uuid
                    every { companionMemberRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid) } returns hostMembership
                    every { pendingQuery() } returns listOf(
                        NotificationCenterFixtures.pendingApplication(party, applicant, "Hi!"),
                        NotificationCenterFixtures.pendingApplication(party, graced, "Hi!"),
                        NotificationCenterFixtures.pendingApplication(party, purged, "Hi!"),
                    )
                    every { postRepository.findByParty_Uuid(party.uuid) } returns post

                    val byUuid = sut.getPendingJoinRequests(party.uuid).requests.associateBy { it.userUuid }

                    byUuid.getValue(applicant.uuid).nickname shouldBe "applicant"
                    byUuid.getValue(applicant.uuid).isWithdrawn shouldBe false
                    byUuid.getValue(graced.uuid).nickname shouldBe UserDisplay.WITHDRAWN_NICKNAME
                    byUuid.getValue(graced.uuid).hasProfileImage shouldBe false
                    byUuid.getValue(graced.uuid).isWithdrawn shouldBe true
                    byUuid.getValue(purged.uuid).nickname shouldBe UserDisplay.WITHDRAWN_NICKNAME
                    byUuid.getValue(purged.uuid).hasProfileImage shouldBe false
                    byUuid.getValue(purged.uuid).isWithdrawn shouldBe true
                }
            }
        }

        given("getMyApplications 호출 시") {
            val user = UserFixtures.user()
            val party = NotificationCenterFixtures.party()
            val post = NotificationCenterFixtures.post(party, user)

            `when`("PENDING, 수락, 거절 신청이 섞여 있는 경우") {
                then("각각 올바른 JoinRequestStatus로 매핑된다") {
                    val pending = NotificationCenterFixtures.pendingApplication(party, user, "note")
                    val party2 = NotificationCenterFixtures.party("Party 2")
                    val post2 = NotificationCenterFixtures.post(party2, user)
                    val accepted = NotificationCenterFixtures.pendingApplication(party2, user)
                    accepted.accept()

                    val pageable = Pageable.ofSize(20)
                    every { currentUserProvider.uuid } returns user.uuid
                    every { applicationInboxRepository.findAllSentByApplicantUuid(user.uuid, pageable) } returns
                        PageImpl(listOf(pending, accepted))
                    every { postRepository.findAllByParty_UuidIn(listOf(party.uuid, party2.uuid)) } returns listOf(post, post2)

                    val result = sut.getMyApplications(pageable)

                    result.content.size shouldBe 2
                    result.content[0].status shouldBe JoinRequestStatus.PENDING
                    result.content[0].applicationNote shouldBe "note"
                    result.content[1].status shouldBe JoinRequestStatus.ACCEPTED
                }
            }
        }
    }

    private fun pendingAt(party: Party, name: String, appliedAt: Instant, id: Long): CompanionApplication {
        val user = UserFixtures.user(email = "$name@test.com", nickname = name, externalId = "ext-$name")
        return NotificationCenterFixtures.pendingApplication(party, user, id = id, appliedAt = appliedAt)
    }

    private fun MockKMatcherScope.pendingQuery() =
        companionApplicationRepository.findAllWithApplicantByPartyUuidAndStatus(any(), ApplicationStatus.PENDING)
}
