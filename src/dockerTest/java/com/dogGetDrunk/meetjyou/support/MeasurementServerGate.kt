package com.dogGetDrunk.meetjyou.support

import java.sql.Connection
import java.sql.SQLException

/**
 * A read-write lock on the shared measurement server, one per worker JVM, taken whenever a spec class starts.
 *
 * Most specs only read counters of their own connection, so worker JVMs run them side by side. A spec in
 * [EXCLUSIVE_SPECS] reads a server-wide counter (InnoDB page reads), which also counts what the other worker
 * JVMs do at that moment: with four workers its assertion failed in about 78% of runs, mutants that change
 * nothing included, while it passed on a server of its own. Such a spec takes the gate and waits until no
 * other spec runs; every other spec passes the gate before it starts and holds a lock of its own JVM until
 * it ends. The locks go with the connection, so a worker PIT kills on a timeout releases them too.
 */
class MeasurementServerGate {
    private var connection: Connection? = null
    private var holding: String? = null

    /** Takes the gate for [className]; a failure is printed, and the spec runs without it. */
    fun enter(className: String) {
        try {
            val session = connection ?: SharedMySql.rootConnection().also { connection = it }
            if (className in EXCLUSIVE_SPECS) enterExclusive(session) else enterShared(session)
        } catch (e: SQLException) {
            System.err.println("$FAILURE_MARKER enter $className: ${e.message}")
        }
    }

    fun leave() {
        val lock = holding ?: return
        holding = null
        try {
            connection?.let { query(it, "SELECT RELEASE_LOCK('$lock')") }
        } catch (e: SQLException) {
            System.err.println("$FAILURE_MARKER leave: ${e.message}")
        }
    }

    private fun enterShared(session: Connection) {
        acquire(session, GATE, GATE_WAIT_SECONDS)
        try {
            acquire(session, readerLock(), 0)
            holding = readerLock()
        } finally {
            query(session, "SELECT RELEASE_LOCK('$GATE')")
        }
    }

    private fun enterExclusive(session: Connection) {
        acquire(session, GATE, GATE_WAIT_SECONDS)
        holding = GATE
        val deadline = System.currentTimeMillis() + DRAIN_WAIT_MILLIS
        while (query(session, ACTIVE_READERS) > 0) {
            if (System.currentTimeMillis() > deadline) {
                System.err.println("$FAILURE_MARKER readers still running after ${DRAIN_WAIT_MILLIS / MILLIS_PER_SECOND} s")
                return
            }
            Thread.sleep(DRAIN_POLL_MILLIS)
        }
    }

    private fun acquire(session: Connection, lock: String, waitSeconds: Int) {
        if (query(session, "SELECT GET_LOCK('$lock', $waitSeconds)") != 1L) throw SQLException("lock $lock not acquired")
    }

    private fun query(session: Connection, sql: String): Long = session.createStatement().use { statement ->
        statement.executeQuery(sql).use { if (it.next()) it.getLong(1) else 0L }
    }

    private fun readerLock(): String = "$READER_PREFIX${ProcessHandle.current().pid()}"

    private companion object {
        val EXCLUSIVE_SPECS = setOf("com.dogGetDrunk.meetjyou.place.PlaceSearchCostDockerTest")
        const val GATE = "meetjyou_measurement_gate"
        const val READER_PREFIX = "meetjyou_measurement_reader_"
        const val ACTIVE_READERS = """SELECT COUNT(*) FROM performance_schema.metadata_locks
            WHERE OBJECT_TYPE = 'USER LEVEL LOCK' AND OBJECT_NAME LIKE '$READER_PREFIX%' AND LOCK_STATUS = 'GRANTED'"""
        const val GATE_WAIT_SECONDS = 600
        const val DRAIN_WAIT_MILLIS = 600_000L
        const val DRAIN_POLL_MILLIS = 200L
        const val MILLIS_PER_SECOND = 1_000L
        const val FAILURE_MARKER = "MEASUREMENT_SERVER_GATE_FAILED"
    }
}
