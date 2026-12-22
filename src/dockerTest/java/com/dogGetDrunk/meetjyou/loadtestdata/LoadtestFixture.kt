package com.dogGetDrunk.meetjyou.loadtestdata

import com.dogGetDrunk.meetjyou.support.MySqlDatabase
import com.dogGetDrunk.meetjyou.support.SharedMySql
import org.flywaydb.core.Flyway
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** A migrated database for one spec, with the tool's CLI wired to it. */
class LoadtestDb(
    val jdbcUrl: String,
    val username: String,
    val password: String,
    val name: String,
    private val shared: MySqlDatabase? = null,
) {
    fun connect(): Connection = DriverManager.getConnection(jdbcUrl, username, password)

    /** Root on the shared server: creating a trigger needs more than the app user's grants while binary logging is on. */
    fun rootConnection(): Connection = shared?.rootConnection() ?: error("No root connection for $name")

    val env: Map<String, String> get() = mapOf(ENV_URL to jdbcUrl, ENV_USER to username, ENV_PASSWORD to password)

    fun cli(vararg args: String): CliRun {
        val buffer = ByteArrayOutputStream()
        val exit = PrintStream(buffer, true, Charsets.UTF_8).use { LoadtestDataCli.run(args.toList(), env, it) }
        return CliRun(exit, buffer.toString(Charsets.UTF_8))
    }

    /** CHECKSUM TABLE of every base table: equal before and after means nothing was written. */
    fun checksums(): Map<String, String> = connect().use { connection ->
        val tables = connection.queryStrings(
            "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE'",
        )
        connection.queryRows("CHECKSUM TABLE ${tables.joinToString { "`$it`" }}").associate { it[0] to it[1] }
    }

    /** Every key of [table] in the format the fixture records ("a:b" for composite keys). */
    fun keys(table: String): Set<String> = connect().use { connection ->
        val columns = KEY_COLUMNS.getValue(table)
        connection.queryStrings("SELECT CONCAT_WS(':', ${columns.joinToString()}) FROM `$table`").toSet()
    }

    companion object {
        private val KEY_COLUMNS: Map<String, List<String>> = CleanupTables.ALL.associate { it.name to it.keyColumns }

        fun migrated(): LoadtestDb = from(SharedMySql.newMigratedDatabase())

        private fun from(database: MySqlDatabase): LoadtestDb {
            return LoadtestDb(database.jdbcUrl, database.username, database.password, database.name, database)
        }

        fun migrate(url: String, user: String, password: String) {
            Flyway.configure().dataSource(url, user, password).load().migrate()
        }
    }
}

data class CliRun(val exit: Int, val output: String)

/** Keys of inserted rows per table, in the format of [LoadtestDb.keys]. */
class RowSet {
    val byTable: MutableMap<String, MutableSet<String>> = mutableMapOf()

    fun add(table: String, key: Any) {
        byTable.getOrPut(table) { mutableSetOf() } += key.toString()
    }

    fun of(table: String): Set<String> = byTable[table].orEmpty()
}

/** Ids of the rows one user's footprint consists of. */
data class Footprint(val user: Long, val party: Long, val post: Long, val plan: Long)

/**
 * Inserts rows by plain SQL and records their keys: [fake] for rows inside the synthetic closure,
 * [real] for the others, [realOwned] for the synthetic rows a real user created. The assertions
 * compare these keys with the database, so they do not trust the tool's own counting.
 */
class LoadtestFixture(private val connection: Connection) {
    val fake = RowSet()
    val real = RowSet()
    val realOwned = RowSet()

    private val preferenceId: Long by lazy { connection.queryLong("SELECT MIN(id) FROM preference") }
    private val termsId: Long by lazy {
        insert(
            null, "terms",
            "INSERT INTO terms (uuid, type, version, display_text, required, content_object_key, content_hash, effective_at) VALUES (?, 'SERVICE', '1', 'terms', TRUE, 'terms/1', ?, NOW())",
            uuid(), "0".repeat(HASH_LENGTH),
        )
    }
    private val appVersionId: Long by lazy { insert(null, "app_version", "INSERT INTO app_version (version) VALUES ('1.0.0')") }

