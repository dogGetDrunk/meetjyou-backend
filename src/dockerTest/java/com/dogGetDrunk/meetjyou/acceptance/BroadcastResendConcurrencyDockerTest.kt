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
