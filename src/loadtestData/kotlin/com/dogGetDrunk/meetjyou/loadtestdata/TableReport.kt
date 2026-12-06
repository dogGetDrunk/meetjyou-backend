package com.dogGetDrunk.meetjyou.loadtestdata

import java.io.PrintStream
import java.sql.Connection

private const val KEY_SEPARATOR = "':'"
private const val TABLE_WIDTH = 30
private const val NUMBER_WIDTH = 14
private const val MAX_LISTED_KEYS = 20

/** Per table: synthetic rows, the synthetic rows a real user created, and real rows. */
data class TableCounts(val table: String, val fake: Long, val realOwned: Long?, val real: Long)

/** Real rows of one table that were present at the snapshot and are gone, plus rows added since. */
data class RealRowDiff(val table: String, val missing: List<String>, val created: Int)

/**
 * Reads the synthetic closure per table. Needs a built [FakeClosure] on the same connection. Real
 * rows are compared by key, not count: on a live database a real insert during the run would
 * otherwise hide a wrongly deleted row, or fail a correct run.
 */
class TableReport(private val connection: Connection, private val sql: SqlCatalog) {
    fun counts(): List<TableCounts> = CleanupTables.ALL.map { table ->
        val fake = connection.queryLong("SELECT COUNT(*) FROM ${table.quotedName} WHERE ${fakePredicate(table)}")
        val realOwned = if (table.tracksRealOwned) countRealOwned(table) else null
        val real = connection.queryLong("SELECT COUNT(*) FROM ${table.quotedName} WHERE NOT (${fakePredicate(table)})")
        TableCounts(table.name, fake, realOwned, real)
    }

    fun fakeCounts(): Map<String, Long> = CleanupTables.ALL.associate { table ->
        table.name to connection.queryLong("SELECT COUNT(*) FROM ${table.quotedName} WHERE ${fakePredicate(table)}")
    }

    fun realKeys(): Map<String, Set<String>> = CleanupTables.ALL.associate { table ->
        val key = table.keyColumns.joinToString(prefix = "CONCAT_WS($KEY_SEPARATOR, ", postfix = ")")
        val keys = connection.queryStrings("SELECT $key FROM ${table.quotedName} WHERE NOT (${fakePredicate(table)})")
        table.name to keys.toSet()
    }

    private fun countRealOwned(table: CleanupTable): Long =
        connection.queryLong("SELECT COUNT(*) FROM ${table.quotedName} WHERE ${sql["real-owned.${table.name}"]}")

    private fun fakePredicate(table: CleanupTable): String = "(${sql["fake.${table.name}"]})"

    companion object {
        fun compare(before: Map<String, Set<String>>, after: Map<String, Set<String>>): List<RealRowDiff> =
            CleanupTables.ALL.map { table ->
                val old = before[table.name].orEmpty()
                val now = after[table.name].orEmpty()
                RealRowDiff(table.name, (old - now).sorted(), (now - old).size)
            }

        fun printCounts(out: PrintStream, counts: List<TableCounts>) {
            out.println(row("table", "synthetic", "real-owned", "real"))
            counts.forEach { out.println(row(it.table, "${it.fake}", it.realOwned?.toString() ?: "-", "${it.real}")) }
            out.println("real-owned = synthetic rows a real user created (deleted with their synthetic parent)")
        }

        fun printDiffs(out: PrintStream, fake: Map<String, Long>, diffs: List<RealRowDiff>) {
            out.println(row("table", "synthetic", "real missing", "real new"))
            diffs.forEach { out.println(row(it.table, "${fake[it.table]}", "${it.missing.size}", "${it.created}")) }
            diffs.filter { it.missing.isNotEmpty() }.forEach { diff ->
                out.println("missing real rows in ${diff.table}: ${diff.missing.take(MAX_LISTED_KEYS).joinToString()}")
            }
        }

        private fun row(table: String, vararg values: String): String =
            "${table.padEnd(TABLE_WIDTH)}${values.joinToString("") { it.padStart(NUMBER_WIDTH) }}"
    }
}
