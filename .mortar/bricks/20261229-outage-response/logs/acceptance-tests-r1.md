## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid / invalid partitions | Expected outcome |
|---|---|---|---|
| AC1 | DB pool state × auth cache × route | Exhausted pool, uncached valid user, private route | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC2 | DB pool state × auth cache × route | Exhausted pool, uncached valid user, DB-using public GET route | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC3 | DB pool state × token presence × route | Exhausted pool, no token, DB-using public GET route | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC4 | Token validity | Valid (AC1/AC2/AC5) / invalid: expired, forged signature, malformed, refresh-as-bearer | Private: 401, 0 alerts (both DB states). Public DB read: 200 (healthy DB), 503 `DATABASE_UNAVAILABLE` + 1 alert (exhausted DB) |
| AC8 | Terms UUID & visibility | Missing UUID / superseded (inaccessible) version / malformed UUID | 404 `TERMS_NOT_FOUND` / 409 `INACTIVE_TERMS_ACCESS` / 400 `INVALID_TERMS_UUID`; 0 OCI calls |
| AC11 | Provider JWKS cache state | No key set fetched, origin failing (Kakao, Apple) | 503 `SOCIAL_PROVIDER_UNAVAILABLE` on every attempt; at most 2 origin calls per 30 s |
| AC12 | Provider JWKS cache state | Key set aged `>= outageTolerance`, origin failing (Kakao, Apple) | 503 `SOCIAL_PROVIDER_UNAVAILABLE` on every attempt; at most 2 origin calls per 30 s |
| AC13 | Token kid × key set state | Unknown kid with fresh set / unknown kid with stale set within `outageTolerance` (Kakao, Apple) | 401 (`InvalidJwtException` / `BadJwtException`) on every attempt |
| AC15 | Post download visibility | Visible public / visible private (`isPublic = false`) / visible post with deleted images | 200 with PAR URL |
| AC16 | Post download visibility | Missing UUID / hidden draft (`hidden = true`) | 404 `POST_NOT_FOUND`; 0 OCI calls |
| AC17 | Bulk thumbnail mix | Visible public + missing + hidden + visible private + duplicate visible + duplicate hidden | 200, same length and order, `null` only at missing/hidden slots, 0 OCI calls for non-visible slots |
| AC20 | Legacy party upload on draft | Host uploads via `/parties/{partyUuid}/img/par/upload` for hidden draft | 200 with 2 PARs |
| AC21 | Profile image delete failure | Original fails / thumbnail fails / both fail | 503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert (503), both deletes attempted, `hasProfileImage` stays `true` |
| AC22 | Profile image delete retry | Both succeed (200) / already absent (404) | 204, `hasProfileImage` becomes `false` |
| AC23 | Post & legacy party image delete | Original fails / thumbnail fails / both fail; success (200) / already absent (404) | Failure: 503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert (503), both deletes attempted. Success/404: 204 |
| AC25 | Purge target photo flag × OCI result | `hasProfileImage = true` (200) / `hasProfileImage = false` (404 already absent) | Both original and thumbnail deleted for every target before DB purge, 0 alerts |
| AC28 | DB exception category | Connection failures (`CannotGetJdbcConnectionException`, `JDBCConnectionException`, `SQLTransientConnectionException`, `SQLNonTransientConnectionException`, `SQLRecoverableException`) vs non-connection failures (`BadSqlGrammarException`, `TransactionSystemException`, `QueryTimeoutException`, cyclic non-connection cause chain) | Connection: 503 `DATABASE_UNAVAILABLE`, 1 alert (503). Non-connection: 500 `INTERNAL_SERVER_ERROR`, 1 alert (500), never 503 |

### Boundary value analysis

