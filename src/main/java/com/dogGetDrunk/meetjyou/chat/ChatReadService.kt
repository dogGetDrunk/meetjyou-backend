package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.dto.ChatRoomSummaryResponse
import com.dogGetDrunk.meetjyou.chat.dto.GetChatMessagesResponse
import com.dogGetDrunk.meetjyou.chat.dto.GetChatRoomsResponse
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.message.ChatMessage
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageResponse
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccess
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatMessageNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.post.PostStatus
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class ChatReadService(
    private val chatMessageRepository: ChatMessageRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val chatRoomEventBroadcaster: ChatRoomEventBroadcaster,
    private val currentUserProvider: CurrentUserProvider,
    private val chatReadCursorStore: ChatReadCursorStore,
) {

    private val log = LoggerFactory.getLogger(ChatReadService::class.java)

    @Transactional
    fun getMessages(
        roomUuid: UUID,
        beforeMessageUuid: UUID?,
        size: Int,
    ): GetChatMessagesResponse {
        val requesterUuid = currentUserProvider.uuid
        val validatedSize = size.coerceIn(1, MAX_PAGE_SIZE)
        val pageable = PageRequest.of(0, validatedSize)

        log.info(
            "Chat messages read requested. roomUuid={}, requesterUuid={}, beforeMessageUuid={}, size={}",
            roomUuid,
            requesterUuid,
            beforeMessageUuid,
            validatedSize,
        )

        val partyUuid = chatRoomRepository.findPartyUuidByRoomUuid(roomUuid)
            ?: throw ChatRoomNotFoundException(roomUuid.toString())

        validateReadPermission(partyUuid, requesterUuid)

        val messages = if (beforeMessageUuid == null) {
            chatMessageRepository.findLatestMessages(
                roomUuid = roomUuid,
                pageable = pageable,
            )
        } else {
            val cursorMessage = chatMessageRepository.findByUuid(beforeMessageUuid)
                ?: throw ChatMessageNotFoundException(beforeMessageUuid.toString())

            if (cursorMessage.room.uuid != roomUuid) {
                throw ChatMessageNotFoundException(beforeMessageUuid.toString())
            }

            chatMessageRepository.findOlderMessages(
                roomUuid = roomUuid,
                cursorCreatedAt = cursorMessage.createdAt,
                cursorId = cursorMessage.id,
                pageable = pageable,
            )
        }

        val ascendingMessages = messages.asReversed()
        val messageResponses = toChatMessageResponses(ascendingMessages)

        val nextCursor = messages.lastOrNull()?.uuid

        if (beforeMessageUuid == null) {
            ascendingMessages.lastOrNull()?.let { latestMessage ->
                updateLastReadPosition(
                    roomUuid = roomUuid,
                    requesterUuid = requesterUuid,
                    messageId = latestMessage.id,
                )
            }
        }

        log.info(
            "Chat messages read completed. roomUuid={}, requesterUuid={}, messageCount={}, nextCursor={}",
            roomUuid,
            requesterUuid,
            messageResponses.size,
            nextCursor,
        )

        return GetChatMessagesResponse(
            messages = messageResponses,
            nextCursor = nextCursor,
            noticeUpdatedAt = chatRoomRepository.findNoticeUpdatedAt(roomUuid),
        )
    }

    @Transactional(readOnly = true)
    fun getUnreadCount(
        roomUuid: UUID,
    ): Long {
        val requesterUuid = currentUserProvider.uuid
        log.info(
            "Unread count requested. roomUuid={}, requesterUuid={}",
            roomUuid,
            requesterUuid,
        )

        val partyUuid = chatRoomRepository.findPartyUuidByRoomUuid(roomUuid)
            ?: throw ChatRoomNotFoundException(roomUuid.toString())

        validateReadPermission(partyUuid, requesterUuid)

        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(
            partyUuid = partyUuid,
            userUuid = requesterUuid,
        ) ?: throw ChatRoomAccessDeniedException(requesterUuid.toString())

        val lastReadMessageId = membership.lastReadMessageId
        val unreadCount = if (lastReadMessageId == null) {
            chatMessageRepository.countByRoom_UuidAndSender_UuidNot(
                roomUuid = roomUuid,
                senderUuid = requesterUuid,
            )
        } else {
            chatMessageRepository.countByRoom_UuidAndIdGreaterThanAndSender_UuidNot(
                roomUuid = roomUuid,
                id = lastReadMessageId,
                senderUuid = requesterUuid,
            )
        }

        log.info(
            "Unread count calculated. roomUuid={}, requesterUuid={}, unreadCount={}",
            roomUuid,
            requesterUuid,
            unreadCount,
        )

        return unreadCount
    }

    @Transactional(readOnly = true)
    fun getChatRooms(): GetChatRoomsResponse {
        val requesterUuid = currentUserProvider.uuid
        log.info("Chat room list requested. requesterUuid={}", requesterUuid)

        val memberships = companionMemberRepository.findAllWithPostByUserUuidAndMemberStatus(
            userUuid = requesterUuid,
            memberStatus = MemberStatus.JOINED,
        )

        if (memberships.isEmpty()) {
            log.info("Chat room list completed with no joined rooms. requesterUuid={}", requesterUuid)
            return GetChatRoomsResponse(rooms = emptyList())
        }

        val partyByUuid = memberships.associate { membership ->
            membership.post.legacyPartyUuid to membership.post
        }

        val rooms = chatRoomRepository.findAllWithPostByPartyUuidIn(partyByUuid.keys)
        val roomUuids = rooms.map { it.uuid }

        val latestMessageByRoomUuid = if (roomUuids.isEmpty()) {
            emptyMap()
        } else {
            chatMessageRepository.findLatestMessagesByRoomUuids(roomUuids)
                .associateBy { it.room.uuid }
        }

        val unreadCountByRoomUuid = buildUnreadCountMap(
            roomUuids = roomUuids,
            requesterUuid = requesterUuid,
        )

        val roomSummaries = rooms.map { room ->
            val latestMessage = latestMessageByRoomUuid[room.uuid]
            val unreadCount = unreadCountByRoomUuid[room.uuid] ?: 0L

            ChatRoomSummaryResponse(
                roomUuid = room.uuid,
                partyUuid = room.post.legacyPartyUuid,
                postUuid = room.post.publicUuid,
                partyName = room.post.title,
                title = "",
                status = PostStatus.RECRUITING,
                itinStart = Instant.EPOCH,
                itinFinish = Instant.EPOCH,
                lastMessage = latestMessage?.body,
                lastMessageAt = latestMessage?.createdAt,
                unreadCount = unreadCount,
            )
        }.sortedWith(
            compareByDescending<ChatRoomSummaryResponse> { it.lastMessageAt }
                .thenByDescending { it.roomUuid.toString() }
        )

        log.info(
            "Chat room list completed. requesterUuid={}, roomCount={}",
            requesterUuid,
            roomSummaries.size,
        )

        return GetChatRoomsResponse(rooms = roomSummaries)
    }

    private fun buildUnreadCountMap(
        roomUuids: Collection<UUID>,
        requesterUuid: UUID,
    ): Map<UUID, Long> {
        if (roomUuids.isEmpty()) {
            return emptyMap()
        }

        return chatMessageRepository.countUnreadByRoomUuids(
            roomUuids = roomUuids,
            requesterUuid = requesterUuid,
        ).associate { it.getRoomUuid() to it.getUnreadCount() }
    }

    private fun validateReadPermission(
        partyUuid: UUID,
        requesterUuid: UUID,
    ) {
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, requesterUuid)

        if (membership?.isActiveMember() != true) {
            log.warn(
                "User does not have permission to read chat data. partyUuid={}, requesterUuid={}",
                partyUuid,
                requesterUuid,
            )
            throw ChatRoomAccessDeniedException(requesterUuid.toString())
        }
    }

    /**
     * The room entry's read step: moves the user's cursor to the room's latest message. The
     * membership is rechecked on the row locked for the cursor, so one locked read does both.
     */
    @Transactional
    fun markLatestMessageAsReadOnEntry(access: ChatRoomAccess) {
        val latestMessageId = chatMessageRepository.findLatestIdByRoomId(access.roomId)
        val locked = chatReadCursorStore.lockMembership(access.membershipId)
            ?.takeIf { it.memberStatus == MemberStatus.JOINED }
            ?: run {
                log.warn(
                    "User does not have permission to read chat data. partyUuid={}, requesterUuid={}",
                    access.companion.partyUuid,
                    access.userUuid,
                )
                throw ChatRoomAccessDeniedException(access.userUuid.toString())
            }
        latestMessageId ?: return

        advanceLockedCursors(
            roomUuid = access.roomUuid,
            companion = access.companion,
            userUuidByMembershipId = mapOf(access.membershipId to access.userUuid),
            cursorByMembershipId = mapOf(access.membershipId to locked.cursor),
            messageId = latestMessageId,
        )
    }

    @Transactional
    fun markAsRead(
        roomUuid: UUID,
        messageUuid: UUID?,
    ) {
        val requesterUuid = currentUserProvider.uuid
        val partyUuid = chatRoomRepository.findPartyUuidByRoomUuid(roomUuid)
            ?: throw ChatRoomNotFoundException(roomUuid.toString())

        validateReadPermission(partyUuid, requesterUuid)

        val targetMessageId = if (messageUuid == null) {
            chatMessageRepository.findLatestMessagesWithSenderAndRoom(
                roomUuid = roomUuid,
                pageable = PageRequest.of(0, 1),
            ).firstOrNull()?.id
        } else {
            val message = chatMessageRepository.findWithSenderAndRoomByUuid(messageUuid)
                ?: throw ChatMessageNotFoundException(messageUuid.toString())

            if (message.room.uuid != roomUuid) {
                throw ChatMessageNotFoundException(messageUuid.toString())
            }

            message.id
        } ?: return

        updateLastReadPosition(roomUuid, requesterUuid, targetMessageId)
    }

    /**
     * A sent message's read step: moves the given joined members' cursors to [messageId]. The
     * caller already holds the memberships (membership id to user uuid), so nothing is looked up.
     */
    @Transactional
    fun markMessageAsReadForMembers(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        userUuidByMembershipId: Map<Long, UUID>,
        messageId: Long,
    ) {
        advanceReadCursors(roomUuid, companion, userUuidByMembershipId, messageId)
    }

    private fun updateLastReadPosition(
        roomUuid: UUID,
        requesterUuid: UUID,
        messageId: Long,
    ) {
        val companion = chatRoomRepository.findCompanionByRoomUuid(roomUuid)
            ?: throw ChatRoomNotFoundException(roomUuid.toString())
        val membership = companionMemberRepository
            .findByPostLegacyPartyUuidAndUserUuid(companion.partyUuid, requesterUuid)
            ?: throw ChatRoomAccessDeniedException(requesterUuid.toString())

        if (!membership.isActiveMember()) {
            throw ChatRoomAccessDeniedException(requesterUuid.toString())
        }

        advanceReadCursors(roomUuid, companion, mapOf(membership.id to requesterUuid), messageId)
    }

    /**
     * Moves each membership's read cursor forward to [messageId], never back. The cursors are read
     * under a row lock, so of two overlapping writes the smaller one can't land last, and only the
     * rows that actually moved get a read event, carrying the value read under that lock. After
     * this a managed CompanionMember in the transaction still holds its old cursor (bulk UPDATE).
     */
    private fun advanceReadCursors(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        userUuidByMembershipId: Map<Long, UUID>,
        messageId: Long,
    ) {
        if (userUuidByMembershipId.isEmpty()) return

        val cursorByMembershipId = chatReadCursorStore.lockCursors(userUuidByMembershipId.keys)
        advanceLockedCursors(roomUuid, companion, userUuidByMembershipId, cursorByMembershipId, messageId)
    }

    /** [advanceReadCursors] after the lock: [cursorByMembershipId] holds the values read under it. */
    private fun advanceLockedCursors(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        userUuidByMembershipId: Map<Long, UUID>,
        cursorByMembershipId: Map<Long, Long?>,
        messageId: Long,
    ) {
        val movingMembershipIds = cursorByMembershipId
            .filter { (_, cursor) -> cursor == null || cursor < messageId }
            .keys
        if (movingMembershipIds.isEmpty()) return

        chatReadCursorStore.advance(movingMembershipIds, messageId)
        movingMembershipIds.forEach { membershipId ->
            chatRoomEventBroadcaster.broadcastChatReadUpdated(
                roomUuid = roomUuid,
                companion = companion,
                readerUserUuid = userUuidByMembershipId.getValue(membershipId),
                previousLastReadMessageId = cursorByMembershipId[membershipId],
                currentLastReadMessageId = messageId,
            )
        }
    }

    private fun toChatMessageResponses(messages: List<ChatMessage>): List<ChatMessageResponse> {
        if (messages.isEmpty()) {
            return emptyList()
        }

        val unreadCountByMessageId = chatMessageRepository.countUnreadByMessageIds(messages.map { it.id })
            .associate { it.getMessageId() to it.getUnreadCount() }

        return messages.map { message ->
            ChatMessageResponse.of(
                chatMessage = message,
                unreadCount = unreadCountByMessageId[message.id] ?: 0L,
            )
        }
    }

    companion object {
        private const val MAX_PAGE_SIZE = 30
    }
}
