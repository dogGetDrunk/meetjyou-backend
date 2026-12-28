## Technique tables

### Equivalence partitioning

| Case | Target | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1 | Sign-up and profile update (`personalities`, `etc`) | 1 new personality + `NOT_DRINK`; 3 new personalities (first group: `ACTIVE`, `HUMOROUS`, `SERIOUS`) + `NOT_DRINK`; 3 new personalities (second group: `INDEPENDENT`, `ORGANIZED`, `SPONTANEOUS`) + `NOT_DRINK`; mix of old and new personalities (max 3) + mix of old and new `etc` (`NOT_SMOKE`/`SMOKE`, `NOT_DRINK`); reverting back to old values only | 4 distinct personalities (covered under AC5) |
| AC2 | Post create and post update (`companionSpec.personalities`, `companionSpec.etc`) | 3 new personalities (first group) + `NOT_DRINK`; 3 new personalities (second group) + `NOT_DRINK`; mix of old and new values; reverting back to old values only | 4 distinct personalities (covered under AC5) |
| AC3 | Lounge filter `personalities` (single new value) | Post holds requested new value only; post holds requested new value + old value; post holds no `companionSpec`; post holds empty `companionSpec`; post holds only another category (`gender`); post holds another new value (excluded); post holds old values only (excluded) | Unknown enum value (covered by existing `LoungeFilterAcceptanceTest`) |
| AC4 | Lounge filter `etc` | `etc=NOT_DRINK` (matches `NOT_DRINK`, `NOT_DRINK`+`DRINK`, `DONT_CARE`, `DONT_CARE`+`DRINK`, empty); `etc=DRINK` (excludes `NOT_DRINK`-only, includes `NOT_DRINK`+`DRINK`, `DONT_CARE`, empty); `etc=NOT_SMOKE` (excludes `NOT_DRINK`-only, includes `DONT_CARE`, empty); `etc=DONT_CARE` (matches all posts including `NOT_DRINK`) | Unknown enum value (`etc=UNKNOWN` in `LoungeFilterAcceptanceTest`) |
| AC5 | Write paths personality limit | 3 personalities (valid, covered under AC1/AC2) | 4 personalities mixing old + new on sign-up, profile update, post create; 4 all-new personalities on sign-up and post update |
| AC6 | Lounge filter `personalities` count >= 4 | 4 personalities (old + new) comma-separated; 4 personalities (old + new) repeated query param; all 6 new personalities comma-separated; 4 personalities combined with `etc=NOT_DRINK` | None (filter imposes no upper count limit) |
| AC7 | Flyway migration V66 on pre-existing DB (V65) | Existing `user`, `post`, `user_preference`, `comp_preference`, and old `preference` rows stay intact; exactly 7 new rows added; latest-migrated DB matches server enums with no duplicates | None |
| AC8 | Flyway migration V66 with pre-existing new values | `PERSONALITY ACTIVE` already exists with user/post links; `ETC NOT_DRINK` already exists with user/post links; all 7 new values already exist with user/post links | None (must not fail or create duplicate rows) |

### Boundary value analysis

| Case | Dimension | Boundary values checked |
|---|---|---|
| AC1, AC2, AC5 | Write `personalities` list size (max 3) | 1 (valid, AC1), 3 (maximum valid, AC1/AC2), 4 (minimum invalid → 400 `INVALID_INPUT_VALUE` field error on `personalities`, AC5) |
| AC6 | Lounge filter `personalities` list size (no max) | 1 (AC3), 4 (minimum above write limit → 200, AC6), 6 (all new personalities → 200, AC6) |
| AC7, AC8 | `preference` rows matching each `(type, name)` pair | Before V66: 0 existing new values (AC7), 1 existing new value (AC8), 7 existing new values (AC8); after V66: exactly 1 row per `(type, name)` pair |

### Decision table testing

| `GET /posts` request `etc` | Post `etc` | Included? | Case |
|---|---|---|---|
| `NOT_DRINK` | `[NOT_DRINK]` | Yes | AC4 |
| `NOT_DRINK` | `[NOT_DRINK, DRINK]` | Yes (once) | AC4 |
| `NOT_DRINK` | `[DRINK]` | No | AC4 |
| `NOT_DRINK` | `[NOT_SMOKE]` | No | AC4 |
| `NOT_DRINK` | `[DONT_CARE]` | Yes | AC4 |
| `NOT_DRINK` | `[DONT_CARE, DRINK]` | Yes | AC4 |
| `NOT_DRINK` | empty | Yes | AC4 |
| `DRINK` | `[NOT_DRINK]` | No | AC4 |
| `DRINK` | `[NOT_DRINK, DRINK]` | Yes (once) | AC4 |
| `DRINK` | `[DONT_CARE]` | Yes | AC4 |
| `NOT_SMOKE` | `[NOT_DRINK]` | No | AC4 |
| `NOT_SMOKE` | `[DONT_CARE]` | Yes | AC4 |
| `DONT_CARE` | any (incl. `[NOT_DRINK]`) | Yes | AC4 |

