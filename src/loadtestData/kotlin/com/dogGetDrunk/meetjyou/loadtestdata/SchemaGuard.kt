package com.dogGetDrunk.meetjyou.loadtestdata

import java.io.PrintStream
import java.sql.Connection

data class ForeignKeyEdge(val table: String, val column: String, val referencedTable: String) {
    override fun toString(): String = "$table.$column -> $referencedTable"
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
 * key (e.g. companion_member.last_read_message_id) cannot be seen here; they are listed as residue in
 * docs/ops/loadtest-data.md.
 */
class SchemaGuard(private val connection: Connection, private val sql: SqlCatalog) {
    fun check(): GuardResult {
        val actual = connection.queryRows(sql["foreign-keys"])
            .map { (table, column, referenced) -> ForeignKeyEdge(table, column, referenced) }
            .filter { it.referencedTable in CleanupTables.NAMES }
            .toSet()
        return GuardResult(
            undeclared = (actual - DECLARED).sortedBy { it.toString() },
            vanished = (DECLARED - actual).sortedBy { it.toString() },
        )
    }

    companion object {
        // The closure removes the referencing row together with, or before, the synthetic row it points at.
        val DECLARED: Set<ForeignKeyEdge> = setOf(
            ForeignKeyEdge("chat_message", "sender_id", "user"),
            ForeignKeyEdge("chat_message", "room_id", "chat_room"),
            ForeignKeyEdge("chat_participant", "user_id", "user"),
            ForeignKeyEdge("chat_participant", "room_id", "chat_room"),
            ForeignKeyEdge("chat_room", "post_id", "post"),
            ForeignKeyEdge("comp_preference", "post_id", "post"),
            ForeignKeyEdge("companion_application", "applicant_id", "user"),
            ForeignKeyEdge("companion_application", "post_id", "post"),
            ForeignKeyEdge("companion_member", "post_id", "post"),
            ForeignKeyEdge("companion_member", "user_id", "user"),
            ForeignKeyEdge("companion_plan", "post_id", "post"),
            ForeignKeyEdge("companion_plan_marker", "companion_plan_id", "companion_plan"),
            ForeignKeyEdge("idempotency_key", "user_id", "user"),
            ForeignKeyEdge("marker", "plan_id", "plan"),
            ForeignKeyEdge("notification", "user_id", "user"),
            ForeignKeyEdge("notification_outbox", "user_id", "user"),
            ForeignKeyEdge("plan", "owner_id", "user"),
            ForeignKeyEdge("post", "author_id", "user"),
            ForeignKeyEdge("post_view_counts", "post_id", "post"),
            ForeignKeyEdge("post_view_logs", "post_id", "post"),
            ForeignKeyEdge("post_view_logs", "user_id", "user"),
            ForeignKeyEdge("push_token", "user_id", "user"),
            ForeignKeyEdge("refresh_token", "user_id", "user"),
            ForeignKeyEdge("user_notification_preference", "user_id", "user"),
            ForeignKeyEdge("user_preference", "user_id", "user"),
            ForeignKeyEdge("user_social_account", "user_id", "user"),
            ForeignKeyEdge("user_terms", "user_id", "user"),
        )
    }
}
