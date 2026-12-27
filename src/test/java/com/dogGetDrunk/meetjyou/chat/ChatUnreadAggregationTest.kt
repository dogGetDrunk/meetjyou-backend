package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.message.RoomUnreadCountProjection
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostStatus
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

private val ITIN_START: Instant = Instant.parse("2030-01-01T00:00:00Z")

class ChatUnreadAggregationTest : StringSpec({
    // AT-001-1: the actual room-list path aggregates once regardless of room count.
    "AT-001-1 aggregates the complete room list once and maps missing projections to zero" {
        val messages = mockk<ChatMessageRepository>(relaxed = true)
        val roomsRepository = mockk<ChatRoomRepository>(relaxed = true)
        val membershipsRepository = mockk<CompanionMemberRepository>(relaxed = true)
        val currentUser = mockk<CurrentUserProvider>()
        val service = ChatReadService(
            messages,
            roomsRepository,
            membershipsRepository,
            mockk<ChatRoomEventBroadcaster>(),
            currentUser,
            mockk<ChatReadCursorStore>(),
        )
        val requester = UUID.randomUUID()
        every { currentUser.uuid } returns requester

        listOf(0, 1, 10).forEach { roomCount ->
            clearMocks(messages, roomsRepository, membershipsRepository)
            val parties = List(roomCount) {
                val post = mockk<Post>()
                every { post.legacyPartyUuid } returns UUID.randomUUID()
                every { post.publicUuid } returns UUID.randomUUID()
                every { post.title } returns "party-$it"
                every { post.status } returns PostStatus.entries[it % PostStatus.entries.size]
                every { post.itinStart } returns ITIN_START.plus(it.toLong(), ChronoUnit.DAYS)
                every { post.itinFinish } returns ITIN_START.plus(it + 1L, ChronoUnit.DAYS)
                post
            }
            val memberships = parties.mapIndexed { index, post ->
                val membership = mockk<CompanionMember>()
                every { membership.post } returns post
                every { membership.lastReadMessageId } returns if (index % 2 == 0) null else index.toLong()
                membership
            }
            val rooms = parties.map { ChatRoom(post = it) }
            val expected = rooms.mapIndexedNotNull { index, room ->
                if (roomCount > 1 && index == roomCount - 1) null else room.uuid to (index + 2L)
            }.toMap()
            val projections = expected.map { (uuid, count) ->
                val projection = mockk<RoomUnreadCountProjection>()
                every { projection.getRoomUuid() } returns uuid
                every { projection.getUnreadCount() } returns count
                projection
            }.reversed()
            every {
                membershipsRepository.findAllWithPostByUserUuidAndMemberStatus(requester, MemberStatus.JOINED)
            } returns memberships
            every { roomsRepository.findAllWithPostByPartyUuidIn(any()) } returns rooms
            every { messages.findLatestMessagesByRoomUuids(any()) } returns emptyList()
            every { messages.countUnreadByRoomUuids(any(), any()) } returns projections

            val result = service.getChatRooms()

            result.rooms.associate { it.roomUuid to it.unreadCount } shouldBe
                rooms.associate { it.uuid to (expected[it.uuid] ?: 0L) }
            result.rooms.associate { it.roomUuid to listOf(it.title, it.status, it.itinStart, it.itinFinish) } shouldBe
                rooms.associate { room ->
                    room.uuid to with(room.post) { listOf(title, status, itinStart, itinFinish) }
                }
            if (roomCount == 0) {
                verify(exactly = 0) { messages.countUnreadByRoomUuids(any(), any()) }
            } else {
                var capturedRooms: Set<UUID> = emptySet()
                var capturedRequester: UUID? = null
                verify(exactly = 1) {
                    messages.countUnreadByRoomUuids(
                        match { capturedRooms = it.toSet(); true },
                        match { capturedRequester = it; true },
                    )
                }
                capturedRooms shouldBe rooms.map { it.uuid }.toSet()
                capturedRequester shouldBe requester
                verify(exactly = 1) { messages.findLatestMessagesByRoomUuids(any()) }
            }
            confirmVerified(messages)
        }
    }
})
