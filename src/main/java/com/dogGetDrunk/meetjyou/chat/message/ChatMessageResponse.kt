package com.dogGetDrunk.meetjyou.chat.message

import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.fasterxml.jackson.annotation.JsonFormat
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

data class ChatMessageResponse(
    val messageId: Long,
    val uuid: String,
    val roomUuid: String,
    val senderUuid: String,
    val senderNickname: String,
    // Whether senderNickname is the withdrawn placeholder (#207).
    val isWithdrawn: Boolean,
    val body: String,
    // Always three fraction digits: the default drops a zero fraction, and the installed apps can't
    // read a time without one, so they show the current time instead (#437).
    @get:JsonFormat(shape = JsonFormat.Shape.STRING, pattern = UTC_MILLIS_PATTERN, timezone = "UTC")
    // The docs generator reformats the example and would drop a zero fraction there too.
    @get:Schema(description = "보낸 시각. UTC, 항상 소수 초 3자리(0이어도 .000Z)", example = "2026-12-31T01:02:03.789Z")
    val createdAt: Instant,
    val unreadCount: Long,
) {
    companion object {
        private const val UTC_MILLIS_PATTERN = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"

        // Shared by history reads and the live broadcast, so both show the sender the same way.
        fun of(chatMessage: ChatMessage, unreadCount: Long): ChatMessageResponse {
            val sender = UserDisplay.of(chatMessage.sender)
            return ChatMessageResponse(
                messageId = chatMessage.id,
                uuid = chatMessage.uuid.toString(),
                roomUuid = chatMessage.room.uuid.toString(),
                senderUuid = chatMessage.sender.uuid.toString(),
                senderNickname = sender.nickname,
                isWithdrawn = sender.isWithdrawn,
                body = chatMessage.body,
                createdAt = chatMessage.createdAt,
                unreadCount = unreadCount,
            )
        }
    }
}
