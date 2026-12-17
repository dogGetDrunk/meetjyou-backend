package com.dogGetDrunk.meetjyou.support

import org.flywaydb.core.Flyway
import java.io.File
import java.security.MessageDigest
import java.sql.Connection

/**
 * A database migrated once per server by Flyway, which [SharedMySql.newMigratedDatabase] copies table by
 * table instead of running every migration again.
 *
 * Its name comes from the migration files, so worker JVMs that share one server reuse it, and a changed
 * migration makes a new template. A worker JVM can be killed while it builds the template (PIT stops a
 * worker on timeout), so the template counts as built only once [MARKER_TABLE] exists, which is written
 * after Flyway succeeds; a template without it is dropped and built again.
 */
internal object MySqlTemplate {
    private const val MIGRATION_DIR = "db/migration"
    private const val NAME_PREFIX = "tpl_"
    private const val HASH_LENGTH = 16
    private const val MARKER_TABLE = "zz_template_complete"
    private const val LOCK_TIMEOUT_SECONDS = 600
    private const val HISTORY_TABLE = "flyway_schema_history"
    private const val LATEST_VERSION_SQL = "SELECT version FROM `%s`.`$HISTORY_TABLE` ORDER BY installed_rank DESC LIMIT 1"
    private const val TABLES_SQL =
        "SELECT table_name FROM information_schema.tables WHERE table_schema = ? AND table_type = 'BASE TABLE'"
    private const val COPY_COLUMNS_SQL =
        "SELECT column_name FROM information_schema.columns WHERE table_schema = ? AND table_name = ? " +
            "AND extra NOT LIKE '%GENERATED%' ORDER BY ordinal_position"

    private val name: String by lazy { ensureTemplate(templateName()) }
    private val plan: List<TableCopy> by lazy { loadPlan() }
    private val latestVersion: String? by lazy { SharedMySql.rootConnection().use { latestVersion(it, name) } }

    /** Creates the template's tables in the empty [database] and copies the template's rows into them. */
    fun copyInto(database: MySqlDatabase) {
        SharedMySql.rootConnection(database.name).use { connection ->
            withoutForeignKeyChecks(connection) { statement ->
                plan.forEach { table ->
                    statement.execute(table.createSql)
                    if (table.hasRows) statement.execute(table.insertSql(database.name, name))
                }
            }
        }
    }

    /** Puts [database] back to the template's rows, dropping any table the template does not have. */
    fun restore(database: MySqlDatabase) {
        SharedMySql.rootConnection(database.name).use { connection ->
            val extra = tables(connection, database.name) - plan.map { it.table }.toSet()
            withoutForeignKeyChecks(connection) { statement ->
                extra.forEach { table -> statement.execute("DROP TABLE `$table`") }
                plan.forEach { table ->
                    statement.execute("TRUNCATE TABLE `${table.table}`")
                    if (table.hasRows) statement.execute(table.insertSql(database.name, name))
                }
            }
        }
    }

    enum class MigrationState { LATEST, PARTIAL, NONE }

    /** How far Flyway took [databaseName]: to the template's latest version, to an earlier one, or not at all. */
    fun migrationState(databaseName: String): MigrationState = SharedMySql.rootConnection().use { connection ->
        when {
            HISTORY_TABLE !in tables(connection, databaseName) -> MigrationState.NONE
            latestVersion(connection, databaseName) == latestVersion -> MigrationState.LATEST
            else -> MigrationState.PARTIAL
        }
    }

    /** Empties every table of [database], keeping its schema. */
    fun truncateAll(database: MySqlDatabase) {
        SharedMySql.rootConnection(database.name).use { connection ->
            val tables = tables(connection, database.name)
            withoutForeignKeyChecks(connection) { statement ->
                tables.forEach { table -> statement.execute("TRUNCATE TABLE `$table`") }
            }
        }
    }

