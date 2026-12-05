package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID

// Regression tests for the chat-module query-duplication fixes:
// - getChatRooms must fetch the caller's memberships once and reuse them for unread counting,
//   not re-query the identical membership list inside buildUnreadCountMap.
// - markLatestMessageAsReadForUsers must resolve the room's partyUuid once and batch-load all
//   target users' memberships in one query, not once per user in the loop; the cursors are then
//   locked in one query and advanced in one UPDATE, whatever the number of users.
class ChatReadServiceQueryOptimizationTest : BehaviorSpec() {

    private val chatMessageRepository = mockk<ChatMessageRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val chatRoomEventBroadcaster = mockk<ChatRoomEventBroadcaster>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val chatReadCursorStore = mockk<ChatReadCursorStore>(relaxed = true)

    private val sut = ChatReadService(
        chatMessageRepository, chatRoomRepository, userPartyRepository, chatRoomEventBroadcaster, currentUserProvider,
        chatReadCursorStore,
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        given("getChatRooms 호출 시") {
            `when`("본인이 가입한 파티가 있으면") {
                then("본인 멤버십을 한 번만 조회하고 unread count 계산에 그대로 재사용한다") {
                    val requester = UserFixtures.user()
                    val party = NotificationCenterFixtures.party()
                    val membership = NotificationCenterFixtures.hostUserParty(party, requester)
                    val room = ChatRoom(party = party)

                    every { currentUserProvider.uuid } returns requester.uuid
                    every {
                        userPartyRepository.findAllWithPartyByUserUuidAndMemberStatus(requester.uuid, MemberStatus.JOINED)
                    } returns listOf(membership)
                    every { chatRoomRepository.findAllWithPartyByPartyUuidIn(setOf(party.uuid)) } returns listOf(room)

                    sut.getChatRooms()

                    verify(exactly = 1) {
                        userPartyRepository.findAllWithPartyByUserUuidAndMemberStatus(requester.uuid, MemberStatus.JOINED)
                    }
                }
            }
        }

        given("markLatestMessageAsReadForUsers 호출 시") {
            val party = NotificationCenterFixtures.party()
            val roomUuid = UUID.randomUUID()
            val userA = UserFixtures.user(email = "a@example.com", nickname = "a")
            val userB = UserFixtures.user(email = "b@example.com", nickname = "b")
            val targetUuids = setOf(userA.uuid, userB.uuid)

            fun stubMemberships(vararg memberships: UserParty) {
                every { chatRoomRepository.findPartyUuidByRoomUuid(roomUuid) } returns party.uuid
                every {
                    userPartyRepository.findAllByParty_UuidAndUser_UuidIn(party.uuid, targetUuids)
                } returns memberships.toList()
            }

            `when`("여러 유저의 읽음 위치를 갱신하면") {
                then("AT-004-3 파티, 멤버십 배치, 커서 잠금, UPDATE를 각 1회만 하고 앞으로 간 행만 이벤트를 보낸다") {
                    stubMemberships(membership(MEMBERSHIP_A, userA), membership(MEMBERSHIP_B, userB))
                    every { chatReadCursorStore.lockCursors(setOf(MEMBERSHIP_A, MEMBERSHIP_B)) } returns
                        mapOf(MEMBERSHIP_A to null, MEMBERSHIP_B to AHEAD_CURSOR)

                    sut.markLatestMessageAsReadForUsers(roomUuid, targetUuids, MESSAGE_ID)

                    verify(exactly = 1) { chatRoomRepository.findPartyUuidByRoomUuid(roomUuid) }
                    verify(exactly = 1) {
                        userPartyRepository.findAllByParty_UuidAndUser_UuidIn(party.uuid, targetUuids)
                    }
                    verify(exactly = 0) { userPartyRepository.findByParty_UuidAndUser_Uuid(any(), any()) }
                    verify(exactly = 1) { chatReadCursorStore.lockCursors(any()) }
                    verify(exactly = 1) { chatReadCursorStore.advance(setOf(MEMBERSHIP_A), MESSAGE_ID) }
                    verify(exactly = 1) {
                        chatRoomEventBroadcaster.broadcastChatReadUpdated(
                            roomUuid, party.uuid, userA.uuid, null, MESSAGE_ID,
                        )
                    }
                    verify(exactly = 0) {
                        chatRoomEventBroadcaster.broadcastChatReadUpdated(any(), any(), userB.uuid, any(), any())
                    }
                }
            }

            `when`("대상 멤버십이 모두 비활성이면") {
                then("AT-004-3 커서 저장소를 호출하지 않는다") {
                    stubMemberships(membership(MEMBERSHIP_A, userA, active = false))

                    sut.markLatestMessageAsReadForUsers(roomUuid, targetUuids, MESSAGE_ID)

                    verify(exactly = 0) { chatReadCursorStore.lockCursors(any()) }
                    verify(exactly = 0) { chatReadCursorStore.advance(any(), any()) }
                }
            }

            `when`("모든 커서가 이미 그 메시지 이상이면") {
                then("AT-004-3 잠금 조회만 하고 UPDATE와 이벤트는 없다") {
                    stubMemberships(membership(MEMBERSHIP_A, userA))
                    every { chatReadCursorStore.lockCursors(setOf(MEMBERSHIP_A)) } returns
                        mapOf(MEMBERSHIP_A to MESSAGE_ID)

                    sut.markLatestMessageAsReadForUsers(roomUuid, targetUuids, MESSAGE_ID)

                    verify(exactly = 1) { chatReadCursorStore.lockCursors(any()) }
                    verify(exactly = 0) { chatReadCursorStore.advance(any(), any()) }
                    verify(exactly = 0) {
                        chatRoomEventBroadcaster.broadcastChatReadUpdated(any(), any(), any(), any(), any())
                    }
                }
            }
        }
    }

    // Unsaved entities all have id 0, and the cursor helper keys rows by membership id.
    private fun membership(id: Long, user: User, active: Boolean = true): UserParty = mockk {
        every { this@mockk.id } returns id
        every { this@mockk.user } returns user
        every { isActiveMember() } returns active
    }

    companion object {
        private const val MEMBERSHIP_A = 1L
        private const val MEMBERSHIP_B = 2L
        private const val MESSAGE_ID = 42L
        private const val AHEAD_CURSOR = 50L
    }
}
