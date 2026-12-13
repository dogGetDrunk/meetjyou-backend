package com.dogGetDrunk.meetjyou.support

import com.dogGetDrunk.meetjyou.measurement.MeasurementContextRegistry
import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier
import java.sql.Connection
import java.sql.SQLException

/**
 * The dockerTest side of the measurement reset: whenever a different spec class starts in a measurement
 * run (PIT, Kover), puts back the in-memory state of cached Spring contexts (rate-limit counters, caches,
 * the place import guard), the databases that class made in an earlier run, and drops databases nothing
 * holds any more (MeasurementDatabases). A regular `dockerTest` run returns at the first statement.
 */
class MeasurementMySqlResetListener : TestExecutionListener {

    private var lastClassName: String? = null
    private var globalStateLock: Connection? = null

    override fun executionStarted(testIdentifier: TestIdentifier) {
        if (!MeasurementContextRegistry.MEASUREMENT_RUN) return
        val source = testIdentifier.source.orElse(null) as? ClassSource ?: return
        if (source.className in GLOBAL_STATE_SPECS && globalStateLock == null) globalStateLock = lockGlobalState()
        if (!MeasurementContextRegistry.RESET_ENABLED) return
        val className = source.className.takeIf { it != lastClassName } ?: return
        if (lastClassName == null) println(ACTIVE_MARKER)
        lastClassName = className
        MeasurementContextRegistry.resetInMemoryState()
        try {
            val dropped = MeasurementDatabases.dropUnreachable()
            val reset = MeasurementDatabases.resetOwnedBy(className)
            if (dropped + reset > 0) println("$DATABASE_MARKER $className reset=$reset dropped=$dropped")
        } catch (e: SQLException) {
            // A marker the audit counts: a run with failed resets is not clean.
            System.err.println("$FAILURE_MARKER before $className: ${e.message}")
        }
    }

    /**
     * Prints the same failure line as the test suite's listener, so the audit reads why a test failed under
     * a mutant, and lets go of the global-state lock once its spec class is done.
     */
    override fun executionFinished(testIdentifier: TestIdentifier, testExecutionResult: TestExecutionResult) {
        if (!MeasurementContextRegistry.MEASUREMENT_RUN) return
        val source = testIdentifier.source.orElse(null) as? ClassSource
        if (testIdentifier.isContainer && source?.className in GLOBAL_STATE_SPECS) {
            globalStateLock?.close()
            globalStateLock = null
        }
        if (!testIdentifier.isTest) return
        if (testExecutionResult.status != TestExecutionResult.Status.FAILED) return
        val cause = testExecutionResult.throwable.map { it.toString().lineSequence().first() }.orElse("")
        System.err.println("$TEST_FAILED_MARKER ${testIdentifier.uniqueId} :: ${cause.take(FAILURE_MESSAGE_MAX)}")
    }

    // Measurement workers share one server, and these specs empty the server-wide statement digest table
    // and then read their own schema's rows from it; one emptying it while the other reads loses the
    // other's counts. Holding a server lock for the whole class keeps them apart. The lock goes with the
    // connection, so a worker PIT kills on a timeout releases it too.
    private fun lockGlobalState(): Connection {
        val connection = SharedMySql.rootConnection()
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT GET_LOCK('$GLOBAL_STATE_LOCK', $GLOBAL_STATE_LOCK_SECONDS)").use { it.next() }
        }
        return connection
    }

    private companion object {
        val GLOBAL_STATE_SPECS = setOf(
            "com.dogGetDrunk.meetjyou.post.PostListRowsExaminedDockerTest",
            "com.dogGetDrunk.meetjyou.config.JdbcSessionStateRoundTripDockerTest",
        )
        const val GLOBAL_STATE_LOCK = "meetjyou_measurement_statement_digests"
        const val GLOBAL_STATE_LOCK_SECONDS = 600
        const val ACTIVE_MARKER = "MEASUREMENT_MYSQL_RESET_ACTIVE"
        const val DATABASE_MARKER = "MEASUREMENT_MYSQL_RESET"
        const val FAILURE_MARKER = "MEASUREMENT_MYSQL_RESET_FAILED"
        const val TEST_FAILED_MARKER = "MEASUREMENT_TEST_FAILED"
        const val FAILURE_MESSAGE_MAX = 400
    }
}
