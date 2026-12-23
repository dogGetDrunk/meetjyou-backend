package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.support.PlaceDb
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * The migration to the visibility and the single status on MySQL (AC21): every stored post becomes public,
 * its two old state columns become one, and nothing else of the row changes. The H2 schema comes from the
 * entities, so only MySQL runs it.
 */
class PostVisibilityMigrationAcceptanceDockerTest : BehaviorSpec() {

    /** One stored post before the migration and the status it must have afterwards. */
    private class Stored(
        val title: String,
        val status: String,
        val progress: String,
        val expected: String,
        val hidden: Boolean = false,
    )

    init {
        given("AC21 여러 상태의 모집글이 있는 이관 전 DB") {
            then("AC21 완료는 완료로, 나머지는 원래 모집 상태로 옮겨진다") { movesStatus() }
            then("AC21 모두 공개가 되고 옛 완료 칸이 없다") { allPublic() }
            then("AC21 다른 칸의 값과 모집글 수는 그대로다") { keepsTheRest() }
        }
        given("AC21 모집글이 없는 DB") {
            then("AC21 이관이 끝까지 돌고 옛 완료 칸이 없다") {
                val db = PlaceDb(target = previousVersion())
                migrate(db)
                columns(db) shouldNotContain OLD_COLUMN
                columns(db) shouldContain NEW_COLUMN
            }
        }
    }

    private fun version(): Int {
        val resources = PathMatchingResourcePatternResolver().getResources(MIGRATION_PATTERN)
        val name = resources.singleOrNull()?.filename ?: error("no single migration matching $MIGRATION_PATTERN")
        return name.removePrefix("V").substringBefore("__").toInt()
    }

    private fun previousVersion(): String = (version() - 1).toString()

    private fun migrate(db: PlaceDb) {
        val version = version().toString()
        db.migrate(target = version)
        db.jdbc.queryForObject(
            "SELECT success FROM flyway_schema_history WHERE version = ?", Boolean::class.java, version,
        ) shouldBe true
    }

    private fun seeded(): PlaceDb {
        val db = PlaceDb(target = previousVersion())
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        db.jdbc.update(
            """INSERT INTO user (uuid, email, nickname, auth_provider, external_id, role)
               VALUES (?, NULL, ?, 'KAKAO', ?, 'USER')""",
            UUID.randomUUID().toString(), tag, tag,
        )
        val author = db.jdbc.queryForObject("SELECT id FROM user WHERE nickname = ?", Long::class.java, tag)
            ?: error("no user row")
        STORED.forEach { insert(db, it, author) }
        return db
    }

    private fun insert(db: PlaceDb, post: Stored, author: Long) {
        db.jdbc.update(
            """INSERT INTO post (uuid, title, content, author_id, legacy_party_uuid, itin_start, itin_finish,
               destination, joined, capacity, created_at, last_edited_at, hidden, is_plan_public, status,
               progress_status) VALUES (?, ?, '본문', ?, ?, ?, ?, '제주', 2, 4, ?, ?, ?, TRUE, ?, ?)""",
            UUID.randomUUID().toString(), post.title, author, UUID.randomUUID().toString(), at(START), at(FINISH),
            at(CREATED), at(EDITED), post.hidden, post.status, post.progress,
        )
    }

    private fun at(instant: Instant): Timestamp = Timestamp.from(instant)

    private fun columns(db: PlaceDb): List<String> = db.jdbc.queryForList(
        """SELECT LOWER(COLUMN_NAME) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'post'""",
        String::class.java,
    )

    private fun movesStatus() {
        val db = seeded()

        migrate(db)

        val moved = db.jdbc.queryForList("SELECT title, status FROM post")
            .associate { it["title"].toString() to it["status"].toString() }
        moved shouldBe STORED.associate { it.title to it.expected }
    }

    private fun allPublic() {
        val db = seeded()

        migrate(db)

        val public = db.jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE is_public = TRUE", Long::class.java)
        public shouldBe STORED.size.toLong()
        columns(db) shouldNotContain OLD_COLUMN
    }

    /** Every row without the columns this migration is about. */
    private fun untouched(db: PlaceDb): List<Map<String, Any?>> =
        db.jdbc.queryForList("SELECT * FROM post ORDER BY id").map { row ->
            row.entries.associate { (name, value) -> name.lowercase() to value } - MIGRATED_COLUMNS
        }

    private fun keepsTheRest() {
        val db = seeded()
        val before = untouched(db)
        before.size shouldBe STORED.size

        migrate(db)

        untouched(db) shouldBe before
    }

    private companion object {
        const val MIGRATION_PATTERN = "classpath*:db/migration/V*__post_visibility_and_single_status.sql"
        const val TAG_LENGTH = 8
        const val OLD_COLUMN = "progress_status"
        const val NEW_COLUMN = "is_public"
        const val RECRUITING = "RECRUITING"
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val COMPLETED = "COMPLETED"
        const val PLANNING = "PLANNING"
        const val ONGOING = "ONGOING"
        val MIGRATED_COLUMNS = setOf("status", OLD_COLUMN, NEW_COLUMN)
        val START: Instant = Instant.parse("2026-12-28T00:00:00Z")
        val FINISH: Instant = Instant.parse("2026-12-30T00:00:00Z")
        val CREATED: Instant = Instant.parse("2026-12-01T00:00:00Z")
        val EDITED: Instant = Instant.parse("2026-12-02T00:00:00Z")
        val STORED = listOf(
            Stored("모집 중", RECRUITING, PLANNING, RECRUITING),
            Stored("모집 마감", CLOSED, PLANNING, CLOSED),
            Stored("완료", CLOSED, COMPLETED, COMPLETED),
            Stored("모집 중인데 완료", RECRUITING, COMPLETED, COMPLETED),
            Stored("진행 중이고 모집 중", RECRUITING, ONGOING, RECRUITING),
            Stored("진행 중이고 모집 마감", CLOSED, ONGOING, CLOSED),
            Stored("숨은 초안", RECRUITING, PLANNING, RECRUITING, hidden = true),
        )
    }
}
