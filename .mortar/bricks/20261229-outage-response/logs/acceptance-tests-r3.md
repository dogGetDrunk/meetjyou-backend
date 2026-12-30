## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid / expected partition | Invalid / rejected partition |
|---|---|---|---|
| AC1, AC2, AC3 | Auth & route during DB connection exhaustion | Uncached valid token on private route (503 `DATABASE_UNAVAILABLE`, 1 alert); uncached valid token on public DB read (503, 1 alert); no token on public DB read (503, 1 alert) | — |
| AC4 | Bearer token class | — | Expired token; forged-signature token; malformed token; refresh token used as Bearer (401 on private route with 0 alerts; treated as anonymous on public DB read: 200 when DB healthy, 503 + 1 alert when exhausted) |
| AC5 | DB pool state after outage | Recovered pool with same token (200, 0 alerts, failure not cached) | — |
| AC6, AC7 | Terms PAR route | Current terms download PAR (200, 0 tx, 0 active connections during OCI call); ADMIN upload PAR (200, 0 tx, 0 active connections during OCI call) | — |
| AC8 | Terms content-url input | Current terms UUID (covered in AC6) | Missing UUID (404 `TERMS_NOT_FOUND`, 0 OCI calls); superseded terms UUID (409 `INACTIVE_TERMS_ACCESS`, 0 OCI calls); malformed UUID (400 `INVALID_TERMS_UUID`, 0 OCI calls) |
| AC9 | Google public-key server | — | Unresponsive server (3 s connect/read config; 3 sequential calls each 503 `SOCIAL_PROVIDER_UNAVAILABLE` within timeout) |
| AC10 | Discord webhook server | — | Unresponsive server (3 s connect/read constants and client timeout; non-blocking caller, warning log within timeout) |
| AC11, AC12 | Provider JWKS cache state (Apple & Kakao) | — | Never fetched + failing origin (503 `SOCIAL_PROVIDER_UNAVAILABLE`, 1..2 origin calls per 30 s); cached set older than outage tolerance + failing origin (503, 1..2 origin calls per 30 s) |
| AC13 | Token kid with usable JWKS (Apple & Kakao) | Known kid (success, covered in AC14/AC27 setup) | Unknown kid on healthy origin or stale-but-tolerated origin (401: `InvalidJwtException` / `BadJwtException`) |
| AC14 | Provider origin after outage | Origin recovered + rate-limit interval elapsed (login succeeds) | — |
| AC15, AC16 | Post original image download target | Visible public post; visible private post; visible post with deleted image (all 200 + URL) | Missing UUID; hidden draft UUID (both 404 `POST_NOT_FOUND`, 0 OCI calls) |
| AC17 | Mixed bulk thumbnail request | Mixed visible public, visible private, duplicate visible, missing, and hidden UUIDs (200, exact length & order, `null` only for missing/hidden, 0 OCI calls for non-visible) | — |
| AC19 | Post image download DB/OCI boundary | Single and bulk downloads (0 tx, 0 active DB connections during OCI call) | — |
| AC20 | Legacy party upload on hidden draft | Hidden draft via `/parties/{legacyPartyUuid}/img/par/upload` (200, 2 upload PARs) | — |
| AC21, AC22 | Profile image delete storage outcome | Success / already absent 404 on retry (204, `hasProfileImage = false`, 0 alerts) | Original fails; thumbnail fails; both fail (503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert, both objects attempted, `hasProfileImage` stays `true`) |
| AC23 | Post & legacy party image delete storage outcome | Success or already absent 404 on both `/posts/{uuid}/img` and `/parties/{legacyPartyUuid}/img` (204) | Original fails; thumbnail fails; both fail on both routes (503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert, both objects attempted) |
| AC24 | Multi-post deleted-image cleanup | — | First post's original & thumbnail delete fails; second post's objects still attempted |
| AC25, AC26 | Expired withdrawn-user purge | `hasProfileImage = true` and `false` with delete success or 404 (both original & thumbnail deleted before DB purge, 0 alerts) | Partial failure across `true`/`false` flags (only failed users excluded, 1 alert listing failed count & UUIDs, retried next run); all-failed `hasProfileImage = false` target (purge skipped, 1 alert) |
| AC27 | Known kid when cache TTL expires during rate limit | Known kid with usable cached set during rate-limit window (not 401: succeeds or 503) | — |
| AC28 | DB failure cause class | Connection failures: `CannotGetJdbcConnectionException`, `JDBCConnectionException`, `SQLTransientConnectionException`, `SQLNonTransientConnectionException`, `SQLRecoverableException` (503 `DATABASE_UNAVAILABLE`, 503 alert) | Non-connection failures: `BadSqlGrammarException`, `TransactionSystemException`, `QueryTimeoutException`, cyclic cause chain (500 `INTERNAL_SERVER_ERROR`, 500 alert) |

