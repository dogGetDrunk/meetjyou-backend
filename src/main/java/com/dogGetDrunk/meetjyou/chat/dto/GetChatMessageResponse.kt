package com.dogGetDrunk.meetjyou.chat.dto

import com.dogGetDrunk.meetjyou.chat.message.ChatMessageResponse
import java.time.Instant
import java.util.UUID

data class GetChatMessagesResponse(
    val messages: List<ChatMessageResponse>,
    val nextCursor: UUID?,
    /** When the companion plan's notice last changed; null without a notice. Same on every page. */
    val noticeUpdatedAt: Instant?,
)
