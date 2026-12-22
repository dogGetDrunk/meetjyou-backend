package com.dogGetDrunk.meetjyou.chat.room

import com.dogGetDrunk.meetjyou.post.Post
import java.util.UUID

/**
 * How a room event names the companion of its room: [partyUuid] for the old app, [postUuid] for the new
 * one, null while the post is a hidden draft.
 */
data class ChatRoomCompanion(val partyUuid: UUID, val postUuid: UUID?) {

    /** For queries, which read the columns as they are: a hidden post's uuid is never handed out. */
    constructor(partyUuid: UUID, uuid: UUID, hidden: Boolean) : this(partyUuid, if (hidden) null else uuid)

    companion object {
        fun of(post: Post) = ChatRoomCompanion(partyUuid = post.legacyPartyUuid, postUuid = post.publicUuid)
    }
}
