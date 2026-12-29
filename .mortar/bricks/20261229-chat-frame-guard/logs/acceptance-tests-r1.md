## Technique tables

### Equivalence partitioning

| Dimension | Partition | Valid/Invalid | Cases | Expected outcome |
|---|---|---|---|---|
| STOMP command | Heartbeat (no command, bare `\n`) | Valid (always allowed) | AC2, AC6 | Passes without `ERROR`; does not satisfy auth or cancel connect timeout |
| STOMP command | `CONNECT`, `STOMP` (first on session) | Valid (auth path) | AC1, AC7, AC17 | Runs existing auth/room validation; binds session |
| STOMP command | `CONNECT`, `STOMP` (second on bound session) | Invalid | AC17 | `ERROR` (`INVALID_INPUT_VALUE`, 400), connection closed |
| STOMP command | `DISCONNECT` (client-sent or server-generated on close) | Valid (always allowed) | AC1, AC5 | Processed cleanly with no `ERROR` and no rejection log |
| STOMP command | `SUBSCRIBE`, `SEND`, `UNSUBSCRIBE`, `ACK`, `NACK` (authenticated) | Valid (command allowed) | AC1, AC2 | `SUBSCRIBE`/`SEND` run existing checks + limits; `UNSUBSCRIBE`/`ACK`/`NACK` pass |
| STOMP command | `SUBSCRIBE` (including error queue), `SEND`, `UNSUBSCRIBE`, `ACK`, `NACK` (unauthenticated) | Invalid (state) | AC4 | `ERROR` (`UNAUTHENTICATED`, 401), connection closed; no message saved |
| STOMP command | Other standard STOMP commands (`BEGIN`, `COMMIT`, `ABORT`, `MESSAGE`, `RECEIPT`, `CONNECTED`, `ERROR`) before or after auth | Invalid (disallowed) | AC3 | `ERROR` (`CHAT_COMMAND_NOT_ALLOWED`, 400), connection closed; nothing delivered to subscribers |
| STOMP command | Non-STOMP command string (`NOT_A_STOMP_COMMAND`) before or after auth | Invalid (parse error) | AC17 | `ERROR` (`INTERNAL_SERVER_ERROR`, 500), connection closed |
| `SUBSCRIBE` `id` header (authenticated) | Non-blank new id while count < limit | Valid | AC1, AC12, AC14 | Accepted; id added to session set |
| `SUBSCRIBE` `id` header (authenticated) | Already-registered id while count == limit | Valid | AC12 | Accepted; counted once |
| `SUBSCRIBE` `id` header (authenticated) | Missing or blank id | Invalid | AC13 | `ERROR` (`INVALID_INPUT_VALUE`, 400), connection closed |
| `UNSUBSCRIBE` `id` header (authenticated) | Existing id | Valid | AC2, AC14 | Passes; id removed from session set |
| `UNSUBSCRIBE` `id` header (authenticated) | Missing id | Valid | AC2, AC14 | Passes; session set unchanged |
| `UNSUBSCRIBE` `id` header (authenticated) | Unknown id | Valid | AC14 | Passes; session set unchanged |
| `SEND` payload body | Valid `ChatMessageRequest` JSON | Valid | AC1, AC8, AC10, AC11 | Saved and broadcast to room subscribers |
| `SEND` payload body | Malformed JSON | Invalid | AC15 | `/user/queue/errors` `INVALID_INPUT_VALUE` (400), connection open, not saved, no ERROR log, body omitted |
| `SEND` payload body | Missing required field (`roomUuid` or `message`) | Invalid | AC15 | `/user/queue/errors` `INVALID_INPUT_VALUE` (400), connection open, not saved, no ERROR log, body omitted |
| `SEND` payload body | Invalid UUID (`roomUuid` or `clientMessageId`) | Invalid | AC15 | `/user/queue/errors` `INVALID_INPUT_VALUE` (400), connection open, not saved, no ERROR log, body omitted |
| `SEND` payload body | Empty body (0 bytes) | Invalid | AC15 | `/user/queue/errors` `INVALID_INPUT_VALUE` (400), connection open, not saved, no ERROR log |
| `SEND` payload body | Whitespace-only `message` | Invalid | AC15 | `/user/queue/errors` `EMPTY_CHAT_MESSAGE` (400), connection open, not saved |
| `SEND` payload body | `message` longer than 1000 chars | Invalid | AC15 | `/user/queue/errors` `CHAT_MESSAGE_TOO_LONG` (400), connection open, not saved |
| Controller argument resolution failure | Non-body `MethodArgumentResolutionException` | Invalid (server bug) | AC15 | `ErrorResponse` (`INTERNAL_SERVER_ERROR`, 500) |
| Config `app.websocket.*` | Unset (defaults) | Valid | AC16 | `10s`, `10`, `20`, `10` |
| Config `app.websocket.*` | Custom positive values | Valid | AC6, AC7, AC16 | Overridden values bound and enforced at runtime |
| Config `app.websocket.*` | Zero (`0s` / `0`) | Invalid | AC16 | Context startup fails |
| Config `app.websocket.*` | Negative (`-1s` / `-1`) | Invalid | AC16 | Context startup fails |
| Rate-limit scope | Two connections (same user) | Independent | AC11 | Exhausting one connection's bucket does not affect the other |
| `SEND` body when bucket empty | Malformed JSON consuming tokens | Valid count | AC9 | Malformed `SEND` consumes tokens; next valid `SEND` past burst gets `RATE_LIMIT_EXCEEDED` |

