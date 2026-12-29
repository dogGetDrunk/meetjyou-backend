## Technique tables

### Equivalence partitioning

| Cases | Input / State / Config | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1, AC2, AC3, AC5 | DB connection pool state | Pool available; pool recovered after outage | Pool exhausted (`CannotGetJdbcConnectionException` / connection timeout) |
| AC1, AC2, AC3, AC4 | Auth cache & token state | Valid access token, user absent from `AuthenticatedUserCache`; no token on public read | Expired access token; forged HS256 token; malformed string; refresh token in `Authorization: Bearer` |
| AC1, AC2, AC3, AC4 | Endpoint type | Private authenticated route (`GET /api/v1/users/me/notification-settings`); public DB-read route (`GET /api/v1/notices`) | — |
| AC28, AC1 | DB exception class in cause chain | Connection failures: `CannotGetJdbcConnectionException`, `JDBCConnectionException`, `SQLTransientConnectionException`, `SQLNonTransientConnectionException`, `SQLRecoverableException` (→ 503 `DATABASE_UNAVAILABLE`) | Non-connection failures: `BadSqlGrammarException`, `TransactionSystemException`, `QueryTimeoutException`, cyclic cause chain (→ 500 `INTERNAL_SERVER_ERROR`) |
| AC6, AC7, AC8 | Terms content URL / upload PAR request | Current effective terms (`GET /api/v1/terms/{uuid}/content-url`); admin upload PAR (`POST /api/v1/terms/content/par/upload`) | Missing terms UUID (404 `TERMS_NOT_FOUND`); superseded inactive terms (409 `INACTIVE_TERMS_ACCESS`); malformed UUID string (400 `INVALID_TERMS_UUID`) |
| AC9, AC10 | External HTTP timeout configuration & origin | Responsive origin | Hanging origin (accepts TCP, never responds) |
| AC11, AC12, AC13, AC14, AC27 | Provider JWKS state & token kid (Apple, Kakao) | Valid key set loaded with matching kid; origin recovered after rate-limit window | No key set ever fetched + failing origin; cached key set past outage tolerance + failing origin; unknown kid with usable key set (normal and stale-while-error); known kid after cache TTL expiry during rate limit |
| AC15, AC16, AC17, AC20 | Post visibility & route family | Visible public post; visible private post (`isPublic = false`); visible post with deleted image; hidden draft on legacy `/parties/{partyUuid}/img/par/upload` | Missing post UUID; hidden draft on `/posts/{postUuid}/img/...` |
| AC18 | Bulk thumbnail request `uuid` list | Size 1; size 50; all non-visible (all `null`) | Size 0 (400); size 51 (400) |
| AC21, AC22, AC23 | Image storage delete outcome (profile, post, legacy party) | Both objects deleted; one or both already absent (OCI 404) | Original fails (OCI 500); thumbnail fails (OCI 500); both fail (OCI 500) |
| AC24 | Multi-post deleted-image cleanup | First post delete succeeds | First post delete fails (subsequent post still cleaned up) |
| AC25, AC26 | Withdrawn user purge targets (`hasProfileImage`) | `hasProfileImage = true` (objects exist); `hasProfileImage = false` (objects exist or OCI 404) | `hasProfileImage = true` delete fails; `hasProfileImage = false` delete fails |

### Boundary value analysis

| Cases | Ordered dimension | Minimum / below | Maximum / above |
|---|---|---|---|
| AC9, AC10 | Connect & read timeout | Configured value equals exact `Duration.ofSeconds(3)` | Observed timeout completes below 5 s (caller for Discord returns below 500 ms) |
| AC11, AC12 | JWKS origin fetches per 30 s window | 1 fetch (initial failure) | 2 fetches (max per Nimbus rate-limit window) across 5 attempts |
| AC12 | Stale key-set age vs outage tolerance | Younger than tolerance (serves stale / unknown kid → 401) | Older than tolerance (throws 503 `SOCIAL_PROVIDER_UNAVAILABLE`) |
| AC14 | Elapsed time since rate-limit window start | Within window (rate-limited) | Past window with origin healthy (recovers and succeeds) |
| AC18 | Bulk thumbnail UUID count | 0 (400, 0 DB queries); 1 (200, 1 DB query) | 50 (200, 1 DB query); 51 (400, 0 DB queries) |
| AC27 | Cache TTL vs rate-limit window | Before TTL expiry | Past TTL expiry while rate-limited (must not return 401) |

### Decision table testing

| Cases | Condition 1 | Condition 2 | Condition 3 | Expected outcome |
|---|---|---|---|---|
| AC1–AC3 | Pool exhausted | Token absent or valid (uncached) | Private or public DB-read route | 503 `DATABASE_UNAVAILABLE`, 1 alert (status 503) |
| AC4 | DB normal | Invalid token (expired/forged/malformed/refresh) | Private route | 401, no alert |
| AC4 | DB normal | Invalid token (expired/forged/malformed/refresh) | Public DB-read route | 200, no alert |
| AC4 | Pool exhausted | Invalid token (expired/forged/malformed/refresh) | Private route | 401, no alert |
| AC4 | Pool exhausted | Invalid token (expired/forged/malformed/refresh) | Public DB-read route | 503 `DATABASE_UNAVAILABLE`, 1 alert (status 503) |
| AC28 | DB connection acquired | Non-connection DB error (or cyclic cause chain) | Any MVC route | 500 `INTERNAL_SERVER_ERROR`, 1 alert (status 500) |
| AC11, AC12 | No usable key set (never loaded or expired past tolerance) | Origin failing | Attempt 1..5 | 503 `SOCIAL_PROVIDER_UNAVAILABLE`, 1..2 origin calls in 30 s |
| AC13 | Usable key set (fresh or within tolerance) | Unknown kid | Normal or failing origin | 401 (`InvalidJwtException` / `BadJwtException`) |
| AC27 | Cached key set within tolerance | Rate-limited by unknown kids + cache TTL expired | Known-kid valid token | Not 401 (success or 503) |
| AC17 | Bulk thumbnail request | Mixed visible (public/private), missing, hidden, duplicate UUIDs | — | 200, same length & order, `null` only for missing/hidden, OCI not called for `null` slots |
| AC21, AC23 | Delete image (profile / post / party) | Original/thumbnail failure mode (orig, thumb, both) | — | 503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert (503), both deletes attempted; profile flag stays `true` |
| AC22, AC23 | Delete image (profile / post / party) | Success or OCI 404 (absent) | — | 204, no alert; profile flag set `false` |
| AC25, AC26 | Purge target (`hasProfileImage` true/false) | Delete result (ok/404 vs fail) | — | Both objects attempted; ok/404 → purged, fail → excluded + 1 operational alert naming failed UUIDs only, retried next run |

### State transition testing

