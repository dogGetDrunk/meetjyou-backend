package com.dogGetDrunk.meetjyou.loadtestdata

import java.io.PrintStream
import java.sql.Connection
import java.time.Instant

private const val BYTES_PER_MB = 1024.0 * 1024.0
private const val NANOS_PER_SECOND = 1_000_000_000.0

data class SeedOptions(val users: Int, val messagesPerParty: Int, val groupsPerTx: Int) {
    val groups: Int get() = users / SeedShape.GROUP_SIZE
}

/** Rows the seed points at but does not own: preference ids per type and top-level region codes. */
class SeedReferences(val preferences: Map<String, List<Long>>, val regions: List<String>) {
    fun preference(type: String, index: Int): Long {
        val ids = preferences[type] ?: error("No preference rows of type $type")
        return ids[index % ids.size]
    }

    fun region(index: Int): String = regions[index % regions.size]
}

/** Database ids of seeded rows, by user index (1-based) and by group index (0-based). */
class SeedIds(users: Int, groups: Int) {
    val user = LongArray(users + 1)
    val plan = LongArray(users + 1)
    val companionPlan = LongArray(groups)
    val post = LongArray(groups)
    val room = LongArray(groups)
}

/** Everything a chunk writer needs to build rows. */
class SeedContext(
    val connection: Connection,
    val sql: SqlCatalog,
    val options: SeedOptions,
    val references: SeedReferences,
    val nicknamePrefix: String,
    val now: Instant,
) {
    val ids = SeedIds(options.users, options.groups)

    fun userIndex(group: Int, member: Int): Int = group * SeedShape.GROUP_SIZE + member + 1

    /** Earlier groups are older, so the newest-first lists see the latest groups first. */
    fun createdAt(group: Int): Instant =
        now.minus(SeedShape.HISTORY.multipliedBy((options.groups - group).toLong()).dividedBy(options.groups.toLong()))

    fun idsByUuid(statement: String, uuids: List<String>): Map<String, Long> =
        connection.queryRows(expandList(sql[statement], uuids.size), uuids)
            .associate { (uuid, id) -> uuid to id.toLong() }
}

/**
 * Inserts synthetic users and their data in the fixed [SeedShape], [SeedOptions.groupsPerTx] groups per
 * transaction. Refuses before writing when seeded accounts already exist (clean up first) or when
 * every nickname prefix collides with existing nicknames.
 */
class Seeder(
    private val connection: Connection,
    private val sql: SqlCatalog,
    private val out: PrintStream,
    private val options: SeedOptions,
) {
    fun run(): Int {
        val prefix = resolveNicknamePrefix() ?: return ExitCode.REFUSED
        val context = SeedContext(connection, sql, options, loadReferences(), prefix, Instant.now())
        connection.update(sql["fresh-table-stats"])
        val sizeBefore = dataSize()
        val started = System.nanoTime()
        var rows = 0L
        for (chunk in (0 until options.groups).chunked(options.groupsPerTx)) {
            rows += connection.inTransaction {
                AccountWriter(context).write(chunk) + CompanionWriter(context).write(chunk)
            }
            out.println("seeded groups ${chunk.last() + 1}/${options.groups}")
        }
        printSummary(rows, (System.nanoTime() - started) / NANOS_PER_SECOND, sizeBefore)
        return ExitCode.OK
    }

    private fun resolveNicknamePrefix(): String? {
        if (connection.queryLong(sql["existing-seed-accounts"]) > 0) {
            out.println("seed refused: seeded accounts already exist, run cleanup first. Nothing written.")
            return null
        }
        val prefix = SeedShape.NICKNAME_PREFIXES.firstOrNull { candidate ->
            val range = listOf(SeedShape.nickname(candidate, 1), SeedShape.nickname(candidate, options.users))
            connection.queryLong(sql["nicknames-in-range"], range) == 0L
        }
        if (prefix == null) out.println("seed refused: every nickname prefix is taken. Nothing written")
        return prefix
    }

    private fun loadReferences(): SeedReferences {
        val preferences = connection.queryRows(sql["preferences"])
            .groupBy({ it[0] }, { it[1].toLong() })
        return SeedReferences(preferences, connection.queryStrings(sql["top-level-regions"]))
    }

    private fun dataSize(): Long {
        val tables = CleanupTables.ALL.map { it.name }
        val analyze = sql.fill("analyze-tables", mapOf("tables" to CleanupTables.ALL.joinToString { it.quotedName }))
        connection.createStatement().use { it.execute(analyze) }
        return connection.queryLong(expandList(sql["data-size"], tables.size), tables)
    }

    private fun printSummary(rows: Long, seconds: Double, sizeBefore: Long) {
        val addedMb = (dataSize() - sizeBefore) / BYTES_PER_MB
        val bufferPoolMb = connection.queryLong(sql["buffer-pool-size"]) / BYTES_PER_MB
        out.println("seeded $rows rows in ${"%.1f".format(seconds)} s (${"%.0f".format(rows / seconds)} rows/s)")
        out.println("data + index grew ${"%.1f".format(addedMb)} MB (${"%.2f".format(addedMb / seconds)} MB/s)")
        out.println("innodb_buffer_pool_size ${"%.0f".format(bufferPoolMb)} MB")
    }
}
