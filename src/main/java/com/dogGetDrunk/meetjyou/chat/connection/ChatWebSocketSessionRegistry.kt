package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.config.property.WebSocketProperties
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Lazy
import org.springframework.scheduling.TaskScheduler
import org.springframework.stereotype.Component
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.WebSocketHandler
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.WebSocketHandlerDecorator
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory
import java.io.IOException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture

/**
 * Holds every open chat WebSocket so the server can close the ones a user is no longer allowed to
 * keep (kicked, left, withdrawn). Without this, access checks only run on CONNECT / SUBSCRIBE and an
 * already-open session keeps receiving the room's broadcasts until the client reconnects.
 *
 * Sessions are matched on the attributes [ChatConnectHandler] sets on CONNECT (the STOMP session
 * attributes are the WebSocket session's attribute map). One connection serves one room.
 *
 * It also closes a socket that does not pass CONNECT in time, so an anonymous one can't stay open.
 */
@Component
class ChatWebSocketSessionRegistry(
    private val properties: WebSocketProperties,
    // The broker's own scheduler: a close stuck on a slow client must not delay the @Scheduled jobs,
    // and another executor bean could move the chat channels onto other threads. Lazy, because the
    // broker configuration that creates it also depends on this registry.
    @Lazy @Qualifier("messageBrokerTaskScheduler") private val scheduler: TaskScheduler,
) : WebSocketHandlerDecoratorFactory {

    private val log = LoggerFactory.getLogger(ChatWebSocketSessionRegistry::class.java)

    private val sessions: MutableMap<String, WebSocketSession> = ConcurrentHashMap()
    private val connectTimeouts: MutableMap<String, ScheduledFuture<*>> = ConcurrentHashMap()

    override fun decorate(handler: WebSocketHandler): WebSocketHandler =
        object : WebSocketHandlerDecorator(handler) {
            override fun afterConnectionEstablished(session: WebSocketSession) {
                sessions[session.id] = session
                scheduleConnectTimeout(session)
                super.afterConnectionEstablished(session)
            }

            override fun afterConnectionClosed(session: WebSocketSession, closeStatus: CloseStatus) {
                sessions.remove(session.id)
                connectTimeouts.remove(session.id)?.cancel(false)
                super.afterConnectionClosed(session, closeStatus)
            }
        }

    private fun scheduleConnectTimeout(session: WebSocketSession) {
        val deadline = Instant.now().plus(properties.connectTimeout)
        connectTimeouts[session.id] = scheduler.schedule({ closeIfNotConnected(session) }, deadline)
    }

    // No ERROR frame: there is no command to answer, so the close reason is the signal.
    private fun closeIfNotConnected(session: WebSocketSession) {
        connectTimeouts.remove(session.id)
        // Read when the timer fires, not when it was set: a CONNECT may have just gone through.
        if (!session.isOpen || session.attributes[ChatSessionAttributes.USER_UUID] != null) return
        close(session, CONNECT_TIMEOUT_REASON)
    }

    /** Closes [userUuid]'s sessions bound to [roomUuid], or to every room when [roomUuid] is null. */
    fun closeSessions(userUuid: UUID, roomUuid: UUID?, reason: String) {
        // Linear scan over open sessions: revocations are rare and the session count is small.
        sessions.values
            .filter { it.belongsTo(userUuid, roomUuid) }
            .forEach { close(it, reason) }
    }

    private fun WebSocketSession.belongsTo(userUuid: UUID, roomUuid: UUID?): Boolean {
        if (attributes[ChatSessionAttributes.USER_UUID] != userUuid) return false
        return roomUuid == null || attributes[ChatSessionAttributes.ROOM_UUID] == roomUuid
    }

    private fun close(session: WebSocketSession, reason: String) {
        try {
            session.close(CloseStatus.POLICY_VIOLATION.withReason(reason))
            log.info(
                "Chat session closed by the server. sessionId={}, userUuid={}, reason={}",
                session.id,
                session.attributes[ChatSessionAttributes.USER_UUID],
                reason,
            )
        } catch (e: IOException) {
            log.warn("Failed to close chat session. sessionId={}, reason={}", session.id, reason, e)
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_REASON = "CONNECT_TIMEOUT"
    }
}