    /** A user with a KAKAO social account; synthetic when [externalId] starts with "loadtest-". */
    fun user(externalId: String): Long {
        val rows = rowsFor(externalId)
        val nickname = "fx${NICKNAMES.incrementAndGet()}"
        val user = insert(
            rows, "user",
            "INSERT INTO `user` (uuid, nickname, auth_provider, external_id) VALUES (?, ?, 'KAKAO', ?)",
            uuid(), nickname, externalId,
        )
        insert(rows, "user_social_account", "INSERT INTO user_social_account (user_id, provider, external_id) VALUES (?, 'KAKAO', ?)", user, externalId)
        return user
    }

    /** One row in every cleanup table, owned by [user]: account rows, a plan, a hosted party with its own plan, post and chat. */
    fun footprint(user: Long, synthetic: Boolean): Footprint {
        val rows = if (synthetic) fake else real
        accountRows(user, rows)
        val plan = insert(rows, "plan", PLAN_SQL, uuid(), user)
        insert(rows, "marker", "INSERT INTO marker (uuid, lat, lng, date, day_num, idx, place, plan_id) VALUES (?, 37.5, 127.0, NOW(), 1, 0, 'p', ?)", uuid(), plan)
        val party = insert(rows, "party", PARTY_SQL, uuid())
        val companionPlan = insert(rows, "party_plan", PARTY_PLAN_SQL, uuid(), party)
        insert(rows, "party_plan_marker", PARTY_PLAN_MARKER_SQL, uuid(), companionPlan)
        insertKeyed(rows, "chat_room", party, "INSERT INTO chat_room (room_id, uuid) VALUES (?, ?)", party, uuid())
        insert(rows, "user_party", "INSERT INTO user_party (role, party_id, user_id) VALUES ('HOST', ?, ?)", party, user)
        insert(rows, "chat_participant", "INSERT INTO chat_participant (user_id, room_id) VALUES (?, ?)", user, party)
        insert(rows, "chat_message", MESSAGE_SQL, uuid(), party, user)
        val post = insert(rows, "post", "INSERT INTO post (uuid, title, content, author_id, party_id) VALUES (?, 't', 'c', ?, ?)", uuid(), user, party)
        insert(rows, "comp_preference", "INSERT INTO comp_preference (post_id, preference_id) VALUES (?, ?)", post, preferenceId)
        insertKeyed(rows, "post_view_counts", post, "INSERT INTO post_view_counts (post_id, views) VALUES (?, 1)", post)
        insertKeyed(rows, "post_view_logs", "$user:$post", VIEW_SQL, user, post)
        return Footprint(user, party, post, plan)
    }

    /**
     * Rows that cross between a synthetic and a real footprint. Real users' rows in synthetic parents
     * belong to the closure ([realOwned]); synthetic users' rows in real parents too.
     */
    fun crossRows(synthetic: Footprint, realUser: Footprint) {
        val fakeUser = synthetic.user
        val realId = realUser.user
        recordRealOwned("party_application", insert(fake, "party_application", APPLICATION_SQL, synthetic.party, realId))
        recordRealOwned("user_party", insert(fake, "user_party", "INSERT INTO user_party (role, party_id, user_id) VALUES ('MEMBER', ?, ?)", synthetic.party, realId))
        recordRealOwned("chat_participant", insert(fake, "chat_participant", "INSERT INTO chat_participant (user_id, room_id) VALUES (?, ?)", realId, synthetic.party))
        recordRealOwned("chat_message", insert(fake, "chat_message", MESSAGE_SQL, uuid(), synthetic.party, realId))
        recordRealOwned("post_view_logs", insertKeyed(fake, "post_view_logs", "$realId:${synthetic.post}", VIEW_SQL, realId, synthetic.post))
        insert(fake, "party_application", APPLICATION_SQL, realUser.party, fakeUser)
        insert(fake, "user_party", "INSERT INTO user_party (role, member_status, party_id, user_id) VALUES ('MEMBER', 'LEFT', ?, ?)", realUser.party, fakeUser)
        insert(fake, "chat_participant", "INSERT INTO chat_participant (user_id, room_id) VALUES (?, ?)", fakeUser, realUser.party)
        insert(fake, "chat_message", MESSAGE_SQL, uuid(), realUser.party, fakeUser)
        insertKeyed(fake, "post_view_logs", "$fakeUser:${realUser.post}", VIEW_SQL, fakeUser, realUser.post)
    }