### Boundary value analysis

| Case | Parameter | Boundaries tested |
|---|---|---|
| AC9, AC10 | Connect / read timeout | Configured at exact 3 s (`Duration.ofSeconds(3)`); elapsed time < 5 s; Discord caller return < 500 ms |
| AC11, AC12 | JWKS fetch attempts & window | 5 sequential attempts -> 1..2 origin calls within 30 s window (upper bound = 2) |
| AC12 | Outage tolerance duration | Just past tolerance (300 ms tolerance, 450 ms sleep) -> 503 |
| AC14 | Rate-limit recovery duration | Just past interval (250 ms limit, 400 ms sleep) -> login succeeds |
| AC18 | Bulk thumbnail UUID count | 0 (400 `INVALID_INPUT_VALUE`, 0 DB queries, 0 OCI calls); 1 (200, 1 DB query); 50 (200, 1 DB query); 51 (400 `INVALID_INPUT_VALUE`, 0 DB queries, 0 OCI calls); all non-visible (200, all `null`, 1 DB query, 0 OCI calls) |
| AC27 | Cache TTL vs rate-limit window | TTL (250 ms) elapsed (400 ms) while 30 s rate-limit remains active |

### Decision table testing

| Case | Conditions | Expected outcome |
|---|---|---|
| AC1–AC4 | DB exhausted + uncached valid token + private route | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC1–AC4 | DB exhausted + uncached valid token + public DB read | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC1–AC4 | DB exhausted + no token + public DB read | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC4 | DB healthy + invalid token (expired/forged/malformed/refresh) + private route | 401, 0 alerts |
| AC4 | DB healthy + invalid token + public DB read | 200, 0 alerts |
| AC4 | DB exhausted + invalid token + private route | 401, 0 alerts |
| AC4 | DB exhausted + invalid token + public DB read | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC21, AC23 | Original fails / thumbnail succeeds | Both attempted, 503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert (503); profile flag retained |
| AC21, AC23 | Original succeeds / thumbnail fails | Both attempted, 503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert (503); profile flag retained |
| AC21, AC23 | Both fail | Both attempted, 503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert (503); profile flag retained |
| AC22, AC23 | Already absent (404) + other succeeds | 204, 0 alerts; profile flag cleared |
| AC28 | Cause chain contains connection failure type | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC28 | Cause chain has no connection failure type (including cyclic chain) | 500 `INTERNAL_SERVER_ERROR`, 1 alert (500) |

### State transition testing

