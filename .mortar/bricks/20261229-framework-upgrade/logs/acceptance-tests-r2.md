## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid / Expected partition | Invalid / Rejected partition | Test / Verification |
|---|---|---|---|---|
| AC1 | Runtime dependency versions (no `-P` overrides) | Spring Boot `3.5.16`; `tomcat-embed-core`, `tomcat-embed-el`, `tomcat-embed-websocket` all `10.1.63` | Any other Boot or Tomcat version | `FrameworkUpgradeVersionAcceptanceTest.kt` (unchanged locked file) |
| AC2 | Existing unit/integration/convention suites | Full `./gradlew test build` passes with zero skipped/deleted tests and unchanged expectations | Any failure, skipped test, or changed expectation | Gate command `./gradlew test build` |
| AC3 | Clean MySQL migration & dockerTest | All migrations apply cleanly and dockerTest passes | Any migration or dockerTest failure | `FlywayHistoryUpgradeAcceptanceDockerTest.kt` + CI dockerTest |
| AC4 | Duplicate login command pair & target room | Not applicable (always rejected) | `(CONNECT/STOMP) -> (CONNECT/STOMP)` on same room or different room -> `ERROR(INVALID_INPUT_VALUE, values=[roomUuid])`, close, no rebind | `ChatUpgradeFrameGuardAcceptanceTest.kt` |
| AC5 | Duplicate login timing | Not applicable (always rejected) | Second `CONNECT`/`STOMP` overlapping server `CONNECTED` write -> `ERROR(INVALID_INPUT_VALUE, values=[roomUuid])`, close | `ChatUpgradeFrameGuardAcceptanceTest.kt` |
| AC6 | Pre-login session commands | Not applicable (always rejected) | `SUBSCRIBE`, `UNSUBSCRIBE`, `SEND`, `ACK`, `NACK` before login -> `ERROR(UNAUTHENTICATED)`, close, no persisted message | `ChatUpgradeFrameGuardAcceptanceTest.kt` |
| AC7 | Non-allowlisted STOMP commands | Not applicable (always rejected) | `BEGIN`, `COMMIT`, `ABORT`, `MESSAGE`, `RECEIPT`, `CONNECTED`, `ERROR` (unauthenticated & authenticated) -> `ERROR(CHAT_COMMAND_NOT_ALLOWED)`, close, nothing delivered to subscribers | `ChatUpgradeFrameGuardAcceptanceTest.kt` |
| AC8 | Pre-login `DISCONNECT` source & receipt | Client `DISCONNECT` without `receipt` (empty-body `Session closed.` close), client `DISCONNECT` with `receipt` (`RECEIPT` with matching `receipt-id`, no `ERROR`), server-generated `DISCONNECT` on socket close (no INFO+ handler log) | Rejection `ERROR` or handler INFO+ log | `ChatUpgradeFrameGuardAcceptanceTest.kt` |
| AC9 | Heartbeat auth state | Authenticated heartbeat keeps connection open and `SEND` still works | Unauthenticated heartbeats receive no `ERROR`, emit no handler log, and close at `connect-timeout` with `1008 CONNECT_TIMEOUT` | `ChatHeartbeatUpgradeAcceptanceTest.kt` |
| AC10 | Follow-up frame after refused login | Not applicable (only first refusal returned) | Valid `CONNECT` or `SEND` sent in same or next socket message after refused first or second `CONNECT` -> single first `ERROR`, close, no room entered, no message saved | `ChatUpgradeFrameGuardAcceptanceTest.kt` |
| AC11 | Failure classification | Parse/unknown command (unauth & auth), unexpected `IllegalStateException` after Spring session binding, non-`IllegalStateException` without `simpSessionId`, `null` `clientMessage`, non-heartbeat `command == null` -> `ERROR(INTERNAL_SERVER_ERROR)` + ERROR log | Client-supplied native `simpSessionId` header still classified as pre-interceptor refusal (`UNAUTHENTICATED`); pre-login `HEARTBEAT` / `DISCONNECT` handled without INFO+ log | `ChatUpgradeFrameGuardAcceptanceTest.kt` |
| AC12 | Full authenticated chat lifecycle | `CONNECT` -> `SUBSCRIBE` -> `SEND` -> `UNSUBSCRIBE` -> `DISCONNECT` succeeds with message persisted and delivered | Any rejection `ERROR` or lost message | `ChatUpgradeFrameGuardAcceptanceTest.kt` |
| AC13 | Flyway 10.20.1 history on Flyway 11 | All 64 frozen TSV rows match `(version, description, script)` 1:1; validate succeeds; `migrate()` executes 0 migrations and leaves history unchanged | One checksum differs from frozen Flyway 10.20.1 checksum -> `validateWithResult().validationSuccessful == false` | `FlywayHistoryUpgradeAcceptanceDockerTest.kt` |
| AC14 | Framework-rejected HTTP requests | Unknown path (404 `NOT_FOUND`), unsupported method (405 `METHOD_NOT_ALLOWED`), broken JSON on public POST (400 `INVALID_INPUT_VALUE`), malformed UUID path var (400 `INVALID_INPUT_VALUE`), private path without token (401 `MISSING_AUTHORIZATION_HEADER`) | Status, content-type, or `ErrorResponse` body (`status`, `errorCode`, `message`, `values`) drift | `HttpFrameworkErrorAcceptanceTest.kt` (unchanged locked file) |

