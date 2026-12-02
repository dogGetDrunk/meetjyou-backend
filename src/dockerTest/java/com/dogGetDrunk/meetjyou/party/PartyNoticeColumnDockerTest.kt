package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * AT-008: the `party.notice` migration on real MySQL. H2 tests build the schema from the entities, so only
 * a Flyway-migrated database shows that the column exists and holds a full-length multibyte notice.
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

        // Korean and a 4-byte emoji (two UTF-16 chars), filled up to the length limit.
        private val FULL_NOTICE = "준비물🎒".repeat(Party.NOTICE_MAX_LENGTH).take(Party.NOTICE_MAX_LENGTH)
    }

    init {
        extensions(SpringExtension())

        given("Flyway로 만든 스키마") {
            `when`("최대 길이의 다국어 공지를 가진 파티를 저장하고 새 트랜잭션에서 읽으면") {
                then("같은 공지가 나온다") {
                    val partyUuid: UUID = tx.execute {
                        val now = Instant.now()
                        val party = Party(
                            itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                            destination = "Busan", joined = 1, capacity = 4, name = "Party",
                        )
                        party.notice = FULL_NOTICE
                        partyRepository.save(party).uuid
                    } ?: error("seed failed")

                    val stored = tx.execute { partyRepository.findByUuid(partyUuid)?.notice }

                    stored shouldBe FULL_NOTICE
                }
            }
        }
    }
}