| Cases | Initial state | Event | Expected next state | Disallowed transition |
|---|---|---|---|---|
| AC5 | Pool exhausted (503 on uncached valid token) | Pool released, same token retried | 200 OK, no alert | Failure cached in `AuthenticatedUserCache` |
| AC12 | Key set loaded (valid) | Time passes outage tolerance + origin fails | 503 `SOCIAL_PROVIDER_UNAVAILABLE` | Returning 401 or serving expired set |
| AC14 | No key set, origin failing (503) | Origin recovers + rate-limit interval elapses + valid token | Login succeeds | Staying permanently rate-limited or 503 |
| AC22 | Profile has photo (`hasProfileImage = true`), delete failed (503) | Storage recovers (including 404), retry delete | 204, `hasProfileImage = false`, no alert | Flag cleared on failed delete |
| AC27 | Key set cached, unknown-kid traffic triggers rate limit | Cache TTL expires, known-kid token arrives | Success or 503 | Rejecting known-kid token as 401 |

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
import io.mockk.clearMocks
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
            val alertMock = mockk<DiscordAlertService>(relaxed = true)
            val mvc = buildHandlerMvc(alertMock)
            connectionFailurePaths().forEach { (label, path) ->
                `when`("$label 예외가 발생하면") {
                    then("AC1 503 DATABASE_UNAVAILABLE과 503 알림을 보낸다") {
                        assertMvcError(mvc, alertMock, path, HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.DATABASE_UNAVAILABLE)
                    }
                }
            }
            nonConnectionFailurePaths().forEach { (label, path) ->
                `when`("$label 예외가 발생하면") {
                    then("AC28 503이 아닌 500 INTERNAL_SERVER_ERROR와 500 알림을 보낸다") {
                        assertMvcError(mvc, alertMock, path, HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_SERVER_ERROR)
                    }
                }
            }
        }
    }

    private fun buildHandlerMvc(alertMock: DiscordAlertService): MockMvc =
        MockMvcBuilders
            .standaloneSetup(FailingDbController())
            .setControllerAdvice(GlobalExceptionHandler(alertMock))
            .build()

    private fun assertMvcError(
        mvc: MockMvc,
        alertMock: DiscordAlertService,
        path: String,
        expectedStatus: HttpStatus,
        expectedCode: ErrorCode,
    ) {
        clearMocks(alertMock)
        mvc.get(path).andExpect {
            status { isEqualTo(expectedStatus.value()) }
            jsonPath("$.errorCode") { value(expectedCode.name) }
        }
        val sentStatuses = io.mockk.mockingDetails(alertMock).invocations
            .filter { it.method.name == SEND_ALERT_METHOD }
            .map { it.arguments[STATUS_ARG_INDEX] as Int }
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ImageOutageAndVisibilityAcceptanceTest.kt`
Cases: AC15, AC16, AC17, AC18, AC19, AC20, AC21, AC22, AC23, AC24

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder
import com.dogGetDrunk.meetjyou.image.ImageTarget
import com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageCleanupListener
import com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageOwnersEvent
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.model.BmcException
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ApplicationContext
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.util.Collections
import java.util.UUID
import javax.sql.DataSource

/**
 * AC15..AC24: post image download visibility, bulk bounds/query counts, zero held connections during
 * OCI calls, legacy party uploads, delete failure handling (503 + alert + flag retained + retry),
 * and multi-post cleanup resilience.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.jpa.properties.hibernate.generate_statistics=true"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    DiscordAlertService::class,
)
class ImageOutageAndVisibilityAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var objectStorage: ObjectStorageClient
    @Autowired private lateinit var discordAlertService: DiscordAlertService
    @Autowired private lateinit var listener: DeletedImageCleanupListener
    @Autowired private lateinit var publisher: ApplicationEventPublisher
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private data class ParCall(
        val objectName: String,
        val transactionActive: Boolean,
        val activeConnections: Int,
    )

    private val parCalls: MutableList<ParCall> = Collections.synchronizedList(mutableListOf())
    private val deleteCalls: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val seeder by lazy { CompanionExitSeeder(context) }
    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }
    private val stats by lazy { entityManagerFactory.unwrap(SessionFactory::class.java).statistics }

    private fun stubPar() {
        Mockito.doAnswer { invocation ->
            val req = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            parCalls += ParCall(
                req.createPreauthenticatedRequestDetails.objectName,
                TransactionSynchronizationManager.isActualTransactionActive(),
                pool.hikariPoolMXBean.activeConnections,
            )
            val par = PreauthenticatedRequest.builder().accessUri("/p/${UUID.randomUUID()}").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
    }

    private fun stubDelete(failures: Set<String> = emptySet(), absent: Set<String> = emptySet()) {
        Mockito.doAnswer { invocation ->
            val name = invocation.getArgument<DeleteObjectRequest>(0).objectName
            deleteCalls += name
            when (name) {
                in failures -> throw BmcException(OCI_SERVER_ERROR, "Internal error", "InternalError", "req")
                in absent -> throw BmcException(OCI_NOT_FOUND, "Not found", "ObjectNotFound", "req")
                else -> DeleteObjectResponse.builder().build()
            }
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    private fun call(
        user: User,
        method: HttpMethod,
        path: String,
        body: Any? = null,
    ): ResponseEntity<String> {
        val headers = HttpHeaders().apply {
            setBearerAuth(jwtProvider.generateAccessToken(user.uuid, user.role))
            contentType = MediaType.APPLICATION_JSON
        }
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun visiblePost(host: User, isPublic: Boolean = true): Post {
        val party = seeder.party(joinedCount = 1)
        seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
        val post = seeder.post(party, host)
        if (!isPublic) {
            post.isPublic = false
            return postRepository.saveAndFlush(post)
        }
        return post
    }

    private fun hiddenDraft(host: User): Post {
        val party = seeder.party(joinedCount = 1)
        seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
        return party
    }

    private fun profileUserWithPhoto(): User {
        val user = seeder.user()
        user.hasProfileImage = true
        return userRepository.saveAndFlush(user)
    }

    private fun imagePath(family: String, post: Post): String =
        if (family == "post") "/posts/${post.uuid}/img" else "/parties/${post.legacyPartyUuid}/img"

    private fun ResponseEntity<String>.errorCode(): String =
        objectMapper.readValue(body, ErrorResponse::class.java).errorCode

    private fun ResponseEntity<String>.pars(): List<ParResponse?> =
        objectMapper.readValue(body, object : TypeReference<List<ParResponse?>>() {})

    private fun alertStatuses(): List<Int> =
        Mockito.mockingDetails(discordAlertService).invocations
            .filter { it.method.name == SEND_ALERT_METHOD }
            .map { it.arguments[STATUS_ARG_INDEX] as Int }

    private fun warmAuthCache(user: User) {
        call(user, HttpMethod.GET, "/users/me/notification-settings").statusCode shouldBe HttpStatus.OK
    }

    private fun assertOriginalDownloadOk(host: User, uuid: UUID) {
        val res = call(host, HttpMethod.POST, "/posts/$uuid/img/original/par/download")
        res.statusCode shouldBe HttpStatus.OK
        objectMapper.readValue(res.body, ParResponse::class.java).url.shouldNotBeBlank()
    }

    private fun registerDownloadVisibilityCases() {
        given("AC15..AC16 모집글 원본 다운로드 주소를 요청할 때") {
            then("AC15 공개·비공개·이미지 삭제된 모집글은 모두 200과 주소를 반환한다") {
                val host = seeder.user()
                val publicPost = visiblePost(host, isPublic = true)
                val privatePost = visiblePost(host, isPublic = false)
                val deletedImagePost = visiblePost(host, isPublic = true)
                call(host, HttpMethod.DELETE, "/posts/${deletedImagePost.uuid}/img").statusCode shouldBe
                    HttpStatus.NO_CONTENT
                listOf(publicPost.uuid, privatePost.uuid, deletedImagePost.uuid).forEach {
                    assertOriginalDownloadOk(host, it)
                }
            }
            then("AC16 없는 모집글과 숨은 초안은 404 POST_NOT_FOUND이고 저장소를 부르지 않는다") {
                val host = seeder.user()
                val hidden = hiddenDraft(host)
                listOf(UUID.randomUUID(), hidden.uuid).forEach { uuid ->
                    val res = call(host, HttpMethod.POST, "/posts/$uuid/img/original/par/download")
                    res.statusCode shouldBe HttpStatus.NOT_FOUND
                    res.errorCode() shouldBe ErrorCode.POST_NOT_FOUND.name
                }
                parCalls.shouldBeEmpty()
            }
        }
    }

    private fun registerBulkMixedCases() {
        given("AC17 모집글 썸네일 묶음 다운로드를 요청할 때") {
            then("AC17 섞인 요청과 중복 uuid의 길이·순서를 지키고 없는·숨은 글만 null이며 저장소를 부르지 않는다") {
                val host = seeder.user()
                val publicPost = visiblePost(host, isPublic = true)
                val privatePost = visiblePost(host, isPublic = false)
                val hidden = hiddenDraft(host)
                val missing = UUID.randomUUID()
                val requestUuids = listOf(
                    publicPost.uuid, missing, hidden.uuid, privatePost.uuid, publicPost.uuid, hidden.uuid,
                )

                val res = call(host, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to requestUuids))

                res.statusCode shouldBe HttpStatus.OK
                res.pars().map { it != null } shouldContainExactly listOf(true, false, false, true, true, false)
                parCalls.map { it.objectName }.toSet() shouldBe setOf(
                    ImageTarget.POST_THUMBNAIL.toObjectName(publicPost.uuid),
                    ImageTarget.POST_THUMBNAIL.toObjectName(privatePost.uuid),
                )
            }
        }
    }

    private fun registerBulkBoundaryCases() {
        given("AC18 모집글 썸네일 묶음 개수 경계값에서") {
            then("AC18 1개·50개·전부 볼 수 없음은 200이고 DB 조회 1회, 0개·51개는 400이고 DB 조회 0회다") {
                val host = seeder.user()
                val posts50 = (1..BULK_MAX_SIZE).map { visiblePost(host) }
                val hidden = hiddenDraft(host)
                warmAuthCache(host)

                assertBulkBoundary(host, listOf(posts50.first().uuid), HttpStatus.OK, 1L, listOf(true))
                assertBulkBoundary(host, posts50.map { it.uuid }, HttpStatus.OK, 1L, List(BULK_MAX_SIZE) { true })
                parCalls.clear()
                val nonVisible = listOf(hidden.uuid, UUID.randomUUID())
                assertBulkBoundary(host, nonVisible, HttpStatus.OK, 1L, listOf(false, false))
                parCalls.shouldBeEmpty()
                assertBulkError(host, emptyList())
                assertBulkError(host, List(BULK_OVER_MAX_SIZE) { UUID.randomUUID() })
            }
        }
    }

    private fun assertBulkBoundary(
        user: User,
        uuids: List<UUID>,
        expectedStatus: HttpStatus,
        expectedQueries: Long,
        expectedPresent: List<Boolean>,
    ) {
        stats.clear()
        val res = call(user, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to uuids))
        val queries = stats.prepareStatementCount
        res.statusCode shouldBe expectedStatus
        queries shouldBe expectedQueries
        res.pars().map { it != null } shouldContainExactly expectedPresent
    }

    private fun assertBulkError(user: User, uuids: List<UUID>) {
        stats.clear()
        val res = call(user, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to uuids))
        val queries = stats.prepareStatementCount
        res.statusCode shouldBe HttpStatus.BAD_REQUEST
        res.errorCode() shouldBe ErrorCode.INVALID_INPUT_VALUE.name
        queries shouldBe 0L
        parCalls.shouldBeEmpty()
    }

    private fun registerConnectionCases() {
        given("AC19 모집글 다운로드 주소 발급 중") {
            then("AC19 단건과 묶음 모두 OCI 호출 동안 트랜잭션과 DB 연결이 0개다") {
                val host = seeder.user()
                val single = visiblePost(host)
                val bulk = visiblePost(host)
                call(host, HttpMethod.POST, "/posts/${single.uuid}/img/original/par/download").statusCode shouldBe
                    HttpStatus.OK
                call(host, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to listOf(bulk.uuid))).statusCode shouldBe
                    HttpStatus.OK

                parCalls shouldHaveSize 2
                parCalls.forEach {
                    it.transactionActive shouldBe false
                    it.activeConnections shouldBe 0
                }
            }
        }
    }

    private fun registerLegacyUploadCase() {
        given("AC20 숨은 초안에 옛 파티 경로로 업로드 주소를 요청하면") {
            then("AC20 200과 업로드 PAR 2개를 반환한다") {
                val host = seeder.user()
                val hidden = hiddenDraft(host)
                val res = call(host, HttpMethod.POST, "/parties/${hidden.legacyPartyUuid}/img/par/upload")
                res.statusCode shouldBe HttpStatus.OK
                res.pars() shouldHaveSize 2
            }
        }
    }

    private fun assertProfileDeleteFailure(mode: String) {
        val user = profileUserWithPhoto()
        val original = ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(user.uuid)
        val thumbnail = ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(user.uuid)
        stubDelete(failures = failingObjects(mode, original, thumbnail))

        val res = call(user, HttpMethod.DELETE, "/users/me/img/profile")

        res.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        res.errorCode() shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE.name
        alertStatuses() shouldContainExactly listOf(HttpStatus.SERVICE_UNAVAILABLE.value())
        deleteCalls shouldContainExactlyInAnyOrder listOf(original, thumbnail)
        userRepository.findByUuid(user.uuid).shouldNotBeNull().hasProfileImage shouldBe true
    }

    private fun registerProfileDeleteFailureCases() {
        given("AC21 프로필 사진 삭제 중 저장소 실패") {
            listOf("original", "thumbnail", "both").forEach { mode ->
                `when`("$mode 삭제가 실패하면") {
                    then("AC21 503 IMAGE_STORAGE_UNAVAILABLE·알림 1건·양쪽 모두 시도·플래그 유지다") {
                        assertProfileDeleteFailure(mode)
                    }
                }
            }
        }
    }

    private fun registerProfileDeleteRetryCases() {
        given("AC22 프로필 사진 삭제 실패 뒤 복구") {
            `when`("실패 뒤 저장소가 돌아와(이미 없는 404 포함) 다시 삭제하면") {
                then("AC22 204를 반환하고 사진 표시가 꺼진다") {
                    val user = profileUserWithPhoto()
                    val original = ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(user.uuid)
                    stubDelete(failures = setOf(original))
                    call(user, HttpMethod.DELETE, "/users/me/img/profile").statusCode shouldBe
                        HttpStatus.SERVICE_UNAVAILABLE
                    userRepository.findByUuid(user.uuid).shouldNotBeNull().hasProfileImage shouldBe true

                    Mockito.reset(discordAlertService)
                    deleteCalls.clear()
                    stubDelete(absent = setOf(original))

                    val retry = call(user, HttpMethod.DELETE, "/users/me/img/profile")
                    retry.statusCode shouldBe HttpStatus.NO_CONTENT
                    userRepository.findByUuid(user.uuid).shouldNotBeNull().hasProfileImage shouldBe false
                    alertStatuses().shouldBeEmpty()
                }
            }
        }
    }

    private fun assertPostDeleteFailure(family: String, mode: String) {
        val host = seeder.user()
        val post = visiblePost(host)
        val original = ImageTarget.POST_ORIGINAL.toObjectName(post.uuid)
        val thumbnail = ImageTarget.POST_THUMBNAIL.toObjectName(post.uuid)
        stubDelete(failures = failingObjects(mode, original, thumbnail))

        val res = call(host, HttpMethod.DELETE, imagePath(family, post))

        res.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        res.errorCode() shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE.name
        alertStatuses() shouldContainExactly listOf(HttpStatus.SERVICE_UNAVAILABLE.value())
        deleteCalls shouldContainExactlyInAnyOrder listOf(original, thumbnail)
    }

    private fun registerPostAndPartyDeleteFailureCases() {
        given("AC23 모집글 및 옛 파티 이미지 삭제 중 실패") {
            listOf("post", "party").forEach { family ->
                listOf("original", "thumbnail", "both").forEach { mode ->
                    `when`("$family 경로에서 $mode 삭제가 실패하면") {
                        then("AC23 503 IMAGE_STORAGE_UNAVAILABLE·알림 1건·양쪽 모두 시도한다") {
                            assertPostDeleteFailure(family, mode)
                        }
                    }
                }
            }
        }
    }

    private fun registerPostAndPartyDeleteSuccessCases() {
        given("AC23 모집글 및 옛 파티 이미지 삭제 성공") {
            listOf("post", "party").forEach { family ->
                `when`("$family 경로에서 성공하거나 이미 없는 파일이면") {
                    then("AC23 204를 반환한다") {
                        val host = seeder.user()
                        val post = visiblePost(host)
                        stubDelete(absent = setOf(ImageTarget.POST_ORIGINAL.toObjectName(post.uuid)))
                        call(host, HttpMethod.DELETE, imagePath(family, post)).statusCode shouldBe
                            HttpStatus.NO_CONTENT
                    }
                }
            }
        }
    }

    private fun registerCleanupResilienceCases() {
        given("AC24 여러 모집글이 삭제된 뒤 이미지 정리에서") {
            then("AC24 첫 모집글 파일 삭제가 실패해도 나머지 모집글 파일을 계속 지운다") {
                val first = UUID.randomUUID()
                val second = UUID.randomUUID()
                val firstObjects = setOf(
                    ImageTarget.POST_ORIGINAL.toObjectName(first),
                    ImageTarget.POST_THUMBNAIL.toObjectName(first),
                )
                val secondObjects = listOf(
                    ImageTarget.POST_ORIGINAL.toObjectName(second),
                    ImageTarget.POST_THUMBNAIL.toObjectName(second),
                )
                stubDelete(failures = firstObjects)

                TransactionTemplate(transactionManager).executeWithoutResult {
                    publisher.publishEvent(DeletedImageOwnersEvent(linkedSetOf(first, second)))
                }

                listener.awaitIdle(Duration.ofSeconds(CLEANUP_WAIT_SECONDS)) shouldBe true
                deleteCalls shouldContainExactlyInAnyOrder (firstObjects + secondObjects)
            }
        }
    }

    private fun failingObjects(mode: String, original: String, thumbnail: String): Set<String> = when (mode) {
        "original" -> setOf(original)
        "thumbnail" -> setOf(thumbnail)
        else -> setOf(original, thumbnail)
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            parCalls.clear()
            deleteCalls.clear()
            Mockito.reset(discordAlertService)
            stubPar()
            stubDelete()
        }

        afterEach { listener.awaitIdle(Duration.ofSeconds(CLEANUP_WAIT_SECONDS)) }

        registerDownloadVisibilityCases()
        registerBulkMixedCases()
        registerBulkBoundaryCases()
        registerConnectionCases()
        registerLegacyUploadCase()
        registerProfileDeleteFailureCases()
        registerProfileDeleteRetryCases()
        registerPostAndPartyDeleteFailureCases()
        registerPostAndPartyDeleteSuccessCases()
        registerCleanupResilienceCases()
    }

    private companion object {
        const val BULK_THUMBNAIL_PATH = "/posts/img/thumbnail/par/download"
        const val BULK_MAX_SIZE = 50
        const val BULK_OVER_MAX_SIZE = 51
        const val OCI_SERVER_ERROR = 500
        const val OCI_NOT_FOUND = 404
        const val CLEANUP_WAIT_SECONDS = 10L
        const val SEND_ALERT_METHOD = "sendAlert"
        const val STATUS_ARG_INDEX = 1
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ProviderJwkOutageAcceptanceTest.kt`
Cases: AC11, AC12, AC13, AC14, AC27

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.AudienceValidator
import com.dogGetDrunk.meetjyou.auth.social.IdToken
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifier
import com.dogGetDrunk.meetjyou.auth.social.apple.AppleJwksCache
import com.dogGetDrunk.meetjyou.auth.social.apple.AppleJwtDecoder
import com.dogGetDrunk.meetjyou.auth.social.apple.AppleOidcProperties
import com.dogGetDrunk.meetjyou.auth.social.apple.AppleVerifier
import com.dogGetDrunk.meetjyou.auth.social.kakao.KakaoJwkSource
import com.dogGetDrunk.meetjyou.auth.social.kakao.KakaoOidcProperties
import com.dogGetDrunk.meetjyou.auth.social.kakao.KakaoVerifier
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.InvalidJwtException
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jose.jwk.source.JWKSetCacheRefreshEvaluator
import com.nimbusds.jose.jwk.source.JWKSetRetrievalException
import com.nimbusds.jose.jwk.source.JWKSetSource
import com.nimbusds.jose.proc.JWSVerificationKeySelector
import com.nimbusds.jose.proc.SecurityContext
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import com.nimbusds.jwt.proc.DefaultJWTProcessor
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.web.client.RestClient
import java.io.IOException
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.Date

/**
 * AC11..AC14, AC27: Kakao and Apple JWKS outage handling, rate-limited lookups, recovery and
 * known-kid behavior when cache expires during a rate-limit window.
 */
class ProviderJwkOutageAcceptanceTest : BehaviorSpec() {

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        registerNoKeySetOutageCases()
        registerExpiredOutageCases()
        registerUnknownKidCases()
        registerRecoveryCases()
        registerKnownKidDuringRateLimitCases()
    }

    private fun registerNoKeySetOutageCases() {
        given("AC11 키를 한 번도 받지 못한 상태에서 키 서버가 계속 실패하면") {
            `when`("Apple 로그인을 5번 시도하면") {
                then("AC11 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 30초 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    val verifier = appleVerifier(origin, LONG_TTL, RATE_LIMIT_30S)
                    repeat(FIVE_ATTEMPTS) {
                        assertProviderUnavailable { verifier.verifyAndExtract(appleToken(KEY_1), NONCE) }
                    }
                    origin.calls shouldBeInRange 1..MAX_FETCHES_PER_WINDOW
                }
            }
            `when`("Kakao 로그인을 5번 시도하면") {
                then("AC11 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 30초 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    val verifier = kakaoVerifier(origin, LONG_TTL, RATE_LIMIT_30S)
                    repeat(FIVE_ATTEMPTS) {
                        assertProviderUnavailable { verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE) }
                    }
                    origin.calls shouldBeInRange 1..MAX_FETCHES_PER_WINDOW
                }
            }
        }
    }

    private fun assertExpiredOutage(origin: FakeOrigin, verifier: SocialVerifier, token: IdToken) {
        verifier.verifyAndExtract(token, NONCE).subject shouldBe SUBJECT
        origin.failing = true
        Thread.sleep(PAST_OUTAGE_TOLERANCE_MILLIS)
        repeat(FIVE_ATTEMPTS) {
            assertProviderUnavailable { verifier.verifyAndExtract(token, NONCE) }
        }
        origin.calls shouldBeInRange 1..MAX_FETCHES_PER_WINDOW
    }

    private fun registerExpiredOutageCases() {
        given("AC12 받아 둔 키가 허용 기간을 지나고 키 서버가 계속 실패하면") {
            `when`("Apple 로그인을 5번 시도하면") {
                then("AC12 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 30초 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, SHORT_TTL, RATE_LIMIT_30S, SHORT_OUTAGE_TOLERANCE)
                    assertExpiredOutage(origin, verifier, appleToken(KEY_1))
                }
            }
            `when`("Kakao 로그인을 5번 시도하면") {
                then("AC12 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 30초 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, SHORT_TTL, RATE_LIMIT_30S, SHORT_OUTAGE_TOLERANCE)
                    assertExpiredOutage(origin, verifier, kakaoToken(KEY_1))
                }
            }
        }
    }

    private fun assertUnknownKidRejected(
        origin: FakeOrigin,
        verifier: SocialVerifier,
        knownToken: IdToken,
        unknownToken: IdToken,
        assertRejected: (() -> Unit) -> Unit,
    ) {
        verifier.verifyAndExtract(knownToken, NONCE).subject shouldBe SUBJECT
        repeat(FIVE_ATTEMPTS) { assertRejected { verifier.verifyAndExtract(unknownToken, NONCE) } }
        origin.failing = true
        Thread.sleep(PAST_SHORT_TTL_MILLIS)
        repeat(FIVE_ATTEMPTS) { assertRejected { verifier.verifyAndExtract(unknownToken, NONCE) } }
    }

    private fun registerUnknownKidCases() {
        given("AC13 쓸 수 있는 키 묶음이 있을 때") {
            `when`("Apple에 모르는 kid 토큰을 정상 상태와 장애(허용 기간 내) 상태에서 반복 전송하면") {
                then("AC13 매번 401(InvalidJwtException)이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, SHORT_TTL, RATE_LIMIT_30S, LONG_OUTAGE_TOLERANCE)
                    assertUnknownKidRejected(origin, verifier, appleToken(KEY_1), appleToken(KEY_2)) {
                        shouldThrow<InvalidJwtException>(it)
                    }
                }
            }
            `when`("Kakao에 모르는 kid 토큰을 정상 상태와 장애(허용 기간 내) 상태에서 반복 전송하면") {
                then("AC13 매번 401(BadJwtException)이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, SHORT_TTL, RATE_LIMIT_30S, LONG_OUTAGE_TOLERANCE)
                    assertUnknownKidRejected(origin, verifier, kakaoToken(KEY_1), kakaoToken(KEY_2)) {
                        shouldThrow<BadJwtException>(it)
                    }
                }
            }
        }
    }

    private fun assertRecovery(origin: FakeOrigin, verifier: SocialVerifier, token: IdToken) {
        repeat(FIVE_ATTEMPTS) {
            assertProviderUnavailable { verifier.verifyAndExtract(token, NONCE) }
        }
        origin.failing = false
        Thread.sleep(PAST_SHORT_RATE_LIMIT_MILLIS)
        verifier.verifyAndExtract(token, NONCE).subject shouldBe SUBJECT
    }

    private fun registerRecoveryCases() {
        given("AC14 키 서버가 돌아오고 조회 제한 시간이 지난 뒤") {
            `when`("키 없이 실패하던 Apple에서 정상 토큰을 보내면") {
                then("AC14 로그인에 성공한다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    assertRecovery(origin, appleVerifier(origin, SHORT_TTL, SHORT_RATE_LIMIT), appleToken(KEY_1))
                }
            }
            `when`("키 없이 실패하던 Kakao에서 정상 토큰을 보내면") {
                then("AC14 로그인에 성공한다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    assertRecovery(origin, kakaoVerifier(origin, SHORT_TTL, SHORT_RATE_LIMIT), kakaoToken(KEY_1))
                }
            }
        }
    }

    private fun assertKnownKidDuringRateLimit(
        verifier: SocialVerifier,
        knownToken: IdToken,
        unknownToken: IdToken,
        assertRejected: (() -> Unit) -> Unit,
    ) {
        verifier.verifyAndExtract(knownToken, NONCE).subject shouldBe SUBJECT
        repeat(FIVE_ATTEMPTS) { assertRejected { verifier.verifyAndExtract(unknownToken, NONCE) } }
        Thread.sleep(PAST_MEDIUM_TTL_MILLIS)
        assertSuccessOrProviderUnavailable { verifier.verifyAndExtract(knownToken, NONCE).subject }
    }

    private fun registerKnownKidDuringRateLimitCases() {
        given("AC27 모르는 kid로 재조회 제한에 걸린 채 캐시 TTL이 만료됐을 때") {
            `when`("Apple에 받아 둔 키로 서명된 정상 토큰을 보내면") {
                then("AC27 401이 아니라 성공하거나 503이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, MEDIUM_TTL, RATE_LIMIT_30S, LONG_OUTAGE_TOLERANCE)
                    assertKnownKidDuringRateLimit(verifier, appleToken(KEY_1), appleToken(KEY_2)) {
                        shouldThrow<InvalidJwtException>(it)
                    }
                }
            }
            `when`("Kakao에 받아 둔 키로 서명된 정상 토큰을 보내면") {
                then("AC27 401이 아니라 성공하거나 503이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, MEDIUM_TTL, RATE_LIMIT_30S, LONG_OUTAGE_TOLERANCE)
                    assertKnownKidDuringRateLimit(verifier, kakaoToken(KEY_1), kakaoToken(KEY_2)) {
                        shouldThrow<BadJwtException>(it)
                    }
                }
            }
        }
    }

    private fun assertProviderUnavailable(block: () -> Unit) {
        shouldThrow<ExternalServiceException>(block).errorCode shouldBe ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE
    }

    private fun assertSuccessOrProviderUnavailable(block: () -> String) {
        try {
            block() shouldBe SUBJECT
        } catch (e: ExternalServiceException) {
            e.errorCode shouldBe ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE
        }
    }

    private fun appleVerifier(
        origin: JWKSetSource<SecurityContext>,
        cacheTtl: Duration,
        rateLimitInterval: Duration,
        outageTolerance: Duration = LONG_OUTAGE_TOLERANCE,
    ): AppleVerifier {
        val cache = AppleJwksCache.create(origin, cacheTtl, outageTolerance, rateLimitInterval)
        return AppleVerifier(AppleJwtDecoder(APPLE_PROPS, cache), SimpleMeterRegistry())
    }

    private fun kakaoVerifier(
        origin: JWKSetSource<SecurityContext>,
        cacheTtl: Duration,
        rateLimitInterval: Duration,
        outageTolerance: Duration = LONG_OUTAGE_TOLERANCE,
    ): KakaoVerifier {
        val source = KakaoJwkSource.create(origin, cacheTtl, outageTolerance, rateLimitInterval)
        val processor = DefaultJWTProcessor<SecurityContext>()
        processor.jwsKeySelector = JWSVerificationKeySelector(JWSAlgorithm.RS256, source)
        processor.setJWTClaimsSetVerifier { _, _ -> }
        val decoder = NimbusJwtDecoder(processor)
        decoder.setJwtValidator(
            DelegatingOAuth2TokenValidator(
                JwtTimestampValidator(),
                JwtIssuerValidator(KAKAO_PROPS.issuer),
                AudienceValidator(KAKAO_PROPS.clientId),
            ),
        )
        return KakaoVerifier(KAKAO_PROPS, decoder, SimpleMeterRegistry(), RestClient.create())
    }

    private fun appleToken(key: RSAKey): IdToken =
        IdToken(signToken(key, APPLE_PROPS.issuer, APPLE_PROPS.clientId, sha256Hex(NONCE)))

    private fun kakaoToken(key: RSAKey): IdToken =
        IdToken(signToken(key, KAKAO_PROPS.issuer, KAKAO_PROPS.clientId, NONCE))

    private fun signToken(key: RSAKey, issuer: String, audience: String, nonceClaim: String): String {
        val now = Instant.now()
        val claims = JWTClaimsSet.Builder()
            .issuer(issuer)
            .audience(audience)
            .subject(SUBJECT)
            .claim("nonce", nonceClaim)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(TOKEN_LIFETIME_SECONDS)))
            .build()
        val jwt = SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.keyID).build(), claims)
        jwt.sign(RSASSASigner(key))
        return jwt.serialize()
    }

    private fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private class FakeOrigin(
        var keySet: JWKSet,
        var failing: Boolean = false,
    ) : JWKSetSource<SecurityContext> {
        var calls = 0

        override fun getJWKSet(
            refreshEvaluator: JWKSetCacheRefreshEvaluator,
            currentTime: Long,
            context: SecurityContext?,
        ): JWKSet {
            calls++
            if (failing) throw JWKSetRetrievalException("JWKS unavailable", IOException("connection refused"))
            return keySet
        }

        override fun close() = Unit
    }

    private companion object {
        const val KID_1 = "provider-key-1"
        const val KID_2 = "provider-key-2"
        const val SUBJECT = "provider-sub-123"
        const val NONCE = "test-nonce"
        const val RSA_KEY_SIZE = 2048
        const val FIVE_ATTEMPTS = 5
        const val MAX_FETCHES_PER_WINDOW = 2
        const val TOKEN_LIFETIME_SECONDS = 600L

        val SHORT_TTL: Duration = Duration.ofMillis(100)
        val MEDIUM_TTL: Duration = Duration.ofMillis(250)
        val LONG_TTL: Duration = Duration.ofMinutes(10)
        val SHORT_OUTAGE_TOLERANCE: Duration = Duration.ofMillis(300)
        val LONG_OUTAGE_TOLERANCE: Duration = Duration.ofHours(24)
        val SHORT_RATE_LIMIT: Duration = Duration.ofMillis(250)
        val RATE_LIMIT_30S: Duration = Duration.ofSeconds(30)

        const val PAST_SHORT_TTL_MILLIS = 200L
        const val PAST_MEDIUM_TTL_MILLIS = 400L
        const val PAST_OUTAGE_TOLERANCE_MILLIS = 450L
        const val PAST_SHORT_RATE_LIMIT_MILLIS = 400L

        val KEY_1: RSAKey = RSAKeyGenerator(RSA_KEY_SIZE).keyID(KID_1).generate()
        val KEY_2: RSAKey = RSAKeyGenerator(RSA_KEY_SIZE).keyID(KID_2).generate()

        val APPLE_PROPS = AppleOidcProperties(
            issuer = "https://appleid.apple.com",
            jwksUri = "https://appleid.apple.com/auth/keys",
            clientId = "test-apple-client",
            clockSkewSeconds = 60,
            jwkCacheTtlMinutes = 10,
        )
        val KAKAO_PROPS = KakaoOidcProperties(
            issuer = "https://kauth.kakao.com",
            jwksUri = "https://kauth.kakao.com/oauth/keys",
            accessTokenInfoUri = "https://kauth.kakao.com/v1/user/access_token_info",
            userInfoUri = "https://kapi.kakao.com/v2/user/me",
            clientId = "test-client-id",
            appId = "12345678",
            clockSkewSeconds = 60,
            jwkCacheTtlMinutes = 10,
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/TimeoutAcceptanceTest.kt`
Cases: AC9, AC10

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.social.google.BoundedHttpTransport
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.config.DiscordProperties
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.json.webtoken.JsonWebSignature
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import com.sun.net.httpserver.HttpServer
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.InetSocketAddress
import java.security.KeyPairGenerator
import java.time.Duration
import java.time.Instant
import java.util.Optional
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

/**
 * AC9, AC10: 3 s connect and read timeouts on Google certificate fetching and Discord alert sending,
 * with warning log and non-blocking caller behavior for Discord.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class TimeoutAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var googleIdTokenVerifier: GoogleIdTokenVerifier

    private fun googleLogin(token: String): Pair<Long, ResponseEntity<String>> {
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        val body = mapOf("authProvider" to "GOOGLE", "idToken" to token)
        val startNs = System.nanoTime()
        val response = rest.postForEntity("/api/v1/auth/login", HttpEntity(body, headers), String::class.java)
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
        return elapsedMs to response
    }

    private fun sampleGoogleIdToken(): String {
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(RSA_KEY_SIZE) }.generateKeyPair()
        val now = Instant.now().epochSecond
        val payload = GoogleIdToken.Payload()
            .setIssuer("https://accounts.google.com")
            .setAudience("test-android-client")
            .setSubject("google-sub-timeout")
            .setIssuedAtTimeSeconds(now)
            .setExpirationTimeSeconds(now + TOKEN_LIFETIME_SECONDS)
            .setNonce("timeout-nonce")
        val header = JsonWebSignature.Header().setAlgorithm("RS256").setKeyId("timeout-kid")
        return JsonWebSignature.signUsingRsaSha256(keyPair.private, GsonFactory.getDefaultInstance(), header, payload)
    }

    private fun registerGoogleTimeoutCases() {
        given("AC9 Google 공개키 서버가 응답하지 않을 때") {
            then("AC9 연결·응답 제한 설정값이 모두 3초다") {
                val transport = googleIdTokenVerifier.publicKeysManager.transport
                transport.shouldBeInstanceOf<BoundedHttpTransport>()
                transport.connectTimeout shouldBe EXPECTED_TIMEOUT
                transport.readTimeout shouldBe EXPECTED_TIMEOUT
            }
            then("AC9 차례로 3번 로그인하면 매번 3초 제한 안에 503 SOCIAL_PROVIDER_UNAVAILABLE을 반환한다") {
                val token = sampleGoogleIdToken()
                repeat(SEQUENTIAL_LOGIN_ATTEMPTS) {
                    val (elapsedMs, response) = googleLogin(token)
                    elapsedMs shouldBeLessThan MAX_TIMEOUT_ELAPSED_MILLIS
                    response.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
                    mapper.readTree(response.body)["errorCode"].asText() shouldBe
                        ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE.name
                }
                googleServer.requestCount.get() shouldBe SEQUENTIAL_LOGIN_ATTEMPTS
            }
        }
    }

    private fun registerDiscordTimeoutConfigCases() {
        given("AC10 Discord 웹훅 타임아웃 설정에서") {
            then("AC10 연결·응답 제한 상수와 실제 HttpClient 연결 제한이 모두 3초다") {
                DiscordAlertService.CONNECT_TIMEOUT shouldBe EXPECTED_TIMEOUT
                DiscordAlertService.READ_TIMEOUT shouldBe EXPECTED_TIMEOUT
                val sut = DiscordAlertService(DiscordProperties(webhookUrl = "http://127.0.0.1:9/webhook"))
                sut.httpClient.connectTimeout() shouldBe Optional.of(EXPECTED_TIMEOUT)
            }
        }
    }

    private fun registerDiscordTimeoutBehaviorCases() {
        given("AC10 Discord 웹훅 서버가 응답하지 않을 때") {
            then("AC10 호출자는 기다리지 않고 반환되며 3초 제한 안에 끊기고 경고 로그를 남긴다") {
                HangingServer(HOLD_MILLIS).use { server ->
                    val sut = DiscordAlertService(DiscordProperties(webhookUrl = "${server.baseUrl}/webhook"))
                    withWarningLogAppender { appender ->
                        assertDiscordTimesOut(sut, server, appender)
                    }
                }
            }
        }
    }

    private fun withWarningLogAppender(block: (ListAppender<ILoggingEvent>) -> Unit) {
        val logger = LoggerFactory.getLogger(DiscordAlertService::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)
        try {
            block(appender)
        } finally {
            logger.detachAppender(appender)
            appender.stop()
        }
    }

    private fun assertDiscordTimesOut(
        sut: DiscordAlertService,
        server: HangingServer,
        appender: ListAppender<ILoggingEvent>,
    ) {
        val startedNs = System.nanoTime()
        sut.sendAlert(sampleRequest(), HTTP_SERVER_ERROR, "RuntimeException", "timeout check")
        val callerElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)

        callerElapsedMs shouldBeLessThan MAX_CALLER_BLOCK_MILLIS
        server.received.await(RECEIVE_WAIT_SECONDS, TimeUnit.SECONDS) shouldBe true
        eventually(WARN_WAIT_SECONDS.seconds) {
            appender.list.any { it.level == Level.WARN } shouldBe true
        }
        val warnElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
        warnElapsedMs shouldBeLessThan MAX_TIMEOUT_ELAPSED_MILLIS
    }

    private fun sampleRequest(): HttpServletRequest = mockk<HttpServletRequest>().apply {
        every { method } returns "GET"
        every { requestURI } returns "/api/timeout-test"
    }

    init {
        extensions(SpringExtension())

        afterSpec { googleServer.close() }

        registerGoogleTimeoutCases()
        registerDiscordTimeoutConfigCases()
        registerDiscordTimeoutBehaviorCases()
    }

    private class HangingServer(private val holdMillis: Long) : AutoCloseable {
        val received = CountDownLatch(1)
        val requestCount = AtomicInteger(0)
        private val release = CountDownLatch(1)
        private val executor = Executors.newCachedThreadPool()
        private val server = HttpServer.create(InetSocketAddress(LOOPBACK, 0), 0)

        init {
            server.executor = executor
            server.createContext("/") { exchange ->
                requestCount.incrementAndGet()
                received.countDown()
                release.await(holdMillis, TimeUnit.MILLISECONDS)
                val body = "{}".toByteArray()
                exchange.sendResponseHeaders(HTTP_OK, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            server.start()
        }

        val baseUrl: String get() = "http://$LOOPBACK:${server.address.port}"

        override fun close() {
            release.countDown()
            server.stop(0)
            executor.shutdown()
            executor.awaitTermination(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)
        }
    }

    companion object {
        private const val LOOPBACK = "127.0.0.1"
        private const val HTTP_OK = 200
        private const val HTTP_SERVER_ERROR = 500
        private const val HOLD_MILLIS = 8_000L
        private const val SHUTDOWN_WAIT_SECONDS = 2L
        private const val RECEIVE_WAIT_SECONDS = 2L
        private const val WARN_WAIT_SECONDS = 5L
        private const val MAX_CALLER_BLOCK_MILLIS = 500L
        private const val MAX_TIMEOUT_ELAPSED_MILLIS = 5_000L
        private const val SEQUENTIAL_LOGIN_ATTEMPTS = 3
        private const val RSA_KEY_SIZE = 2048
        private const val TOKEN_LIFETIME_SECONDS = 600L
        private val EXPECTED_TIMEOUT: Duration = Duration.ofSeconds(3)
        private val googleServer = HangingServer(HOLD_MILLIS)

        @JvmStatic
        @DynamicPropertySource
        fun googleProps(registry: DynamicPropertyRegistry) {
            registry.add("auth.google.certs-url") { "${googleServer.baseUrl}/oauth2/v1/certs" }
        }
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/WithdrawnUserPurgeAcceptanceTest.kt`
Cases: AC25, AC26

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.config.OracleProps
import com.dogGetDrunk.meetjyou.image.ImageTarget
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.UserImgService
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.WithdrawnUserPurgeScheduler
import com.dogGetDrunk.meetjyou.user.WithdrawnUserPurgeService
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.oracle.bmc.model.BmcException
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.test.util.ReflectionTestUtils

/**
 * AC25, AC26: expired withdrawal purge deletes original and thumbnail profile objects for every
 * target regardless of hasProfileImage, treats 404 as gone, excludes failed targets with one alert,
 * and retries them on the next run.
 */
class WithdrawnUserPurgeAcceptanceTest : BehaviorSpec() {
    private val purgeService = mockk<WithdrawnUserPurgeService>(relaxed = true)
    private val objectStorageClient = mockk<ObjectStorageClient>()
    private val discordAlertService = mockk<DiscordAlertService>(relaxed = true)
    private val oracleProps = OracleProps(
        bucketName = "test-bucket",
        namespace = "test-namespace",
        parExpirationMinutes = 60,
        region = "ap-seoul-1",
    )
    private val userImgService = UserImgService(OracleObjectStorageService(objectStorageClient, oracleProps))
    private val sut = WithdrawnUserPurgeScheduler(purgeService, userImgService, discordAlertService)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun userWith(id: Long, nickname: String, hasImage: Boolean): User {
        val user = UserFixtures.user(email = "$nickname@example.com", nickname = nickname, externalId = nickname)
        user.hasProfileImage = hasImage
        ReflectionTestUtils.setField(user, "id", id)
        return user
    }

    private fun profileObjects(user: User): List<String> = listOf(
        ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(user.uuid),
        ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(user.uuid),
    )

    private fun stubDeletes(failures: Set<String> = emptySet(), absent: Set<String> = emptySet()) {
        every { objectStorageClient.deleteObject(any<DeleteObjectRequest>()) } answers {
            val name = firstArg<DeleteObjectRequest>().objectName
            when (name) {
                in failures -> throw BmcException(OCI_SERVER_ERROR, "Internal error", "InternalError", "req")
                in absent -> throw BmcException(OCI_NOT_FOUND, "Not found", "ObjectNotFound", "req")
                else -> DeleteObjectResponse.builder().build()
            }
        }
    }

    init {
        beforeEach { clearAllMocks() }

        given("AC25 탈퇴 30일이 지난 회원이 사진 표시 켜짐·꺼짐으로 섞여 있으면") {
            val withPhoto = userWith(1L, "img", hasImage = true)
            val withoutPhoto = userWith(2L, "noimg", hasImage = false)
            val withPhotoObjects = profileObjects(withPhoto)
            val withoutPhotoObjects = profileObjects(withoutPhoto)

            `when`("정리 스케줄러가 돌면") {
                then("AC25 둘 다 원본과 썸네일을 지운 뒤 DB를 정리하고(404는 성공) 알림을 보내지 않는다") {
                    every { purgeService.findPurgeTargets(any()) } returns listOf(withPhoto, withoutPhoto)
                    stubDeletes(absent = withoutPhotoObjects.toSet())

                    sut.purgeExpiredWithdrawals()

                    verifyOrder {
                        objectStorageClient.deleteObject(match { it.objectName == withPhotoObjects[0] })
                        objectStorageClient.deleteObject(match { it.objectName == withPhotoObjects[1] })
                        objectStorageClient.deleteObject(match { it.objectName == withoutPhotoObjects[0] })
                        objectStorageClient.deleteObject(match { it.objectName == withoutPhotoObjects[1] })
                        purgeService.purge(listOf(withPhoto.id, withoutPhoto.id), any())
                    }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("AC26 일부 회원의 프로필 파일 삭제가 실패하면") {
            val failedWithPhoto = userWith(1L, "fimg", hasImage = true)
            val failedNoPhoto = userWith(2L, "fnoimg", hasImage = false)
            val okWithPhoto = userWith(3L, "okimg", hasImage = true)
            val okNoPhoto = userWith(4L, "oknoimg", hasImage = false)

            `when`("첫 실행에서 실패하고 다음 날 복구 후 재실행하면") {
                then("AC26 실패한 둘만 제외하고 알림 1건을 보내며 다음 날 둘을 삭제·정리한다") {
                    val allTargets = listOf(failedWithPhoto, failedNoPhoto, okWithPhoto, okNoPhoto)
                    every { purgeService.findPurgeTargets(any()) } returns allTargets
                    stubDeletes(
                        failures = setOf(
                            ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(failedWithPhoto.uuid),
                            ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(failedNoPhoto.uuid),
                        ),
                        absent = profileObjects(okNoPhoto).toSet(),
                    )
                    val summary = slot<String>()
                    val detail = slot<String>()

                    sut.purgeExpiredWithdrawals()

                    verify(exactly = 1) { purgeService.purge(listOf(okWithPhoto.id, okNoPhoto.id), any()) }
                    verify(exactly = 1) {
                        discordAlertService.sendOperationalAlert(any(), any(), capture(summary), capture(detail))
                    }
                    val alertText = "${summary.captured} ${detail.captured}"
                    summary.captured shouldContain "2"
                    alertText shouldContain failedWithPhoto.uuid.toString()
                    alertText shouldContain failedNoPhoto.uuid.toString()
                    alertText shouldNotContain okWithPhoto.uuid.toString()
                    alertText shouldNotContain okNoPhoto.uuid.toString()

                    clearAllMocks()
                    every { purgeService.findPurgeTargets(any()) } returns listOf(failedWithPhoto, failedNoPhoto)
                    stubDeletes()

                    sut.purgeExpiredWithdrawals()

                    verify(exactly = 1) { purgeService.purge(listOf(failedWithPhoto.id, failedNoPhoto.id), any()) }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("AC26 사진 표시 꺼짐 회원만 있고 파일 삭제가 실패하면") {
            val onlyTarget = userWith(1L, "onlynoimg", hasImage = false)

            `when`("정리 스케줄러가 돌면") {
                then("AC26 DB 정리를 부르지 않고 알림 1건을 보낸다") {
                    every { purgeService.findPurgeTargets(any()) } returns listOf(onlyTarget)
                    stubDeletes(failures = setOf(ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(onlyTarget.uuid)))

                    sut.purgeExpiredWithdrawals()

                    verify(exactly = 0) { purgeService.purge(any(), any()) }
                    verify(exactly = 1) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }
    }

    private companion object {
        const val OCI_SERVER_ERROR = 500
        const val OCI_NOT_FOUND = 404
    }
}
```

## Questions

None.