### Boundary value analysis

| Case | Ordered dimension | Boundary values tested |
|---|---|---|
| AC5 | Second login arrival relative to `CONNECTED` write | Overlapping while `CONNECTED` is actively written (`ConnectedWriteHold.overlapped == true`) |
| AC9 | Heartbeat duration relative to `connect-timeout` (`1s`) | Unauthenticated: heartbeats sent past `1s` up to `4s` until `1008 CONNECT_TIMEOUT`; Authenticated: heartbeats sent for `1.5s` (past `1s`) while session stays open |
| AC10 | Delivery spacing of follow-up frame | Same WebSocket message (0 gap) and immediate next WebSocket message |
| AC13 | Flyway history fixture checksum & row matching | Exact 64 rows, 4 columns per row, exact 1:1 version match; mutated checksum (`checksum + 1`) rejected |
| AC11 | Pre-interceptor classification edge inputs | `clientMessage == null`, `simpSessionId == null` vs Spring `sessionId` set vs forged native header, `SimpMessageType.HEARTBEAT` vs `SimpMessageType.OTHER` |

### Decision table testing

#### Chat pre-interceptor error classification (AC4, AC6, AC7, AC8, AC9, AC11)

| `ex is IllegalStateException` | `clientMessage != null` | Spring `simpSessionId == null` | Frame / command | Expected result | Handler log |
|---|---|---|---|---|---|
| false | any | true | any | `ERROR(INTERNAL_SERVER_ERROR)` | ERROR |
| true | false | n/a | null | `ERROR(INTERNAL_SERVER_ERROR)` | ERROR |
| true | true | false | `CONNECT` (post-bind failure) | `ERROR(INTERNAL_SERVER_ERROR)` | ERROR |
| true | true | true (native header only) | `SEND` | `ERROR(UNAUTHENTICATED)` | INFO (no ERROR) |
| true | true | true | `HEARTBEAT` | `null` (no frame, open) | none (INFO+) |
| true | true | true | `OTHER` (null command) | `ERROR(INTERNAL_SERVER_ERROR)` | ERROR |
| true | true | true | `DISCONNECT` (no `receipt`) | `ERROR("Session closed.")` empty body, close | none (INFO+) |
| true | true | true | `DISCONNECT` (`receipt` set) | `RECEIPT(receipt-id)`, open | none (INFO+) |
| true | true | true | `SUBSCRIBE`/`UNSUBSCRIBE`/`SEND`/`ACK`/`NACK` | `ERROR(UNAUTHENTICATED)`, close | INFO (no ERROR) |
| true | true | true | `BEGIN`/`COMMIT`/`ABORT`/`MESSAGE`/`RECEIPT`/`CONNECTED`/`ERROR` | `ERROR(CHAT_COMMAND_NOT_ALLOWED)`, close | INFO (no ERROR) |
| true | true | true | Second `CONNECT`/`STOMP` (same or other room) | `ERROR(INVALID_INPUT_VALUE, [roomUuid])`, close | INFO (no ERROR) |

