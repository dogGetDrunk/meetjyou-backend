package com.dogGetDrunk.meetjyou.chat.room

import java.util.UUID

/**
 * A user's checked access to one room: the room exists and the user is a joined member of its
 * party. Resolved once (CONNECT in `ChatStompInterceptor`, party approval in `ChatParticipantService`)
 * and handed to the room entry steps so they don't look the party and membership up again. The ids
 * let the entry write by reference instead of loading the room and user.
 */
data class ChatRoomAccess(
    val roomUuid: UUID,
    val roomId: Long,
    val partyUuid: UUID,
    val membershipId: Long,
    val userUuid: UUID,
    val userId: Long,
)
