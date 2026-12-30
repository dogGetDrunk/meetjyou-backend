## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid partitions | Invalid / rejected partitions |
|---|---|---|---|
| AC1 | Runtime dependency versions (no `-P` overrides) | Spring Boot `3.5.16`; `tomcat-embed-core`, `tomcat-embed-el`, `tomcat-embed-websocket` all `10.1.63` | Any other Boot or Tomcat version |
| AC2 | Existing test/build suite | All tests in `./gradlew test build` pass with unchanged expectations and zero skipped/deleted tests | Any failure, skipped test, or changed expectation |
| AC3 | Existing MySQL dockerTest suite | All tests pass on empty MySQL DBs migrated with the upgraded Flyway | Any failure or changed expectation |
| AC4 | Second login command pair & target room | Not applicable (all second logins are rejected) | (`CONNECT`→`CONNECT`, `CONNECT`→`STOMP`, `STOMP`→`CONNECT`, `STOMP`→`STOMP`) × (`same room`, `different room`) → `ERROR(INVALID_INPUT_VALUE, values=["roomUuid"])` + close |
| AC5 | Second login timing during `CONNECTED` write | Not applicable | Any of the four `CONNECT`/`STOMP` pairs arriving while the first `CONNECTED` frame is still being written → `ERROR(INVALID_INPUT_VALUE, values=["roomUuid"])` + close |
| AC6 | Unauthenticated command requiring login | Authenticated session executing the command | Pre-login `SUBSCRIBE`, `UNSUBSCRIBE`, `SEND`, `ACK`, `NACK` → `ERROR(UNAUTHENTICATED)` + close, no DB write |
| AC7 | Non-allowlisted STOMP command × auth state | Allowlisted commands | (`BEGIN`, `COMMIT`, `ABORT`, `MESSAGE`, `RECEIPT`, `CONNECTED`, `ERROR`) × (`unauthenticated`, `authenticated`) → `ERROR(CHAT_COMMAND_NOT_ALLOWED)` + close, nothing delivered |
| AC8 | Pre-login `DISCONNECT` variant | Client `DISCONNECT` without receipt (`Session closed.` empty-body ERROR, close); client `DISCONNECT` with receipt (`RECEIPT` matching `receipt-id`, no ERROR, stays open until client closes); server-generated `DISCONNECT` on socket close (no handler log ≥ INFO) | Treating pre-login `DISCONNECT` as a rejection error or logging ≥ INFO |
| AC9 | Heartbeat × auth state | Pre-login heartbeats (no ERROR, no handler log ≥ INFO, closed with 1008 `CONNECT_TIMEOUT`); post-login heartbeats (stays open past connect timeout, no ERROR, no handler log ≥ INFO, subsequent `SEND` succeeds) | Sending ERROR, logging ≥ INFO, keeping pre-login open past timeout, or dropping post-login session |
| AC10 | Follow-up frame after refused login | Not applicable | (Refused first `CONNECT`, refused second `CONNECT`) × (`valid CONNECT`, `SEND`) × (`same socket message`, `next socket message`) → exactly 1 ERROR (first refusal's code/body), 0 `CONNECTED` after refusal, close, no extra room entry or saved message |
| AC11 | Unexpected / unparseable errors & handler classification | Unparseable command (pre/post-login), unexpected `IllegalStateException` during login after `simpSessionId` set, direct handler calls with non-`IllegalStateException` / `simpSessionId` set / `null` `clientMessage` / non-heartbeat `null` command → `INTERNAL_SERVER_ERROR` + ERROR log | Misclassifying unexpected errors as client protocol errors, or letting client-supplied native `simpSessionId` bypass pre-interceptor classification |
| AC12 | Full member lifecycle | Connect → subscribe (room, events, error queue) → send → receive & persist → unsubscribe → disconnect without rejection ERROR | Any rejection ERROR, dropped message, or missing persistence |
| AC13 | Flyway 10.20.1 history on Flyway 11.7.2 | All 64 frozen TSV rows match exactly one `flyway_schema_history` row (version, description, script, success); validation passes, 0 migrations executed, history unchanged | Mismatched checksum → validation fails (`validationSuccessful == false`, non-empty `invalidMigrations`) |
| AC14 | Framework-rejected HTTP requests | Not applicable | Unknown path (404 `NOT_FOUND`), unsupported method (405 `METHOD_NOT_ALLOWED`, `"Method Not Allowed"`), broken JSON on public POST (400 `INVALID_INPUT_VALUE`, `"Bad Request"`), malformed UUID path variable (400 `INVALID_INPUT_VALUE`, `"Bad Request"`), private path without token (401 `MISSING_AUTHORIZATION_HEADER`) |

### Boundary value analysis

| Case | Ordered dimension | Boundary tested | Values checked |
|---|---|---|---|
| AC1 | Spring Boot / Tomcat version string | Exact target release | `3.5.16`; `10.1.63` (and `ServerInfo` regex `^10\.1\.63(\.0)?$`) |
| AC5 | Second login arrival window | While first `CONNECTED` write is in flight | Hold `CONNECTED` write open until second login overlaps (`overlapped == true`) |
| AC9 | Heartbeat duration vs `app.websocket.connect-timeout` (`1s`) | Just past timeout | Pre-login closes with `1008 CONNECT_TIMEOUT`; post-login stays open past `1500ms` |
| AC10 | Number of received `ERROR` and `CONNECTED` frames after refusal | Exact count (all received frames, non-consuming history) | `ERROR` count = `1` (never `0` or `>= 2`); `CONNECTED` count = `0` after the refusal point |
| AC11 | `simpSessionId` source & `SimpMessageType` | Real Spring header vs absent vs forged native header; `HEARTBEAT` vs `OTHER` | `sessionId = null` + `HEARTBEAT` → `null`; `sessionId = null` + `OTHER` → `INTERNAL_SERVER_ERROR`; native header only → `UNAUTHENTICATED`; Spring `sessionId` set → `INTERNAL_SERVER_ERROR` |
| AC13 | Checksum integrity & fixture row count | Exact TSV match vs single checksum off by `+1` | 64 unique rows match 1:1 → valid / 0 executed; first row checksum `checksum + 1` → invalid |
| AC14 | `ErrorResponse.values` | Empty values list | Key `values` present and equal to `[]` on all five error responses |

### Decision table testing

| Condition combination | Expected outcome | Case |
|---|---|---|
| Pre-login + `DISCONNECT` + no `receipt` | `ERROR("Session closed.", empty body)` + close; no handler log ≥ INFO | AC8 |
| Pre-login + `DISCONNECT` + `receipt` | `RECEIPT(receipt-id)` + stays open; no `ERROR` (including any frame before `RECEIPT`); no handler log ≥ INFO | AC8 |
| Pre-login + server-generated `DISCONNECT` | No handler log ≥ INFO | AC8 |
| Pre-login + `HEARTBEAT` + `IllegalStateException` + no `simpSessionId` | `null` returned; no `ERROR`; no handler log ≥ INFO; 1008 `CONNECT_TIMEOUT` at timeout | AC9, AC11 |
| Post-login + `HEARTBEAT` | Connection stays open; no `ERROR`; no handler log ≥ INFO; `SEND` still succeeds | AC9 |
| `IllegalStateException` + `clientMessage != null` + Spring `simpSessionId == null` + non-heartbeat `null` command | `ERROR(INTERNAL_SERVER_ERROR)` + ERROR log | AC11 |
| `IllegalStateException` + `clientMessage != null` + Spring `simpSessionId == null` + `CONNECT`/`STOMP` | `ERROR(INVALID_INPUT_VALUE, ["roomUuid"])` + close | AC4, AC5, AC10 |
| `IllegalStateException` + `clientMessage != null` + Spring `simpSessionId == null` + `SUBSCRIBE`/`UNSUBSCRIBE`/`SEND`/`ACK`/`NACK` | `ERROR(UNAUTHENTICATED)` + close | AC6, AC11 |
| `IllegalStateException` + `clientMessage != null` + Spring `simpSessionId != null` or non-`IllegalStateException` or `clientMessage == null` | `ERROR(INTERNAL_SERVER_ERROR)` + ERROR log | AC11 |
| Refused first login + follow-up (`CONNECT` or `SEND`) in same or next socket message | Only 1 `ERROR(UNAUTHENTICATED)` in recorded frames, 0 `CONNECTED`, close, no participant, no message | AC10 |
| Refused second login + follow-up (`CONNECT` or `SEND`) in same or next socket message | Only 1 `ERROR(INVALID_INPUT_VALUE, ["roomUuid"])` in recorded frames (after clearing first login's frames), 0 `CONNECTED`, close, no room B/C participant, no message | AC10 |

### State transition testing

| Start state | Event | Valid / disallowed | End state & observable result | Case |
|---|---|---|---|---|
| Unauthenticated | `HEARTBEAT` | Valid | Unauthenticated until timeout → Closed (1008 `CONNECT_TIMEOUT`), no `ERROR` | AC9 |
| Unauthenticated | `DISCONNECT` (no receipt) | Valid | Closed, no rejection `ERROR` | AC8 |
| Unauthenticated | `DISCONNECT` (with receipt) | Valid | Open after `RECEIPT(receipt-id)`, no `ERROR` until client closes | AC8 |
| Unauthenticated | `SUBSCRIBE`/`UNSUBSCRIBE`/`SEND`/`ACK`/`NACK` | Disallowed | Closed after `ERROR(UNAUTHENTICATED)`, no persistence | AC6 |
| Unauthenticated | Refused `CONNECT` followed immediately by valid `CONNECT` or `SEND` | Disallowed | Closed after single `ERROR(UNAUTHENTICATED)`, never enters Connected, no persistence | AC10 |
| Connecting (`CONNECTED` write in flight) | Second `CONNECT` or `STOMP` | Disallowed | Closed after `ERROR(INVALID_INPUT_VALUE, ["roomUuid"])` | AC5 |
| Connected (room A) | Second `CONNECT` or `STOMP` (room A or B) | Disallowed | Closed after `ERROR(INVALID_INPUT_VALUE, ["roomUuid"])`, never bound to room B | AC4 |
| Connected (room A) | Refused second `CONNECT` (room B) followed immediately by `CONNECT` (room C) or `SEND` | Disallowed | Closed after single `ERROR(INVALID_INPUT_VALUE, ["roomUuid"])`, no `CONNECTED`, no room B/C participant, no persistence | AC10 |
| Connected (room A) | Non-allowlisted command | Disallowed | Closed after `ERROR(CHAT_COMMAND_NOT_ALLOWED)`, nothing delivered | AC7 |
| Connected (room A) | `HEARTBEAT` | Valid | Connected (remains open past connect timeout, `SEND` succeeds, no `ERROR`) | AC9 |
| Connected (room A) | `SUBSCRIBE` → `SEND` → `UNSUBSCRIBE` → `DISCONNECT` | Valid | Closed cleanly, message persisted and delivered, no rejection `ERROR` | AC12 |

### Repair notes

- **AC10 (`ChatUpgradeFrameGuardAcceptanceTest.kt`)**: Added a non-consuming `receivedFrames: CopyOnWriteArrayList<String>` to `WireClient`, populated **before** enqueueing to `private val frames: LinkedBlockingQueue<String>` (preserving happens-before visibility for the consumer thread). Added `WireClient.clearFrames()` so `verifyFollowUpAfterRefusedSecondLogin` clears both collections after the initial valid `CONNECTED`. Updated `assertSingleErrorAndClose` to evaluate error count (`== 1`), absence of `CONNECTED`, and error body against a snapshot of `client.receivedFrames` instead of the drained queue.
- **Same defect pattern audited across all remaining locked acceptance tests**:
  - `ChatUpgradeFrameGuardAcceptanceTest.kt`: Also switched `verifyPreLoginDisconnectWithoutReceipt`, `verifyFullChatLifecycle`, and `verifyPreLoginDisconnectWithReceipt` (replacing the post-`RECEIPT` `awaitMatching` with `Thread.sleep(SILENCE_MILLIS)` + `client.receivedFrames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()`) to inspect `receivedFrames`, so no `ERROR` arriving before `RECEIPT` or any earlier `awaitMatching` can be dropped.
  - `ChatHeartbeatUpgradeAcceptanceTest.kt` (AC9): Had the same destructive-queue pattern — `AC9 heartbeats after authentication` calls `awaitMatching` inside `connected(...)` and `awaitRoomReady(...)` before asserting `client.frames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()`. Updated `WireClient` to record all frames into `receivedFrames: CopyOnWriteArrayList<String>` before enqueueing to `private val frames`, and updated both AC9 assertions to inspect `client.receivedFrames`.
  - `FlywayHistoryUpgradeAcceptanceDockerTest.kt`, `FrameworkUpgradeVersionAcceptanceTest.kt`, and `HttpFrameworkErrorAcceptanceTest.kt` do not use destructive queues and remain unchanged.

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ChatHeartbeatUpgradeAcceptanceTest.kt`
Cases: AC9

```kotlin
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ChatUpgradeFrameGuardAcceptanceTest.kt`
Cases: AC4, AC5, AC6, AC7, AC8, AC10, AC11, AC12

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompErrorHandler
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.chat.support.ConnectedWriteHold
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
import org.mockito.Mockito
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.mock.mockito.SpyBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.messaging.Message
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.simp.SimpMessageType
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageBuilder
import org.springframework.test.context.ActiveProfiles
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
@Import(ChatUpgradeFrameGuardAcceptanceTest.WriteHoldConfig::class)
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatUpgradeFrameGuardAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var chatStompErrorHandler: ChatStompErrorHandler

    @Autowired
    private lateinit var messagingTemplate: SimpMessagingTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var connectedWrite: ConnectedWriteHold

    @SpyBean
    private lateinit var jwtProvider: JwtProvider

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val clients = mutableListOf<WireClient>()
    private val errorHandlerLogger = LoggerFactory.getLogger(ChatStompErrorHandler::class.java) as Logger

    @TestConfiguration
    class WriteHoldConfig {
        @Bean
        fun connectedWriteHold() = ConnectedWriteHold()
    }

    private class WireClient(
        val session: WebSocketSession,
        private val frames: LinkedBlockingQueue<String>,
        val receivedFrames: CopyOnWriteArrayList<String>,
        val closeStatus: CompletableFuture<CloseStatus>,
    ) {
        fun send(frame: String) = session.sendMessage(TextMessage(frame))

        fun clearFrames() {
            frames.clear()
            receivedFrames.clear()
        }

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
            connectedWrite.disarm()
            Mockito.reset(jwtProvider)
            clients.forEach { it.close() }
            clients.clear()
            chatTestDataHelper.cleanup()
        }

        registerAc4Tests()
        registerAc5Tests()
        registerAc6Tests()
        registerAc7Tests()
        registerAc8Tests()
        registerAc10Tests()
        registerAc11EndToEndTests()
        registerAc11HandlerBoundaryTests()
        registerAc12Tests()
    }

    private fun registerAc4Tests() {
        given("AC4 duplicate login on an already connected session") {
            LOGIN_PAIRS.forEach { (first, second) ->
                listOf(false, true).forEach { sameRoom ->
                    val roomLabel = if (sameRoom) "same room" else "different room"
                    `when`("$second follows $first for the $roomLabel") {
                        then("ERROR(INVALID_INPUT_VALUE, value=roomUuid) closes it without binding another room") {
                            verifyDuplicateLoginRejected(first, second, sameRoom)
                        }
                    }
                }
            }
        }
    }

    private fun registerAc5Tests() {
        given("AC5 second login arrives while CONNECTED is still being written") {
            LOGIN_PAIRS.forEach { (first, second) ->
                `when`("$second overlaps CONNECTED for $first") {
                    then("ERROR(INVALID_INPUT_VALUE, value=roomUuid) closes the connection") {
                        verifyDuplicateLoginDuringWrite(first, second)
                    }
                }
            }
        }
    }

    private fun registerAc6Tests() {
        given("AC6 unauthenticated commands requiring login") {
            UNAUTH_COMMANDS.forEach { command ->
                `when`("an unauthenticated client sends $command") {
                    then("ERROR(UNAUTHENTICATED) closes the connection and persists no message") {
                        verifyUnauthenticatedCommandRejected(command)
                    }
                }
            }
        }
    }

    private fun registerAc7Tests() {
        given("AC7 non-allowlisted STOMP commands") {
            DISALLOWED_COMMANDS.forEach { command ->
                listOf(false, true).forEach { authenticated ->
                    val state = if (authenticated) "authenticated" else "unauthenticated"
                    `when`("$state client sends $command") {
                        then("ERROR(CHAT_COMMAND_NOT_ALLOWED) closes it and delivers nothing to subscribers") {
                            verifyDisallowedCommandRejected(command, authenticated)
                        }
                    }
                }
            }
        }
    }

    private fun registerAc8Tests() {
        given("AC8 DISCONNECT before authentication") {
            `when`("unauthenticated client sends DISCONNECT without receipt") {
                then("Session closed empty-body ERROR closes it without handler logs") {
                    verifyPreLoginDisconnectWithoutReceipt()
                }
            }
            `when`("unauthenticated client sends DISCONNECT with receipt") {
                then("RECEIPT with matching receipt-id arrives, no ERROR is sent, and no handler log is emitted") {
                    verifyPreLoginDisconnectWithReceipt()
                }
            }
            `when`("unauthenticated socket closes and server generates DISCONNECT") {
                then("ChatStompErrorHandler logs nothing at INFO or above") {
                    verifyServerGeneratedPreLoginDisconnect()
                }
            }
        }
    }

    private fun registerAc10Tests() {
        given("AC10 follow-up frame sent right after a refused login") {
            listOf(true, false).forEach { sameSocketMessage ->
                val delivery = if (sameSocketMessage) "same socket message" else "next socket message"
                `when`("a valid CONNECT follows a refused first CONNECT in the $delivery") {
                    then("only the first UNAUTHENTICATED ERROR arrives and no room is entered") {
                        verifyFollowUpAfterRefusedFirstLogin(sameSocketMessage, isConnectFollowUp = true)
                    }
                }
                `when`("a SEND follows a refused first CONNECT in the $delivery") {
                    then("only the first UNAUTHENTICATED ERROR arrives and no message is saved") {
                        verifyFollowUpAfterRefusedFirstLogin(sameSocketMessage, isConnectFollowUp = false)
                    }
                }
                `when`("another CONNECT follows a refused second CONNECT in the $delivery") {
                    then("only the first INVALID_INPUT_VALUE ERROR arrives and no other room is entered") {
                        verifyFollowUpAfterRefusedSecondLogin(sameSocketMessage, isConnectFollowUp = true)
                    }
                }
                `when`("a SEND follows a refused second CONNECT in the $delivery") {
                    then("only the first INVALID_INPUT_VALUE ERROR arrives and no message is saved") {
                        verifyFollowUpAfterRefusedSecondLogin(sameSocketMessage, isConnectFollowUp = false)
                    }
                }
            }
        }
    }

    private fun registerAc11EndToEndTests() {
        given("AC11 unparseable commands and unexpected login errors") {
            listOf(false, true).forEach { authenticated ->
                val state = if (authenticated) "authenticated" else "unauthenticated"
                `when`("$state client sends an unparseable command") {
                    then("ERROR(INTERNAL_SERVER_ERROR) closes the connection and logs ERROR") {
                        verifyUnknownCommandError(authenticated)
                    }
                }
            }
            `when`("CONNECT throws an unexpected IllegalStateException after Spring binds the session") {
                then("ERROR(INTERNAL_SERVER_ERROR) closes the connection and logs ERROR") {
                    verifyUnexpectedLoginException()
                }
            }
        }
    }

    private fun registerAc11HandlerBoundaryTests() {
        registerAc11InternalErrorBoundaryTests()
        registerAc11PreLoginBoundaryTests()
    }

    private fun registerAc11InternalErrorBoundaryTests() {
        given("AC11 direct ChatStompErrorHandler internal error boundaries") {
            `when`("a non-IllegalStateException arrives without simpSessionId") {
                then("it returns ERROR(INTERNAL_SERVER_ERROR) and logs ERROR") {
                    val message = buildCommandMessage(StompCommand.CONNECT, sessionId = null)
                    assertHandlerInternalError(message, RuntimeException(BOOM_MESSAGE))
                }
            }
            `when`("an IllegalStateException arrives with Spring simpSessionId set") {
                then("it returns ERROR(INTERNAL_SERVER_ERROR) and logs ERROR") {
                    val message = buildCommandMessage(StompCommand.CONNECT, sessionId = REAL_SESSION_ID)
                    assertHandlerInternalError(message, IllegalStateException(BOOM_MESSAGE))
                }
            }
            `when`("an IllegalStateException arrives with null clientMessage") {
                then("it returns ERROR(INTERNAL_SERVER_ERROR) and logs ERROR") {
                    assertHandlerInternalError(null, IllegalStateException(BOOM_MESSAGE))
                }
            }
            `when`("an IllegalStateException arrives for a non-heartbeat null-command message") {
                then("it returns ERROR(INTERNAL_SERVER_ERROR) and logs ERROR") {
                    verifyHandlerNonHeartbeatNullCommand()
                }
            }
        }
    }

    private fun registerAc11PreLoginBoundaryTests() {
        given("AC11 direct ChatStompErrorHandler pre-interceptor classification boundaries") {
            `when`("an IllegalStateException arrives with only a client-supplied native simpSessionId header") {
                then("it is still treated as refused before the interceptor and returns UNAUTHENTICATED") {
                    verifyNativeSessionIdCannotBypassPreCheck()
                }
            }
            `when`("an IllegalStateException arrives for a pre-login HEARTBEAT") {
                then("it returns null without logging at INFO or above") {
                    verifyHandlerHeartbeat()
                }
            }
            `when`("an IllegalStateException arrives for a pre-login DISCONNECT with receipt") {
                then("it returns RECEIPT with matching receipt-id without logging at INFO or above") {
                    verifyHandlerDisconnectWithReceipt()
                }
            }
            `when`("an IllegalStateException arrives for a pre-login DISCONNECT without receipt") {
                then("it returns Session closed empty-body ERROR without logging at INFO or above") {
                    verifyHandlerDisconnectWithoutReceipt()
                }
            }
        }
    }

    private fun registerAc12Tests() {
        given("AC12 full member chat lifecycle") {
            `when`("member connects, subscribes, sends, unsubscribes, and disconnects") {
                then("message is persisted, delivered, unsubscribe passes, and disconnect emits no rejection ERROR") {
                    verifyFullChatLifecycle()
                }
            }
        }
    }

    private fun verifyDuplicateLoginRejected(first: String, second: String, sameRoom: Boolean) {
        withErrorHandlerLogs { appender ->
            val data = chatTestDataHelper.createTestData()
            val otherRoomUuid = chatTestDataHelper.addRoomFor(data.userUuid)
            val targetRoomUuid = if (sameRoom) data.roomUuid else otherRoomUuid
            val client = connected(data.roomUuid, data.userUuid, first)

            client.send(connectFrame(second, targetRoomUuid, tokenOf(data.userUuid)))

            assertErrorResponse(client, ErrorCode.INVALID_INPUT_VALUE, listOf(ROOM_UUID_HEADER))
            if (!sameRoom) chatTestDataHelper.hasParticipant(otherRoomUuid, data.userUuid) shouldBe false
            appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
            appender.list.any { it.level == Level.INFO } shouldBe true
        }
    }

    private fun verifyDuplicateLoginDuringWrite(first: String, second: String) {
        val data = chatTestDataHelper.createTestData()
        val client = WireClient.open(port, clients)
        connectedWrite.arm()
        client.send(connectFrame(first, data.roomUuid, tokenOf(data.userUuid)))
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()

        client.send(connectFrame(second, data.roomUuid, tokenOf(data.userUuid)))

        assertErrorResponse(client, ErrorCode.INVALID_INPUT_VALUE, listOf(ROOM_UUID_HEADER))
        connectedWrite.overlapped shouldBe true
    }

    private fun verifyUnauthenticatedCommandRejected(command: String) {
        withErrorHandlerLogs { appender ->
            val data = chatTestDataHelper.createTestData()
            val client = WireClient.open(port, clients)
            client.send(unauthFrame(command, data.roomUuid))

            assertErrorResponse(client, ErrorCode.UNAUTHENTICATED, expectedValues = null)
            chatTestDataHelper.messageUuids().shouldBeEmpty()
            appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
            appender.list.any { it.level == Level.INFO } shouldBe true
        }
    }

    private fun verifyDisallowedCommandRejected(command: String, authenticated: Boolean) {
        val data = chatTestDataHelper.createTestData()
        val victimUuid = chatTestDataHelper.addMember(data.roomUuid, "vicAc7", MemberStatus.JOINED)
        val victim = connected(data.roomUuid, victimUuid)
        victim.send("SUBSCRIBE\nid:vic\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
        awaitRoomReady(victim, data.roomUuid)

        val actor = if (authenticated) connected(data.roomUuid, data.userUuid) else WireClient.open(port, clients)
        actor.send(disallowedFrame(command, data.roomUuid))

        assertErrorResponse(actor, ErrorCode.CHAT_COMMAND_NOT_ALLOWED, expectedValues = null)
        victim.awaitMatching(SILENCE_MILLIS) { it.contains(FORGED_MARKER) }.shouldBeNull()
    }

    private fun verifyPreLoginDisconnectWithoutReceipt() {
        withErrorHandlerLogs { appender ->
            val client = WireClient.open(port, clients)
            client.send("DISCONNECT\n\n$NUL")
            client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
            client.receivedFrames.filter { isRejectionError(it) }.shouldBeEmpty()
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyPreLoginDisconnectWithReceipt() {
        withErrorHandlerLogs { appender ->
            val client = WireClient.open(port, clients)
            client.send("DISCONNECT\nreceipt:$RECEIPT_ID\n\n$NUL")

            val receipt = client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("RECEIPT\n") }.shouldNotBeNull()
            receipt shouldContain "\nreceipt-id:$RECEIPT_ID\n"
            Thread.sleep(SILENCE_MILLIS)
            client.receivedFrames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()
            client.closeStatus.isDone shouldBe false
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
            client.close()
            client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
        }
    }

    private fun verifyServerGeneratedPreLoginDisconnect() {
        withErrorHandlerLogs { appender ->
            val client = WireClient.open(port, clients)
            client.close()
            client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
            Thread.sleep(SILENCE_MILLIS)
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyFollowUpAfterRefusedFirstLogin(sameSocketMessage: Boolean, isConnectFollowUp: Boolean) {
        val data = chatTestDataHelper.createTestData()
        val otherRoomUuid = chatTestDataHelper.addRoomFor(data.userUuid)
        val firstFrame = connectFrame(CONNECT_COMMAND, data.roomUuid, token = null)
        val followUp = followUpFrame(isConnectFollowUp, otherRoomUuid, data.roomUuid, tokenOf(data.userUuid))
        val client = WireClient.open(port, clients)

        sendFirstAndFollowUp(client, firstFrame, followUp, sameSocketMessage)

        assertSingleErrorAndClose(client, ErrorCode.UNAUTHENTICATED, expectedValues = null)
        chatTestDataHelper.hasParticipant(otherRoomUuid, data.userUuid) shouldBe false
        chatTestDataHelper.messageUuids().shouldBeEmpty()
    }

    private fun verifyFollowUpAfterRefusedSecondLogin(sameSocketMessage: Boolean, isConnectFollowUp: Boolean) {
        val data = chatTestDataHelper.createTestData()
        val roomB = chatTestDataHelper.addRoomFor(data.userUuid)
        val roomC = chatTestDataHelper.addRoomFor(data.userUuid)
        val token = tokenOf(data.userUuid)
        val client = connected(data.roomUuid, data.userUuid)
        client.clearFrames()

        val secondConnect = connectFrame(CONNECT_COMMAND, roomB, token)
        val followUp = followUpFrame(isConnectFollowUp, roomC, data.roomUuid, token)
        sendFirstAndFollowUp(client, secondConnect, followUp, sameSocketMessage)

        assertSingleErrorAndClose(client, ErrorCode.INVALID_INPUT_VALUE, listOf(ROOM_UUID_HEADER))
        chatTestDataHelper.hasParticipant(roomB, data.userUuid) shouldBe false
        chatTestDataHelper.hasParticipant(roomC, data.userUuid) shouldBe false
        chatTestDataHelper.messageUuids().shouldBeEmpty()
    }

    private fun verifyUnknownCommandError(authenticated: Boolean) {
        withErrorHandlerLogs { appender ->
            val data = chatTestDataHelper.createTestData()
            val client = if (authenticated) {
                connected(data.roomUuid, data.userUuid)
            } else {
                WireClient.open(port, clients)
            }
            client.send("$UNKNOWN_COMMAND\n\n$NUL")

            assertErrorResponse(client, ErrorCode.INTERNAL_SERVER_ERROR, emptyList())
            appender.list.any { it.level == Level.ERROR } shouldBe true
        }
    }

    private fun verifyUnexpectedLoginException() {
        withErrorHandlerLogs { appender ->
            val data = chatTestDataHelper.createTestData()
            Mockito.doThrow(IllegalStateException(BOOM_MESSAGE))
                .`when`(jwtProvider)
                .validateAccessTokenOrThrow(BOOM_TOKEN)
            val client = WireClient.open(port, clients)
            client.send(connectFrame(CONNECT_COMMAND, data.roomUuid, BOOM_TOKEN))

            assertErrorResponse(client, ErrorCode.INTERNAL_SERVER_ERROR, emptyList())
            appender.list.any { it.level == Level.ERROR } shouldBe true
        }
    }

    private fun verifyHandlerNonHeartbeatNullCommand() {
        val accessor = SimpMessageHeaderAccessor.create(SimpMessageType.OTHER)
        val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)
        assertHandlerInternalError(message, IllegalStateException(BOOM_MESSAGE))
    }

    private fun verifyNativeSessionIdCannotBypassPreCheck() {
        withErrorHandlerLogs { appender ->
            val accessor = StompHeaderAccessor.create(StompCommand.SEND)
            accessor.destination = SEND_DESTINATION
            accessor.setNativeHeader(SimpMessageHeaderAccessor.SESSION_ID_HEADER, FORGED_SESSION_ID)
            val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)

            val result = chatStompErrorHandler
                .handleClientMessageProcessingError(message, IllegalStateException(BOOM_MESSAGE))
                .shouldNotBeNull()

            assertMessageErrorCode(result, ErrorCode.UNAUTHENTICATED, expectedValues = null)
            appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
            appender.list.any { it.level == Level.INFO } shouldBe true
        }
    }

    private fun verifyHandlerHeartbeat() {
        withErrorHandlerLogs { appender ->
            val accessor = SimpMessageHeaderAccessor.create(SimpMessageType.HEARTBEAT)
            val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)

            val result = chatStompErrorHandler
                .handleClientMessageProcessingError(message, IllegalStateException(BOOM_MESSAGE))

            result.shouldBeNull()
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyHandlerDisconnectWithReceipt() {
        withErrorHandlerLogs { appender ->
            val accessor = StompHeaderAccessor.create(StompCommand.DISCONNECT)
            accessor.receipt = RECEIPT_ID
            val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)

            val result = chatStompErrorHandler
                .handleClientMessageProcessingError(message, IllegalStateException(BOOM_MESSAGE))
                .shouldNotBeNull()
            val resultAccessor = StompHeaderAccessor.wrap(result)
            resultAccessor.command shouldBe StompCommand.RECEIPT
            resultAccessor.receiptId shouldBe RECEIPT_ID
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyHandlerDisconnectWithoutReceipt() {
        withErrorHandlerLogs { appender ->
            val message = buildCommandMessage(StompCommand.DISCONNECT, sessionId = null)

            val result = chatStompErrorHandler
                .handleClientMessageProcessingError(message, IllegalStateException(BOOM_MESSAGE))
                .shouldNotBeNull()
            val resultAccessor = StompHeaderAccessor.wrap(result)
            resultAccessor.command shouldBe StompCommand.ERROR
            resultAccessor.message shouldBe SESSION_CLOSED_MESSAGE
            result.payload.isEmpty() shouldBe true
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyFullChatLifecycle() {
        val data = chatTestDataHelper.createTestData()
        val peerUuid = chatTestDataHelper.addMember(data.roomUuid, "peerAc12", MemberStatus.JOINED)
        val sender = connected(data.roomUuid, data.userUuid)
        val receiver = connected(data.roomUuid, peerUuid)

        sender.send("SUBSCRIBE\nid:room\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
        sender.send("SUBSCRIBE\nid:ev\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL")
        sender.send("SUBSCRIBE\nid:err\ndestination:$ERROR_QUEUE\n\n$NUL")
        receiver.send("SUBSCRIBE\nid:recv\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
        awaitRoomReady(receiver, data.roomUuid)

        sender.send(sendMessageFrame(data.roomUuid, LIFECYCLE_MESSAGE))
        receiver.awaitMatching(TIMEOUT_MILLIS) { it.contains(LIFECYCLE_MESSAGE) }.shouldNotBeNull()
        chatTestDataHelper.messageUuids().shouldHaveSize(1)

        sender.send("UNSUBSCRIBE\nid:room\n\n$NUL")
        sender.send("UNSUBSCRIBE\nid:ev\n\n$NUL")
        sender.send("UNSUBSCRIBE\nid:err\n\n$NUL")
        sender.send("DISCONNECT\n\n$NUL")
        sender.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
        sender.receivedFrames.filter { isRejectionError(it) }.shouldBeEmpty()
    }

    private fun assertHandlerInternalError(message: Message<ByteArray>?, ex: Throwable) {
        withErrorHandlerLogs { appender ->
            val result = chatStompErrorHandler.handleClientMessageProcessingError(message, ex).shouldNotBeNull()
            assertMessageErrorCode(result, ErrorCode.INTERNAL_SERVER_ERROR, emptyList())
            appender.list.any { it.level == Level.ERROR } shouldBe true
        }
    }

    private fun assertMessageErrorCode(
        message: Message<ByteArray>,
        errorCode: ErrorCode,
        expectedValues: List<String?>?,
    ) {
        val accessor = StompHeaderAccessor.wrap(message)
        accessor.command shouldBe StompCommand.ERROR
        accessor.message shouldBe errorCode.name
        val parsed = objectMapper.readValue(message.payload, Map::class.java)
        assertParsedErrorBody(parsed, errorCode, expectedValues)
    }

    private fun assertSingleErrorAndClose(
        client: WireClient,
        errorCode: ErrorCode,
        expectedValues: List<String?>?,
    ) {
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("ERROR\n") }.shouldNotBeNull()
        client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
        Thread.sleep(SILENCE_MILLIS)

        val recorded = client.receivedFrames.toList()
        val errors = recorded.filter { it.startsWith("ERROR\n") }
        errors.shouldHaveSize(1)
        recorded.filter { it.startsWith("CONNECTED\n") }.shouldBeEmpty()
        assertErrorFrameContent(errors.single(), errorCode, expectedValues)
    }

    private fun assertErrorResponse(
        client: WireClient,
        errorCode: ErrorCode,
        expectedValues: List<String?>?,
    ) {
        val error = client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("ERROR\n") }.shouldNotBeNull()
        assertErrorFrameContent(error, errorCode, expectedValues)
        client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
    }

    private fun assertErrorFrameContent(frame: String, errorCode: ErrorCode, expectedValues: List<String?>?) {
        frame shouldContain "\nmessage:${errorCode.name}\n"
        val json = frame.substringAfter("\n\n").trimEnd(NUL_CHAR)
        val parsed = objectMapper.readValue(json, Map::class.java)
        assertParsedErrorBody(parsed, errorCode, expectedValues)
    }

    private fun assertParsedErrorBody(parsed: Map<*, *>, errorCode: ErrorCode, expectedValues: List<String?>?) {
        parsed["status"] shouldBe errorCode.status.value()
        parsed["errorCode"] shouldBe errorCode.name
        parsed["message"] shouldBe errorCode.message
        if (expectedValues != null) parsed["values"] shouldBe expectedValues
    }

    private fun connected(roomUuid: UUID, userUuid: UUID, command: String = CONNECT_COMMAND): WireClient {
        val client = WireClient.open(port, clients)
        client.send(connectFrame(command, roomUuid, tokenOf(userUuid)))
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        return client
    }

    private fun sendFirstAndFollowUp(client: WireClient, first: String, followUp: String, sameMessage: Boolean) {
        if (sameMessage) {
            client.send("$first$followUp")
        } else {
            client.send(first)
            runCatching { client.send(followUp) }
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

    private fun buildCommandMessage(command: StompCommand, sessionId: String?): Message<ByteArray> {
        val accessor = StompHeaderAccessor.create(command)
        if (sessionId != null) accessor.sessionId = sessionId
        return MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)
    }

    private fun connectFrame(command: String, roomUuid: UUID, token: String?): String {
        val auth = token?.let { "Authorization:Bearer $it\n" } ?: ""
        return "$command\naccept-version:1.2\nhost:localhost\n$ROOM_UUID_HEADER:$roomUuid\n$auth\n$NUL"
    }

    private fun followUpFrame(
        isConnect: Boolean,
        connectRoomUuid: UUID,
        sendRoomUuid: UUID,
        token: String,
    ): String =
        if (isConnect) {
            connectFrame(CONNECT_COMMAND, connectRoomUuid, token)
        } else {
            sendMessageFrame(sendRoomUuid, FOLLOW_UP_MESSAGE)
        }

    private fun sendMessageFrame(roomUuid: UUID, message: String): String {
        val body = """{"$ROOM_UUID_HEADER":"$roomUuid","message":"$message"}"""
        return "SEND\ndestination:$SEND_DESTINATION\ncontent-type:application/json\n\n$body$NUL"
    }

    private fun isRejectionError(frame: String): Boolean {
        if (!frame.startsWith("ERROR\n")) return false
        val messageHeader = frame.substringBefore("\n\n")
            .lineSequence()
            .firstOrNull { it.startsWith("message:") }
            ?.removePrefix("message:")
        val body = frame.substringAfter("\n\n", "").trimEnd(NUL_CHAR)
        return messageHeader != SESSION_CLOSED_MESSAGE || body.isNotEmpty()
    }

    private fun tokenOf(userUuid: UUID): String = jwtProvider.generateAccessToken(userUuid, Role.USER)

    private companion object {
        const val NUL_CHAR = '\u0000'
        const val NUL = "\u0000"
        const val CONNECT_COMMAND = "CONNECT"
        const val STOMP_COMMAND = "STOMP"
        const val ROOM_UUID_HEADER = "roomUuid"
        const val SEND_DESTINATION = "/pub/chat/message"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val RECEIPT_ID = "rcpt-ac8"
        const val SESSION_CLOSED_MESSAGE = "Session closed."
        const val UNKNOWN_COMMAND = "NOT_A_STOMP_COMMAND"
        const val FORGED_MARKER = "forged-ac7"
        const val CONTROL_MARKER = "control-ready"
        const val LIFECYCLE_MESSAGE = "lifecycle-ac12"
        const val FOLLOW_UP_MESSAGE = "follow-up-ac10"
        const val BOOM_MESSAGE = "unexpected-login-failure"
        const val BOOM_TOKEN = "boom-token-ac11"
        const val REAL_SESSION_ID = "real-session-id"
        const val FORGED_SESSION_ID = "forged-session-id"
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val CONTROL_RETRY_MILLIS = 300L
        const val SILENCE_MILLIS = 500L

        val LOGIN_PAIRS = listOf(
            CONNECT_COMMAND to CONNECT_COMMAND,
            CONNECT_COMMAND to STOMP_COMMAND,
            STOMP_COMMAND to CONNECT_COMMAND,
            STOMP_COMMAND to STOMP_COMMAND,
        )
        val UNAUTH_COMMANDS = listOf("SUBSCRIBE", "UNSUBSCRIBE", "SEND", "ACK", "NACK")
        val DISALLOWED_COMMANDS = listOf("BEGIN", "COMMIT", "ABORT", "MESSAGE", "RECEIPT", "CONNECTED", "ERROR")

        fun unauthFrame(command: String, roomUuid: UUID): String = when (command) {
            "SUBSCRIBE" -> "SUBSCRIBE\nid:s1\ndestination:/sub/chat/room/$roomUuid\n\n$NUL"
            "UNSUBSCRIBE" -> "UNSUBSCRIBE\nid:u1\n\n$NUL"
            "SEND" -> {
                val body = """{"$ROOM_UUID_HEADER":"$roomUuid","message":"unauth-ac6"}"""
                "SEND\ndestination:$SEND_DESTINATION\ncontent-type:application/json\n\n$body$NUL"
            }
            "ACK" -> "ACK\nid:a1\n\n$NUL"
            else -> "NACK\nid:n1\n\n$NUL"
        }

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
