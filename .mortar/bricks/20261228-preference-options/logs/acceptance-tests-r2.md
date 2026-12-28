## Technique tables

### Equivalence partitioning

| Case | Input / state dimension | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1 | `POST /auth/registration`, `PUT /users/me` `personalities` | 3 new values from first batch (`ACTIVE`, `HUMOROUS`, `SERIOUS`); 3 new values from second batch (`INDEPENDENT`, `ORGANIZED`, `SPONTANEOUS`); mix of existing and new values (`SOCIAL`, `ACTIVE`, `ORGANIZED` / `CAREFUL`, `HUMOROUS`, `SPONTANEOUS`) | Covered by AC5 (4 values) |
| AC1 | `POST /auth/registration`, `PUT /users/me` `etc` | `NOT_DRINK` alone; `NOT_DRINK` combined with existing value (`NOT_SMOKE`, `DRINK`, `SMOKE`) | Existing unknown-value behavior (not changed by this brick) |
| AC2 | `POST /posts`, `PUT /posts/{uuid}` `companionSpec.personalities` | 3 new values from first batch; 3 new values from second batch | Covered by AC5 (4 values) |
| AC2 | `POST /posts`, `PUT /posts/{uuid}` `companionSpec.etc` | `NOT_DRINK` | Existing unknown-value behavior (not changed by this brick) |
| AC3 | `GET /posts?personalities=<new>` against stored post `personalities` | Post holds requested new value; post holds no `personalities` (absent / empty / only other category) | Post holds another new value; post holds an existing value (`SOCIAL`) |
| AC4 | `GET /posts?etc=NOT_DRINK` and `etc=DRINK` against stored post `etc` | Post holds requested value; post holds `DONT_CARE`; post holds `DONT_CARE` plus another value; post holds no `etc` | Post holds opposite / unrelated value (`DRINK`, `NOT_SMOKE` for `NOT_DRINK`; `NOT_DRINK`, `NOT_SMOKE` for `DRINK`) |
| AC5 | `personalities` size on write paths (`POST /auth/registration`, `PUT /users/me`, `POST /posts`, `PUT /posts/{uuid}`) | 1..3 values (covered by AC1, AC2) | 4 values mixing existing and new values → 400 and no persisted change |
| AC6 | `GET /posts` `personalities` query parameter count and format | 4 values comma-separated; 4 values repeated; all 6 new values comma-separated → 200 matching any requested value or empty | Unknown value → 400 (covered by earlier `LoungeFilterAcceptanceTest`) |
| AC7 | Migration V66 on DB at V65 with existing `user`, `post`, `user_preference`, `comp_preference`, `preference` rows | All existing rows intact; exactly 7 new rows added; fully migrated DB values equal server enum entries | — |
| AC8 | Migration V66 on DB at V65 with new preference rows already present | `PERSONALITY ACTIVE` present; `ETC NOT_DRINK` present; all 7 new rows already present → succeeds with one row per `(type, name)` and existing rows preserved | — |

### Boundary value analysis

| Case | Dimension | Boundary tested | Values |
|---|---|---|---|
| AC1, AC2 | `personalities` count on write paths (max = 3) | At maximum (valid) | 3 values (`ACTIVE`, `HUMOROUS`, `SERIOUS` and `INDEPENDENT`, `ORGANIZED`, `SPONTANEOUS`) |
| AC5 | `personalities` count on write paths (max = 3) | Just above maximum (invalid) | 4 values mixing existing and new values → 400 with no row created / modified |
| AC6 | `personalities` count on `GET /posts` filter (no server cap) | Just above write max, and all new values | 4 values (comma-separated and repeated) and 6 values (all new personalities) → 200 |
| AC7, AC8 | Flyway migration version around V66 | Pre-migration, target, latest | `65` → `66` (exact 7 added), `65` → latest (DB values == server enum values) |
| AC8 | Existing duplicate count before V66 | 0, 1 (one personality / one etc), 7 (all new values) | 0 (AC7), 1 (`PERSONALITY ACTIVE`, `ETC NOT_DRINK`), 7 (all `NEW_PAIRS`) |

### Decision table testing

| Condition: `GET /posts` `etc` filter | Post holds `NOT_DRINK` | Post holds `DRINK` | Post holds `NOT_SMOKE` | Post holds `DONT_CARE` | Post holds `DONT_CARE` + `DRINK` | Post holds no `etc` |
|---|---|---|---|---|---|---|
| `etc=NOT_DRINK` (AC4) | Included | Excluded | Excluded | Included | Included | Included |
| `etc=DRINK` (AC4) | Excluded | Included | Excluded | Included | Included | Included |

