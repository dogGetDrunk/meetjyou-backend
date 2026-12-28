## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1 | Personality values on sign-up / profile update | Single new value (`ACTIVE`); first batch of 3 new values (`ACTIVE`, `HUMOROUS`, `SERIOUS`); second batch of 3 new values (`INDEPENDENT`, `ORGANIZED`, `SPONTANEOUS`); mixed old + new values (e.g., `SOCIAL`, `ACTIVE`, `ORGANIZED` or `CAREFUL`, `HUMOROUS`, `SPONTANEOUS`) | Covered by AC5 (> 3 personalities) |
| AC1 | Etc values on sign-up / profile update | `NOT_DRINK` alone; `NOT_DRINK` mixed with old value (`NOT_SMOKE` or `SMOKE`); reverted back to old value (`DRINK`) | — |
| AC2 | Personality & etc values on post create / update | First batch of 3 new personalities + `NOT_DRINK`; second batch of 3 new personalities + `NOT_DRINK`; mixed old + new values; reverted back to old values (`SOCIAL`, `DRINK`) | Covered by AC5 (> 3 personalities) |
| AC3 | Post personality vs single new filter value | Post holds exact value; post holds value plus another (`SOCIAL`); post holds no personality (empty/omitted/other category only); post holds a different new value; post holds only old values | — |
| AC4 | Post etc vs etc filter value | `NOT_DRINK` filter against: `NOT_DRINK`, `DRINK`, `NOT_DRINK + DRINK`, `NOT_SMOKE`, `DONT_CARE`, `DONT_CARE + DRINK`, empty; cross-checks with `DRINK`, `NOT_SMOKE`, and `DONT_CARE` filters | — |
| AC5 | Personality count on write paths | 1–3 values (covered by AC1, AC2) | 4 values mixing old + new; 4 values all new — on sign-up, profile update, post create, post update |
| AC6 | Personality count & encoding on `GET /posts` filter | 4 values comma-separated; 4 values repeated query param; all 6 new values comma-separated; 4 values combined with `etc=NOT_DRINK` | — |
| AC7 | Migration V66 on populated pre-V66 DB | Existing `user`, `post`, `user_preference`, `comp_preference`, and old `preference` rows remain intact; exactly 7 new rows added; full migrated DB matches server enums with no duplicates | — |
| AC8 | Migration V66 idempotency with pre-existing new values | One new value already present with references (`PERSONALITY ACTIVE`, `ETC NOT_DRINK`); all 7 new values already present with references | — |

### Boundary value analysis

| Case | Dimension | Boundary values tested |
|---|---|---|
| AC1, AC2 | Personality list size on writes | 1 (inside valid range), 3 (maximum valid) |
| AC5 | Personality list size on writes | 4 (minimum invalid: immediately above max 3) → 400 `INVALID_INPUT_VALUE` referencing `personalities`, no persisted mutation |
| AC6 | Personality list size on lounge filter | 4 (above write max, valid on filter) → 200; 6 (all new personalities) → 200 |
| AC7, AC8 | Preference row count after V66 | `old + 7` total rows, 0 duplicates, 1 row per `(type, name)` |

### Decision table testing

| Case | Filter `personalities` | Filter `etc` | Post `personalities` | Post `etc` | Included? |
|---|---|---|---|---|---|
| AC3 | `v` (new) | — | contains `v` | any | Yes |
| AC3 | `v` (new) | — | empty | any | Yes |
| AC3 | `v` (new) | — | non-empty, lacks `v` | any | No |
| AC4 | — | `NOT_DRINK` | any | contains `NOT_DRINK` | Yes |
| AC4 | — | `NOT_DRINK` | any | contains `DONT_CARE` | Yes |
| AC4 | — | `NOT_DRINK` | any | empty | Yes |
| AC4 | — | `NOT_DRINK` | any | only `DRINK` or `NOT_SMOKE` | No |
| AC4 | — | `DRINK` | any | only `NOT_DRINK` | No |
| AC4 | — | `NOT_SMOKE` | any | only `NOT_DRINK` | No |
| AC4 | — | `DONT_CARE` | any | any (incl. `NOT_DRINK`) | Yes |
| AC6 | 4 values (incl. new) | `NOT_DRINK` | matches ≥1 or empty | matches `NOT_DRINK`, `DONT_CARE`, or empty | Yes |
| AC6 | 4 values (incl. new) | `NOT_DRINK` | non-empty, no match | `NOT_DRINK` | No |
| AC6 | 4 values (incl. new) | `NOT_DRINK` | matches ≥1 | `DRINK` only | No |

