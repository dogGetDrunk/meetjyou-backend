package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.support.PlaceDb
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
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
 * A companion's own plan copy is two tables (`companion_plan`, `companion_plan_marker`). H2 builds its schema
 * from the entities, so only MySQL shows that the migration itself holds the rules the code relies on:
 * one plan per post, one place source per row, no orphan rows and no cascading delete.
 */
class CompanionPlanSchemaDockerTest : BehaviorSpec() {

    init {
        given("Flyway로 만든 스키마에서") {
            val db = PlaceDb()
            val rows = Rows(db)

            then("모집글에는 계획서 연결 칸이 없다: 사본이 모집글을 가리킨다") {
                val columns = db.jdbc.queryForList(
                    """SELECT CONCAT(table_name, '.', column_name) FROM information_schema.columns
                       WHERE table_schema = DATABASE() AND table_name IN ('post', 'companion_plan')""",
                    String::class.java,
                ).map { it.lowercase() }
                columns shouldContain "companion_plan.post_id"
                columns shouldNotContain "post.plan_id"
            }
            then("한 모집글에 두 번째 계획서는 중복(1062)") {
                val postId = rows.insertPost()
                rows.insertCompanionPlan(postId)
                errorCodeOf(shouldThrowAny { rows.insertCompanionPlan(postId) }) shouldBe DUPLICATE_ENTRY
            }
            then("없는 모집글의 계획서와 없는 계획서의 장소는 FK 위반(1452)") {
                errorCodeOf(shouldThrowAny { rows.insertCompanionPlan(MISSING_ID) }) shouldBe FK_PARENT_ROW_MISSING
                errorCodeOf(shouldThrowAny { rows.insertMarker(MISSING_ID) }) shouldBe FK_PARENT_ROW_MISSING
            }
            then("가게와 관광공사 id를 함께 넣으면 계획서와 장소 모두 CHECK 위반(3819)") {
                val storeId = rows.insertPlace()
                val planError = shouldThrowAny { rows.insertCompanionPlan(rows.insertPost(), storeId, TOUR_CONTENT_ID) }
                errorCodeOf(planError) shouldBe CHECK_CONSTRAINT_VIOLATED
                val planId = rows.insertCompanionPlan(rows.insertPost())
                val markerError = shouldThrowAny { rows.insertMarker(planId, storeId, TOUR_CONTENT_ID) }
                errorCodeOf(markerError) shouldBe CHECK_CONSTRAINT_VIOLATED
                rows.insertMarker(planId, storeId, null)
                rows.insertMarker(planId, null, TOUR_CONTENT_ID)
            }
            then("계획서나 장소가 남은 모집글과 계획서는 지울 수 없다(1451): 삭제 순서는 장소, 계획서, 모집글") {
                val postId = rows.insertPost()
                val planId = rows.insertCompanionPlan(postId)
                rows.insertMarker(planId)
                errorCodeOf(shouldThrowAny { db.jdbc.update("DELETE FROM companion_plan WHERE id = ?", planId) }) shouldBe
                    FK_ROW_IS_REFERENCED
                errorCodeOf(shouldThrowAny { db.jdbc.update("DELETE FROM post WHERE id = ?", postId) }) shouldBe
                    FK_ROW_IS_REFERENCED
                db.jdbc.update("DELETE FROM companion_plan_marker WHERE companion_plan_id = ?", planId)
                db.jdbc.update("DELETE FROM companion_plan WHERE id = ?", planId)
                db.jdbc.update("DELETE FROM post WHERE id = ?", postId) shouldBe 1
            }
        }
    }

    private fun errorCodeOf(error: Throwable): Int? =
        generateSequence(error) { it.cause }.filterIsInstance<SQLException>().firstOrNull()?.errorCode

    /** Minimal rows: only the NOT NULL columns of each table, plus the two place columns under test. */
    private class Rows(private val db: PlaceDb) {

        private val authorId: Long by lazy { insertUser() }

        private fun insertUser(): Long {
            val uuid = UUID.randomUUID().toString()
            db.jdbc.update(
                "INSERT INTO user (uuid, nickname, auth_provider, external_id, role) VALUES (?, '작성자', 'KAKAO', ?, 'USER')",
                uuid, uuid,
            )
            return idOf("user", uuid)
        }

        fun insertPost(): Long {
            val uuid = UUID.randomUUID().toString()
            db.jdbc.update(
                """INSERT INTO post (uuid, legacy_party_uuid, title, content, itin_start, itin_finish, destination,
                                     joined, capacity, author_id)
                   VALUES (?, ?, '제목', '내용', NOW(), NOW(), '자유', 1, 4, ?)""",
                uuid, UUID.randomUUID().toString(), authorId,
            )
            return idOf("post", uuid)
        }

        fun insertCompanionPlan(postId: Long, placeId: Long? = null, tourContentId: String? = null): Long {
            val uuid = UUID.randomUUID().toString()
            db.jdbc.update(
                """INSERT INTO companion_plan (uuid, post_id, title, destination, center_lat, center_lng,
                                           place_id, tour_content_id)
                   VALUES (?, ?, '계획', '자유', 37.0, 127.0, ?, ?)""",
                uuid, postId, placeId, tourContentId,
            )
            return idOf("companion_plan", uuid)
        }

        fun insertMarker(companionPlanId: Long, placeId: Long? = null, tourContentId: String? = null) {
            db.jdbc.update(
                """INSERT INTO companion_plan_marker (uuid, companion_plan_id, lat, lng, date, day_num, idx, place,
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
