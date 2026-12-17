package com.dogGetDrunk.meetjyou.support

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.flywaydb.core.Flyway
import java.sql.Connection
import java.util.UUID

private const val MARKER_TABLE = "zz_template_complete"
private const val HISTORY_TABLE = "flyway_schema_history"
private val AUTO_INCREMENT_OPTION = Regex(" AUTO_INCREMENT=\\d+")

/**
 * The migration template must hand out exactly what a full Flyway run makes. Specs that use a copy pass on
 * it today, but a copy that silently lost an index, a generated column or a seed row could still let some
 * of them pass, so the schema and the rows are compared table by table here.
 */
// brick 20261213-test-quality-reaudit AT-004
class SharedMySqlTemplateDockerTest : BehaviorSpec({
    Given("Flyway로 전체 마이그레이션한 DB와 템플릿 복제본이 있으면") {
        val migrated = SharedMySql.newDatabase()
        Flyway.configure().dataSource(migrated.jdbcUrl, migrated.username, migrated.password).load().migrate()
        val copy = SharedMySql.newMigratedDatabase()

        When("테이블마다 정의와 행 수를 비교하면") {
            val expected = migrated.rootConnection().use { snapshot(it) }
            val actual = copy.rootConnection().use { snapshot(it) }

            Then("테이블 목록, 정의, 행 수가 모두 같다") {
                actual.keys shouldBe expected.keys
                actual.keys shouldNotContain MARKER_TABLE
                expected.forEach { (table, shape) -> actual[table] shouldBe shape }
            }
        }
    }

    Given("완료 표시 없이 남은 템플릿이 있으면") {
        val name = "tpl_test_${UUID.randomUUID().toString().take(8)}"
        SharedMySql.createSchema(name)
        SharedMySql.rootConnection(name).use { connection ->
            connection.createStatement().use { it.execute("CREATE TABLE half_built (id INT PRIMARY KEY)") }
        }

        When("그 이름으로 템플릿을 준비하면") {
            MySqlTemplate.ensureTemplate(name)

            Then("지우고 처음부터 다시 만들어 완료 표시와 전체 스키마를 가진다") {
                val tables = SharedMySql.rootConnection(name).use { tableNames(it) }
                tables shouldNotContain "half_built"
                tables shouldContain MARKER_TABLE
                tables shouldContain HISTORY_TABLE
                SharedMySql.rootConnection().use { connection ->
                    connection.createStatement().use { it.execute("DROP DATABASE `$name`") }
                }
            }
        }
    }
})

/** Normalized SHOW CREATE TABLE and row count per table; the AUTO_INCREMENT counter is not schema. */
private fun snapshot(connection: Connection): Map<String, Pair<String, Int>> =
    tableNames(connection).associateWith { table ->
        val ddl = connection.createStatement().use { statement ->
            statement.executeQuery("SHOW CREATE TABLE `$table`").use { rows -> rows.next(); rows.getString(2) }
        }
        val count = connection.createStatement().use { statement ->
            statement.executeQuery("SELECT COUNT(*) FROM `$table`").use { rows -> rows.next(); rows.getInt(1) }
        }
        ddl.replace(AUTO_INCREMENT_OPTION, "") to count
    }

private fun tableNames(connection: Connection): Set<String> =
    connection.createStatement().use { statement ->
        statement.executeQuery("SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()").use { rows ->
            generateSequence { if (rows.next()) rows.getString(1) else null }.toSet()
        }
    }
