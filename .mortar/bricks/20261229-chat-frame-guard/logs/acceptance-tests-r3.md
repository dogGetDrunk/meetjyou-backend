## Technique tables

### Equivalence partitioning

| Dimension | Partition | Valid/Invalid | Expected outcome | Cases |
|---|---|---|---|---|
| STOMP command (authenticated) | `CONNECT` / `STOMP` (duplicate on bound session) | Invalid | `ERROR` (`INVALID_INPUT_VALUE`) + close | AC17 |
| STOMP command (authenticated) | `SUBSCRIBE` (room, events, error queue, with non-blank `id`) | Valid | Accepted up to `max-subscriptions` | AC1, AC12 |
| STOMP command (authenticated) | `SEND` to `/pub/chat/message` (valid JSON body) | Valid | Persisted and broadcast within rate limit | AC1, AC8 |
| STOMP command (authenticated) | `DISCONNECT` (no `receipt` header) | Valid | Passes interceptor, processed by broker, session closes without `ChatStompErrorHandler` rejection `ERROR` (Spring `DISCONNECT_ACK` emits `ERROR` with `message:Session closed.` and empty body) | AC1 |
| STOMP command (authenticated) | `UNSUBSCRIBE` (with or without `id`), `ACK`, `NACK`, heartbeat (`\n`) | Valid | Passes without `ERROR`, connection remains open | AC2, AC14 |
| STOMP command (unauthenticated) | `DISCONNECT` (client-sent without `receipt`, or server-generated on socket close) | Valid | Passes interceptor, not rejected or logged as error; client-sent closes session without rejection `ERROR` | AC5 |
| STOMP command (unauthenticated) | `SUBSCRIBE` (room, events, error queue, no `id`), `SEND`, `UNSUBSCRIBE` (with/without `id`), `ACK`, `NACK` | Invalid | `ERROR` (`UNAUTHENTICATED`) + close, no message persisted | AC4 |
| STOMP command (auth or unauth) | Non-allowlisted standard commands (`BEGIN`, `COMMIT`, `ABORT`, `MESSAGE`, `RECEIPT`, `CONNECTED`, `ERROR`) | Invalid | `ERROR` (`CHAT_COMMAND_NOT_ALLOWED`) + close, nothing reaches other subscribers | AC3 |
| STOMP command (auth or unauth) | Non-STOMP unknown command | Invalid | `ERROR` (`INTERNAL_SERVER_ERROR`) + close | AC17 |
| `SUBSCRIBE` `id` header (authenticated) | Non-blank unique `id` | Valid | Tracked against `max-subscriptions` | AC12, AC14 |
| `SUBSCRIBE` `id` header (authenticated) | Existing tracked `id` (re-subscribe) | Valid | Counted once (no extra slot consumed) | AC12 |
| `SUBSCRIBE` `id` header (authenticated) | Missing or blank `id` | Invalid | `ERROR` (`INVALID_INPUT_VALUE`) + close | AC13 |
| `UNSUBSCRIBE` `id` header (authenticated) | Tracked `id` | Valid | Frees one subscription slot | AC14 |
| `UNSUBSCRIBE` `id` header (authenticated) | Missing or unknown `id` | Valid (no-op) | Passes without freeing any slot | AC2, AC14 |
| `SEND` body (authenticated) | Malformed JSON, missing `roomUuid`, missing `message`, invalid `roomUuid`, invalid `clientMessageId`, empty body | Invalid | `INVALID_INPUT_VALUE` on `/user/queue/errors`, connection stays open, no ERROR log, no body leak, consumes rate-limit token | AC9, AC15 |
| `SEND` body (authenticated) | Whitespace-only `message` | Invalid | `EMPTY_CHAT_MESSAGE` on `/user/queue/errors`, connection stays open | AC15 |
| `SEND` body (authenticated) | `message` length > 1000 | Invalid | `CHAT_MESSAGE_TOO_LONG` on `/user/queue/errors`, connection stays open | AC15 |
| Controller exception type | Non-body `MethodArgumentResolutionException` | Invalid (server bug) | Remains `INTERNAL_SERVER_ERROR` | AC15 |
| `WebSocketProperties` | Omitted (defaults) | Valid | `10s`, `10`, `20`, `10` | AC16 |
| `WebSocketProperties` | Positive overrides (`1s`, `2`, `3`, `2`) | Valid | Bound and enforced at runtime | AC6, AC7, AC16 |
| `WebSocketProperties` | Zero or negative value for any of the 4 properties | Invalid | Startup fails | AC16 |