| Condition: `GET /posts` `personalities` filter | Post holds requested value | Post holds other new value | Post holds old value | Post holds no `personalities` |
|---|---|---|---|---|
| Single new personality `v` (AC3) | Included | Excluded | Excluded | Included |
| 4+ personalities including new values (AC6) | Included (if any matches) | Excluded (if none matches) | Included if in filter, else excluded | Included |

| Condition: write path receives 4 personalities including new values (AC5) | HTTP status | Side effect |
|---|---|---|
| `POST /auth/registration` | 400 | No `user` row created |
| `PUT /users/me` | 400 | Existing `personalities` preserved |
| `POST /posts` | 400 | No post created |
| `PUT /posts/{uuid}` | 400 | Existing `companionSpec.personalities` preserved |

### State transition testing

| Entity | Initial state | Event | Resulting state | Disallowed transition / invariant |
|---|---|---|---|---|
| `user` profile preferences (AC1, AC5) | Existing values (`profiledUser`) | `PUT /users/me` with valid 3 new + `NOT_DRINK` | Replaced with new values | `PUT /users/me` with 4 personalities → 400, existing values unchanged |
| `post` `companionSpec` (AC2, AC5) | Initial `SOCIAL` / `SMOKE` | `PUT /posts/{uuid}` with valid 3 new + `NOT_DRINK` | Replaced with new values | `PUT /posts/{uuid}` with 4 personalities → 400, existing values unchanged |
| `preference` table (AC7, AC8) | V65 schema with member/post rows (and optionally 1 or 7 new values pre-inserted) | Migrate to V66 / latest | Existing `user`, `post`, `user_preference`, `comp_preference`, and old/pre-inserted `preference` rows unchanged; exactly 1 row per value | No duplicate `(type, name)` rows; no failure when values already exist |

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
    init {
        given("AC7 기존 선호 값을 쓰는 회원과 모집글이 있는 DB") {
            then("AC7 회원, 모집글, 두 선호 행과 옛 값이 그대로다") { oldRowsStay() }
            then("AC7 새 값 7개만 생긴다") { sevenValuesAppear() }
            then("AC7 최신 migration 뒤 DB 값 목록과 서버 값 목록이 같다") { serverAndDatabaseAgree() }
        }
        given("AC8 새 값이 이미 들어 있는 DB") {
            then("AC8 PERSONALITY ACTIVE가 이미 있어도 실패하지 않고 값마다 한 행만 있다") {
                existingValueIsKept("PERSONALITY", "ACTIVE")
            }
            then("AC8 ETC NOT_DRINK가 이미 있어도 실패하지 않고 값마다 한 행만 있다") {
                existingValueIsKept("ETC", "NOT_DRINK")
            }
            then("AC8 새 값 7개가 모두 이미 있어도 실패하지 않고 값마다 한 행만 있다") {
                allNewValuesAlreadyExist()
            }
        }
    }

    private fun oldDatabase(): PlaceDb {
        val db = PlaceDb(PRE_MIGRATION_VERSION)
        val member = UUID.randomUUID().toString()
        val post = UUID.randomUUID().toString()
        val now = Timestamp.from(Instant.parse("2026-12-28T00:00:00Z"))
        db.jdbc.update(
            "INSERT INTO user (uuid, email, nickname, auth_provider, external_id, role) " +
                "VALUES (?, NULL, ?, 'KAKAO', ?, 'USER')",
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
        val db = oldDatabase()
        val before = USING_TABLES.associateWith { rows(db, it) }
        val oldValues = rows(db, "preference")
        before.forEach { (table, rows) -> withClue(table) { rows.shouldNotBeEmpty() } }

        db.migrate(MIGRATION_VERSION)

        before.forEach { (table, rows) -> withClue(table) { rows(db, table) shouldBe rows } }
        rows(db, "preference") shouldContainAll oldValues
    }

    private fun sevenValuesAppear() {
        val db = oldDatabase()
        val before = values(db)

        db.migrate(MIGRATION_VERSION)

        values(db) shouldContainExactlyInAnyOrder before + NEW_VALUES
    }

    private fun serverAndDatabaseAgree() {
        val db = oldDatabase()

        db.migrate()

        val server = serverValues()
        values(db) shouldContainExactlyInAnyOrder server
        server shouldContainAll NEW_VALUES
    }

    private fun existingValueIsKept(type: String, name: String) {
        val db = oldDatabase()
        val before = values(db)
        db.jdbc.update("INSERT INTO preference (type, name) VALUES (?, ?)", type, name)
        val added = rows(db, "preference").single { it["type"] == type && it["name"] == name }

        db.migrate(MIGRATION_VERSION)

        values(db) shouldContainExactlyInAnyOrder before + NEW_VALUES
        rows(db, "preference") shouldContainAll listOf(added)
    }

    private fun allNewValuesAlreadyExist() {
        val db = oldDatabase()
        val before = values(db)
        NEW_PAIRS.forEach { (type, name) ->
            db.jdbc.update("INSERT INTO preference (type, name) VALUES (?, ?)", type, name)
        }
        val added = rows(db, "preference").filter { "${it["type"]} ${it["name"]}" in NEW_VALUES }

        db.migrate(MIGRATION_VERSION)

        values(db) shouldContainExactlyInAnyOrder before + NEW_VALUES
        rows(db, "preference") shouldContainAll added
    }

    companion object {
        private const val PRE_MIGRATION_VERSION = "65"
        private const val MIGRATION_VERSION = "66"
        private const val NICKNAME_TAIL = 8
        private val USING_TABLES = listOf("user", "post", "user_preference", "comp_preference")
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
                then("AC3 $value: 같은 값과 비운 글만 나온다") { singleNewPersonality(value) }
            }
        }
        given("AC4 NOT_DRINK 필터") {
            then("AC4 NOT_DRINK: 음주 안 함, 무관, 비움만 나온다") { notDrinkFilter() }
            then("AC4 DRINK: 음주 안 함 전용 글은 안 나오고 무관과 비움은 나온다") { drinkFilter() }
        }
        given("AC6 새 값을 섞은 성격 4개 이상 필터") {
            then("AC6 쉼표로 보낸 4개는 200이고 넷 중 하나라도 맞거나 비운 글이 나온다") {
                fourPersonalitiesComma()
            }
            then("AC6 반복해 보낸 4개는 200이고 넷 중 하나라도 맞거나 비운 글이 나온다") {
                fourPersonalitiesRepeated()
            }
            then("AC6 새 성격 6개 모두 보내도 200이고 하나라도 맞거나 비운 글이 나온다") {
                allSixNewPersonalities()
            }
        }
    }

    private fun wants(name: String, vararg values: String) = Draft(wants = mapOf(name to values.toList()))

    private fun singleNewPersonality(value: String) {
        val otherNew = NEW_PERSONALITIES.first { it != value }
        val shelf = lounge.shelf(
            "같은 값" to wants("personalities", value),
            "다른 새 값" to wants("personalities", otherNew),
            "옛 값" to wants("personalities", "SOCIAL"),
            "조건 없음" to Draft(),
            "빈 조건" to Draft(wants = emptyMap()),
            "다른 항목만" to wants("gender", "F"),
        )

        shelf.shown("personalities" to value) shouldContainExactlyInAnyOrder
            listOf("같은 값", "조건 없음", "빈 조건", "다른 항목만")
    }

    private fun etcShelf() = lounge.shelf(
        "음주 안 함" to wants("etc", NOT_DRINK),
        "음주" to wants("etc", DRINK),
        "비흡연만" to wants("etc", NOT_SMOKE),
        "무관" to wants("etc", DONT_CARE),
        "무관과 음주" to wants("etc", DONT_CARE, DRINK),
        "비움" to Draft(),
    )

    private fun notDrinkFilter() {
        etcShelf().shown("etc" to NOT_DRINK) shouldContainExactlyInAnyOrder
            listOf("음주 안 함", "무관", "무관과 음주", "비움")
    }

    private fun drinkFilter() {
        etcShelf().shown("etc" to DRINK) shouldContainExactlyInAnyOrder
            listOf("음주", "무관", "무관과 음주", "비움")
    }

    private fun fourPersonalitiesComma() {
        val asked = listOf("ACTIVE", "HUMOROUS", "SERIOUS", "SOCIAL")
        val shelf = lounge.shelf(
            "활동적" to wants("personalities", "ACTIVE"),
            "유머러스" to wants("personalities", "HUMOROUS"),
            "진지함" to wants("personalities", "SERIOUS"),
            "사교적" to wants("personalities", "SOCIAL"),
            "계획적" to wants("personalities", "ORGANIZED"),
            "비움" to Draft(),
        )
        val params = listOf("personalities" to asked.joinToString(","))

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("활동적", "유머러스", "진지함", "사교적", "비움")
    }

    private fun fourPersonalitiesRepeated() {
        val asked = listOf("INDEPENDENT", "ORGANIZED", "SPONTANEOUS", "FREE")
        val shelf = lounge.shelf(
            "독립적" to wants("personalities", "INDEPENDENT"),
            "계획적" to wants("personalities", "ORGANIZED"),
            "즉흥적" to wants("personalities", "SPONTANEOUS"),
            "자유로움" to wants("personalities", "FREE"),
            "신중함" to wants("personalities", "CAREFUL"),
            "비움" to Draft(),
        )
        val params = asked.map { "personalities" to it }

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("독립적", "계획적", "즉흥적", "자유로움", "비움")
    }

    private fun allSixNewPersonalities() {
        val shelf = lounge.shelf(
            "새 값" to wants("personalities", "SPONTANEOUS"),
            "옛 값" to wants("personalities", "BOLD"),
            "비움" to Draft(),
        )
        val params = listOf("personalities" to NEW_PERSONALITIES.joinToString(","))

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder listOf("새 값", "비움")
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
import com.fasterxml.jackson.databind.JsonNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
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
            then("AC1 두 묶음의 성격 3개씩과 NOT_DRINK로 바꾸면 그대로 읽힌다") { updateProfileBatches() }
            then("AC1 기존 값과 새 값을 섞어 프로필을 수정하면 그대로 읽힌다") { updateProfileMixed() }
        }
        given("AC2 새 선호 값으로 모집글 작성과 수정") {
            then("AC2 첫 번째 성격 3개와 NOT_DRINK로 쓴 글이 상세와 목록에 그대로 읽힌다") {
                createPostSaves(FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC2 두 번째 성격 3개와 NOT_DRINK로 쓴 글이 상세와 목록에 그대로 읽힌다") {
                createPostSaves(SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC2 글을 두 묶음의 성격 3개씩과 NOT_DRINK로 고치면 그대로 읽힌다") { updatePostBatches() }
        }
        given("AC5 새 값을 섞은 성격 4개 쓰기") {
            then("AC5 가입은 400이고 회원이 생기지 않는다") { signUpRejectsFour() }
            then("AC5 프로필 수정은 400이고 기존 값이 남는다") { updateProfileRejectsFour() }
            then("AC5 모집글 작성은 400이고 글이 생기지 않는다") { createPostRejectsFour() }
            then("AC5 모집글 수정은 400이고 기존 조건이 남는다") { updatePostRejectsFour() }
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
        val saved = profile(token)

        values(saved, "personalities") shouldContainExactlyInAnyOrder personalities
        values(saved, "etc") shouldContainExactlyInAnyOrder etc
    }

    private fun updateProfileBatches() {
        val token = api.token(api.profiledUser())

        api.ok(updateProfile(token, FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK)))
        val first = profile(token)
        values(first, "personalities") shouldContainExactlyInAnyOrder FIRST_NEW_PERSONALITIES
        values(first, "etc") shouldContainExactlyInAnyOrder listOf(NOT_DRINK)

        api.ok(updateProfile(token, SECOND_NEW_PERSONALITIES, listOf("DRINK")))
        val second = profile(token)
        values(second, "personalities") shouldContainExactlyInAnyOrder SECOND_NEW_PERSONALITIES
        values(second, "etc") shouldContainExactlyInAnyOrder listOf("DRINK")
    }

    private fun updateProfileMixed() {
        val token = api.token(api.profiledUser())
        val personalities = listOf("CAREFUL", "HUMOROUS", "SPONTANEOUS")
        val etc = listOf("SMOKE", NOT_DRINK)

        api.ok(updateProfile(token, personalities, etc))
        val saved = profile(token)

        values(saved, "personalities") shouldContainExactlyInAnyOrder personalities
        values(saved, "etc") shouldContainExactlyInAnyOrder etc
    }

    private fun createPostSaves(personalities: List<String>, etc: List<String>) {
        val tag = lounge.tag()
        val wants = mapOf("personalities" to personalities, "etc" to etc)
        val listing = lounge.write(Draft(content = tag, wants = wants))
        val listed = api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).single()

        listOf(lounge.detail(listing), listed).forEach { post ->
            val spec = post.path("companionSpec")
            values(spec, "personalities") shouldContainExactlyInAnyOrder personalities
            values(spec, "etc") shouldContainExactlyInAnyOrder etc
        }
    }

    private fun postUpdateBody(personalities: List<String>, etc: List<String>): Map<String, Any?> = mapOf(
        "title" to "고친 글", "content" to "고친 내용", "isInstant" to false, "isPlanPublic" to null,
        "companionSpec" to mapOf("personalities" to personalities, "etc" to etc),
    )

    private fun updatePostBatches() {
        val initial = mapOf("personalities" to listOf("SOCIAL"), "etc" to listOf("SMOKE"))
        val listing = lounge.write(Draft(wants = initial))
        val firstBody = postUpdateBody(FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK))
        val secondBody = postUpdateBody(SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK))

        api.ok(api.put(listing.host, "/posts/${listing.uuid}", firstBody))
        val firstSpec = lounge.detail(listing).path("companionSpec")
        values(firstSpec, "personalities") shouldContainExactlyInAnyOrder FIRST_NEW_PERSONALITIES
        values(firstSpec, "etc") shouldContainExactlyInAnyOrder listOf(NOT_DRINK)

        api.ok(api.put(listing.host, "/posts/${listing.uuid}", secondBody))
        val secondSpec = lounge.detail(listing).path("companionSpec")
        values(secondSpec, "personalities") shouldContainExactlyInAnyOrder SECOND_NEW_PERSONALITIES
        values(secondSpec, "etc") shouldContainExactlyInAnyOrder listOf(NOT_DRINK)
    }

    private fun signUpRejectsFour() {
        val nickname = lounge.tag()
        val four = listOf("SOCIAL", "ACTIVE", "HUMOROUS", "SERIOUS")

        register(four, listOf(NOT_DRINK), nickname).status shouldBe HttpStatus.BAD_REQUEST.value()
        api.count("SELECT COUNT(*) FROM user WHERE nickname = ?", nickname) shouldBe 0L
    }

    private fun updateProfileRejectsFour() {
        val token = api.token(api.profiledUser())
        val before = values(profile(token), "personalities")
        val four = listOf("SOCIAL", "ACTIVE", "INDEPENDENT", "ORGANIZED")

        updateProfile(token, four, listOf(NOT_DRINK)).status shouldBe HttpStatus.BAD_REQUEST.value()
        values(profile(token), "personalities") shouldContainExactlyInAnyOrder before
    }

    private fun createPostRejectsFour() {
        val tag = lounge.tag()
        val host = api.user()
        val start = api.startOf(Lounge.DEFAULT_DAYS_AHEAD)
        val four = listOf("ACTIVE", "HUMOROUS", "SPONTANEOUS", "SOCIAL")
        val body = mapOf(
            "title" to "동행 구함", "content" to tag, "isInstant" to false,
            "companionSpec" to mapOf("personalities" to four, "etc" to listOf(NOT_DRINK)),
            "companion" to mapOf(
                "capacity" to CAPACITY, "itinStart" to start.toString(),
                "itinFinish" to start.plusSeconds(TRIP_SECONDS).toString(),
                "location" to "바다", "regionCode" to null,
            ),
        )

        api.post(host, "/posts", body).status shouldBe HttpStatus.BAD_REQUEST.value()
        api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).shouldBeEmpty()
    }

    private fun updatePostRejectsFour() {
        val listing = lounge.write(Draft(wants = mapOf("personalities" to listOf("SOCIAL"))))
        val four = listOf("SERIOUS", "INDEPENDENT", "ORGANIZED", "SPONTANEOUS")

        val reply = api.put(listing.host, "/posts/${listing.uuid}", postUpdateBody(four, listOf(NOT_DRINK)))

        reply.status shouldBe HttpStatus.BAD_REQUEST.value()
        values(lounge.detail(listing).path("companionSpec"), "personalities") shouldBe listOf("SOCIAL")
    }

    companion object {
        private const val NOT_DRINK = "NOT_DRINK"
        private const val FIRST_PAGE = 0
        private const val PAGE_SIZE = 10
        private const val CAPACITY = 4
        private const val TRIP_SECONDS = 172_800L
        private val FIRST_NEW_PERSONALITIES = listOf("ACTIVE", "HUMOROUS", "SERIOUS")
        private val SECOND_NEW_PERSONALITIES = listOf("INDEPENDENT", "ORGANIZED", "SPONTANEOUS")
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
