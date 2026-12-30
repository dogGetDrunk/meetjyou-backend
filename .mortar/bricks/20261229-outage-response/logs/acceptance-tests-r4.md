## Technique tables

### Equivalence partitioning

| Dimension / Cases | Valid partitions | Invalid / failure partitions |
|---|---|---|
| Request auth & endpoint type (AC1–AC4) | Valid uncached token on private path; valid uncached token on public DB-read path; no token on public DB-read path | Expired token; forged-signature token; malformed token; refresh token presented as access token |
| Database state & failure type (AC1–AC5, AC28) | DB pool available; DB pool exhausted (`CannotGetJdbcConnectionException`, `JDBCConnectionException`, `SQLTransientConnectionException`, `SQLNonTransientConnectionException`, `SQLRecoverableException`) | Connected DB with non-connection failure (`BadSqlGrammarException`, `TransactionSystemException`, `QueryTimeoutException`, cyclic cause chain) |
| Terms content request (AC6–AC8) | Current terms UUID (download PAR); admin upload PAR request | Non-existent terms UUID (404 `TERMS_NOT_FOUND`); superseded/inactive terms UUID (409 `INACTIVE_TERMS_ACCESS`); malformed UUID (400 `INVALID_TERMS_UUID`) |
| External timeout targets (AC9, AC10) | Google certs endpoint hanging past 3 s; Discord webhook hanging past 3 s | (Config verified directly for connect and read limits of 3 s) |
| Provider JWKS cache & origin state (AC11–AC14, AC27) | Cached set usable + known kid; recovered origin after rate-limit cooldown + known kid | No key set ever fetched + failing origin; cached set older than outage tolerance + failing origin; usable key set + unknown kid (healthy or stale-within-tolerance); rate-limited after unknown-kid burst + TTL expired + known kid |
| Post visibility for image downloads (AC15–AC18, AC20) | Public visible post; private (`isPublic = false`) visible post; visible post with deleted image; hidden draft via legacy `/parties` upload route | Missing post UUID; hidden draft UUID on `/posts` download routes |
| Image deletion outcomes (AC21–AC24) | Both objects deleted; one or both objects already absent (404 treated as gone) | Original delete fails; thumbnail delete fails; both deletes fail; first post fails during multi-post cleanup |
| Withdrawn-user purge targets (AC25, AC26) | `hasProfileImage = true` (objects exist); `hasProfileImage = false` (objects exist or 404) | Original or thumbnail delete fails for `hasProfileImage = true`; original or thumbnail delete fails for `hasProfileImage = false` |

### Boundary value analysis

| Case | Boundary | Expected result |
|---|---|---|
| AC9 | Google connect timeout = 3 s, read timeout = 3 s; 3 sequential logins against hanging server | Config equals `Duration.ofSeconds(3)`; each login returns 503 `SOCIAL_PROVIDER_UNAVAILABLE` within timeout (< 5 s elapsed) |
| AC10 | Discord connect timeout = 3 s, read timeout = 3 s; hanging webhook | Constants and `httpClient.connectTimeout()` equal `Duration.ofSeconds(3)`; caller returns immediately (< 500 ms); WARN log emitted within timeout (< 5 s elapsed) |
| AC11 | 1st, 2nd, 3rd, 5th login attempts with no key set and failing origin | Every attempt 503 `SOCIAL_PROVIDER_UNAVAILABLE`; origin calls in `1..2` per 30 s window |
| AC12 | Key set age >= outage tolerance with failing origin, 5 attempts | Every attempt 503 `SOCIAL_PROVIDER_UNAVAILABLE`; origin calls in `1..2` per 30 s window |
| AC18 | Bulk thumbnail list size = 0 (below min) | 400 `INVALID_INPUT_VALUE`, 0 DB queries, 0 OCI calls |
| AC18 | Bulk thumbnail list size = 1 (min valid) | 200, 1 DB query |
| AC18 | Bulk thumbnail list size = 50 (max valid) | 200, 1 DB query |
| AC18 | Bulk thumbnail list size = 51 (above max) | 400 `INVALID_INPUT_VALUE`, 0 DB queries, 0 OCI calls |
| AC18 | Bulk thumbnail list with all non-visible UUIDs | 200, 1 DB query, all elements `null`, 0 OCI calls |
| AC17 | Duplicate visible and hidden UUIDs in one bulk request | Response length and order match request; only missing/hidden slots are `null`; 0 OCI calls for those slots |
| AC26 | 1 of 1 target fails (`hasProfileImage = false`); 2 of 4 targets fail (mixed flag) | Failed targets only excluded from `purge`; exactly 1 operational alert listing failed count and UUIDs |

