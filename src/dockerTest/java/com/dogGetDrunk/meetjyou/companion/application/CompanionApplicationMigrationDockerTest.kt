package com.dogGetDrunk.meetjyou.companion.application

import com.dogGetDrunk.meetjyou.support.PlaceDb
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import org.springframework.core.io.ClassPathResource
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * V55 drops the unused table that held the name since the initial schema; V56 moves applications out
 * of user_party. The copy, the join-time rewrite and the column drop exist
 * only in the MySQL schema (the H2 test schema is generated from entities and never runs Flyway).
 * MySQL DDL commits implicitly, so a failed run is repaired and run again: the second scene replays
 * every step before the column drop, then lets Flyway run the whole file, and expects the same result.
 */
class CompanionApplicationMigrationDockerTest : BehaviorSpec() {

    private class Scene(val db: PlaceDb) {
        val partyId: Long = insertParty()
        val host = member("HOST", "JOINED", T0, T0)
        val pending = member("MEMBER", "PENDING", T1, T1, note = "같이 가요", hostRead = false, applicantRead = true)
        val rejected = member("MEMBER", "REJECTED", T2, T3, applicantRead = false)
        val joined = member("MEMBER", "JOINED", T4, T5, note = "저도요", applicantRead = false)
        val left = member("MEMBER", "LEFT", T6, T7)
        val banned = member("MEMBER", "BANNED", T6, T8)

        private fun insertUser(): Long {
            db.jdbc.update(
                "INSERT INTO user (uuid, email, nickname, auth_provider, external_id, role) VALUES (?, NULL, ?, 'KAKAO', ?, 'USER')",
                UUID.randomUUID().toString(), "u${UUID.randomUUID().toString().take(TAG_LENGTH)}", UUID.randomUUID().toString(),
            )
            return db.jdbc.queryForObject("SELECT MAX(id) FROM user", Long::class.java) ?: error("no user")
        }

        private fun insertParty(): Long {
            db.jdbc.update(
                """INSERT INTO party (uuid, itin_start, itin_finish, destination, joined, capacity, name)
                   VALUES (?, NOW(), NOW(), '자유', 2, 4, '파티')""",
                UUID.randomUUID().toString(),
            )
            return db.jdbc.queryForObject("SELECT MAX(id) FROM party", Long::class.java) ?: error("no party")
        }

