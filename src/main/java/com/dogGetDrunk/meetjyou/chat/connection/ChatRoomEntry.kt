package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.chat.ChatReadService
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipant
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccess
import com.dogGetDrunk.meetjyou.common.exception.violatedConstraintName
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Component

/**
 * The side effects of an accepted CONNECT, run by [ChatStompInterceptor] before the broker answers.
 * Spring publishes SessionConnectEvent only after the CONNECT went through and swallows a listener's
 * exception, so running them there left a failed entry as an open but untracked connection (pushes
 * while in the room, cursor stuck). Here a failure rejects the CONNECT with an ERROR frame instead,
 * and CONNECTED means the entry is done.
 *
 * No transaction of its own: each step commits by itself, so the participant insert can lose a
 * unique race without dooming the read update. A failed read update leaves the participant row,
 * which only records that the user entered the room once.
 */
@Component
class ChatRoomEntry(
    private val chatSessionTracker: ChatSessionTracker,
    private val chatParticipantService: ChatParticipantService,
    private val chatReadService: ChatReadService,
) {

    private val log = LoggerFactory.getLogger(ChatRoomEntry::class.java)

    // Presence goes first so a message sent during the entry already counts this user as connected:
    // it is marked read for them and sends them no push.
    fun enter(access: ChatRoomAccess, sessionId: String) {
        val roomUuid = access.roomUuid
        val userUuid = access.userUuid
        chatSessionTracker.connectUser(roomUuid, userUuid, sessionId)
        var entered = false
        try {
            enterRoom(access)
            chatReadService.markLatestMessageAsReadOnEntry(access)
            entered = true
        } finally {
            if (!entered) chatSessionTracker.disconnectUser(roomUuid, userUuid, sessionId)
        }
        log.info("Chat room entered. roomUuid={}, userUuid={}, sessionId={}", roomUuid, userUuid, sessionId)
    }

    // Two sessions of the same user connecting at once both pass enterRoom's existence check; the
    // loser's own transaction rolled back, and the winner's row already records the entry.
    private fun enterRoom(access: ChatRoomAccess) {
        try {
            chatParticipantService.enterRoom(access)
        } catch (e: DataIntegrityViolationException) {
            if (e.violatedConstraintName() != ChatParticipant.UNIQUE_USER_ROOM) throw e
            log.info(
                "Concurrent connect already tracked the room entry. roomUuid={}, userUuid={}",
                access.roomUuid,
                access.userUuid,
            )
        }
    }
}