#### Framework-rejected HTTP responses (AC14)

| Request | Auth token | Status | `errorCode` | `message` | `values` |
|---|---|---|---|---|---|
| `GET /api/v1/nonexistent-ac14` | valid | 404 | `NOT_FOUND` | `ErrorCode.NOT_FOUND.message` | `[]` |
| `PATCH /api/v1/posts` | valid | 405 | `METHOD_NOT_ALLOWED` | `Method Not Allowed` | `[]` |
| `POST /api/v1/auth/logout` (`{broken`) | none | 400 | `INVALID_INPUT_VALUE` | `Bad Request` | `[]` |
| `GET /api/v1/posts/not-a-uuid` | valid | 400 | `INVALID_INPUT_VALUE` | `Bad Request` | `[]` |
| `GET /api/v1/posts` | none | 401 | `MISSING_AUTHORIZATION_HEADER` | `ErrorCode.MISSING_AUTHORIZATION_HEADER.message` | `[]` |

### State transition testing

| Current state | Event | Expected next state / output | Forbidden transitions / side effects | Cases |
|---|---|---|---|---|
| Unauthenticated socket | `HEARTBEAT` until `connect-timeout` | Closed `1008 CONNECT_TIMEOUT` | No `ERROR` frame, no INFO+ handler log | AC9 |
| Unauthenticated socket | `DISCONNECT` (no `receipt`) | Closed with empty-body `Session closed.` | No rejection `ERROR`, no INFO+ handler log | AC8 |
| Unauthenticated socket | `DISCONNECT` (`receipt` set) | `RECEIPT(receipt-id)`, stays open until client closes | No `ERROR`, no INFO+ handler log | AC8 |
| Unauthenticated socket | Socket closed (server `DISCONNECT`) | Closed | No INFO+ handler log | AC8 |
| Unauthenticated socket | `SUBSCRIBE`/`UNSUBSCRIBE`/`SEND`/`ACK`/`NACK` | Closed with `ERROR(UNAUTHENTICATED)` | No message persisted | AC6 |
| Unauthenticated socket | Non-allowlisted command | Closed with `ERROR(CHAT_COMMAND_NOT_ALLOWED)` | Nothing delivered to subscribers | AC7 |
| Unauthenticated socket | Refused `CONNECT` followed by `CONNECT` or `SEND` | Closed with single `ERROR(UNAUTHENTICATED)` | No second `ERROR`, no room entered, no message saved | AC10 |
| Connected (room A) | Second `CONNECT`/`STOMP` (room A or B) | Closed with `ERROR(INVALID_INPUT_VALUE, [roomUuid])` | Room B never entered | AC4, AC5 |
| Connected (room A) | Refused second `CONNECT` (room B) followed by `CONNECT` (room C) or `SEND` | Closed with single `ERROR(INVALID_INPUT_VALUE, [roomUuid])` | Room B/C never entered, no message saved | AC10 |
| Connected (room A) | `HEARTBEAT` past `connect-timeout` | Stays open; `SEND` succeeds | No `ERROR`, no close, no INFO+ handler log | AC9 |
| Connected (room A) | `SUBSCRIBE` -> `SEND` -> `UNSUBSCRIBE` -> `DISCONNECT` | Message persisted & delivered; closed cleanly | No rejection `ERROR` | AC12 |
| Connected / Unauthenticated | Unparseable command | Closed with `ERROR(INTERNAL_SERVER_ERROR)` | Never downgraded to 4xx error code | AC11 |

## Tests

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
            then(
                "every TSV row matches one history row, validated with 0 migrations and unchanged history",
            ) {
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
            client.frames.filter { isRejectionError(it) }.shouldBeEmpty()
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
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