| Case | Initial state | Event | Expected next state / outcome | Forbidden transition |
|---|---|---|---|---|
| AC5 | DB pool exhausted (503 returned) | Connections released; same token retried | 200 OK, 0 alerts | Failure cached in auth cache |
| AC11 | JWKS empty, origin failing | 5 logins | Stays unavailable (503 every attempt, <= 2 calls / 30 s) | Switching to 401 on attempt 3+ |
| AC12 | JWKS cached, past outage tolerance, origin failing | 5 logins | Transitions to unavailable (503 every attempt, <= 2 calls / 30 s) | Serving expired set or returning 401 |
| AC14 | JWKS empty, origin failing | Origin recovers, rate-limit elapses, login | Transitions to ready (login succeeds) | Permanently stuck in 503 |
| AC27 | JWKS cached, rate-limited by unknown kids | Cache TTL expires, known-kid login | Succeeds or 503 | Turning known kid into 401 |
| AC21 -> AC22 | Profile has photo (`hasProfileImage = true`) | Delete fails -> storage recovers (incl. 404) -> delete retried | After failure: stays `true` (503); after retry: transitions to `false` (204) | Clearing flag on failed delete |
| AC26 | Withdrawn > 30 days, photo flag `true`/`false` | Purge run fails for subset -> storage recovers -> next purge run | Run 1: failed subset retained + 1 alert, OK subset purged; Run 2: failed subset purged + 0 alerts | Purging DB row before its storage objects succeed |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/DatabaseOutageAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC28

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.GlobalExceptionHandler
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.io.Decoders
import io.jsonwebtoken.security.Keys
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.hibernate.exception.JDBCConnectionException
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.dao.QueryTimeoutException
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.BadSqlGrammarException
import org.springframework.jdbc.CannotGetJdbcConnectionException
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.transaction.TransactionSystemException
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.sql.Connection
import java.sql.SQLException
import java.sql.SQLNonTransientConnectionException
import java.sql.SQLRecoverableException
import java.sql.SQLTimeoutException
import java.sql.SQLTransientConnectionException
import java.util.Date
import java.util.UUID
import javax.sql.DataSource

