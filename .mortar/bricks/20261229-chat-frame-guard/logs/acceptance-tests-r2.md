## Technique tables

### Equivalence partitioning

| Dimension | Valid partition | Invalid partition | Cases |
|---|---|---|---|
| STOMP command | Heartbeat (no command); `CONNECT` / `STOMP`; `DISCONNECT`; `SUBSCRIBE` / `SEND` / `UNSUBSCRIBE` / `ACK` / `NACK` | Standard non-allowlisted commands (`BEGIN`, `COMMIT`, `ABORT`, `MESSAGE`, `RECEIPT`, `CONNECTED`, `ERROR`); unknown non-STOMP command | AC1, AC2, AC3, AC4, AC5, AC17 |
| Session authentication state | `USER_UUID` present (authenticated) | `USER_UUID` absent (unauthenticated) | AC1, AC2, AC3, AC4, AC5, AC6, AC7 |
| `SUBSCRIBE` `id` header | Non-blank unique id; existing id (re-subscribe counted once) | Missing `id`; blank `id` | AC12, AC13, AC14 |
| `UNSUBSCRIBE` `id` header | Active subscribed id | Missing `id`; unknown id | AC2, AC5, AC14 |
| `SEND` payload body | Valid JSON matching `ChatMessageRequest` | Malformed JSON; missing `roomUuid`; missing `message`; invalid `roomUuid`; invalid `clientMessageId`; empty body; whitespace-only (`EMPTY_CHAT_MESSAGE`); > 1000 chars (`CHAT_MESSAGE_TOO_LONG`) | AC1, AC9, AC15 |
| Non-body argument resolution | Normal handler resolution | `MethodArgumentResolutionException` (non-body) remains `INTERNAL_SERVER_ERROR` | AC15 |
| Configuration (`app.websocket.*`) | Defaults (`10s`, `10`, `20`, `10`); positive custom values (`1s`, `2`, `3`, `2`, and min `1ms`, `1`, `1`, `1`) | Zero or negative for each of the four properties | AC16 |
| Connection scope | Single connection exhausting its bucket | Independent second connection of the same user | AC11 |

### Boundary value analysis

| Parameter | Below minimum / invalid | At minimum / boundary | Above maximum / just outside | Cases |
|---|---|---|---|---|
| `connect-timeout` | `0s`, `-1s` (startup failure) | `1ms` (valid); authenticating before `1s` custom timeout and staying past `1.5s` | Reaching `1s` without authenticating (code 1008, `CONNECT_TIMEOUT`) | AC6, AC7, AC16 |
| `send-burst` | `0`, `-1` (startup failure) | `1` (valid); default `20` messages sent at once (all processed); custom `3` messages | Default `21`st–`25`th messages (`RATE_LIMIT_EXCEEDED`); custom `4`th message | AC8, AC9, AC16 |
| `send-rate-per-second` | `0`, `-1` (startup failure) | `1` (valid); default `10` after `1s` wait; custom `2` after `1s` wait | Extra `5` messages after default refill; extra `1` message after custom refill | AC10, AC16 |
| `max-subscriptions` | `0`, `-1` (startup failure) | `1` (valid); default `10` (and re-subscribing existing id, or after 1 `UNSUBSCRIBE`); custom `2` | Default `11`th subscription (incl. error queue as 10th or 11th); custom `3`rd | AC12, AC13, AC14, AC16 |
| Message body length | Blank / whitespace-only (`EMPTY_CHAT_MESSAGE`) | Valid non-blank text | `1001` characters (`CHAT_MESSAGE_TOO_LONG`) | AC15 |

### Decision table testing

