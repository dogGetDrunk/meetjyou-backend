package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.config.property.WebSocketProperties
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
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
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(
    properties = [
        "app.websocket.connect-timeout=1s",
        "app.websocket.send-rate-per-second=2",
        "app.websocket.send-burst=3",
        "app.websocket.max-subscriptions=2",
    ],
)
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatCustomConfigAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var webSocketProperties: WebSocketProperties

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var messagingTemplate: SimpMessagingTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val clients = mutableListOf<WireClient>()

    private class WireClient(
        val session: WebSocketSession,
        val frames: LinkedBlockingQueue<String>,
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
                val closeStatus = CompletableFuture<CloseStatus>()
                val handler = object : TextWebSocketHandler() {
                    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
                        frames.add(message.payload)
                    }

                    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
                        closeStatus.complete(status)
                    }
                }
                val session = StandardWebSocketClient()
                    .execute(handler, "ws://localhost:$port/ws-chat")
                    .get(OPEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                return WireClient(session, frames, closeStatus).also { clients.add(it) }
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

        given("AC16 overridden app.websocket properties") {
            `when`("the context starts with custom values") {
                then("WebSocketProperties binds all four overridden values") {
                    webSocketProperties.connectTimeout shouldBe Duration.ofSeconds(CUSTOM_TIMEOUT_SECONDS)
                    webSocketProperties.sendRatePerSecond shouldBe CUSTOM_RATE
                    webSocketProperties.sendBurst shouldBe CUSTOM_BURST
                    webSocketProperties.maxSubscriptions shouldBe CUSTOM_MAX_SUBS
                }
            }
        }

        given("AC6 unauthenticated connect timeout (custom 1s)") {
            `when`("client opens WebSocket and sends nothing") {
                then("server closes with code 1008 and reason CONNECT_TIMEOUT without ERROR") {
                    val startNanos = System.nanoTime()
                    val client = WireClient.open(port, clients)

                    val status = client.closeStatus.get(CLOSE_WAIT_MILLIS, TimeUnit.MILLISECONDS)
                    val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos)
                    status.code shouldBe CloseStatus.POLICY_VIOLATION.code
                    status.reason shouldBe CONNECT_TIMEOUT_REASON
                    (elapsedMillis >= MIN_TIMEOUT_WAIT_MILLIS) shouldBe true
                    client.frames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()
                }
            }

            `when`("client opens WebSocket and sends only heartbeats") {
                then("server still closes with code 1008 and reason CONNECT_TIMEOUT without ERROR") {
                    val client = WireClient.open(port, clients)
                    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(CLOSE_WAIT_MILLIS)
                    while (System.nanoTime() < deadline && !client.closeStatus.isDone) {
                        if (client.session.isOpen) runCatching { client.send("\n") }
                        Thread.sleep(HEARTBEAT_INTERVAL_MILLIS)
                    }

                    val status = client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                    status.code shouldBe CloseStatus.POLICY_VIOLATION.code
                    status.reason shouldBe CONNECT_TIMEOUT_REASON
                    client.frames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()
                }
            }
        }

        given("AC7 authenticated before connect timeout") {
            `when`("client connects within 1s and stays connected past 1.5s") {
                then("connection remains open and can send messages") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connected(data.roomUuid, data.userUuid)
                    client.send("SUBSCRIBE\nid:$ROOM_SUB\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    awaitRoomReady(client, data.roomUuid)

                    Thread.sleep(STAY_CONNECTED_MILLIS)

                    client.session.isOpen shouldBe true
                    client.closeStatus.isDone shouldBe false
                    val body = """{"roomUuid":"${data.roomUuid}","message":"after-timeout-ac7"}"""
                    client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    client.awaitMatching(TIMEOUT_MILLIS) { it.contains("after-timeout-ac7") }.shouldNotBeNull()
                }
            }
        }

        given("AC16 overridden send rate (2/s) and burst (3)") {
            `when`("client sends 4 messages, rests 1s, sends 2, then sends 1 more") {
                then("custom burst 3 and rate 2/s are enforced at runtime") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connected(data.roomUuid, data.userUuid)
                    client.send("SUBSCRIBE\nid:$ROOM_SUB\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    client.send("SUBSCRIBE\nid:$ERR_SUB\ndestination:$ERROR_QUEUE\n\n$NUL")
                    awaitRoomReady(client, data.roomUuid)
                    Thread.sleep(ERR_QUEUE_WAIT_MILLIS)
                    client.frames.clear()

                    repeat(CUSTOM_BURST_ATTEMPT) { idx ->
                        val body = """{"roomUuid":"${data.roomUuid}","message":"cb-$idx"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    }
                    val (burstOk, burstErr) = collectCounts(client, CUSTOM_BURST_ATTEMPT)
                    burstOk shouldBe CUSTOM_BURST.toInt()
                    burstErr.shouldHaveSize(1)
                    val parsed = objectMapper.readValue(
                        burstErr.first().substringAfter("\n\n").trimEnd('\u0000'),
                        Map::class.java,
                    )
                    parsed["errorCode"] shouldBe ErrorCode.RATE_LIMIT_EXCEEDED.name

                    Thread.sleep(REFILL_WAIT_MILLIS)
                    client.frames.clear()

                    repeat(CUSTOM_REFILL_ATTEMPT) { idx ->
                        val body = """{"roomUuid":"${data.roomUuid}","message":"cr-$idx"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    }
                    val (refillOk, refillErr) = collectCounts(client, CUSTOM_REFILL_ATTEMPT)
                    refillOk shouldBe CUSTOM_RATE.toInt()
                    refillErr.shouldHaveSize(1)
                    client.session.isOpen shouldBe true
                }
            }
        }

        given("AC16 overridden max-subscriptions (2)") {
            `when`("client creates 2 subscriptions and then a 3rd") {
                then("2 are accepted and the 3rd is rejected with CHAT_SUBSCRIPTION_LIMIT_EXCEEDED") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connected(data.roomUuid, data.userUuid)
                    client.send("SUBSCRIBE\nid:s1\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    client.send("SUBSCRIBE\nid:s2\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL")
                    client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
                    client.session.isOpen shouldBe true

                    client.send("SUBSCRIBE\nid:s3\ndestination:$ERROR_QUEUE\n\n$NUL")
                    assertRejected(client, ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED)
                }
            }
        }
    }

    private fun connected(roomUuid: UUID, userUuid: UUID): WireClient {
        val client = WireClient.open(port, clients)
        val token = jwtProvider.generateAccessToken(userUuid, Role.USER)
        val auth = "Authorization:Bearer $token\n"
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nroomUuid:$roomUuid\n$auth\n$NUL")
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        return client
    }

    private fun awaitRoomReady(client: WireClient, roomUuid: UUID) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            messagingTemplate.convertAndSend("/sub/chat/room/$roomUuid", mapOf("marker" to CONTROL_MARKER))
            if (client.awaitMatching(CONTROL_RETRY_MILLIS) { it.contains(CONTROL_MARKER) } != null) return
        }
        error("room subscription never became routable")
    }

    private fun collectCounts(client: WireClient, expectedTotal: Int): Pair<Int, List<String>> {
        var delivered = 0
        val errors = mutableListOf<String>()
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MILLIS)
        while (delivered + errors.size < expectedTotal) {
            val remaining = deadline - System.nanoTime()
            val frame = if (remaining > 0L) client.frames.poll(remaining, TimeUnit.NANOSECONDS) else null
            if (frame == null) break
            when {
                frame.contains("\nsubscription:$ERR_SUB\n") -> errors.add(frame)
                frame.contains("\nsubscription:$ROOM_SUB\n") -> delivered++
            }
        }
        return delivered to errors
    }

    private fun assertRejected(client: WireClient, errorCode: ErrorCode) {
        val error = client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("ERROR\n") }.shouldNotBeNull()
        error shouldContain "\nmessage:${errorCode.name}\n"
        val parsed = objectMapper.readValue(error.substringAfter("\n\n").trimEnd('\u0000'), Map::class.java)
        parsed["errorCode"] shouldBe errorCode.name
        parsed["status"] shouldBe errorCode.status.value()
        client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
    }

    private companion object {
        const val NUL = "\u0000"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val ROOM_SUB = "room-sub"
        const val ERR_SUB = "err-sub"
        const val CONTROL_MARKER = "control-ready"
        const val CONNECT_TIMEOUT_REASON = "CONNECT_TIMEOUT"
        const val CUSTOM_TIMEOUT_SECONDS = 1L
        const val CUSTOM_RATE = 2L
        const val CUSTOM_BURST = 3L
        const val CUSTOM_MAX_SUBS = 2
        const val CUSTOM_BURST_ATTEMPT = 4
        const val CUSTOM_REFILL_ATTEMPT = 3
        const val CLOSE_WAIT_MILLIS = 4000L
        const val MIN_TIMEOUT_WAIT_MILLIS = 800L
        const val HEARTBEAT_INTERVAL_MILLIS = 250L
        const val STAY_CONNECTED_MILLIS = 1500L
        const val REFILL_WAIT_MILLIS = 1050L
        const val ERR_QUEUE_WAIT_MILLIS = 300L
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val CONTROL_RETRY_MILLIS = 300L
        const val SILENCE_MILLIS = 400L
    }
}