### Boundary value analysis

| Parameter | Lower/Upper boundary | Values tested | Expected outcome | Cases |
|---|---|---|---|---|
| `connect-timeout` (custom `1s`) | Unauthenticated until timeout (idle or heartbeat) | Wait past `1s` (after `>= 800ms`) | Closed with code `1008`, reason `CONNECT_TIMEOUT`, no `ERROR` frame | AC6, AC16 |
| `connect-timeout` (custom `1s`) | Authenticated before timeout | Connect immediately, stay `1500ms` | Remains open and usable | AC7, AC16 |
| `send-burst` (default `20`) | At max burst | `20` rapid sends | All `20` saved and delivered, `0` errors | AC8 |
| `send-burst` (default `20`) | Above max burst | `25` rapid sends | `20` saved/delivered, `5` `RATE_LIMIT_EXCEEDED` (429), overflow absent from DB and broadcast | AC9 |
| `send-rate-per-second` (default `10`) | After empty bucket + `1s` rest | Wait `1050ms`, send `10`, then immediately send `5` | `10` processed (`0` errors); subsequent `5` rate-limited | AC10 |
| `send-burst` / `send-rate-per-second` (custom `3` / `2`) | At/above custom burst and after `1s` refill | Send `4`; wait `1050ms`, send `2`, then send `1` | `3` ok + `1` `RATE_LIMIT_EXCEEDED`; then `2` ok + `1` `RATE_LIMIT_EXCEEDED` | AC16 |
| `max-subscriptions` (default `10`) | At max count | `10` distinct ids (error queue included) + re-subscribe existing id | All accepted, connection open | AC12 |
| `max-subscriptions` (default `10`) | Max + 1 | `10` active + 11th new id (both room and error queue as 11th) | `ERROR` (`CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`, 409), connection closed | AC13 |
| `max-subscriptions` (default `10`) | `10 -> 9 -> 10 -> 11` | `10` active, `UNSUBSCRIBE` 1, `SUBSCRIBE` 11th, `SUBSCRIBE` 12th | 11th accepted; 12th rejected (`CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`) | AC14 |
| `max-subscriptions` (custom `2`) | At/above custom max | `2` distinct ids, then 3rd | `2` accepted; 3rd rejected (`CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`, 409) | AC16 |
| `ChatMessageRequest.message` length | Above max `1000` | `1001` chars | `/user/queue/errors` `CHAT_MESSAGE_TOO_LONG` (400) | AC15 |
| Config `connect-timeout` | `<= 0` vs min positive | `-1s`, `0s`, `1ms` | `-1s`/`0s` fail startup; `1ms` succeeds | AC16 |
| Config `send-rate-per-second` | `<= 0` vs min positive | `-1`, `0`, `1` | `-1`/`0` fail startup; `1` succeeds | AC16 |
| Config `send-burst` | `<= 0` vs min positive | `-1`, `0`, `1` | `-1`/`0` fail startup; `1` succeeds | AC16 |
| Config `max-subscriptions` | `<= 0` vs min positive | `-1`, `0`, `1` | `-1`/`0` fail startup; `1` succeeds | AC16 |