| `GET /posts` `personalities` (4 values) | `GET /posts` `etc` | Post `personalities` | Post `etc` | Included? | Case |
|---|---|---|---|---|---|
| 4 values | omitted | matches >= 1 | any | Yes (once) | AC6 |
| 4 values | omitted | matches none, non-empty | any | No | AC6 |
| 4 values | omitted | empty | any | Yes | AC6 |
| 4 values | `NOT_DRINK` | matches >= 1 or empty | `[NOT_DRINK]` / `[DONT_CARE]` / empty | Yes (once) | AC6 |
| 4 values | `NOT_DRINK` | matches none, non-empty | `[NOT_DRINK]` | No | AC6 |
| 4 values | `NOT_DRINK` | matches >= 1 | `[DRINK]` | No | AC6 |

### State transition testing

| Entity | Initial state | Action / Event | Expected next state | Forbidden transition |
|---|---|---|---|---|
| User profile preferences (AC1, AC5) | Existing values | `PUT /users/me` with valid new values (<= 3 personalities) | Saved with new values; subsequent revert restores old values | — |
| User profile preferences (AC5) | Existing values | `PUT /users/me` with 4 personalities | Rejected 400 (`INVALID_INPUT_VALUE` on `personalities`) | Partial update or overwriting `nickname`, `personalities`, or `etc` |
| Sign-up account (AC5) | No user row | `POST /auth/registration` with 4 personalities | Rejected 400 (`INVALID_INPUT_VALUE` on `personalities`) | Persisting any `user` row with that nickname |
| Post `companionSpec` (AC2, AC5) | Existing values | `PUT /posts/{uuid}` with valid new values (<= 3 personalities) | Updated in write response, detail, and list; subsequent revert restores old values | — |
| Post `companionSpec` (AC5) | Existing values (`SOCIAL`, `SMOKE`) | `PUT /posts/{uuid}` with 4 personalities | Rejected 400 (`INVALID_INPUT_VALUE` on `personalities`) | Overwriting `title`, `content`, `personalities`, or `etc` |
| Post creation (AC5) | No post row | `POST /posts` with 4 personalities | Rejected 400 (`INVALID_INPUT_VALUE` on `personalities`) | Persisting any `post` row with that `content` |
| DB `preference` table (AC7, AC8) | V65 schema with or without pre-existing new values | Flyway migrate to V66 | Existing rows/links unchanged; each of the 7 new values exists once | Dropping/modifying old rows or FK links, inserting duplicates, or failing on pre-existing values |