### Boundary value analysis

| Parameter | Lower/Upper boundary | Below / Inside / Above values tested | Expected outcome | Cases |
|---|---|---|---|---|
| Connect timeout (custom `1s`) | `1s` | Silent socket past `1s` / heartbeat-only past `1s` / `CONNECT` within `1s` staying past `1.5s` | Closed 1008 `CONNECT_TIMEOUT` / closed 1008 `CONNECT_TIMEOUT` / stays open and sends | AC6, AC7 |
| Send burst (default `20`) | `20` | `20` at once / `25` at once / `20` malformed + `1` valid | All 20 ok / 20 ok + 5 `RATE_LIMIT_EXCEEDED` / 21st `RATE_LIMIT_EXCEEDED` | AC8, AC9 |
| Send refill rate (default `10/s`) | `10` after `1s` | Exhaust bucket, rest ~`1s`, send `10` then `5` | 10 processed, excess rejected | AC10 |
| Custom send burst (`3`) and rate (`2/s`) | `3` burst, `2/s` | `4` at once / rest ~`1s`, send `3` | 3 ok + 1 err / 2 ok + 1 err | AC16 |
| Subscription limit (default `10`) | `10` | `10` distinct + re-sub / `10` + 11th (room/events or error queue) / `10` - `1` + `1` + `1` | Accepted / `CHAT_SUBSCRIPTION_LIMIT_EXCEEDED` + close / replacement accepted, next rejected | AC12, AC13, AC14 |
| Custom subscription limit (`2`) | `2` | `2` accepted / 3rd rejected | 2 ok / `CHAT_SUBSCRIPTION_LIMIT_EXCEEDED` + close | AC16 |
| Message length | `1000` | `1001` chars | `CHAT_MESSAGE_TOO_LONG` on `/user/queue/errors` | AC15 |
| `WebSocketProperties` positive minimums | `1ms`, `1`, `1`, `1` | `0` and `-1` (or `0s`/`-1s`) / `1ms`, `1`, `1`, `1` | Startup fails / startup succeeds | AC16 |

### Decision table testing

| Authenticated | Command | Condition | Result | Cases |
|---|---|---|---|---|
| No | `DISCONNECT` | Client-sent (no `receipt`) or server-generated on close | Passes interceptor; no rejection `ERROR` frame (`Session closed.` empty-body `DISCONNECT_ACK` allowed), session closes, no `ERROR` or rejection log | AC5 |
| No | `SUBSCRIBE` / `SEND` / `UNSUBSCRIBE` / `ACK` / `NACK` | Any destination/header | `ERROR` (`UNAUTHENTICATED`) + close | AC4 |
| No or Yes | Non-allowlisted standard command | Any payload | `ERROR` (`CHAT_COMMAND_NOT_ALLOWED`) + close; no delivery to others | AC3 |
| No or Yes | Unknown non-STOMP command | Any payload | `ERROR` (`INTERNAL_SERVER_ERROR`) + close | AC17 |
| Yes | `CONNECT` / `STOMP` | Already bound session | `ERROR` (`INVALID_INPUT_VALUE`) + close | AC17 |
| Yes | `SUBSCRIBE` | Missing/blank `id` | `ERROR` (`INVALID_INPUT_VALUE`) + close | AC13 |
| Yes | `SUBSCRIBE` | Non-blank new `id`, count == limit | `ERROR` (`CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`) + close | AC13, AC16 |
| Yes | `SUBSCRIBE` | Non-blank existing `id`, count == limit | Accepted; count unchanged | AC12 |
| Yes | `SEND` | Valid destination, bucket has token, valid body | Saved and delivered | AC1, AC8, AC10, AC11 |
| Yes | `SEND` | Valid destination, bucket empty | Dropped; `RATE_LIMIT_EXCEEDED` on `/user/queue/errors`; connection stays open | AC9, AC10, AC16 |
| Yes | `SEND` | Valid destination, bucket has token, malformed body | Token consumed; `INVALID_INPUT_VALUE` on `/user/queue/errors`; no ERROR log; connection stays open | AC9, AC15 |
| Yes | `DISCONNECT` | Client-sent (no `receipt`) | Passes interceptor; broker processes disconnect; session closes without rejection `ERROR` | AC1 |

### State transition testing

