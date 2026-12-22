package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.connection.ChatSessionTracker
import com.dogGetDrunk.meetjyou.chat.event.ChatMessageBroadcastEvent
import com.dogGetDrunk.meetjyou.chat.message.ChatMessage
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRequest
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageResponse
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatMessageTooLongException
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.chat.EmptyChatMessageException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.user.UserWithdrawnException
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class ChatService(
    private val chatMessageRepository: ChatMessageRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val userRepository: UserRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val chatSessionTracker: ChatSessionTracker,
    private val chatReadService: ChatReadService,
    private val publisher: ApplicationEventPublisher,
) {

    private val log = LoggerFactory.getLogger(ChatService::class.java)

    @Transactional
    fun handleChatMessage(request: ChatMessageRequest, senderUuid: UUID) {
        log.info("Chat message send requested. roomUuid={}, senderUuid={}", request.roomUuid, senderUuid)

        val room = chatRoomRepository.lockByUuid(request.roomUuid)
            ?: throw ChatRoomNotFoundException(request.roomUuid.toString())
        val sender = userRepository.findByUuid(senderUuid)
            ?: throw UserNotFoundException(senderUuid)
        // CONNECT checks this only once; a session opened before withdrawal must not keep sending.
        if (!sender.isActive()) throw UserWithdrawnException(senderUuid.toString(), message = "Withdrawn user on SEND")

        // Read once under the room lock: the permission check, the unread count, the read cursors and
        // the push receivers all come from these rows, so the lock is held for fewer round trips.
        val members = companionMemberRepository.findAllWithUserAndPostByPostIdAndMemberStatus(
            room.id,
            MemberStatus.JOINED,
        )
        val post = validateMessageSendPermission(members, room.uuid, senderUuid)

        val normalizedMessage = request.message.trim()
        validateMessageBody(normalizedMessage)
        if (isResend(request, room.uuid, senderUuid)) return

        val savedMessage = chatMessageRepository.save(
            ChatMessage(
                room = room,
                sender = sender,
                body = normalizedMessage,
                clientMessageId = request.clientMessageId,
            )
        )
        log.info(
            "Chat message persisted successfully. roomUuid={}, messageUuid={}, senderUuid={}",
            room.uuid,
            savedMessage.uuid,
            senderUuid,
        )

        val response = ChatMessageResponse.of(savedMessage, countUnread(members, senderUuid, savedMessage.id))
        // Published first so the after-commit listener sends the message before the read updates below.
        publisher.publishEvent(ChatMessageBroadcastEvent(roomUuid = room.uuid, message = response))
        log.info(
            "Chat message broadcast scheduled after commit. roomUuid={}, messageUuid={}",
            room.uuid,
            savedMessage.uuid,
        )

        markReadForConnectedMembers(room.uuid, ChatRoomCompanion.of(post), members, senderUuid, savedMessage.id)
        publishPushes(room.uuid, sender, members, savedMessage, normalizedMessage)
    }

    // A WS reconnect can make the client resend a message whose ack was lost even though it
    // already persisted and broadcast. clientMessageId lets us recognize that resend and no-op
    // instead of persisting a visible duplicate and re-notifying every offline recipient.
    private fun isResend(request: ChatMessageRequest, roomUuid: UUID, senderUuid: UUID): Boolean {
        val clientMessageId = request.clientMessageId ?: return false
        val earlier = chatMessageRepository.findByRoom_UuidAndSender_UuidAndClientMessageId(
            roomUuid,
            senderUuid,
            clientMessageId,
        )
        if (earlier != null) {
            log.info(
                "Duplicate chat message submission ignored. roomUuid={}, senderUuid={}, clientMessageId={}",
                roomUuid, senderUuid, clientMessageId,
            )
        }
        return earlier != null
    }

    // Joined members other than the sender whose cursor is behind the new message, read before any
    // cursor moves: the connected readers marked read below still count here, as they always did.
    private fun countUnread(members: List<CompanionMember>, senderUuid: UUID, messageId: Long): Long =
        members.count { member ->
            val cursor = member.lastReadMessageId
            member.user.uuid != senderUuid && (cursor == null || cursor < messageId)
        }.toLong()

    private fun markReadForConnectedMembers(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        members: List<CompanionMember>,
        senderUuid: UUID,
        messageId: Long,
    ) {
        val readUsers = chatSessionTracker.getConnectedUsers(roomUuid) + senderUuid
        val userUuidByMembershipId = members
            .filter { it.user.uuid in readUsers }
            .associate { it.id to it.user.uuid }
        chatReadService.markMessageAsReadForMembers(roomUuid, companion, userUuidByMembershipId, messageId)
    }

    // Joined members only: the push carries the message body, so applicants and members who were
    // banned or left must not receive it.
    private fun publishPushes(
        roomUuid: UUID,
        sender: User,
        members: List<CompanionMember>,
        savedMessage: ChatMessage,
        normalizedMessage: String,
    ) {
        val senderUuid = sender.uuid
        val receivers = members
            .map { it.user }
            .filter { it.uuid != senderUuid }
            .filter { receiver -> !chatSessionTracker.isUserConnected(roomUuid, receiver.uuid) }

        log.info(
            "Notification receivers resolved for chat message. roomUuid={}, senderUuid={}, receiverCount={}",
            roomUuid,
            senderUuid,
            receivers.size,
        )

        receivers.forEach { receiver ->
            publisher.publishEvent(chatPush(receiver, sender, savedMessage, normalizedMessage))
            log.debug(
                "Chat notification event published. roomUuid={}, receiverUuid={}, senderUuid={}",
                roomUuid,
                receiver.uuid,
                senderUuid,
            )
        }
    }

    private fun chatPush(receiver: User, sender: User, savedMessage: ChatMessage, normalizedMessage: String) =
        NotificationEvent(
            userUuid = receiver.uuid,
            payload = NotificationPayload(
                type = NotificationType.CHAT_MESSAGE,
                bodyArgs = mapOf("senderNickname" to sender.nickname, "message" to normalizedMessage),
                data = mapOf(
                    "type" to "CHAT_MESSAGE",
                    "roomUuid" to savedMessage.room.uuid.toString(),
                ),
                // Message + receiver is unique per push; the room uuid is left out because
                // the message already implies it and it pushed the key past dedup_key's
                // 100 chars (#293). Without the message uuid the first outbox row would
                // permanently suppress every later push for this room.
                dedupKey = "chat:${savedMessage.uuid}:${receiver.uuid}",
            ),
        )

    private fun validateMessageSendPermission(members: List<CompanionMember>, roomUuid: UUID, senderUuid: UUID): Post =
        members.firstOrNull { it.user.uuid == senderUuid }?.post
            ?.takeIf { it.progressStatus != CompanionProgressStatus.COMPLETED }
            ?: run {
                log.warn(
                    "User does not have permission to send message to this chat room. roomUuid={}, senderUuid={}",
                    roomUuid,
                    senderUuid,
                )
                throw ChatRoomAccessDeniedException(senderUuid.toString())
            }

    private fun validateMessageBody(message: String) {
        if (message.isBlank()) {
            log.warn("Empty chat message attempt detected.")
            throw EmptyChatMessageException(message)
        }

        if (message.length > 1000) {
            log.warn("Chat message length exceeded the limit. length={}", message.length)
            throw ChatMessageTooLongException(message.length.toString())
        }
    }
}
