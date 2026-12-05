package com.dogGetDrunk.meetjyou.post.view

import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/**
 * AT-006: one cleanup run drains every view log older than the cutoff, however many batches that
 * takes, and each batch commits on its own. MySQL: the native DELETE ... LIMIT and its affected-row
 * count are what production runs.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PostViewLogCleanupDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var postViewLogRepository: PostViewLogRepository
    @Autowired private lateinit var postViewCountRepository: PostViewCountRepository

    // Only the log table matters here, so FK checks are off on this one seeding connection instead
    // of creating thousands of users; the application's pooled connections are untouched.
    // This raw connection may convert timestamps with another time zone than the application's
    // (up to 14 hours apart), so old and fresh rows sit days away from the 10-minute cutoff.
    private fun seedLogs(oldRows: Int) {
        val old = Timestamp.from(Instant.now().minus(2, ChronoUnit.DAYS))
        mysql.rootConnection().use { connection ->
            connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 0") }
            connection.prepareStatement(INSERT_LOG).use { statement ->
                (1..oldRows).forEach { userId ->
                    statement.setLong(1, userId.toLong())
                    statement.setTimestamp(2, old)
                    statement.addBatch()
                }
                statement.setLong(1, FRESH_USER_ID)
                statement.setTimestamp(2, Timestamp.from(Instant.now().plus(1, ChronoUnit.DAYS)))
                statement.addBatch()
                statement.executeBatch()
            }
        }
    }

    private fun remainingUserIds(): List<Long> = mysql.rootConnection().use { connection ->
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT user_id FROM post_view_logs").use { rows ->
                generateSequence { if (rows.next()) rows.getLong(1) else null }.toList()
            }
        }
    }

    init {
        extensions(SpringExtension())

        given("AT-006 10분 지난 조회 기록이 한 배치(1,000행)보다 많이 쌓였을 때") {
            `when`("정리를 한 번 실행하면") {
                then("오래된 기록은 모두 지워지고 최근 기록만 남는다") {
                    seedLogs(OLD_ROWS)

                    PostViewService(postViewCountRepository, postViewLogRepository).cleanupOldViewLogs()

                    remainingUserIds() shouldBe listOf(FRESH_USER_ID)
                }
            }
        }

        given("AT-006 정리 배치의 트랜잭션 경계") {
            `when`("정리 메서드와 배치 삭제 쿼리의 트랜잭션 표시를 보면") {
                then("정리 메서드는 트랜잭션이 없고 배치 삭제마다 자기 트랜잭션으로 커밋한다") {
                    PostViewService::class.java.getMethod("cleanupOldViewLogs")
                        .getAnnotation(Transactional::class.java).shouldBeNull()
                    PostViewLogRepository::class.java
                        .getMethod("deleteOldLogs", Instant::class.java, Int::class.javaPrimitiveType)
                        .getAnnotation(Transactional::class.java).shouldNotBeNull()
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newDatabase()

        @JvmStatic
        @DynamicPropertySource
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
        }

        private const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"
        private const val OLD_ROWS = 2_500
        private const val FRESH_USER_ID = 1_000_000L
        private const val INSERT_LOG = "INSERT INTO post_view_logs (user_id, post_id, viewed_at) VALUES (?, 1, ?)"
    }
}
