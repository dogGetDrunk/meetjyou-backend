package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.support.PlaceDb
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import java.sql.SQLException
import java.util.UUID

private const val CHECK_CONSTRAINT_VIOLATED = 3819
private const val DUPLICATE_ENTRY = 1062
private const val FK_PARENT_ROW_MISSING = 1452
private const val FK_ROW_IS_REFERENCED = 1451
private const val MISSING_ID = 999_999_999L
private const val TOUR_CONTENT_ID = "126508"

/**
 * V60 adds the party's own plan as two tables (`party_plan`, `party_plan_marker`). H2 builds its schema
 * from the entities, so only MySQL shows that the migration itself holds the rules the code relies on:
 * one plan per party, one place source per row, no orphan rows and no cascading delete.
 * It is an expand step: the old link columns stay until a later migration drops them.
 */
class CompanionPlanSchemaDockerTest : BehaviorSpec() {

    init {
        given("V60을 적용하면") {
            val db = PlaceDb()
            val rows = Rows(db)

            then("옛 연결 칸(party.plan_id, post.plan_id, party.plan_snapshot)은 아직 남아 있다") {
                val columns = db.jdbc.queryForList(
                    """SELECT CONCAT(table_name, '.', column_name) FROM information_schema.columns
                       WHERE table_schema = DATABASE() AND table_name IN ('party', 'post')""",
                    String::class.java,
                ).map { it.lowercase() }
                columns shouldContainAll listOf("party.plan_id", "post.plan_id", "party.plan_snapshot")
            }
            then("한 파티에 두 번째 계획서는 중복(1062)") {
                val partyId = rows.insertParty()
                rows.insertCompanionPlan(partyId)
                errorCodeOf(shouldThrowAny { rows.insertCompanionPlan(partyId) }) shouldBe DUPLICATE_ENTRY
            }
            then("없는 파티의 계획서와 없는 계획서의 장소는 FK 위반(1452)") {
                errorCodeOf(shouldThrowAny { rows.insertCompanionPlan(MISSING_ID) }) shouldBe FK_PARENT_ROW_MISSING
                errorCodeOf(shouldThrowAny { rows.insertMarker(MISSING_ID) }) shouldBe FK_PARENT_ROW_MISSING
            }
            then("가게와 관광공사 id를 함께 넣으면 계획서와 장소 모두 CHECK 위반(3819)") {
                val storeId = rows.insertPlace()
                val planError = shouldThrowAny { rows.insertCompanionPlan(rows.insertParty(), storeId, TOUR_CONTENT_ID) }
                errorCodeOf(planError) shouldBe CHECK_CONSTRAINT_VIOLATED
                val planId = rows.insertCompanionPlan(rows.insertParty())
                val markerError = shouldThrowAny { rows.insertMarker(planId, storeId, TOUR_CONTENT_ID) }
                errorCodeOf(markerError) shouldBe CHECK_CONSTRAINT_VIOLATED
                rows.insertMarker(planId, storeId, null)
                rows.insertMarker(planId, null, TOUR_CONTENT_ID)
            }
            then("계획서나 장소가 남은 파티와 계획서는 지울 수 없다(1451): 삭제 순서는 장소, 계획서, 파티") {
                val partyId = rows.insertParty()
                val planId = rows.insertCompanionPlan(partyId)
                rows.insertMarker(planId)
                errorCodeOf(shouldThrowAny { db.jdbc.update("DELETE FROM party_plan WHERE id = ?", planId) }) shouldBe
                    FK_ROW_IS_REFERENCED
                errorCodeOf(shouldThrowAny { db.jdbc.update("DELETE FROM party WHERE id = ?", partyId) }) shouldBe
                    FK_ROW_IS_REFERENCED
                db.jdbc.update("DELETE FROM party_plan_marker WHERE party_plan_id = ?", planId)
                db.jdbc.update("DELETE FROM party_plan WHERE id = ?", planId)
                db.jdbc.update("DELETE FROM party WHERE id = ?", partyId) shouldBe 1
            }
        }
    }

    private fun errorCodeOf(error: Throwable): Int? =
        generateSequence(error) { it.cause }.filterIsInstance<SQLException>().firstOrNull()?.errorCode

    /** Minimal rows: only the NOT NULL columns of each table, plus the two place columns under test. */
    private class Rows(private val db: PlaceDb) {

        fun insertParty(): Long {
            val uuid = UUID.randomUUID().toString()
            db.jdbc.update(
                """INSERT INTO party (uuid, itin_start, itin_finish, destination, joined, capacity, name)
                   VALUES (?, NOW(), NOW(), '자유', 1, 4, '파티')""",
                uuid,
            )
            return idOf("party", uuid)
        }

        fun insertCompanionPlan(partyId: Long, placeId: Long? = null, tourContentId: String? = null): Long {
            val uuid = UUID.randomUUID().toString()
            db.jdbc.update(
                """INSERT INTO party_plan (uuid, party_id, title, destination, center_lat, center_lng,
                                           place_id, tour_content_id)
                   VALUES (?, ?, '계획', '자유', 37.0, 127.0, ?, ?)""",
                uuid, partyId, placeId, tourContentId,
            )
            return idOf("party_plan", uuid)
        }

        fun insertMarker(companionPlanId: Long, placeId: Long? = null, tourContentId: String? = null) {
            db.jdbc.update(
                """INSERT INTO party_plan_marker (uuid, party_plan_id, lat, lng, date, day_num, idx, place,
                                                  place_id, tour_content_id)
                   VALUES (?, ?, 37.0, 127.0, NOW(), 1, 0, '자유', ?, ?)""",
                UUID.randomUUID().toString(), companionPlanId, placeId, tourContentId,
            )
        }

        fun insertPlace(): Long {
            val key = UUID.randomUUID().toString().take(20)
            db.jdbc.update(
                """INSERT INTO place (source, source_key, name, search_name, category_code, category_name,
                                      region_code, road_address, lat, lng, active)
                   VALUES ('SBIZ', ?, '가게', '가게', 'I21201', '카페', '11', '도로명', 37.5, 127.0, 1)""",
                key,
            )
            return db.jdbc.queryForObject("SELECT id FROM place WHERE source_key = ?", Long::class.java, key) ?: 0L
        }

        private fun idOf(table: String, uuid: String): Long =
            db.jdbc.queryForObject("SELECT id FROM $table WHERE uuid = ?", Long::class.java, uuid) ?: 0L
    }
}
