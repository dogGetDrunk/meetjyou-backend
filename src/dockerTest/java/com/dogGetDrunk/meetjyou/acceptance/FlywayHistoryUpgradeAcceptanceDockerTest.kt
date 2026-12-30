package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.support.MySqlDatabase
import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.flywaydb.core.Flyway
import java.sql.DriverManager

class FlywayHistoryUpgradeAcceptanceDockerTest : BehaviorSpec({

    given("AC3 and AC13 MySQL database migrated with Flyway 10.20.1 history checksums") {
        `when`("the upgraded Flyway validates and migrates it") {
            then(
                "every TSV row matches one history row, validated with 0 migrations and unchanged history",
            ) {
                val db = SharedMySql.newMigratedDatabase()
                val legacyRows = loadLegacyHistoryFixture()
                applyLegacyChecksums(db, legacyRows)
                val beforeHistory = readHistorySnapshot(db)
                val flyway = appConfiguredFlyway(db)

                val validation = flyway.validateWithResult()
                validation.validationSuccessful shouldBe true
                validation.invalidMigrations.shouldBeEmpty()

                val migration = flyway.migrate()
                migration.success shouldBe true
                migration.migrationsExecuted shouldBe 0
                migration.migrations.shouldBeEmpty()
                readHistorySnapshot(db) shouldBe beforeHistory
            }
        }

        `when`("one checksum in flyway_schema_history differs from the frozen Flyway 10.20.1 checksum") {
            then("validation rejects the mismatch instead of passing vacuously") {
                val db = SharedMySql.newMigratedDatabase()
                val legacyRows = loadLegacyHistoryFixture()
                applyLegacyChecksums(db, legacyRows)
                val target = legacyRows.first()
                updateChecksum(db, target.version, target.checksum + 1)

                val validation = appConfiguredFlyway(db).validateWithResult()
                validation.validationSuccessful shouldBe false
                validation.invalidMigrations.shouldNotBeEmpty()
            }
        }
    }
})

private const val FIXTURE_RESOURCE = "/flyway/history-flyway-10.20.1.tsv"
private const val EXPECTED_FIXTURE_ROWS = 64
private const val EXPECTED_COLUMNS = 4
private const val TAB = '\t'
private const val MIGRATION_LOCATION = "classpath:db/migration"
private const val BASELINE_VERSION = "1"
private const val SELECT_HISTORY_SQL =
    "SELECT installed_rank, version, description, script, checksum, success " +
        "FROM flyway_schema_history ORDER BY installed_rank"
private const val UPDATE_CHECKSUM_SQL = "UPDATE flyway_schema_history SET checksum = ? WHERE version = ?"

private data class LegacyHistoryRow(
    val version: String,
    val description: String,
    val script: String,
    val checksum: Int,
)

private data class HistorySnapshotRow(
    val installedRank: Int,
    val version: String?,
    val description: String,
    val script: String,
    val checksum: Int?,
    val success: Boolean,
)

private fun loadLegacyHistoryFixture(): List<LegacyHistoryRow> {
    val stream = FlywayHistoryUpgradeAcceptanceDockerTest::class.java.getResourceAsStream(FIXTURE_RESOURCE)
        .shouldNotBeNull()
    val rows = stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
        lines.filter { it.isNotBlank() }.map { parseFixtureRow(it) }.toList()
    }
    rows.shouldHaveSize(EXPECTED_FIXTURE_ROWS)
    rows.map { it.version }.toSet().shouldHaveSize(EXPECTED_FIXTURE_ROWS)
    return rows
}

private fun parseFixtureRow(line: String): LegacyHistoryRow {
    val parts = line.split(TAB)
    parts.shouldHaveSize(EXPECTED_COLUMNS)
    return LegacyHistoryRow(
        version = parts[0],
        description = parts[1],
        script = parts[2],
        checksum = parts[3].toInt(),
    )
}

private fun applyLegacyChecksums(db: MySqlDatabase, legacyRows: List<LegacyHistoryRow>) {
    val currentByVersion = readHistorySnapshot(db).filter { it.version != null }.groupBy { it.version }
    legacyRows.forEach { legacy ->
        val matches = currentByVersion[legacy.version].orEmpty()
        matches.shouldHaveSize(1)
        val match = matches.single()
        match.description shouldBe legacy.description
        match.script shouldBe legacy.script
        match.success shouldBe true
        updateChecksum(db, legacy.version, legacy.checksum)
    }
}

private fun updateChecksum(db: MySqlDatabase, version: String, checksum: Int) {
    DriverManager.getConnection(db.jdbcUrl, db.username, db.password).use { connection ->
        connection.prepareStatement(UPDATE_CHECKSUM_SQL).use { statement ->
            statement.setInt(1, checksum)
            statement.setString(2, version)
            statement.executeUpdate() shouldBe 1
        }
    }
}

private fun readHistorySnapshot(db: MySqlDatabase): List<HistorySnapshotRow> =
    DriverManager.getConnection(db.jdbcUrl, db.username, db.password).use { connection ->
        connection.createStatement().use { statement ->
            statement.executeQuery(SELECT_HISTORY_SQL).use { rs ->
                generateSequence {
                    if (!rs.next()) return@generateSequence null
                    val checksumValue = rs.getInt("checksum")
                    val checksum = if (rs.wasNull()) null else checksumValue
                    HistorySnapshotRow(
                        installedRank = rs.getInt("installed_rank"),
                        version = rs.getString("version"),
                        description = rs.getString("description"),
                        script = rs.getString("script"),
                        checksum = checksum,
                        success = rs.getBoolean("success"),
                    )
                }.toList()
            }
        }
    }

private fun appConfiguredFlyway(db: MySqlDatabase): Flyway =
    Flyway.configure()
        .dataSource(db.jdbcUrl, db.username, db.password)
        .locations(MIGRATION_LOCATION)
        .baselineOnMigrate(true)
        .baselineVersion(BASELINE_VERSION)
        .load()