| Command | Authenticated | Extra condition | Expected outcome | Connection | Cases |
|---|---|---|---|---|---|
| Heartbeat (empty) | Either | Before connect timeout | Pass through; timer still closes at timeout if unauthenticated | Kept until timeout | AC2, AC6 |
| `DISCONNECT` | Either | Client-sent or server-generated on close | Pass through, no `ERROR`, no ERROR log | Closed cleanly | AC1, AC5 |
| `CONNECT` / `STOMP` | No | Valid token and membership | `CONNECTED`, room entry done | Open | AC1, AC7 |
| `CONNECT` / `STOMP` | Yes | Already bound (`CONNECT`/`STOMP` × `CONNECT`/`STOMP`) | `ERROR(INVALID_INPUT_VALUE)` | Closed | AC17 |
| `SUBSCRIBE` / `SEND` / `UNSUBSCRIBE` / `ACK` / `NACK` | No | Including error queue `SUBSCRIBE` | `ERROR(UNAUTHENTICATED)`, no message saved | Closed | AC4 |
| `UNSUBSCRIBE` / `ACK` / `NACK` | Yes | Valid or missing `id` on `UNSUBSCRIBE` | Pass through; unmatched `UNSUBSCRIBE` leaves subscription count unchanged | Open | AC2, AC14 |
| `SUBSCRIBE` | Yes | Missing or blank `id` (even at cap) | `ERROR(INVALID_INPUT_VALUE)` | Closed | AC13 |
| `SUBSCRIBE` | Yes | Distinct id while count == `max-subscriptions` | `ERROR(CHAT_SUBSCRIPTION_LIMIT_EXCEEDED)` | Closed | AC13, AC16 |
| `SUBSCRIBE` | Yes | Existing id while count == `max-subscriptions`, or new id after `UNSUBSCRIBE` | Accepted (counted once / freed slot reused) | Open | AC12, AC14 |
| `SEND` | Yes | Bucket has token, valid body | Saved and delivered | Open | AC1, AC8, AC10, AC11 |
| `SEND` | Yes | Bucket has token, malformed/missing/bad-UUID/empty body | Token consumed; `/user/queue/errors` `INVALID_INPUT_VALUE`, info log only, body not leaked | Open | AC9, AC15 |
| `SEND` | Yes | Bucket empty | Dropped; `/user/queue/errors` `RATE_LIMIT_EXCEEDED` per dropped frame, no `ERROR` frame | Open | AC9, AC10, AC16 |
| Non-allowlisted standard command | Either | `BEGIN`/`COMMIT`/`ABORT`/`MESSAGE`/`RECEIPT`/`CONNECTED`/`ERROR` | `ERROR(CHAT_COMMAND_NOT_ALLOWED)`, nothing reaches victim | Closed | AC3 |
| Unknown non-STOMP command | Either | Fails STOMP parsing before interceptor | `ERROR(INTERNAL_SERVER_ERROR)` | Closed | AC17 |

### State transition testing

