## Technique tables

Repair notes. This run could only read files: neither `detekt` nor any test was run, and line lengths were counted by hand.

| Problem | Where it was corrected |
|---|---|
| Lines over 120 characters (every problem listed for round 2) | The four listed files under `src/test`. Repeated stubs, checks and row builders moved into short helpers |
| The same problem in files the list does not name | Both files under `src/dockerTest`. `PushOutageSignalAcceptanceTest.kt` has no such line and stays as it is |
| AC1: the row "just reaching the attempt limit" was claimed at 5 attempts, which `spec.md` closes `DEAD` without sending | Claimed at 4, so that this claim makes it 5 |
| AC2: "one failure satisfies both rules" was built so that rule (b) fired earlier, on the 2nd row of the batch | The clock now reaches 60 seconds on the 20th failure itself |
| AC8: the rotation check expected one send to a device that the outage start had already tried three times | Only the probes are recorded, and their order is compared |
| AC8: the attempts written for a row without a device were asserted, although no document states them | That value is no longer checked |
| Outage state, clock and mocks were fields that several tests could share | Built again before each test |
| The scheduled dispatcher could claim rows between the action and the check (AC11, AC12, AC14 to AC19, AC27) | Replaced by a mock bean in those contexts |
| AC26: the 64-character name was overwritten before it was checked | Checked before the second registration |
| AC5: the permanent-failure alert after ignored errors had no test | Added |

Equivalence partitioning

| Input or state | Valid partitions | Invalid or excluded partitions | Cases |
|---|---|---|---|
| Outcome of one claimed row | Answered (success, rejection of that device); service did not answer (unavailable, internal, quota, no code) | No outcome (platform credential error, unreadable payload) | AC1, AC3 to AC7 |
| Devices of one row | One device; several devices with mixed results; none | Device that already received the push | AC1, AC8, AC9 |
| Notification type and age | Chat within 1 hour; other types within 24 hours; terms reconsent at any age | Chat past 1 hour; other types past 24 hours | AC11, AC12, AC27 |
| Expired row | Delivered to a device; nothing delivered; no active device | None | AC11, AC12, AC28 |
| Row newly `DEAD` | Retries used up; permanent rejection; reclaimed past the limit; expired | Expired chat; expired but partly delivered; failed result write; old `DEAD` rows | AC5, AC13 |
| Resend recipient | `DEAD`, nothing delivered, still eligible | `SENT`, `PENDING`, `SENDING`, partly delivered, preference off, all notifications off, withdrawn, joined later | AC14 to AC17 |
| Registered token | New; inactive; owned by another account; already active | None | AC21 to AC23 |
| Device name | Up to 64 units; longer; emoji inside the limit; emoji across the limit | None | AC26 |

Boundary value analysis

| Value | Inside | Outside | Cases |
|---|---|---|---|
| Consecutive failures in a batch | 19 | 20 | AC1, AC3 |
| Consecutive failures across batches | 2 (after 120 seconds) | 3 | AC2 |
| Time since the first failure | 59 seconds | 60 seconds, 75 seconds | AC2 |
| Time since the last probe | 59 seconds | 60 seconds | AC8 |
| Attempts before the claim | 4 (sent, fifth attempt) | 5 (closed without sending) | AC1, AC10, AC13 |
| Chat age | 3600 seconds, 3600.9 seconds | 3601 seconds | AC11 |
| Age of other types | 86400 seconds | 86401 seconds | AC12 |
| Active tokens before registering | 9 | 10, 12 | AC21, AC22 |
| Device name length | 64 | 65; emoji at 63 to 64 and at 64 to 65 | AC26 |

Decision table: start of an outage

| 20 in this batch | 3 or more, and 60 seconds or more | Result | Cases |
|---|---|---|---|
| No | No | No outage, normal retry | AC3 |
| Yes | No | Outage, the whole run of the batch is refunded | AC1, AC7 |
| No | Yes | Outage, only the failure that started it is refunded | AC2 |
| Yes | Yes | Outage, the whole run of the batch is refunded | AC2 |

Decision table: judging a claimed row

| Expired | Delivered to a device | Chat | Active device | Result | Cases |
|---|---|---|---|---|---|
| Yes | Yes | Any | Any | `SENT`, not counted | AC28 |
| Yes | No | Yes | Any | `FAILED`, not counted | AC11 |
| Yes | No | No | Yes | `DEAD`, counted | AC12 |
| Yes | No | No | No | `SENT`, not counted | AC12 |
| No | Any | Any | Yes | Sent | AC11, AC12, AC27 |

Decision table: admin resend

| Rows exist | Someone is `DEAD`, undelivered, eligible, with no other open or delivered row | Result | Cases |
|---|---|---|---|
| No | Not applicable | Everyone eligible now is queued | AC18 |
| Yes | Yes | Only those people are queued, old rows stay | AC14, AC16 |
| Yes | No | 409, rows unchanged | AC15, AC16, AC17 |
| Yes, two requests at once | Yes | One queues, the other gets 409 | AC20 |
| Yes, automatic event | Yes | Nothing is queued | AC19 |

State transitions

| State | Event | Next state | Cases |
|---|---|---|---|
| Normal | Failures below both rules, or an answer | Normal | AC3, AC4, AC5, AC6 |
| Normal | Rule (a) or (b) holds | Outage, one alert | AC1, AC2, AC7 |
| Outage | Less than 60 seconds since the last probe | Outage, nothing claimed | AC8 |
| Outage | Probe not answered | Outage, attempts unchanged, no alert, next row probed next time | AC8 |
| Outage | No sendable row, or an ignored result | Outage, not counted as a probe | AC8 |
| Outage | Probe answered | Normal, the rest is sent | AC9, AC10 |

