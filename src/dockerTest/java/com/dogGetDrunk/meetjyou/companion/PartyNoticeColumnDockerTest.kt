package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.support.SharedMySql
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
 * from the entities, so only a Flyway-migrated database shows that `party_plan.notice` (V61) exists and holds
 * a full-length multibyte notice, and that the unmapped `party.notice` (V52) is still there for a
 * rolled-back image until a contract migration drops it.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PartyNoticeColumnDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var partyRepository: PartyRepository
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

        // Korean and a 4-byte emoji (two UTF-16 chars), filled up to the length limit.
        private val FULL_NOTICE = "준비물🎒".repeat(CompanionPlan.NOTICE_MAX_LENGTH).take(CompanionPlan.NOTICE_MAX_LENGTH)
    }

    init {
        extensions(SpringExtension())

        given("Flyway로 만든 스키마") {
            `when`("최대 길이의 다국어 공지를 가진 파티 계획서를 저장하고 새 트랜잭션에서 읽으면") {
                then("같은 공지가 나온다") {
                    val partyUuid: UUID = tx.execute {
                        val now = Instant.now()
                        val party = partyRepository.save(
                            Party(
                                itinStart = now.plus(1, ChronoUnit.DAYS),
                                itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                                destination = "Busan", joined = 1, capacity = 4, name = "Party",
                            ),
                        )
                        val companionPlan = CompanionPlan("Plan", "Busan", CENTER_LAT, CENTER_LNG, party)
                        companionPlan.notice = FULL_NOTICE
                        companionPlanRepository.save(companionPlan)
                        party.uuid
                    } ?: error("seed failed")

                    val stored = tx.execute { companionPlanRepository.findByPartyUuid(partyUuid)?.notice }

                    stored shouldBe FULL_NOTICE
                }
            }
            `when`("옛 공지 칸을 찾으면") {
                then("매핑은 끊겼어도 party.notice 칸은 남아 있다") {
                    val columns = JdbcTemplate(dataSource).queryForList(
                        "SELECT TABLE_NAME FROM information_schema.COLUMNS " +
                            "WHERE TABLE_SCHEMA = DATABASE() AND COLUMN_NAME = 'notice'",
                        String::class.java,
                    ).map { it.lowercase() }

                    columns.sorted() shouldBe listOf("party", "party_plan")
                }
            }
        }
    }
}
