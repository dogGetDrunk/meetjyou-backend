## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1 | Runtime library versions (default Gradle build, no `-P` overrides) | Spring Boot `3.5.16`; `tomcat-embed-core`, `tomcat-embed-el`, `tomcat-embed-websocket` all `10.1.63` | Any other Spring Boot version (e.g. `3.4.1`); any Tomcat module at another version (e.g. `10.1.34`, `10.1.55`) |
| AC2 | Full Gradle gate (`./gradlew test build`) | All existing + new tests pass with zero skipped tests and unchanged expectations | Any test failure, deletion, or skip (enforced by gate and `build.gradle.kts` skipped-test guard) |
| AC3 | Empty MySQL migration (`./gradlew dockerTest`) | All Flyway migrations apply cleanly on an empty MySQL database and all dockerTests pass | Migration failure or dockerTest failure |
| AC4 | Second login frame pair & target room on connected session | Not applicable (all duplicate logins are rejected) | (`CONNECT`→`CONNECT`, `CONNECT`→`STOMP`, `STOMP`→`CONNECT`, `STOMP`→`STOMP`) × (`same room`, `different room`) → `ERROR(INVALID_INPUT_VALUE, values=["roomUuid"])` + close |
| AC5 | Second login arriving while server writes `CONNECTED` | Single login completes normally | Duplicate `CONNECT` / `STOMP` (same or different room) overlapping `CONNECTED` write → `ERROR(INVALID_INPUT_VALUE, values=["roomUuid"])` + close |
| AC6 | Commands requiring login sent before login | Not applicable | Each of `SUBSCRIBE`, `UNSUBSCRIBE`, `SEND`, `ACK`, `NACK` → `ERROR(UNAUTHENTICATED)` + close, no message persisted |
| AC7 | Non-allowlisted STOMP commands | Allowlisted commands handled by their own rules (AC4–AC6, AC8, AC9, AC12) | Each of `BEGIN`, `COMMIT`, `ABORT`, `MESSAGE`, `RECEIPT`, `CONNECTED`, `ERROR` both before and after login → `ERROR(CHAT_COMMAND_NOT_ALLOWED)` + close, nothing delivered to room subscribers |
| AC8 | Pre-login `DISCONNECT` source & `receipt` header | Client `DISCONNECT` without `receipt` (empty-body `ERROR` with `message:Session closed.` + close, no handler log); client `DISCONNECT` with `receipt` (`RECEIPT` with matching `receipt-id`, left open without `ERROR`, no handler log); server-generated `DISCONNECT` on socket close (no handler log) | Any rejection `ErrorResponse` or `ChatStompErrorHandler` log >= `INFO` |
| AC9 | Heartbeat frames (`SimpMessageType.HEARTBEAT`) | Pre-login heartbeats only (no `ERROR`, no handler log, closed at connect timeout with `1008 CONNECT_TIMEOUT`); post-login heartbeats (connection stays open past connect timeout, subsequent `SEND` works) | `ERROR` frame emitted on heartbeat, handler log >= `INFO`, premature close, or pre-login heartbeat preventing timeout close |
| AC10 | Follow-up frame right after refused login | Not applicable | Refused 1st login (`UNAUTHENTICATED`) or refused 2nd login (`INVALID_INPUT_VALUE`) × follow-up frame (`CONNECT` or `SEND`) × delivery (`same WebSocket message`, `next WebSocket message`) → only the first `ERROR`, no `CONNECTED`, connection closed, no room entered, no message persisted |
| AC11 | Unparseable frame & unexpected error & pre-interceptor classification | Pre-interceptor refusal: `IllegalStateException` itself + non-null `clientMessage` + `SimpMessageHeaderAccessor.getSessionId(headers) == null` (even if client supplied native `simpSessionId` header) | Unknown STOMP command (before/after login); unexpected `IllegalStateException` during login (with Spring `simpSessionId`); non-`IllegalStateException` without `simpSessionId`; `clientMessage == null`; `command == null` with non-`HEARTBEAT` message type → all stay `INTERNAL_SERVER_ERROR` + `ERROR` log |
| AC12 | Full authenticated chat lifecycle | `CONNECT` → `SUBSCRIBE` (room, events, error queue) → `SEND` (persisted + delivered) → `UNSUBSCRIBE` → `DISCONNECT` (no rejection `ERROR`, clean close) | Any rejection `ERROR`, missing persistence/delivery, or failed close |
| AC13 | Flyway history upgrade validation (Flyway 10.20.1 → 11.7.2) | History rows matching frozen Flyway 10.20.1 TSV (`version`, `description`, `script`, `checksum`; newer migrations untouched) → validate passes, `migrate()` executes 0 migrations, history unchanged | Any TSV row missing/duplicated or mismatching `description`/`script`, or any altered checksum → validation fails |
| AC14 | Framework-rejected HTTP requests | Not applicable | Unknown path (authenticated) → `404 NOT_FOUND`; unsupported method on existing path (authenticated) → `405 METHOD_NOT_ALLOWED`; broken JSON on public POST → `400 INVALID_INPUT_VALUE`; malformed UUID path variable (authenticated) → `400 INVALID_INPUT_VALUE`; private path without token → `401 MISSING_AUTHORIZATION_HEADER` |