    fun execute(sql: String, vararg params: Any?): Int = connection.update(sql, params.toList())

    private fun accountRows(user: Long, rows: RowSet) {
        insert(rows, "user_preference", "INSERT INTO user_preference (user_id, preference_id) VALUES (?, ?)", user, preferenceId)
        insert(rows, "user_terms", "INSERT INTO user_terms (user_id, terms_id) VALUES (?, ?)", user, termsId)
        insert(rows, "user_notification_preference", "INSERT INTO user_notification_preference (user_id, notification_type) VALUES (?, 'CHAT')", user)
        insert(rows, "refresh_token", "INSERT INTO refresh_token (jti, user_id, expires_at) VALUES (?, ?, NOW())", uuid(), user)
        insert(rows, "push_token", "INSERT INTO push_token (uuid, token, platform, user_id, app_version_id) VALUES (?, ?, 'IOS', ?, ?)", uuid(), uuid(), user, appVersionId)
        insert(rows, "notification", "INSERT INTO notification (uuid, type, message, reference_id, user_id) VALUES (?, 1, 'm', 0, ?)", uuid(), user)
        insert(rows, "notification_outbox", "INSERT INTO notification_outbox (uuid, type, data_json, user_id) VALUES (?, 'T', '{}', ?)", uuid(), user)
        insert(
            rows, "idempotency_key",
            "INSERT INTO idempotency_key (scope, idempotency_key, resource_uuid, request_hash, user_id) VALUES ('POST', ?, ?, ?, ?)",
            uuid(), uuid(), "0".repeat(HASH_LENGTH), user,
        )
    }

    private fun recordRealOwned(table: String, key: Any) = realOwned.add(table, key)

    private fun rowsFor(externalId: String): RowSet = if (externalId.startsWith("loadtest-")) fake else real

    private fun insert(rows: RowSet?, table: String, sql: String, vararg params: Any?): Long {
        val id = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { statement ->
            params.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
            statement.executeUpdate()
            statement.generatedKeys.use { keys ->
                keys.next()
                keys.getLong(1)
            }
        }
        rows?.add(table, id)
        return id
    }

    private fun insertKeyed(rows: RowSet, table: String, key: Any, sql: String, vararg params: Any?): Any {
        connection.update(sql, params.toList())
        rows.add(table, key)
        return key
    }

    private companion object {
        const val HASH_LENGTH = 64
        val NICKNAMES = AtomicInteger()
        const val PLAN_SQL = "INSERT INTO plan (uuid, itin_start, itin_finish, destination, center_lat, center_lng, owner_id) VALUES (?, NOW(), NOW(), 'd', 37.5, 127.0, ?)"
        const val PARTY_SQL = "INSERT INTO party (uuid, itin_start, itin_finish, destination, joined, capacity, name) VALUES (?, NOW(), NOW(), 'd', 1, 4, 'n')"
        const val PARTY_PLAN_SQL = "INSERT INTO party_plan (uuid, title, destination, center_lat, center_lng, party_id) VALUES (?, 't', 'd', 37.5, 127.0, ?)"
        const val PARTY_PLAN_MARKER_SQL = "INSERT INTO party_plan_marker (uuid, lat, lng, date, day_num, idx, place, party_plan_id) VALUES (?, 37.5, 127.0, NOW(), 1, 0, 'p', ?)"
        const val MESSAGE_SQL = "INSERT INTO chat_message (uuid, room_id, sender_id, body) VALUES (?, ?, ?, 'hi')"
        const val VIEW_SQL = "INSERT INTO post_view_logs (user_id, post_id, viewed_at) VALUES (?, ?, NOW())"
        const val APPLICATION_SQL = "INSERT INTO party_application (party_id, applicant_id, status) VALUES (?, ?, 'PENDING')"

        fun uuid(): String = UUID.randomUUID().toString()
    }
}
