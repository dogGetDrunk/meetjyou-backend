package com.dogGetDrunk.meetjyou.support

import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

/**
 * Empties the shared in-memory H2 database, and the in-memory state of the cached Spring contexts
 * (MeasurementContextRegistry), whenever a different test class starts, but only in a
 * measurement run (PIT, Kover) that sets [RESET_URL_PROPERTY]; a regular test run leaves it unset.
 *
 * Every H2 context shares one database, and only a context start-up recreates its tables. PIT runs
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

    override fun executionStarted(testIdentifier: TestIdentifier) {
        val url = resetUrl ?: return
        val className = newClassName(testIdentifier) ?: return
        if (lastClassName == null) println(ACTIVE_MARKER)
        lastClassName = className
        val counts = MeasurementContextRegistry.resetInMemoryState()
        if (!reportedState && counts.contexts > 0) {
            reportedState = true
            println("$STATE_MARKER $counts")
        }
        try {
            DriverManager.getConnection(url, H2_USER, "").use { connection -> truncateAllTables(connection) }
        } catch (e: SQLException) {
            // A marker the audit counts: a run with failed resets is not clean.
            System.err.println("$FAILURE_MARKER before $className: ${e.message}")
        }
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
        private const val H2_USER = "sa"

        // Filled from the region seed migration at schema creation (hbm2ddl import_files), never by a test.
        private val SEEDED_TABLES = setOf("REGION")
        private const val TABLES_FILTER = "TABLE_SCHEMA = 'PUBLIC' AND TABLE_TYPE = 'BASE TABLE'"
        private const val TABLES_QUERY = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE $TABLES_FILTER"
    }
}
