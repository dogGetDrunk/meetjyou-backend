package com.dogGetDrunk.meetjyou.loadtestdata

import java.io.PrintStream
import java.sql.Connection

object ExitCode {
    const val OK = 0
    const val REFUSED = 1
    const val USAGE = 2
}

data class CleanupOptions(val partiesPerTx: Int, val usersPerTx: Int)

private val BLOCKERS = listOf(
    "blocker.joined-real-party",
    "blocker.real-party-fake-plan",
    "blocker.real-post-fake-plan",
)

private val PARTY_PHASE = listOf(
    "chat_message", "chat_participant", "party_application", "post_view_logs", "post_view_counts",
    "comp_preference", "post", "user_party", "party_plan_marker", "party_plan", "chat_room", "party",
).map { "party.$it" }

private val USER_PHASE = listOf(
    "chat_message", "chat_participant", "party_application", "user_party", "post_view_logs", "marker", "plan",
    "user_social_account", "user_preference", "user_terms", "user_notification_preference", "refresh_token",
    "push_token", "notification", "notification_outbox", "idempotency_key", "user",
).map { "user.$it" }

/** Shared start of plan and cleanup: schema guard, closure, blockers. Returns the blockers found. */
private fun prepare(connection: Connection, sql: SqlCatalog, out: PrintStream): GuardedClosure {
    val guard = SchemaGuard(connection, sql).check()
    guard.print(out)
    if (!guard.passed) return GuardedClosure(guard, emptyList())
    FakeClosure(connection, sql).build()
    val blockers = BLOCKERS.flatMap { connection.queryStrings(sql[it]) }
    blockers.forEach { out.println("blocker: $it") }
    return GuardedClosure(guard, blockers)
}

private data class GuardedClosure(val guard: GuardResult, val blockers: List<String>)

/** Dry run: prints what cleanup would delete. Writes nothing (the closure lives in temporary tables). */
class Planner(private val connection: Connection, private val sql: SqlCatalog, private val out: PrintStream) {
    fun run(): Int {
        val prepared = prepare(connection, sql, out)
        if (!prepared.guard.passed) return ExitCode.REFUSED
        TableReport.printCounts(out, TableReport(connection, sql).counts())
        return ExitCode.OK
    }
}

/**
 * Deletes the whole synthetic closure, user rows included. Party phase first (each chunk of parties in
 * one transaction), then user phase (each chunk of users in one transaction), so an interrupted run
 * leaves only whole parties and whole users and a rerun picks up the rest. Ends by checking that no
 * synthetic row is left and that every real row present at the start still exists.
 */
class Cleaner(
    private val connection: Connection,
    private val sql: SqlCatalog,
    private val out: PrintStream,
    private val options: CleanupOptions,
) {
    fun run(): Int {
        val prepared = prepare(connection, sql, out)
        if (!prepared.guard.passed || prepared.blockers.isNotEmpty()) {
            out.println("cleanup refused: nothing deleted")
            return ExitCode.REFUSED
        }
        val report = TableReport(connection, sql)
        val closure = FakeClosure(connection, sql)
        val realBefore = report.realKeys()
        TableReport.printCounts(out, report.counts())
        deleteInChunks("party", PARTY_PHASE, closure.partyIds(), options.partiesPerTx)
        deleteInChunks("user", USER_PHASE, closure.userIds(), options.usersPerTx)
        return verify(report, realBefore)
    }

    private fun deleteInChunks(phase: String, statements: List<String>, ids: List<Long>, chunkSize: Int) {
        var done = 0
        for (chunk in ids.chunked(chunkSize)) {
            connection.inTransaction {
                statements.forEach { connection.update(expandList(sql[it], chunk.size), chunk) }
            }
            done += chunk.size
            out.println("$phase phase: $done/${ids.size}")
        }
    }

    private fun verify(report: TableReport, realBefore: Map<String, Set<String>>): Int {
        val fake = report.fakeCounts()
        val diffs = TableReport.compare(realBefore, report.realKeys())
        TableReport.printDiffs(out, fake, diffs)
        val clean = fake.values.all { it == 0L } && diffs.all { it.missing.isEmpty() }
        out.println(if (clean) "cleanup verified" else "cleanup check FAILED: see the tables above")
        return if (clean) ExitCode.OK else ExitCode.REFUSED
    }
}