### Decision table testing

| Authenticated (`USER_UUID`) | Command | Extra condition | Outcome | Connection | Cases |
|---|---|---|---|---|---|
| No | Heartbeat (`\n`) | — | Pass (no `ERROR`), timeout still runs | Stays open until timeout | AC6 |
| No | `DISCONNECT` | Client-sent or server-generated | Pass, no rejection | Clean close | AC5 |
| No | `CONNECT` / `STOMP` | Valid token & member | `CONNECTED`, session bound | Open | AC1, AC7 |
| No | `SUBSCRIBE` / `SEND` / `UNSUBSCRIBE` / `ACK` / `NACK` | Any (incl. error queue, missing `id`) | `ERROR` (`UNAUTHENTICATED`, 401) | Closed | AC4 |
| No | Non-allowlisted standard command | Any | `ERROR` (`CHAT_COMMAND_NOT_ALLOWED`, 400) | Closed | AC3 |
| No | Non-STOMP command | Any | `ERROR` (`INTERNAL_SERVER_ERROR`, 500) | Closed | AC17 |
| Yes | `CONNECT` / `STOMP` | Second on session | `ERROR` (`INVALID_INPUT_VALUE`, 400) | Closed | AC17 |
| Yes | `DISCONNECT` | — | Pass | Clean close | AC1 |
| Yes | Heartbeat (`\n`), `ACK`, `NACK` | — | Pass | Open | AC2 |
| Yes | `UNSUBSCRIBE` | Existing / unknown / missing `id` | Pass (removes id only if present) | Open | AC2, AC14 |
| Yes | `SUBSCRIBE` | Missing or blank `id` | `ERROR` (`INVALID_INPUT_VALUE`, 400) | Closed | AC13 |
| Yes | `SUBSCRIBE` | New `id`, active == max | `ERROR` (`CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`, 409) | Closed | AC13, AC16 |
| Yes | `SUBSCRIBE` | Existing `id`, active == max | Pass (idempotent) | Open | AC12 |
| Yes | `SUBSCRIBE` | New `id`, active < max, allowed dest | Pass (id recorded) | Open | AC1, AC12, AC14 |
| Yes | `SEND` | Allowed dest, bucket empty | Dropped, `/user/queue/errors` `RATE_LIMIT_EXCEEDED` (429) | Open | AC9, AC10, AC16 |
| Yes | `SEND` | Allowed dest, bucket available, malformed/empty body | Token consumed, `/user/queue/errors` `INVALID_INPUT_VALUE` (400), no ERROR log | Open | AC9, AC15 |
| Yes | `SEND` | Allowed dest, bucket available, valid body | Token consumed, saved & broadcast | Open | AC1, AC8, AC10, AC11 |
| Yes | Non-allowlisted standard command | Any | `ERROR` (`CHAT_COMMAND_NOT_ALLOWED`, 400) | Closed | AC3 |
| Yes | Non-STOMP command | Any | `ERROR` (`INTERNAL_SERVER_ERROR`, 500) | Closed | AC17 |

### State transition testing

