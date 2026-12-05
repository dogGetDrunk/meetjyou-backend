package com.dogGetDrunk.meetjyou.chat.connection

import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.stereotype.Component
import org.springframework.web.socket.messaging.SessionDisconnectEvent
import java.util.UUID

// Connect side effects run in ChatRoomEntry, on CONNECT itself: a SessionConnectEvent listener
// can't reject the connection.
@Component
class WebSocketEventListener(
    private val chatSessionTracker: ChatSessionTracker,
) {

    private val log = LoggerFactory.getLogger(WebSocketEventListener::class.java)

    @EventListener
    fun handleDisconnect(event: SessionDisconnectEvent) {
        val accessor = StompHeaderAccessor.wrap(event.message)
        val sessionAttributes = accessor.sessionAttributes ?: return

        val roomUuid = sessionAttributes[ChatSessionAttributes.ROOM_UUID] as? UUID
        val userUuid = sessionAttributes[ChatSessionAttributes.USER_UUID] as? UUID
        val sessionId = accessor.sessionId

        if (roomUuid == null || userUuid == null || sessionId == null) {
            log.warn("WebSocket disconnect event ignored because session attributes are missing.")
            return
        }

        chatSessionTracker.disconnectUser(roomUuid, userUuid, sessionId)

        log.info("WebSocket connection closed. roomUuid={}, userUuid={}, sessionId={}", roomUuid, userUuid, sessionId)
    }
}