    /** Builds [templateName] unless it is complete; internal so a test can hand it a half-built one. */
    internal fun ensureTemplate(templateName: String): String {
        SharedMySql.rootConnection().use { connection ->
            val locked = queryInt(connection, "SELECT GET_LOCK('$templateName', $LOCK_TIMEOUT_SECONDS)")
            check(locked == 1) { "Timed out waiting to build the migration template $templateName" }
            try {
                if (MARKER_TABLE !in tables(connection, templateName)) build(connection, templateName)
            } finally {
                queryInt(connection, "SELECT RELEASE_LOCK('$templateName')")
            }
        }
        return templateName
    }

    private fun build(connection: Connection, templateName: String) {
        connection.createStatement().use { it.execute("DROP DATABASE IF EXISTS `$templateName`") }
        SharedMySql.createSchema(templateName)
        val template = SharedMySql.database(templateName)
        Flyway.configure().dataSource(template.jdbcUrl, template.username, template.password).load().migrate()
        connection.createStatement().use { statement ->
            statement.execute("CREATE TABLE `$templateName`.`$MARKER_TABLE` (built_at TIMESTAMP NOT NULL)")
            statement.execute("INSERT INTO `$templateName`.`$MARKER_TABLE` VALUES (CURRENT_TIMESTAMP)")
        }
    }

    private fun loadPlan(): List<TableCopy> = SharedMySql.rootConnection(name).use { connection ->
        (tables(connection, name) - MARKER_TABLE).sorted().map { table ->
            TableCopy(
                table = table,
                createSql = connection.createStatement().use { statement ->
                    statement.executeQuery("SHOW CREATE TABLE `$table`").use { rows -> rows.next(); rows.getString(2) }
                },
                columns = copyColumns(connection, table),
                hasRows = queryInt(connection, "SELECT EXISTS (SELECT 1 FROM `$table`)") == 1,
            )
        }
    }

    private fun copyColumns(connection: Connection, table: String): List<String> =
        connection.prepareStatement(COPY_COLUMNS_SQL).use { statement ->
            statement.setString(1, name)
            statement.setString(2, table)
            statement.executeQuery().use { rows -> generateSequence { if (rows.next()) rows.getString(1) else null }.toList() }
        }

    private fun tables(connection: Connection, schema: String): Set<String> =
        connection.prepareStatement(TABLES_SQL).use { statement ->
            statement.setString(1, schema)
            statement.executeQuery().use { rows -> generateSequence { if (rows.next()) rows.getString(1) else null }.toSet() }
        }

    private fun latestVersion(connection: Connection, schema: String): String? =
        connection.createStatement().use { statement ->
            statement.executeQuery(LATEST_VERSION_SQL.format(schema)).use { rows -> if (rows.next()) rows.getString(1) else null }
        }

    private fun withoutForeignKeyChecks(connection: Connection, block: (java.sql.Statement) -> Unit) {
        connection.createStatement().use { statement ->
            statement.execute("SET FOREIGN_KEY_CHECKS = 0")
            try {
                block(statement)
            } finally {
                statement.execute("SET FOREIGN_KEY_CHECKS = 1")
            }
        }
    }

    private fun queryInt(connection: Connection, sql: String): Int =
        connection.createStatement().use { statement -> statement.executeQuery(sql).use { rows -> rows.next(); rows.getInt(1) } }

    /** Template name from the migration files' names and contents. */
    private fun templateName(): String {
        val directory = javaClass.classLoader.getResource(MIGRATION_DIR)?.toURI()?.let(::File)
            ?: error("Migration directory $MIGRATION_DIR is not on the classpath")
        val digest = MessageDigest.getInstance("SHA-256")
        directory.listFiles().orEmpty().sortedBy { it.name }.forEach { file ->
            digest.update(file.name.toByteArray())
            digest.update(file.readBytes())
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return "$NAME_PREFIX${hex.take(HASH_LENGTH)}"
    }

    private class TableCopy(val table: String, val createSql: String, val columns: List<String>, val hasRows: Boolean) {
        fun insertSql(target: String, source: String): String {
            val list = columns.joinToString(",") { "`$it`" }
            return "INSERT INTO `$target`.`$table` ($list) SELECT $list FROM `$source`.`$table`"
        }
    }
}
