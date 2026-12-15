package com.dogGetDrunk.meetjyou.support

import com.dogGetDrunk.meetjyou.measurement.MeasurementContextRegistry
import io.mockk.clearAllMocks
import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.UniqueId
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier
import java.sql.Connection
import java.sql.SQLException

/**
 * The dockerTest side of the measurement reset: whenever a different spec class starts in a measurement
 * run (PIT, Kover), puts back the in-memory state of cached Spring contexts (rate-limit counters, caches,
 * the place import guard), the databases that class made in an earlier run, and drops databases nothing
 * holds any more (MeasurementDatabases), and keeps a spec that reads a server-wide counter alone on the
 * shared server (MeasurementServerGate). A regular `dockerTest` run returns at the first statement.
 */
class MeasurementMySqlResetListener : TestExecutionListener {

    private var lastClassName: String? = null
    private var globalStateLock: Connection? = null
    private val serverGate = MeasurementServerGate()

    override fun executionStarted(testIdentifier: TestIdentifier) {
        if (!MeasurementContextRegistry.MEASUREMENT_RUN) return
        val specClass = specClassOf(testIdentifier)
        if (specClass != null && SHARED_SERVER) serverGate.enter(specClass)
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
     * Closes the place database pools of a spec class once it is done (PlaceDbPools) and clears every MockK
     * mock: MockK keeps each mock with its answers and recorded calls until clearAllMocks(), and PIT runs the
     * specs again for every mutant in one JVM, so a spec's mocks (PlaceDb's region list among them) piled up
     * until the minion ran out of heap. No MockK mock outlives its spec here; Spring context mocks are
     * Mockito. In a measurement
     * run also prints the same failure line as the test suite's listener, so the audit reads why a test
     * failed under a mutant, lets go of the global-state lock once its spec class is done, and removes the
     * containers a spec that starts its own server left behind (MeasurementTestContainers).
     */
    override fun executionFinished(testIdentifier: TestIdentifier, testExecutionResult: TestExecutionResult) {
        val specClass = specClassOf(testIdentifier)
        if (specClass != null) {
            PlaceDbPools.closeAll()
            clearAllMocks()
        }
        if (!MeasurementContextRegistry.MEASUREMENT_RUN) return
        if (specClass != null) serverGate.leave()
        if (specClass in GLOBAL_STATE_SPECS) {
            globalStateLock?.close()
            globalStateLock = null
        }
        if (specClass in OWN_CONTAINER_SPECS) {
            val removed = MeasurementTestContainers.removeOwn()
            if (removed > 0) println("$CONTAINER_MARKER $specClass removed=$removed")
        }
        if (!testIdentifier.isTest) return
        if (testExecutionResult.status != TestExecutionResult.Status.FAILED) return
        val cause = testExecutionResult.throwable.map(::describe).orElse("")
        System.err.println("$TEST_FAILED_MARKER ${testIdentifier.uniqueId} :: ${cause.take(FAILURE_MESSAGE_MAX)}")
    }

    // The spec class itself, right under the engine: nested containers can carry the same class source, and
    // ending a spec's resources when one of its contexts finishes would break the tests after it.
    private fun specClassOf(testIdentifier: TestIdentifier): String? {
        if (!testIdentifier.isContainer) return null
        if (UniqueId.parse(testIdentifier.uniqueId).segments.size != SPEC_DEPTH) return null
        return (testIdentifier.source.orElse(null) as? ClassSource)?.className
    }

    // A wrapped driver error says only "Communications link failure"; the innermost cause tells a dead
    // server, a refused connection and a local port shortage apart.
    private fun describe(failure: Throwable): String {
        val first = failure.toString().lineSequence().first()
        val root = generateSequence(failure) { it.cause }.last()
        if (root === failure) return first
        return "$first <- ${root.toString().lineSequence().first()}"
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
        // Worker JVMs share one server only when the measurement script started an external one.
        val SHARED_SERVER = System.getProperty(SharedMySql.EXTERNAL_URL_PROPERTY) != null
        val GLOBAL_STATE_SPECS = setOf(
            "com.dogGetDrunk.meetjyou.post.PostListRowsExaminedDockerTest",
            "com.dogGetDrunk.meetjyou.config.JdbcSessionStateRoundTripDockerTest",
        )
        // Specs that start a container of their own besides the shared server.
        val OWN_CONTAINER_SPECS = setOf("com.dogGetDrunk.meetjyou.loadtestdata.LoadtestSeedDockerTest")
        // Engine segment, then the spec class segment.
        const val SPEC_DEPTH = 2
        const val CONTAINER_MARKER = "MEASUREMENT_TEST_CONTAINERS"
        const val GLOBAL_STATE_LOCK = "meetjyou_measurement_statement_digests"
        const val GLOBAL_STATE_LOCK_SECONDS = 600
        const val ACTIVE_MARKER = "MEASUREMENT_MYSQL_RESET_ACTIVE"
        const val DATABASE_MARKER = "MEASUREMENT_MYSQL_RESET"
        const val FAILURE_MARKER = "MEASUREMENT_MYSQL_RESET_FAILED"
        const val TEST_FAILED_MARKER = "MEASUREMENT_TEST_FAILED"
        const val FAILURE_MESSAGE_MAX = 400
    }
}