| Current state | Event | Next state | Must-not-happen / assertion | Cases |
|---|---|---|---|---|
| Unauthenticated open | Wait >= `connect-timeout` (idle or heartbeats) | Closed (`1008`, `CONNECT_TIMEOUT`) | Must not send `ERROR` frame or stay open | AC6 |
| Unauthenticated open | Valid `CONNECT` / `STOMP` | Authenticated | Must not close when `connect-timeout` elapses | AC1, AC7 |
| Unauthenticated open | `DISCONNECT` / socket close | Closed | Must not reject with `ERROR` or log rejection | AC5 |
| Unauthenticated open | `SUBSCRIBE`/`SEND`/`UNSUBSCRIBE`/`ACK`/`NACK` | Closed (`UNAUTHENTICATED`) | Must not stay open or persist message | AC4 |
| Unauthenticated open | Disallowed standard command | Closed (`CHAT_COMMAND_NOT_ALLOWED`) | Must not deliver payload to any subscriber | AC3 |
| Authenticated open | `SUBSCRIBE` up to limit (`10`) | Authenticated (count = `10`) | Must not reject valid subscriptions | AC12 |
| Authenticated (count = `10`) | `SUBSCRIBE` new id | Closed (`CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`) | Must not accept 11th subscription | AC13 |
| Authenticated (count = `10`) | `UNSUBSCRIBE` existing id | Authenticated (count = `9`) | Must allow one new `SUBSCRIBE` (then reject next) | AC14 |
| Authenticated (count = `10`) | `UNSUBSCRIBE` missing/unknown id | Authenticated (count = `10`) | Must not free a slot | AC14 |
| Authenticated (bucket = `20`) | `20` `SEND`s | Authenticated (bucket = `0`) | Must process all `20` | AC8 |
| Authenticated (bucket = `0`) | Overflow `SEND` | Authenticated (bucket = `0`) | Must not close, send `ERROR`, save, or broadcast | AC9 |
| Authenticated (bucket = `0`) | Wait `1s` | Authenticated (bucket = `10`) | Must process `10`, not reset to full `20` | AC10 |
| Authenticated open | Malformed `SEND` | Authenticated open | Must not close or log `ERROR` | AC15 |
| Authenticated open | Duplicate `CONNECT` / `STOMP` | Closed (`INVALID_INPUT_VALUE`) | Must not rebind room or stay open | AC17 |
| Authenticated open | Disallowed standard command | Closed (`CHAT_COMMAND_NOT_ALLOWED`) | Must not stay open or deliver to subscribers | AC3 |
| Authenticated open | `DISCONNECT` | Closed | Must not emit `ERROR` | AC1 |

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
import com.dogGetDrunk.meetjyou.chat.ControllerConstants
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

