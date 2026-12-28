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
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * Migration V66 adding the seven designer preference values on a database whose members and posts
 * already use existing values (AC7), and when one or all new values already exist (AC8).
 */
class DesignerPreferenceMigrationAcceptanceDockerTest : BehaviorSpec() {
    private data class Seed(val db: PlaceDb, val memberUuid: String, val postUuid: String)

    init {
        given("AC7 기존 선호 값을 쓰는 회원과 모집글이 있는 DB") {
            then("AC7 회원, 모집글, 두 선호 행과 옛 값이 그대로다") { oldRowsStay() }
            then("AC7 새 값 7개만 생긴다") { sevenValuesAppear() }
            then("AC7 최신 migration 뒤 DB 값 목록과 서버 값 목록이 중복 없이 같다") { serverAndDatabaseAgree() }
        }
        given("AC8 새 값이 이미 들어 있는 DB") {
            then("AC8 PERSONALITY ACTIVE가 참조와 함께 이미 있어도 실패하지 않고 값마다 한 행만 있다") {
                existingValueIsKept("PERSONALITY", "ACTIVE")
            }
            then("AC8 ETC NOT_DRINK가 참조와 함께 이미 있어도 실패하지 않고 값마다 한 행만 있다") {
                existingValueIsKept("ETC", "NOT_DRINK")
            }
            then("AC8 새 값 7개가 모두 참조와 함께 이미 있어도 실패하지 않고 값마다 한 행만 있다") {
                allNewValuesAlreadyExist()
            }
        }
    }

    private fun oldDatabase(): Seed {
        val db = PlaceDb(PRE_MIGRATION_VERSION)
        val member = UUID.randomUUID().toString()
        val post = UUID.randomUUID().toString()
        val now = Timestamp.from(Instant.parse("2026-12-28T00:00:00Z"))
        db.jdbc.update(
            """INSERT INTO user (uuid, email, nickname, auth_provider, external_id, role)
               VALUES (?, NULL, ?, 'KAKAO', ?, 'USER')""",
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
        return Seed(db, member, post)
    }

    private fun linkExistingValue(seed: Seed, type: String, name: String) {
        seed.db.jdbc.update(
            """INSERT INTO user_preference (user_id, preference_id)
               SELECT u.id, p.id FROM user u, preference p WHERE u.uuid = ? AND p.type = ? AND p.name = ?""",
            seed.memberUuid, type, name,
        )
        seed.db.jdbc.update(
            """INSERT INTO comp_preference (post_id, preference_id)
               SELECT o.id, p.id FROM post o, preference p WHERE o.uuid = ? AND p.type = ? AND p.name = ?""",
            seed.postUuid, type, name,
        )
    }

    private fun rows(db: PlaceDb, table: String): List<Map<String, Any?>> =
        db.jdbc.queryForList("SELECT * FROM $table ORDER BY id")

    /** Every stored value as "TYPE NAME", duplicates included. */
    private fun values(db: PlaceDb): List<String> =
        db.jdbc.queryForList("SELECT CONCAT(type, ' ', name) FROM preference", String::class.java)

    private fun serverValues(): List<String> =
        Gender.entries.map { "GENDER ${it.name}" } +
            Age.entries.map { "AGE ${it.name}" } +
            Personality.entries.map { "PERSONALITY ${it.name}" } +
            TravelStyle.entries.map { "TRAVEL_STYLE ${it.name}" } +
            Diet.entries.map { "DIET ${it.name}" } +
            Etc.entries.map { "ETC ${it.name}" }

    private fun oldRowsStay() {
        val db = oldDatabase().db
        val before = USING_TABLES.associateWith { rows(db, it) }
        val oldValues = rows(db, "preference")
        before.forEach { (table, rows) -> withClue(table) { rows.shouldNotBeEmpty() } }

        db.migrate(MIGRATION_VERSION)

        before.forEach { (table, rows) -> withClue(table) { rows(db, table) shouldBe rows } }
        rows(db, "preference") shouldContainAll oldValues
        rows(db, "preference").size shouldBe oldValues.size + NEW_VALUES.size
    }

    private fun sevenValuesAppear() {
        val db = oldDatabase().db
        val before = values(db)

        db.migrate(MIGRATION_VERSION)

        values(db) shouldContainExactlyInAnyOrder before + NEW_VALUES
    }

    private fun serverAndDatabaseAgree() {
        val db = oldDatabase().db

        db.migrate()

        val server = serverValues()
        val stored = values(db)
        stored shouldContainExactlyInAnyOrder server
        stored.size shouldBe stored.toSet().size
        server shouldContainAll NEW_VALUES
    }

    private fun existingValueIsKept(type: String, name: String) {
        val seed = oldDatabase()
        val db = seed.db
        val before = values(db)
        db.jdbc.update("INSERT INTO preference (type, name) VALUES (?, ?)", type, name)
        linkExistingValue(seed, type, name)
        val added = rows(db, "preference").single { it["type"] == type && it["name"] == name }
        val beforeLinks = LINK_TABLES.associateWith { rows(db, it) }

        db.migrate(MIGRATION_VERSION)

        values(db) shouldContainExactlyInAnyOrder before + NEW_VALUES
        rows(db, "preference") shouldContainAll listOf(added)
        beforeLinks.forEach { (table, rows) -> withClue(table) { rows(db, table) shouldBe rows } }
    }

    private fun allNewValuesAlreadyExist() {
        val seed = oldDatabase()
        val db = seed.db
        val before = values(db)
        NEW_PAIRS.forEach { (type, name) ->
            db.jdbc.update("INSERT INTO preference (type, name) VALUES (?, ?)", type, name)
            linkExistingValue(seed, type, name)
        }
        val added = rows(db, "preference").filter { "${it["type"]} ${it["name"]}" in NEW_VALUES }
        val beforeLinks = LINK_TABLES.associateWith { rows(db, it) }

        db.migrate(MIGRATION_VERSION)

        values(db) shouldContainExactlyInAnyOrder before + NEW_VALUES
        rows(db, "preference") shouldContainAll added
        beforeLinks.forEach { (table, rows) -> withClue(table) { rows(db, table) shouldBe rows } }
    }

    companion object {
        private const val PRE_MIGRATION_VERSION = "65"
        private const val MIGRATION_VERSION = "66"
        private const val NICKNAME_TAIL = 8
        private val USING_TABLES = listOf("user", "post", "user_preference", "comp_preference")
        private val LINK_TABLES = listOf("user_preference", "comp_preference")
        private val NEW_PAIRS = listOf(
            "PERSONALITY" to "ACTIVE",
            "PERSONALITY" to "HUMOROUS",
            "PERSONALITY" to "SERIOUS",
            "PERSONALITY" to "INDEPENDENT",
            "PERSONALITY" to "ORGANIZED",
            "PERSONALITY" to "SPONTANEOUS",
            "ETC" to "NOT_DRINK",
        )
        private val NEW_VALUES = NEW_PAIRS.map { (type, name) -> "$type $name" }
    }
}
