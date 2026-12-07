package com.dogGetDrunk.meetjyou.loadtestdata

import java.io.PrintStream
import java.sql.Connection

private const val TABLE_WIDTH = 30
private const val NUMBER_WIDTH = 14
private const val MAX_LISTED_KEYS = 20

/** Per table: synthetic rows, the synthetic rows a real user created, and real rows. */
data class TableCounts(val table: String, val fake: Long, val realOwned: Long?, val real: Long)

/** Real rows of one table at the snapshot ([before]), still there, gone (by key), and added since. */
data class RealRowDiff(
    val table: String,
    val before: Int,
    val present: Int,
    val missing: List<String>,
    val created: Int,
)

/**
 * Reads the synthetic closure per table. Needs a built [FakeClosure] on the same connection. Real
 * rows are compared by key, not count: on a live database a real insert during the run would
 * otherwise hide a wrongly deleted row, or fail a correct run.
 */
class TableReport(private val connection: Connection, private val sql: SqlCatalog) {
    fun counts(): List<TableCounts> = CleanupTables.ALL.map { table ->
        val fake = count("count-matching", table, fakePredicate(table))
        val realOwned = if (table.tracksRealOwned) countRealOwned(table) else null
        val real = count("count-not-matching", table, fakePredicate(table))
        TableCounts(table.name, fake, realOwned, real)
    }

    fun fakeCounts(): Map<String, Long> = CleanupTables.ALL.associate { table ->
        table.name to count("count-matching", table, fakePredicate(table))
    }

    fun realKeys(): Map<String, Set<String>> = CleanupTables.ALL.associate { table ->
        val values = templateValues(table, fakePredicate(table)) + ("keys" to table.keyColumns.joinToString())
        table.name to connection.queryStrings(sql.fill("keys-not-matching", values)).toSet()
    }

    private fun countRealOwned(table: CleanupTable): Long =
        count("count-matching", table, sql["real-owned.${table.name}"])

    private fun count(statement: String, table: CleanupTable, predicate: String): Long =
        connection.queryLong(sql.fill(statement, templateValues(table, predicate)))

    private fun templateValues(table: CleanupTable, predicate: String): Map<String, String> =
        mapOf("table" to table.quotedName, "predicate" to predicate)

    private fun fakePredicate(table: CleanupTable): String = sql["fake.${table.name}"]

    companion object {
        fun compare(before: Map<String, Set<String>>, after: Map<String, Set<String>>): List<RealRowDiff> =
            CleanupTables.ALL.map { table ->
                val old = before[table.name].orEmpty()
                val now = after[table.name].orEmpty()
                val missing = (old - now).sorted()
                RealRowDiff(table.name, old.size, old.size - missing.size, missing, (now - old).size)
            }

        fun printCounts(out: PrintStream, counts: List<TableCounts>) {
            out.println(row("table", listOf("synthetic", "real-owned", "real")))
            counts.forEach { counted ->
                val realOwned = counted.realOwned?.toString() ?: "-"
                out.println(row(counted.table, listOf("${counted.fake}", realOwned, "${counted.real}")))
            }
            out.println("real-owned = synthetic rows a real user created (deleted with their synthetic parent)")
        }

        fun printDiffs(out: PrintStream, fake: Map<String, Long>, diffs: List<RealRowDiff>) {
            out.println(row("table", listOf("synthetic", "real before", "real present", "real missing", "real new")))
            diffs.forEach { diff ->
                val counts = listOf(fake[diff.table], diff.before, diff.present, diff.missing.size, diff.created)
                out.println(row(diff.table, counts.map { "$it" }))
            }
            diffs.filter { it.missing.isNotEmpty() }.forEach { diff ->
                out.println("missing real rows in ${diff.table}: ${diff.missing.take(MAX_LISTED_KEYS).joinToString()}")
            }
        }

        private fun row(table: String, values: List<String>): String =
            "${table.padEnd(TABLE_WIDTH)}${values.joinToString("") { it.padStart(NUMBER_WIDTH) }}"
    }
}
