package com.dogGetDrunk.meetjyou.support

import java.sql.Connection
import java.sql.DriverManager
import java.util.concurrent.atomic.AtomicInteger
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.utility.DockerImageName

/**
 * One MySQL container per test JVM, started on first use. Each spec takes its own empty database
 * from [newDatabase] instead of starting a container, so MySQL boots once per run. The container
 * is never stopped here: Ryuk removes it when the JVM exits.
 *
 * A measurement run (PIT) passes the address of a server the run script started instead, through
 * [EXTERNAL_URL_PROPERTY] and its user and password: PIT restarts a worker JVM after every timeout,
 * and a container per worker JVM meant a new container and Ryuk on every restart.
 */
object SharedMySql {
    private const val IMAGE = "mysql:8.0.41"
    // Cached Spring contexts keep their pools open for the whole run, which outgrows the default 151.
    private const val MAX_CONNECTIONS = 500
    // performance_schema keeps 1,024 bytes of each statement's digest text by default, which cuts an
    // entity fetch with many columns before its FROM clause; specs that pick digests by table need it whole.
    private const val MAX_DIGEST_LENGTH = 4096
    private const val DATABASE_PREFIX = "spec_"
    private const val ROOT_USER = "root"
    const val EXTERNAL_URL_PROPERTY = "meetjyou.measurement.mysql.url"
    private const val EXTERNAL_USER_PROPERTY = "meetjyou.measurement.mysql.user"
    private const val EXTERNAL_PASSWORD_PROPERTY = "meetjyou.measurement.mysql.password"

    private val sequence = AtomicInteger()

    // Several worker JVMs share an external server, so database names carry this JVM's process id.
    private val namePrefix: String by lazy {
        if (System.getProperty(EXTERNAL_URL_PROPERTY) == null) DATABASE_PREFIX else "${DATABASE_PREFIX}${ProcessHandle.current().pid()}_"
    }

    private val server: Server by lazy { externalServer() ?: containerServer() }

    /** An empty database; the caller migrates it (or uses [newMigratedDatabase] for the full schema). */
    fun newDatabase(): MySqlDatabase = createDatabase("$namePrefix${sequence.incrementAndGet()}")

    /**
     * A database holding exactly what a full Flyway migration leaves (schema, seed rows, history), copied
     * from a template migrated once per server. A copy takes about 0.7 s against 3.5 s or more for the
     * 55 migrations, which specs that build a database per test would otherwise pay every time.
     */
    fun newMigratedDatabase(): MySqlDatabase {
        val database = createDatabase("$namePrefix${sequence.incrementAndGet()}")
        MySqlTemplate.copyInto(database)
        return database
    }

    internal fun rootConnection(database: String = ""): Connection =
        DriverManager.getConnection(jdbcUrlOf(database), server.rootUser, server.rootPassword)

    internal fun database(name: String): MySqlDatabase =
        MySqlDatabase(name, jdbcUrlOf(name), server.user, server.password)

    /** Creates [name] and grants the app user on it; also used to put an emptied database back. */
    internal fun createSchema(name: String) {
        rootConnection().use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("CREATE DATABASE `$name`")
                if (server.user != server.rootUser) {
                    statement.execute("GRANT ALL PRIVILEGES ON `$name`.* TO '${server.user}'@'%'")
                }
            }
        }
    }

    private fun createDatabase(name: String): MySqlDatabase {
        createSchema(name)
        val database = database(name)
        MeasurementDatabases.track(database)
        return database
    }

    // Keeps the driver parameters of the server's own URL (useSSL, allowPublicKeyRetrieval).
    private fun jdbcUrlOf(database: String): String {
        val parameters = server.url.substringAfter('?', "")
        val base = "${server.url.substringBefore('?').substringBeforeLast('/')}/$database"
        return if (parameters.isEmpty()) base else "$base?$parameters"
    }

    private fun externalServer(): Server? {
        val url = System.getProperty(EXTERNAL_URL_PROPERTY) ?: return null
        val user = System.getProperty(EXTERNAL_USER_PROPERTY) ?: ROOT_USER
        val password = System.getProperty(EXTERNAL_PASSWORD_PROPERTY) ?: ""
        return Server(url, user, password, user, password)
    }

    private fun containerServer(): Server {
        val mysql = MySQLContainer(DockerImageName.parse(IMAGE))
        mysql.withCommand(
            "--max_connections=$MAX_CONNECTIONS",
            "--max_digest_length=$MAX_DIGEST_LENGTH",
            "--performance_schema_max_digest_length=$MAX_DIGEST_LENGTH",
        )
        mysql.start()
        // Testcontainers gives root the same password as the app user.
        return Server(mysql.jdbcUrl, mysql.username, mysql.password, ROOT_USER, mysql.password)
    }

    private class Server(
        val url: String,
        val user: String,
        val password: String,
        val rootUser: String,
        val rootPassword: String,
    )
}

/** Connection details of one database on the shared server. */
class MySqlDatabase internal constructor(
    val name: String,
    val jdbcUrl: String,
    val username: String,
    val password: String,
) {
    /** Root connection for server-wide views (performance_schema, SHOW ENGINE) the app user can't read. */
    fun rootConnection(): Connection = SharedMySql.rootConnection(name)

    /**
     * Lock waits whose requested lock is on a table of this database. data_lock_waits is
     * server-wide, so without the join a wait in another spec's database would count here.
     */
    fun countLockWaits(): Int = countWaits(COUNT_LOCK_WAITS, name)

    /** Lock waits whose requested lock is on [table] of this database: pins which row a session waits for. */
    fun countLockWaitsOn(table: String): Int = countWaits(COUNT_LOCK_WAITS_ON_TABLE, name, table)

    private fun countWaits(sql: String, vararg parameters: String): Int =
        rootConnection().use { connection ->
            connection.prepareStatement(sql).use { statement ->
                parameters.forEachIndexed { index, value -> statement.setString(index + 1, value) }
                statement.executeQuery().use { rs ->
                    rs.next()
                    rs.getInt(1)
                }
            }
        }

    private companion object {
        val COUNT_LOCK_WAITS = """
            SELECT COUNT(*)
            FROM performance_schema.data_lock_waits w
            JOIN performance_schema.data_locks l
              ON l.ENGINE = w.ENGINE AND l.ENGINE_LOCK_ID = w.REQUESTING_ENGINE_LOCK_ID
            WHERE l.OBJECT_SCHEMA = ?
        """.trimIndent()
        val COUNT_LOCK_WAITS_ON_TABLE = "$COUNT_LOCK_WAITS AND l.OBJECT_NAME = ?"
    }
}
