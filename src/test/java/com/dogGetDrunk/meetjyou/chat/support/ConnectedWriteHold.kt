package com.dogGetDrunk.meetjyou.chat.support

import org.springframework.web.socket.WebSocketHandler
import org.springframework.web.socket.WebSocketMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration
import org.springframework.web.socket.handler.WebSocketHandlerDecorator
import org.springframework.web.socket.handler.WebSocketSessionDecorator
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Makes the server refuse a command while it is still writing CONNECTED, an overlap that otherwise
 * lasts microseconds: the client already has the frame, but the server's write does not return until
 * the client's next command has arrived and had time to be refused. Idle until [arm]; one connection
 * at a time.
 */
class ConnectedWriteHold : WebSocketMessageBrokerConfigurer {

    @Volatile
    private var commands: CountDownLatch? = null

    /** True once a command arrived during the held write, so a pass cannot come from a missed overlap. */
    @Volatile
    var overlapped = false
        private set

    fun arm() {
        overlapped = false
        commands = CountDownLatch(COMMANDS_UNTIL_REFUSAL)
    }

    fun disarm() {
        commands = null
    }

    override fun configureWebSocketTransport(registration: WebSocketTransportRegistration) {
        registration.addDecoratorFactory { handler -> HoldingHandler(handler) }
    }

    private inner class HoldingHandler(handler: WebSocketHandler) : WebSocketHandlerDecorator(handler) {
        override fun afterConnectionEstablished(session: WebSocketSession) =
            super.afterConnectionEstablished(HoldingSession(session))

        override fun handleMessage(session: WebSocketSession, message: WebSocketMessage<*>) {
            commands?.countDown()
            super.handleMessage(session, message)
        }
    }

    private inner class HoldingSession(session: WebSocketSession) : WebSocketSessionDecorator(session) {
        override fun sendMessage(message: WebSocketMessage<*>) {
            super.sendMessage(message)
            val awaited = commands ?: return
            if (!message.payload.toString().startsWith("CONNECTED\n")) return
            overlapped = awaited.await(ARRIVAL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            Thread.sleep(REFUSAL_MILLIS)
        }
    }

    private companion object {
        // The CONNECT that opens the session, then the command to refuse.
        const val COMMANDS_UNTIL_REFUSAL = 2
        const val ARRIVAL_TIMEOUT_SECONDS = 5L
        const val REFUSAL_MILLIS = 300L
    }
}
