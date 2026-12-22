package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.sql.DataSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * The notice column on real MySQL (brick 20261218-notice-requires-plan AT-002). H2 tests build the schema
 * from the entities, so only a Flyway-migrated database shows that `companion_plan.notice` exists and holds
 * a full-length multibyte notice, and that no other table has a notice of its own.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PartyNoticeColumnDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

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
        private const val TRIP_DAYS = 3L
        private const val CENTER_LAT = 35.1
        private const val CENTER_LNG = 129.0

        // Every microsecond digit set: a column that keeps fewer would round it.
        private val NOTICE_TIME = Instant.parse("2026-12-22T03:04:05.123456Z")

        // Korean and a 4-byte emoji (two UTF-16 chars), filled up to the length limit.
        private val FULL_NOTICE = "준비물🎒".repeat(CompanionPlan.NOTICE_MAX_LENGTH).take(CompanionPlan.NOTICE_MAX_LENGTH)
    }

    init {
        extensions(SpringExtension())

        given("Flyway로 만든 스키마") {
            `when`("최대 길이의 다국어 공지를 가진 파티 계획서를 저장하고 새 트랜잭션에서 읽으면") {
                then("같은 공지와 마이크로초까지 같은 수정 시각이 나온다") {
                    val partyUuid: UUID = tx.execute {
                        val now = Instant.now()
                        val host = userRepository.save(User(null, "noticeHost", AuthProvider.KAKAO, "ext-notice-host"))
                        val post = postRepository.save(
                            Post(
                                itinStart = now.plus(1, ChronoUnit.DAYS),
                                itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                                destination = "Busan", joined = 1, capacity = 4, title = "Party",
                            ).also { it.author = host },
                        )
                        val companionPlan = CompanionPlan("Plan", "Busan", CENTER_LAT, CENTER_LNG, post)
                        companionPlan.changeNotice(FULL_NOTICE, NOTICE_TIME)
                        companionPlanRepository.save(companionPlan)
                        post.legacyPartyUuid
                    } ?: error("seed failed")

                    val stored = tx.execute { companionPlanRepository.findByPostLegacyPartyUuid(partyUuid) }

                    stored?.notice shouldBe FULL_NOTICE
                    stored?.noticeUpdatedAt shouldBe NOTICE_TIME
                }
            }
            `when`("공지 칸을 가진 테이블을 찾으면") {
                then("계획서 사본 하나뿐이다") {
                    val columns = JdbcTemplate(dataSource).queryForList(
                        "SELECT TABLE_NAME FROM information_schema.COLUMNS " +
                            "WHERE TABLE_SCHEMA = DATABASE() AND COLUMN_NAME = 'notice'",
                        String::class.java,
                    ).map { it.lowercase() }

                    columns shouldBe listOf("companion_plan")
                }
            }
        }
    }
}