| Current state | Event | Next state | Valid? | Cases |
|---|---|---|---|---|
| Open (unauthenticated) | Valid `CONNECT` / `STOMP` within `connect-timeout` | Connected (authenticated) | Valid | AC1, AC7 |
| Open (unauthenticated) | `connect-timeout` expires (silent or heartbeat-only) | Closed (1008 `CONNECT_TIMEOUT`) | Valid | AC6 |
| Open (unauthenticated) | `DISCONNECT` (client-sent or socket close) | Closed (no rejection `ERROR` / error log) | Valid | AC5 |
| Open (unauthenticated) | `SUBSCRIBE` / `SEND` / `UNSUBSCRIBE` / `ACK` / `NACK` | Closed (`ERROR` `UNAUTHENTICATED`) | Forbidden transition | AC4 |
| Connected | `CONNECT` / `STOMP` | Closed (`ERROR` `INVALID_INPUT_VALUE`) | Forbidden transition | AC17 |
| Connected | `UNSUBSCRIBE` (valid `id`) -> `SUBSCRIBE` (new `id`) | Connected (slot reused) | Valid | AC14 |
| Connected (bucket empty) | Wait 1s -> `SEND` | Connected (tokens refilled, processed) | Valid | AC10, AC16 |
| Connected (bucket empty on conn A) | `SEND` on conn B (same user) | Conn B processes normally (isolated) | Valid | AC11 |
| Connected | `DISCONNECT` (no `receipt`) | Closed (no rejection `ERROR`) | Valid | AC1 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ChatFrameGuardAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompErrorHandler
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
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
import org.slf4j.LoggerFactory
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
class ChatFrameGuardAcceptanceTest : BehaviorSpec() {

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
    private val errorHandlerLogger = LoggerFactory.getLogger(ChatStompErrorHandler::class.java) as Logger
    private var logAppender: ListAppender<ILoggingEvent>? = null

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
            logAppender?.let {
                errorHandlerLogger.detachAppender(it)
                it.stop()
            }
            logAppender = null
            clients.forEach { it.close() }
            clients.clear()
            chatTestDataHelper.cleanup()
        }

        given("AC1 normal chat lifecycle") {
            `when`("member connects, subscribes to room, events, and error queue, sends, and disconnects") {
                then("message is persisted, delivered, and disconnect finishes without rejection ERROR") {
                    val data = chatTestDataHelper.createTestData()
                    val peerUuid = chatTestDataHelper.addMember(data.roomUuid, "peerAc1", MemberStatus.JOINED)
                    val sender = connected(data.roomUuid, data.userUuid)
                    val receiver = connected(data.roomUuid, peerUuid)

                    sender.send("SUBSCRIBE\nid:room\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    sender.send("SUBSCRIBE\nid:ev\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL")
                    sender.send("SUBSCRIBE\nid:err\ndestination:$ERROR_QUEUE\n\n$NUL")
                    receiver.send("SUBSCRIBE\nid:recv\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    awaitRoomReady(receiver, data.roomUuid)

                    val body = """{"roomUuid":"${data.roomUuid}","message":"hello-ac1"}"""
                    sender.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")

                    receiver.awaitMatching(TIMEOUT_MILLIS) { it.contains("hello-ac1") }.shouldNotBeNull()
                    chatTestDataHelper.messageUuids().shouldHaveSize(1)
                    sender.send("DISCONNECT\n\n$NUL")
                    sender.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                    sender.frames.filter { isRejectionError(it) }.shouldBeEmpty()
                }
            }
        }

        given("AC2 authenticated control commands and heartbeat") {
            `when`("authenticated client sends UNSUBSCRIBE (with and without id), ACK, NACK, and heartbeat") {
                then("all pass without ERROR and the connection stays open and usable") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connected(data.roomUuid, data.userUuid)
                    client.send("SUBSCRIBE\nid:s1\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    client.send("SUBSCRIBE\nid:s2\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL")
                    awaitRoomReady(client, data.roomUuid)

                    client.send("UNSUBSCRIBE\nid:s2\n\n$NUL")
                    client.send("UNSUBSCRIBE\n\n$NUL")
                    client.send("ACK\nid:ack-1\n\n$NUL")
                    client.send("NACK\nid:nack-1\n\n$NUL")
                    client.send("\n")

                    client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
                    client.session.isOpen shouldBe true
                    val body = """{"roomUuid":"${data.roomUuid}","message":"still-alive-ac2"}"""
                    client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    client.awaitMatching(TIMEOUT_MILLIS) { it.contains("still-alive-ac2") }.shouldNotBeNull()
                }
            }
        }

        given("AC3 non-allowlisted standard STOMP commands") {
            DISALLOWED_COMMANDS.forEach { command ->
                listOf(false, true).forEach { authenticated ->
                    val state = if (authenticated) "authenticated" else "unauthenticated"
                    `when`("$state client sends $command") {
                        then("ERROR(CHAT_COMMAND_NOT_ALLOWED) closes connection and nothing reaches victim") {
                            val data = chatTestDataHelper.createTestData()
                            val victimUuid = chatTestDataHelper.addMember(
                                data.roomUuid,
                                "vicAc3",
                                MemberStatus.JOINED,
                            )
                            val victim = connected(data.roomUuid, victimUuid)
                            victim.send("SUBSCRIBE\nid:vic\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                            awaitRoomReady(victim, data.roomUuid)

                            val actor = if (authenticated) {
                                connected(data.roomUuid, data.userUuid)
                            } else {
                                WireClient.open(port, clients)
                            }
                            actor.send(disallowedFrame(command, data.roomUuid))

                            assertRejected(actor, ErrorCode.CHAT_COMMAND_NOT_ALLOWED)
                            victim.awaitMatching(SILENCE_MILLIS) { it.contains(FORGED_MARKER) }.shouldBeNull()
                        }
                    }
                }
            }
        }

        given("AC4 unauthenticated commands that require login") {
            `when`("unauthenticated client sends SUBSCRIBE (room, events, error queue, no id)") {
                then("each returns ERROR(UNAUTHENTICATED) and closes the connection") {
                    val data = chatTestDataHelper.createTestData()
                    val frames = listOf(
                        "SUBSCRIBE\nid:r\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL",
                        "SUBSCRIBE\nid:e\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL",
                        "SUBSCRIBE\nid:q\ndestination:$ERROR_QUEUE\n\n$NUL",
                        "SUBSCRIBE\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL",
                    )
                    frames.forEach { frame ->
                        val client = WireClient.open(port, clients)
                        client.send(frame)
                        assertRejected(client, ErrorCode.UNAUTHENTICATED)
                    }
                }
            }

            `when`("unauthenticated client sends SEND, UNSUBSCRIBE, ACK, or NACK") {
                then("each returns ERROR(UNAUTHENTICATED), closes connection, and saves no message") {
                    val data = chatTestDataHelper.createTestData()
                    val body = """{"roomUuid":"${data.roomUuid}","message":"unauth-ac4"}"""
                    val frames = listOf(
                        "SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL",
                        "UNSUBSCRIBE\nid:u1\n\n$NUL",
                        "UNSUBSCRIBE\n\n$NUL",
                        "ACK\nid:a1\n\n$NUL",
                        "NACK\nid:n1\n\n$NUL",
                    )
                    frames.forEach { frame ->
                        val client = WireClient.open(port, clients)
                        client.send(frame)
                        assertRejected(client, ErrorCode.UNAUTHENTICATED)
                    }
                    chatTestDataHelper.messageUuids().shouldBeEmpty()
                }
            }
        }

        given("AC5 DISCONNECT before authentication") {
            `when`("unauthenticated client sends DISCONNECT") {
                then("it is not rejected with a rejection ERROR or logged as an error and closes the session") {
                    val appender = ListAppender<ILoggingEvent>().apply { start() }
                    logAppender = appender
                    errorHandlerLogger.addAppender(appender)

                    val client = WireClient.open(port, clients)
                    client.send("DISCONNECT\n\n$NUL")

                    client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                    client.frames.filter { isRejectionError(it) }.shouldBeEmpty()
                    appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
                    appender.list.filter { it.formattedMessage.contains("STOMP frame rejected") }.shouldBeEmpty()
                }
            }

            `when`("unauthenticated socket closes and server generates DISCONNECT") {
                then("it is not rejected or logged as an error") {
                    val appender = ListAppender<ILoggingEvent>().apply { start() }
                    logAppender = appender
                    errorHandlerLogger.addAppender(appender)

                    val client = WireClient.open(port, clients)
                    client.close()
                    client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                    Thread.sleep(SILENCE_MILLIS)

                    appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
                    appender.list.filter { it.formattedMessage.contains("STOMP frame rejected") }.shouldBeEmpty()
                }
            }
        }

        given("AC17 duplicate CONNECT/STOMP and unknown command regressions") {
            listOf(
                "CONNECT" to "CONNECT",
                "CONNECT" to "STOMP",
                "STOMP" to "CONNECT",
                "STOMP" to "STOMP",
            ).forEach { (first, second) ->
                `when`("client sends $second after $first") {
                    then("ERROR(INVALID_INPUT_VALUE) closes the connection") {
                        val data = chatTestDataHelper.createTestData()
                        val otherRoomUuid = chatTestDataHelper.addRoomFor(data.userUuid)
                        val client = connected(data.roomUuid, data.userUuid, first)
                        val token = jwtProvider.generateAccessToken(data.userUuid, Role.USER)
                        val auth = "Authorization:Bearer $token\n"
                        val frame =
                            "$second\naccept-version:1.2\nhost:localhost\nroomUuid:$otherRoomUuid\n$auth\n$NUL"
                        client.send(frame)
                        assertRejected(client, ErrorCode.INVALID_INPUT_VALUE)
                    }
                }
            }

            listOf(false, true).forEach { authenticated ->
                val state = if (authenticated) "authenticated" else "unauthenticated"
                `when`("$state client sends an unknown non-STOMP command") {
                    then("ERROR(INTERNAL_SERVER_ERROR) closes the connection") {
                        val data = chatTestDataHelper.createTestData()
                        val client = if (authenticated) {
                            connected(data.roomUuid, data.userUuid)
                        } else {
                            WireClient.open(port, clients)
                        }
                        client.send("$UNKNOWN_COMMAND\n\n$NUL")
                        assertRejected(client, ErrorCode.INTERNAL_SERVER_ERROR)
                    }
                }
            }
        }
    }

    private fun connected(roomUuid: UUID, userUuid: UUID, command: String = "CONNECT"): WireClient {
        val client = WireClient.open(port, clients)
        val token = jwtProvider.generateAccessToken(userUuid, Role.USER)
        val auth = "Authorization:Bearer $token\n"
        client.send("$command\naccept-version:1.2\nhost:localhost\nroomUuid:$roomUuid\n$auth\n$NUL")
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        return client
    }

    // Spring's StompSubProtocolHandler translates a receipt-less DISCONNECT_ACK into an empty-body
    // ERROR frame with message "Session closed."; ChatStompErrorHandler always emits an errorCode
    // message header and a non-empty ErrorResponse JSON body.
    private fun isRejectionError(frame: String): Boolean {
        if (!frame.startsWith("ERROR\n")) return false
        val messageHeader = frame.substringBefore("\n\n")
            .lineSequence()
            .firstOrNull { it.startsWith("message:") }
            ?.removePrefix("message:")
        val body = frame.substringAfter("\n\n", "").trimEnd('\u0000')
        return messageHeader != SESSION_CLOSED_MESSAGE || body.isNotEmpty()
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

    private fun awaitRoomReady(client: WireClient, roomUuid: UUID) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            messagingTemplate.convertAndSend("/sub/chat/room/$roomUuid", mapOf("marker" to CONTROL_MARKER))
            if (client.awaitMatching(CONTROL_RETRY_MILLIS) { it.contains(CONTROL_MARKER) } != null) return
        }
        error("room subscription never became routable")
    }

    private companion object {
        const val NUL = "\u0000"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val FORGED_MARKER = "forged-ac3"
        const val CONTROL_MARKER = "control-ready"
        const val SESSION_CLOSED_MESSAGE = "Session closed."
        const val UNKNOWN_COMMAND = "NOT_A_STOMP_COMMAND"
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val CONTROL_RETRY_MILLIS = 300L
        const val SILENCE_MILLIS = 500L
        val DISALLOWED_COMMANDS = listOf("BEGIN", "COMMIT", "ABORT", "MESSAGE", "RECEIPT", "CONNECTED", "ERROR")

        fun disallowedFrame(command: String, roomUuid: UUID): String = when (command) {
            "BEGIN", "COMMIT", "ABORT" -> "$command\ntransaction:tx-1\n\n$NUL"
            "MESSAGE" ->
                "MESSAGE\ndestination:/sub/chat/room/$roomUuid\nmessage-id:m1\nsubscription:s1\n\n$FORGED_MARKER$NUL"
            "RECEIPT" -> "RECEIPT\nreceipt-id:r-1\n\n$NUL"
            "CONNECTED" -> "CONNECTED\nversion:1.2\n\n$NUL"
            else -> "$command\nmessage:fake\n\n$FORGED_MARKER$NUL"
        }
    }
}
```

## Questions
None.