        @Suppress("LongParameterList") // One column per argument of the old user_party row.
        private fun member(
            role: String, status: String, joinedAt: Instant, changedAt: Instant,
            note: String? = null, hostRead: Boolean = true, applicantRead: Boolean = true,
        ): Long {
            val userId = insertUser()
            db.jdbc.update(
                """INSERT INTO user_party (role, joined_at, member_status, party_id, user_id, status_changed_at,
                                           application_note, host_read, applicant_read)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                role, Timestamp.from(joinedAt), status, partyId, userId, Timestamp.from(changedAt),
                note, hostRead, applicantRead,
            )
            return userId
        }

        /** status|note|applied_at|status_changed_at|host_read|applicant_read per application of [userId]. */
        fun applications(userId: Long): List<String> = db.jdbc.query(
            """SELECT status, note, applied_at, status_changed_at, host_read, applicant_read
               FROM party_application WHERE party_id = ? AND applicant_id = ? ORDER BY id""",
            { rs, _ ->
                listOf(
                    rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getTimestamp(4).toInstant(),
                    rs.getBoolean(5), rs.getBoolean(6),
                ).joinToString("|")
            },
            partyId, userId,
        )

        fun membership(userId: Long): String? = db.jdbc.query(
            "SELECT member_status, joined_at FROM user_party WHERE party_id = ? AND user_id = ?",
            { rs, _ -> "${rs.getString(1)}|${rs.getTimestamp(2).toInstant()}" },
            partyId, userId,
        ).singleOrNull()

        fun count(sql: String): Int = db.jdbc.queryForObject(sql, Int::class.java, partyId) ?: -1
    }

    private fun row(status: String, note: String?, applied: Instant, changed: Instant, hostRead: Boolean, applicantRead: Boolean) =
        listOf(status, note, applied, changed, hostRead, applicantRead).joinToString("|")

    private fun shouldBeSplit(scene: Scene) {
        scene.applications(scene.host) shouldBe emptyList()
        scene.applications(scene.pending) shouldBe listOf(row("PENDING", "같이 가요", T1, T1, false, true))
        scene.applications(scene.rejected) shouldBe listOf(row("REJECTED", null, T2, T3, true, false))
        // Accepted applications are copied so the sent list and a member's appliedAt keep them.
        scene.applications(scene.joined) shouldBe listOf(row("ACCEPTED", "저도요", T4, T5, true, false))
        scene.applications(scene.left) shouldBe listOf(row("ACCEPTED", null, T6, T7, true, true))
        scene.applications(scene.banned) shouldBe listOf(row("ACCEPTED", null, T6, T8, true, true))

        scene.membership(scene.host) shouldBe "JOINED|$T0"
        // A current member's join time becomes its acceptance time.
        scene.membership(scene.joined) shouldBe "JOINED|$T5"
        scene.membership(scene.left) shouldBe "LEFT|$T6"
        scene.membership(scene.banned) shouldBe "BANNED|$T6"
        scene.membership(scene.pending) shouldBe null
        scene.membership(scene.rejected) shouldBe null
        scene.count("SELECT COUNT(*) FROM party_application WHERE party_id = ?") shouldBe ACCEPTED_AND_OPEN_ROWS
    }

    private fun droppedColumns(db: PlaceDb): List<String> = db.jdbc.queryForList(
        """SELECT column_name FROM information_schema.columns
           WHERE table_schema = DATABASE() AND table_name = 'user_party'
             AND column_name IN ('application_note', 'host_read', 'applicant_read')""",
        String::class.java,
    )

    /** Every statement of V56 but the final column drop, as a failed run could have left them applied. */
    private fun stepsBeforeColumnDrop(): List<String> {
        val sql = ClassPathResource(V56_SCRIPT).inputStream.bufferedReader().readText()
            .lines()
            .filterNot { it.trimStart().startsWith("--") }
            .joinToString("\n")
        return sql.split(";").map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("ALTER TABLE user_party") }
    }

    private fun columnsOf(db: PlaceDb, table: String): List<String> = db.jdbc.queryForList(
        """SELECT column_name FROM information_schema.columns
           WHERE table_schema = DATABASE() AND table_name = ? ORDER BY ordinal_position""",
        String::class.java, table,
    )

    init {
        given("초기 스키마의 쓰지 않는 party_application 테이블이 있는 V54 DB에") {
            `when`("V55를 적용하면") {
                then("옛 테이블이 사라진다") {
                    val db = PlaceDb(target = VERSION_BEFORE_DROP)
                    columnsOf(db, "party_application") shouldBe OLD_COLUMNS

                    db.migrate(VERSION_BEFORE)

                    columnsOf(db, "party_application") shouldBe emptyList()
                }
            }
        }

        given("V55 DB에 파티장, 대기, 거절, 가입, 탈퇴, 강퇴 행이 있을 때") {
            `when`("V56을 적용하면") {
                then("신청은 party_application으로 옮겨지고 user_party에는 멤버십만 남는다") {
                    val scene = Scene(PlaceDb(target = VERSION_BEFORE))

                    scene.db.migrate(VERSION_SPLIT)

                    shouldBeSplit(scene)
                    droppedColumns(scene.db) shouldBe emptyList()
                    columnsOf(scene.db, "party_application") shouldBe NEW_COLUMNS
                }
            }

            `when`("칼럼 삭제 전 단계까지 두 번 실행된 뒤 Flyway가 V56 전체를 다시 실행하면") {
                then("행이 중복되지 않고 한 번 실행한 것과 같다") {
                    val scene = Scene(PlaceDb(target = VERSION_BEFORE))
                    repeat(2) { stepsBeforeColumnDrop().forEach { scene.db.jdbc.execute(it) } }

                    scene.db.migrate(VERSION_SPLIT)

                    shouldBeSplit(scene)
                    droppedColumns(scene.db) shouldBe emptyList()
                }
            }
        }
    }

    private companion object {
        const val VERSION_BEFORE_DROP = "54"
        const val VERSION_BEFORE = "55"
        const val VERSION_SPLIT = "56"
        const val V56_SCRIPT = "db/migration/V56__split_party_application.sql"
        const val TAG_LENGTH = 8
        val NEW_COLUMNS = listOf(
            "id", "party_id", "applicant_id", "status", "note", "applied_at", "status_changed_at", "host_read",
            "applicant_read",
        )
        val OLD_COLUMNS = listOf("id", "title", "body", "status", "created_at", "party_id", "user_id")
        const val ACCEPTED_AND_OPEN_ROWS = 5
        val T0: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val T1: Instant = Instant.parse("2026-11-02T00:00:00Z")
        val T2: Instant = Instant.parse("2026-11-03T00:00:00Z")
        val T3: Instant = Instant.parse("2026-11-04T00:00:00Z")
        val T4: Instant = Instant.parse("2026-11-05T00:00:00Z")
        val T5: Instant = Instant.parse("2026-11-06T00:00:00Z")
        val T6: Instant = Instant.parse("2026-11-07T00:00:00Z")
        val T7: Instant = Instant.parse("2026-11-08T00:00:00Z")
        val T8: Instant = Instant.parse("2026-11-09T00:00:00Z")
    }
}