/**
 * AC1..AC5, AC28: HTTP responses and operational alerts when DB connections cannot be acquired vs
 * invalid tokens vs non-connection DB failures.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.connection-timeout=500",
    ],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    DiscordAlertService::class,
)
class DatabaseOutageAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var discordAlertService: DiscordAlertService

    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString().take(NICKNAME_LENGTH)
        return userRepository.saveAndFlush(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    private fun withExhaustedPool(block: () -> Unit) {
        val held = mutableListOf<Connection>()
        try {
            repeat(pool.maximumPoolSize) { held += dataSource.connection }
            block()
        } finally {
            held.forEach { runCatching { it.close() } }
        }
    }

    private fun get(path: String, bearerToken: String? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        bearerToken?.let { headers.setBearerAuth(it) }
        return rest.exchange(path, HttpMethod.GET, HttpEntity<Unit>(headers), String::class.java)
    }

    private fun alertStatuses(): List<Int> =
        Mockito.mockingDetails(discordAlertService).invocations
            .filter { it.method.name == SEND_ALERT_METHOD }
            .map { it.arguments[STATUS_ARG_INDEX] as Int }

    private fun assertDatabaseUnavailable(response: ResponseEntity<String>) {
        response.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        response.body?.contains(ErrorCode.DATABASE_UNAVAILABLE.name) shouldBe true
        alertStatuses() shouldContainExactly listOf(HttpStatus.SERVICE_UNAVAILABLE.value())
    }

    private fun assertPoolOutageForUser(path: String) {
        val user = newUser()
        val token = jwtProvider.generateAccessToken(user.uuid, user.role)
        withExhaustedPool { assertDatabaseUnavailable(get(path, token)) }
    }

    private fun invalidTokens(user: User): List<Pair<String, String>> = listOf(
        "expired" to jwtProvider.generateAccessToken(user.uuid, user.role, EXPIRED_MILLIS),
        "forged" to forgedToken(user.uuid),
        "malformed" to MALFORMED_TOKEN,
        "refresh" to jwtProvider.generateRefreshToken(user.uuid).token,
    )

    private fun forgedToken(userUuid: UUID): String {
        val key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(FORGED_SECRET_BASE64))
        val now = Date()
        return Jwts.builder()
            .issuer(FORGED_ISSUER)
            .subject(userUuid.toString())
            .claim("userUuid", userUuid.toString())
            .claim("token_type", "access")
            .issuedAt(now)
            .expiration(Date(now.time + VALID_LIFETIME_MILLIS))
            .signWith(key, Jwts.SIG.HS256)
            .compact()
    }

    private fun registerPoolOutageCases() {
        given("AC1..AC3 DB 연결을 모두 쓴 상태에서") {
            `when`("캐시에 없는 사용자가 유효한 토큰으로 비공개 경로를 요청하면") {
                then("AC1 503 DATABASE_UNAVAILABLE과 운영 알림 1건을 반환한다") {
                    assertPoolOutageForUser(PRIVATE_PATH)
                }
            }
            `when`("캐시에 없는 사용자가 유효한 토큰으로 DB를 쓰는 공개 조회 경로를 요청하면") {
                then("AC2 503 DATABASE_UNAVAILABLE과 운영 알림 1건을 반환한다") {
                    assertPoolOutageForUser(PUBLIC_DB_READ_PATH)
                }
            }
            `when`("토큰 없이 DB를 쓰는 공개 조회 경로를 요청하면") {
                then("AC3 503 DATABASE_UNAVAILABLE과 운영 알림 1건을 반환한다") {
                    withExhaustedPool { assertDatabaseUnavailable(get(PUBLIC_DB_READ_PATH)) }
                }
            }
        }
    }

    private fun registerRecoveryCases() {
        given("AC5 DB 연결 고갈로 503을 받은 직후") {
            `when`("연결이 돌아온 뒤 같은 토큰으로 다시 요청하면") {
                then("AC5 실패가 캐시에 남지 않고 200으로 응답한다") {
                    val user = newUser()
                    val token = jwtProvider.generateAccessToken(user.uuid, user.role)
                    withExhaustedPool {
                        assertDatabaseUnavailable(get(PRIVATE_PATH, token))
                    }
                    Mockito.reset(discordAlertService)
                    get(PRIVATE_PATH, token).statusCode shouldBe HttpStatus.OK
                    alertStatuses().shouldBeEmpty()
                }
            }
        }
    }

    private fun registerInvalidTokenCases() {
        given("AC4 만료·위조·형식 오류·refresh 토큰이 주어졌을 때") {
            val user = newUser()
            invalidTokens(user).forEach { (kind, token) ->
                `when`("DB 정상 상태에서 $kind 토큰을 보내면") {
                    then("AC4 비공개는 401·알림 없음, 공개 조회는 200·알림 없음이다") {
                        get(PRIVATE_PATH, token).statusCode shouldBe HttpStatus.UNAUTHORIZED
                        get(PUBLIC_DB_READ_PATH, token).statusCode shouldBe HttpStatus.OK
                        alertStatuses().shouldBeEmpty()
                    }
                }
                `when`("DB 연결 고갈 상태에서 $kind 토큰을 보내면") {
                    then("AC4 비공개는 401·알림 없음, 공개 조회는 503 DATABASE_UNAVAILABLE·알림 1건이다") {
                        withExhaustedPool {
                            get(PRIVATE_PATH, token).statusCode shouldBe HttpStatus.UNAUTHORIZED
                            alertStatuses().shouldBeEmpty()
                            assertDatabaseUnavailable(get(PUBLIC_DB_READ_PATH, token))
                        }
                    }
                }
            }
        }
    }

    private fun registerHandlerClassificationCases() {
        given("AC28/AC1 GlobalExceptionHandler가 DB 예외를 분류할 때") {
            connectionFailurePaths().forEach { (label, path) ->
                `when`("$label 예외가 발생하면") {
                    then("AC1 503 DATABASE_UNAVAILABLE과 503 알림을 보낸다") {
                        assertMvcError(
                            path,
                            HttpStatus.SERVICE_UNAVAILABLE,
                            ErrorCode.DATABASE_UNAVAILABLE,
                        )
                    }
                }
            }
            nonConnectionFailurePaths().forEach { (label, path) ->
                `when`("$label 예외가 발생하면") {
                    then("AC28 503이 아닌 500 INTERNAL_SERVER_ERROR와 500 알림을 보낸다") {
                        assertMvcError(
                            path,
                            HttpStatus.INTERNAL_SERVER_ERROR,
                            ErrorCode.INTERNAL_SERVER_ERROR,
                        )
                    }
                }
            }
        }
    }

    private fun buildHandlerMvc(sentStatuses: MutableList<Int>): MockMvc {
        val alertMock = mockk<DiscordAlertService>(relaxed = true) {
            every { sendAlert(any(), any(), any(), any(), any()) } answers {
                sentStatuses += arg<Int>(STATUS_ARG_INDEX)
            }
        }
        return MockMvcBuilders
            .standaloneSetup(FailingDbController())
            .setControllerAdvice(GlobalExceptionHandler(alertMock))
            .build()
    }

    private fun assertMvcError(
        path: String,
        expectedStatus: HttpStatus,
        expectedCode: ErrorCode,
    ) {
        val sentStatuses = mutableListOf<Int>()
        val mvc = buildHandlerMvc(sentStatuses)
        mvc.get(path).andExpect {
            status { isEqualTo(expectedStatus.value()) }
            jsonPath("$.errorCode") { value(expectedCode.name) }
        }
        sentStatuses shouldContainExactly listOf(expectedStatus.value())
    }

    private fun connectionFailurePaths(): List<Pair<String, String>> = listOf(
        "CannotGetJdbcConnectionException" to "/test/db/cannot-get-conn",
        "JDBCConnectionException" to "/test/db/jdbc-conn",
        "SQLTransientConnectionException" to "/test/db/sql-transient-conn",
        "SQLNonTransientConnectionException" to "/test/db/sql-nontransient-conn",
        "SQLRecoverableException" to "/test/db/sql-recoverable",
    )

    private fun nonConnectionFailurePaths(): List<Pair<String, String>> = listOf(
        "BadSqlGrammarException" to "/test/db/bad-sql",
        "TransactionSystemException" to "/test/db/tx-system",
        "QueryTimeoutException" to "/test/db/query-timeout",
        "cyclic cause chain" to "/test/db/cyclic",
    )

    @RestController
    private class FailingDbController {
        @GetMapping("/test/db/cannot-get-conn")
        fun cannotGetConnection(): Unit = throw CannotGetJdbcConnectionException("pool exhausted")

        @GetMapping("/test/db/jdbc-conn")
        fun jdbcConnection(): Unit = throw JDBCConnectionException("conn dropped", SQLException("closed"))

        @GetMapping("/test/db/sql-transient-conn")
        fun transientConnection(): Unit = throw DataAccessResourceFailureException(
            "transient",
            SQLTransientConnectionException("timeout"),
        )

        @GetMapping("/test/db/sql-nontransient-conn")
        fun nonTransientConnection(): Unit = throw DataAccessResourceFailureException(
            "non-transient",
            SQLNonTransientConnectionException("rejected"),
        )

        @GetMapping("/test/db/sql-recoverable")
        fun recoverable(): Unit = throw DataAccessResourceFailureException(
            "comms",
            SQLRecoverableException("link failure"),
        )

        @GetMapping("/test/db/bad-sql")
        fun badSql(): Unit = throw BadSqlGrammarException("select", "SELECT nope", SQLException("syntax error"))

        @GetMapping("/test/db/tx-system")
        fun txSystem(): Unit = throw TransactionSystemException("commit failed")

        @GetMapping("/test/db/query-timeout")
        fun queryTimeout(): Unit = throw QueryTimeoutException("query timed out", SQLTimeoutException("timeout"))

        @GetMapping("/test/db/cyclic")
        fun cyclic(): Unit {
            val first = RuntimeException("first")
            val second = RuntimeException("second", first)
            first.initCause(second)
            throw DataAccessResourceFailureException("cyclic", first)
        }
    }

    init {
        extensions(SpringExtension())

        beforeEach { Mockito.reset(discordAlertService) }

        registerPoolOutageCases()
        registerRecoveryCases()
        registerInvalidTokenCases()
        registerHandlerClassificationCases()
    }

    private companion object {
        const val PRIVATE_PATH = "/api/v1/users/me/notification-settings"
        const val PUBLIC_DB_READ_PATH = "/api/v1/notices"
        const val NICKNAME_LENGTH = 10
        const val EXPIRED_MILLIS = -60_000L
        const val VALID_LIFETIME_MILLIS = 60_000L
        const val MALFORMED_TOKEN = "not-a-jwt"
        const val FORGED_ISSUER = "forged-issuer"
        const val FORGED_SECRET_BASE64 = "Zm9yZ2VkLXNlY3JldC1rZXktZm9yLWFjY2VwdGFuY2UtdGVzdC0xMjM0NTY="
        const val SEND_ALERT_METHOD = "sendAlert"
        const val STATUS_ARG_INDEX = 1
    }
}
```

## Questions
None.
