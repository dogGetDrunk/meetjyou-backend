package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.context.ApplicationEventPublisher

/**
 * AT-004, AT-006 (chat side): the leave API closes the leaver's sessions to every room it left, the
 * deleted party's room included, with MEMBER_LEFT; the withdrawal publishes no per-room revocation
 * (USER_WITHDRAWN closes them). Rows are deleted before any event; only remaining rooms get MEMBER_LEFT.
 */
class CompanionExitEventsTest : BehaviorSpec({
    val leaver = UserFixtures.user()
    val newHost = UserFixtures.user()
    val applicant = UserFixtures.user()
    val leftParty = NotificationCenterFixtures.party("남는 파티")
    val deletedParty = NotificationCenterFixtures.party("지워진 파티")
    val leftRoom = ChatRoom(post = leftParty)
    val deletedRoom = ChatRoom(post = deletedParty)
    val outcome = CompanionExitProcessor.Outcome(
        leftRooms = listOf(leftRoom),
        deletedRooms = listOf(deletedRoom),
        delegations = mapOf(leftParty to newHost),
        deletionApplicants = mapOf(deletedParty to listOf(applicant)),
    )

    // Fresh mocks per leaf, built inside it, so no call leaks between leaves.
    class Fixture {
        val chat = mockk<ChatParticipantService>(relaxed = true)
        val broadcaster = mockk<ChatRoomEventBroadcaster>(relaxed = true)
        val publisher = mockk<ApplicationEventPublisher>(relaxed = true)
        val sut = CompanionExitEvents(chat, broadcaster, publisher)
    }

    given("파티 탈퇴 API의 마무리") {
        `when`("접속 해제를 켜고 끝내면") {
            then("참가자 행을 먼저 지우고, 떠난 방과 지워진 방 모두 MEMBER_LEFT로 닫는다") {
                val f = Fixture()
                f.sut.finish(leaver, outcome, ChatAccessRevocationReason.MEMBER_LEFT)
                verifyOrder {
                    f.chat.removeParticipantRows(leaver.uuid, listOf(leftRoom.uuid))
                    f.chat.revokeAccess(
                        leaver.uuid,
                        listOf(leftRoom.uuid, deletedRoom.uuid),
                        ChatAccessRevocationReason.MEMBER_LEFT,
                    )
                }
            }
            then("남는 방에만 MEMBER_LEFT 방 이벤트를 보낸다") {
                val f = Fixture()
                f.sut.finish(leaver, outcome, ChatAccessRevocationReason.MEMBER_LEFT)
                verify(exactly = 1) {
                    f.broadcaster.broadcastMemberLeft(
                        leftRoom.uuid, ChatRoomCompanion.of(leftParty), leaver.uuid,
                    )
                }
                verify(exactly = 0) { f.broadcaster.broadcastMemberLeft(deletedRoom.uuid, any(), any()) }
            }
            then("새 파티장에게 위임 알림, 대기 신청자에게 삭제 알림을 하나씩 발행한다") {
                val f = Fixture()
                f.sut.finish(leaver, outcome, ChatAccessRevocationReason.MEMBER_LEFT)
                val events = mutableListOf<Any>()
                verify { f.publisher.publishEvent(capture(events)) }
                val notifications = events.filterIsInstance<NotificationEvent>()
                notifications.map { it.userUuid to it.payload.type } shouldContainExactlyInAnyOrder listOf(
                    newHost.uuid to NotificationType.PARTY_HOST_DELEGATED,
                    applicant.uuid to NotificationType.PARTY_DELETED,
                )
                notifications.first { it.payload.type == NotificationType.PARTY_DELETED }.payload.dedupKey shouldBe
                    "party_deleted:${deletedParty.legacyPartyUuid}:${applicant.uuid}"
            }
        }
    }

    given("회원 탈퇴의 마무리") {
        `when`("접속 해제를 끄고 끝내면") {
            then("참가자 행은 지우지만 방별 접속 해제 이벤트는 없다") {
                val f = Fixture()
                f.sut.finish(leaver, outcome, revocation = null)
                verify(exactly = 1) { f.chat.removeParticipantRows(leaver.uuid, listOf(leftRoom.uuid)) }
                verify(exactly = 0) { f.chat.revokeAccess(any(), any(), any()) }
            }
        }
    }
})