## Tests

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/lounge/DesignerPreferenceMigrationAcceptanceDockerTest.kt`
Cases: AC7, AC8

```kotlin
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/DesignerLoungeFilterAcceptanceTest.kt`
Cases: AC3, AC4, AC6

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.NOT_SMOKE
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * Lounge filter rules for the seven designer preference values: single new personality filter (AC3),
 * NOT_DRINK filter with DONT_CARE and empty posts (AC4), and four or more personalities in the filter (AC6).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class DesignerLoungeFilterAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }

    init {
        extensions(SpringExtension())

        given("AC3 새 성격 값 하나 필터") {
            NEW_PERSONALITIES.forEach { value ->
                then("AC3 $value: 같은 값과 비운 글만 한 번씩 나온다") { singleNewPersonality(value) }
            }
        }
        given("AC4 NOT_DRINK 필터") {
            then("AC4 NOT_DRINK: 음주 안 함, 무관, 비움만 한 번씩 나온다") { notDrinkFilter() }
            then("AC4 DRINK: 음주 안 함 전용 글은 안 나오고 음주 포함, 무관, 비움은 나온다") { drinkFilter() }
            then("AC4 NOT_SMOKE: 음주 안 함 전용 글은 안 나오고 무관과 비움은 나온다") { notSmokeFilter() }
            then("AC4 DONT_CARE: 음주 안 함 글도 포함해 필터를 안 건 것과 같다") { dontCareFilter() }
        }
        given("AC6 새 값을 섞은 성격 4개 이상 필터") {
            then("AC6 쉼표로 보낸 4개는 200이고 넷 중 하나라도 맞거나 비운 글이 한 번씩 나온다") {
                fourPersonalitiesComma()
            }
            then("AC6 반복해 보낸 4개는 200이고 넷 중 하나라도 맞거나 비운 글이 한 번씩 나온다") {
                fourPersonalitiesRepeated()
            }
            then("AC6 새 성격 6개 모두 보내도 200이고 하나라도 맞거나 비운 글이 한 번씩 나온다") {
                allSixNewPersonalities()
            }
            then("AC6 성격 4개와 NOT_DRINK를 함께 보내도 200이고 두 항목 규칙이 모두 적용된다") {
                fourPersonalitiesWithNotDrink()
            }
        }
    }

    private fun wants(name: String, vararg values: String) = Draft(wants = mapOf(name to values.toList()))

    private fun singleNewPersonality(value: String) {
        val otherNew = NEW_PERSONALITIES.first { it != value }
        val shelf = lounge.shelf(
            "같은 값" to wants("personalities", value),
            "같은 값 포함" to wants("personalities", value, "SOCIAL"),
            "다른 새 값" to wants("personalities", otherNew),
            "옛 값 묶음" to wants("personalities", "SOCIAL", "FREE"),
            "조건 없음" to Draft(),
            "빈 조건" to Draft(wants = emptyMap()),
            "다른 항목만" to wants("gender", "F"),
        )

        shelf.shown("personalities" to value) shouldContainExactlyInAnyOrder
            listOf("같은 값", "같은 값 포함", "조건 없음", "빈 조건", "다른 항목만")
    }

    private fun etcShelf() = lounge.shelf(
        "음주 안 함" to wants("etc", NOT_DRINK),
        "음주" to wants("etc", DRINK),
        "음주 안 함과 음주" to wants("etc", NOT_DRINK, DRINK),
        "비흡연만" to wants("etc", NOT_SMOKE),
        "무관" to wants("etc", DONT_CARE),
        "무관과 음주" to wants("etc", DONT_CARE, DRINK),
        "비움" to Draft(),
    )

    private fun notDrinkFilter() {
        etcShelf().shown("etc" to NOT_DRINK) shouldContainExactlyInAnyOrder
            listOf("음주 안 함", "음주 안 함과 음주", "무관", "무관과 음주", "비움")
    }

    private fun drinkFilter() {
        etcShelf().shown("etc" to DRINK) shouldContainExactlyInAnyOrder
            listOf("음주", "음주 안 함과 음주", "무관", "무관과 음주", "비움")
    }

    private fun notSmokeFilter() {
        etcShelf().shown("etc" to NOT_SMOKE) shouldContainExactlyInAnyOrder
            listOf("비흡연만", "무관", "무관과 음주", "비움")
    }

    private fun dontCareFilter() {
        val shelf = etcShelf()
        shelf.shown("etc" to DONT_CARE) shouldContainExactlyInAnyOrder shelf.shown()
    }

    private fun fourPersonalitiesComma() {
        val asked = listOf("ACTIVE", "HUMOROUS", "SERIOUS", "SOCIAL")
        val shelf = lounge.shelf(
            "활동적" to wants("personalities", "ACTIVE"),
            "둘 맞음" to wants("personalities", "HUMOROUS", "SOCIAL"),
            "진지함" to wants("personalities", "SERIOUS"),
            "계획적" to wants("personalities", "ORGANIZED"),
            "비움" to Draft(),
        )
        val params = listOf("personalities" to asked.joinToString(","))

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("활동적", "둘 맞음", "진지함", "비움")
    }

    private fun fourPersonalitiesRepeated() {
        val asked = listOf("INDEPENDENT", "ORGANIZED", "SPONTANEOUS", "FREE")
        val shelf = lounge.shelf(
            "독립적" to wants("personalities", "INDEPENDENT"),
            "둘 맞음" to wants("personalities", "ORGANIZED", "SPONTANEOUS"),
            "자유로움" to wants("personalities", "FREE"),
            "다른 새 값" to wants("personalities", "ACTIVE"),
            "신중함" to wants("personalities", "CAREFUL"),
            "비움" to Draft(),
        )
        val params = asked.map { "personalities" to it }

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("독립적", "둘 맞음", "자유로움", "비움")
    }

    private fun allSixNewPersonalities() {
        val shelf = lounge.shelf(
            "새 값" to wants("personalities", "SPONTANEOUS"),
            "새 값 둘" to wants("personalities", "ACTIVE", "ORGANIZED"),
            "옛 값" to wants("personalities", "BOLD"),
            "비움" to Draft(),
        )
        val params = listOf("personalities" to NEW_PERSONALITIES.joinToString(","))

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("새 값", "새 값 둘", "비움")
    }

    private fun fourPersonalitiesWithNotDrink() {
        val shelf = lounge.shelf(
            "음주 안 함 맞음" to Draft(wants = mapOf("personalities" to listOf("ACTIVE"), "etc" to listOf(NOT_DRINK))),
            "무관 맞음" to Draft(wants = mapOf("personalities" to listOf("HUMOROUS", "SOCIAL"), "etc" to listOf(DONT_CARE))),
            "둘 다 비움" to Draft(),
            "성격만 비움" to wants("etc", NOT_DRINK),
            "기타만 비움" to wants("personalities", "SERIOUS"),
            "성격 불일치" to Draft(wants = mapOf("personalities" to listOf("ORGANIZED"), "etc" to listOf(NOT_DRINK))),
            "기타 불일치" to Draft(wants = mapOf("personalities" to listOf("ACTIVE"), "etc" to listOf(DRINK))),
        )
        val params = listOf("personalities" to "ACTIVE,HUMOROUS,SERIOUS,SOCIAL", "etc" to NOT_DRINK)

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("음주 안 함 맞음", "무관 맞음", "둘 다 비움", "성격만 비움", "기타만 비움")
    }

    companion object {
        private const val NOT_DRINK = "NOT_DRINK"
        private const val DRINK = "DRINK"
        private const val DONT_CARE = "DONT_CARE"
        private val NEW_PERSONALITIES = listOf(
            "ACTIVE", "HUMOROUS", "SERIOUS", "INDEPENDENT", "ORGANIZED", "SPONTANEOUS",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/DesignerPreferenceOptionAcceptanceTest.kt`
