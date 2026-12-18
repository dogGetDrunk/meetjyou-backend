package com.dogGetDrunk.meetjyou.loadtestdata

import java.io.PrintStream
import java.sql.Connection

data class ForeignKeyEdge(val table: String, val column: String, val referencedTable: String) {
    override fun toString(): String = "$table.$column -> $referencedTable"
}

enum class EdgeKind {
    /** The closure removes the referencing row together with, or before, the synthetic row it points at. */
    FOLLOWED,

    /** A real row may point at a synthetic row through it; cleanup refuses instead (cleanup.sql blockers). */
    BLOCKER,
}

data class GuardResult(val undeclared: List<ForeignKeyEdge>, val vanished: List<ForeignKeyEdge>) {
    val passed: Boolean get() = undeclared.isEmpty() && vanished.isEmpty()

    fun print(out: PrintStream) {
        undeclared.forEach { out.println("schema guard: undeclared foreign key $it (declare it in SchemaGuard)") }
        vanished.forEach { out.println("schema guard: declared foreign key $it no longer exists (update SchemaGuard)") }
    }
}

/**
 * Stops cleanup when the schema has moved past what the closure knows. Every foreign key pointing at a
 * cleanup table must be declared: an undeclared one could hold a row the closure does not delete and
 * fail the delete halfway through a production run. Columns that point at users without a foreign
 * key (e.g. user_party.last_read_message_id) cannot be seen here; they are listed as residue in
 * docs/ops/loadtest-data.md.
 */
class SchemaGuard(private val connection: Connection, private val sql: SqlCatalog) {
    fun check(): GuardResult {
        val actual = connection.queryRows(sql["foreign-keys"])
            .map { (table, column, referenced) -> ForeignKeyEdge(table, column, referenced) }
            .filter { it.referencedTable in CleanupTables.NAMES }
            .toSet()
        return GuardResult(
            undeclared = (actual - DECLARED.keys).sortedBy { it.toString() },
            vanished = (DECLARED.keys - actual).sortedBy { it.toString() },
        )
    }

    companion object {
        val DECLARED: Map<ForeignKeyEdge, EdgeKind> = listOf(
            followed("chat_message", "sender_id", "user"),
            followed("chat_message", "room_id", "chat_room"),
            followed("chat_participant", "user_id", "user"),
            followed("chat_participant", "room_id", "chat_room"),
            followed("chat_room", "room_id", "party"),
            followed("comp_preference", "post_id", "post"),
            followed("idempotency_key", "user_id", "user"),
            followed("marker", "plan_id", "plan"),
            followed("notification", "user_id", "user"),
            followed("notification_outbox", "user_id", "user"),
            ForeignKeyEdge("party", "plan_id", "plan") to EdgeKind.BLOCKER,
            followed("party_application", "applicant_id", "user"),
            followed("party_application", "party_id", "party"),
            followed("party_plan", "party_id", "party"),
            followed("party_plan_marker", "party_plan_id", "party_plan"),
            followed("plan", "owner_id", "user"),
            followed("post", "author_id", "user"),
            followed("post", "party_id", "party"),
            ForeignKeyEdge("post", "plan_id", "plan") to EdgeKind.BLOCKER,
            followed("post_view_counts", "post_id", "post"),
            followed("post_view_logs", "post_id", "post"),
            followed("post_view_logs", "user_id", "user"),
            followed("push_token", "user_id", "user"),
            followed("refresh_token", "user_id", "user"),
            followed("user_notification_preference", "user_id", "user"),
            followed("user_party", "party_id", "party"),
            followed("user_party", "user_id", "user"),
            followed("user_preference", "user_id", "user"),
            followed("user_social_account", "user_id", "user"),
            followed("user_terms", "user_id", "user"),
        ).toMap()

        private fun followed(table: String, column: String, referenced: String) =
            ForeignKeyEdge(table, column, referenced) to EdgeKind.FOLLOWED
    }
}
