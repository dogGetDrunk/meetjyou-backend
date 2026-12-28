## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1 | `personalities` on sign-up and profile update | Single new value (`ACTIVE`); first batch of 3 new values; second batch of 3 new values; mixed old + new (up to 3); old values only (revert) | 4 personalities mixing old and new (covered by AC5); 4 all-new personalities (covered by AC5) |
| AC1 | `etc` on sign-up and profile update | `NOT_DRINK` alone; `NOT_DRINK` combined with an existing value (`NOT_SMOKE`, `SMOKE`); existing value only (`DRINK`, revert) | None added by this brick |
| AC2 | `companionSpec.personalities` on post create and update | First batch of 3 new values; second batch of 3 new values; mixed old + new (up to 3); old values only (revert) | 4 personalities mixing old and new (covered by AC5); 4 all-new personalities (covered by AC5) |
| AC2 | `companionSpec.etc` on post create and update | `NOT_DRINK` alone; `NOT_DRINK` combined with an existing value (`NOT_SMOKE`, `SMOKE`); existing value only (`DRINK`, revert) | None added by this brick |
| AC3 | `GET /posts?personalities=<new>` vs post `companionSpec.personalities` | Post holds the requested new value (alone or with another value); post has no `companionSpec`; post has empty `companionSpec`; post specifies another category only (all included); post holds a different new value, an old value only, or multiple non-matching values (all excluded) | Unknown values are already covered by `LoungeFilterAcceptanceTest` |
| AC4 | `GET /posts?etc=NOT_DRINK` (and `DRINK`, `NOT_SMOKE`, `DONT_CARE`) vs post `companionSpec.etc` | Post holds `NOT_DRINK`, `DONT_CARE`, `DONT_CARE` + `DRINK`, or empty (included for `NOT_DRINK`); post holds `DRINK` or `NOT_SMOKE` only (excluded for `NOT_DRINK`); `etc=DRINK` excludes `NOT_DRINK`-only; `etc=NOT_SMOKE` excludes `NOT_DRINK`-only; `etc=DONT_CARE` includes `NOT_DRINK` | Unknown values are already covered by `LoungeFilterAcceptanceTest` |
| AC5 | `personalities` count on sign-up, profile update, post create, post update | 1 to 3 values (covered by AC1, AC2) | 4 values mixing old and new; 4 all-new values (HTTP 400, no row created, no partial update to `personalities` or `etc`) |
| AC6 | `GET /posts?personalities=...` count and encoding | 4 values comma-separated; 4 values repeated query param; all 6 new values comma-separated; post matching 1 value, multiple requested values (returned once), no value (included), or only unrequested values (excluded) | None (filter imposes no upper bound) |
| AC7 | DB state before and after V66 | Existing `user`, `post`, `user_preference`, `comp_preference`, and old `preference` rows intact; exactly the 7 new `(type, name)` rows added; full-migration DB matches Kotlin enums exactly with no duplicates | None |
| AC8 | Pre-existing new values before V66 | One `PERSONALITY` value (`ACTIVE`) already present (with referencing `user_preference` and `comp_preference` rows); one `ETC` value (`NOT_DRINK`) already present (with referencing rows); all 7 new values already present | None (must succeed idempotently with one row per `(type, name)` and original rows/references intact) |

### Boundary value analysis

| Case | Ordered dimension | Below min | Min valid | Inside | Max valid | Above max |
|---|---|---|---|---|---|---|
| AC1, AC2, AC5 | `personalities` count on write paths (sign-up, profile update, post create, post update) | Not asserted for user profile (outside AC1/AC5); empty spec valid on posts (AC3/AC4) | 1 (`ACTIVE`) | 2–3 | 3 (batches of 3 new values, mixed 3) | 4 (mixed and all-new → 400, no write) |
| AC6 | `personalities` count on `GET /posts` filter | — | — | — | 4 (existing threshold for writes, allowed on filter) and 6 (all new values) | No upper bound in spec |
| AC7 | Number of rows added by V66 | — | 7 exact new rows | — | 7 exact new rows (no duplicates, no extras) | — |
| AC8 | Number of new rows pre-existing before V66 | 0 (covered by AC7) | 1 (`ACTIVE` or `NOT_DRINK`) | — | 7 (all new values) | — |

### Decision table testing

#### Lounge `etc` filter (AC4)

| Requested `etc` filter | Post `etc` = `NOT_DRINK` | Post `etc` = `DRINK` | Post `etc` = `NOT_SMOKE` | Post `etc` = `DONT_CARE` | Post `etc` = `DONT_CARE, DRINK` | Post `etc` empty |
|---|---|---|---|---|---|---|
| `NOT_DRINK` | Include | Exclude | Exclude | Include | Include | Include |
| `DRINK` | Exclude | Include | Exclude | Include | Include | Include |
| `NOT_SMOKE` | Exclude | Exclude | Include | Include | Include | Include |
| `DONT_CARE` | Include | Include | Include | Include | Include | Include |

#### Lounge `personalities` filter (AC3, AC6)

