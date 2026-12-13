package com.dogGetDrunk.meetjyou.support

import com.dogGetDrunk.meetjyou.measurement.MeasurementContextRegistry
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/**
 * In a measurement run with the reset on, remembers which spec class's static fields hold a database so
 * it can be put back before that class runs again, and drops databases nothing holds any more.
 *
 * PIT runs a spec class again for every mutant in the same JVM. A database a companion object holds
 * survives between those runs and keeps what the last run wrote, so a later run can fail whatever the
 * mutant does (a recorded kill). A database a spec instance makes is fresh every run but was never
 * dropped, so a long run filled the server's disk. A regular test run tracks nothing.
 */
internal object MeasurementDatabases {
    private const val SPEC_SUFFIX = "DockerTest"
    private const val STATIC_INITIALIZER = "<clinit>"
    private val queue = ReferenceQueue<MySqlDatabase>()
    private val tracked = ConcurrentHashMap<String, Tracked>()
    private val walker = StackWalker.getInstance()

    fun track(database: MySqlDatabase) {
        if (!MeasurementContextRegistry.RESET_ENABLED) return
        tracked[database.name] = Tracked(database, queue, ownerClass())
    }

    /** Drops the databases whose handle was garbage collected; returns how many. */
    fun dropUnreachable(): Int {
        var dropped = 0
        while (true) {
            val reference = queue.poll() as? Tracked ?: break
            tracked.remove(reference.name)
            SharedMySql.rootConnection().use { connection ->
                connection.createStatement().use { it.execute("DROP DATABASE IF EXISTS `${reference.name}`") }
            }
            dropped++
        }
        return dropped
    }

    /** Puts back every live database [className]'s static fields hold; returns how many. */
    fun resetOwnedBy(className: String): Int {
        val owned = tracked.values.filter { it.owner == className }.mapNotNull { it.get() }
        owned.forEach(::reset)
        return owned.size
    }

    // A copy of the template, or a database Spring's Flyway migrated in full, goes back to the template's
    // rows. One the spec migrated only up to some version has to start empty again, or its next run finds
    // the schema and Flyway history already there. One without Flyway history got its schema from
    // Hibernate in a cached context, so only its rows go.
    private fun reset(database: MySqlDatabase) {
        when (MySqlTemplate.migrationState(database.name)) {
            MySqlTemplate.MigrationState.LATEST -> MySqlTemplate.restore(database)
            MySqlTemplate.MigrationState.PARTIAL -> recreate(database.name)
            MySqlTemplate.MigrationState.NONE -> MySqlTemplate.truncateAll(database)
        }
    }

    private fun recreate(name: String) {
        SharedMySql.rootConnection().use { connection ->
            connection.createStatement().use { it.execute("DROP DATABASE `$name`") }
        }
        SharedMySql.createSchema(name)
    }

    /**
     * The spec class whose static initializer (a companion object's fields) is making the database, or null.
     * Only those databases outlive a run: one made by a spec instance is new in every run.
     */
    private fun ownerClass(): String? = walker.walk { frames ->
        frames.filter { it.methodName == STATIC_INITIALIZER }
            .map { it.className.substringBefore('$') }
            .filter { it.endsWith(SPEC_SUFFIX) }
            .findFirst()
            .orElse(null)
    }

    private class Tracked(
        database: MySqlDatabase,
        queue: ReferenceQueue<MySqlDatabase>,
        val owner: String?,
    ) : WeakReference<MySqlDatabase>(database, queue) {
        val name: String = database.name
    }
}
