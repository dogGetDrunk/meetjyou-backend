**X-5 and X-6 are both test-defects.** The report below rewrites the migration test to fix both. Everything else in it stays as it was.

### X-5 test-defect

- **What the spec says:** "No FK to `post` from `companion_*` or `chat_room` cascades (as today for party)" (spec.md, DB schema section). The limit covers only foreign keys from `companion_*` and `chat_room`.
- **What the intent says:** AC3 requires that the parents of memberships, applications, the plan copy and the chat room be the post only. It says nothing about the cascade rule of other tables that point at the post.
- **What the test did wrong:** it checked every foreign key that points at `post`. That pulled in `comp_preference`, `post_view_counts` and `post_view_logs`. Those cascades were set up by earlier migrations, and nothing in this brick says to change them. So the test asked for something the documents never asked for.
- **Fix:** the cascade query now checks only `chat_room` and tables whose name starts with `companion`. The parent check is unchanged.

### X-6 test-defect

- **What the spec says:** `uk_companion_plan_post` (one plan copy per post) is part of the settled schema (spec.md, `companion_plan` constraints).
- **What the test did wrong:** `PLAN_INSERT` used `post_id = 1` on every row. After the "tour id only" row went in, the "place only" row broke that unique key and never reached the CHECK it was meant to test. With an implementation that matches the spec, the test could never pass.
- **Fix:** each plan row now gets its own `post_id`. Foreign key checks are already off during these inserts, so any id works. The `post` and marker inserts are unchanged apart from the shared row-builder helper.

## Technique tables

**Equivalence partitioning, place reference on a row (AC3, the three single-place CHECKs)**

| Partition | Store id | Tour id | Expected |
|---|---|---|---|
| tour id only (valid) | null | set | accepted |
| store only (valid) | set | null | accepted |
| both (invalid) | set | set | rejected, error names the CHECK |

The case with neither value set is not tested at schema level: the spec does not settle whether that row is valid for each table.

**Decision table, which foreign keys to `post` must not cascade (AC3, spec DB schema)**

| Child table | In spec scope | Cascade or set-null allowed |
|---|---|---|
| `companion_member`, `companion_application`, `companion_plan` | yes | no |
| `chat_room` | yes | no |
| `comp_preference`, `post_view_counts`, `post_view_logs` | no | not checked |

**Boundary, unique key `uk_companion_plan_post` while testing the CHECK**

| Rows on one `post_id` | Outcome |
|---|---|
| 1 | reaches the CHECK |
| 2 | stopped by the unique key first, so the CHECK can't be observed (that's why each test row gets its own `post_id`) |