| Case | Ordered parameter | Boundary values tested | Expected outcome |
|---|---|---|---|
| AC9 | Google cert fetch connect & read timeout | Configured value `3s`; 3 sequential calls against 8 s hanging server | `connectTimeout = 3s`, `readTimeout = 3s`; each call returns 503 `SOCIAL_PROVIDER_UNAVAILABLE` well under 8 s |
| AC10 | Discord webhook connect & read timeout | Configured value `3s`; call against 8 s hanging server | `CONNECT_TIMEOUT = 3s`, `READ_TIMEOUT = 3s`, `httpClient.connectTimeout() = 3s`; caller returns immediately (< 500 ms), `WARN` logged well under 8 s |
| AC11 | Origin fetches per rate-limit window; attempt ordinal | Attempts 1, 2, 3, 4, 5 within `30s` window | Every attempt 503; origin calls in `1..2` |
| AC12 | Snapshot age vs `outageTolerance`; attempt ordinal | Age `> outageTolerance` (300 ms tolerance, 450 ms elapsed); attempts 1..5 within `30s` | Every attempt 503; origin calls in `1..2` |
| AC18 | Bulk thumbnail list size | `0` (below min), `1` (min valid), `50` (max valid), `51` (above max), all non-visible | `0` and `51`: 400 `INVALID_INPUT_VALUE`, 0 DB queries, 0 OCI calls. `1`, `50`, all non-visible: 200, 1 DB query (all non-visible: all `null`, 0 OCI calls) |

### Decision table testing

| Case | Conditions | Expected outcome |
|---|---|---|
| AC1 | DB pool exhausted, valid uncached token, private endpoint | 503 `DATABASE_UNAVAILABLE`, 1 alert (503), filter chain stopped |
| AC2 | DB pool exhausted, valid uncached token, DB-using public GET | 503 `DATABASE_UNAVAILABLE`, 1 alert (503), filter chain stopped |
| AC3 | DB pool exhausted, no token, DB-using public GET | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC4a | DB healthy, invalid token, private endpoint | 401, 0 alerts |
| AC4b | DB healthy, invalid token, DB-using public GET | 200 (anonymous), 0 alerts |
| AC4c | DB pool exhausted, invalid token, private endpoint | 401, 0 alerts |
| AC4d | DB pool exhausted, invalid token, DB-using public GET | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC6 | Current terms, uncached key, OCI PAR call in flight | 200, `transactionActive = false`, `activeConnections = 0` |
| AC7 | Admin user, upload PAR call in flight | 200, `transactionActive = false`, `activeConnections = 0` |
| AC19 | Visible post (single or bulk), OCI PAR call in flight | 200, `transactionActive = false`, `activeConnections = 0` |
| AC24 | Multi-post `DeletedImageOwnersEvent`, first post delete throws | Second post's original and thumbnail are still deleted |
| AC26 | Mixed purge targets: photo-on fails, photo-off fails, photo-on ok, photo-off 404 | Only succeeded 2 purged, 1 operational alert with count 2 and failed UUIDs only; all-fail skips purge with 1 alert |
| AC28 | Non-connection DB failure (incl. cyclic cause chain) | 500 `INTERNAL_SERVER_ERROR`, 1 alert (500), no 503, no crash |

### State transition testing