private object ControllerConstants {
    const val ERROR_QUEUE = "/user/queue/errors"
}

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
                    sender.send("SUBSCRIBE\nid:err\ndestination:${ControllerConstants.ERROR_QUEUE}\n\n$NUL")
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
                            val victimUuid = chatTestDataHelper.addMember(data.roomUuid, "vicAc3", MemberStatus.JOINED)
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
                        "SUBSCRIBE\nid:q\ndestination:${ControllerConstants.ERROR_QUEUE}\n\n$NUL",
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
                        client.send("$second\naccept-version:1.2\nhost:localhost\nroomUuid:$otherRoomUuid\n$auth\n$NUL")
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
                        val parsed = objectMapper.readValue(raw.substringAfter("\n\n").trimEnd('\u0000'), Map::class.java)
                        parsed["errorCode"] shouldBe ErrorCode.RATE_LIMIT_EXCEEDED.name
                        parsed["status"] shouldBe ErrorCode.RATE_LIMIT_EXCEEDED.status.value()
                    }
                    val deliveredBodies = delivered.map { raw ->
                        objectMapper.readValue(raw.substringAfter("\n\n").trimEnd('\u0000'), Map::class.java)["body"]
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
                        objectMapper.readValue(raw.substringAfter("\n\n").trimEnd('\u0000'), Map::class.java)["errorCode"]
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
                    healthy.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$healthyBody$NUL")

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
                    client.send("SUBSCRIBE\nid:sub-overflow\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL")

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
                "SUBSCRIBE\ndestination:/sub/chat/room/%s\n\n$NUL",
                "SUBSCRIBE\nid:   \ndestination:/sub/chat/room/%s\n\n$NUL",
            ).forEach { template ->
                `when`("authenticated client sends SUBSCRIBE without a valid id header") {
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

            listOf("UNSUBSCRIBE\n\n$NUL", "UNSUBSCRIBE\nid:unknown-id\n\n$NUL").forEach { unsubFrame ->
                `when`("a connection with 10 subscriptions sends an unmatched UNSUBSCRIBE") {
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
            controllerAppender = ListAppender<ILoggingEvent>().apply { start() }
            errorHandlerAppender = ListAppender<ILoggingEvent>().apply { start() }
            controllerLogger.addAppender(controllerAppender)
            errorHandlerLogger.addAppender(errorHandlerAppender)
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
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$payload$NUL")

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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ChatCustomConfigAcceptanceTest.kt`
Cases: AC6, AC7, AC16

```kotlin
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ChatFrameGuardConfigAcceptanceTest.kt`
Cases: AC16

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.config.property.WebSocketProperties
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import java.time.Duration

class ChatFrameGuardConfigAcceptanceTest : BehaviorSpec({

    val contextRunner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesTestConfig::class.java)

    given("AC16 default WebSocketProperties") {
        `when`("no app.websocket limit properties are provided") {
            then("constructor defaults match 10s, 10/s, burst 20, and 10 subscriptions") {
                val props = WebSocketProperties()
                props.connectTimeout shouldBe Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS)
                props.sendRatePerSecond shouldBe DEFAULT_RATE
                props.sendBurst shouldBe DEFAULT_BURST
                props.maxSubscriptions shouldBe DEFAULT_MAX_SUBS
            }

            then("Spring binding without properties yields the same defaults") {
                contextRunner.run { context ->
                    context.startupFailure.shouldBeNull()
                    val props = context.getBean(WebSocketProperties::class.java)
                    props.connectTimeout shouldBe Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS)
                    props.sendRatePerSecond shouldBe DEFAULT_RATE
                    props.sendBurst shouldBe DEFAULT_BURST
                    props.maxSubscriptions shouldBe DEFAULT_MAX_SUBS
                }
            }
        }
    }

    given("AC16 positive minimum boundary configuration") {
        `when`("all four properties are set to their smallest valid positive values") {
            then("context starts cleanly and binds exact values") {
                contextRunner
                    .withPropertyValues(
                        "app.websocket.connect-timeout=1ms",
                        "app.websocket.send-rate-per-second=1",
                        "app.websocket.send-burst=1",
                        "app.websocket.max-subscriptions=1",
                    )
                    .run { context ->
                        context.startupFailure.shouldBeNull()
                        val props = context.getBean(WebSocketProperties::class.java)
                        props.connectTimeout shouldBe Duration.ofMillis(1L)
                        props.sendRatePerSecond shouldBe 1L
                        props.sendBurst shouldBe 1L
                        props.maxSubscriptions shouldBe 1
                    }
            }
        }
    }

    given("AC16 invalid zero and negative property values") {
        val invalidValues = listOf(
            "app.websocket.connect-timeout=0s",
            "app.websocket.connect-timeout=-1s",
            "app.websocket.send-rate-per-second=0",
            "app.websocket.send-rate-per-second=-1",
            "app.websocket.send-burst=0",
            "app.websocket.send-burst=-1",
            "app.websocket.max-subscriptions=0",
            "app.websocket.max-subscriptions=-1",
        )
        invalidValues.forEach { property ->
            `when`("$property is configured") {
                then("context startup fails") {
                    contextRunner.withPropertyValues(property).run { context ->
                        context.startupFailure.shouldNotBeNull()
                    }
                }
            }
        }
    }

    given("AC16 new chat ErrorCode entries") {
        `when`("CHAT_COMMAND_NOT_ALLOWED is inspected") {
            then("status is 400 and message matches spec") {
                ErrorCode.CHAT_COMMAND_NOT_ALLOWED.status shouldBe HttpStatus.BAD_REQUEST
                ErrorCode.CHAT_COMMAND_NOT_ALLOWED.message shouldBe "Chat command is not allowed"
            }
        }

        `when`("CHAT_SUBSCRIPTION_LIMIT_EXCEEDED is inspected") {
            then("status is 409 and message matches spec") {
                ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED.status shouldBe HttpStatus.CONFLICT
                ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED.message shouldBe "Too many subscriptions on this connection"
            }
        }
    }
}) {
    @Configuration
    @EnableConfigurationProperties(WebSocketProperties::class)
    class PropertiesTestConfig

    private companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 10L
        const val DEFAULT_RATE = 10L
        const val DEFAULT_BURST = 20L
        const val DEFAULT_MAX_SUBS = 10
    }
}
```

## Questions

- Q1: When an authenticated `SUBSCRIBE` omits the `id` header (or sends a blank `id`) while the connection is already at `max-subscriptions`, which rejection takes precedence: `INVALID_INPUT_VALUE` (missing/blank `id`) or `CHAT_SUBSCRIPTION_LIMIT_EXCEEDED` (subscription limit)? REQ-004 states both checks without specifying their order.
- Q2: When `app.websocket.send-rate-per-second` exceeds `app.websocket.send-burst` (both positive), should startup fail or be allowed? REQ-006 states only that zero and negative values fail at startup.
