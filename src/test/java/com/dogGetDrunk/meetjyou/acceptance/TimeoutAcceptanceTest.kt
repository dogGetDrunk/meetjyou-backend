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
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.web.client.RestTemplateBuilder
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.client.SimpleClientHttpRequestFactory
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
import java.util.function.Supplier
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
    @LocalServerPort private var port: Int = 0
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var googleIdTokenVerifier: GoogleIdTokenVerifier

    // Avoid Apache HttpClient 5's automatic retry on HTTP 503 so latency and request count match one attempt.
    private val noRetryRest by lazy {
        val factory = SimpleClientHttpRequestFactory()
        TestRestTemplate(
            RestTemplateBuilder()
                .rootUri("http://localhost:$port")
                .requestFactory(Supplier { factory }),
        ).also {
            it.restTemplate.requestFactory = factory
            it.restTemplate.messageConverters = rest.restTemplate.messageConverters
            it.restTemplate.errorHandler = rest.restTemplate.errorHandler
        }
    }

    private fun googleLogin(token: String): Pair<Long, ResponseEntity<String>> {
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        val body = mapOf("authProvider" to "GOOGLE", "idToken" to token)
        val startNs = System.nanoTime()
        val response = noRetryRest.postForEntity(
            "/api/v1/auth/login",
            HttpEntity(body, headers),
            String::class.java,
        )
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
                googleServer.requestCount.set(0)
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