### Boundary value analysis

| Case | Ordered dimension | Below boundary | At boundary | Above boundary |
|---|---|---|---|---|
| AC1 | Tomcat version (`10.1.63`) | `10.1.55` (Boot 3.5.16 default), `10.1.34` (Boot 3.4.1 default) | `10.1.63` (exact jar names and `ServerInfo.getServerNumber()` matching `10.1.63` / `10.1.63.0`) | Any newer version rejected unless matching exact `10.1.63` requirement |
| AC9 | Pre-login connect timeout (configured `1s`) | Before `1s`: heartbeats receive no `ERROR` and socket may remain open | At/after `1s`: server closes with `1008` and reason `CONNECT_TIMEOUT` | Post-login past `1.5s`: connection remains open and usable for `SEND` |
| AC10 | Error frames emitted per refused connection | `0` errors (would hide refusal) | Exactly `1` error (the first refusal) | `>= 2` errors (forbidden by AC10) |
| AC13 | TSV row matching against `flyway_schema_history` | `0` matching rows (missing migration) | Exactly `1` matching row per TSV row (64 rows total; newer versions kept untouched) | `>= 2` matching rows (ambiguous version) |

### Decision table testing

#### Pre-interceptor STOMP refusal classification (`ChatStompErrorHandler`, AC4–AC11)

| `ex` is `IllegalStateException` | `clientMessage != null` | Spring `simpSessionId == null` | Command / message type | `receipt` header | Expected result | Log by handler |
|---|---|---|---|---|---|---|
| Yes | Yes | Yes (incl. forged native `simpSessionId`) | `CONNECT` or `STOMP` | any | `ERROR` `INVALID_INPUT_VALUE` (`values=["roomUuid"]`), close | `INFO` |
| Yes | Yes | Yes (incl. forged native `simpSessionId`) | `SUBSCRIBE`, `UNSUBSCRIBE`, `SEND`, `ACK`, `NACK` | any | `ERROR` `UNAUTHENTICATED`, close | `INFO` |
| Yes | Yes | Yes | Any other STOMP command | any | `ERROR` `CHAT_COMMAND_NOT_ALLOWED`, close | `INFO` |
| Yes | Yes | Yes | `DISCONNECT` | absent | `ERROR` `message:Session closed.`, empty body, close | none |
| Yes | Yes | Yes | `DISCONNECT` | present | `RECEIPT` with matching `receipt-id`, left open | none |
| Yes | Yes | Yes | `command == null`, type `HEARTBEAT` | any | `null` (nothing sent, left open until `1008`) | none |
| Yes | Yes | Yes | `command == null`, type != `HEARTBEAT` | any | `ERROR` `INTERNAL_SERVER_ERROR`, close | `ERROR` |
| Yes | Yes | No | any | any | `ERROR` `INTERNAL_SERVER_ERROR`, close | `ERROR` |
| Yes | No | n/a | unparseable frame | any | `ERROR` `INTERNAL_SERVER_ERROR`, close | `ERROR` |
| No (`RuntimeException`) | Yes | Yes | any | any | `ERROR` `INTERNAL_SERVER_ERROR`, close | `ERROR` |

