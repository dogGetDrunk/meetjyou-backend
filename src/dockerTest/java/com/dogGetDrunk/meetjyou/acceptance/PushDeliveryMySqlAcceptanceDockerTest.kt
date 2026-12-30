package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.push.PushToken
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// The scheduled dispatcher is replaced by a mock: it polls the same table and could claim the rows
// before the dispatcher that the test builds itself.
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    NotificationDispatcher::class,
)
class PushDeliveryMySqlAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var appVersions: AppVersionRepository
    @Autowired private lateinit var pushTokens: PushTokenRepository
    @Autowired private lateinit var outboxRepository: NotificationOutboxRepository
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString()
        return users.saveAndFlush(User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag))
    }

    private fun ensureAndroidVersion(): AppVersion =
        appVersions.findByVersionAndPlatform(APP_VERSION, Platform.ANDROID)
            ?: appVersions.saveAndFlush(AppVersion(Platform.ANDROID, APP_VERSION, false))

    private fun register(user: User, token: String, deviceModel: String = DEFAULT_DEVICE): HttpStatus {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        val body = mapOf(
            "token" to token,
            "platform" to "ANDROID",
            "appVersion" to APP_VERSION,
            "deviceModel" to deviceModel,
        )
        val entity = HttpEntity(body, headers)
        val response = rest.postForEntity("/api/v1/push-tokens", entity, String::class.java)
        return response.statusCode as HttpStatus
    }

    private fun saveToken(user: User): PushToken = pushTokens.saveAndFlush(
        PushToken(
            token = "t-mysql",
            platform = PushToken.PushPlatform.ANDROID,
            deviceModel = "d",
            active = true,
            user = user,
            appVersion = ensureAndroidVersion(),
        ),
    )

    private fun dispatcherFor(user: User, token: PushToken): NotificationDispatcher {
        val resolver = mockk<NotificationTargetResolver>()
        every { resolver.resolveUserTargets(any()) } returns
            mapOf(user.id to listOf(PushTarget(token.id, token.token)))
        val sender = mockk<PushNotificationSender>()
        every { sender.send(token.token, any(), any(), any()) } returns SendResult(ok = true)
        return NotificationDispatcher(
            outboxRepository = outboxRepository,
            targetResolver = resolver,
            pushTokenRepository = pushTokens,
            sender = sender,
            objectMapper = objectMapper,
            transactionTemplate = TransactionTemplate(transactionManager),
            discordAlertService = mockk<DiscordAlertService>(relaxed = true),
            properties = PushDeliveryProperties(),
            clock = Clock.systemUTC(),
        )
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            jdbc.update("DELETE FROM notification_outbox")
            jdbc.update("DELETE FROM push_token")
            ensureAndroidVersion()
        }

        given("AC25 concurrent push token registrations on MySQL") {
            `when`("15 distinct tokens are registered concurrently for the same user") {
                then("every request returns 200 and exactly 10 tokens stay active") {
                    val user = newUser()
                    val gate = CountDownLatch(1)
                    val executor = Executors.newFixedThreadPool(CONCURRENT_REGISTRATIONS)
                    try {
                        val futures = (1..CONCURRENT_REGISTRATIONS).map { idx ->
                            executor.submit<HttpStatus> {
                                gate.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                                register(user, "mysql-tok-${user.id}-$idx")
                            }
                        }
                        gate.countDown()
                        val statuses = futures.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
                        statuses.all { it == HttpStatus.OK } shouldBe true
                        val active = pushTokens.findAllByUserIdInAndActiveTrue(listOf(user.id))
                        active.size shouldBe MAX_ACTIVE_TOKENS
                    } finally {
                        executor.shutdownNow()
                        executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
                    }
                }
            }
        }

        given("AC26 deviceModel fits MySQL VARCHAR(64)") {
            `when`("64 ASCII, 65 ASCII, and boundary-emoji names are registered") {
                then("persists without truncation error or broken surrogate pair") {
                    val user = newUser()
                    val straddling = "${"c".repeat(STRADDLE_EMOJI_PREFIX)}$EMOJI"
                    register(user, "m-64", "a".repeat(MAX_DEVICE_LEN)) shouldBe HttpStatus.OK
                    register(user, "m-65", "b".repeat(OVER_DEVICE_LEN)) shouldBe HttpStatus.OK
                    register(user, "m-emoji", straddling) shouldBe HttpStatus.OK

                    pushTokens.findByToken("m-64")?.deviceModel shouldBe "a".repeat(MAX_DEVICE_LEN)
                    pushTokens.findByToken("m-65")?.deviceModel shouldBe "b".repeat(MAX_DEVICE_LEN)
                    pushTokens.findByToken("m-emoji")?.deviceModel shouldBe "c".repeat(STRADDLE_EMOJI_PREFIX)
                }
            }
        }

        given("AC11, AC12, and AC27 MySQL created_at timestamp alignment") {
            `when`("just-saved CHAT_MESSAGE, NOTICE, and TERMS_RECONSENT rows are dispatched") {
                then("none is treated as expired and all are marked SENT") {
                    val user = newUser()
                    val token = saveToken(user)
                    val dueAt = Instant.now().minusSeconds(DUE_OFFSET_SECONDS)
                    val types = listOf(
                        NotificationType.CHAT_MESSAGE,
                        NotificationType.NOTICE,
                        NotificationType.TERMS_RECONSENT,
                    )
                    val saved = outboxRepository.saveAllAndFlush(
                        types.map { NotificationOutbox(user, it, "t", "b", "{}", availableAt = dueAt) },
                    )

                    dispatcherFor(user, token).dispatchBatch(DISPATCH_LIMIT)

                    val reloaded = outboxRepository.findAllById(saved.map { it.id })
                    reloaded.map { it.status } shouldBe types.map { DeliveryStatus.SENT }
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val APP_VERSION = "1.0.0"
        private const val DEFAULT_DEVICE = "Pixel 9"
        private const val EMOJI = "😀"
        private const val NICK_LEN = 10
        private const val CONCURRENT_REGISTRATIONS = 15
        private const val MAX_ACTIVE_TOKENS = 10
        private const val MAX_DEVICE_LEN = 64
        private const val OVER_DEVICE_LEN = 65
        private const val STRADDLE_EMOJI_PREFIX = 63
        private const val DUE_OFFSET_SECONDS = 60L
        private const val DISPATCH_LIMIT = 10
        private const val TIMEOUT_SECONDS = 30L
        private const val POOL_SIZE = 20

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
        }
    }
}