## Tests

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionMigrationAcceptanceDockerTest.kt`
Cases: AC1, AC2, AC3, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.support.PlaceDb
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContainIgnoringCase
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.PreparedStatementCreator
import org.springframework.jdbc.support.GeneratedKeyHolder
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * The companion migration on MySQL: it runs to the end on an empty database and on one holding old
 * party data, whatever the post foreign keys are named or however many there are (AC1, AC2); old party
 * rows and creation keys are gone while accounts and personal plans stay (AC1, AC17); the new schema
 * has the post as the only parent (AC3). The H2 test schema comes from entities, so only MySQL shows this.
 */
class CompanionMigrationAcceptanceDockerTest : BehaviorSpec() {

    /** Old-schema rows written by plain SQL at the version before the companion migration. */
    private class OldData(private val db: PlaceDb) {
        private val preferenceId: Long by lazy {
            db.jdbc.queryForObject("SELECT MIN(id) FROM preference", Long::class.java) ?: error("no preference")
        }

        fun insert(sql: String, vararg args: Any?): Long {
            val keys = GeneratedKeyHolder()
            db.jdbc.update(
                PreparedStatementCreator { connection ->
                    val statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)
                    args.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
                    statement
                },
                keys,
            )
            return keys.keyList.firstOrNull()?.values?.firstOrNull()?.let { (it as Number).toLong() } ?: 0L
        }

        fun user(): Long = insert(
            "INSERT INTO user (uuid, email, nickname, auth_provider, external_id, role) VALUES (?, NULL, ?, 'KAKAO', ?, 'USER')",
            uuid(), "m${UUID.randomUUID().toString().take(TAG_LENGTH)}", uuid(),
        )

        fun plan(owner: Long): Long {
            val plan = insert(
                """INSERT INTO plan (uuid, title, itin_start, itin_finish, destination, center_lat, center_lng, owner_id,
                   region_code) VALUES (?, '계획', ?, ?, '제주', 33.5, 126.5, ?, '00')""",
                uuid(), at(T0), at(T1), owner,
            )
            insert(
                "INSERT INTO marker (uuid, lat, lng, date, day_num, idx, place, memo, plan_id) VALUES (?, 33.5, 126.5, ?, 1, 0, '장소', '메모', ?)",
                uuid(), at(T0), plan,
            )
            return plan
        }

        fun party(planId: Long?): Pair<Long, String> {
            val uuid = uuid()
            val id = insert(
                """INSERT INTO party (uuid, itin_start, itin_finish, destination, joined, capacity, name, created_at,
                   image_state, region_code, plan_id) VALUES (?, ?, ?, '제주', 2, 4, '파티', ?, 'NONE', '00', ?)""",
                uuid, at(T0), at(T1), at(T0), planId,
            )
            insert("INSERT INTO chat_room (room_id, uuid) VALUES (?, ?)", id, uuid())
            return id to uuid
        }

        fun post(party: Long, author: Long, planId: Long?, viewer: Long): Pair<Long, String> {
            val uuid = uuid()
            val id = insert(
                """INSERT INTO post (uuid, title, content, created_at, last_edited_at, is_plan_public, author_id,
                   party_id, plan_id) VALUES (?, '모집글', '본문', ?, ?, TRUE, ?, ?, ?)""",
                uuid, at(T0), at(T0), author, party, planId,
            )
            insert("INSERT INTO comp_preference (post_id, preference_id) VALUES (?, ?)", id, preferenceId)
            insert("INSERT INTO post_view_counts (post_id, views) VALUES (?, 1)", id)
            insert("INSERT INTO post_view_logs (user_id, post_id, viewed_at) VALUES (?, ?, ?)", viewer, id, at(T1))
            return id to uuid
        }

        fun member(party: Long, user: Long, role: String) {
            insert(
                """INSERT INTO user_party (role, joined_at, member_status, party_id, user_id, status_changed_at)
                   VALUES (?, ?, 'JOINED', ?, ?, ?)""",
                role, at(T0), party, user, at(T0),
            )
            insert("INSERT INTO chat_participant (user_id, room_id) VALUES (?, ?)", user, party)
        }

        fun application(party: Long, applicant: Long, status: String) {
            insert(
                "INSERT INTO party_application (party_id, applicant_id, status, applied_at, status_changed_at) VALUES (?, ?, ?, ?, ?)",
                party, applicant, status, at(T0), at(T1),
            )
        }

        fun partyPlan(party: Long) {
            val plan = insert(
                """INSERT INTO party_plan (uuid, title, destination, center_lat, center_lng, party_id, region_code)
                   VALUES (?, '사본', '제주', 33.5, 126.5, ?, '00')""",
                uuid(), party,
            )
            insert(
                """INSERT INTO party_plan_marker (uuid, lat, lng, date, day_num, idx, place, party_plan_id)
                   VALUES (?, 33.5, 126.5, ?, 1, 0, '장소', ?)""",
                uuid(), at(T0), plan,
            )
        }

        fun message(party: Long, sender: Long): Long = insert(
            "INSERT INTO chat_message (uuid, room_id, sender_id, body, created_at) VALUES (?, ?, ?, '안녕', ?)",
            uuid(), party, sender, at(T1),
        )

        fun key(user: Long, scope: String, resource: String) {
            insert(
                "INSERT INTO idempotency_key (scope, idempotency_key, resource_uuid, request_hash, user_id) VALUES (?, ?, ?, ?, ?)",
                scope, uuid(), resource, "0".repeat(HASH_LENGTH), user,
            )
        }

        /** Two parties (with and without a post) with every child kind, plus a bystander's own plan. */
        fun seed() {
            val host = user()
            val member = user()
            val applicant = user()
            val bystander = user()
            val hostPlan = plan(host)
            plan(bystander)
            val (withPost, withPostUuid) = party(hostPlan)
            val (postId, postUuid) = post(withPost, host, hostPlan, member)
            member(withPost, host, "HOST")
            member(withPost, member, "MEMBER")
            application(withPost, member, "ACCEPTED")
            application(withPost, applicant, "PENDING")
            partyPlan(withPost)
            message(withPost, host)
            val cursor = message(withPost, member)
            db.jdbc.update("UPDATE user_party SET last_read_message_id = ? WHERE user_id = ?", cursor, member)
            val (withoutPost, _) = party(null)
            member(withoutPost, host, "HOST")
            application(withoutPost, applicant, "PENDING")
            message(withoutPost, host)
            key(host, "CREATE_PARTY", withPostUuid)
            key(host, "CREATE_POST", postUuid)
            key(host, "CREATE_PLAN", uuid())
            check(postId > 0) { "post not inserted" }
        }

        private fun uuid() = UUID.randomUUID().toString()

        private fun at(instant: Instant) = Timestamp.from(instant)
    }

    private fun companionVersion(): Int {
        val resources = PathMatchingResourcePatternResolver().getResources(MIGRATION_PATTERN)
        val name = resources.singleOrNull()?.filename ?: error("no single migration matching $MIGRATION_PATTERN")
        return name.removePrefix("V").substringBefore("__").toInt()
    }

    private fun previousVersion(): String = (companionVersion() - 1).toString()

    private fun count(db: PlaceDb, sql: String): Long = db.jdbc.queryForObject(sql, Long::class.java) ?: -1L

    private fun tables(db: PlaceDb, names: List<String>): List<String> = db.jdbc.queryForList(
        "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE()", String::class.java,
    ).filter { it in names }

    private fun columns(db: PlaceDb, table: String): List<String> = db.jdbc.queryForList(
        "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
        String::class.java, table,
    )

    private fun constraints(db: PlaceDb, table: String): List<String> = db.jdbc.queryForList(
        "SELECT CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
        String::class.java, table,
    )

    private fun indexes(db: PlaceDb, table: String): List<String> = db.jdbc.queryForList(
        "SELECT DISTINCT INDEX_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
        String::class.java, table,
    )

    private fun parents(db: PlaceDb, table: String): Set<String> = db.jdbc.queryForList(
        """SELECT DISTINCT REFERENCED_TABLE_NAME FROM information_schema.KEY_COLUMN_USAGE
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND REFERENCED_TABLE_NAME IS NOT NULL""",
        String::class.java, table,
    ).toSet()

    private fun postForeignKeys(db: PlaceDb, column: String): List<String> = db.jdbc.queryForList(
        """SELECT CONSTRAINT_NAME FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA = DATABASE()
           AND TABLE_NAME = 'post' AND COLUMN_NAME = ? AND REFERENCED_TABLE_NAME IS NOT NULL""",
        String::class.java, column,
    )

    /**
     * Foreign keys from the companion tables and the chat room to the post that cascade or set null.
     * The spec limits the rule to those tables; older post children keep the delete rule they were made with.
     */
    private fun cascadingCompanionKeys(db: PlaceDb): List<String> = db.jdbc.queryForList(
        """SELECT CONSTRAINT_NAME FROM information_schema.REFERENTIAL_CONSTRAINTS
           WHERE CONSTRAINT_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME = 'post'
           AND (TABLE_NAME = 'chat_room' OR TABLE_NAME LIKE 'companion%')
           AND DELETE_RULE IN ('CASCADE', 'SET NULL')""",
        String::class.java,
    )

    /** Accounts, personal plans, their markers and plan creation keys, every column of every row. */
    private fun keptRows(db: PlaceDb): Map<String, List<Map<String, Any?>>> = mapOf(
        "user" to db.jdbc.queryForList("SELECT * FROM user ORDER BY id"),
        "plan" to db.jdbc.queryForList("SELECT * FROM plan ORDER BY id"),
        "marker" to db.jdbc.queryForList("SELECT * FROM marker ORDER BY id"),
        "plan keys" to db.jdbc.queryForList("SELECT * FROM idempotency_key WHERE scope = 'CREATE_PLAN' ORDER BY id"),
    )

    private fun shouldHoldNoCompanionData(db: PlaceDb) {
        tables(db, LEGACY_TABLES).shouldBeEmpty()
        EMPTIED_TABLES.forEach { table -> withClue(table) { count(db, "SELECT COUNT(*) FROM $table") shouldBe 0L } }
        count(db, "SELECT COUNT(*) FROM idempotency_key WHERE scope IN ('CREATE_PARTY', 'CREATE_POST')") shouldBe 0L
    }

    private fun migrateSeeded(db: PlaceDb) {
        OldData(db).seed()
        val kept = keptRows(db)
        withClue("seeded plan rows") { kept.getValue("plan").size shouldBe 2 }

        db.migrate()

        succeeded(db) shouldBe true
        shouldHoldNoCompanionData(db)
        keptRows(db) shouldBe kept
    }

    private fun renamePostForeignKeys(db: PlaceDb) {
        (postForeignKeys(db, "party_id") + postForeignKeys(db, "plan_id")).forEach {
            db.jdbc.execute("ALTER TABLE post DROP FOREIGN KEY `$it`")
        }
        db.jdbc.execute(
            """ALTER TABLE post ADD CONSTRAINT fk_legacy_post_party_a FOREIGN KEY (party_id) REFERENCES party (id),
               ADD CONSTRAINT fk_legacy_post_party_b FOREIGN KEY (party_id) REFERENCES party (id)""",
        )
        postForeignKeys(db, "party_id").sorted() shouldBe listOf("fk_legacy_post_party_a", "fk_legacy_post_party_b")
        postForeignKeys(db, "plan_id").shouldBeEmpty()
    }

    private fun succeeded(db: PlaceDb): Boolean = db.jdbc.queryForObject(
        "SELECT success FROM flyway_schema_history WHERE version = ?", Boolean::class.java, companionVersion().toString(),
    ) ?: false

    /** Runs [sql] with foreign key checks off on one connection and returns the error message, or null. */
    private fun insertError(db: PlaceDb, sql: String, args: List<Any?>): String? =
        db.jdbc.execute(
            ConnectionCallback<String?> { connection ->
                connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 0") }
                try {
                    runCatching {
                        connection.prepareStatement(sql).use { statement ->
                            args.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
                            statement.executeUpdate()
                        }
                    }.exceptionOrNull()?.let { it.message ?: it.toString() }
                } finally {
                    connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 1") }
                }
            },
        )

    /**
     * [row] builds the parameters of one new row from its store id and tour id. Each call must give a row
     * no unique key collides with, so only the CHECK can reject it.
     */
    private fun shouldRejectBoth(db: PlaceDb, sql: String, constraint: String, row: (Long?, String?) -> List<Any?>) {
        withClue("$constraint, tour id only") { insertError(db, sql, row(null, TOUR_ID)).shouldBeNull() }
        withClue("$constraint, place only") { insertError(db, sql, row(PLACE_ID, null)).shouldBeNull() }
        val both = insertError(db, sql, row(PLACE_ID, TOUR_ID))
        withClue("$constraint, both") {
            both.shouldNotBeNull()
            both shouldContainIgnoringCase constraint
        }
    }

    private fun newUuid(): String = UUID.randomUUID().toString()

    init {
        given("AC1 지금 스키마에 옛 파티 데이터와 계정, 개인 계획서가 있을 때") {
            then("AC1 migration이 끝까지 돌고 옛 파티, 모집글, 신청, 멤버십, 채팅 행이 없으며 계정, 개인 계획서, 마커는 값까지 그대로다") {
                migrateSeeded(PlaceDb(target = previousVersion()))
            }
            then("AC1 post.party_id 외래 키가 다른 이름으로 둘이고 post.plan_id 외래 키가 없어도 같은 결과다") {
                val db = PlaceDb(target = previousVersion())
                renamePostForeignKeys(db)
                migrateSeeded(db)
            }
        }

        given("AC2 데이터가 없는 DB") {
            then("AC2 직전 버전의 빈 DB에서 migration이 끝까지 돈다") {
                val db = PlaceDb(target = previousVersion())
                db.migrate()
                succeeded(db) shouldBe true
                tables(db, NEW_TABLES).sorted() shouldBe NEW_TABLES.sorted()
            }
            then("AC2 아무것도 없는 DB에서 처음부터 끝까지 돈다") {
                val db = PlaceDb(target = companionVersion().toString())
                succeeded(db) shouldBe true
                tables(db, LEGACY_TABLES).shouldBeEmpty()
            }
        }

        given("AC3 migration 뒤 스키마") {
            then("AC3 옛 테이블 5개와 post.party_id, post.plan_id가 없고 일정, 정원, 여행지, 인원 수, 진행 상태가 모집글에 있다") {
                val db = PlaceDb()
                tables(db, LEGACY_TABLES).shouldBeEmpty()
                val postColumns = columns(db, "post")
                postColumns.filter { it in listOf("party_id", "plan_id") }.shouldBeEmpty()
                postColumns shouldContainAll POST_COLUMNS
                columns(db, "chat_room") shouldContainAll listOf("room_id", "uuid", "post_id")
            }
            then("AC3 멤버십, 신청, 계획서 사본, 채팅방의 부모는 모집글뿐이고 이들이 모집글을 가리키는 외래 키는 연쇄 삭제가 없다") {
                val db = PlaceDb()
                PARENTS.forEach { (table, expected) -> withClue(table) { parents(db, table) shouldBe expected } }
                cascadingCompanionKeys(db).shouldBeEmpty()
            }
            then("AC3 정해진 제약과 인덱스가 있고 옛 인덱스는 없다") {
                val db = PlaceDb()
                CONSTRAINTS.forEach { (table, names) -> withClue(table) { constraints(db, table) shouldContainAll names } }
                INDEXES.forEach { (table, names) -> withClue(table) { indexes(db, table) shouldContainAll names } }
                indexes(db, "post").filter { it in listOf("idx_post_created_at", "uk_post_party") }.shouldBeEmpty()
                db.jdbc.queryForList(
                    """SELECT COLUMN_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()
                       AND TABLE_NAME = 'post' AND INDEX_NAME = 'idx_post_hidden_created_at' ORDER BY SEQ_IN_INDEX""",
                    String::class.java,
                ) shouldBe listOf("hidden", "created_at")
            }
            then("AC3 장소 CHECK 셋이 상점과 관광공사 값을 함께 가진 행을 거절한다") {
                val db = PlaceDb()
                shouldRejectBoth(db, POST_INSERT, "chk_post_single_place") { place, tour ->
                    listOf(newUuid(), place, tour)
                }
                // One plan copy per post (uk_companion_plan_post): every plan row gets its own post id.
                var planPostId = PLAN_POST_ID_BASE
                shouldRejectBoth(db, PLAN_INSERT, "chk_companion_plan_single_place") { place, tour ->
                    planPostId += 1
                    listOf(newUuid(), planPostId, place, tour)
                }
                shouldRejectBoth(db, MARKER_INSERT, "chk_companion_plan_marker_single_place") { place, tour ->
                    listOf(newUuid(), place, tour)
                }
            }
        }

        given("AC17 이관 전 쓴 생성 멱등 키") {
            then("AC17 파티와 모집글 생성 키는 지워지고 계획서 생성 키는 남는다") {
                val db = PlaceDb(target = previousVersion())
                OldData(db).seed()
                db.migrate()
                count(db, "SELECT COUNT(*) FROM idempotency_key WHERE scope IN ('CREATE_PARTY', 'CREATE_POST')") shouldBe 0L
                count(db, "SELECT COUNT(*) FROM idempotency_key WHERE scope = 'CREATE_PLAN'") shouldBe 1L
            }
        }
    }

    private companion object {
        const val MIGRATION_PATTERN = "classpath*:db/migration/V*__companion_on_post.sql"
        const val TAG_LENGTH = 8
        const val HASH_LENGTH = 64
        const val TOUR_ID = "126508"
        const val PLACE_ID = 1L
        const val PLAN_POST_ID_BASE = 1000L
        val T0: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val T1: Instant = Instant.parse("2026-11-03T00:00:00Z")
        val LEGACY_TABLES = listOf("party", "user_party", "party_application", "party_plan", "party_plan_marker")
        val NEW_TABLES = listOf(
            "companion_member", "companion_application", "companion_plan", "companion_plan_marker",
            "chat_room", "chat_message", "chat_participant",
        )
        val EMPTIED_TABLES = listOf(
            "post", "comp_preference", "post_view_counts", "post_view_logs", "companion_member",
            "companion_application", "companion_plan", "companion_plan_marker", "chat_room", "chat_message",
            "chat_participant",
        )
        val POST_COLUMNS = listOf(
            "legacy_party_uuid", "hidden", "itin_start", "itin_finish", "destination", "joined", "capacity",
            "progress_status", "region_code", "place_id", "tour_content_id",
        )
        val PARENTS = mapOf(
            "companion_member" to setOf("post", "user"),
            "companion_application" to setOf("post", "user"),
            "companion_plan" to setOf("post", "region", "place"),
            "companion_plan_marker" to setOf("companion_plan", "place"),
            "chat_room" to setOf("post"),
            "chat_message" to setOf("chat_room", "user"),
            "chat_participant" to setOf("chat_room", "user"),
        )
        val CONSTRAINTS = mapOf(
            "post" to listOf("uk_post_legacy_party_uuid", "fk_post_region", "fk_post_place", "chk_post_single_place"),
            "companion_member" to listOf(
                "uk_companion_member_user_post", "fk_companion_member_post", "fk_companion_member_user",
            ),
            "companion_application" to listOf("fk_companion_application_post", "fk_companion_application_applicant"),
            "companion_plan" to listOf(
                "uk_companion_plan_uuid", "uk_companion_plan_post", "fk_companion_plan_post",
                "fk_companion_plan_region", "fk_companion_plan_place", "chk_companion_plan_single_place",
            ),
            "companion_plan_marker" to listOf(
                "uk_companion_plan_marker_uuid", "fk_companion_plan_marker_plan", "fk_companion_plan_marker_place",
                "chk_companion_plan_marker_single_place",
            ),
            "chat_room" to listOf("uk_chat_room_uuid", "uk_chat_room_post", "fk_chat_room_post"),
        )
        val INDEXES = mapOf(
            "post" to listOf("idx_post_hidden_created_at"),
            "companion_member" to listOf("idx_companion_member_post_user"),
            "companion_application" to listOf(
                "idx_companion_application_post_status", "idx_companion_application_applicant_post",
            ),
            "companion_plan_marker" to listOf("idx_companion_plan_marker_plan_day_idx"),
        )
        const val POST_INSERT = """INSERT INTO post (uuid, title, content, author_id, legacy_party_uuid, itin_start,
            itin_finish, destination, joined, capacity, place_id, tour_content_id)
            VALUES (?, 't', 'c', 1, UUID(), NOW(), NOW(), 'd', 1, 2, ?, ?)"""
        const val PLAN_INSERT = """INSERT INTO companion_plan (uuid, post_id, title, destination, center_lat, center_lng,
            place_id, tour_content_id) VALUES (?, ?, 't', 'd', 37.5, 127.0, ?, ?)"""
        const val MARKER_INSERT = """INSERT INTO companion_plan_marker (uuid, companion_plan_id, lat, lng, date, day_num,
            idx, place, place_id, tour_content_id) VALUES (?, 1, 37.5, 127.0, NOW(), 1, 0, 'p', ?, ?)"""
    }
}
```

## Questions

None.