### Decision table testing

| Cases | Conditions | Outcome |
|---|---|---|
| AC1 | DB exhausted + uncached valid token + private path | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC2 | DB exhausted + uncached valid token + public DB-read path | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC3 | DB exhausted + no token + public DB-read path | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC4 | DB healthy + invalid token (expired/forged/malformed/refresh) + private path | 401, 0 alerts |
| AC4 | DB healthy + invalid token + public DB-read path | 200, 0 alerts |
| AC4 | DB exhausted + invalid token + private path | 401, 0 alerts |
| AC4 | DB exhausted + invalid token + public DB-read path | 503 `DATABASE_UNAVAILABLE`, 1 alert (503) |
| AC28 | DB connected + non-connection failure | 500 `INTERNAL_SERVER_ERROR`, 1 alert (500) |
| AC6, AC7 | Valid terms download / admin upload PAR request | 200, `transactionActive = false`, `activeConnections = 0` during OCI call |
| AC8 | Missing / superseded / malformed terms UUID | 404 / 409 / 400 respectively, 0 OCI calls |
| AC19 | Single or bulk post image download PAR | 200, `transactionActive = false`, `activeConnections = 0` during OCI call |
| AC21 | Profile delete: original / thumbnail / both fail | 503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert (503), both objects attempted, `hasProfileImage` stays `true` |
| AC23 | Post or legacy party delete: original / thumbnail / both fail | 503 `IMAGE_STORAGE_UNAVAILABLE`, 1 alert (503), both objects attempted |
| AC23 | Post or legacy party delete: success or 404 | 204 |

### State transition testing

| Cases | Initial state | Event | Expected next state / result |
|---|---|---|---|
| AC5 | DB exhausted -> 503 for uncached user token | Pool restored, same token retried | 200 OK, 0 alerts (failure was not cached) |
| AC11 -> AC14 | No key set, origin failing (503) | Origin recovers, rate-limit window elapses, valid token sent | Login succeeds |
| AC12 | Cached key set, origin failing, outage tolerance elapsed | Valid token sent | 503 `SOCIAL_PROVIDER_UNAVAILABLE` (expired set not served) |
| AC13 | Usable key set (fresh or stale within tolerance) | Unknown-kid tokens sent repeatedly | 401 every time (never masked as 503) |
| AC27 | Cached key set, unknown-kid burst triggered rate limit, TTL expires | Known-kid valid token sent | Success or 503 (never 401) |
| AC21 -> AC22 | Profile delete failed (`hasProfileImage = true`) | Storage recovers (including 404 for already-deleted object), delete retried | 204, `hasProfileImage = false`, 0 alerts |
| AC24 | Post deletion event with multiple post UUIDs | First post object deletion fails | Remaining posts' objects are still deleted |
| AC26 | First purge run fails for subset of targets (with/without photo flag) | Storage recovers, next purge run executes | Only failed targets retried, deleted, and purged; 0 alerts on recovery run |

## Tests

### Repair summary

- `src/test/java/com/dogGetDrunk/meetjyou/acceptance/TimeoutAcceptanceTest.kt`: changed `withWarningLogAppender` and `assertDiscordTimesOut` to `suspend` functions (with `block: suspend (ListAppender<ILoggingEvent>) -> Unit`) so Kotest's `suspend fun eventually(...)` is called from a suspending context.
- `src/test/java/com/dogGetDrunk/meetjyou/acceptance/DatabaseOutageAcceptanceTest.kt`: left unchanged because `ErrorCode.DATABASE_UNAVAILABLE` is settled in `spec.md` and is already defined in `src/main/java/com/dogGetDrunk/meetjyou/common/exception/ErrorCode.kt` on this checkout (the earlier run executed against a skeleton prior to that addition).
- The remaining four locked acceptance test files (`ImageOutageAndVisibilityAcceptanceTest.kt`, `ProviderJwkOutageAcceptanceTest.kt`, `TermsContentConnectionAcceptanceTest.kt`, `WithdrawnUserPurgeAcceptanceTest.kt`) had no compilation, detekt, or suspending-call issues and remain unchanged.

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

    private suspend fun withWarningLogAppender(block: suspend (ListAppender<ILoggingEvent>) -> Unit) {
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

    private suspend fun assertDiscordTimesOut(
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

## Questions

None.
