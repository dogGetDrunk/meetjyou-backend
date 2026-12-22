package com.dogGetDrunk.meetjyou.chat.event

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class ChatRoomEventBroadcaster(
    private val publisher: ApplicationEventPublisher,
) {

    fun broadcastPartyCompleted(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        actorUserUuid: UUID,
    ) {
        broadcast(
            ChatRoomEvent(
                type = ChatRoomEventType.PARTY_COMPLETED,
                roomUuid = roomUuid,
                partyUuid = companion.partyUuid,
                postUuid = companion.postUuid,
                actorUserUuid = actorUserUuid,
            )
        )
    }

    fun broadcastMemberJoined(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        targetUserUuid: UUID,
    ) {
        broadcast(
            ChatRoomEvent(
                type = ChatRoomEventType.MEMBER_JOINED,
                roomUuid = roomUuid,
                partyUuid = companion.partyUuid,
                postUuid = companion.postUuid,
                actorUserUuid = targetUserUuid,
                targetUserUuid = targetUserUuid,
            )
        )
    }

    fun broadcastMemberBanned(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        actorUserUuid: UUID,
        targetUserUuid: UUID,
    ) {
        broadcast(
            ChatRoomEvent(
                type = ChatRoomEventType.MEMBER_BANNED,
                roomUuid = roomUuid,
                partyUuid = companion.partyUuid,
                postUuid = companion.postUuid,
                actorUserUuid = actorUserUuid,
                targetUserUuid = targetUserUuid,
            )
        )
    }

    fun broadcastMemberLeft(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        targetUserUuid: UUID,
    ) {
        broadcast(
            ChatRoomEvent(
                type = ChatRoomEventType.MEMBER_LEFT,
                roomUuid = roomUuid,
                partyUuid = companion.partyUuid,
                postUuid = companion.postUuid,
                actorUserUuid = targetUserUuid,
                targetUserUuid = targetUserUuid,
            )
        )
    }

    fun broadcastChatReadUpdated(
        roomUuid: UUID,
        companion: ChatRoomCompanion,
        readerUserUuid: UUID,
        previousLastReadMessageId: Long?,
        currentLastReadMessageId: Long,
    ) {
        broadcast(
            ChatRoomEvent(
                type = ChatRoomEventType.CHAT_READ_UPDATED,
                roomUuid = roomUuid,
                partyUuid = companion.partyUuid,
                postUuid = companion.postUuid,
                readerUserUuid = readerUserUuid,
                previousLastReadMessageId = previousLastReadMessageId,
                currentLastReadMessageId = currentLastReadMessageId,
            )
        )
    }

    // Sent by ChatBroadcastListener after the caller's transaction commits.
    private fun broadcast(event: ChatRoomEvent) {
        publisher.publishEvent(event)
    }
}
