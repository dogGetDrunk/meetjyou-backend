package com.dogGetDrunk.meetjyou.chat.room.dto

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import java.util.UUID

data class ChatRoomResponse(
    val uuid: UUID,
    val partyUuid: UUID,
    /** Null while the companion is a draft without a visible post. */
    val postUuid: UUID?,
) {
    companion object {
        fun of(chatRoom: ChatRoom) = ChatRoomResponse(
            uuid = chatRoom.uuid,
            partyUuid = chatRoom.post.legacyPartyUuid,
            postUuid = chatRoom.post.publicUuid,
        )
    }
}
