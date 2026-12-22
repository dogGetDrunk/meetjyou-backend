package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccess
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID

// Regression tests for the chat-module query-duplication fixes:
// - getChatRooms must fetch the caller's memberships once and reuse them for unread counting,
//   not re-query the identical membership list inside buildUnreadCountMap.
// - markMessageAsReadForMembers takes the memberships its caller already loaded and looks nothing
//   up; the cursors are locked in one query and advanced in one UPDATE, whatever the number of users.
// - markLatestMessageAsReadOnEntry rechecks the membership on the row it locks for the cursor.
class ChatReadServiceQueryOptimizationTest : BehaviorSpec() {

    private val chatMessageRepository = mockk<ChatMessageRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val chatRoomEventBroadcaster = mockk<ChatRoomEventBroadcaster>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val chatReadCursorStore = mockk<ChatReadCursorStore>(relaxed = true)

    private val sut = ChatReadService(
        chatMessageRepository, chatRoomRepository,
        companionMemberRepository, chatRoomEventBroadcaster, currentUserProvider,
        chatReadCursorStore,
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        // InstancePerLeaf can hand a leaf an instance another leaf already used; start from clean mocks.
        beforeEach { clearAllMocks() }

        given("getChatRooms 호출 시") {
            `when`("본인이 가입한 파티가 있으면") {
                then("본인 멤버십을 한 번만 조회하고 unread count 계산에 그대로 재사용한다") {
                    val requester = UserFixtures.user()
                    val post = NotificationCenterFixtures.party()
                    val membership = NotificationCenterFixtures.hostCompanionMember(post, requester)
                    val room = ChatRoom(post = post)

                    every { currentUserProvider.uuid } returns requester.uuid
                    every {
                        companionMemberRepository.findAllWithPostByUserUuidAndMemberStatus(
                            requester.uuid, MemberStatus.JOINED,
                        )
                    } returns listOf(membership)
                    every {
                        chatRoomRepository.findAllWithPostByPartyUuidIn(setOf(post.legacyPartyUuid))
                    } returns listOf(room)

                    sut.getChatRooms()

                    verify(exactly = 1) {
                        companionMemberRepository.findAllWithPostByUserUuidAndMemberStatus(
                            requester.uuid, MemberStatus.JOINED,
                        )
                    }
                }
            }
        }

        given("markMessageAsReadForMembers 호출 시") {
            val post = NotificationCenterFixtures.party()
            val roomUuid = UUID.randomUUID()
            val userA = UserFixtures.user(email = "a@example.com", nickname = "a")
            val userB = UserFixtures.user(email = "b@example.com", nickname = "b")

            `when`("여러 멤버의 읽음 위치를 갱신하면") {
                then("AT-004-3 조회 없이 커서 잠금과 UPDATE를 각 1회만 하고 앞으로 간 행만 이벤트를 보낸다") {
                    every { chatReadCursorStore.lockCursors(setOf(MEMBERSHIP_A, MEMBERSHIP_B)) } returns
                        mapOf(MEMBERSHIP_A to null, MEMBERSHIP_B to AHEAD_CURSOR)

                    sut.markMessageAsReadForMembers(
                        roomUuid, ChatRoomCompanion.of(post),
                        mapOf(MEMBERSHIP_A to userA.uuid, MEMBERSHIP_B to userB.uuid), MESSAGE_ID,
                    )

                    verify(exactly = 0) { chatRoomRepository.findPartyUuidByRoomUuid(any()) }
                    verify(exactly = 0) { chatRoomRepository.findCompanionByRoomUuid(any()) }
                    verify(exactly = 0) { companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(any(), any()) }
                    verify(exactly = 1) { chatReadCursorStore.lockCursors(any()) }
                    verify(exactly = 1) { chatReadCursorStore.advance(setOf(MEMBERSHIP_A), MESSAGE_ID) }
                    verify(exactly = 1) {
                        chatRoomEventBroadcaster.broadcastChatReadUpdated(
                            roomUuid, ChatRoomCompanion.of(post), userA.uuid, null, MESSAGE_ID,
                        )
                    }
                    verify(exactly = 0) {
                        chatRoomEventBroadcaster.broadcastChatReadUpdated(any(), any(), userB.uuid, any(), any())
                    }
                }
            }

            `when`("대상 멤버가 없으면") {
                then("AT-004-3 커서 저장소를 호출하지 않는다") {
                    sut.markMessageAsReadForMembers(roomUuid, ChatRoomCompanion.of(post), emptyMap(), MESSAGE_ID)

                    verify(exactly = 0) { chatReadCursorStore.lockCursors(any()) }
                    verify(exactly = 0) { chatReadCursorStore.advance(any(), any()) }
                }
            }

            `when`("모든 커서가 이미 그 메시지 이상이면") {
                then("AT-004-3 잠금 조회만 하고 UPDATE와 이벤트는 없다") {
                    every { chatReadCursorStore.lockCursors(setOf(MEMBERSHIP_A)) } returns
                        mapOf(MEMBERSHIP_A to MESSAGE_ID)

                    sut.markMessageAsReadForMembers(
                        roomUuid, ChatRoomCompanion.of(post), mapOf(MEMBERSHIP_A to userA.uuid), MESSAGE_ID,
                    )

                    verify(exactly = 1) { chatReadCursorStore.lockCursors(any()) }
                    verify(exactly = 0) { chatReadCursorStore.advance(any(), any()) }
                    verify(exactly = 0) {
                        chatRoomEventBroadcaster.broadcastChatReadUpdated(any(), any(), any(), any(), any())
                    }
                }
            }
        }

        given("markLatestMessageAsReadOnEntry 호출 시") {
            val user = UserFixtures.user()
            val access = ChatRoomAccess(
                UUID.randomUUID(), ROOM_ID, ChatRoomCompanion(UUID.randomUUID(), UUID.randomUUID()),
                MEMBERSHIP_A, user.uuid, USER_ID,
            )

            `when`("멤버의 커서가 최신 메시지보다 뒤면") {
                then("AT-001-1 잠금 조회 한 번으로 멤버 상태를 다시 확인하고 커서를 옮긴다") {
                    every { chatMessageRepository.findLatestIdByRoomId(ROOM_ID) } returns MESSAGE_ID
                    every { chatReadCursorStore.lockMembership(MEMBERSHIP_A) } returns
                        ChatReadCursorStore.LockedMembership(cursor = null, memberStatus = MemberStatus.JOINED)

                    sut.markLatestMessageAsReadOnEntry(access)

                    verify(exactly = 0) { companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(any(), any()) }
                    verify(exactly = 0) { chatReadCursorStore.lockCursors(any()) }
                    verify(exactly = 1) { chatReadCursorStore.advance(setOf(MEMBERSHIP_A), MESSAGE_ID) }
                    verify(exactly = 1) {
                        chatRoomEventBroadcaster.broadcastChatReadUpdated(
                            access.roomUuid, access.companion, user.uuid, null, MESSAGE_ID,
                        )
                    }
                }
            }

            `when`("연결 확인 뒤 강퇴되었으면") {
                then("AT-001-1 ChatRoomAccessDeniedException을 던지고 커서를 옮기지 않는다") {
                    every { chatMessageRepository.findLatestIdByRoomId(ROOM_ID) } returns MESSAGE_ID
                    every { chatReadCursorStore.lockMembership(MEMBERSHIP_A) } returns
                        ChatReadCursorStore.LockedMembership(cursor = null, memberStatus = MemberStatus.BANNED)

                    shouldThrow<ChatRoomAccessDeniedException> { sut.markLatestMessageAsReadOnEntry(access) }
                    verify(exactly = 0) { chatReadCursorStore.advance(any(), any()) }
                }
            }

            `when`("연결 확인 뒤 파티를 나갔으면") {
                then("AT-001-1 ChatRoomAccessDeniedException을 던지고 커서를 옮기지 않는다") {
                    every { chatMessageRepository.findLatestIdByRoomId(ROOM_ID) } returns MESSAGE_ID
                    every { chatReadCursorStore.lockMembership(MEMBERSHIP_A) } returns
                        ChatReadCursorStore.LockedMembership(cursor = null, memberStatus = MemberStatus.LEFT)

                    shouldThrow<ChatRoomAccessDeniedException> { sut.markLatestMessageAsReadOnEntry(access) }
                    verify(exactly = 0) { chatReadCursorStore.advance(any(), any()) }
                }
            }

            `when`("멤버십 행이 사라졌으면") {
                then("AT-001-1 ChatRoomAccessDeniedException을 던진다") {
                    every { chatMessageRepository.findLatestIdByRoomId(ROOM_ID) } returns null
                    every { chatReadCursorStore.lockMembership(MEMBERSHIP_A) } returns null

                    shouldThrow<ChatRoomAccessDeniedException> { sut.markLatestMessageAsReadOnEntry(access) }
                }
            }

            `when`("방에 메시지가 없으면") {
                then("AT-001-1 멤버 상태만 확인하고 커서는 그대로 둔다") {
                    every { chatMessageRepository.findLatestIdByRoomId(ROOM_ID) } returns null
                    every { chatReadCursorStore.lockMembership(MEMBERSHIP_A) } returns
                        ChatReadCursorStore.LockedMembership(cursor = null, memberStatus = MemberStatus.JOINED)

                    shouldNotThrowAny { sut.markLatestMessageAsReadOnEntry(access) }
                    verify(exactly = 0) { chatReadCursorStore.advance(any(), any()) }
                }
            }
        }
    }

    companion object {
        private const val MEMBERSHIP_A = 1L
        private const val MEMBERSHIP_B = 2L
        private const val MESSAGE_ID = 42L
        private const val AHEAD_CURSOR = 50L
        private const val ROOM_ID = 10L
        private const val USER_ID = 30L
    }
}