| Case | From state | Event | To state / outcome | Forbidden transition |
|---|---|---|---|---|
| AC5 | DB pool exhausted, request failed with 503 | Pool connections released; same valid token resent | 200 OK (no failure cached) | Failure must not stick in `AuthenticatedUserCache` |
| AC12 | Valid cached key set | Origin fails and elapsed time exceeds `outageTolerance` | Outage state; attempts 1..5 return 503 | Must not return stale expired key or 401 |
| AC14 | Outage / rate-limited state | Origin recovers and `rateLimitInterval` elapses | Valid token succeeds (both no-prior-key and rotated-key recovery) | Must not stay stuck returning 503/401 |
| AC21 → AC22 | `hasProfileImage = true` | Delete fails (503) → storage recovers (200 / 404) → retry delete | After failure: stays `true`. After retry: 204, becomes `false` | Flag must not clear on failed delete |
| AC26 | Expired withdrawn users (photo-on and photo-off) | Day 1 delete fails → excluded → Day 2 delete succeeds | Day 1: excluded, 1 alert. Day 2: deleted and purged, 0 alerts | Must not purge user whose file deletion failed |
| AC27 | Cached key set, unknown-kid requests exhaust rate limit | Cache TTL expires while rate limit still active; known-kid valid token arrives | Login succeeds or returns 503 | Must not return 401 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/DatabaseOutageAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC28

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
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
import io.mockk.mockk
import jakarta.servlet.http.HttpServletRequest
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
                    val user = newUser()
                    val token = jwtProvider.generateAccessToken(user.uuid, user.role)
                    withExhaustedPool {
                        assertDatabaseUnavailable(get(PRIVATE_PATH, token))
                    }
                }
            }

            `when`("캐시에 없는 사용자가 유효한 토큰으로 DB를 쓰는 공개 조회 경로를 요청하면") {
                then("AC2 503 DATABASE_UNAVAILABLE과 운영 알림 1건을 반환한다") {
                    val user = newUser()
                    val token = jwtProvider.generateAccessToken(user.uuid, user.role)
                    withExhaustedPool {
                        assertDatabaseUnavailable(get(PUBLIC_DB_READ_PATH, token))
                    }
                }
            }

            `when`("토큰 없이 DB를 쓰는 공개 조회 경로를 요청하면") {
                then("AC3 503 DATABASE_UNAVAILABLE과 운영 알림 1건을 반환한다") {
                    withExhaustedPool {
                        assertDatabaseUnavailable(get(PUBLIC_DB_READ_PATH))
                    }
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
        val before = io.mockk.mockingDetails(alertMock)
        mvc.get(path).andExpect {
            status { isEqualTo(expectedStatus.value()) }
            jsonPath("$.errorCode") { value(expectedCode.name) }
        }
        val sentStatuses = before.invocations
            .filter { it.method.name == SEND_ALERT_METHOD }
            .map { it.arguments[STATUS_ARG_INDEX] as Int }
        sentStatuses.lastOrNull() shouldBe expectedStatus.value()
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
        fun transientConnection(): Unit = throw DataAccessResourceFailureException("transient", SQLTransientConnectionException("timeout"))

        @GetMapping("/test/db/sql-nontransient-conn")
        fun nonTransientConnection(): Unit =
            throw DataAccessResourceFailureException("non-transient", SQLNonTransientConnectionException("rejected"))

        @GetMapping("/test/db/sql-recoverable")
        fun recoverable(): Unit = throw DataAccessResourceFailureException("comms", SQLRecoverableException("link failure"))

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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ProviderJwkOutageAcceptanceTest.kt`
Cases: AC11, AC12, AC13, AC14, AC27

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.AudienceValidator
import com.dogGetDrunk.meetjyou.auth.social.IdToken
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

    private fun registerExpiredOutageCases() {
        given("AC12 받아 둔 키가 허용 기간을 지나고 키 서버가 계속 실패하면") {
            `when`("Apple 로그인을 5번 시도하면") {
                then("AC12 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 30초 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, SHORT_TTL, RATE_LIMIT_30S, SHORT_OUTAGE_TOLERANCE)
                    verifier.verifyAndExtract(appleToken(KEY_1), NONCE).subject shouldBe SUBJECT
                    origin.failing = true
                    Thread.sleep(PAST_OUTAGE_TOLERANCE_MILLIS)

                    repeat(FIVE_ATTEMPTS) {
                        assertProviderUnavailable { verifier.verifyAndExtract(appleToken(KEY_1), NONCE) }
                    }
                    origin.calls shouldBeInRange 1..MAX_FETCHES_PER_WINDOW
                }
            }

            `when`("Kakao 로그인을 5번 시도하면") {
                then("AC12 매번 503 SOCIAL_PROVIDER_UNAVAILABLE이고 30초 내 호출은 최대 2회다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, SHORT_TTL, RATE_LIMIT_30S, SHORT_OUTAGE_TOLERANCE)
                    verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE).subject shouldBe SUBJECT
                    origin.failing = true
                    Thread.sleep(PAST_OUTAGE_TOLERANCE_MILLIS)

                    repeat(FIVE_ATTEMPTS) {
                        assertProviderUnavailable { verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE) }
                    }
                    origin.calls shouldBeInRange 1..MAX_FETCHES_PER_WINDOW
                }
            }
        }
    }

    private fun registerUnknownKidCases() {
        given("AC13 쓸 수 있는 키 묶음이 있을 때") {
            `when`("Apple에 모르는 kid 토큰을 정상 상태와 장애(허용 기간 내) 상태에서 반복 전송하면") {
                then("AC13 매번 401(InvalidJwtException)이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, SHORT_TTL, RATE_LIMIT_30S, LONG_OUTAGE_TOLERANCE)
                    verifier.verifyAndExtract(appleToken(KEY_1), NONCE).subject shouldBe SUBJECT
                    repeat(FIVE_ATTEMPTS) {
                        shouldThrow<InvalidJwtException> { verifier.verifyAndExtract(appleToken(KEY_2), NONCE) }
                    }
                    origin.failing = true
                    Thread.sleep(PAST_SHORT_TTL_MILLIS)
                    repeat(FIVE_ATTEMPTS) {
                        shouldThrow<InvalidJwtException> { verifier.verifyAndExtract(appleToken(KEY_2), NONCE) }
                    }
                }
            }

            `when`("Kakao에 모르는 kid 토큰을 정상 상태와 장애(허용 기간 내) 상태에서 반복 전송하면") {
                then("AC13 매번 401(BadJwtException)이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, SHORT_TTL, RATE_LIMIT_30S, LONG_OUTAGE_TOLERANCE)
                    verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE).subject shouldBe SUBJECT
                    repeat(FIVE_ATTEMPTS) {
                        shouldThrow<BadJwtException> { verifier.verifyAndExtract(kakaoToken(KEY_2), NONCE) }
                    }
                    origin.failing = true
                    Thread.sleep(PAST_SHORT_TTL_MILLIS)
                    repeat(FIVE_ATTEMPTS) {
                        shouldThrow<BadJwtException> { verifier.verifyAndExtract(kakaoToken(KEY_2), NONCE) }
                    }
                }
            }
        }
    }

    private fun registerRecoveryCases() {
        given("AC14 키 서버가 돌아오고 조회 제한 시간이 지난 뒤") {
            `when`("키 없이 실패하던 Apple에서 정상 토큰을 보내면") {
                then("AC14 로그인에 성공한다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    val verifier = appleVerifier(origin, SHORT_TTL, SHORT_RATE_LIMIT)
                    repeat(FIVE_ATTEMPTS) {
                        assertProviderUnavailable { verifier.verifyAndExtract(appleToken(KEY_1), NONCE) }
                    }
                    origin.failing = false
                    Thread.sleep(PAST_SHORT_RATE_LIMIT_MILLIS)
                    verifier.verifyAndExtract(appleToken(KEY_1), NONCE).subject shouldBe SUBJECT
                }
            }

            `when`("키 없이 실패하던 Kakao에서 정상 토큰을 보내면") {
                then("AC14 로그인에 성공한다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()), failing = true)
                    val verifier = kakaoVerifier(origin, SHORT_TTL, SHORT_RATE_LIMIT)
                    repeat(FIVE_ATTEMPTS) {
                        assertProviderUnavailable { verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE) }
                    }
                    origin.failing = false
                    Thread.sleep(PAST_SHORT_RATE_LIMIT_MILLIS)
                    verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE).subject shouldBe SUBJECT
                }
            }
        }
    }

    private fun registerKnownKidDuringRateLimitCases() {
        given("AC27 모르는 kid로 재조회 제한에 걸린 채 캐시 TTL이 만료됐을 때") {
            `when`("Apple에 받아 둔 키로 서명된 정상 토큰을 보내면") {
                then("AC27 401이 아니라 성공하거나 503이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = appleVerifier(origin, MEDIUM_TTL, RATE_LIMIT_30S, LONG_OUTAGE_TOLERANCE)
                    verifier.verifyAndExtract(appleToken(KEY_1), NONCE).subject shouldBe SUBJECT
                    repeat(FIVE_ATTEMPTS) {
                        shouldThrow<InvalidJwtException> { verifier.verifyAndExtract(appleToken(KEY_2), NONCE) }
                    }
                    Thread.sleep(PAST_MEDIUM_TTL_MILLIS)
                    assertSuccessOrProviderUnavailable { verifier.verifyAndExtract(appleToken(KEY_1), NONCE).subject }
                }
            }

            `when`("Kakao에 받아 둔 키로 서명된 정상 토큰을 보내면") {
                then("AC27 401이 아니라 성공하거나 503이다") {
                    val origin = FakeOrigin(JWKSet(KEY_1.toPublicJWK()))
                    val verifier = kakaoVerifier(origin, MEDIUM_TTL, RATE_LIMIT_30S, LONG_OUTAGE_TOLERANCE)
                    verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE).subject shouldBe SUBJECT
                    repeat(FIVE_ATTEMPTS) {
                        shouldThrow<BadJwtException> { verifier.verifyAndExtract(kakaoToken(KEY_2), NONCE) }
                    }
                    Thread.sleep(PAST_MEDIUM_TTL_MILLIS)
                    assertSuccessOrProviderUnavailable { verifier.verifyAndExtract(kakaoToken(KEY_1), NONCE).subject }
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

    private fun googleLogin(token: String): Pair<Long, org.springframework.http.ResponseEntity<String>> {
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

    private fun registerDiscordTimeoutCases() {
        given("AC10 Discord 웹훅 서버가 응답하지 않을 때") {
            then("AC10 연결·응답 제한 상수와 실제 HttpClient 연결 제한이 모두 3초다") {
                DiscordAlertService.CONNECT_TIMEOUT shouldBe EXPECTED_TIMEOUT
                DiscordAlertService.READ_TIMEOUT shouldBe EXPECTED_TIMEOUT
                val sut = DiscordAlertService(DiscordProperties(webhookUrl = "http://127.0.0.1:9/webhook"))
                sut.httpClient.connectTimeout() shouldBe Optional.of(EXPECTED_TIMEOUT)
            }

            then("AC10 호출자는 기다리지 않고 반환되며 3초 제한 안에 끊기고 경고 로그를 남긴다") {
                HangingServer(HOLD_MILLIS).use { server ->
                    val sut = DiscordAlertService(DiscordProperties(webhookUrl = "${server.baseUrl}/webhook"))
                    val request = mockk<HttpServletRequest>()
                    every { request.method } returns "GET"
                    every { request.requestURI } returns "/api/timeout-test"

                    val logger = LoggerFactory.getLogger(DiscordAlertService::class.java) as Logger
                    val appender = ListAppender<ILoggingEvent>().apply { start() }
                    logger.addAppender(appender)
                    try {
                        val startedNs = System.nanoTime()
                        sut.sendAlert(request, HTTP_SERVER_ERROR, "RuntimeException", "timeout check")
                        val callerElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)

                        callerElapsedMs shouldBeLessThan MAX_CALLER_BLOCK_MILLIS
                        server.received.await(RECEIVE_WAIT_SECONDS, TimeUnit.SECONDS) shouldBe true
                        eventually(WARN_WAIT_SECONDS.seconds) {
                            appender.list.any { it.level == Level.WARN } shouldBe true
                        }
                        val warnElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
                        warnElapsedMs shouldBeLessThan MAX_TIMEOUT_ELAPSED_MILLIS
                    } finally {
                        logger.detachAppender(appender)
                        appender.stop()
                    }
                }
            }
        }
    }

    init {
        extensions(SpringExtension())

        afterSpec { googleServer.close() }

        registerGoogleTimeoutCases()
        registerDiscordTimeoutCases()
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/TermsContentConnectionAcceptanceTest.kt`
Cases: AC6, AC7, AC8

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsContentKeys
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

/**
 * AC6..AC8: terms content download and upload PAR endpoints hold no transaction or pooled DB
 * connection during the OCI call, and reject invalid/missing/superseded terms without calling OCI.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class TermsContentConnectionAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var termsRepository: TermsRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var objectMapper: ObjectMapper

    private data class OciCall(val objectName: String, val transactionActive: Boolean, val activeConnections: Int)

    private val calls = mutableListOf<OciCall>()
    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }

    private fun stubPar() {
        Mockito.doAnswer { invocation ->
            val req = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            calls += OciCall(
                req.createPreauthenticatedRequestDetails.objectName,
                TransactionSynchronizationManager.isActualTransactionActive(),
                pool.hikariPoolMXBean.activeConnections,
            )
            val par = PreauthenticatedRequest.builder().accessUri("/p/${UUID.randomUUID()}").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
    }

    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private fun saveTerms(type: TermsType, status: TermsStatus, effectiveAt: Instant): Terms =
        termsRepository.saveAndFlush(
            Terms(
                type = type,
                version = UUID.randomUUID().toString().take(VERSION_LENGTH),
                displayText = "terms",
                required = false,
                contentObjectKey = TermsContentKeys.newPublished(),
                contentHash = "hash-${UUID.randomUUID()}",
                status = status,
                effectiveAt = effectiveAt,
            ),
        )

    private fun saveAdmin(): User {
        val tag = UUID.randomUUID().toString().take(NICKNAME_LENGTH)
        return userRepository.saveAndFlush(User(null, tag, AuthProvider.KAKAO, tag, Role.ADMIN))
    }

    private fun ResponseEntity<String>.errorCode(): String =
        objectMapper.readValue(body, ErrorResponse::class.java).errorCode

    private fun withTerms(vararg rows: Terms, block: () -> Unit) {
        try {
            block()
        } finally {
            termsRepository.deleteAllById(rows.map { it.id })
        }
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            calls.clear()
            stubPar()
        }

        given("AC6 시행 중인 약관의 본문 다운로드 주소를 요청하면") {
            then("AC6 OCI 호출 동안 트랜잭션과 DB 연결이 0개이고 200과 주소를 반환한다") {
                val now = Instant.now()
                val current = saveTerms(TermsType.AGE_OVER_14, TermsStatus.ACTIVE, now.minusSeconds(ONE_HOUR_SECONDS))
                withTerms(current) {
                    val response = rest.getForEntity("/api/v1/terms/${current.uuid}/content-url", String::class.java)
                    response.statusCode shouldBe HttpStatus.OK
                    objectMapper.readTree(response.body)["downloadUrl"].asText().shouldNotBeBlank()
                    calls shouldHaveSize 1
                    calls.first().transactionActive shouldBe false
                    calls.first().activeConnections shouldBe 0
                }
            }
        }

        given("AC7 관리자가 약관 본문 업로드 주소를 요청하면") {
            then("AC7 OCI 호출 동안 트랜잭션과 DB 연결이 0개이고 200과 업로드 PAR을 반환한다") {
                val admin = saveAdmin()
                val headers = HttpHeaders().apply {
                    setBearerAuth(jwtProvider.generateAccessToken(admin.uuid, admin.role))
                }
                val version = UUID.randomUUID().toString().take(VERSION_LENGTH)
                val response = rest.exchange(
                    "/api/v1/terms/content/par/upload?type=TERMS_OF_SERVICE&version=$version",
                    HttpMethod.POST,
                    HttpEntity<Unit>(headers),
                    String::class.java,
                )
                response.statusCode shouldBe HttpStatus.OK
                calls shouldHaveSize 1
                calls.first().transactionActive shouldBe false
                calls.first().activeConnections shouldBe 0
            }
        }

        given("AC8 본문 주소를 요청할 수 없는 약관 입력이면") {
            then("AC8 없는 약관은 404 TERMS_NOT_FOUND이고 저장소를 부르지 않는다") {
                val response = rest.getForEntity("/api/v1/terms/${UUID.randomUUID()}/content-url", String::class.java)
                response.statusCode shouldBe HttpStatus.NOT_FOUND
                response.errorCode() shouldBe ErrorCode.TERMS_NOT_FOUND.name
                calls.shouldBeEmpty()
            }

            then("AC8 이전 버전(볼 수 없는 약관)은 409 INACTIVE_TERMS_ACCESS이고 저장소를 부르지 않는다") {
                val now = Instant.now()
                val superseded = saveTerms(
                    TermsType.PRIVACY_COLLECTION_USE, TermsStatus.INACTIVE, now.minusSeconds(TWO_HOURS_SECONDS),
                )
                val current = saveTerms(
                    TermsType.PRIVACY_COLLECTION_USE, TermsStatus.ACTIVE, now.minusSeconds(ONE_HOUR_SECONDS),
                )
                withTerms(superseded, current) {
                    val response =
                        rest.getForEntity("/api/v1/terms/${superseded.uuid}/content-url", String::class.java)
                    response.statusCode shouldBe HttpStatus.CONFLICT
                    response.errorCode() shouldBe ErrorCode.INACTIVE_TERMS_ACCESS.name
                    calls.shouldBeEmpty()
                }
            }

            then("AC8 형식이 틀린 uuid는 400 INVALID_TERMS_UUID이고 저장소를 부르지 않는다") {
                val response = rest.getForEntity("/api/v1/terms/not-a-uuid/content-url", String::class.java)
                response.statusCode shouldBe HttpStatus.BAD_REQUEST
                response.errorCode() shouldBe ErrorCode.INVALID_TERMS_UUID.name
                calls.shouldBeEmpty()
            }
        }
    }

    private companion object {
        const val NICKNAME_LENGTH = 10
        const val VERSION_LENGTH = 8
        const val ONE_HOUR_SECONDS = 3_600L
        const val TWO_HOURS_SECONDS = 7_200L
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

    private data class ParCall(val objectName: String, val transactionActive: Boolean, val activeConnections: Int)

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

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null): ResponseEntity<String> {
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

    private fun registerDownloadVisibilityCases() {
        given("AC15..AC16 모집글 원본 다운로드 주소를 요청할 때") {
            then("AC15 공개·비공개·이미지 삭제된 모집글은 모두 200과 주소를 반환한다") {
                val host = seeder.user()
                val publicPost = visiblePost(host, isPublic = true)
                val privatePost = visiblePost(host, isPublic = false)
                val deletedImagePost = visiblePost(host, isPublic = true)
                call(host, HttpMethod.DELETE, "/posts/${deletedImagePost.uuid}/img").statusCode shouldBe
                    HttpStatus.NO_CONTENT

                listOf(publicPost.uuid, privatePost.uuid, deletedImagePost.uuid).forEach { uuid ->
                    val res = call(host, HttpMethod.POST, "/posts/$uuid/img/original/par/download")
                    res.statusCode shouldBe HttpStatus.OK
                    objectMapper.readValue(res.body, ParResponse::class.java).url.shouldNotBeBlank()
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

    private fun registerBulkCases() {
        given("AC17..AC18 모집글 썸네일 묶음 다운로드를 요청할 때") {
            then("AC17 섞인 요청과 중복 uuid의 길이·순서를 지키고 없는·숨은 글만 null이며 저장소를 부르지 않는다") {
                val host = seeder.user()
                val publicPost = visiblePost(host, isPublic = true)
                val privatePost = visiblePost(host, isPublic = false)
                val hidden = hiddenDraft(host)
                val missing = UUID.randomUUID()
                val requestUuids = listOf(publicPost.uuid, missing, hidden.uuid, privatePost.uuid, publicPost.uuid, hidden.uuid)

                val res = call(host, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to requestUuids))

                res.statusCode shouldBe HttpStatus.OK
                res.pars().map { it != null } shouldContainExactly listOf(true, false, false, true, true, false)
                parCalls.map { it.objectName }.toSet() shouldBe setOf(
                    ImageTarget.POST_THUMBNAIL.toObjectName(publicPost.uuid),
                    ImageTarget.POST_THUMBNAIL.toObjectName(privatePost.uuid),
                )
            }

            then("AC18 1개·50개·전부 볼 수 없음은 200이고 DB 조회 1회, 0개·51개는 400이고 DB 조회 0회다") {
                val host = seeder.user()
                val posts50 = (1..BULK_MAX_SIZE).map { visiblePost(host) }
                val hidden = hiddenDraft(host)
                warmAuthCache(host)

                assertBulkBoundary(host, listOf(posts50.first().uuid), HttpStatus.OK, 1L, listOf(true))
                assertBulkBoundary(host, posts50.map { it.uuid }, HttpStatus.OK, 1L, List(BULK_MAX_SIZE) { true })
                parCalls.clear()
                assertBulkBoundary(host, listOf(hidden.uuid, UUID.randomUUID()), HttpStatus.OK, 1L, listOf(false, false))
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

    private fun registerConnectionAndLegacyUploadCases() {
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

    private fun registerProfileDeleteCases() {
        given("AC21..AC22 프로필 사진 삭제 중 저장소 실패와 재시도") {
            listOf("original", "thumbnail", "both").forEach { mode ->
                `when`("$mode 삭제가 실패하면") {
                    then("AC21 503 IMAGE_STORAGE_UNAVAILABLE·알림 1건·양쪽 모두 시도·플래그 유지다") {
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
                }
            }

            `when`("실패 뒤 저장소가 돌아와(이미 없는 404 포함) 다시 삭제하면") {
                then("AC22 204를 반환하고 사진 표시가 꺼진다") {
                    val user = profileUserWithPhoto()
                    val original = ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(user.uuid)
                    val thumbnail = ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(user.uuid)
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

    private fun registerPostAndPartyDeleteCases() {
        given("AC23 모집글 및 옛 파티 이미지 삭제 중") {
            listOf("post", "party").forEach { family ->
                listOf("original", "thumbnail", "both").forEach { mode ->
                    `when`("$family 경로에서 $mode 삭제가 실패하면") {
                        then("AC23 503 IMAGE_STORAGE_UNAVAILABLE·알림 1건·양쪽 모두 시도한다") {
                            val host = seeder.user()
                            val post = visiblePost(host)
                            val original = ImageTarget.POST_ORIGINAL.toObjectName(post.uuid)
                            val thumbnail = ImageTarget.POST_THUMBNAIL.toObjectName(post.uuid)
                            stubDelete(failures = failingObjects(mode, original, thumbnail))

                            val path = if (family == "post") "/posts/${post.uuid}/img" else "/parties/${post.legacyPartyUuid}/img"
                            val res = call(host, HttpMethod.DELETE, path)

                            res.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
                            res.errorCode() shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE.name
                            alertStatuses() shouldContainExactly listOf(HttpStatus.SERVICE_UNAVAILABLE.value())
                            deleteCalls shouldContainExactlyInAnyOrder listOf(original, thumbnail)
                        }
                    }
                }

                `when`("$family 경로에서 성공하거나 이미 없는 파일이면") {
                    then("AC23 204를 반환한다") {
                        val host = seeder.user()
                        val post = visiblePost(host)
                        val path = if (family == "post") "/posts/${post.uuid}/img" else "/parties/${post.legacyPartyUuid}/img"
                        stubDelete(absent = setOf(ImageTarget.POST_ORIGINAL.toObjectName(post.uuid)))
                        call(host, HttpMethod.DELETE, path).statusCode shouldBe HttpStatus.NO_CONTENT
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
        registerBulkCases()
        registerConnectionAndLegacyUploadCases()
        registerProfileDeleteCases()
        registerPostAndPartyDeleteCases()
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

            `when`("정리 스케줄러가 돌면") {
                then("AC25 둘 다 원본과 썸네일을 지운 뒤 DB를 정리하고(404는 성공) 알림을 보내지 않는다") {
                    every { purgeService.findPurgeTargets(any()) } returns listOf(withPhoto, withoutPhoto)
                    stubDeletes(absent = profileObjects(withoutPhoto).toSet())

                    sut.purgeExpiredWithdrawals()

                    verifyOrder {
                        objectStorageClient.deleteObject(
                            match { it.objectName == ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(withPhoto.uuid) },
                        )
                        objectStorageClient.deleteObject(
                            match { it.objectName == ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(withPhoto.uuid) },
                        )
                        objectStorageClient.deleteObject(
                            match { it.objectName == ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(withoutPhoto.uuid) },
                        )
                        objectStorageClient.deleteObject(
                            match { it.objectName == ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(withoutPhoto.uuid) },
                        )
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
