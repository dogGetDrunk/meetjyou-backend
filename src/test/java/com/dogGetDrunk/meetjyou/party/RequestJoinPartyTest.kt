package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinAlreadyMemberException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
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
import org.springframework.context.ApplicationEventPublisher
import org.springframework.test.util.ReflectionTestUtils
import java.time.Instant
import java.time.temporal.ChronoUnit

class RequestJoinPartyTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val markerRepository = mockk<MarkerRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val chatParticipantService = mockk<ChatParticipantService>(relaxed = true)
    private val chatRoomEventBroadcaster = mockk<ChatRoomEventBroadcaster>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val objectMapper = ObjectMapper()
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val sut = PartyService(
        partyRepository, postRepository, markerRepository, chatRoomRepository,
        chatParticipantService, chatRoomEventBroadcaster, userPartyRepository,
        userRepository, publisher, objectMapper, currentUserProvider,
            PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        given("requestJoinParty 호출 시") {
            val applicant = UserFixtures.user()
            val party = NotificationCenterFixtures.party()
            val partyUuid = party.uuid
            val applicantUuid = applicant.uuid

            beforeEach {
                every { currentUserProvider.uuid } returns applicantUuid
                every { partyRepository.lockByUuid(partyUuid) } returns party
                every { userRepository.findByUuid(applicantUuid) } returns applicant
            }

            `when`("신청 이력이 없으면") {
                then("PENDING 상태로 신규 신청이 저장된다") {
                    every { userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, applicantUuid) } returns null
                    every { userPartyRepository.save(any()) } answers { firstArg() }

                    val response = sut.requestJoinParty(partyUuid, "hi")

                    response.status shouldBe "PENDING"
                    verify(exactly = 1) { userPartyRepository.save(any()) }
                }

                then("파티를 행 잠금으로 읽고 잠금 없는 조회는 하지 않는다(완료와 직렬화)") {
                    every { userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, applicantUuid) } returns null
                    every { userPartyRepository.save(any()) } answers { firstArg() }

                    sut.requestJoinParty(partyUuid, "hi")

                    verify(exactly = 1) { partyRepository.lockByUuid(partyUuid) }
                    verify(exactly = 0) { partyRepository.findByUuid(any()) }
                }
            }

            `when`("이미 PENDING 상태인 신청을 다시 제출하면(응답 유실 재시도)") {
                then("예외 없이 동일한 PENDING 응답을 반환하고 새 레코드를 만들지 않으며 신청 시각도 그대로다") {
                    val pendingMembership = NotificationCenterFixtures.pendingUserParty(party, applicant)
                    ReflectionTestUtils.setField(pendingMembership, "joinedAt", EARLIER_APPLICATION)
                    every { userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, applicantUuid) } returns pendingMembership

                    val response = sut.requestJoinParty(partyUuid, "hi")

                    response.status shouldBe "PENDING"
                    verify(exactly = 0) { userPartyRepository.save(any()) }
                    pendingMembership.joinedAt shouldBe EARLIER_APPLICATION
                }

                // The push carries the row's application time, not a fresh clock read: the fixed past
                // instant tells them apart regardless of clock or column precision.
                then("호스트 알림 데이터의 appliedAt과 옛 키 requestedAt이 행의 신청 시각과 같다") {
                    val host = UserFixtures.user(email = "host@test.com", nickname = "host", externalId = "host-ext")
                    val pendingMembership = NotificationCenterFixtures.pendingUserParty(party, applicant)
                    ReflectionTestUtils.setField(pendingMembership, "joinedAt", EARLIER_APPLICATION)
                    every { userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, applicantUuid) } returns pendingMembership
                    every {
                        userPartyRepository.findByParty_UuidAndRole(partyUuid, PartyRole.HOST)
                    } returns NotificationCenterFixtures.hostUserParty(party, host)

                    sut.requestJoinParty(partyUuid, "hi")

                    val event = slot<Any>()
                    verify(exactly = 1) { publisher.publishEvent(capture(event)) }
                    val data = (event.captured as NotificationEvent).payload.data
                    data["appliedAt"] shouldBe EARLIER_APPLICATION.toString()
                    data["requestedAt"] shouldBe EARLIER_APPLICATION.toString()
                }
            }

            `when`("거절된 지 24시간이 지난 신청자가 다시 신청하면") {
                then("같은 행이 PENDING이 되고 신청 시각이 재신청 시각으로 바뀐다") {
                    val rejected = NotificationCenterFixtures.pendingUserParty(party, applicant).also { it.reject() }
                    ReflectionTestUtils.setField(rejected, "joinedAt", EARLIER_APPLICATION)
                    rejected.statusChangedAt = Instant.now().minus(REJECTION_AGE_HOURS, ChronoUnit.HOURS)
                    every {
                        userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, applicantUuid)
                    } returns rejected

                    sut.requestJoinParty(partyUuid, "again")

                    rejected.memberStatus shouldBe MemberStatus.PENDING
                    rejected.joinedAt shouldNotBe EARLIER_APPLICATION
                    rejected.joinedAt shouldBe rejected.statusChangedAt
                    verify(exactly = 0) { userPartyRepository.save(any()) }
                }
            }

            `when`("이미 JOINED 상태인 유저가 신청하면") {
                then("PartyJoinAlreadyMemberException을 던진다") {
                    val joinedMembership = NotificationCenterFixtures.pendingUserParty(party, applicant).also { it.approve() }
                    every { userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, applicantUuid) } returns joinedMembership

                    shouldThrow<PartyJoinAlreadyMemberException> {
                        sut.requestJoinParty(partyUuid, "hi")
                    }
                }
            }
        }
    }

    private companion object {
        val EARLIER_APPLICATION: Instant = Instant.parse("2026-11-01T00:00:00Z")
        const val REJECTION_AGE_HOURS = 25L
    }
}
