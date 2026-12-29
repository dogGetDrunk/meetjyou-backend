package com.dogGetDrunk.meetjyou.chat.room

import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import org.slf4j.LoggerFactory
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
    val companion: ChatRoomCompanion,
    val membershipId: Long,
    val userUuid: UUID,
    val userId: Long,
) {
    companion object {
        private val log = LoggerFactory.getLogger(ChatRoomAccess::class.java)

        /**
         * Checks the row [ChatRoomRepository.findAccess] returned: no row means no room, and a
         * missing or not joined membership (or an unknown user) means no access.
         *
         * @param deniedValue the value the access-denied error carries, as each caller reported it before
         */
        fun from(row: ChatRoomAccessRow?, roomUuid: UUID, userUuid: UUID, deniedValue: String): ChatRoomAccess {
            val found = row ?: throw ChatRoomNotFoundException(roomUuid.toString())
            val membershipId = found.membershipId?.takeIf { found.memberStatus == MemberStatus.JOINED }
            val userId = found.userId
            if (membershipId == null || userId == null) {
                log.warn(
                    "Chat access denied: user is not a joined member. roomUuid={}, partyUuid={}, userUuid={}",
                    roomUuid,
                    found.partyUuid,
                    userUuid,
                )
                throw ChatRoomAccessDeniedException(deniedValue)
            }
            val companion = ChatRoomCompanion(found.partyUuid, found.postUuid, found.hidden)
            return ChatRoomAccess(roomUuid, found.roomId, companion, membershipId, userUuid, userId)
        }
    }
}