Cases: AC1, AC2, AC5

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.support.GoogleIdTokenStubs
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * The seven designer preference values (six personalities and NOT_DRINK) on sign-up, profile update,
 * post create, and post update (AC1, AC2), plus the max-3 personality limit on all write paths (AC5).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class DesignerPreferenceOptionAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }
    private val api get() = lounge.api
    private val addresses = AtomicInteger()

    init {
        extensions(SpringExtension())

        given("AC1 새 선호 값으로 가입") {
            then("AC1 새 성격 1개와 NOT_DRINK로 가입하면 프로필에 그대로 읽힌다") {
                signUpSaves(listOf("ACTIVE"), listOf(NOT_DRINK))
            }
            then("AC1 첫 번째 성격 3개와 NOT_DRINK로 가입하면 프로필에 그대로 읽힌다") {
                signUpSaves(FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC1 두 번째 성격 3개와 NOT_DRINK로 가입하면 프로필에 그대로 읽힌다") {
                signUpSaves(SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC1 기존 값과 새 값을 섞어 가입하면 프로필에 그대로 읽힌다") {
                signUpSaves(listOf("SOCIAL", "ACTIVE", "ORGANIZED"), listOf("NOT_SMOKE", NOT_DRINK))
            }
        }
        given("AC1 새 선호 값으로 프로필 수정") {
            then("AC1 두 묶음의 성격 3개씩과 NOT_DRINK로 바꾸고 옛 값으로 되돌리면 응답과 조회에 반영된다") {
                updateProfileBatches()
            }
            then("AC1 기존 값과 새 값을 섞어 프로필을 수정하면 응답과 조회에 그대로 읽힌다") { updateProfileMixed() }
        }
        given("AC2 새 선호 값으로 모집글 작성과 수정") {
            then("AC2 첫 번째 성격 3개와 NOT_DRINK로 쓴 글이 응답, 상세, 목록에 그대로 읽힌다") {
                createPostSaves(FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC2 두 번째 성격 3개와 NOT_DRINK로 쓴 글이 응답, 상세, 목록에 그대로 읽힌다") {
                createPostSaves(SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC2 기존 값과 새 값을 섞어 쓴 글이 응답, 상세, 목록에 그대로 읽힌다") {
                createPostSaves(listOf("SOCIAL", "ACTIVE", "ORGANIZED"), listOf("NOT_SMOKE", NOT_DRINK))
            }
            then("AC2 글을 두 묶음의 성격 3개씩과 NOT_DRINK로 고치고 옛 값으로 되돌리면 응답, 상세, 목록에 반영된다") {
                updatePostBatches()
            }
        }
        given("AC5 새 값을 섞은 성격 4개 쓰기") {
            then("AC5 섞은 4개로 가입은 성격 개수 검증 400이고 회원이 생기지 않는다") {
                signUpRejectsFour(listOf("SOCIAL", "ACTIVE", "HUMOROUS", "SERIOUS"))
            }
            then("AC5 새 값만 4개로 가입은 성격 개수 검증 400이고 회원이 생기지 않는다") {
                signUpRejectsFour(ALL_NEW_FOUR)
            }
            then("AC5 프로필 수정은 성격 개수 검증 400이고 기존 닉네임, 성격, 기타 값이 남는다") { updateProfileRejectsFour() }
            then("AC5 모집글 작성은 성격 개수 검증 400이고 DB와 목록에 글이 생기지 않는다") { createPostRejectsFour() }
            then("AC5 모집글 수정은 성격 개수 검증 400이고 기존 제목, 내용, 성격, 기타 값이 남는다") { updatePostRejectsFour() }
        }
    }

    private fun profileBody(
        personalities: List<String>,
        etc: List<String>,
        nickname: String = lounge.tag(),
    ): Map<String, Any?> = mapOf(
        "nickname" to nickname, "bio" to null, "gender" to "F", "age" to "TWENTY",
        "personalities" to personalities, "travelStyles" to listOf("FOOD"),
        "diet" to listOf("VEGAN"), "etc" to etc,
    )

    private fun profile(token: String): JsonNode =
        api.ok(lounge.reply(lounge.send(HttpMethod.GET, "/users/me/profile", token)))

    private fun updateProfile(token: String, personalities: List<String>, etc: List<String>): Reply =
        lounge.reply(lounge.send(HttpMethod.PUT, "/users/me", token, profileBody(personalities, etc)))

    private fun values(node: JsonNode, field: String): List<String> = node.path(field).map { it.asText() }

    private fun assertSpec(node: JsonNode, personalities: List<String>, etc: List<String>) {
        values(node, "personalities") shouldContainExactlyInAnyOrder personalities
        values(node, "etc") shouldContainExactlyInAnyOrder etc
    }

    /** Fails if a 400 comes from JSON deserialization (empty values) instead of personalities validation. */
    private fun assertPersonalitiesLimitRejected(reply: Reply) {
        withClue("HTTP ${reply.status} ${reply.body}") {
            reply.status shouldBe HttpStatus.BAD_REQUEST.value()
            reply.errorCode shouldBe "INVALID_INPUT_VALUE"
            reply.json.path("values").map { it.asText() }.any { "personalities" in it } shouldBe true
        }
    }

    private fun register(
        personalities: List<String>,
        etc: List<String>,
        nickname: String = lounge.tag(),
    ): Reply {
        val address = mapOf("X-Forwarded-For" to "10.65.0.${addresses.incrementAndGet()}")
        val issued = lounge.send(HttpMethod.POST, "/auth/nonce", null, null, address)
        val cookie = issued.headers[HttpHeaders.SET_COOKIE].orEmpty()
            .first { it.startsWith("JSESSIONID") }.substringBefore(";")
        val nonce = lounge.reply(issued).json.path("nonce").asText()
        val subject = "designer-pref-${UUID.randomUUID()}"
        val verifier = context.getBean(GoogleIdTokenVerifier::class.java)
        val idToken = GoogleIdTokenStubs.acceptAs(verifier, subject, "$subject@gmail.com", nonce)
        val body = profileBody(personalities, etc, nickname) + mapOf(
            "authProvider" to "GOOGLE", "idToken" to idToken, "agreedTermsUuids" to emptyList<String>(),
        )
        val headers = address + (HttpHeaders.COOKIE to cookie)
        return lounge.reply(lounge.send(HttpMethod.POST, "/auth/registration", null, body, headers))
    }

    private fun signUpSaves(personalities: List<String>, etc: List<String>) {
        val token = api.ok(register(personalities, etc)).path("accessToken").asText()
        assertSpec(profile(token), personalities, etc)
    }

    private fun updateProfileBatches() {
        val token = api.token(api.profiledUser())
        val steps = listOf(
            FIRST_NEW_PERSONALITIES to listOf(NOT_DRINK),
            SECOND_NEW_PERSONALITIES to listOf(NOT_DRINK),
            listOf("SOCIAL") to listOf("DRINK"),
        )
        steps.forEach { (personalities, etc) ->
            assertSpec(api.ok(updateProfile(token, personalities, etc)), personalities, etc)
            assertSpec(profile(token), personalities, etc)
        }
    }

    private fun updateProfileMixed() {
        val token = api.token(api.profiledUser())
        val personalities = listOf("CAREFUL", "HUMOROUS", "SPONTANEOUS")
        val etc = listOf("SMOKE", NOT_DRINK)

        assertSpec(api.ok(updateProfile(token, personalities, etc)), personalities, etc)
        assertSpec(profile(token), personalities, etc)
    }

    private fun createPostBody(tag: String, personalities: List<String>, etc: List<String>): Map<String, Any?> {
        val start = api.startOf(Lounge.DEFAULT_DAYS_AHEAD)
        return mapOf(
            "title" to "동행 구함", "content" to tag, "isInstant" to false,
            "companionSpec" to mapOf("personalities" to personalities, "etc" to etc),
            "companion" to mapOf(
                "capacity" to CAPACITY, "itinStart" to start.toString(),
                "itinFinish" to start.plusSeconds(TRIP_SECONDS).toString(),
                "location" to "바다", "regionCode" to null,
            ),
        )
    }

    private fun createPostSaves(personalities: List<String>, etc: List<String>) {
        val tag = lounge.tag()
        val host = api.user()
        val created = api.ok(api.post(host, "/posts", createPostBody(tag, personalities, etc)))
        val detail = api.ok(api.get(host, "/posts/${created.path("uuid").asText()}"))
        val listed = api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).single()

        listOf(created, detail, listed).forEach { post ->
            assertSpec(post.path("companionSpec"), personalities, etc)
        }
    }

    private fun postUpdateBody(tag: String, personalities: List<String>, etc: List<String>): Map<String, Any?> = mapOf(
        "title" to "고친 글", "content" to tag, "isInstant" to false, "isPlanPublic" to null,
        "companionSpec" to mapOf("personalities" to personalities, "etc" to etc),
    )

    private fun assertPostSpecEverywhere(
        updated: JsonNode,
        listingUuid: String,
        tag: String,
        host: User,
        personalities: List<String>,
        etc: List<String>,
    ) {
        val detail = api.ok(api.get(host, "/posts/$listingUuid"))
        val listed = api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).single()
        listOf(updated, detail, listed).forEach { post ->
            assertSpec(post.path("companionSpec"), personalities, etc)
        }
    }

    private fun updatePostBatches() {
        val tag = lounge.tag()
        val initial = mapOf("personalities" to listOf("SOCIAL"), "etc" to listOf("SMOKE"))
        val listing = lounge.write(Draft(content = tag, wants = initial))

        val steps = listOf(
            FIRST_NEW_PERSONALITIES to listOf(NOT_DRINK),
            SECOND_NEW_PERSONALITIES to listOf(NOT_DRINK),
            listOf("SOCIAL") to listOf("DRINK"),
        )
        steps.forEach { (personalities, etc) ->
            val updated = api.ok(api.put(listing.host, "/posts/${listing.uuid}", postUpdateBody(tag, personalities, etc)))
            assertPostSpecEverywhere(updated, listing.uuid, tag, listing.host, personalities, etc)
        }
    }

    private fun signUpRejectsFour(four: List<String>) {
        val nickname = lounge.tag()

        assertPersonalitiesLimitRejected(register(four, listOf(NOT_DRINK), nickname))
        api.count("SELECT COUNT(*) FROM user WHERE nickname = ?", nickname) shouldBe 0L
    }

    private fun updateProfileRejectsFour() {
        val token = api.token(api.profiledUser())
        val before = profile(token)
        val beforeNickname = before.path("nickname").asText()
        val beforePersonalities = values(before, "personalities")
        val beforeEtc = values(before, "etc")
        val four = listOf("SOCIAL", "ACTIVE", "INDEPENDENT", "ORGANIZED")

        assertPersonalitiesLimitRejected(updateProfile(token, four, listOf(NOT_DRINK)))
        val after = profile(token)
        after.path("nickname").asText() shouldBe beforeNickname
        assertSpec(after, beforePersonalities, beforeEtc)
    }

    private fun createPostRejectsFour() {
        val tag = lounge.tag()
        val host = api.user()
        val four = listOf("ACTIVE", "HUMOROUS", "SPONTANEOUS", "SOCIAL")

        assertPersonalitiesLimitRejected(api.post(host, "/posts", createPostBody(tag, four, listOf(NOT_DRINK))))
        api.count("SELECT COUNT(*) FROM post WHERE content = ?", tag) shouldBe 0L
        api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).shouldBeEmpty()
    }

    private fun updatePostRejectsFour() {
        val tag = lounge.tag()
        val initial = mapOf("personalities" to listOf("SOCIAL"), "etc" to listOf("SMOKE"))
        val listing = lounge.write(Draft(title = "원래 글", content = tag, wants = initial))
        val four = listOf("SERIOUS", "INDEPENDENT", "ORGANIZED", "SPONTANEOUS")

        val reply = api.put(listing.host, "/posts/${listing.uuid}", postUpdateBody(tag, four, listOf(NOT_DRINK)))

        assertPersonalitiesLimitRejected(reply)
        val detail = lounge.detail(listing)
        detail.path("title").asText() shouldBe "원래 글"
        detail.path("content").asText() shouldBe tag
        assertSpec(detail.path("companionSpec"), listOf("SOCIAL"), listOf("SMOKE"))
    }

    companion object {
        private const val NOT_DRINK = "NOT_DRINK"
        private const val FIRST_PAGE = 0
        private const val PAGE_SIZE = 10
        private const val CAPACITY = 4
        private const val TRIP_SECONDS = 172_800L
        private val FIRST_NEW_PERSONALITIES = listOf("ACTIVE", "HUMOROUS", "SERIOUS")
        private val SECOND_NEW_PERSONALITIES = listOf("INDEPENDENT", "ORGANIZED", "SPONTANEOUS")
        private val ALL_NEW_FOUR = listOf("ACTIVE", "HUMOROUS", "SERIOUS", "INDEPENDENT")
    }
}
```

## Earlier tests

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/lounge/PreferenceOptionMigrationAcceptanceDockerTest.kt`
Contradicts: AC7, goal

