package com.dogGetDrunk.meetjyou.chat.dto

import java.time.Instant
import java.util.UUID

data class ChatRoomSummaryResponse(
    val roomUuid: UUID,
    val partyUuid: UUID,
    /** Null while the companion is a draft without a visible post. */
    val postUuid: UUID?,
    val partyName: String,
    val lastMessage: String?,
    val lastMessageAt: Instant?,
    val unreadCount: Long,
)
