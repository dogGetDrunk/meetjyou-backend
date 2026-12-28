package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Diet
import com.dogGetDrunk.meetjyou.preference.Etc
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.TravelStyle
import com.dogGetDrunk.meetjyou.support.PlaceDb
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * The migration that adds the two preference values, run on a database whose members and posts already use
 * every old value (AC19): their rows stay as they are, exactly two values appear, and the stored values
 * equal the server's.
 */
class PreferenceOptionMigrationAcceptanceDockerTest : BehaviorSpec() {
    init {
        given("AC19 옛 선호 값을 쓰는 회원과 모집글이 있는 DB") {
            then("AC19 회원, 모집글, 두 선호 행과 옛 값이 그대로다") { oldRowsStay() }
            then("AC19 식사습관 '기타'와 기타 '비흡연자' 두 값만 생긴다") { twoValuesAppear() }
            then("AC19 서버 값 목록과 DB 값 목록이 같다") { serverAndDatabaseAgree() }
        }
        given("AC19 새 값 하나가 이미 있는 DB") {
            then("AC19 migration이 실패하지 않고 값이 하나씩만 있다") { existingValueIsKept() }
        }
    }

    private fun version(): Int {
        val name = PathMatchingResourcePatternResolver().getResources(MIGRATION).singleOrNull()?.filename
            ?: error("no single migration matching $MIGRATION")
        return name.removePrefix("V").substringBefore("__").toInt()
    }

    /** A database one version before the new values, with one member and one post holding every old value. */
    private fun oldDatabase(): PlaceDb {
        val db = PlaceDb((version() - 1).toString())
        val member = UUID.randomUUID().toString()
        val post = UUID.randomUUID().toString()
        val now = Timestamp.from(Instant.parse("2026-12-01T00:00:00Z"))
        db.jdbc.update(
            "INSERT INTO user (uuid, email, nickname, auth_provider, external_id, role) VALUES (?, NULL, ?, 'KAKAO', ?, 'USER')",
            member, "m${member.take(NICKNAME_TAIL)}", member,
        )
        db.jdbc.update(
            """INSERT INTO post (uuid, legacy_party_uuid, title, content, author_id, itin_start, itin_finish,
               destination, joined, capacity, created_at, last_edited_at)
               SELECT ?, ?, '모집글', '본문', id, ?, ?, '제주', 1, 4, ?, ? FROM user WHERE uuid = ?""",
            post, UUID.randomUUID().toString(), now, now, now, now, member,
        )
        db.jdbc.update(
            """INSERT INTO user_preference (user_id, preference_id)
               SELECT u.id, p.id FROM user u CROSS JOIN preference p WHERE u.uuid = ? ORDER BY p.id""",
            member,
        )
        db.jdbc.update(
            """INSERT INTO comp_preference (post_id, preference_id)
               SELECT o.id, p.id FROM post o CROSS JOIN preference p WHERE o.uuid = ? ORDER BY p.id""",
            post,
        )
        return db
    }

    private fun migrate(db: PlaceDb) = db.migrate(version().toString())

    private fun rows(db: PlaceDb, table: String): List<Map<String, Any?>> =
        db.jdbc.queryForList("SELECT * FROM $table ORDER BY id")

    /** Every stored value as "TYPE NAME", duplicates included. */
    private fun values(db: PlaceDb): List<String> =
        db.jdbc.queryForList("SELECT CONCAT(type, ' ', name) FROM preference", String::class.java)

    private fun oldRowsStay() {
        val db = oldDatabase()
        val before = USING_TABLES.associateWith { rows(db, it) }
        val oldValues = rows(db, "preference")
        before.forEach { (table, rows) -> withClue(table) { rows.shouldNotBeEmpty() } }

        migrate(db)

        before.forEach { (table, rows) -> withClue(table) { rows(db, table) shouldBe rows } }
        rows(db, "preference") shouldContainAll oldValues
    }

    private fun twoValuesAppear() {
        val db = oldDatabase()
        val before = values(db)

        migrate(db)

        values(db) shouldContainExactlyInAnyOrder before + NEW_VALUES
    }

    private fun serverAndDatabaseAgree() {
        val db = oldDatabase()

        db.migrate()

        val server = Gender.entries.map { "GENDER ${it.name}" } + Age.entries.map { "AGE ${it.name}" } +
            Personality.entries.map { "PERSONALITY ${it.name}" } +
            TravelStyle.entries.map { "TRAVEL_STYLE ${it.name}" } +
            Diet.entries.map { "DIET ${it.name}" } + Etc.entries.map { "ETC ${it.name}" }
        values(db) shouldContainExactlyInAnyOrder server
        server shouldContainAll NEW_VALUES
    }

    private fun existingValueIsKept() {
        val db = oldDatabase()
        val before = values(db)
        db.jdbc.update("INSERT INTO preference (type, name) VALUES ('DIET', 'OTHER')")
        val added = rows(db, "preference").single { it["type"] == "DIET" && it["name"] == "OTHER" }

        migrate(db)

        values(db) shouldContainExactlyInAnyOrder before + NEW_VALUES
        rows(db, "preference") shouldContainAll listOf(added)
    }

    companion object {
        private const val MIGRATION = "classpath*:db/migration/V*__add_preference_options.sql"
        private const val NICKNAME_TAIL = 8
        private val USING_TABLES = listOf("user", "post", "user_preference", "comp_preference")
        private val NEW_VALUES = listOf("DIET OTHER", "ETC NOT_SMOKE")
    }
}
