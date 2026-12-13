package com.dogGetDrunk.meetjyou.support

import com.dogGetDrunk.meetjyou.measurement.MeasurementContextRegistry
import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

/**
 * Empties the shared in-memory H2 database, every other in-memory H2 database a cached Spring context
 * uses, and the in-memory state of those contexts (MeasurementContextRegistry), whenever a different
 * test class starts, but only in a measurement run (PIT, Kover) that sets [RESET_URL_PROPERTY]; a
 * regular test run leaves it unset.
 *
 * Most H2 contexts share one database, and only a context start-up recreates its tables. PIT runs
 * the covering tests again for every mutant in the same JVM, so once all contexts are cached the
 * rows a test leaves behind pile up, and a later test that expects a clean database fails whatever
 * the mutant does. That failure would be recorded as a kill.
 *
 * Tables in [SEEDED_TABLES] keep their rows: Hibernate fills them at schema creation (the import files
 * in application-test.yml), and nothing would fill them again after a truncate.
 */
class MeasurementH2ResetListener : TestExecutionListener {

    private val resetUrl: String? = System.getProperty(RESET_URL_PROPERTY)
    private var lastClassName: String? = null
    private var reportedTables = false
    private var reportedState = false
    private val reportedDatabases = mutableSetOf<String>()

    override fun executionStarted(testIdentifier: TestIdentifier) {
        val url = resetUrl ?: return
        val className = newClassName(testIdentifier) ?: return
        if (lastClassName == null) println(ACTIVE_MARKER)
        lastClassName = className
        resetInMemoryState()
        resetDatabase(className, url) { DriverManager.getConnection(url, H2_USER, "") }
        MeasurementContextRegistry.h2DataSources()
            .filterKeys { name -> name != url }
            .forEach { (name, dataSource) -> resetDatabase(className, name) { dataSource.connection } }
    }

    private fun resetInMemoryState() {
        val counts = MeasurementContextRegistry.resetInMemoryState()
        if (!reportedState && counts.contexts > 0) {
            reportedState = true
            println("$STATE_MARKER $counts")
        }
    }

    private fun resetDatabase(className: String, database: String, open: () -> Connection) {
        if (reportedDatabases.add(database)) println("$DATABASE_MARKER $database")
        try {
            open().use { connection -> truncateAllTables(connection) }
        } catch (e: SQLException) {
            // A marker the audit counts: a run with failed resets is not clean.
            System.err.println("$FAILURE_MARKER before $className in $database: ${e.message}")
        }
    }

    /**
     * PIT records a failing test only as a kill and never says why, so a test that fails for every mutant
     * (a failure the mutant did not cause) cannot be told apart from a strong test without this line.
     */
    override fun executionFinished(testIdentifier: TestIdentifier, testExecutionResult: TestExecutionResult) {
        if (!MeasurementContextRegistry.MEASUREMENT_RUN || !testIdentifier.isTest) return
        if (testExecutionResult.status != TestExecutionResult.Status.FAILED) return
        val cause = testExecutionResult.throwable.map { it.toString().lineSequence().first() }.orElse("")
        System.err.println("$TEST_FAILED_MARKER ${testIdentifier.uniqueId} :: ${cause.take(FAILURE_MESSAGE_MAX)}")
    }

    /** The test class [testIdentifier] belongs to, or null when it is not a class or the same class as before. */
    private fun newClassName(testIdentifier: TestIdentifier): String? {
        val source = testIdentifier.source.orElse(null) as? ClassSource
        return source?.className?.takeIf { it != lastClassName }
    }

    private fun truncateAllTables(connection: Connection) {
        val tables = resettableTables(connection)
        if (!reportedTables && tables.isNotEmpty()) {
            reportedTables = true
            println("$TABLES_MARKER ${tables.size}")
        }
        connection.createStatement().use { statement ->
            statement.execute("SET REFERENTIAL_INTEGRITY FALSE")
            try {
                tables.forEach { table -> statement.execute("TRUNCATE TABLE \"$table\" RESTART IDENTITY") }
            } finally {
                statement.execute("SET REFERENTIAL_INTEGRITY TRUE")
            }
        }
    }

    private fun resettableTables(connection: Connection): List<String> {
        val tables = mutableListOf<String>()
        connection.createStatement().use { statement ->
            statement.executeQuery(TABLES_QUERY).use { rows ->
                while (rows.next()) tables.add(rows.getString(1))
            }
        }
        return tables.filter { it.uppercase() !in SEEDED_TABLES }
    }

    companion object {
        const val RESET_URL_PROPERTY = "meetjyou.measurement.h2ResetUrl"
        private const val FAILURE_MARKER = "MEASUREMENT_H2_RESET_FAILED"

        // Printed once per JVM, so a run's log shows the reset was really in effect.
        private const val ACTIVE_MARKER = "MEASUREMENT_H2_RESET_ACTIVE"

        // Printed once per JVM with the table count, so a run's log shows the reset reached the shared tables.
        private const val TABLES_MARKER = "MEASUREMENT_H2_RESET_TABLES"

        // Printed once per launcher with what the in-memory reset cleared (MeasurementContextRegistry).
        private const val STATE_MARKER = "MEASUREMENT_STATE_RESET"

        // Printed once per launcher for every H2 database the reset empties.
        private const val DATABASE_MARKER = "MEASUREMENT_H2_RESET_DATABASE"
        // One line per failed test in a measurement run, with the first line of its failure.
        private const val TEST_FAILED_MARKER = "MEASUREMENT_TEST_FAILED"
        private const val FAILURE_MESSAGE_MAX = 400
        private const val H2_USER = "sa"

        // Filled from the region seed migration at schema creation (hbm2ddl import_files), never by a test.
        private val SEEDED_TABLES = setOf("REGION")
        private const val TABLES_FILTER = "TABLE_SCHEMA = 'PUBLIC' AND TABLE_TYPE = 'BASE TABLE'"
        private const val TABLES_QUERY = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE $TABLES_FILTER"
    }
}
