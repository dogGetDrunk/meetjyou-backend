package com.dogGetDrunk.meetjyou.loadtestdata

import java.sql.Connection
import java.sql.PreparedStatement

private const val NAME_MARKER = "-- name:"
private const val COMMENT_MARKER = "--"
private const val LIST_PLACEHOLDER = "(:list)"
private const val RESOURCE_DIR = "loadtestdata"
private val SQL_FILES = listOf("closure.sql", "cleanup.sql", "seed.sql", "guard.sql", "report.sql")

/**
 * Named SQL statements read from the resource files, so the SQL an operator approves before a
 * production run can be read as it will be sent. A statement starts at a "-- name: <name>" line and
 * runs to the next one; other comment lines are dropped.
 */
class SqlCatalog private constructor(private val statements: Map<String, String>) {
    operator fun get(name: String): String =
        statements[name] ?: throw IllegalArgumentException("Unknown SQL statement: $name")

    /** A template statement with each "{key}" replaced by its value: table names, columns, predicates. */
    fun fill(name: String, values: Map<String, String>): String =
        values.entries.fold(get(name)) { sql, (key, value) -> sql.replace("{$key}", value) }

    companion object {
        fun load(): SqlCatalog = SqlCatalog(SQL_FILES.flatMap { parse(read(it)) }.toMap())

        private fun read(file: String): String {
            val stream = SqlCatalog::class.java.classLoader.getResourceAsStream("$RESOURCE_DIR/$file")
                ?: error("Missing SQL resource: $file")
            return stream.bufferedReader().use { it.readText() }
        }

        private fun parse(text: String): List<Pair<String, String>> {
            val parsed = mutableListOf<Pair<String, String>>()
            var name: String? = null
            val body = StringBuilder()
            for (line in text.lines()) {
                if (line.startsWith(NAME_MARKER)) {
                    name?.let { parsed += it to body.toString().trim() }
                    name = line.removePrefix(NAME_MARKER).trim()
                    body.clear()
                } else if (!line.trimStart().startsWith(COMMENT_MARKER)) {
                    body.appendLine(line)
                }
            }
            name?.let { parsed += it to body.toString().trim() }
            return parsed
        }
    }
}

/** Replaces "(:list)" with one placeholder per value. */
fun expandList(sql: String, size: Int): String {
    require(size > 0) { "An IN list needs at least one value" }
    return sql.replace(LIST_PLACEHOLDER, List(size) { "?" }.joinToString(prefix = "(", postfix = ")"))
}

fun Connection.update(sql: String, params: List<Any?> = emptyList()): Int =
    prepareStatement(sql).use { statement ->
        statement.bind(params)
        statement.executeUpdate()
    }

fun Connection.queryLong(sql: String, params: List<Any?> = emptyList()): Long =
    queryRows(sql, params).single().single().toLong()

fun Connection.queryLongs(sql: String, params: List<Any?> = emptyList()): List<Long> =
    queryRows(sql, params).map { it.single().toLong() }

fun Connection.queryStrings(sql: String, params: List<Any?> = emptyList()): List<String> =
    queryRows(sql, params).map { it.single() }

/** Every column read as a string; a SQL NULL becomes "NULL". */
fun Connection.queryRows(sql: String, params: List<Any?> = emptyList()): List<List<String>> =
    prepareStatement(sql).use { statement ->
        statement.bind(params)
        statement.executeQuery().use { rs ->
            val columns = rs.metaData.columnCount
            val rows = mutableListOf<List<String>>()
            while (rs.next()) {
                rows += (1..columns).map { rs.getString(it) ?: "NULL" }
            }
            rows
        }
    }

/** Sends every row in one batch; with rewriteBatchedStatements the driver folds it into multi-row inserts. */
fun Connection.batchInsert(sql: String, rows: List<List<Any?>>): Int {
    if (rows.isEmpty()) return 0
    prepareStatement(sql).use { statement ->
        for (row in rows) {
            statement.bind(row)
            statement.addBatch()
        }
        statement.executeBatch()
    }
    return rows.size
}

/** Runs [block] in one transaction: committed when it returns, rolled back when it throws. */
fun <T> Connection.inTransaction(block: () -> T): T {
    autoCommit = false
    var committed = false
    try {
        val result = block()
        commit()
        committed = true
        return result
    } finally {
        if (!committed) rollback()
        autoCommit = true
    }
}

private fun PreparedStatement.bind(params: List<Any?>) {
    params.forEachIndexed { index, value -> setObject(index + 1, value) }
}