### State transition testing

| Case | Entity | Initial state | Event | Expected state |
|---|---|---|---|---|
| AC1 | User profile | Existing old preferences | `PUT /users/me` with batch 1 → batch 2 → reverted old values | Each valid update persists and reads back on `GET /users/me/profile` |
| AC1, AC5 | User registration | No user row | `POST /auth/registration` with 4 personalities | Rejected (400); user row is not created |
| AC1, AC5 | User profile | Existing nickname & preferences | `PUT /users/me` with 4 personalities | Rejected (400); nickname, personalities, and etc stay unchanged |
| AC2 | Post | Existing old `companionSpec` | `PUT /posts/{uuid}` with batch 1 → batch 2 → reverted old values | Each valid update reflects in PUT response, GET detail, and GET list |
| AC2, AC5 | Post creation | No post row | `POST /posts` with 4 personalities | Rejected (400); no post row in DB or list |
| AC2, AC5 | Post update | Existing title, content, `companionSpec` | `PUT /posts/{uuid}` with 4 personalities | Rejected (400); title, content, personalities, and etc stay unchanged |
| AC7 | DB schema | V65 with member/post rows | Migrate to V66 / latest | Existing rows unchanged; 7 new preference rows added |
| AC8 | DB schema | V65 + 1 or 7 pre-inserted new values & links | Migrate to V66 | Succeeds; pre-existing rows and links preserved without duplicates |

## Tests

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
            "음주 안 함 맞음" to Draft(
                wants = mapOf("personalities" to listOf("ACTIVE"), "etc" to listOf(NOT_DRINK)),
            ),
            "무관 맞음" to Draft(
                wants = mapOf("personalities" to listOf("HUMOROUS", "SOCIAL"), "etc" to listOf(DONT_CARE)),
            ),
            "둘 다 비움" to Draft(),
            "성격만 비움" to wants("etc", NOT_DRINK),
            "기타만 비움" to wants("personalities", "SERIOUS"),
            "성격 불일치" to Draft(
                wants = mapOf("personalities" to listOf("ORGANIZED"), "etc" to listOf(NOT_DRINK)),
            ),
            "기타 불일치" to Draft(
                wants = mapOf("personalities" to listOf("ACTIVE"), "etc" to listOf(DRINK)),
            ),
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
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Listing
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.support.GoogleIdTokenStubs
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

    private fun postUpdateBody(
        tag: String,
        personalities: List<String>,
        etc: List<String>,
    ): Map<String, Any?> = mapOf(
        "title" to "고친 글", "content" to tag, "isInstant" to false, "isPlanPublic" to null,
        "companionSpec" to mapOf("personalities" to personalities, "etc" to etc),
    )

    private fun assertPostSpecEverywhere(
        updated: JsonNode,
        listing: Listing,
        tag: String,
        personalities: List<String>,
        etc: List<String>,
    ) {
        val detail = api.ok(api.get(listing.host, "/posts/${listing.uuid}"))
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
            val updated = api.ok(
                api.put(
                    listing.host,
                    "/posts/${listing.uuid}",
                    postUpdateBody(tag, personalities, etc),
                ),
            )
            assertPostSpecEverywhere(updated, listing, tag, personalities, etc)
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

## Questions
None.
