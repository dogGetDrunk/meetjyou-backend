package com.dogGetDrunk.meetjyou.chat.dto

import com.dogGetDrunk.meetjyou.post.PostStatus
import java.time.Instant
import java.util.UUID

data class ChatRoomSummaryResponse(
    val roomUuid: UUID,
    val partyUuid: UUID,
    /** Null while the companion is a draft without a visible post. */
    val postUuid: UUID?,
    val partyName: String,
    val title: String,
    val status: PostStatus,
    val itinStart: Instant,
    val itinFinish: Instant,
    val lastMessage: String?,
    val lastMessageAt: Instant?,
    val unreadCount: Long,
)
