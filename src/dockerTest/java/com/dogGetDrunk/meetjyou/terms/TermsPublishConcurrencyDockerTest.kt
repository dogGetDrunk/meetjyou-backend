package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.UniqueConstraintConflicts
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.SqlPausePoint
import com.dogGetDrunk.meetjyou.terms.dto.PublishTermsRequest
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/**
 * One ACTIVE terms row per type is enforced by uk_terms_active_type, a MySQL-only generated-column
 * index (the H2 schema comes from the entity). Two publishes of the same type that both read the same
 * previous state must end with exactly one ACTIVE row and the loser refused as a 409 conflict.
 *
 * The overlap is forced: each of the two publish workers pauses right before its first write
 * statement (SqlPausePoint, armed per thread), and both are released only after both arrived, so
 * both transactions have read the previous state before either writes. Other threads and the
 * sequential cases are never paused.
 */
// Bean overriding: component scan also picks up other dockerTest specs' nested slice configs.
@SpringBootTest(
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@MockBean(FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class)
class TermsPublishConcurrencyDockerTest : BehaviorSpec() {
    @Autowired private lateinit var service: TermsService
    @Autowired private lateinit var jdbc: JdbcTemplate
    @MockBean private lateinit var content: TermsContentUrlGenerator

    private val passedPause = AtomicInteger()

    private fun request(version: String) = PublishTermsRequest(
        type = TYPE,
        version = version,
        displayText = "이용약관",
        required = true,
        contentHash = "a".repeat(HASH_LENGTH),
    )

    private fun seedActive(version: String, effectiveAt: Instant) {
        jdbc.update(
            SEED_SQL,
            UUID.randomUUID().toString(), TYPE.name, version, "terms/published/$version.html",
            Timestamp.from(effectiveAt),
        )
    }

    private fun activeVersions(): List<String> =
        jdbc.queryForList("SELECT version FROM terms WHERE type = ? AND status = 'ACTIVE'", String::class.java, TYPE.name)

    private fun race(first: String, second: String, firstWrite: String): List<Result<String>> {
        val executor = Executors.newFixedThreadPool(WORKERS)
        val points = listOf(SqlPausePoint.Point(firstWrite), SqlPausePoint.Point(firstWrite))
        try {
            val futures = listOf(first, second).zip(points).map { (version, point) ->
                executor.submit<String> {
                    SqlPausePoint.arm(point)
                    try {
                        service.publishTerms(request(version)).version
                    } finally {
                        SqlPausePoint.disarm()
                    }
                }
            }
            points.forEach { point ->
                withClue("each publish worker must reach its first write") {
                    point.reached.await(PAUSE_SECONDS, TimeUnit.SECONDS) shouldBe true
                }
                passedPause.incrementAndGet()
            }
            points.forEach { it.release.countDown() }
            return futures.map { future ->
                try {
                    Result.success(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                } catch (e: ExecutionException) {
                    Result.failure(e.cause ?: e)
                }
            }
        } finally {
            points.forEach { it.release.countDown() }
            executor.shutdownNow()
        }
    }

    private fun assertOneWinnerOneConflict(results: List<Result<String>>) {
        withClue("both publish workers must have read before either wrote") { passedPause.get() shouldBe WORKERS }
        results.count { it.isSuccess } shouldBe 1
        val loser = results.single { it.isFailure }.exceptionOrNull()
        val conflict = loser.shouldBeInstanceOf<DataIntegrityViolationException>()
        UniqueConstraintConflicts.errorCodeFor(conflict) shouldBe ErrorCode.CONCURRENT_REQUEST_CONFLICT
        activeVersions() shouldBe listOf(results.single { it.isSuccess }.getOrThrow())
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            jdbc.update("DELETE FROM notification_outbox")
            jdbc.update("DELETE FROM user_terms")
            jdbc.update("DELETE FROM terms")
            passedPause.set(0)
            `when`(content.publishContent(anyType(), anyString(), anyString()))
                .thenAnswer { TermsContentKeys.newPublished() }
        }

        given("활성 v1이 있는 타입에") {
            `when`("v2와 v3를 동시에 게시하면") {
                then("하나만 성공하고 다른 하나는 409 충돌로 거절되며 활성 행은 1건이다") {
                    seedActive("1.0", Instant.now().minusSeconds(SECONDS_PER_HOUR))

                    assertOneWinnerOneConflict(race("2.0", "3.0", UPDATE_TERMS))
                }
            }
        }

        given("행이 하나도 없는 타입에") {
            `when`("두 버전을 동시에 첫 게시하면") {
                then("하나만 성공하고 다른 하나는 409 충돌로 거절되며 활성 행은 1건이다") {
                    assertOneWinnerOneConflict(race("1.0", "1.1", INSERT_TERMS))
                }
            }
        }

        given("행이 하나도 없는 타입에") {
            `when`("두 버전을 차례로 게시하면") {
                then("둘 다 성공하고 먼저 게시한 버전은 INACTIVE, 활성 행은 나중 버전 1건이다") {
                    service.publishTerms(request("1.0"))
                    service.publishTerms(request("2.0"))

                    activeVersions() shouldBe listOf("2.0")
                    jdbc.queryForObject(STATUS_SQL, String::class.java, TYPE.name, "1.0") shouldBe "INACTIVE"
                }
            }
        }

        given("시행일이 미래인 활성 약관이 있을 때") {
            `when`("새 버전을 차례로 게시하면") {
                then("미래 시행 약관도 INACTIVE로 대체되고 활성 행은 새 버전 1건이다") {
                    seedActive("1.0", Instant.now().plus(1, ChronoUnit.DAYS))

                    service.publishTerms(request("2.0"))

                    activeVersions() shouldBe listOf("2.0")
                    jdbc.queryForObject(STATUS_SQL, String::class.java, TYPE.name, "1.0") shouldBe "INACTIVE"
                }
            }
        }
    }

    // Mockito's any() returns null, which a Kotlin non-null parameter rejects; the elvis keeps the matcher.
    private fun anyType(): TermsType = any(TermsType::class.java) ?: TYPE

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private val TYPE = TermsType.TERMS_OF_SERVICE
        private const val WORKERS = 2
        private const val HASH_LENGTH = 64
        private const val PAUSE_SECONDS = 10L
        // First write of each case: superseding the previous row, or inserting when there is none.
        private const val UPDATE_TERMS = "update terms"
        private const val INSERT_TERMS = "insert into terms"
        private const val TIMEOUT_SECONDS = 30L
        private const val SECONDS_PER_HOUR = 3_600L
        private const val SEED_SQL = """
            INSERT INTO terms (uuid, type, version, display_text, required, content_object_key, content_hash, status, effective_at)
            VALUES (?, ?, ?, 'seed', TRUE, ?, REPEAT('a', 64), 'ACTIVE', ?)
        """
        private const val STATUS_SQL = "SELECT status FROM terms WHERE type = ? AND version = ?"

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
            registry.add("spring.jpa.properties.hibernate.session_factory.statement_inspector") { SqlPausePoint::class.java.name }
        }
    }
}