| Requested values | Post matches ≥1 requested value | Post holds only unrequested values | Post has no `personalities` condition |
|---|---|---|---|
| 1 new value (AC3) | Include (once) | Exclude | Include |
| 4 mixed values, comma or repeated (AC6) | Include (once) | Exclude | Include |
| All 6 new values (AC6) | Include (once) | Exclude | Include |

#### Write-path `personalities` size rule (AC1, AC2, AC5)

| Path | `size <= 3` with valid old/new values | `size == 4` mixing old and new or all-new |
|---|---|---|
| `POST /auth/registration` | 2xx; saved and readable from `GET /users/me/profile` | 400; no `user` row created |
| `PUT /users/me` | 2xx; saved and readable from `GET /users/me/profile` | 400; existing `personalities` and `etc` unchanged |
| `POST /posts` | 2xx; saved and readable from detail and list | 400; no post created |
| `PUT /posts/{uuid}` | 2xx; saved and readable from detail and list | 400; existing `personalities` and `etc` unchanged |

### State transition testing

| Case | Entity / DB state | Event | Expected state |
|---|---|---|---|
| AC1 | Profile with existing preferences | `PUT /users/me` with batch 1 (`ACTIVE`, `HUMOROUS`, `SERIOUS`, `NOT_DRINK`) | Replaced with batch 1 values |
| AC1 | Profile with batch 1 values | `PUT /users/me` with batch 2 (`INDEPENDENT`, `ORGANIZED`, `SPONTANEOUS`, `NOT_DRINK`) | Replaced with batch 2 values (batch 1 absent) |
| AC1 | Profile with batch 2 values | `PUT /users/me` with old values (`SOCIAL`, `DRINK`) | Replaced with old values (new values absent) |
| AC1 | Profile with valid values | `PUT /users/me` with 4 personalities + `NOT_DRINK` | Transition rejected (400); `personalities` and `etc` unchanged |
| AC2 | Post with old values (`SOCIAL`, `SMOKE`) | `PUT /posts/{uuid}` with batch 1, then batch 2, then old values | Each valid update replaces prior values; old values remove new values |
| AC2 | Post with valid values | `PUT /posts/{uuid}` with 4 personalities + `NOT_DRINK` | Transition rejected (400); `personalities` and `etc` unchanged |
| AC7 | DB at migration V65 with existing `user`, `post`, `user_preference`, `comp_preference` | Flyway migrate to V66 (and to latest) | Existing rows unchanged; exactly 7 new rows added; DB matches server enums |
| AC8 | DB at V65 plus 1 or all 7 new rows (and links to the pre-existing row) | Flyway migrate to V66 | Succeeds; one row per `(type, name)`; pre-existing rows and links unchanged |