### State transition testing

| Current state | Event | Allowed? | Next state & outcome |
|---|---|---|---|
| `UNAUTHENTICATED` | Valid `CONNECT` / `STOMP` | Yes | `CONNECTED` (bound to room A); `CONNECTED` frame sent; participant recorded |
| `UNAUTHENTICATED` | Heartbeat (`\n`) | Yes | `UNAUTHENTICATED`; no `ERROR`; closes `1008 CONNECT_TIMEOUT` at timeout |
| `UNAUTHENTICATED` | `DISCONNECT` (no `receipt`) | Yes | `CLOSING` / `CLOSED`; empty-body `ERROR` `message:Session closed.`, no handler log |
| `UNAUTHENTICATED` | `DISCONNECT` (with `receipt`) | Yes | Remains `UNAUTHENTICATED` until client close or `1008` timeout; `RECEIPT` sent, no handler log |
| `UNAUTHENTICATED` | Server-generated `DISCONNECT` on socket close | Yes | `CLOSED`; no handler log |
| `UNAUTHENTICATED` | `SUBSCRIBE` / `UNSUBSCRIBE` / `SEND` / `ACK` / `NACK` | No | `CLOSED`; `ERROR(UNAUTHENTICATED)`, no message saved |
| `UNAUTHENTICATED` | Disallowed STOMP command | No | `CLOSED`; `ERROR(CHAT_COMMAND_NOT_ALLOWED)`, nothing delivered |
| `UNAUTHENTICATED` | Refused `CONNECT` + follow-up `CONNECT` / `SEND` (same or next message) | No | `CLOSED`; only first `ERROR`, no `CONNECTED`, no participant row, no message saved |
| `CONNECTED(room A)` | `SUBSCRIBE` → `SEND` → `UNSUBSCRIBE` → `DISCONNECT` | Yes | `CLOSED`; message persisted and delivered, no rejection `ERROR` |
| `CONNECTED(room A)` | Heartbeat (`\n`) | Yes | `CONNECTED(room A)`; remains open past connect timeout |
| `CONNECTED(room A)` | `CONNECT` / `STOMP` (same or other room, normal or overlapping `CONNECTED` write) | No | `CLOSED`; `ERROR(INVALID_INPUT_VALUE, values=["roomUuid"])`, room B not entered |
| `CONNECTED(room A)` | Disallowed STOMP command | No | `CLOSED`; `ERROR(CHAT_COMMAND_NOT_ALLOWED)`, nothing delivered |
| `CONNECTED(room A)` | Refused 2nd `CONNECT` + follow-up `CONNECT` / `SEND` (same or next message) | No | `CLOSED`; only first `ERROR`, no extra `CONNECTED`, no room B/C entered, no message saved |
| `CONNECTED(room A)` | Unexpected `IllegalStateException` during login | No | `CLOSED`; `ERROR(INTERNAL_SERVER_ERROR)`, `ERROR` logged |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/FrameworkUpgradeVersionAcceptanceTest.kt`
Cases: AC1, AC2

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import org.apache.catalina.util.ServerInfo
import org.apache.el.ExpressionFactoryImpl
import org.apache.tomcat.websocket.server.WsServerContainer
import org.springframework.boot.SpringBootVersion
import java.io.File

/**
 * Verifies AC1 runtime dependency versions without any -P override.
 * AC2 (full suite pass with unchanged expectations and zero skipped/deleted tests) is enforced by
 * running the `./gradlew test build` gate alongside the skipped-test guard in build.gradle.kts.
 */
class FrameworkUpgradeVersionAcceptanceTest : BehaviorSpec({

    given("AC1 default runtime classpath without -P overrides") {
        `when`("Spring Boot version is read at runtime") {
            then("it is 3.5.16") {
                SpringBootVersion.getVersion() shouldBe EXPECTED_SPRING_BOOT_VERSION
            }
        }

        `when`("Tomcat ServerInfo version is read at runtime") {
            then("it matches 10.1.63") {
                ServerInfo.getServerNumber() shouldMatch EXPECTED_TOMCAT_NUMBER_PATTERN
            }
        }

        TOMCAT_MODULES.forEach { (moduleName, anchorClass) ->
            `when`("the loaded jar of $moduleName is inspected") {
                then("it is $moduleName-$EXPECTED_TOMCAT_VERSION.jar") {
                    loadedJarName(anchorClass) shouldBe "$moduleName-$EXPECTED_TOMCAT_VERSION.jar"
                }
            }
        }
    }
})

private const val EXPECTED_SPRING_BOOT_VERSION = "3.5.16"
private const val EXPECTED_TOMCAT_VERSION = "10.1.63"
private val EXPECTED_TOMCAT_NUMBER_PATTERN = Regex("""^10\.1\.63(\.0)?$""")

private val TOMCAT_MODULES: List<Pair<String, Class<*>>> = listOf(
    "tomcat-embed-core" to ServerInfo::class.java,
    "tomcat-embed-el" to ExpressionFactoryImpl::class.java,
    "tomcat-embed-websocket" to WsServerContainer::class.java,
)

private fun loadedJarName(clazz: Class<*>): String =
    File(clazz.protectionDomain.codeSource.location.toURI()).name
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
                    withErrorHandlerLogs { appender ->
                        val client = WireClient.open(port, clients)
                        client.send("DISCONNECT\n\n$NUL")
                        client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                        client.frames.filter { isRejectionError(it) }.shouldBeEmpty()
                        appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
                    }
                }
            }
            `when`("unauthenticated client sends DISCONNECT with receipt") {
                then("RECEIPT with matching receipt-id arrives, no ERROR is sent, and no handler log is emitted") {
                    verifyPreLoginDisconnectWithReceipt()
                }
            }
            `when`("unauthenticated socket closes and server generates DISCONNECT") {
                then("ChatStompErrorHandler logs nothing at INFO or above") {
                    withErrorHandlerLogs { appender ->
                        val client = WireClient.open(port, clients)
                        client.close()
                        client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                        Thread.sleep(SILENCE_MILLIS)
                        appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
                    }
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
        given("AC11 direct ChatStompErrorHandler pre-interceptor classification boundaries") {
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
                    val accessor = SimpMessageHeaderAccessor.create(SimpMessageType.OTHER)
                    val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)
                    assertHandlerInternalError(message, IllegalStateException(BOOM_MESSAGE))
                }
            }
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

    private fun verifyPreLoginDisconnectWithReceipt() {
        withErrorHandlerLogs { appender ->
            val client = WireClient.open(port, clients)
            client.send("DISCONNECT\nreceipt:$RECEIPT_ID\n\n$NUL")

            val receipt = client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("RECEIPT\n") }.shouldNotBeNull()
            receipt shouldContain "\nreceipt-id:$RECEIPT_ID\n"
            client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
            client.closeStatus.isDone shouldBe false
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
            client.close()
            client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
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
        client.frames.clear()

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
            val client = if (authenticated) connected(data.roomUuid, data.userUuid) else WireClient.open(port, clients)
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
        sender.frames.filter { isRejectionError(it) }.shouldBeEmpty()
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

        val errors = client.frames.filter { it.startsWith("ERROR\n") }
        errors.shouldHaveSize(1)
        client.frames.filter { it.startsWith("CONNECTED\n") }.shouldBeEmpty()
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

    private fun followUpFrame(isConnect: Boolean, connectRoomUuid: UUID, sendRoomUuid: UUID, token: String): String =
        if (isConnect) connectFrame(CONNECT_COMMAND, connectRoomUuid, token) else sendMessageFrame(sendRoomUuid, FOLLOW_UP_MESSAGE)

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

        given("AC9 heartbeats before authentication") {
            `when`("client sends only heartbeats until the connect timeout") {
                then("it receives no ERROR, handler logs nothing, and server closes with 1008 CONNECT_TIMEOUT") {
                    withErrorHandlerLogs { appender ->
                        val client = WireClient.open(port, clients)
                        sendHeartbeatsUntilClosed(client)

                        val status = client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
                        status.code shouldBe CloseStatus.POLICY_VIOLATION.code
                        status.reason shouldBe CONNECT_TIMEOUT_REASON
                        client.frames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()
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
                        client.frames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()
                        appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
                        val body = """{"roomUuid":"${data.roomUuid}","message":"$AFTER_HEARTBEAT_MESSAGE"}"""
                        client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                        client.awaitMatching(TIMEOUT_MILLIS) { it.contains(AFTER_HEARTBEAT_MESSAGE) }.shouldNotBeNull()
                    }
                }
            }
        }
    }

    private fun connected(roomUuid: UUID, userUuid: UUID): WireClient {
        val client = WireClient.open(port, clients)
        val token = jwtProvider.generateAccessToken(userUuid, Role.USER)
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nroomUuid:$roomUuid\nAuthorization:Bearer $token\n\n$NUL")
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/HttpFrameworkErrorAcceptanceTest.kt`
Cases: AC14

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class HttpFrameworkErrorAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val httpClient: HttpClient = HttpClient.newHttpClient()
    private val createdUsers = mutableListOf<User>()

    init {
        extensions(SpringExtension())

        afterEach {
            createdUsers.forEach { userRepository.delete(it) }
            createdUsers.clear()
        }

        given("AC14 framework-rejected HTTP requests over real embedded Tomcat") {
            `when`("an authenticated request hits an unknown path") {
                then("it returns 404 NOT_FOUND with the full pre-upgrade ErrorResponse body") {
                    val response = send("GET", UNKNOWN_PATH, token = createActiveUserToken())
                    assertErrorResponse(response, ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.message)
                }
            }

            `when`("an authenticated request uses an unsupported HTTP method on an existing path") {
                then("it returns 405 METHOD_NOT_ALLOWED with the full pre-upgrade ErrorResponse body") {
                    val response = send("PATCH", POSTS_PATH, token = createActiveUserToken())
                    assertErrorResponse(
                        response,
                        ErrorCode.METHOD_NOT_ALLOWED,
                        HttpStatus.METHOD_NOT_ALLOWED.reasonPhrase,
                    )
                }
            }

            `when`("a public POST sends broken JSON") {
                then("it returns 400 INVALID_INPUT_VALUE with the full pre-upgrade ErrorResponse body") {
                    val response = send("POST", PUBLIC_LOGOUT_PATH, body = BROKEN_JSON, token = null)
                    assertErrorResponse(
                        response,
                        ErrorCode.INVALID_INPUT_VALUE,
                        HttpStatus.BAD_REQUEST.reasonPhrase,
                    )
                }
            }

            `when`("an authenticated request passes a malformed UUID in a path variable") {
                then("it returns 400 INVALID_INPUT_VALUE with the full pre-upgrade ErrorResponse body") {
                    val response = send("GET", MALFORMED_UUID_PATH, token = createActiveUserToken())
                    assertErrorResponse(
                        response,
                        ErrorCode.INVALID_INPUT_VALUE,
                        HttpStatus.BAD_REQUEST.reasonPhrase,
                    )
                }
            }

            `when`("an unauthenticated request hits a private path without a token") {
                then("it returns 401 MISSING_AUTHORIZATION_HEADER with the full pre-upgrade ErrorResponse body") {
                    val response = send("GET", POSTS_PATH, token = null)
                    assertErrorResponse(
                        response,
                        ErrorCode.MISSING_AUTHORIZATION_HEADER,
                        ErrorCode.MISSING_AUTHORIZATION_HEADER.message,
                    )
                }
            }
        }
    }

    private fun createActiveUserToken(): String {
        val suffix = UUID.randomUUID().toString().take(NICKNAME_SUFFIX_LENGTH)
        val user = userRepository.save(
            User(
                email = "ht-$suffix@example.com",
                nickname = "ht$suffix",
                authProvider = AuthProvider.KAKAO,
                externalId = "ext-ht-$suffix",
            ),
        )
        createdUsers.add(user)
        return jwtProvider.generateAccessToken(user.uuid, Role.USER)
    }

    private fun send(
        method: String,
        path: String,
        token: String?,
        body: String? = null,
    ): HttpResponse<String> {
        val builder = HttpRequest.newBuilder().uri(URI.create("http://localhost:$port$path"))
        if (token != null) builder.header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        if (body != null) {
            builder.header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            builder.method(method, HttpRequest.BodyPublishers.ofString(body))
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody())
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
    }

    private fun assertErrorResponse(
        response: HttpResponse<String>,
        errorCode: ErrorCode,
        expectedMessage: String,
    ) {
        response.statusCode() shouldBe errorCode.status.value()
        response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElse("") shouldStartWith
            MediaType.APPLICATION_JSON_VALUE
        val parsed = objectMapper.readValue(response.body(), Map::class.java)
        parsed["status"] shouldBe errorCode.status.value()
        parsed["errorCode"] shouldBe errorCode.name
        parsed["message"] shouldBe expectedMessage
        parsed.containsKey("values") shouldBe true
        parsed["values"] shouldBe emptyList<String?>()
    }

    private companion object {
        const val UNKNOWN_PATH = "/api/v1/nonexistent-ac14"
        const val POSTS_PATH = "/api/v1/posts"
        const val MALFORMED_UUID_PATH = "/api/v1/posts/not-a-uuid"
        const val PUBLIC_LOGOUT_PATH = "/api/v1/auth/logout"
        const val BROKEN_JSON = "{broken"
        const val NICKNAME_SUFFIX_LENGTH = 8
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/FlywayHistoryUpgradeAcceptanceDockerTest.kt`
Cases: AC3, AC13

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.support.MySqlDatabase
import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.flywaydb.core.Flyway
import java.sql.DriverManager

class FlywayHistoryUpgradeAcceptanceDockerTest : BehaviorSpec({

    given("AC3 and AC13 MySQL database migrated with Flyway 10.20.1 history checksums") {
        `when`("the upgraded Flyway validates and migrates it") {
            then("every TSV row matches one history row, validation succeeds, 0 migrations run, and history stays unchanged") {
                val db = SharedMySql.newMigratedDatabase()
                val legacyRows = loadLegacyHistoryFixture()
                applyLegacyChecksums(db, legacyRows)
                val beforeHistory = readHistorySnapshot(db)
                val flyway = appConfiguredFlyway(db)

                val validation = flyway.validateWithResult()
                validation.validationSuccessful shouldBe true
                validation.invalidMigrations.shouldBeEmpty()

                val migration = flyway.migrate()
                migration.success shouldBe true
                migration.migrationsExecuted shouldBe 0
                migration.migrations.shouldBeEmpty()
                readHistorySnapshot(db) shouldBe beforeHistory
            }
        }

        `when`("one checksum in flyway_schema_history differs from the frozen Flyway 10.20.1 checksum") {
            then("validation rejects the mismatch instead of passing vacuously") {
                val db = SharedMySql.newMigratedDatabase()
                val legacyRows = loadLegacyHistoryFixture()
                applyLegacyChecksums(db, legacyRows)
                val target = legacyRows.first()
                updateChecksum(db, target.version, target.checksum + 1)

                val validation = appConfiguredFlyway(db).validateWithResult()
                validation.validationSuccessful shouldBe false
                validation.invalidMigrations.shouldNotBeEmpty()
            }
        }
    }
})

private const val FIXTURE_RESOURCE = "/flyway/history-flyway-10.20.1.tsv"
private const val EXPECTED_FIXTURE_ROWS = 64
private const val EXPECTED_COLUMNS = 4
private const val TAB = '\t'
private const val MIGRATION_LOCATION = "classpath:db/migration"
private const val BASELINE_VERSION = "1"
private const val SELECT_HISTORY_SQL =
    "SELECT installed_rank, version, description, script, checksum, success " +
        "FROM flyway_schema_history ORDER BY installed_rank"
private const val UPDATE_CHECKSUM_SQL = "UPDATE flyway_schema_history SET checksum = ? WHERE version = ?"

private data class LegacyHistoryRow(
    val version: String,
    val description: String,
    val script: String,
    val checksum: Int,
)

private data class HistorySnapshotRow(
    val installedRank: Int,
    val version: String?,
    val description: String,
    val script: String,
    val checksum: Int?,
    val success: Boolean,
)

private fun loadLegacyHistoryFixture(): List<LegacyHistoryRow> {
    val stream = FlywayHistoryUpgradeAcceptanceDockerTest::class.java.getResourceAsStream(FIXTURE_RESOURCE)
        .shouldNotBeNull()
    val rows = stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
        lines.filter { it.isNotBlank() }.map { parseFixtureRow(it) }.toList()
    }
    rows.shouldHaveSize(EXPECTED_FIXTURE_ROWS)
    rows.map { it.version }.toSet().shouldHaveSize(EXPECTED_FIXTURE_ROWS)
    return rows
}

private fun parseFixtureRow(line: String): LegacyHistoryRow {
    val parts = line.split(TAB)
    parts.shouldHaveSize(EXPECTED_COLUMNS)
    return LegacyHistoryRow(
        version = parts[0],
        description = parts[1],
        script = parts[2],
        checksum = parts[3].toInt(),
    )
}

private fun applyLegacyChecksums(db: MySqlDatabase, legacyRows: List<LegacyHistoryRow>) {
    val currentByVersion = readHistorySnapshot(db).filter { it.version != null }.groupBy { it.version }
    legacyRows.forEach { legacy ->
        val matches = currentByVersion[legacy.version].orEmpty()
        matches.shouldHaveSize(1)
        val match = matches.single()
        match.description shouldBe legacy.description
        match.script shouldBe legacy.script
        match.success shouldBe true
        updateChecksum(db, legacy.version, legacy.checksum)
    }
}

private fun updateChecksum(db: MySqlDatabase, version: String, checksum: Int) {
    DriverManager.getConnection(db.jdbcUrl, db.username, db.password).use { connection ->
        connection.prepareStatement(UPDATE_CHECKSUM_SQL).use { statement ->
            statement.setInt(1, checksum)
            statement.setString(2, version)
            statement.executeUpdate() shouldBe 1
        }
    }
}

private fun readHistorySnapshot(db: MySqlDatabase): List<HistorySnapshotRow> =
    DriverManager.getConnection(db.jdbcUrl, db.username, db.password).use { connection ->
        connection.createStatement().use { statement ->
            statement.executeQuery(SELECT_HISTORY_SQL).use { rs ->
                generateSequence {
                    if (!rs.next()) return@generateSequence null
                    val checksumValue = rs.getInt("checksum")
                    val checksum = if (rs.wasNull()) null else checksumValue
                    HistorySnapshotRow(
                        installedRank = rs.getInt("installed_rank"),
                        version = rs.getString("version"),
                        description = rs.getString("description"),
                        script = rs.getString("script"),
                        checksum = checksum,
                        success = rs.getBoolean("success"),
                    )
                }.toList()
            }
        }
    }

private fun appConfiguredFlyway(db: MySqlDatabase): Flyway =
    Flyway.configure()
        .dataSource(db.jdbcUrl, db.username, db.password)
        .locations(MIGRATION_LOCATION)
        .baselineOnMigrate(true)
        .baselineVersion(BASELINE_VERSION)
        .load()
```

## Questions

- Q1: In `spec.md` REQ-005, the text states that full error body comparison checks `the message of that ErrorCode`, while also requiring the same status and `ErrorResponse` body as before the upgrade (matching `intent.md` AC14) and passing both before and after the version change. Before the upgrade, `GlobalExceptionHandler.handleExceptionInternal` constructs the response body with `httpStatus.reasonPhrase` (not `ErrorCode.message`) for the three built-in Spring MVC exception rows (405 unsupported method, 400 unreadable JSON body, and 400 malformed path UUID), whereas the 404 (`handleNoResourceFoundException`) and 401 (`SecurityConfig` `authenticationEntryPoint`) rows use `ErrorCode.message`. Should `spec.md` REQ-005 be updated to specify `HttpStatus.reasonPhrase` for those three `handleExceptionInternal` rows so pre-upgrade behavior is preserved?
