package com.dogGetDrunk.meetjyou.acceptance.companionapi.support

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * One chat connection speaking STOMP over a plain WebSocket, so a test reads every frame and the
 * close status exactly as the app would; the STOMP client hides the close reason.
 */
class RoomSocket private constructor(
    private val session: WebSocketSession,
    private val frames: CopyOnWriteArrayList<String>,
    private val closing: CompletableFuture<CloseStatus>,
) : AutoCloseable {
    private val mapper = ObjectMapper()

    /** Whether the server let this connection into the room. */
    fun isAccepted(): Boolean {
        val first = poll { frames.firstOrNull { it.startsWith(CONNECTED) || it.startsWith("ERROR") } }
        return first?.startsWith(CONNECTED) ?: false
    }

    fun subscribe(destination: String): RoomSocket {
        transmit("SUBSCRIBE\nid:sub-${UUID.randomUUID()}\ndestination:$destination\n\n$NUL")
        Thread.sleep(SETTLE_MILLIS)
        return this
    }

    fun say(room: String, text: String) {
        val body = """{"roomUuid":"$room","message":"$text"}"""
        transmit("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
    }

    /** The first message body matching [wanted], whatever arrived before it. */
    fun awaitBody(wanted: (JsonNode) -> Boolean): JsonNode =
        poll { frames.mapNotNull { bodyOf(it) }.firstOrNull(wanted) } ?: error("no such message in $frames")

    fun awaitClose(): CloseStatus = closing.get(WAIT_SECONDS, TimeUnit.SECONDS)

    override fun close() {
        if (session.isOpen) session.close()
    }

    private fun transmit(frame: String) = session.sendMessage(TextMessage(frame))

    private fun bodyOf(frame: String): JsonNode? {
        if (!frame.startsWith("MESSAGE")) return null
        return runCatching { mapper.readTree(frame.substringAfter("\n\n").trimEnd(NUL)) }.getOrNull()
    }

    private fun <T : Any> poll(read: () -> T?): T? {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS)
        var found = read()
        while (found == null && System.nanoTime() < deadline) {
            Thread.sleep(POLL_MILLIS)
            found = read()
        }
        return found
    }

    companion object {
        private const val NUL = '\u0000'
        private const val CONNECTED = "CONNECTED"
        private const val WAIT_SECONDS = 10L
        private const val POLL_MILLIS = 50L
        private const val SETTLE_MILLIS = 300L

        fun connect(port: Int, room: String, token: String): RoomSocket {
            val frames = CopyOnWriteArrayList<String>()
            val closing = CompletableFuture<CloseStatus>()
            val handler = object : TextWebSocketHandler() {
                override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
                    frames.add(message.payload)
                }

                override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
                    closing.complete(status)
                }
            }
            val session = StandardWebSocketClient().execute(handler, "ws://localhost:$port/ws-chat")
                .get(WAIT_SECONDS, TimeUnit.SECONDS)
            val socket = RoomSocket(session, frames, closing)
            socket.transmit(
                "CONNECT\naccept-version:1.2\nhost:localhost\nroomUuid:$room\nAuthorization:Bearer $token\n\n$NUL",
            )
            return socket
        }
    }
}