## Tests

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
            then("AC1 두 묶음의 성격 3개씩과 NOT_DRINK로 바꾸고 옛 값으로 되돌리면 그대로 반영된다") {
                updateProfileBatches()
            }
            then("AC1 기존 값과 새 값을 섞어 프로필을 수정하면 그대로 읽힌다") { updateProfileMixed() }
        }
        given("AC2 새 선호 값으로 모집글 작성과 수정") {
            then("AC2 첫 번째 성격 3개와 NOT_DRINK로 쓴 글이 상세와 목록에 그대로 읽힌다") {
                createPostSaves(FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC2 두 번째 성격 3개와 NOT_DRINK로 쓴 글이 상세와 목록에 그대로 읽힌다") {
                createPostSaves(SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC2 기존 값과 새 값을 섞어 쓴 글이 상세와 목록에 그대로 읽힌다") {
                createPostSaves(listOf("SOCIAL", "ACTIVE", "ORGANIZED"), listOf("NOT_SMOKE", NOT_DRINK))
            }
            then("AC2 글을 두 묶음의 성격 3개씩과 NOT_DRINK로 고치고 옛 값으로 되돌리면 상세와 목록에 반영된다") {
                updatePostBatches()
            }
        }
        given("AC5 새 값을 섞은 성격 4개 쓰기") {
            then("AC5 섞은 4개로 가입은 400이고 회원이 생기지 않는다") {
                signUpRejectsFour(listOf("SOCIAL", "ACTIVE", "HUMOROUS", "SERIOUS"))
            }
            then("AC5 새 값만 4개로 가입은 400이고 회원이 생기지 않는다") {
                signUpRejectsFour(ALL_NEW_FOUR)
            }
            then("AC5 프로필 수정은 400이고 기존 성격과 기타 값이 남는다") { updateProfileRejectsFour() }
            then("AC5 모집글 작성은 400이고 글이 생기지 않는다") { createPostRejectsFour() }
            then("AC5 모집글 수정은 400이고 기존 성격과 기타 값이 남는다") { updatePostRejectsFour() }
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

        api.ok(updateProfile(token, FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK)))
        assertSpec(profile(token), FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK))

        api.ok(updateProfile(token, SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK)))
        assertSpec(profile(token), SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK))

        api.ok(updateProfile(token, listOf("SOCIAL"), listOf("DRINK")))
        assertSpec(profile(token), listOf("SOCIAL"), listOf("DRINK"))
    }

    private fun updateProfileMixed() {
        val token = api.token(api.profiledUser())
        val personalities = listOf("CAREFUL", "HUMOROUS", "SPONTANEOUS")
        val etc = listOf("SMOKE", NOT_DRINK)

        api.ok(updateProfile(token, personalities, etc))
        assertSpec(profile(token), personalities, etc)
    }

    private fun createPostSaves(personalities: List<String>, etc: List<String>) {
        val tag = lounge.tag()
        val wants = mapOf("personalities" to personalities, "etc" to etc)
        val listing = lounge.write(Draft(content = tag, wants = wants))
        val listed = api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).single()

        listOf(lounge.detail(listing), listed).forEach { post ->
            assertSpec(post.path("companionSpec"), personalities, etc)
        }
    }

    private fun postUpdateBody(tag: String, personalities: List<String>, etc: List<String>): Map<String, Any?> = mapOf(
        "title" to "고친 글", "content" to tag, "isInstant" to false, "isPlanPublic" to null,
        "companionSpec" to mapOf("personalities" to personalities, "etc" to etc),
    )

    private fun assertPostSpecEverywhere(
        listingUuid: String,
        tag: String,
        host: com.dogGetDrunk.meetjyou.user.User,
        personalities: List<String>,
        etc: List<String>,
    ) {
        val detail = api.ok(api.get(host, "/posts/$listingUuid"))
        val listed = api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).single()
        listOf(detail, listed).forEach { post ->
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
            api.ok(api.put(listing.host, "/posts/${listing.uuid}", postUpdateBody(tag, personalities, etc)))
            assertPostSpecEverywhere(listing.uuid, tag, listing.host, personalities, etc)
        }
    }

    private fun signUpRejectsFour(four: List<String>) {
        val nickname = lounge.tag()

        register(four, listOf(NOT_DRINK), nickname).status shouldBe HttpStatus.BAD_REQUEST.value()
        api.count("SELECT COUNT(*) FROM user WHERE nickname = ?", nickname) shouldBe 0L
    }

    private fun updateProfileRejectsFour() {
        val token = api.token(api.profiledUser())
        val before = profile(token)
        val beforePersonalities = values(before, "personalities")
        val beforeEtc = values(before, "etc")
        val four = listOf("SOCIAL", "ACTIVE", "INDEPENDENT", "ORGANIZED")

        updateProfile(token, four, listOf(NOT_DRINK)).status shouldBe HttpStatus.BAD_REQUEST.value()
        assertSpec(profile(token), beforePersonalities, beforeEtc)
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
        val tag = lounge.tag()
        val listing = lounge.write(Draft(content = tag, wants = mapOf("personalities" to listOf("SOCIAL"))))
        val four = listOf("SERIOUS", "INDEPENDENT", "ORGANIZED", "SPONTANEOUS")

        val reply = api.put(listing.host, "/posts/${listing.uuid}", postUpdateBody(tag, four, listOf(NOT_DRINK)))

        reply.status shouldBe HttpStatus.BAD_REQUEST.value()
        assertSpec(lounge.detail(listing).path("companionSpec"), listOf("SOCIAL"), emptyList())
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
            then("AC4 NOT_DRINK: 음주 안 함, 무관, 비움만 나온다") { notDrinkFilter() }
            then("AC4 DRINK: 음주 안 함 전용 글은 안 나오고 무관과 비움은 나온다") { drinkFilter() }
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
            then("AC8 새 값 7개가 모두 이미 있어도 실패하지 않고 값마다 한 행만 있다") {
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
        val db = oldDatabase().db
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

## Earlier tests

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/lounge/PreferenceOptionMigrationAcceptanceDockerTest.kt`
Contradicts: AC7, AC8, goal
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

## Questions

- Q1: This brick's settled interfaces are enum constants only (`Personality` and `Etc`), with no new endpoints, DTOs, validation, or filter logic. In Kotlin, enum constants have no method body to stub out with an empty return value, and the `test` profile populates H2 from the enums, so any test covering AC1–AC6 passes as soon as a skeleton declares those constants (it only fails against `origin/main` before the constants exist). Should the human approve this pre-implementation red-light gap via `수용 테스트 빨간불 사람 승인`?
- Q2: The project gate (`./gradlew test build` in `.mortar/project.yaml`) does not run the `dockerTest` source set (`check` depends on `gatlingTest`, not `dockerTest`), and Flyway is disabled under the H2 `test` profile (`application-test.yml`), while real MySQL migration checks belong in `src/dockerTest` (matching the existing migration specs). In addition, the current checkout already contains the full `INSERT IGNORE` statement in `V66__add_designer_preference_values.sql` rather than an empty skeleton. Should the engine/operator run `./gradlew dockerTest` explicitly to verify AC7–AC8 (against an empty migration for red-light and against the final commit for green), or handle the pre-implementation red-light gap via `수용 테스트 빨간불 사람 승인`?
