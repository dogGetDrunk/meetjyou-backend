package com.dogGetDrunk.meetjyou.schema

import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import jakarta.persistence.EntityManagerFactory
import org.hibernate.engine.spi.SessionFactoryImplementor
import org.hibernate.metamodel.mapping.SelectableMapping
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.util.UUID

/**
 * H2 tests build their schema from the entity mapping, where a string column without a length becomes
 * VARCHAR(255). Wider than MySQL (Flyway), the tests accept a value production rejects; narrower, H2 rejects
 * a valid value and an after-commit insert can drop it without a failing test (outbox data_json, #347).
 * Enum and UUID columns are left out: the code fixes their values, so none can be too long.
 */
@SpringBootTest(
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
    SimpMessagingTemplate::class,
)
class EntityColumnWidthDockerTest : BehaviorSpec() {
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory
    @Autowired private lateinit var jdbc: JdbcTemplate

    init {
        extensions(SpringExtension())

        given("Flyway가 만든 MySQL 스키마와 엔티티 매핑을 비교하면") {
            then("길이가 정해진 문자열 칼럼의 폭이 MySQL과 같다") {
                val mapped = mappedColumns()
                val widths = mySqlWidths()
                mapped.shouldNotBeEmpty()
                widths.shouldNotBeEmpty()

                val mismatches = ColumnWidths.mismatches(
                    mapped = mapped,
                    mySqlBounded = widths.filterNot { it.unbounded }.associate { it.key to it.width },
                    mySqlUnbounded = widths.filter { it.unbounded }.map { it.key }.toSet(),
                )
                withClue(mismatches.joinToString("\n")) { mismatches.shouldBeEmpty() }
            }
        }
    }

    private data class MySqlWidth(val key: String, val width: Long, val unbounded: Boolean)

    private fun mappedColumns(): List<ColumnWidth> {
        val columns = mutableListOf<ColumnWidth>()
        val metamodel = entityManagerFactory.unwrap(SessionFactoryImplementor::class.java).mappingMetamodel
        metamodel.forEachEntityDescriptor { entity ->
            entity.forEachAttributeMapping { attribute ->
                attribute.forEachSelectable { _, column ->
                    if (!column.isFormula && !hasFixedValues(column)) {
                        columns += ColumnWidth(keyOf(column.containingTableExpression, column.selectionExpression), widthOf(column))
                    }
                }
            }
        }
        return columns
    }

    private fun hasFixedValues(column: SelectableMapping): Boolean {
        val type = column.jdbcMapping.mappedJavaType.javaTypeClass
        return type.isEnum || type == UUID::class.java
    }

    // A columnDefinition is copied into the H2 DDL as written: VARCHAR(n) has that width, TEXT has no limit.
    private fun widthOf(column: SelectableMapping): Long {
        val definition = column.columnDefinition ?: return column.length ?: HIBERNATE_DEFAULT_LENGTH
        return CHAR_WIDTH.find(definition)?.groupValues?.get(1)?.toLong() ?: Long.MAX_VALUE
    }

    private fun mySqlWidths(): List<MySqlWidth> =
        jdbc.query(MYSQL_STRING_COLUMNS_SQL) { rs, _ ->
            MySqlWidth(
                key = keyOf(rs.getString(1), rs.getString(2)),
                width = rs.getLong(4),
                unbounded = rs.getString(3).lowercase() in UNBOUNDED_TYPES,
            )
        }

    private fun keyOf(table: String, column: String): String =
        "${table.trim('`').lowercase()}.${column.trim('`').lowercase()}"

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()

        private const val HIBERNATE_DEFAULT_LENGTH = 255L
        private val CHAR_WIDTH = Regex("""CHAR\((\d+)\)""", RegexOption.IGNORE_CASE)
        private val UNBOUNDED_TYPES = setOf("text", "mediumtext", "longtext", "json")
        private const val MYSQL_STRING_COLUMNS_SQL =
            """SELECT table_name, column_name, data_type, character_maximum_length
               FROM information_schema.columns
               WHERE table_schema = DATABASE()
                 AND data_type IN ('char', 'varchar', 'tinytext', 'text', 'mediumtext', 'longtext', 'json')"""

        // The app's pool keeps 50 idle connections per cached context; this check needs one.
        private const val POOL_SIZE = 2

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
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.datasource.hikari.minimum-idle") { POOL_SIZE }
        }
    }
}