| Start state | Event | End state / outcome | Disallowed transition checked | Cases |
|---|---|---|---|---|
| Open (unauthenticated) | Valid `CONNECT` / `STOMP` before `connect-timeout` | Bound (authenticated); timer does not close connection | Must not close after timeout once bound | AC1, AC7 |
| Open (unauthenticated) | `connect-timeout` elapses (idle or heartbeats only) | Closed with code `1008`, reason `CONNECT_TIMEOUT`, no `ERROR` | Must not stay open | AC6 |
| Open (unauthenticated) | `SUBSCRIBE` / `SEND` / `UNSUBSCRIBE` / `ACK` / `NACK` | Rejected with `ERROR(UNAUTHENTICATED)` and closed | Must not transition to subscribed or save message | AC4 |
| Open (unauthenticated) | `DISCONNECT` or socket close | Closed without `ERROR` or error log | Must not be rejected | AC5 |
| Bound (authenticated) | Second `CONNECT` or `STOMP` | Rejected with `ERROR(INVALID_INPUT_VALUE)` and closed | Must not rebind to another room | AC17 |
| Bound (tokens = `0`) | Wait `1s` | Tokens refilled at `send-rate-per-second` (greedy) | Must not remain permanently blocked | AC10 |
| Bound (subscriptions = `max`) | `UNSUBSCRIBE` active id | Subscriptions = `max - 1`; new `SUBSCRIBE` accepted | Unmatched `UNSUBSCRIBE` must not free a slot | AC14 |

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
                then("message is persisted, delivered to subscriber, and disconnect finishes without ERROR") {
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
                    sender.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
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
                then("it is not rejected with ERROR or logged as an error") {
                    val appender = ListAppender<ILoggingEvent>().apply { start() }
                    logAppender = appender
                    errorHandlerLogger.addAppender(appender)

                    val client = WireClient.open(port, clients)
                    client.send("DISCONNECT\n\n$NUL")

                    client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ChatLimitsAcceptanceTest.kt`
Cases: AC8, AC9, AC10, AC11, AC12, AC13, AC14

```kotlin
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ChatMalformedBodyAcceptanceTest.kt`
Cases: AC15

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.ChatController
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompErrorHandler
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.mockk.mockk
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.core.MethodParameter
import org.springframework.messaging.handler.annotation.MessageExceptionHandler
import org.springframework.messaging.handler.invocation.MethodArgumentResolutionException
import org.springframework.messaging.support.GenericMessage
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.lang.reflect.Method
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
class ChatMalformedBodyAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val clients = mutableListOf<WireClient>()
    private val controllerLogger = LoggerFactory.getLogger(ChatController::class.java) as Logger
    private val errorHandlerLogger = LoggerFactory.getLogger(ChatStompErrorHandler::class.java) as Logger
    private var controllerAppender: ListAppender<ILoggingEvent>? = null
    private var errorHandlerAppender: ListAppender<ILoggingEvent>? = null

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

        beforeEach {
            val ctrlAppender = ListAppender<ILoggingEvent>().apply { start() }
            val errAppender = ListAppender<ILoggingEvent>().apply { start() }
            controllerAppender = ctrlAppender
            errorHandlerAppender = errAppender
            controllerLogger.addAppender(ctrlAppender)
            errorHandlerLogger.addAppender(errAppender)
        }

        afterEach {
            controllerAppender?.let {
                controllerLogger.detachAppender(it)
                it.stop()
            }
            errorHandlerAppender?.let {
                errorHandlerLogger.detachAppender(it)
                it.stop()
            }
            controllerAppender = null
            errorHandlerAppender = null
            clients.forEach { it.close() }
            clients.clear()
            chatTestDataHelper.cleanup()
        }

        given("AC15 malformed SEND bodies") {
            val cases = listOf(
                "malformed JSON" to { _: UUID -> "{broken-$BODY_SENTINEL" },
                "missing roomUuid" to { _: UUID -> """{"message":"$BODY_SENTINEL"}""" },
                "missing message" to { roomUuid: UUID -> """{"roomUuid":"$roomUuid","extra":"$BODY_SENTINEL"}""" },
                "invalid roomUuid" to { _: UUID -> """{"roomUuid":"bad-uuid-$BODY_SENTINEL","message":"hello"}""" },
                "invalid clientMessageId" to { roomUuid: UUID ->
                    """{"roomUuid":"$roomUuid","message":"hello","clientMessageId":"bad-$BODY_SENTINEL"}"""
                },
                "empty body" to { _: UUID -> "" },
            )
            cases.forEach { (label, payloadBuilder) ->
                `when`("client sends $label") {
                    then("INVALID_INPUT_VALUE arrives on error queue without ERROR log or leaked body") {
                        val data = chatTestDataHelper.createTestData()
                        val client = connectedWithErrorQueue(data.roomUuid, data.userUuid)
                        val payload = payloadBuilder(data.roomUuid)
                        val frame =
                            "SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$payload$NUL"
                        client.send(frame)

                        val rawJson = awaitErrorQueueJson(client)
                        val parsed = objectMapper.readValue(rawJson, Map::class.java)
                        parsed["errorCode"] shouldBe ErrorCode.INVALID_INPUT_VALUE.name
                        parsed["status"] shouldBe ErrorCode.INVALID_INPUT_VALUE.status.value()
                        rawJson shouldNotContain BODY_SENTINEL

                        client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
                        client.session.isOpen shouldBe true
                        chatTestDataHelper.messageUuids().shouldBeEmpty()
                        controllerAppender?.list.orEmpty().filter { it.level == Level.ERROR }.shouldBeEmpty()
                        controllerAppender?.list.orEmpty()
                            .filter { it.formattedMessage.contains(BODY_SENTINEL) }.shouldBeEmpty()
                        errorHandlerAppender?.list.orEmpty().filter { it.level == Level.ERROR }.shouldBeEmpty()
                    }
                }
            }
        }

        given("AC15 existing message validation codes remain unchanged") {
            `when`("client sends whitespace-only message") {
                then("EMPTY_CHAT_MESSAGE arrives on error queue and connection stays open") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedWithErrorQueue(data.roomUuid, data.userUuid)
                    val payload = """{"roomUuid":"${data.roomUuid}","message":"   "}"""
                    client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$payload$NUL")

                    val parsed = objectMapper.readValue(awaitErrorQueueJson(client), Map::class.java)
                    parsed["errorCode"] shouldBe ErrorCode.EMPTY_CHAT_MESSAGE.name
                    parsed["status"] shouldBe ErrorCode.EMPTY_CHAT_MESSAGE.status.value()
                    client.session.isOpen shouldBe true
                    chatTestDataHelper.messageUuids().shouldBeEmpty()
                }
            }

            `when`("client sends a message longer than 1000 characters") {
                then("CHAT_MESSAGE_TOO_LONG arrives on error queue and connection stays open") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedWithErrorQueue(data.roomUuid, data.userUuid)
                    val tooLong = "a".repeat(MAX_MESSAGE_LENGTH + 1)
                    val payload = """{"roomUuid":"${data.roomUuid}","message":"$tooLong"}"""
                    client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$payload$NUL")

                    val parsed = objectMapper.readValue(awaitErrorQueueJson(client), Map::class.java)
                    parsed["errorCode"] shouldBe ErrorCode.CHAT_MESSAGE_TOO_LONG.name
                    parsed["status"] shouldBe ErrorCode.CHAT_MESSAGE_TOO_LONG.status.value()
                    client.session.isOpen shouldBe true
                    chatTestDataHelper.messageUuids().shouldBeEmpty()
                }
            }
        }

        given("AC15 non-body argument resolution failure") {
            `when`("ChatController handles MethodArgumentResolutionException") {
                then("it remains INTERNAL_SERVER_ERROR rather than INVALID_INPUT_VALUE") {
                    val controller = ChatController(mockk())
                    val method = ChatMalformedBodyAcceptanceTest::class.java
                        .getDeclaredMethod("sampleParam", String::class.java)
                    val parameter = MethodParameter(method, 0)
                    val exception = MethodArgumentResolutionException(
                        GenericMessage(ByteArray(0)),
                        parameter,
                        "non-body resolution failure",
                    )

                    val handler = findExceptionHandler(MethodArgumentResolutionException::class.java)
                    val response = handler.invoke(controller, exception) as ErrorResponse
                    response.errorCode shouldBe ErrorCode.INTERNAL_SERVER_ERROR.name
                    response.status shouldBe ErrorCode.INTERNAL_SERVER_ERROR.status.value()
                }
            }
        }
    }

    private fun connectedWithErrorQueue(roomUuid: UUID, userUuid: UUID): WireClient {
        val client = WireClient.open(port, clients)
        val token = jwtProvider.generateAccessToken(userUuid, Role.USER)
        val auth = "Authorization:Bearer $token\n"
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nroomUuid:$roomUuid\n$auth\n$NUL")
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        client.send("SUBSCRIBE\nid:$ERR_SUB\ndestination:$ERROR_QUEUE\n\n$NUL")
        Thread.sleep(ERR_QUEUE_WAIT_MILLIS)
        return client
    }

    private fun awaitErrorQueueJson(client: WireClient): String {
        val frame = client.awaitMatching(TIMEOUT_MILLIS) { it.contains("\nsubscription:$ERR_SUB\n") }.shouldNotBeNull()
        return frame.substringAfter("\n\n").trimEnd('\u0000')
    }

    private fun findExceptionHandler(exceptionType: Class<out Throwable>): Method {
        val candidates = ChatController::class.java.declaredMethods.flatMap { method ->
            val ann = method.getAnnotation(MessageExceptionHandler::class.java) ?: return@flatMap emptyList()
            val types = ann.value.map { it.java }.ifEmpty {
                method.parameterTypes.filter { Throwable::class.java.isAssignableFrom(it) }
            }
            types.filter { it.isAssignableFrom(exceptionType) }.map { it to method }
        }
        return candidates.minByOrNull { (declared, _) ->
            generateSequence<Class<*>>(exceptionType) { it.superclass }.indexOf(declared)
        }?.second ?: error("No @MessageExceptionHandler matches ${exceptionType.name}")
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    private fun sampleParam(value: String) = Unit

    private companion object {
        const val NUL = "\u0000"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val ERR_SUB = "err-sub"
        const val BODY_SENTINEL = "sentinel-payload-ac15"
        const val MAX_MESSAGE_LENGTH = 1000
        const val ERR_QUEUE_WAIT_MILLIS = 300L
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val SILENCE_MILLIS = 400L
    }
}
```

## Questions
None.