```kotlin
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/LoungeFilterAcceptanceTest.kt`
Contradicts: AC4, goal

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Shelf
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * The lounge filters: a post passes a category it left empty or shares a value with (AC4, AC6, AC21), the
 * "무관" rule of the etc category (AC5, AC15, AC22), the instant filter (AC14) and unknown values (AC8).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class LoungeFilterAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }

    /** One kind of post: at most one value per category. */
    private data class Kind(val gender: String?, val diet: String?, val etc: String?) {
        val wants: Map<String, List<String>>
            get() = mapOf("gender" to listOfNotNull(gender), "diet" to listOfNotNull(diet), "etc" to listOfNotNull(etc))
    }

    /** One request, with the rule of the intent written out as the expected answer. */
    private data class Asked(val gender: Set<String>, val diet: Set<String>, val etc: Set<String>) {
        val params: List<Pair<String, String>>
            get() = listOf("gender" to gender, "diet" to diet, "etc" to etc)
                .filter { it.second.isNotEmpty() }
                .map { (name, values) -> name to values.joinToString(",") }

        fun accepts(kind: Kind): Boolean = fits(kind.gender, gender) && fits(kind.diet, diet) &&
            (kind.etc == DONT_CARE || fits(kind.etc, etc - DONT_CARE))

        private fun fits(held: String?, asked: Set<String>) = asked.isEmpty() || held == null || held in asked
    }

    init {
        extensions(SpringExtension())

        given("AC4 성별 필터") {
            then("AC4 '여성'이면 여성 조건과 비운 글만 나온다") { genderFilter() }
            then("AC4 글쓴이의 성별이 아니라 글의 동행자 조건과 맞춘다") { postNotAuthor() }
        }
        given("AC6 나머지 항목의 필터") {
            CATEGORIES.forEach { (name, values) ->
                then("AC6 $name: 같은 값과 비운 글만 나온다") { categoryFilter(name, values.first, values.second) }
            }
        }
        given("AC5 기타 필터") { etcCases() }
        given("AC15 기타 필터로 '무관'") {
            then("AC15 '무관'만 보내면 기타 필터를 안 건 것과 같다") { dontCareIsNoFilter() }
            then("AC15 '무관'만 보내도 다른 항목의 필터는 그대로 적용된다") { dontCareKeepsOthers() }
        }
        given("AC6 여러 값과 여러 항목") {
            then("AC6 항목 안은 하나 이상, 항목끼리는 모두 맞는 글만 나온다(모든 조합)") { everyCombination() }
            then("AC6 값이 여러 개인 글은 그중 하나만 맞아도 나온다") { severalHeld() }
            then("AC6 값을 쉼표로 보내든 반복해서 보내든 결과가 같다") { bothListForms() }
        }
        given("AC21 식사습관 필터") {
            then("AC21 '비건'이면 '모든 음식을 잘 먹어요' 글은 안 나온다") { anythingIsAValue() }
        }
        given("AC22 '흡연'과 '비흡연자'를 함께 적은 글") {
            then("AC22 저장되고 두 필터에 모두 나온다") { smokeAndNotSmoke() }
        }
        given("AC14 글 유형 필터") {
            then("AC14 true면 번개만, false면 번개가 아닌 글만, 안 보내면 둘 다 나온다") { instantFilter() }
        }
        given("AC8 없는 필터 값") {
            UNKNOWN_VALUES.forEach { (name, value) ->
                then("AC8 $name=$value: 400이다") {
                    lounge.list(listOf(name to value)).status shouldBe HttpStatus.BAD_REQUEST.value()
                }
            }
        }
    }

    private fun wants(name: String, vararg values: String) = Draft(wants = mapOf(name to values.toList()))

    private fun genderFilter() {
        val shelf = lounge.shelf(
            "여성" to wants("gender", "F"), "남성" to wants("gender", "M"), "기타 성별" to wants("gender", "O"),
            "조건 없음" to Draft(), "빈 조건" to Draft(wants = emptyMap()), "나이만" to wants("age", "TWENTY"),
        )

        shelf.shown("gender" to "F") shouldContainExactlyInAnyOrder listOf("여성", "조건 없음", "빈 조건", "나이만")
    }

    private fun postNotAuthor() {
        val man = lounge.api.profiledUser()
        val wantsWoman = lounge.write(wants("gender", "F"), man).uuid
        val wantsAnyone = lounge.write(Draft(), man).uuid

        val forMen = lounge.walk(listOf("gender" to "M"))
        val forWomen = lounge.walk(listOf("gender" to "F"))

        forMen shouldNotContain wantsWoman
        forMen shouldContain wantsAnyone
        forWomen shouldContain wantsWoman
        forWomen shouldContain wantsAnyone
    }

    private fun categoryFilter(name: String, asked: String, other: String) {
        val shelf = lounge.shelf(
            "같은 값" to wants(name, asked), "다른 값" to wants(name, other),
            "조건 없음" to Draft(), "다른 항목만" to wants("gender", "F"),
        )

        shelf.shown(name to asked) shouldContainExactlyInAnyOrder listOf("같은 값", "조건 없음", "다른 항목만")
    }

    private fun etcShelf(): Shelf = lounge.shelf(
        "비흡연자" to wants("etc", NOT_SMOKE), "흡연" to wants("etc", "SMOKE"), "음주만" to wants("etc", "DRINK"),
        "무관" to wants("etc", DONT_CARE), "무관과 흡연" to wants("etc", DONT_CARE, "SMOKE"), "비움" to Draft(),
    )

    private suspend fun io.kotest.core.spec.style.scopes.BehaviorSpecGivenContainerScope.etcCases() {
        then("AC5 '비흡연자': 비흡연자, 무관, 비움만 나온다") {
            etcShelf().shown("etc" to NOT_SMOKE) shouldContainExactlyInAnyOrder
                listOf("비흡연자", "무관", "무관과 흡연", "비움")
        }
        then("AC5 '흡연': 무관 글도 나온다") {
            etcShelf().shown("etc" to "SMOKE") shouldContainExactlyInAnyOrder
                listOf("흡연", "무관", "무관과 흡연", "비움")
        }
        then("AC5 '음주': 무관 글도 나온다") {
            etcShelf().shown("etc" to "DRINK") shouldContainExactlyInAnyOrder
                listOf("음주만", "무관", "무관과 흡연", "비움")
        }
    }

    private fun dontCareIsNoFilter() {
        val shelf = etcShelf()

        shelf.shown("etc" to DONT_CARE) shouldBe shelf.shown()
        shelf.shown("etc" to DONT_CARE).size shouldBe 6
    }

    private fun dontCareKeepsOthers() {
        val shelf = lounge.shelf(
            "여성과 흡연" to Draft(wants = mapOf("gender" to listOf("F"), "etc" to listOf("SMOKE"))),
            "남성과 무관" to Draft(wants = mapOf("gender" to listOf("M"), "etc" to listOf(DONT_CARE))),
        )

        shelf.shown("gender" to "F", "etc" to DONT_CARE) shouldBe listOf("여성과 흡연")
    }

    private fun everyCombination() {
        val kinds = listOf("F", "M", null).flatMap { gender ->
            listOf("VEGAN", "ANYTHING", null).flatMap { diet ->
                listOf("SMOKE", NOT_SMOKE, DONT_CARE, null).map { etc -> Kind(gender, diet, etc) }
            }
        }
        val shelf = lounge.shelf(*kinds.map { "$it" to Draft(wants = it.wants) }.toTypedArray())

        everyRequest().forEach { asked ->
            withClue("$asked") {
                shelf.shown(*asked.params.toTypedArray()) shouldContainExactlyInAnyOrder
                    kinds.filter { asked.accepts(it) }.map { "$it" }
            }
        }
    }

    private fun everyRequest(): List<Asked> {
        val genders = listOf(emptySet(), setOf("F"), setOf("M"), setOf("F", "M"))
        val diets = listOf(emptySet(), setOf("VEGAN"), setOf("ANYTHING"), setOf("VEGAN", "ANYTHING"))
        val etcs = listOf(
            emptySet(), setOf("SMOKE"), setOf(NOT_SMOKE), setOf("SMOKE", NOT_SMOKE), setOf(DONT_CARE),
            setOf(DONT_CARE, "SMOKE"),
        )
        return genders.flatMap { gender -> diets.flatMap { diet -> etcs.map { Asked(gender, diet, it) } } }
    }

    private fun severalHeld() {
        val shelf = lounge.shelf(
            "사교적이고 자유로움" to wants("personalities", "SOCIAL", "FREE"),
            "신중함" to wants("personalities", "CAREFUL"),
        )

        shelf.shown("personalities" to "FREE") shouldBe listOf("사교적이고 자유로움")
        shelf.shown("personalities" to "FREE,BOLD") shouldBe listOf("사교적이고 자유로움")
        shelf.shown("personalities" to "SOCIAL,FREE") shouldBe listOf("사교적이고 자유로움")
    }

    private fun bothListForms() {
        val shelf = lounge.shelf(
            "이십대" to wants("age", "TWENTY"), "삼십대" to wants("age", "THIRTY"), "십대" to wants("age", "TEEN"),
        )

        shelf.shown("age" to "TWENTY,THIRTY") shouldContainExactlyInAnyOrder listOf("이십대", "삼십대")
        shelf.shown("age" to "TWENTY", "age" to "THIRTY") shouldContainExactlyInAnyOrder listOf("이십대", "삼십대")
    }

    private fun anythingIsAValue() {
        val shelf = lounge.shelf(
            "비건" to wants("diet", "VEGAN"), "모든 음식" to wants("diet", "ANYTHING"), "비움" to Draft(),
        )

        shelf.shown("diet" to "VEGAN") shouldContainExactlyInAnyOrder listOf("비건", "비움")
        shelf.shown("diet" to "ANYTHING") shouldContainExactlyInAnyOrder listOf("모든 음식", "비움")
    }

    private fun smokeAndNotSmoke() {
        val shelf = lounge.shelf("둘 다" to wants("etc", "SMOKE", NOT_SMOKE), "음주만" to wants("etc", "DRINK"))

        val saved = lounge.detail(shelf["둘 다"]).path("companionSpec").path("etc").map { it.asText() }

        saved shouldContainExactlyInAnyOrder listOf("SMOKE", NOT_SMOKE)
        shelf.shown("etc" to "SMOKE") shouldBe listOf("둘 다")
        shelf.shown("etc" to NOT_SMOKE) shouldBe listOf("둘 다")
        shelf.shown("etc" to "DRINK") shouldBe listOf("음주만")
    }

    private fun instantFilter() {
        val shelf = lounge.shelf("번개" to Draft(isInstant = true), "일반" to Draft(isInstant = false))

        shelf.shown("isInstant" to "true") shouldBe listOf("번개")
        shelf.shown("isInstant" to "false") shouldBe listOf("일반")
        shelf.shown() shouldContainExactlyInAnyOrder listOf("번개", "일반")
    }

    companion object {
        private const val DONT_CARE = "DONT_CARE"
        private const val NOT_SMOKE = Lounge.NOT_SMOKE

        /** Category to the requested value and another one. */
        private val CATEGORIES = mapOf(
            "age" to ("TWENTY" to "THIRTY"),
            "personalities" to ("SOCIAL" to "BOLD"),
            "travelStyles" to ("FOOD" to "SHOP"),
            "diet" to (Lounge.OTHER_DIET to "VEGETARIAN"),
        )
        private val UNKNOWN_VALUES = listOf(
            "gender" to "X", "gender" to "여성", "gender" to "F,X", "age" to "FIFTY", "personalities" to "NICE",
            "travelStyles" to "CAMPING", "diet" to "DONT_CARE", "etc" to "UNKNOWN", "isInstant" to "maybe",
        )
    }
}
```

## Questions

None.
