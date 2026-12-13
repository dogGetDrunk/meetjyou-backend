package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.MeetjyouApplication
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import kotlin.time.measureTimedValue

/**
 * The numbered load-test accounts write generated nicknames into `nickname VARCHAR(10) UNIQUE`, a
 * limit that exists only in the Flyway schema (H2 builds its schema from the entity), so creating
 * the full cap of accounts is checked on MySQL. Counts are taken inside the load-test namespace,
 * not over the whole table, so rows a migration seeds never matter.
 */
// The application class is named because other specs in this package declare their own nested
// @SpringBootConfiguration; bean overriding because component scan also picks those up.
@SpringBootTest(
    classes = [MeetjyouApplication::class],
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
        "load-test-token.enabled=true",
        "load-test-token.secret=batch-docker-test-secret-0123456789",
    ],
)
@ActiveProfiles("test")
@MockBean(FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class)
class LoadTestTokenBatchDockerTest : BehaviorSpec() {
    @Autowired private lateinit var service: LoadTestTokenService
    @Autowired private lateinit var jdbc: JdbcTemplate

    private val log = LoggerFactory.getLogger(LoadTestTokenBatchDockerTest::class.java)

    private fun count(sql: String): Int = jdbc.queryForObject(sql, Int::class.java) ?: 0

    private fun nicknames(): List<String> = jdbc.queryForList(NICKNAMES_SQL, String::class.java)

    init {
        extensions(SpringExtension())

        given("빈 MySQL에서 상한 개수로 묶음 발급하면") {
            then("닉네임 10자 고유 제약 안에서 계정 2,000개가 생기고, 다시 발급해도 늘지 않는다") {
                val (first, elapsed) = measureTimedValue { service.issueBatch(SECRET, MAX_BATCH_ACCOUNTS) }
                log.info("Created {} load-test accounts on MySQL in {}", MAX_BATCH_ACCOUNTS, elapsed)

                first.accounts.size shouldBe MAX_BATCH_ACCOUNTS
                nicknames() shouldContainExactly (1..MAX_BATCH_ACCOUNTS).map { "lt-%07d".format(it) }
                count(SOCIAL_COUNT_SQL) shouldBe MAX_BATCH_ACCOUNTS
                count(PREFERENCE_COUNT_SQL) shouldBe MAX_BATCH_ACCOUNTS * REQUIRED_PREFERENCE_TYPES

                val again = service.issueBatch(SECRET, MAX_BATCH_ACCOUNTS)

                again.accounts.map { it.userUuid } shouldContainExactly first.accounts.map { it.userUuid }
                nicknames().size shouldBe MAX_BATCH_ACCOUNTS
                count(SOCIAL_COUNT_SQL) shouldBe MAX_BATCH_ACCOUNTS
                count(PREFERENCE_COUNT_SQL) shouldBe MAX_BATCH_ACCOUNTS * REQUIRED_PREFERENCE_TYPES
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val SECRET = "batch-docker-test-secret-0123456789"
        private const val REQUIRED_PREFERENCE_TYPES = 3
        private const val NICKNAMES_SQL = "SELECT nickname FROM user WHERE nickname LIKE 'lt-%' ORDER BY nickname"
        private const val SOCIAL_COUNT_SQL =
            "SELECT COUNT(*) FROM user_social_account WHERE provider = 'KAKAO' AND external_id LIKE 'loadtest-0%'"
        private const val PREFERENCE_COUNT_SQL = """
            SELECT COUNT(*) FROM user_preference up JOIN user u ON u.id = up.user_id WHERE u.nickname LIKE 'lt-%'
        """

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
        }
    }
}
