package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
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
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatLimitsAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var chatMessageRepository: ChatMessageRepository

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

        given("AC8 send burst boundary") {
            `when`("a connection sends exactly 20 messages at once") {
                then("all 20 are saved and delivered without any rate-limit error") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedAndSubscribed(data.roomUuid, data.userUuid)

                    repeat(DEFAULT_BURST) { idx ->
                        val body = """{"roomUuid":"${data.roomUuid}","message":"ac8-$idx"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    }

                    val (delivered, errors, fatal) = collectUntil(client, DEFAULT_BURST)
                    delivered.shouldHaveSize(DEFAULT_BURST)
                    errors.shouldBeEmpty()
                    fatal.shouldBeEmpty()
                    chatMessageRepository.findAll().shouldHaveSize(DEFAULT_BURST)
                    client.session.isOpen shouldBe true
                }
            }
        }

        given("AC9 exceeding send burst") {
            `when`("a connection sends 25 messages at once") {
                then("20 are saved and delivered, 5 get RATE_LIMIT_EXCEEDED, and connection stays open") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedAndSubscribed(data.roomUuid, data.userUuid)

                    repeat(BURST_OVERFLOW_TOTAL) { idx ->
                        val body = """{"roomUuid":"${data.roomUuid}","message":"ac9-$idx"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    }

                    val (delivered, errors, fatal) = collectUntil(client, BURST_OVERFLOW_TOTAL)
                    delivered.shouldHaveSize(DEFAULT_BURST)
                    errors.shouldHaveSize(BURST_OVERFLOW_EXCESS)
                    fatal.shouldBeEmpty()
                    errors.forEach { raw ->
                        val json = raw.substringAfter("\n\n").trimEnd('\u0000')
                        val parsed = objectMapper.readValue(json, Map::class.java)
                        parsed["errorCode"] shouldBe ErrorCode.RATE_LIMIT_EXCEEDED.name
                        parsed["status"] shouldBe ErrorCode.RATE_LIMIT_EXCEEDED.status.value()
                    }
                    val deliveredBodies = delivered.map { raw ->
                        val json = raw.substringAfter("\n\n").trimEnd('\u0000')
                        val body = objectMapper.readValue(json, Map::class.java)["body"] as? String
                        body.shouldNotBeNull()
                    }
                    chatMessageRepository.findAll().map { it.body } shouldContainExactlyInAnyOrder deliveredBodies
                    client.session.isOpen shouldBe true
                }
            }

            `when`("a connection sends 20 malformed JSON frames followed by 1 valid message") {
                then("malformed sends consume tokens and the 21st gets RATE_LIMIT_EXCEEDED") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedAndSubscribed(data.roomUuid, data.userUuid)

                    repeat(DEFAULT_BURST) {
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n{bad$NUL")
                    }
                    val validBody = """{"roomUuid":"${data.roomUuid}","message":"after-malformed-ac9"}"""
                    client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$validBody$NUL")

                    val (delivered, errors, fatal) = collectUntil(client, DEFAULT_BURST + 1)
                    delivered.shouldBeEmpty()
                    fatal.shouldBeEmpty()
                    val errorCodes = errors.map { raw ->
                        val json = raw.substringAfter("\n\n").trimEnd('\u0000')
                        objectMapper.readValue(json, Map::class.java)["errorCode"]
                    }
                    errorCodes.count { it == ErrorCode.RATE_LIMIT_EXCEEDED.name } shouldBe 1
                    chatMessageRepository.findAll().shouldBeEmpty()
                    client.session.isOpen shouldBe true
                }
            }
        }

        given("AC10 refill after resting 1 second") {
            `when`("bucket is exhausted, client rests 1 second, sends 10, then immediately sends 5 more") {
                then("10 are processed at the refill rate and the extra 5 are rate-limited") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedAndSubscribed(data.roomUuid, data.userUuid)

                    repeat(DEFAULT_BURST + 1) { idx ->
                        val body = """{"roomUuid":"${data.roomUuid}","message":"drain-$idx"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    }
                    val (_, drainErrors, _) = collectUntil(client, DEFAULT_BURST + 1)
                    drainErrors.shouldHaveSize(1)

                    Thread.sleep(REFILL_WAIT_MILLIS)
                    client.frames.clear()

                    repeat(DEFAULT_RATE_PER_SECOND) { idx ->
                        val body = """{"roomUuid":"${data.roomUuid}","message":"refill-$idx"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    }
                    val (refillDelivered, refillErrors, refillFatal) = collectUntil(client, DEFAULT_RATE_PER_SECOND)
                    refillDelivered.shouldHaveSize(DEFAULT_RATE_PER_SECOND)
                    refillErrors.shouldBeEmpty()
                    refillFatal.shouldBeEmpty()

                    repeat(REFILL_EXCESS_COUNT) { idx ->
                        val body = """{"roomUuid":"${data.roomUuid}","message":"excess-$idx"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    }
                    val (_, excessErrors, _) = collectUntil(client, REFILL_EXCESS_COUNT)
                    (excessErrors.isNotEmpty()) shouldBe true
                    client.session.isOpen shouldBe true
                }
            }
        }

        given("AC11 per-connection isolation") {
            `when`("one connection is rate-limited while a second connection of the same user sends") {
                then("the second connection's message is saved and delivered normally") {
                    val data = chatTestDataHelper.createTestData()
                    val limited = connectedAndSubscribed(data.roomUuid, data.userUuid)
                    val healthy = connectedAndSubscribed(data.roomUuid, data.userUuid)

                    repeat(BURST_OVERFLOW_TOTAL) { idx ->
                        val body = """{"roomUuid":"${data.roomUuid}","message":"lim-$idx"}"""
                        limited.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    }
                    val (_, limitedErrors, _) = collectUntil(limited, BURST_OVERFLOW_TOTAL)
                    limitedErrors.shouldHaveSize(BURST_OVERFLOW_EXCESS)

                    val healthyBody = """{"roomUuid":"${data.roomUuid}","message":"healthy-ac11"}"""
                    val healthyFrame =
                        "SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$healthyBody$NUL"
                    healthy.send(healthyFrame)

                    healthy.awaitMatching(TIMEOUT_MILLIS) { it.contains("healthy-ac11") }.shouldNotBeNull()
                    healthy.awaitMatching(SILENCE_MILLIS) {
                        it.contains("\nsubscription:$ERR_SUB\n") || it.startsWith("ERROR\n")
                    }.shouldBeNull()
                    chatMessageRepository.findAll().any { it.body == "healthy-ac11" } shouldBe true
                }
            }
        }

        given("AC12 subscription limit boundary") {
            `when`("a connection holds 10 distinct subscription ids and re-subscribes an existing id") {
                then("all are accepted and the connection stays open") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedAndSubscribed(data.roomUuid, data.userUuid, subscribeDefault = false)
                    val dests = listOf(
                        "/sub/chat/room/${data.roomUuid}",
                        "/sub/chat/room/${data.roomUuid}/events",
                        ERROR_QUEUE,
                    )
                    repeat(DEFAULT_MAX_SUBS) { idx ->
                        client.send("SUBSCRIBE\nid:sub-$idx\ndestination:${dests[idx % dests.size]}\n\n$NUL")
                    }
                    client.send("SUBSCRIBE\nid:sub-0\ndestination:${dests[0]}\n\n$NUL")

                    client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
                    client.session.isOpen shouldBe true
                }
            }
        }

        given("AC13 exceeding subscription limit and missing id") {
            `when`("a connection with 10 subscriptions (including error queue as 10th) adds an 11th") {
                then("ERROR(CHAT_SUBSCRIPTION_LIMIT_EXCEEDED) closes the connection") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedAndSubscribed(data.roomUuid, data.userUuid, subscribeDefault = false)
                    repeat(DEFAULT_MAX_SUBS - 1) { idx ->
                        client.send("SUBSCRIBE\nid:sub-$idx\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    }
                    client.send("SUBSCRIBE\nid:sub-last\ndestination:$ERROR_QUEUE\n\n$NUL")
                    val eventsDest = "/sub/chat/room/${data.roomUuid}/events"
                    client.send("SUBSCRIBE\nid:sub-overflow\ndestination:$eventsDest\n\n$NUL")

                    assertRejected(client, ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED)
                }
            }

            `when`("a connection with 10 room/events subscriptions adds error queue as 11th") {
                then("ERROR(CHAT_SUBSCRIPTION_LIMIT_EXCEEDED) closes the connection") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedAndSubscribed(data.roomUuid, data.userUuid, subscribeDefault = false)
                    repeat(DEFAULT_MAX_SUBS) { idx ->
                        client.send("SUBSCRIBE\nid:sub-$idx\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    }
                    client.send("SUBSCRIBE\nid:sub-err\ndestination:$ERROR_QUEUE\n\n$NUL")

                    assertRejected(client, ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED)
                }
            }

            listOf(
                "missing id" to "SUBSCRIBE\ndestination:/sub/chat/room/%s\n\n$NUL",
                "blank id" to "SUBSCRIBE\nid:   \ndestination:/sub/chat/room/%s\n\n$NUL",
            ).forEach { (label, template) ->
                `when`("authenticated client sends SUBSCRIBE with $label") {
                    then("ERROR(INVALID_INPUT_VALUE) closes the connection") {
                        val data = chatTestDataHelper.createTestData()
                        val client = connectedAndSubscribed(data.roomUuid, data.userUuid, subscribeDefault = false)
                        client.send(template.format(data.roomUuid))

                        assertRejected(client, ErrorCode.INVALID_INPUT_VALUE)
                    }
                }
            }
        }

        given("AC14 unsubscribing frees a subscription slot") {
            `when`("a connection with 10 subscriptions unsubscribes one and subscribes a new id") {
                then("the replacement is accepted, and one more beyond 10 is rejected") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedAndSubscribed(data.roomUuid, data.userUuid, subscribeDefault = false)
                    repeat(DEFAULT_MAX_SUBS) { idx ->
                        client.send("SUBSCRIBE\nid:sub-$idx\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    }
                    client.send("UNSUBSCRIBE\nid:sub-0\n\n$NUL")
                    client.send("SUBSCRIBE\nid:sub-11\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")

                    client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
                    client.session.isOpen shouldBe true

                    client.send("SUBSCRIBE\nid:sub-12\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    assertRejected(client, ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED)
                }
            }

            listOf(
                "missing id" to "UNSUBSCRIBE\n\n$NUL",
                "unknown id" to "UNSUBSCRIBE\nid:unknown-id\n\n$NUL",
            ).forEach { (label, unsubFrame) ->
                `when`("a connection with 10 subscriptions sends UNSUBSCRIBE with $label") {
                    then("no slot is freed and the next new SUBSCRIBE is rejected") {
                        val data = chatTestDataHelper.createTestData()
                        val client = connectedAndSubscribed(data.roomUuid, data.userUuid, subscribeDefault = false)
                        repeat(DEFAULT_MAX_SUBS) { idx ->
                            client.send("SUBSCRIBE\nid:sub-$idx\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                        }
                        client.send(unsubFrame)
                        client.send("SUBSCRIBE\nid:sub-11\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")

                        assertRejected(client, ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED)
                    }
                }
            }
        }
    }

    private fun connectedAndSubscribed(
        roomUuid: UUID,
        userUuid: UUID,
        subscribeDefault: Boolean = true,
    ): WireClient {
        val client = WireClient.open(port, clients)
        val token = jwtProvider.generateAccessToken(userUuid, Role.USER)
        val auth = "Authorization:Bearer $token\n"
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nroomUuid:$roomUuid\n$auth\n$NUL")
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        if (subscribeDefault) {
            client.send("SUBSCRIBE\nid:$ROOM_SUB\ndestination:/sub/chat/room/$roomUuid\n\n$NUL")
            client.send("SUBSCRIBE\nid:$ERR_SUB\ndestination:$ERROR_QUEUE\n\n$NUL")
            awaitRoomReady(client, roomUuid)
            Thread.sleep(ERR_QUEUE_WAIT_MILLIS)
            client.frames.clear()
        }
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

    private fun collectUntil(
        client: WireClient,
        expectedTotal: Int,
    ): Triple<List<String>, List<String>, List<String>> {
        val delivered = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val fatal = mutableListOf<String>()
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(COLLECT_TIMEOUT_MILLIS)
        while (delivered.size + errors.size + fatal.size < expectedTotal) {
            val remaining = deadline - System.nanoTime()
            val frame = if (remaining > 0L) client.frames.poll(remaining, TimeUnit.NANOSECONDS) else null
            if (frame == null) break
            when {
                frame.startsWith("ERROR\n") -> fatal.add(frame)
                frame.contains("\nsubscription:$ERR_SUB\n") -> errors.add(frame)
                frame.contains("\nsubscription:$ROOM_SUB\n") -> delivered.add(frame)
            }
        }
        return Triple(delivered, errors, fatal)
    }

    private fun assertRejected(client: WireClient, errorCode: ErrorCode) {
        val error = client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("ERROR\n") }.shouldNotBeNull()
        error shouldContain "\nmessage:${errorCode.name}\n"
        val json = error.substringAfter("\n\n").trimEnd('\u0000')
        val parsed = objectMapper.readValue(json, Map::class.java)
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
        const val DEFAULT_BURST = 20
        const val DEFAULT_RATE_PER_SECOND = 10
        const val DEFAULT_MAX_SUBS = 10
        const val BURST_OVERFLOW_TOTAL = 25
        const val BURST_OVERFLOW_EXCESS = 5
        const val REFILL_EXCESS_COUNT = 5
        const val REFILL_WAIT_MILLIS = 1050L
        const val ERR_QUEUE_WAIT_MILLIS = 300L
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val COLLECT_TIMEOUT_MILLIS = 10_000L
        const val CONTROL_RETRY_MILLIS = 300L
        const val SILENCE_MILLIS = 500L
    }
}
