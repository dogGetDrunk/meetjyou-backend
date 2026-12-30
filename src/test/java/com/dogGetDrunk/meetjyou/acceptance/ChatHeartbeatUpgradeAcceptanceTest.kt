package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompErrorHandler
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.user.Role
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestPropertySource
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = ["app.websocket.connect-timeout=1s"])
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatHeartbeatUpgradeAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var messagingTemplate: SimpMessagingTemplate

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val clients = mutableListOf<WireClient>()
    private val errorHandlerLogger = LoggerFactory.getLogger(ChatStompErrorHandler::class.java) as Logger

    private class WireClient(
        val session: WebSocketSession,
        private val frames: LinkedBlockingQueue<String>,
        val receivedFrames: CopyOnWriteArrayList<String>,
        val closeStatus: CompletableFuture<CloseStatus>,
    ) {
        fun send(frame: String) = session.sendMessage(TextMessage(frame))

        fun awaitMatching(timeoutMillis: Long, predicate: (String) -> Boolean): String? {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
            var found: String? = null
            while (found == null) {
                val remaining = deadline - System.nanoTime()
                val frame = if (remaining > 0L) frames.poll(remaining, TimeUnit.NANOSECONDS) else null
                if (frame == null) break
                if (predicate(frame)) found = frame
            }
            return found
        }

        fun close() {
            if (session.isOpen) session.close()
        }

        companion object {
            fun open(port: Int, clients: MutableList<WireClient>): WireClient {
                val frames = LinkedBlockingQueue<String>()
                val receivedFrames = CopyOnWriteArrayList<String>()
                val closeStatus = CompletableFuture<CloseStatus>()
                val handler = object : TextWebSocketHandler() {
                    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
                        receivedFrames.add(message.payload)
                        frames.add(message.payload)
                    }

                    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
                        closeStatus.complete(status)
                    }
                }
                val session = StandardWebSocketClient()
                    .execute(handler, "ws://localhost:$port/ws-chat")
                    .get(OPEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                return WireClient(session, frames, receivedFrames, closeStatus).also { clients.add(it) }
            }
        }
    }

    init {
        extensions(SpringExtension())

        afterEach {
            clients.forEach { it.close() }
            clients.clear()
            chatTestDataHelper.cleanup()
        }

        given("AC9 heartbeats before authentication") {
            `when`("client sends only heartbeats until the connect timeout") {
                then("it receives no ERROR, handler logs nothing, and server closes with 1008 CONNECT_TIMEOUT") {
                    withErrorHandlerLogs { appender ->
                        val client = WireClient.open(port, clients)
                        sendHeartbeatsUntilClosed(client)

                        val status = client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                        status.code shouldBe CloseStatus.POLICY_VIOLATION.code
                        status.reason shouldBe CONNECT_TIMEOUT_REASON
                        client.receivedFrames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()
                        appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
                    }
                }
            }
        }

        given("AC9 heartbeats after authentication") {
            `when`("authenticated client sends heartbeats past the connect timeout") {
                then("connection stays open, no ERROR or handler log is emitted, and SEND still succeeds") {
                    withErrorHandlerLogs { appender ->
                        val data = chatTestDataHelper.createTestData()
                        val client = connected(data.roomUuid, data.userUuid)
                        client.send("SUBSCRIBE\nid:room\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                        awaitRoomReady(client, data.roomUuid)

                        sendHeartbeatsFor(client, POST_LOGIN_HOLD_MILLIS)

                        client.session.isOpen shouldBe true
                        client.closeStatus.isDone shouldBe false
                        client.receivedFrames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()
                        appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
                        val body = """{"roomUuid":"${data.roomUuid}","message":"$AFTER_HEARTBEAT_MESSAGE"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                        client.awaitMatching(TIMEOUT_MILLIS) { it.contains(AFTER_HEARTBEAT_MESSAGE) }
                            .shouldNotBeNull()
                    }
                }
            }
        }
    }

    private fun connected(roomUuid: UUID, userUuid: UUID): WireClient {
        val client = WireClient.open(port, clients)
        val token = jwtProvider.generateAccessToken(userUuid, Role.USER)
        val frame = listOf(
            "CONNECT",
            "accept-version:1.2",
            "host:localhost",
            "roomUuid:$roomUuid",
            "Authorization:Bearer $token",
            "",
            NUL,
        ).joinToString("\n")
        client.send(frame)
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        return client
    }

    private fun sendHeartbeatsUntilClosed(client: WireClient) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(CLOSE_WAIT_MILLIS)
        while (System.nanoTime() < deadline && !client.closeStatus.isDone) {
            if (client.session.isOpen) runCatching { client.send(HEARTBEAT_FRAME) }
            Thread.sleep(HEARTBEAT_INTERVAL_MILLIS)
        }
    }

    private fun sendHeartbeatsFor(client: WireClient, durationMillis: Long) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(durationMillis)
        while (System.nanoTime() < deadline) {
            client.send(HEARTBEAT_FRAME)
            Thread.sleep(HEARTBEAT_INTERVAL_MILLIS)
        }
    }

    private fun awaitRoomReady(client: WireClient, roomUuid: UUID) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            messagingTemplate.convertAndSend("/sub/chat/room/$roomUuid", mapOf("marker" to CONTROL_MARKER))
            if (client.awaitMatching(CONTROL_RETRY_MILLIS) { it.contains(CONTROL_MARKER) } != null) return
        }
        error("room subscription never became routable")
    }

    private fun withErrorHandlerLogs(block: (ListAppender<ILoggingEvent>) -> Unit) {
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        errorHandlerLogger.addAppender(appender)
        try {
            block(appender)
        } finally {
            errorHandlerLogger.detachAppender(appender)
            appender.stop()
        }
    }

    private companion object {
        const val NUL = "\u0000"
        const val HEARTBEAT_FRAME = "\n"
        const val CONNECT_TIMEOUT_REASON = "CONNECT_TIMEOUT"
        const val CONTROL_MARKER = "control-ready"
        const val AFTER_HEARTBEAT_MESSAGE = "after-heartbeat-ac9"
        const val CLOSE_WAIT_MILLIS = 4000L
        const val POST_LOGIN_HOLD_MILLIS = 1500L
        const val HEARTBEAT_INTERVAL_MILLIS = 200L
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val CONTROL_RETRY_MILLIS = 300L
    }
}