## Tests

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/BroadcastResendConcurrencyDockerTest.kt`
Cases: AC20

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.SqlPausePoint
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.terms.UserTerms
import com.dogGetDrunk.meetjyou.terms.UserTermsRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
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
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.sql.DriverManager
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class BroadcastResendConcurrencyDockerTest : BehaviorSpec() {
    @Autowired private lateinit var mvc: MockMvc
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var transactionManager: PlatformTransactionManager
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var notices: NoticeRepository
    @Autowired private lateinit var termsRepo: TermsRepository
    @Autowired private lateinit var userTerms: UserTermsRepository
    @Autowired private lateinit var outbox: NotificationOutboxRepository

    private data class Response(val status: Int, val body: String)

    private data class Seed(
        val table: String,
        val prefix: String,
        val sourceId: Long,
        val path: String,
    )

    private val tx by lazy { TransactionTemplate(transactionManager) }

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LEN)
        return users.save(User("$tag@example.com", "u$tag", AuthProvider.KAKAO, tag))
    }

    private fun newTerms(status: TermsStatus, ageSeconds: Long): Terms {
        val version = UUID.randomUUID().toString().take(TAG_LEN)
        return termsRepo.save(
            Terms(
                TermsType.TERMS_OF_SERVICE,
                version,
                "terms",
                true,
                "terms/$version",
                "hash",
                status,
                Instant.now().minusSeconds(ageSeconds),
            ),
        )
    }

    private fun saveDeadRow(user: User, type: NotificationType, prefix: String) {
        val key = "$prefix${user.uuid}"
        outbox.save(NotificationOutbox(user, type, "t", "b", "{}", key, DeliveryStatus.DEAD))
    }

    private fun seedNoticeDead(): Seed = tx.execute {
        val notice = notices.save(Notice("title", "body"))
        val prefix = "notice:${notice.uuid}:"
        saveDeadRow(newUser(), NotificationType.NOTICE, prefix)
        Seed("notice", prefix, notice.id, "/api/v1/notices/${notice.uuid}/broadcast")
    } ?: error("Notice seed failed")

    private fun seedTermsDead(): Seed = tx.execute {
        val user = newUser()
        val old = newTerms(TermsStatus.INACTIVE, TWO_HOURS)
        val current = newTerms(TermsStatus.ACTIVE, ONE_HOUR)
        userTerms.save(UserTerms(old, user))
        val prefix = "terms_reconsent:${current.uuid}:"
        saveDeadRow(user, NotificationType.TERMS_RECONSENT, prefix)
        Seed("terms", prefix, current.id, "/api/v1/terms/${current.uuid}/reconsent-broadcast")
    } ?: error("Terms seed failed")

    private fun call(path: String): Response {
        SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(
            "admin",
            "unused",
            listOf(SimpleGrantedAuthority("ADMIN")),
        )
        return try {
            val request = post(path).contentType(MediaType.APPLICATION_JSON).content("{}")
            val response = mvc.perform(request).andReturn().response
            Response(response.status, response.contentAsString)
        } finally {
            SecurityContextHolder.clearContext()
        }
    }

    private fun pausedCall(path: String, point: SqlPausePoint.Point): Response {
        SqlPausePoint.arm(point)
        return try {
            call(path)
        } finally {
            SqlPausePoint.disarm()
        }
    }

    private fun awaitSourceWait(table: String, id: Long): Boolean =
        DriverManager.getConnection(mysql.jdbcUrl, "root", mysql.password).use connectionUse@{ connection ->
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS)
            connection.prepareStatement(LOCK_WAIT_SQL).use { stmt ->
                stmt.setString(1, table)
                stmt.setString(2, id.toString())
                while (System.nanoTime() < deadline) {
                    val waiting = stmt.executeQuery().use { rs -> rs.next() && rs.getInt(1) > 0 }
                    if (waiting) return@connectionUse true
                    Thread.sleep(POLL_MILLIS)
                }
                false
            }
        }

    private fun outboxCount(prefix: String): Int? = jdbc.queryForObject(
        "SELECT COUNT(*) FROM notification_outbox WHERE dedup_key LIKE ?",
        Int::class.java,
        "$prefix%",
    )

    // The first request pauses right before its outbox insert while it holds the source row lock,
    // so the second request must be seen waiting on that lock before the first one is released.
    private fun race(seed: Seed) {
        val point = SqlPausePoint.Point("insert into notification_outbox")
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit<Response> { pausedCall(seed.path, point) }
            point.reached.await(TIMEOUT, TimeUnit.SECONDS) shouldBe true
            val second = executor.submit<Response> { call(seed.path) }
            awaitSourceWait(seed.table, seed.sourceId) shouldBe true
            point.release.countDown()

            val firstRes = first.get(TIMEOUT, TimeUnit.SECONDS)
            val secondRes = second.get(TIMEOUT, TimeUnit.SECONDS)
            firstRes.status shouldBe OK_STATUS
            mapper.readTree(firstRes.body).path("recipientCount").asInt() shouldBe 1
            secondRes.status shouldBe CONFLICT_STATUS
            outboxCount(seed.prefix) shouldBe 2
        } finally {
            point.release.countDown()
            executor.shutdownNow()
            executor.awaitTermination(TIMEOUT, TimeUnit.SECONDS) shouldBe true
        }
    }

    init {
        extensions(SpringExtension())
        beforeEach {
            jdbc.update("DELETE FROM notification_outbox")
            jdbc.update("DELETE FROM user_terms")
            jdbc.update("DELETE FROM notice")
            jdbc.update("DELETE FROM terms")
            jdbc.update("UPDATE user SET notified = false")
        }
        given("AC20 simultaneous resend requests when a DEAD row exists") {
            `when`("two admin notice resends arrive concurrently") {
                then("inserts exactly one resend row and rejects the other with 409") {
                    race(seedNoticeDead())
                }
            }
            `when`("two admin terms reconsent resends arrive concurrently") {
                then("inserts exactly one resend row and rejects the other with 409") {
                    race(seedTermsDead())
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val TIMEOUT = 30L
        private const val WAIT_SECONDS = 10L
        private const val POLL_MILLIS = 50L
        private const val TAG_LEN = 8
        private const val ONE_HOUR = 3600L
        private const val TWO_HOURS = 7200L
        private const val OK_STATUS = 200
        private const val CONFLICT_STATUS = 409
        private const val POOL_SIZE = 6
        private const val STATEMENT_INSPECTOR =
            "spring.jpa.properties.hibernate.session_factory.statement_inspector"
        private const val LOCK_WAIT_SQL = """
            SELECT COUNT(*)
            FROM performance_schema.data_lock_waits w
            JOIN performance_schema.data_locks blocked
              ON blocked.ENGINE_LOCK_ID = w.REQUESTING_ENGINE_LOCK_ID
            JOIN performance_schema.data_locks held
              ON held.ENGINE_TRANSACTION_ID = w.BLOCKING_ENGINE_TRANSACTION_ID
            WHERE blocked.OBJECT_SCHEMA = DATABASE()
              AND blocked.OBJECT_NAME = ?
              AND held.OBJECT_SCHEMA = DATABASE()
              AND held.OBJECT_NAME = blocked.OBJECT_NAME
              AND held.INDEX_NAME = 'PRIMARY'
              AND held.LOCK_DATA = ?
        """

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
            registry.add(STATEMENT_INSPECTOR) { SqlPausePoint::class.java.name }
        }
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/PushDeliveryMySqlAcceptanceDockerTest.kt`
Cases: AC11, AC12, AC25, AC26, AC27

```kotlin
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/BroadcastResendAcceptanceIntegrationTest.kt`
Cases: AC14, AC15, AC16, AC17, AC18, AC19, AC28

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.event.NoticeBroadcastEvent
import com.dogGetDrunk.meetjyou.notification.event.NoticeBroadcastEventHandler
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEvent
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEventHandler
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreference
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreferenceRepository
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsAgreementAction
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.terms.UserTerms
import com.dogGetDrunk.meetjyou.terms.UserTermsRepository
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
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

// The scheduled dispatcher is replaced by a mock: it polls every two seconds and would change the
// status of the rows between a resend and the checks that follow it.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    NotificationDispatcher::class,
)
class BroadcastResendAcceptanceIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var notices: NoticeRepository
    @Autowired private lateinit var termsRepo: TermsRepository
    @Autowired private lateinit var userTermsRepo: UserTermsRepository
    @Autowired private lateinit var preferences: UserNotificationPreferenceRepository
    @Autowired private lateinit var outbox: NotificationOutboxRepository
    @Autowired private lateinit var noticeEventHandler: NoticeBroadcastEventHandler
    @Autowired private lateinit var termsEventHandler: TermsReconsentEventHandler

    private fun newUser(role: Role = Role.USER, notified: Boolean = true): User {
        val tag = UUID.randomUUID().toString()
        val user = User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag, role)
        user.notified = notified
        return users.saveAndFlush(user)
    }

    private fun newAdmin(): User = newUser(Role.ADMIN, notified = false)

    private fun newNotice(): Notice = notices.saveAndFlush(Notice("title", "body"))

    private fun saveTerms(status: TermsStatus, ageSeconds: Long): Terms = termsRepo.saveAndFlush(
        Terms(
            TermsType.TERMS_OF_SERVICE,
            UUID.randomUUID().toString().take(VERSION_LEN),
            "terms",
            true,
            "terms/key",
            "hash",
            status,
            Instant.now().minusSeconds(ageSeconds),
        ),
    )

    private fun publishPair(): Terms {
        saveTerms(TermsStatus.INACTIVE, TWO_HOURS)
        return saveTerms(TermsStatus.ACTIVE, ONE_HOUR)
    }

    private fun turnOff(user: User, type: NotificationType) {
        preferences.saveAndFlush(UserNotificationPreference(user, type, false))
    }

    private fun prefixOf(notice: Notice) = "notice:${notice.uuid}:"

    private fun prefixOf(terms: Terms) = "terms_reconsent:${terms.uuid}:"

    private fun saveRow(
        user: User,
        type: NotificationType,
        key: String,
        status: DeliveryStatus,
        delivered: String?,
    ): NotificationOutbox {
        val row = NotificationOutbox(
            user = user,
            type = type,
            title = "t",
            body = "b",
            dataJson = "{}",
            dedupKey = key,
            status = status,
        )
        row.deliveredTokenIds = delivered
        return outbox.saveAndFlush(row)
    }

    private fun saveNoticeRow(
        notice: Notice,
        user: User,
        status: DeliveryStatus,
        delivered: String? = null,
    ) = saveRow(user, NotificationType.NOTICE, "${prefixOf(notice)}${user.uuid}", status, delivered)

    private fun saveTermsRow(
        terms: Terms,
        user: User,
        status: DeliveryStatus,
        delivered: String? = null,
    ) = saveRow(user, NotificationType.TERMS_RECONSENT, "${prefixOf(terms)}${user.uuid}", status, delivered)

    private fun rowsFor(prefix: String): List<NotificationOutbox> =
        outbox.findAll().filter { it.dedupKey?.startsWith(prefix) == true }.sortedBy { it.id }

    private fun snapshot(rows: List<NotificationOutbox>) = rows.map { it.id to it.status }

    private fun post(path: String, admin: User, body: String): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(admin.uuid, admin.role))
        return rest.postForEntity(path, HttpEntity(body, headers), String::class.java)
    }

    private fun resend(notice: Notice, admin: User, body: String = "{}") =
        post("/api/v1/notices/${notice.uuid}/broadcast", admin, body)

    private fun resend(terms: Terms, admin: User) =
        post("/api/v1/terms/${terms.uuid}/reconsent-broadcast", admin, "{}")

    private fun assertQueued(response: ResponseEntity<String>, recipients: Int) {
        response.statusCode shouldBe HttpStatus.OK
        mapper.readTree(response.body).path("recipientCount").asInt() shouldBe recipients
    }

    private fun assertConflict(response: ResponseEntity<String>) {
        response.statusCode shouldBe HttpStatus.CONFLICT
        mapper.readTree(response.body).path("errorCode").asText() shouldBe ERROR_ALREADY_SENT
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            jdbc.update("DELETE FROM notification_outbox")
            jdbc.update("DELETE FROM user_terms")
            jdbc.update("DELETE FROM user_notification_preference")
            jdbc.update("DELETE FROM notice")
            jdbc.update("DELETE FROM terms")
            jdbc.update("UPDATE user SET notified = false")
        }

        given("AC14 and AC28 notice broadcast resend with partial permanent failures") {
            `when`("admin resends with critical=false and critical=true") {
                then("queues only eligible undelivered DEAD recipients as new rows and keeps the old rows") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val deadEligible = newUser()
                    val deadPrefOff = newUser()
                    turnOff(deadPrefOff, NotificationType.NOTICE)
                    val deadWithdrawn = newUser()
                    deadWithdrawn.withdraw(Instant.now())
                    users.saveAndFlush(deadWithdrawn)

                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    val expiredRow = saveNoticeRow(notice, deadEligible, DeliveryStatus.DEAD)
                    jdbc.update(
                        "UPDATE notification_outbox SET created_at = ? WHERE id = ?",
                        Timestamp.from(Instant.now().minusSeconds(EXPIRED_AGE)),
                        expiredRow.id,
                    )
                    saveNoticeRow(notice, newUser(), DeliveryStatus.DEAD, delivered = "[1]")
                    saveNoticeRow(notice, deadPrefOff, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, newUser(notified = false), DeliveryStatus.DEAD)
                    saveNoticeRow(notice, deadWithdrawn, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.PENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENDING)
                    val before = snapshot(rowsFor(prefix))
                    val resendStart = Instant.now().minusSeconds(CLOCK_LEEWAY)

                    assertQueued(resend(notice, admin, """{"critical":false}"""), recipients = 1)
                    val afterFirst = rowsFor(prefix)
                    snapshot(afterFirst.dropLast(1)) shouldBe before
                    val newRow = afterFirst.last()
                    newRow.dedupKey shouldBe "$prefix${deadEligible.uuid}"
                    newRow.status shouldBe DeliveryStatus.PENDING
                    newRow.attempts shouldBe 0
                    newRow.createdAt shouldBeGreaterThanOrEqualTo resendStart

                    assertQueued(resend(notice, admin, """{"critical":true}"""), recipients = 1)
                    rowsFor(prefix).last().dedupKey shouldBe "$prefix${deadPrefOff.uuid}"
                }
            }
        }

        given("AC14 and AC28 terms reconsent resend with partial permanent failures") {
            `when`("admin resends terms reconsent") {
                then("queues only currently eligible undelivered DEAD recipients and keeps the old rows") {
                    val admin = newAdmin()
                    val current = publishPair()
                    val prefix = prefixOf(current)
                    val eligible = newUser()
                    val partial = newUser()
                    val consentOff = newUser()
                    val prefOff = newUser()
                    listOf(eligible, partial, prefOff).forEach {
                        userTermsRepo.saveAndFlush(UserTerms(current, it, TermsAgreementAction.AGREED))
                    }
                    userTermsRepo.saveAndFlush(UserTerms(current, consentOff, TermsAgreementAction.WITHDRAWN))
                    turnOff(prefOff, NotificationType.TERMS_RECONSENT)
                    saveTermsRow(current, eligible, DeliveryStatus.DEAD)
                    saveTermsRow(current, partial, DeliveryStatus.DEAD, delivered = "[1]")
                    saveTermsRow(current, consentOff, DeliveryStatus.DEAD)
                    saveTermsRow(current, prefOff, DeliveryStatus.DEAD)
                    val before = snapshot(rowsFor(prefix))

                    assertQueued(resend(current, admin), recipients = 1)

                    val rows = rowsFor(prefix)
                    snapshot(rows.dropLast(1)) shouldBe before
                    rows.last().dedupKey shouldBe "$prefix${eligible.uuid}"
                }
            }
        }

        given("AC15 resend with no eligible recipients") {
            `when`("only SENT, PENDING, SENDING, partial DEAD, or ineligible DEAD rows exist") {
                then("returns 409 BROADCAST_ALREADY_SENT without changing the outbox") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.PENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.DEAD, delivered = "[1]")
                    saveNoticeRow(notice, newUser(notified = false), DeliveryStatus.DEAD)
                    val before = snapshot(rowsFor(prefixOf(notice)))

                    assertConflict(resend(notice, admin))
                    snapshot(rowsFor(prefixOf(notice))) shouldBe before
                }
            }
        }

        given("AC16 repeated resend after a first resend") {
            `when`("first resend succeeded for one user and failed DEAD again for another") {
                then("second resend queues only the user whose resend ended DEAD, then rejects once queued") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val userA = newUser()
                    val userB = newUser()
                    saveNoticeRow(notice, userA, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, userB, DeliveryStatus.DEAD)

                    assertQueued(resend(notice, admin), recipients = 2)
                    val resent = rowsFor(prefix).drop(2)
                    val resentA = resent.first { it.dedupKey == "$prefix${userA.uuid}" }
                    val resentB = resent.first { it.dedupKey == "$prefix${userB.uuid}" }
                    resentA.status = DeliveryStatus.SENT
                    resentB.status = DeliveryStatus.DEAD
                    outbox.saveAllAndFlush(listOf(resentA, resentB))

                    assertQueued(resend(notice, admin), recipients = 1)
                    rowsFor(prefix).last().dedupKey shouldBe "$prefix${userB.uuid}"

                    assertConflict(resend(notice, admin))
                }
            }
        }

        given("AC17 user who joined after the initial broadcast") {
            `when`("only SENT rows exist for earlier users and a new user exists") {
                then("does not queue the new user and returns 409") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    newUser()

                    assertConflict(resend(notice, admin))
                    rowsFor(prefixOf(notice)).size shouldBe 1
                }
            }
        }

        given("AC18 broadcast with no existing outbox rows") {
            `when`("admin resends a notice with zero rows") {
                then("queues every current eligible recipient") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val u1 = newUser()
                    val u2 = newUser()

                    assertQueued(resend(notice, admin), recipients = 2)
                    rowsFor(prefix).map { it.dedupKey } shouldContainExactlyInAnyOrder
                        listOf("$prefix${u1.uuid}", "$prefix${u2.uuid}")
                }
            }
        }

        given("AC19 automatic broadcast events when DEAD rows exist") {
            `when`("NoticeBroadcastEvent and TermsReconsentEvent arrive again") {
                then("skips without inserting any new outbox row") {
                    val notice = newNotice()
                    val current = publishPair()
                    val user = newUser()
                    userTermsRepo.saveAndFlush(UserTerms(current, user))
                    saveNoticeRow(notice, user, DeliveryStatus.DEAD)
                    saveTermsRow(current, user, DeliveryStatus.DEAD)

                    noticeEventHandler.on(NoticeBroadcastEvent(notice.uuid, notice.title, notice.body, false))
                    termsEventHandler.on(TermsReconsentEvent(current.uuid, current.type, current.displayText))

                    rowsFor(prefixOf(notice)).size shouldBe 1
                    rowsFor(prefixOf(current)).size shouldBe 1
                }
            }
        }
    }

    private companion object {
        const val ERROR_ALREADY_SENT = "BROADCAST_ALREADY_SENT"
        const val NICK_LEN = 10
        const val VERSION_LEN = 20
        const val ONE_HOUR = 3600L
        const val TWO_HOURS = 7200L
        const val EXPIRED_AGE = 90000L
        const val CLOCK_LEEWAY = 5L
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushDispatcherOutageAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class PushDispatcherOutageAcceptanceTest : BehaviorSpec() {
    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
        fun advanceSeconds(seconds: Long) {
            current = current.plusSeconds(seconds)
        }
    }

    private lateinit var outboxRepository: NotificationOutboxRepository
    private lateinit var targetResolver: NotificationTargetResolver
    private lateinit var pushTokenRepository: PushTokenRepository
    private lateinit var sender: PushNotificationSender
    private lateinit var discordAlertService: DiscordAlertService
    private lateinit var clock: MutableClock
    private lateinit var sut: NotificationDispatcher

    // The outage state lives in the dispatcher instance, so every test gets its own dispatcher,
    // clock and mocks, whatever the isolation mode of the spec does.
    private fun resetDispatcher() {
        outboxRepository = mockk(relaxed = true)
        targetResolver = mockk()
        pushTokenRepository = mockk(relaxed = true)
        sender = mockk()
        discordAlertService = mockk(relaxed = true)
        clock = MutableClock(BASE_NOW)
        sut = NotificationDispatcher(
            outboxRepository = outboxRepository,
            targetResolver = targetResolver,
            pushTokenRepository = pushTokenRepository,
            sender = sender,
            objectMapper = ObjectMapper(),
            transactionTemplate = TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true)),
            discordAlertService = discordAlertService,
            properties = PushDeliveryProperties(),
            clock = clock,
        )
    }

    private fun setField(target: Any, name: String, value: Any) {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            val field = type.declaredFields.firstOrNull { it.name == name }
            if (field != null) {
                field.isAccessible = true
                field.set(target, value)
                return
            }
            type = type.superclass
        }
        error("Field $name not found on ${target.javaClass}")
    }

    private fun outbox(id: Long, attempts: Int = 0, dataJson: String = VALID_JSON): NotificationOutbox {
        val user = UserFixtures.user(email = "u$id@test.com", nickname = "u$id", externalId = "ext-$id")
        setField(user, "id", id)
        val item = NotificationOutbox(
            user = user,
            type = NotificationType.CHAT_MESSAGE,
            dataJson = dataJson,
            attempts = attempts,
            availableAt = CLAIM_AVAILABLE_AT,
        )
        setField(item, "id", id)
        setField(item, "createdAt", clock.instant())
        return item
    }

    private fun outboxes(ids: LongRange): List<NotificationOutbox> = ids.map { outbox(id = it) }

    private fun tokenFor(id: Long) = PushTarget(TOKEN_ID_BASE + id, "tok-$id")

    private fun stubClaim(items: List<NotificationOutbox>) {
        every { outboxRepository.lockNextClaimable(any()) } returns items
        every { targetResolver.resolveUserTargets(any()) } returns
            items.associate { it.user.id to listOf(tokenFor(it.id)) }
    }

    private fun stubSend(target: PushTarget, result: SendResult) {
        every { sender.send(target.token, any(), any(), any()) } returns result
    }

    private fun stubSends(rows: List<NotificationOutbox>, result: SendResult) {
        rows.forEach { stubSend(tokenFor(it.id), result) }
    }

    private fun stubPendingCount(count: Long) {
        every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns count
    }

    private fun unavailableResult(error: String = ERR_UNAVAILABLE) = SendResult(
        ok = false,
        error = error,
        outageSignal = OutageSignal.UNAVAILABLE,
    )

    private fun ignoredResult() = SendResult(
        ok = false,
        error = ERR_THIRD_PARTY,
        outageSignal = OutageSignal.IGNORED,
    )

    private fun unregisteredResult() = SendResult(
        ok = false,
        permanent = true,
        tokenInvalid = true,
        error = ERR_UNREGISTERED,
        outageSignal = OutageSignal.RESPONDED,
    )

    private fun invalidArgResult() = SendResult(
        ok = false,
        permanent = true,
        error = ERR_INVALID_ARGUMENT,
        outageSignal = OutageSignal.RESPONDED,
    )

    private fun mismatchResult() = SendResult(
        ok = false,
        error = ERR_SENDER_MISMATCH,
        outageSignal = OutageSignal.RESPONDED,
    )

    private fun verifySends(target: PushTarget, times: Int) {
        verify(exactly = times) { sender.send(target.token, any(), any(), any()) }
    }

    private fun verifySent(row: NotificationOutbox) {
        verify(exactly = 1) {
            outboxRepository.updateResult(row.id, DeliveryStatus.SENT, 1, any(), any())
        }
    }

    private fun verifyDead(row: NotificationOutbox, attempts: Int) {
        verify(exactly = 1) {
            outboxRepository.updateResult(row.id, DeliveryStatus.DEAD, attempts, any(), null)
        }
    }

    /** A normal retry: the attempt is counted and the row waits for its backoff. */
    private fun verifyRetryScheduled(row: NotificationOutbox, attempts: Int) {
        verify(exactly = 1) {
            outboxRepository.updateResult(
                row.id,
                DeliveryStatus.PENDING,
                attempts,
                match { it.isAfter(CLAIM_AVAILABLE_AT) },
                null,
            )
        }
    }

    /** A refunded, released or failed-probe row: written with the values the claim query read. */
    private fun verifyReturnedPending(row: NotificationOutbox, attempts: Int, times: Int = 1) {
        verify(exactly = times) {
            outboxRepository.updateResult(
                row.id,
                DeliveryStatus.PENDING,
                attempts,
                CLAIM_AVAILABLE_AT,
                null,
            )
        }
    }

    private fun verifyReturnedBeforeOutageAlert(row: NotificationOutbox) {
        verifyOrder {
            outboxRepository.updateResult(row.id, DeliveryStatus.PENDING, any(), any(), any())
            outboxRepository.countByStatus(DeliveryStatus.PENDING)
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(OUTAGE_ALERT_PREFIX) },
                any(),
                any(),
                any(),
            )
        }
    }

    private fun verifyOutageAlert(expectedPending: Long, expectedError: String) {
        verify(exactly = 1) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(OUTAGE_ALERT_PREFIX) },
                any(),
                match { it.contains("pending=$expectedPending") && it.contains("error=$expectedError") },
                any(),
            )
        }
    }

    private fun verifyNoOutageAlert() {
        verify(exactly = 0) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(OUTAGE_ALERT_PREFIX) },
                any(),
                any(),
                any(),
            )
        }
    }

    private fun verifyNoAlert() {
        verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
    }

    /** Three failures of one push at 0, 15 and 75 seconds start an outage. */
    private fun triggerOutage(row: NotificationOutbox) {
        stubClaim(listOf(row))
        stubSend(tokenFor(row.id), unavailableResult())
        stubPendingCount(1L)
        listOf(0L, FIRST_BACKOFF_SECONDS, SECOND_BACKOFF_SECONDS).forEach { wait ->
            clock.advanceSeconds(wait)
            sut.dispatchBatch(LIMIT_ONE)
        }
    }

    init {
        beforeEach { resetDispatcher() }

        given("AC1 batch rule (a) consecutive UNAVAILABLE rows") {
            `when`("20 consecutive UNAVAILABLE rows fail in a batch with unsent rows after them") {
                then("refunds the run, releases unsent rows, drops invalid tokens, and alerts once") {
                    val invalidRow = outbox(id = 1L)
                    val freshFailures = outboxes(2L..20L)
                    val lastTry = outbox(id = 21L, attempts = LAST_CLAIM_ATTEMPTS)
                    val unsentRows = outboxes(22L..24L)
                    stubClaim(listOf(invalidRow) + freshFailures + lastTry + unsentRows)
                    stubSend(tokenFor(invalidRow.id), unregisteredResult())
                    stubSends(freshFailures + lastTry, unavailableResult())
                    stubPendingCount(PENDING_AFTER_REFUND)

                    sut.dispatchBatch(BATCH_LIMIT)

                    unsentRows.forEach { verifySends(tokenFor(it.id), times = 0) }
                    (freshFailures + unsentRows).forEach { verifyReturnedPending(it, attempts = 0) }
                    verifyReturnedPending(lastTry, attempts = LAST_CLAIM_ATTEMPTS)
                    verify(exactly = 1) {
                        pushTokenRepository.deactivateAllByIdIn(match { tokenFor(invalidRow.id).tokenId in it })
                    }
                    (freshFailures + lastTry + unsentRows).forEach { verifyReturnedBeforeOutageAlert(it) }
                    verifyOutageAlert(PENDING_AFTER_REFUND, ERR_UNAVAILABLE)
                }
            }
            `when`("an earlier UNAVAILABLE row is separated by a RESPONDED row before 20 UNAVAILABLE rows") {
                then("keeps the earlier failed attempt and refunds only the 20-row run") {
                    val beforeReset = outbox(id = 1L)
                    val responder = outbox(id = 2L)
                    val runRows = outboxes(3L..22L)
                    stubClaim(listOf(beforeReset, responder) + runRows)
                    stubSend(tokenFor(beforeReset.id), unavailableResult())
                    stubSend(tokenFor(responder.id), SendResult(ok = true))
                    stubSends(runRows, unavailableResult())
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyRetryScheduled(beforeReset, attempts = 1)
                    runRows.forEach { verifyReturnedPending(it, attempts = 0) }
                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
            `when`("a multi-token row receives both UNAVAILABLE and RESPONDED") {
                then("counts the row as RESPONDED and does not start an outage") {
                    val rows = outboxes(1L..20L)
                    val tokenA = PushTarget(MULTI_TOKEN_A, "ma")
                    val tokenB = PushTarget(MULTI_TOKEN_B, "mb")
                    stubClaim(rows)
                    every { targetResolver.resolveUserTargets(any()) } returns
                        rows.associate { it.user.id to listOf(tokenA, tokenB) }
                    stubSend(tokenA, unavailableResult())
                    stubSend(tokenB, invalidArgResult())

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNoAlert()
                }
            }
        }

        given("AC2 duration rule (b) across batches") {
            `when`("a single row fails 3 times over 75 seconds") {
                then("starts outage on the 3rd failure, refunds that attempt, and sends one alert") {
                    val firstClaim = outbox(id = 10L)
                    stubClaim(listOf(firstClaim))
                    stubSend(tokenFor(firstClaim.id), unavailableResult())
                    stubPendingCount(1L)

                    sut.dispatchBatch(LIMIT_ONE)
                    verifyRetryScheduled(firstClaim, attempts = 1)
                    verifyNoAlert()

                    clock.advanceSeconds(FIRST_BACKOFF_SECONDS)
                    val secondClaim = outbox(id = 10L, attempts = 1)
                    stubClaim(listOf(secondClaim))
                    sut.dispatchBatch(LIMIT_ONE)
                    verifyRetryScheduled(secondClaim, attempts = 2)
                    verifyNoAlert()

                    clock.advanceSeconds(SECOND_BACKOFF_SECONDS)
                    val thirdClaim = outbox(id = 10L, attempts = 2)
                    stubClaim(listOf(thirdClaim))
                    sut.dispatchBatch(LIMIT_ONE)
                    verifyReturnedPending(thirdClaim, attempts = 2)
                    verifyOutageAlert(1L, ERR_UNAVAILABLE)
                }
            }
            `when`("only 2 consecutive UNAVAILABLE rows occur even after 120 seconds") {
                then("does not start an outage") {
                    val row = outbox(id = 1L)
                    stubClaim(listOf(row))
                    stubSend(tokenFor(row.id), unavailableResult())

                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(TWO_MINUTES_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)

                    verifyNoAlert()
                }
            }
            `when`("3 consecutive UNAVAILABLE rows occur at 0s, 30s, and 59s") {
                then("does not start an outage before 60 seconds") {
                    val row = outbox(id = 1L)
                    stubClaim(listOf(row))
                    stubSend(tokenFor(row.id), unavailableResult())

                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(HALF_MINUTE_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(TWENTY_NINE_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)

                    verifyNoAlert()
                }
            }
            `when`("3 consecutive UNAVAILABLE rows occur with elapsed time equal to 60 seconds") {
                then("starts outage and refunds only the triggering row and unsent rows in that batch") {
                    val rowA = outbox(id = 1L)
                    stubClaim(listOf(rowA))
                    stubSend(tokenFor(rowA.id), unavailableResult())
                    sut.dispatchBatch(LIMIT_ONE)

                    clock.advanceSeconds(MIN_DURATION_SECONDS)
                    val rowB = outbox(id = 2L)
                    val rowC = outbox(id = 3L)
                    val rowD = outbox(id = 4L)
                    stubClaim(listOf(rowB, rowC, rowD))
                    stubSends(listOf(rowB, rowC), unavailableResult())
                    stubPendingCount(THREE_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyRetryScheduled(rowB, attempts = 1)
                    verifyReturnedPending(rowC, attempts = 0)
                    verifyReturnedPending(rowD, attempts = 0)
                    verifySends(tokenFor(rowD.id), times = 0)
                    verifyOutageAlert(THREE_COUNT, ERR_UNAVAILABLE)
                }
            }
            `when`("the 20th failure of a batch is also the first one 60 seconds after the run began") {
                then("applies rule (a) and refunds every failure of the run in that batch") {
                    val earlier = outbox(id = 1L)
                    stubClaim(listOf(earlier))
                    stubSend(tokenFor(earlier.id), unavailableResult())
                    sut.dispatchBatch(LIMIT_ONE)

                    val batch = outboxes(2L..21L)
                    val lastToken = tokenFor(batch.last().id).token
                    stubClaim(batch)
                    stubSends(batch, unavailableResult())
                    every { sender.send(lastToken, any(), any(), any()) } answers {
                        clock.advanceSeconds(MIN_DURATION_SECONDS)
                        unavailableResult()
                    }
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    batch.forEach { verifyReturnedPending(it, attempts = 0) }
                    verifyRetryScheduled(earlier, attempts = 1)
                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
        }

        given("AC3 recovery before batch threshold and within 1 minute") {
            `when`("19 UNAVAILABLE rows are followed by RESPONDED and then 19 more UNAVAILABLE rows") {
                then("does not start an outage and retries the failed rows normally") {
                    val firstRun = outboxes(1L..19L)
                    val resetRow = outbox(id = 20L)
                    val secondRun = outboxes(21L..39L)
                    stubClaim(firstRun + resetRow + secondRun)
                    stubSends(firstRun + secondRun, unavailableResult())
                    stubSend(tokenFor(resetRow.id), SendResult(ok = true))

                    sut.dispatchBatch(BATCH_LIMIT)

                    (firstRun + secondRun).forEach { verifyRetryScheduled(it, attempts = 1) }
                    verifySent(resetRow)
                    verifyNoAlert()
                }
            }
        }

        given("AC4 20 consecutive device-level rejections") {
            `when`("UNREGISTERED, INVALID_ARGUMENT, and SENDER_ID_MISMATCH repeat 21 times") {
                then("never starts an outage and preserves normal per-row verdicts") {
                    val rows = outboxes(1L..21L)
                    val results = listOf(unregisteredResult(), invalidArgResult(), mismatchResult())
                    stubClaim(rows)
                    rows.forEachIndexed { idx, row -> stubSend(tokenFor(row.id), results[idx % results.size]) }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNoOutageAlert()
                    verifyDead(rows[0], attempts = 1)
                    verifyDead(rows[1], attempts = 1)
                    verifyRetryScheduled(rows[2], attempts = 1)
                }
            }
        }

        given("AC5 IGNORED errors (THIRD_PARTY_AUTH_ERROR)") {
            `when`("20 consecutive IGNORED rows occur") {
                then("never starts an outage and records normal retries") {
                    val rows = outboxes(1L..20L)
                    stubClaim(rows)
                    stubSends(rows, ignoredResult())

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNoAlert()
                    rows.forEach { verifyRetryScheduled(it, attempts = 1) }
                }
            }
            `when`("an IGNORED row sits between 19 UNAVAILABLE rows and the 20th UNAVAILABLE row") {
                then("does not reset the run and triggers outage on the 20th UNAVAILABLE row") {
                    val firstRun = outboxes(1L..19L)
                    val ignoredRow = outbox(id = 20L)
                    val twentieth = outbox(id = 21L)
                    stubClaim(firstRun + ignoredRow + twentieth)
                    stubSends(firstRun + twentieth, unavailableResult())
                    stubSend(tokenFor(ignoredRow.id), ignoredResult())
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
        }

        given("AC6 server-side errors outside send") {
            `when`("corrupt dataJson rows repeat 20 times") {
                then("never starts an outage and schedules normal retries") {
                    val rows = (1L..20L).map { outbox(id = it, dataJson = CORRUPT_JSON) }
                    stubClaim(rows)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNoAlert()
                    rows.forEach { verifyRetryScheduled(it, attempts = 1) }
                }
            }
            `when`("a corrupt dataJson row sits between 19 UNAVAILABLE rows and the 20th UNAVAILABLE row") {
                then("neither extends nor resets the run so outage starts on the 20th UNAVAILABLE row") {
                    val firstRun = outboxes(1L..19L)
                    val corrupt = outbox(id = 20L, dataJson = CORRUPT_JSON)
                    val twentieth = outbox(id = 21L)
                    stubClaim(firstRun + corrupt + twentieth)
                    stubSends(firstRun + twentieth, unavailableResult())
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
        }

        given("AC7 QUOTA_EXCEEDED errors counted as UNAVAILABLE") {
            `when`("20 consecutive QUOTA_EXCEEDED failures occur in one batch") {
                then("starts outage and includes RESOURCE_EXHAUSTED in the alert") {
                    val rows = outboxes(1L..20L)
                    stubClaim(rows)
                    stubSends(rows, unavailableResult(ERR_QUOTA))
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyOutageAlert(TWENTY_COUNT, ERR_QUOTA)
                }
            }
        }

        given("AC8 outage probe cadence and rotation") {
            `when`("59 seconds pass after outage start") {
                then("claims nothing before probe interval elapses") {
                    triggerOutage(outbox(id = 10L))

                    clock.advanceSeconds(FIFTY_NINE_SECONDS)
                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = TRIGGER_BATCHES) { outboxRepository.lockNextClaimable(any()) }
                }
            }
            `when`("probes keep failing at 60-second intervals with rows 10, 20, and 30") {
                then("probes 20, 30, then 10, one push each, with attempts unchanged and no extra alert") {
                    val rows = listOf(10L, 20L, 30L).map { outbox(id = it) }
                    triggerOutage(rows.first())
                    stubClaim(rows)
                    val probed = mutableListOf<String>()
                    every { sender.send(capture(probed), any(), any(), any()) } returns unavailableResult()

                    repeat(rows.size) { previousProbes ->
                        clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                        sut.dispatchBatch(BATCH_LIMIT)
                        probed.size shouldBe previousProbes + 1
                    }

                    probed shouldBe listOf(20L, 30L, 10L).map { tokenFor(it).token }
                    // The first row was also returned once when its failure started the outage.
                    verifyReturnedPending(rows.first(), attempts = 0, times = rows.size + 1)
                    rows.drop(1).forEach { verifyReturnedPending(it, attempts = 0, times = rows.size) }
                    verifyOutageAlert(1L, ERR_UNAVAILABLE)
                }
            }
            `when`("a probe batch has no sendable rows") {
                then("does not count as a probe so the next call claims immediately") {
                    triggerOutage(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val tokenless = outbox(id = 11L)
                    stubClaim(listOf(tokenless))
                    every { targetResolver.resolveUserTargets(any()) } returns emptyMap()
                    sut.dispatchBatch(BATCH_LIMIT)

                    clock.advanceSeconds(1L)
                    val sendable = outbox(id = 12L)
                    stubClaim(listOf(sendable))
                    stubSend(tokenFor(sendable.id), SendResult(ok = true))
                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) {
                        outboxRepository.updateResult(tokenless.id, DeliveryStatus.SENT, any(), any(), null)
                    }
                    verifySends(tokenFor(sendable.id), times = 1)
                }
            }
            `when`("the first probe row returns IGNORED") {
                then("records it and tries the next sendable row in the same batch") {
                    triggerOutage(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val ignoredProbe = outbox(id = 20L)
                    val nextProbe = outbox(id = 30L)
                    stubClaim(listOf(ignoredProbe, nextProbe))
                    stubSend(tokenFor(ignoredProbe.id), ignoredResult())
                    stubSend(tokenFor(nextProbe.id), SendResult(ok = true))

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyRetryScheduled(ignoredProbe, attempts = 1)
                    verifySent(nextProbe)
                }
            }
        }

        given("AC9 recovery on RESPONDED probe") {
            `when`("the probe succeeds and another row already delivered to token 1") {
                then("sends the rest without the delivered token and claims again on the next tick") {
                    triggerOutage(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val probe = outbox(id = 20L)
                    val partial = outbox(id = 30L)
                    partial.deliveredTokenIds = "[1]"
                    val tokenAlready = PushTarget(1L, "already-sent")
                    val tokenPending = PushTarget(2L, "pending-send")
                    stubClaim(listOf(probe, partial))
                    every { targetResolver.resolveUserTargets(any()) } returns mapOf(
                        probe.user.id to listOf(tokenFor(probe.id)),
                        partial.user.id to listOf(tokenAlready, tokenPending),
                    )
                    stubSend(tokenFor(probe.id), SendResult(ok = true))
                    stubSend(tokenPending, SendResult(ok = true))

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifySends(tokenAlready, times = 0)
                    verifySends(tokenPending, times = 1)
                    verify(exactly = 1) {
                        outboxRepository.updateResult(partial.id, DeliveryStatus.SENT, 1, any(), "[1,2]")
                    }

                    clock.advanceSeconds(TWO_SECONDS)
                    val nextRow = outbox(id = 40L)
                    stubClaim(listOf(nextRow))
                    stubSend(tokenFor(nextRow.id), SendResult(ok = true))
                    sut.dispatchBatch(BATCH_LIMIT)
                    verifySends(tokenFor(nextRow.id), times = 1)
                }
            }
        }

        given("AC10 single poison push alongside healthy pushes") {
            `when`("a healthy push arrives after the poison push started an outage") {
                then("recovers within 2 minutes on the next probe") {
                    triggerOutage(outbox(id = 1L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val poison = outbox(id = 1L)
                    val healthy = outbox(id = 2L)
                    stubClaim(listOf(poison, healthy))
                    stubSend(tokenFor(healthy.id), SendResult(ok = true))

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifySent(healthy)
                }
            }
            `when`("healthy pushes succeed between every attempt of a poison push") {
                then("counts each attempt until the poison push ends DEAD on the 5th attempt") {
                    val healthy = outbox(id = 2L)
                    stubSend(tokenFor(1L), unavailableResult())
                    stubSend(tokenFor(healthy.id), SendResult(ok = true))

                    repeat(LAST_CLAIM_ATTEMPTS) { attempts ->
                        val poison = outbox(id = 1L, attempts = attempts)
                        stubClaim(listOf(poison, healthy))
                        sut.dispatchBatch(BATCH_LIMIT)
                        verifyRetryScheduled(poison, attempts = attempts + 1)
                        clock.advanceSeconds(MINUTE_SECONDS)
                    }
                    val lastTry = outbox(id = 1L, attempts = LAST_CLAIM_ATTEMPTS)
                    stubClaim(listOf(lastTry))
                    sut.dispatchBatch(LIMIT_ONE)

                    verifyDead(lastTry, attempts = MAX_ATTEMPTS)
                    verifyNoOutageAlert()
                }
            }
        }
    }

    private companion object {
        val BASE_NOW: Instant = Instant.parse("2026-06-01T00:00:00Z")
        val CLAIM_AVAILABLE_AT: Instant = Instant.parse("2026-05-31T23:59:00Z")
        const val VALID_JSON = "{}"
        const val CORRUPT_JSON = "{not-json"
        const val OUTAGE_ALERT_PREFIX = "PushDispatch:outage:"
        const val ERR_UNAVAILABLE = "UNAVAILABLE"
        const val ERR_QUOTA = "RESOURCE_EXHAUSTED"
        const val ERR_THIRD_PARTY = "UNAUTHENTICATED"
        const val ERR_UNREGISTERED = "NOT_FOUND"
        const val ERR_INVALID_ARGUMENT = "INVALID_ARGUMENT"
        const val ERR_SENDER_MISMATCH = "PERMISSION_DENIED"
        const val TOKEN_ID_BASE = 100L
        const val MULTI_TOKEN_A = 900L
        const val MULTI_TOKEN_B = 901L
        const val BATCH_LIMIT = 50
        const val LIMIT_ONE = 1
        const val TRIGGER_BATCHES = 3

        // Attempts read by the claim: this claim makes it the fifth and last attempt.
        const val LAST_CLAIM_ATTEMPTS = 4
        const val MAX_ATTEMPTS = 5
        const val PENDING_AFTER_REFUND = 23L
        const val TWENTY_COUNT = 20L
        const val THREE_COUNT = 3L
        const val TWO_SECONDS = 2L
        const val FIRST_BACKOFF_SECONDS = 15L
        const val SECOND_BACKOFF_SECONDS = 60L
        const val HALF_MINUTE_SECONDS = 30L
        const val TWENTY_NINE_SECONDS = 29L
        const val FIFTY_NINE_SECONDS = 59L
        const val MIN_DURATION_SECONDS = 60L
        const val PROBE_INTERVAL_SECONDS = 60L
        const val MINUTE_SECONDS = 60L
        const val TWO_MINUTES_SECONDS = 120L
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushExpiryAndDeadAlertAcceptanceTest.kt`
Cases: AC5, AC11, AC12, AC13, AC27, AC28

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class PushExpiryAndDeadAlertAcceptanceTest : BehaviorSpec() {
    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
        fun advanceSeconds(seconds: Long) {
            current = current.plusSeconds(seconds)
        }
    }

    private lateinit var outboxRepository: NotificationOutboxRepository
    private lateinit var targetResolver: NotificationTargetResolver
    private lateinit var sender: PushNotificationSender
    private lateinit var discordAlertService: DiscordAlertService
    private lateinit var clock: MutableClock
    private lateinit var sut: NotificationDispatcher

    // The outage state lives in the dispatcher instance, so every test gets its own dispatcher,
    // clock and mocks, whatever the isolation mode of the spec does.
    private fun resetDispatcher() {
        outboxRepository = mockk(relaxed = true)
        targetResolver = mockk()
        sender = mockk()
        discordAlertService = mockk(relaxed = true)
        clock = MutableClock(BASE_NOW)
        sut = NotificationDispatcher(
            outboxRepository = outboxRepository,
            targetResolver = targetResolver,
            pushTokenRepository = mockk(relaxed = true),
            sender = sender,
            objectMapper = ObjectMapper(),
            transactionTemplate = TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true)),
            discordAlertService = discordAlertService,
            properties = PushDeliveryProperties(),
            clock = clock,
        )
    }

    private fun setField(target: Any, name: String, value: Any) {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            val field = type.declaredFields.firstOrNull { it.name == name }
            if (field != null) {
                field.isAccessible = true
                field.set(target, value)
                return
            }
            type = type.superclass
        }
        error("Field $name not found on ${target.javaClass}")
    }

    private fun outbox(
        id: Long,
        type: NotificationType,
        ageSeconds: Long = 0L,
        attempts: Int = 0,
        deliveredTokenIds: String? = null,
    ): NotificationOutbox {
        val user = UserFixtures.user(email = "u$id@test.com", nickname = "u$id", externalId = "ext-$id")
        setField(user, "id", id)
        val item = NotificationOutbox(
            user = user,
            type = type,
            dataJson = VALID_JSON,
            attempts = attempts,
            availableAt = CLAIM_AVAILABLE_AT,
        )
        item.deliveredTokenIds = deliveredTokenIds
        setField(item, "id", id)
        setField(item, "createdAt", clock.instant().minusSeconds(ageSeconds))
        return item
    }

    private fun tokenFor(id: Long) = PushTarget(id, "tok-$id")

    private fun stubClaim(
        items: List<NotificationOutbox>,
        tokensFor: (NotificationOutbox) -> List<PushTarget> = { listOf(tokenFor(it.id)) },
    ) {
        every { outboxRepository.lockNextClaimable(any()) } returns items
        every { targetResolver.resolveUserTargets(any()) } returns
            items.associate { it.user.id to tokensFor(it) }
    }

    private fun stubSend(row: NotificationOutbox, result: SendResult) {
        every { sender.send(tokenFor(row.id).token, any(), any(), any()) } returns result
    }

    private fun startOutage() {
        val trigger = outbox(id = 1L, type = NotificationType.NOTICE)
        stubClaim(listOf(trigger))
        stubSend(trigger, SendResult(ok = false, error = ERR_UNAVAILABLE, outageSignal = OutageSignal.UNAVAILABLE))
        listOf(0L, FIRST_RETRY_SECONDS, MINUTE_SECONDS).forEach { wait ->
            clock.advanceSeconds(wait)
            sut.dispatchBatch(1)
        }
    }

    private fun verifySends(row: NotificationOutbox, times: Int) {
        verify(exactly = times) { sender.send(tokenFor(row.id).token, any(), any(), any()) }
    }

    private fun verifyNothingSent() {
        verify(exactly = 0) { sender.send(any(), any(), any(), any()) }
    }

    private fun verifySentNow(row: NotificationOutbox) {
        verifySends(row, times = 1)
        verify(exactly = 1) {
            outboxRepository.updateResult(row.id, DeliveryStatus.SENT, 1, any(), any())
        }
    }

    private fun verifyClosed(row: NotificationOutbox, status: DeliveryStatus, delivered: String? = null) {
        verify(exactly = 1) {
            outboxRepository.updateResult(row.id, status, any(), any(), delivered)
        }
    }

    private fun verifyNoAlert() {
        verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
    }

    private fun verifyDeadAlert(count: Int) {
        verify(exactly = 1) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(DEAD_ALERT_PREFIX) },
                any(),
                match { it.contains("count=$count") },
                any(),
            )
        }
    }

    private fun verifyNoDeadAlert() {
        verify(exactly = 0) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(DEAD_ALERT_PREFIX) },
                any(),
                any(),
                any(),
            )
        }
    }

    init {
        beforeEach { resetDispatcher() }

        given("AC11 CHAT_MESSAGE validity period") {
            `when`("age is 3600 seconds or 3600.9 seconds") {
                then("sends normally and marks SENT") {
                    val exact = outbox(10L, NotificationType.CHAT_MESSAGE, CHAT_TTL_SECONDS)
                    val fractional = outbox(11L, NotificationType.CHAT_MESSAGE)
                    val fractionalCreatedAt =
                        clock.instant().minusSeconds(CHAT_TTL_SECONDS).minusMillis(NINE_HUNDRED_MS)
                    setField(fractional, "createdAt", fractionalCreatedAt)
                    stubClaim(listOf(exact, fractional))
                    every { sender.send(any(), any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifySentNow(exact)
                    verifySentNow(fractional)
                }
            }
            `when`("age is 3601 seconds") {
                then("does not send, closes FAILED, and emits no dead alert") {
                    val expired = outbox(10L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS)
                    stubClaim(listOf(expired))

                    sut.dispatchBatch(1)

                    verifyNothingSent()
                    verifyClosed(expired, DeliveryStatus.FAILED)
                    verifyNoAlert()
                }
            }
            `when`("an expired CHAT_MESSAGE is reclaimed at attempt limit or has no active token") {
                then("still closes FAILED instead of DEAD or SENT without alerting") {
                    val limitHit =
                        outbox(10L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS, ATTEMPT_LIMIT)
                    val tokenless = outbox(11L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS)
                    stubClaim(listOf(limitHit, tokenless)) { item ->
                        if (item.id == limitHit.id) listOf(tokenFor(item.id)) else emptyList()
                    }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNothingSent()
                    verifyClosed(limitHit, DeliveryStatus.FAILED)
                    verifyClosed(tokenless, DeliveryStatus.FAILED)
                    verifyNoAlert()
                }
            }
            `when`("an expired CHAT_MESSAGE is claimed during an outage probe") {
                then("closes FAILED without sending or alerting") {
                    startOutage()
                    clock.advanceSeconds(MINUTE_SECONDS)
                    val expired = outbox(20L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS)
                    stubClaim(listOf(expired))

                    sut.dispatchBatch(1)

                    verifySends(expired, times = 0)
                    verifyClosed(expired, DeliveryStatus.FAILED)
                    verifyNoDeadAlert()
                }
            }
        }

        given("AC12 non-chat, non-terms validity period") {
            `when`("age is 86400 seconds") {
                then("sends normally and marks SENT") {
                    val notice = outbox(10L, NotificationType.NOTICE, DEFAULT_TTL_SECONDS)
                    stubClaim(listOf(notice))
                    stubSend(notice, SendResult(ok = true))

                    sut.dispatchBatch(1)

                    verifySentNow(notice)
                }
            }
            `when`("age is 86401 seconds with active tokens and nothing delivered") {
                then("closes DEAD without sending and counts every type in one dead alert") {
                    val types = listOf(
                        NotificationType.NOTICE,
                        NotificationType.PARTY_MEMBER_JOINED,
                        NotificationType.PARTY_HOST_DELEGATED,
                        NotificationType.PARTY_DELETED,
                    )
                    val rows = types.mapIndexed { idx, type ->
                        outbox(idx + 1L, type, DEFAULT_EXPIRED_SECONDS)
                    }
                    stubClaim(rows)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNothingSent()
                    rows.forEach { verifyClosed(it, DeliveryStatus.DEAD) }
                    verifyDeadAlert(count = rows.size)
                }
            }
            `when`("age is 86401 seconds with nothing delivered and no active token") {
                then("closes SENT instead of DEAD and emits no dead alert") {
                    val tokenless = outbox(10L, NotificationType.NOTICE, DEFAULT_EXPIRED_SECONDS)
                    stubClaim(listOf(tokenless)) { emptyList() }

                    sut.dispatchBatch(1)

                    verifyNothingSent()
                    verifyClosed(tokenless, DeliveryStatus.SENT)
                    verifyNoAlert()
                }
            }
        }

        given("AC27 TERMS_RECONSENT has no expiry") {
            `when`("outage recovers after 25 hours") {
                then("sends the TERMS_RECONSENT notification and marks SENT") {
                    startOutage()
                    val termsRow = outbox(20L, NotificationType.TERMS_RECONSENT, TWENTY_FIVE_HOURS_SECONDS)
                    stubClaim(listOf(termsRow))
                    stubSend(termsRow, SendResult(ok = true))

                    clock.advanceSeconds(MINUTE_SECONDS)
                    sut.dispatchBatch(1)

                    verifySentNow(termsRow)
                }
            }
        }

        given("AC28 partially delivered rows past validity period") {
            `when`("a CHAT_MESSAGE and a NOTICE at the attempt limit are expired after one delivery") {
                then("closes SENT without sending remaining tokens and emits no dead alert") {
                    val chat = outbox(
                        id = 10L,
                        type = NotificationType.CHAT_MESSAGE,
                        ageSeconds = CHAT_EXPIRED_SECONDS,
                        deliveredTokenIds = DELIVERED,
                    )
                    val notice = outbox(
                        id = 11L,
                        type = NotificationType.NOTICE,
                        ageSeconds = DEFAULT_EXPIRED_SECONDS,
                        attempts = ATTEMPT_LIMIT,
                        deliveredTokenIds = DELIVERED,
                    )
                    stubClaim(listOf(chat, notice)) {
                        listOf(PushTarget(1L, "sent"), PushTarget(2L, "unsent"))
                    }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNothingSent()
                    verifyClosed(chat, DeliveryStatus.SENT, DELIVERED)
                    verifyClosed(notice, DeliveryStatus.SENT, DELIVERED)
                    verifyNoAlert()
                }
            }
        }

        given("AC5 and AC13 platform credential error on the last attempt") {
            `when`("an IGNORED failure uses up the 5th attempt") {
                then("closes DEAD and sends the permanent-failure alert") {
                    val row = outbox(1L, NotificationType.NOTICE, attempts = LAST_CLAIM_ATTEMPTS)
                    stubClaim(listOf(row))
                    stubSend(row, SendResult(ok = false, outageSignal = OutageSignal.IGNORED))

                    sut.dispatchBatch(1)

                    verifyClosed(row, DeliveryStatus.DEAD)
                    verifyDeadAlert(count = 1)
                }
            }
        }

        given("AC13 permanent-failure operational alert per batch") {
            `when`("a batch produces 4 new DEAD rows alongside excluded outcomes") {
                then("sends exactly one alert with count=4") {
                    val exhausted = outbox(1L, NotificationType.NOTICE, attempts = LAST_CLAIM_ATTEMPTS)
                    val permanent = outbox(2L, NotificationType.NOTICE)
                    val reclaimed = outbox(3L, NotificationType.NOTICE, attempts = ATTEMPT_LIMIT)
                    val expiredNotice = outbox(4L, NotificationType.NOTICE, DEFAULT_EXPIRED_SECONDS)
                    val expiredChat = outbox(5L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS)
                    val expiredPartial = outbox(
                        id = 6L,
                        type = NotificationType.NOTICE,
                        ageSeconds = DEFAULT_EXPIRED_SECONDS,
                        deliveredTokenIds = DELIVERED,
                    )
                    val failedWrite = outbox(7L, NotificationType.NOTICE, attempts = ATTEMPT_LIMIT)
                    val newlyDead = listOf(exhausted, permanent, reclaimed, expiredNotice)
                    stubClaim(newlyDead + listOf(expiredChat, expiredPartial, failedWrite))
                    stubSend(exhausted, SendResult(ok = false, outageSignal = OutageSignal.UNAVAILABLE))
                    stubSend(permanent, SendResult(ok = false, permanent = true, tokenInvalid = true))
                    every {
                        outboxRepository.updateResult(failedWrite.id, DeliveryStatus.DEAD, any(), any(), any())
                    } throws RuntimeException(WRITE_FAILED)

                    sut.dispatchBatch(BATCH_LIMIT)

                    newlyDead.forEach { verifyClosed(it, DeliveryStatus.DEAD) }
                    verifyDeadAlert(count = newlyDead.size)
                }
            }
            `when`("two batches within one minute each create new DEAD rows") {
                then("emits two alerts with distinct sources so Discord dedup cannot drop the second") {
                    val sources = mutableListOf<String>()
                    every {
                        discordAlertService.sendOperationalAlert(capture(sources), any(), any(), any())
                    } returns Unit
                    stubClaim(listOf(outbox(1L, NotificationType.NOTICE, attempts = ATTEMPT_LIMIT)))
                    sut.dispatchBatch(1)

                    clock.advanceSeconds(TEN_SECONDS)
                    stubClaim(listOf(outbox(2L, NotificationType.NOTICE, attempts = ATTEMPT_LIMIT)))
                    sut.dispatchBatch(1)

                    sources.shouldHaveSize(2)
                    sources.all { it.startsWith(DEAD_ALERT_PREFIX) } shouldBe true
                    sources.toSet().shouldHaveSize(2)
                }
            }
            `when`("no row newly ends DEAD even though old DEAD rows remain") {
                then("sends no alert") {
                    val healthy = outbox(1L, NotificationType.NOTICE)
                    every { outboxRepository.countByStatus(DeliveryStatus.DEAD) } returns OLD_DEAD_COUNT
                    stubClaim(listOf(healthy))
                    stubSend(healthy, SendResult(ok = true))

                    sut.dispatchBatch(1)

                    verifySentNow(healthy)
                    verifyNoAlert()
                }
            }
        }
    }

    private companion object {
        val BASE_NOW: Instant = Instant.parse("2026-06-01T00:00:00Z")
        val CLAIM_AVAILABLE_AT: Instant = Instant.parse("2026-05-31T23:59:00Z")
        const val VALID_JSON = "{}"
        const val DELIVERED = "[1]"
        const val DEAD_ALERT_PREFIX = "PushDispatch:dead:"
        const val ERR_UNAVAILABLE = "UNAVAILABLE"
        const val WRITE_FAILED = "write failed"
        const val BATCH_LIMIT = 20

        // Attempts read by the claim: 4 is sent as the fifth and last attempt, 5 is closed unsent.
        const val LAST_CLAIM_ATTEMPTS = 4
        const val ATTEMPT_LIMIT = 5
        const val OLD_DEAD_COUNT = 99L
        const val CHAT_TTL_SECONDS = 3600L
        const val CHAT_EXPIRED_SECONDS = 3601L
        const val DEFAULT_TTL_SECONDS = 86400L
        const val DEFAULT_EXPIRED_SECONDS = 86401L
        const val TWENTY_FIVE_HOURS_SECONDS = 90000L
        const val NINE_HUNDRED_MS = 900L
        const val FIRST_RETRY_SECONDS = 15L
        const val MINUTE_SECONDS = 60L
        const val TEN_SECONDS = 10L
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushTokenAcceptanceIntegrationTest.kt`
Cases: AC21, AC22, AC23, AC24, AC26

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.notification.push.PushToken
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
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
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class PushTokenAcceptanceIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var appVersions: AppVersionRepository
    @Autowired private lateinit var pushTokens: PushTokenRepository

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString()
        return users.saveAndFlush(User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag))
    }

    private fun androidVersion(): AppVersion =
        appVersions.findByVersionAndPlatform(APP_VERSION, Platform.ANDROID)
            ?: appVersions.saveAndFlush(AppVersion(Platform.ANDROID, APP_VERSION, false))

    private fun seedToken(
        user: User,
        token: String,
        createdAt: Instant,
        lastUpdatedAt: Instant?,
        active: Boolean = true,
    ): PushToken {
        val saved = pushTokens.saveAndFlush(
            PushToken(
                token = token,
                platform = PushToken.PushPlatform.ANDROID,
                deviceModel = "seed",
                active = active,
                user = user,
                appVersion = androidVersion(),
            ),
        )
        jdbc.update(
            "UPDATE push_token SET created_at = ?, last_updated_at = ? WHERE id = ?",
            Timestamp.from(createdAt),
            lastUpdatedAt?.let(Timestamp::from),
            saved.id,
        )
        return saved
    }

    /** Active tokens `t-<index>`, each registered one second after the one before it. */
    private fun seedTokens(user: User, indexes: IntRange, base: Instant): List<String> =
        indexes.map { index ->
            val registeredAt = base.plusSeconds(index.toLong())
            seedToken(user, "t-$index", registeredAt, registeredAt).token
        }

    private fun anHourAgo(): Instant = Instant.now().minusSeconds(HOUR_SECONDS)

    private fun register(user: User, token: String, deviceModel: String = DEFAULT_DEVICE) {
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
        response.statusCode shouldBe HttpStatus.OK
    }

    private fun activeTokensOf(user: User): List<String> =
        pushTokens.findAllByUserIdInAndActiveTrue(listOf(user.id)).map { it.token }

    private fun deviceModelOf(token: String): String? = pushTokens.findByToken(token)?.deviceModel

    init {
        extensions(SpringExtension())

        beforeEach {
            jdbc.update("DELETE FROM push_token")
            androidVersion()
        }

        given("AC21 registering within the active token cap") {
            `when`("a user with 9 active tokens registers a 10th token") {
                then("keeps all 10 tokens active") {
                    val user = newUser()
                    val initial = seedTokens(user, 1..NINE, anHourAgo())

                    register(user, "t-10")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial + "t-10")
                }
            }
        }

        given("AC22 active token cap overflow") {
            `when`("a user with 10 active tokens registers an 11th new token") {
                then("deactivates the oldest token and keeps 10 active including the new one") {
                    val user = newUser()
                    val initial = seedTokens(user, 1..TEN, anHourAgo())

                    register(user, "t-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "t-11")
                }
            }
            `when`("a user with 12 active tokens registers a 13th new token") {
                then("deactivates the 3 oldest tokens and leaves 10 active") {
                    val user = newUser()
                    val initial = seedTokens(user, 1..TWELVE, anHourAgo())

                    register(user, "t-13")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(THREE) + "t-13")
                }
            }
            `when`("a user with 10 active tokens re-registers an inactive token") {
                then("reactivates it and deactivates the oldest active token") {
                    val user = newUser()
                    val base = anHourAgo()
                    val older = base.minusSeconds(TEN_SECONDS)
                    val initial = seedTokens(user, 1..TEN, base)
                    seedToken(user, "t-old-off", older, older, active = false)

                    register(user, "t-old-off")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "t-old-off")
                }
            }
            `when`("a user with 10 active tokens registers a token previously owned by another user") {
                then("reassigns the token active and deactivates the caller's oldest active token") {
                    val other = newUser()
                    val user = newUser()
                    val base = anHourAgo()
                    val older = base.minusSeconds(TEN_SECONDS)
                    seedToken(other, "shared", older, older)
                    val initial = seedTokens(user, 1..TEN, base)

                    register(user, "shared")

                    activeTokensOf(other) shouldBe emptyList()
                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "shared")
                }
            }
        }

        given("AC23 re-registering updates recency and NULL last_updated_at falls back to created_at") {
            `when`("the oldest active token is re-registered before adding a new token") {
                then("keeps the re-registered token and deactivates the second-oldest") {
                    val user = newUser()
                    val initial = seedTokens(user, 1..TEN, anHourAgo())

                    register(user, "t-1")
                    register(user, "t-11")

                    val expected = listOf("t-1") + initial.drop(2) + "t-11"
                    activeTokensOf(user) shouldContainExactlyInAnyOrder expected
                }
            }
            `when`("a legacy token has NULL last_updated_at and the oldest created_at") {
                then("treats its created_at as lastRegisteredAt and deactivates it first") {
                    val user = newUser()
                    val base = anHourAgo()
                    seedToken(user, "legacy-oldest", base, null)
                    val newer = seedTokens(user, 2..TEN, base)

                    register(user, "t-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (newer + "t-11")
                }
            }
        }

        given("AC24 multiple tokens registered in the same second") {
            `when`("10 active tokens share the exact same created_at and last_updated_at") {
                then("deactivates the smallest id first and keeps the newly registered token") {
                    val user = newUser()
                    val sameSecond = anHourAgo()
                    val seeded = (1..TEN)
                        .map { seedToken(user, "same-$it", sameSecond, sameSecond) }
                        .sortedBy { it.id }
                        .map { it.token }

                    register(user, "same-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (seeded.drop(1) + "same-11")
                }
            }
        }

        given("AC26 deviceModel length and UTF-16 surrogate pair boundary") {
            `when`("deviceModel is 64 ASCII, 65 ASCII, 62 ASCII + emoji, or 63 ASCII + emoji") {
                then("keeps up to 64 units and never stores half of a surrogate pair") {
                    val user = newUser()
                    val ascii64 = "a".repeat(MAX_DEVICE_LEN)
                    val ascii65 = "b".repeat(OVER_DEVICE_LEN)
                    val emojiFits = "${"c".repeat(FIT_EMOJI_PREFIX)}$EMOJI"
                    val emojiStraddles = "${"d".repeat(STRADDLE_EMOJI_PREFIX)}$EMOJI"

                    register(user, "d-64", ascii64)
                    register(user, "d-65", ascii65)
                    register(user, "d-emoji-fit", emojiFits)
                    register(user, "d-emoji-cut", emojiStraddles)
                    register(user, "d-ko-65", "가".repeat(OVER_DEVICE_LEN))

                    deviceModelOf("d-64") shouldBe ascii64
                    deviceModelOf("d-65") shouldBe "b".repeat(MAX_DEVICE_LEN)
                    deviceModelOf("d-emoji-fit") shouldBe emojiFits
                    val cut = deviceModelOf("d-emoji-cut")
                    cut shouldBe "d".repeat(STRADDLE_EMOJI_PREFIX)
                    cut?.last()?.let { Character.isHighSurrogate(it) } shouldBe false
                    deviceModelOf("d-ko-65") shouldBe "가".repeat(MAX_DEVICE_LEN)
                }
            }
            `when`("an existing token is re-registered with a 65-character deviceModel") {
                then("cuts the new name to 64 as well") {
                    val user = newUser()
                    register(user, "d-again", "a".repeat(MAX_DEVICE_LEN))

                    register(user, "d-again", "b".repeat(OVER_DEVICE_LEN))

                    deviceModelOf("d-again") shouldBe "b".repeat(MAX_DEVICE_LEN)
                }
            }
        }
    }

    private companion object {
        const val APP_VERSION = "1.0.0"
        const val DEFAULT_DEVICE = "Pixel 9"
        const val EMOJI = "😀"
        const val NICK_LEN = 10
        const val HOUR_SECONDS = 3600L
        const val TEN_SECONDS = 10L
        const val THREE = 3
        const val NINE = 9
        const val TEN = 10
        const val TWELVE = 12
        const val MAX_DEVICE_LEN = 64
        const val OVER_DEVICE_LEN = 65
        const val FIT_EMOJI_PREFIX = 62
        const val STRADDLE_EMOJI_PREFIX = 63
    }
}
```

## Questions

- Q1: When the push service has already answered or failed for a push and saving that push's result then fails, does the send still count for the outage run? AC6 in `intent.md` says a failed result write neither extends nor resets the run, while the first bullet of REQ-001 in `spec.md` gives the row the outcome of its send and lists only errors outside `send` as having no outcome.