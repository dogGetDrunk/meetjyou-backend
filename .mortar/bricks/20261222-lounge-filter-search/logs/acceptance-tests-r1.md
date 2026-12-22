## Technique tables

No case needs a property-based testing tool. The one rule over many inputs (AC5, AC6, AC15: which posts pass which filters) has a small finite domain, so the test enumerates all of it (36 kinds of post against 96 requests) and compares the result with the rule. The paging invariant (AC16) is checked over every page of the whole list for every sort.

### Equivalence partitions

| Value | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Conditions sent | none, one, several | none | AC1, AC3 |
| Where the keyword is | title, content, `destination`, name of the post's region, nowhere | none | AC2 |
| Post region against a region keyword | the region itself, a region below it, a region above it, another region, unspecified ('00') | none | AC2 |
| Letter case of an English keyword | lower, upper, mixed | none | AC2 |
| Characters in the keyword | ordinary, `%`, `_`, possible escape characters (`\`, `!`, `\|`), quote | none | AC9 |
| Keyword | blank (empty, spaces, tab), 1 to 50 characters, padded with spaces | over 50 characters after the trim | AC17 |
| Post's value in one category | requested value, another value, no value (no spec, empty spec, only other categories) | none | AC4, AC6, AC21 |
| Post's ETC values | requested, another, `DONT_CARE`, `DONT_CARE` with another, `SMOKE` with `NOT_SMOKE`, none | none | AC5, AC15, AC22 |
| Filter value | known, several (comma-separated or repeated) | unknown name, value of another category, known with unknown, non-boolean `isInstant` | AC6, AC8 |
| `isInstant` | absent, `true`, `false` | not a boolean | AC8, AC14 |
| Whose preferences | the post's companion spec | the author's own preferences (must not count) | AC4 |
| Post visibility | visible | hidden draft (never listed) | AC10 |
| View count | several, one, no count row, a row holding 0 | none | AC11 |
| Post for the deadline order | recruiting from today on, recruiting but departed, recruitment completed | none | AC12 |
| Sort | none, property, `party.X`, named with or without a direction | named with another sort, unknown property | AC11, AC12, AC13, AC20 |
| Caller | signed in | not signed in | AC18 |
| Where a new value is saved | sign-up, profile update, post create, post update | none | AC7 |
| Database before V64 | holds old values in use, already holds one new value | none | AC19 |

### Boundary values

| Ordered value | Minimum | Maximum | Just outside |
|---|---|---|---|
| Keyword length after the trim | 1 character: 200 | 50 characters: 200 and found | 0: same as no search; 51: 400 |
| Start date in the open group | today 00:00:00 KST: first | no upper limit | yesterday 23:59:59 KST: in the later group |
| Views | 0, with or without a row: listed last | none | none |
| Matching posts | 0: empty page, 200 | 5 over pages of 2 | page after the last: empty, 200, total kept |

### Decision table: one category filter (AC4, AC6, AC21)

| Post holds | No filter | Filter has the value | Filter has only other values |
|---|---|---|---|
| nothing in the category | shown | shown | shown |
| a value | shown | shown | not shown |

Categories are ANDed. `Diet.ANYTHING` follows the same table as every other value.

### Decision table: ETC filter (AC5, AC15, AC22)

| Post holds | `NOT_SMOKE` | `SMOKE` | `DRINK` | `DONT_CARE` only | `DONT_CARE,SMOKE` |
|---|---|---|---|---|---|
| `NOT_SMOKE` | shown | no | no | shown | no |
| `SMOKE` | no | shown | no | shown | shown |
| `DRINK` | no | no | shown | shown | no |
| `DONT_CARE` | shown | shown | shown | shown | shown |
| `DONT_CARE`, `SMOKE` | shown | shown | shown | shown | shown |
| `SMOKE`, `NOT_SMOKE` | shown | shown | no | shown | shown |
| nothing | shown | shown | shown | shown | shown |

### Decision table: conditions together (AC3)

All 8 combinations of keyword, gender and `isInstant` sent or not, against 8 posts that match or miss each one. A post is shown only when it matches every condition sent.

### Decision table: order and tie-break (AC11, AC12, AC13, AC16, AC20)

| Sort | Order | Equal values end with |
|---|---|---|
| none, `createdAt,desc` | newest first | post id descending |
| `createdAt,asc` | oldest first | post id ascending |
| `joined,desc` | most members first | post id descending |
| `views`, any direction | most viewed first | post id descending |
| `deadline`, any direction | open group by start ascending, then the rest by start descending | post id descending |
| `views` or `deadline` with another sort | 400 `INVALID_INPUT_VALUE` | not applicable |

### State transitions

| From | Event | To | Case |
|---|---|---|---|
| Open group | recruitment completed | later group | AC12 |
| Later group, start not passed | recruiting again | open group | AC12 |
| Hidden draft | any list request | must not appear | AC10 |
| Hidden draft | published | appears | AC10 |
| Views n | another user opens the post | moves ahead of posts with fewer views | AC11 |
| Members n | members leave | moves behind posts with more members | AC13 |
| Profile with new values | saved with old values | new values gone | AC7 |
| Schema V63 | V64 | two values added, every old row unchanged | AC19 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/support/Lounge.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16, AC17, AC18, AC20, AC21, AC22

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge.support

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Diet
import com.dogGetDrunk.meetjyou.preference.Etc
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.TravelStyle
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import java.net.URI
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// Own in-memory database: totals and whole-list walks must not see the posts of other specs. The same
// annotations on every lounge spec let Spring cache one context for all of them.
const val LOUNGE_ACCEPTANCE_H2_URL =
    "jdbc:h2:mem:lounge_acceptance;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

/** What a post is written with. [wants] is the companion spec by field name; null leaves the spec out. */
data class Draft(
    val title: String = "동행 구함",
    val content: String = "같이 가실 분",
    val location: String = "바다",
    val regionCode: String? = null,
    val isInstant: Boolean = false,
    val wants: Map<String, List<String>>? = null,
    val start: Instant? = null,
)

data class Listing(val uuid: String, val host: User, val start: Instant)

/** The posts of one test by label, so an answer reads as labels and other tests' posts drop out. */
class Shelf(private val lounge: Lounge, private val listings: Map<String, Listing>) {
    private val labels = listings.entries.associate { (label, listing) -> listing.uuid to label }

    operator fun get(label: String): Listing = listings.getValue(label)

    /** The labels of this shelf's posts in the order `GET /posts` lists them. */
    fun shown(vararg params: Pair<String, String>): List<String> =
        lounge.walk(params.toList()).mapNotNull { labels[it] }

    fun named(uuids: List<String>): List<String> = uuids.map { labels[it] ?: OTHER }

    companion object {
        const val OTHER = "다른 테스트의 글"
    }
}

/**
 * The lounge list over HTTP. Preference values are plain strings, so these specs compile before the new
 * values exist. SQL only sets what no route can: a creation time and a start date in the past.
 */
class Lounge(context: ApplicationContext) {
    val api = LegacyApi(context)
    private val rest = context.getBean(TestRestTemplate::class.java)
    private val mapper = context.getBean(ObjectMapper::class.java)
    private val preferences = context.getBean(PreferenceRepository::class.java)
    private val port = context.environment.getRequiredProperty("local.server.port").toInt()
    private val reader: User by lazy { api.user() }

    init {
        // The H2 schema comes from the entities, so the rows Flyway seeds are missing.
        PREFERENCES.forEach { (type, names) ->
            val stored = preferences.findAllByTypeAndNameIn(type, names).map { it.name }
            preferences.saveAll((names - stored.toSet()).map { Preference(type, it) })
        }
    }

    /** Eight random letters: a keyword only the posts of one test hold. */
    fun tag(): String = List(TAG_LENGTH) { LETTERS.random() }.joinToString("")

    fun shelf(vararg drafts: Pair<String, Draft>): Shelf = Shelf(this, drafts.toMap().mapValues { write(it.value) })

    fun write(draft: Draft = Draft(), host: User = api.user()): Listing {
        val start = draft.start ?: api.startOf(DEFAULT_DAYS_AHEAD)
        val made = api.ok(api.post(host, "/posts", createBody(draft, start)))
        return Listing(made.path("uuid").asText(), host, start)
    }

    private fun createBody(draft: Draft, start: Instant): Map<String, Any?> = mapOf(
        "title" to draft.title, "content" to draft.content, "isInstant" to draft.isInstant,
        "companionSpec" to draft.wants,
        "companion" to mapOf(
            "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(TRIP_LENGTH).toString(),
            "location" to draft.location, "regionCode" to draft.regionCode,
        ),
    )

    fun send(
        method: HttpMethod,
        path: String,
        token: String?,
        body: Any? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        if (token != null) headers.setBearerAuth(token)
        extraHeaders.forEach { (name, value) -> headers.set(name, value) }
        // A ready URI: a string would go through template expansion and encode `%` a second time.
        val uri = URI.create("http://localhost:$port/api/v1$path")
        return rest.exchange(uri, method, HttpEntity(body, headers), String::class.java)
    }

    fun reply(response: ResponseEntity<String>): Reply {
        val text = response.body
        val json = text?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        return Reply(response.statusCode.value(), text, json ?: mapper.createObjectNode())
    }

    fun list(params: List<Pair<String, String>>, token: String? = api.token(reader)): Reply {
        val query = params.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }
        return reply(send(HttpMethod.GET, if (query.isEmpty()) "/posts" else "/posts?$query", token))
    }

    fun page(params: List<Pair<String, String>>, number: Int, size: Int): JsonNode =
        api.ok(list(params + listOf("page" to "$number", "size" to "$size")))

    fun uuids(page: JsonNode): List<String> = api.texts(api.items(page), "uuid")

    /** The uuids of every page, one after another. */
    fun walk(params: List<Pair<String, String>>, size: Int = LegacyApi.BIG_PAGE): List<String> {
        val seen = mutableListOf<String>()
        var number = 0
        do {
            check(number < MAX_PAGES) { "the list does not end: $params" }
            val uuids = uuids(page(params, number, size))
            seen += uuids
            number++
        } while (uuids.size == size)
        return seen
    }

    fun detail(listing: Listing): JsonNode = api.ok(api.get(listing.host, "/posts/${listing.uuid}"))

    /** Opens the post as [times] different users, since one user counts once per ten minutes. */
    fun view(listing: Listing, times: Int) {
        repeat(times) { api.ok(api.get(api.user(), "/posts/${listing.uuid}")) }
    }

    fun join(listing: Listing): User {
        val member = api.user()
        val requests = "/posts/${listing.uuid}/join-requests"
        api.ok(api.post(member, requests, mapOf("applicationNote" to "같이 가요")))
        api.ok(api.post(listing.host, "$requests/${member.uuid}/approve"))
        return member
    }

    fun leave(listing: Listing, member: User) {
        api.ok(api.post(member, "/posts/${listing.uuid}/leave"))
    }

    fun setStatus(listing: Listing, status: String) {
        api.ok(api.patch(listing.host, "/posts/${listing.uuid}/status", mapOf("status" to status)))
    }

    /** Moves the trip from the start it was written with; call it once per post. */
    fun moveStart(listing: Listing, start: Instant) {
        val seconds = Duration.between(listing.start, start).seconds
        api.jdbc.update(
            "UPDATE post SET itin_start = DATEADD(SECOND, $seconds, itin_start), " +
                "itin_finish = DATEADD(SECOND, $seconds, itin_finish) WHERE uuid = ?",
            listing.uuid,
        )
    }

    fun setCreatedAt(listing: Listing, time: String) {
        api.jdbc.update("UPDATE post SET created_at = ? WHERE uuid = ?", time, listing.uuid)
    }

    fun kstMidnight(daysAhead: Long): Instant = today().plusDays(daysAhead).atStartOfDay(KST).toInstant()

    /** Runs a story that depends on today's date once more if midnight in Korea passed during it. */
    fun onOneKstDay(story: () -> Unit) {
        val day = today()
        val failure = runCatching(story).exceptionOrNull() ?: return
        if (day == today()) throw failure
        story()
    }

    private fun today(): LocalDate = LocalDate.now(KST)

    companion object {
        const val OTHER_DIET = "OTHER"
        const val NOT_SMOKE = "NOT_SMOKE"
        const val COMPLETED = "RECRUITMENT_COMPLETED"
        const val RECRUITING = "RECRUITING"
        const val DEFAULT_DAYS_AHEAD = 2L
        private const val CAPACITY = 4
        private const val TAG_LENGTH = 8
        private const val MAX_PAGES = 1000
        private val LETTERS = 'a'..'z'
        private val TRIP_LENGTH: Duration = Duration.ofDays(2)
        private val KST: ZoneId = ZoneId.of("Asia/Seoul")
        private val PREFERENCES: Map<PreferenceType, Set<String>> = mapOf(
            PreferenceType.GENDER to Gender.entries.map { it.name }.toSet(),
            PreferenceType.AGE to Age.entries.map { it.name }.toSet(),
            PreferenceType.PERSONALITY to Personality.entries.map { it.name }.toSet(),
            PreferenceType.TRAVEL_STYLE to TravelStyle.entries.map { it.name }.toSet(),
            PreferenceType.DIET to Diet.entries.map { it.name }.toSet() + OTHER_DIET,
            PreferenceType.ETC to Etc.entries.map { it.name }.toSet() + NOT_SMOKE,
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/LoungeListAcceptanceTest.kt`
Cases: AC1, AC10, AC18

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.COMPLETED
import com.fasterxml.jackson.databind.JsonNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * What the new conditions must leave as it was: the plain list (AC1), hidden drafts staying out of every
 * list (AC10) and the sign-in requirement (AC18).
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
class LoungeListAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }
    private val api get() = lounge.api

    init {
        extensions(SpringExtension())

        given("AC1 검색어와 필터 없이 조회") {
            then("AC1 조건이 다른 글이 모두 최신순으로 나온다") { everyKindNewestFirst() }
            then("AC1 아무것도 안 보내면 최신순 10개짜리 첫 쪽과 같다") { defaultPage() }
            then("AC1 글 하나의 내용은 조건을 걸어도 같고 상세 조회와 같은 항목을 가진다") { sameCard() }
        }
        given("AC10 모집글 없는 옛 파티") {
            then("AC10 검색어, 필터, 정렬에 맞아도 나오지 않고 전체 개수에도 없다") { draftStaysOut() }
            then("AC10 모집글로 공개하면 나온다") { publishedDraftAppears() }
        }
        given("AC18 로그인하지 않은 조회") {
            ANONYMOUS_REQUESTS.forEach { (name, params) ->
                then("AC18 $name: 401이다") {
                    lounge.list(params, token = null).status shouldBe HttpStatus.UNAUTHORIZED.value()
                }
            }
        }
    }

    private fun everyKindNewestFirst() {
        val shelf = lounge.shelf(
            "조건 없음" to Draft(),
            "조건 있음" to Draft(wants = mapOf("gender" to listOf("F"), "etc" to listOf("SMOKE"))),
            "번개" to Draft(isInstant = true),
            "모집 완료" to Draft(),
            "이미 출발" to Draft(),
        )
        lounge.setStatus(shelf["모집 완료"], COMPLETED)
        lounge.moveStart(shelf["이미 출발"], lounge.kstMidnight(-3))
        listOf("조건 없음", "조건 있음", "번개", "모집 완료", "이미 출발").forEachIndexed { index, label ->
            lounge.setCreatedAt(shelf[label], "2026-01-05 00:00:0$index")
        }

        shelf.shown() shouldBe listOf("이미 출발", "모집 완료", "번개", "조건 있음", "조건 없음")
    }

    private fun defaultPage() {
        repeat(DEFAULT_SIZE + 1) { lounge.write() }

        val plain = api.ok(lounge.list(emptyList()))

        lounge.uuids(plain).size shouldBe DEFAULT_SIZE
        lounge.uuids(plain) shouldBe lounge.uuids(lounge.page(listOf("sort" to "createdAt,desc"), 0, DEFAULT_SIZE))
        api.total(plain) shouldBe lounge.walk(emptyList()).size.toLong()
    }

    private fun sameCard() {
        val tag = lounge.tag()
        val listing = lounge.write(Draft(content = tag, wants = mapOf("gender" to listOf("F"))))
        val detailKeys = lounge.detail(listing).fieldNames().asSequence().toSet()

        val plain = card(listing.uuid, emptyList())
        val filtered = card(listing.uuid, listOf("keyword" to tag, "gender" to "F", "sort" to "views"))

        filtered shouldBe plain
        plain.fieldNames().asSequence().toSet() shouldBe detailKeys
    }

    private fun card(uuid: String, params: List<Pair<String, String>>): JsonNode =
        api.items(lounge.page(params, 0, BIG_PAGE)).single { it.path("uuid").asText() == uuid }

    private fun draftStaysOut() {
        val tag = lounge.tag()
        val host = api.user()
        val party = api.newCompanion(host, name = tag)
        val draft = (api.postRow(party) ?: error("no row for the draft")).uuid.toString()

        val found = lounge.page(listOf("keyword" to tag), 0, BIG_PAGE)
        api.total(found) shouldBe 0L
        lounge.uuids(found) shouldBe emptyList()
        LISTS.forEach { params -> withClue("$params") { lounge.walk(params) shouldNotContain draft } }
    }

    private fun publishedDraftAppears() {
        val tag = lounge.tag()
        val host = api.user()
        val party = api.newCompanion(host, name = tag)
        api.ok(api.publish(host, party, title = tag))
        val post = (api.postRow(party) ?: error("no row for the post")).uuid.toString()

        lounge.walk(listOf("keyword" to tag)) shouldBe listOf(post)
        lounge.walk(listOf("sort" to "deadline")) shouldContain post
    }

    companion object {
        private const val DEFAULT_SIZE = 10
        private const val BIG_PAGE = 500
        private val LISTS = listOf(
            emptyList(), listOf("gender" to "F"), listOf("etc" to "SMOKE"), listOf("isInstant" to "false"),
            listOf("sort" to "views"), listOf("sort" to "deadline"),
        )
        private val ANONYMOUS_REQUESTS = mapOf(
            "조건 없음" to emptyList(),
            "검색어" to listOf("keyword" to "부산"),
            "필터와 정렬" to listOf("gender" to "F", "isInstant" to "true", "sort" to "views"),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/LoungeFilterAcceptanceTest.kt`
Cases: AC4, AC5, AC6, AC8, AC14, AC15, AC21, AC22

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
            "travelStyles" to "CAMPING", "diet" to "DONT_CARE", "etc" to "NOT_DRINK", "isInstant" to "maybe",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/LoungeKeywordAcceptanceTest.kt`
Cases: AC2, AC9, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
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

/** The lounge keyword: where it looks (AC2), special characters (AC9), blank and too long input (AC17). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class LoungeKeywordAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }

    init {
        extensions(SpringExtension())

        given("AC2 검색어가 든 곳") {
            then("AC2 제목, 내용, 여행지 이름, 지역 이름 중 하나에 든 글만 나온다") { fourPlaces() }
            then("AC2 지역 이름은 그 지역과 그 아래 지역의 글을 찾고 미지정은 찾지 않는다") { regions() }
            then("AC2 영문은 대소문자를 가리지 않는다") { letterCase() }
        }
        given("AC9 검색어의 특수 문자") {
            SYMBOLS.forEach { symbol ->
                then("AC9 '$symbol' 글자를 그대로 찾는다") { literal(symbol) }
            }
        }
        given("AC17 검색어의 길이") {
            BLANKS.forEach { (name, blank) ->
                then("AC17 $name: 검색하지 않은 것과 같다") { blankIsNoSearch(blank) }
            }
            then("AC17 1글자와 50글자는 찾고, 앞뒤 공백은 길이에 넣지 않는다") { withinTheLimit() }
            then("AC17 51글자는 400이다") { overTheLimit() }
        }
    }

    private fun fourPlaces() {
        val shelf = lounge.shelf(
            "제목" to Draft(title = "가자 부산 여행"),
            "내용" to Draft(content = "이번에 부산에서 놀아요"),
            "여행지" to Draft(location = "부산역"),
            "지역" to Draft(location = "해운대", regionCode = HAEUNDAE),
            "없음" to Draft(title = "강릉 여행", content = "강릉에서 놀아요", location = "강릉역"),
        )

        shelf.shown("keyword" to "부산") shouldContainExactlyInAnyOrder listOf("제목", "내용", "여행지", "지역")
    }

    private fun regions() {
        val shelf = lounge.shelf(
            "부산" to Draft(regionCode = BUSAN), "해운대구" to Draft(regionCode = HAEUNDAE),
            "수원시" to Draft(regionCode = SUWON), "장안구" to Draft(regionCode = JANGAN), "미지정" to Draft(),
        )

        REGION_KEYWORDS.forEach { (keyword, expected) ->
            withClue(keyword) { shelf.shown("keyword" to keyword) shouldContainExactlyInAnyOrder expected }
        }
    }

    private fun letterCase() {
        val tag = lounge.tag()
        val shelf = lounge.shelf(
            "대문자 제목" to Draft(title = tag.uppercase()),
            "소문자 내용" to Draft(content = "go $tag now"),
            "섞인 여행지" to Draft(location = tag.replaceFirstChar { it.uppercase() }),
            "없음" to Draft(),
        )

        listOf(tag, tag.uppercase(), tag.replaceFirstChar { it.uppercase() }).forEach { keyword ->
            withClue(keyword) {
                shelf.shown("keyword" to keyword) shouldContainExactlyInAnyOrder
                    listOf("대문자 제목", "소문자 내용", "섞인 여행지")
            }
        }
    }

    private fun literal(symbol: String) {
        val tag = lounge.tag()
        val exact = "$tag${symbol}끝"
        val shelf = lounge.shelf(
            "제목" to Draft(title = exact), "내용" to Draft(content = exact), "여행지" to Draft(location = exact),
            "다른 글자" to Draft(title = "$tag-끝", content = "${tag}가나끝", location = "${tag}x끝"),
            "글자 없음" to Draft(title = "${tag}끝", content = "${tag}끝", location = "${tag}끝"),
        )

        listOf(exact, "$tag$symbol", "${symbol}끝", symbol).forEach { keyword ->
            withClue(keyword) {
                shelf.shown("keyword" to keyword) shouldContainExactlyInAnyOrder listOf("제목", "내용", "여행지")
            }
        }
    }

    private fun blankIsNoSearch(blank: String) {
        lounge.shelf("글 하나" to Draft(), "글 둘" to Draft(isInstant = true))

        lounge.walk(listOf("keyword" to blank)) shouldBe lounge.walk(emptyList())
    }

    private fun withinTheLimit() {
        val longest = lounge.tag().padEnd(LIMIT, '가')
        val shelf = lounge.shelf("긴 여행지" to Draft(location = longest), "없음" to Draft())

        shelf.shown("keyword" to longest) shouldBe listOf("긴 여행지")
        shelf.shown("keyword" to "  $longest  ") shouldBe listOf("긴 여행지")
        shelf.shown("keyword" to longest.take(1)).contains("긴 여행지") shouldBe true
    }

    private fun overTheLimit() {
        listOf("가".repeat(LIMIT + 1), " ${"a".repeat(LIMIT + 1)} ").forEach { keyword ->
            lounge.list(listOf("keyword" to keyword)).status shouldBe HttpStatus.BAD_REQUEST.value()
        }
    }

    companion object {
        private const val LIMIT = 50
        private const val BUSAN = "26"
        private const val HAEUNDAE = "26350"
        private const val SUWON = "41110"
        private const val JANGAN = "41111"
        private val SYMBOLS = listOf("%", "_", "\\", "!", "|", "'")
        private val BLANKS = mapOf("빈 글자" to "", "빈칸 하나" to " ", "빈칸과 탭" to " \t ", "빈칸 51개" to " ".repeat(LIMIT + 1))
        private val REGION_KEYWORDS = mapOf(
            "부산" to listOf("부산", "해운대구"),
            "광역시" to listOf("부산", "해운대구"),
            "해운대구" to listOf("해운대구"),
            "경기" to listOf("수원시", "장안구"),
            "경기도 수원" to listOf("수원시", "장안구"),
            "경기도수원" to listOf("수원시", "장안구"),
            "장안" to listOf("장안구"),
            "미지정" to emptyList(),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/LoungeSortAcceptanceTest.kt`
Cases: AC11, AC12, AC13, AC20

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Shelf
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Instant

/** The five lounge sorts: views (AC11), deadline (AC12), participants (AC13), newest and oldest (AC20). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class LoungeSortAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }

    init {
        extensions(SpringExtension())

        given("AC11 조회순") {
            then("AC11 조회수 많은 글부터 나오고 조회 0인 글도 나오며, 보낸 방향은 무시된다") { mostViewedFirst() }
            then("AC11 조회가 늘면 앞으로 온다") { viewsMoveUp() }
        }
        given("AC12 마감 임박 순") {
            then("AC12 오늘부터 가까운 순서, 그 뒤에 출발했거나 모집 완료된 글이 늦은 시작일부터 나온다") {
                lounge.onOneKstDay { deadlineOrder() }
            }
            then("AC12 모집 완료하면 뒤로 가고 다시 모집하면 앞으로 온다") { lounge.onOneKstDay { statusMoves() } }
        }
        given("AC13 참여 인원 순") {
            then("AC13 지금 참여한 사람이 많은 글부터 나온다") { mostMembersFirst() }
        }
        given("AC20 작성 시각 순") {
            then("AC20 최신순은 내림차순, 오래된 순은 오름차순, 안 보내면 최신순이다") { creationOrder() }
        }
        given("AC20 옛 앱이 보내는 party 경로의 정렬") {
            then("AC20 조건이 있어도 없어도 그대로 동작하고 장소 없는 글이 빠지지 않는다") { legacyPaths() }
        }
        given("AC11 잘못된 정렬") {
            BAD_SORTS.forEach { (name, sorts) ->
                then("AC11 $name: 400 INVALID_INPUT_VALUE다") { refused(sorts) }
            }
        }
    }

    private fun mostViewedFirst() {
        val shelf = lounge.shelf(
            "한 번" to Draft(), "없음" to Draft(), "세 번" to Draft(), "나중에 쓴 없음" to Draft(), "두 번" to Draft(),
        )
        lounge.view(shelf["한 번"], 1)
        lounge.view(shelf["두 번"], 2)
        lounge.view(shelf["세 번"], 3)

        listOf("views", "views,desc", "views,asc").forEach { sort ->
            withClue(sort) {
                shelf.shown("sort" to sort) shouldBe listOf("세 번", "두 번", "한 번", "나중에 쓴 없음", "없음")
            }
        }
    }

    private fun viewsMoveUp() {
        val shelf = lounge.shelf("먼저 인기" to Draft(), "나중 인기" to Draft())
        lounge.view(shelf["먼저 인기"], 1)
        shelf.shown("sort" to "views") shouldBe listOf("먼저 인기", "나중 인기")

        lounge.view(shelf["나중 인기"], 2)

        shelf.shown("sort" to "views") shouldBe listOf("나중 인기", "먼저 인기")
    }

    /** Posts written in the given order, then moved to their start dates. */
    private fun starting(vararg starts: Pair<String, Instant>): Shelf {
        val shelf = lounge.shelf(*starts.map { (label, _) -> label to Draft() }.toTypedArray())
        starts.forEach { (label, start) -> lounge.moveStart(shelf[label], start) }
        return shelf
    }

    private fun deadlineOrder() {
        val api = lounge.api
        val shelf = starting(
            "모레" to api.startOf(2), "어제" to api.startOf(-1), "오늘" to api.startOf(0),
            "내일 모집 완료" to api.startOf(1), "그제" to api.startOf(-2), "내일" to api.startOf(1),
            "오늘 0시" to lounge.kstMidnight(0), "어제 끝" to lounge.kstMidnight(0).minusSeconds(1),
            "모레 모집 완료" to api.startOf(2),
        )
        lounge.setStatus(shelf["내일 모집 완료"], COMPLETED)
        lounge.setStatus(shelf["모레 모집 완료"], COMPLETED)

        listOf("deadline", "deadline,asc", "deadline,desc").forEach { sort ->
            withClue(sort) {
                shelf.shown("sort" to sort) shouldBe listOf(
                    "오늘 0시", "오늘", "내일", "모레", "모레 모집 완료", "내일 모집 완료", "어제 끝", "어제", "그제",
                )
            }
        }
    }

    private fun statusMoves() {
        val shelf = starting("내일" to lounge.api.startOf(1), "모레" to lounge.api.startOf(2))
        shelf.shown("sort" to "deadline") shouldBe listOf("내일", "모레")

        lounge.setStatus(shelf["내일"], COMPLETED)
        shelf.shown("sort" to "deadline") shouldBe listOf("모레", "내일")

        lounge.setStatus(shelf["내일"], RECRUITING)
        shelf.shown("sort" to "deadline") shouldBe listOf("내일", "모레")
    }

    private fun mostMembersFirst() {
        val shelf = lounge.shelf("둘" to Draft(), "셋이었다가 혼자" to Draft(), "셋" to Draft())
        lounge.join(shelf["둘"])
        repeat(2) { lounge.join(shelf["셋"]) }
        val left = List(2) { lounge.join(shelf["셋이었다가 혼자"]) }
        left.forEach { lounge.leave(shelf["셋이었다가 혼자"], it) }

        shelf.shown("sort" to "joined,desc") shouldBe listOf("셋", "둘", "셋이었다가 혼자")
    }

    private fun creationOrder() {
        val tag = lounge.tag()
        val shelf = lounge.shelf("둘째" to Draft(content = tag), "셋째" to Draft(content = tag), "첫째" to Draft(content = tag))
        lounge.setCreatedAt(shelf["첫째"], "2026-01-03 00:00:01")
        lounge.setCreatedAt(shelf["둘째"], "2026-01-03 00:00:02")
        lounge.setCreatedAt(shelf["셋째"], "2026-01-03 00:00:03")
        val newest = listOf("셋째", "둘째", "첫째")

        shelf.shown() shouldBe newest
        shelf.shown("sort" to "createdAt,desc") shouldBe newest
        shelf.shown("sort" to "createdAt,asc") shouldBe newest.reversed()
        shelf.shown("keyword" to tag) shouldBe newest
        shelf.shown("keyword" to tag, "sort" to "createdAt,desc") shouldBe newest
        shelf.shown("keyword" to tag, "sort" to "createdAt,asc") shouldBe newest.reversed()
    }

    private fun legacyPaths() {
        val tag = lounge.tag()
        val api = lounge.api
        val shelf = lounge.shelf(
            "나중" to Draft(title = "가", content = tag, start = api.startOf(5)),
            "먼저" to Draft(title = "다", content = tag, start = api.startOf(3)),
            "중간" to Draft(title = "나", content = tag, start = api.startOf(4)),
        )

        listOf(emptyArray(), arrayOf("keyword" to tag)).forEach { condition ->
            withClue(condition.toList().toString()) {
                shelf.shown(*condition, "sort" to "party.itinStart,asc") shouldBe listOf("먼저", "중간", "나중")
                shelf.shown(*condition, "sort" to "party.name,asc") shouldBe listOf("나중", "중간", "먼저")
                shelf.shown(*condition, "sort" to "party.place.name,asc").size shouldBe 3
            }
        }
    }

    private fun refused(sorts: List<String>) {
        listOf(emptyList(), listOf("keyword" to "부산", "gender" to "F")).forEach { conditions ->
            val reply = lounge.list(conditions + sorts.map { "sort" to it })
            withClue("$conditions") { lounge.api.shouldFail(reply, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE") }
        }
    }

    companion object {
        private val BAD_SORTS = mapOf(
            "조회순과 작성 시각을 함께 보냄" to listOf("views", "createdAt,desc"),
            "작성 시각과 마감 임박 순을 함께 보냄" to listOf("createdAt,desc", "deadline"),
            "조회순과 마감 임박 순을 함께 보냄" to listOf("views", "deadline"),
            "한 값에 조회순과 작성 시각을 함께 적음" to listOf("views,createdAt"),
            "없는 정렬" to listOf("nope,desc"),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/LoungePagingAcceptanceTest.kt`
Cases: AC3, AC16

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Shelf
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles

/** Keyword, filters, sort and page together (AC3); empty results and equal sort values over pages (AC16). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class LoungePagingAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }
    private val api get() = lounge.api

    /** Which conditions a post meets, or which conditions a request sends. */
    private data class Marks(val keyword: Boolean, val gender: Boolean, val instant: Boolean) {
        fun meets(asked: Marks): Boolean =
            (keyword || !asked.keyword) && (gender || !asked.gender) && (instant || !asked.instant)
    }

    init {
        extensions(SpringExtension())

        given("AC3 검색어, 필터, 정렬, 페이지를 함께 보냄") {
            then("AC3 보낸 조건에 모두 맞는 글만 나오고 전체 개수도 걸러진 수다(모든 조합)") { everyCombination() }
            SORTED.forEach { (sort, order) ->
                then("AC3 정렬 $sort: 걸러진 글이 그 순서로 쪽이 나뉜다") { sortedPages(sort, order) }
            }
        }
        given("AC16 맞는 글이 없음") {
            then("AC16 빈 페이지 200이다") { nothingFound() }
            then("AC16 마지막 쪽 다음은 빈 페이지 200이고 전체 개수는 그대로다") { pastTheEnd() }
        }
        given("AC16 정렬 값이 같은 글이 여러 쪽에 걸침") {
            TIE_ORDERS.forEach { (sort, newestFirst) ->
                then("AC16 정렬 '$sort': 글 번호로 순서가 정해지고 겹치거나 빠지지 않는다") { ties(sort, newestFirst) }
            }
            then("AC16 모집 완료된 글끼리도 마감 임박 순에서 겹치거나 빠지지 않는다") { closedTies() }
            then("AC16 조건 없는 목록도 같은 작성 시각에서 글 번호로 순서가 정해진다") { tiesWithoutConditions() }
            WALKED_SORTS.forEach { sort ->
                then("AC16 정렬 '$sort': 전체 목록을 끝까지 넘기면 모든 글이 한 번씩 나온다") { wholeWalk(sort) }
            }
        }
    }

    private fun everyMarks(): List<Marks> {
        val both = listOf(true, false)
        return both.flatMap { keyword -> both.flatMap { gender -> both.map { Marks(keyword, gender, it) } } }
    }

    private fun everyCombination() {
        val tag = lounge.tag()
        val drafts = everyMarks().map { post ->
            val gender = if (post.gender) "F" else "M"
            val content = if (post.keyword) "글 $tag" else "글"
            "$post" to Draft(content = content, isInstant = post.instant, wants = mapOf("gender" to listOf(gender)))
        }
        val shelf = lounge.shelf(*drafts.toTypedArray())

        everyMarks().forEach { asked ->
            val params = listOfNotNull(
                ("keyword" to tag).takeIf { asked.keyword }, ("gender" to "F").takeIf { asked.gender },
                ("isInstant" to "true").takeIf { asked.instant },
            )
            val expected = everyMarks().filter { it.meets(asked) }.map { "$it" }
            withClue("$asked") {
                shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder expected
                // Only the keyword keeps other tests' posts out of the total.
                if (asked.keyword) api.total(lounge.page(params, 0, 1)) shouldBe expected.size.toLong()
            }
        }
    }

    /** Five matching posts whose creation, start and view orders all differ, and two that miss one condition. */
    private fun sortedShelf(tag: String): Shelf {
        val woman = mapOf("gender" to listOf("F"))
        val startDays = listOf(3L, 1L, 5L, 2L, 4L)
        val matching = startDays.mapIndexed { index, days ->
            "${index + 1}" to Draft(content = tag, wants = woman, start = api.startOf(days))
        }
        val shelf = lounge.shelf(
            *matching.toTypedArray(),
            "성별이 다름" to Draft(content = tag, wants = mapOf("gender" to listOf("M"))),
            "검색어가 없음" to Draft(wants = woman),
        )
        repeat(matching.size) { lounge.setCreatedAt(shelf["${it + 1}"], "2026-01-04 00:00:0$it") }
        lounge.view(shelf["3"], 2)
        lounge.view(shelf["1"], 1)
        return shelf
    }

    private fun sortedPages(sort: String, order: List<String>) {
        val tag = lounge.tag()
        val shelf = sortedShelf(tag)
        val params = listOf("keyword" to tag, "gender" to "F", "sort" to sort)

        val pages = List(3) { lounge.page(params, it, 2) }

        pages.map { shelf.named(lounge.uuids(it)) } shouldBe order.chunked(2)
        pages.map { api.total(it) } shouldBe listOf(5L, 5L, 5L)
    }

    private fun nothingFound() {
        val tag = lounge.tag()
        lounge.shelf("남성" to Draft(content = tag, wants = mapOf("gender" to listOf("M"))))

        listOf(listOf("keyword" to lounge.tag()), listOf("keyword" to tag, "gender" to "F")).forEach { conditions ->
            listOf("createdAt,desc", "views", "deadline").forEach { sort ->
                val page = lounge.page(conditions + ("sort" to sort), 0, 10)
                withClue("$conditions $sort") {
                    page.path("content").isArray shouldBe true
                    lounge.uuids(page) shouldBe emptyList()
                    api.total(page) shouldBe 0L
                }
            }
        }
    }

    private fun pastTheEnd() {
        val tag = lounge.tag()
        lounge.shelf("하나" to Draft(content = tag), "둘" to Draft(content = tag))

        listOf("createdAt,desc", "views", "deadline").forEach { sort ->
            val page = lounge.page(listOf("keyword" to tag, "sort" to sort), 1, 2)
            withClue(sort) {
                lounge.uuids(page) shouldBe emptyList()
                api.total(page) shouldBe 2L
            }
        }
    }

    /** Five posts equal in creation time, start, members and views, labelled in the order written. */
    private fun tiedShelf(tag: String, createdAt: String): Shelf {
        val start = api.startOf(Lounge.DEFAULT_DAYS_AHEAD)
        val shelf = lounge.shelf(*WRITTEN.map { it to Draft(content = tag, start = start) }.toTypedArray())
        WRITTEN.forEach { lounge.setCreatedAt(shelf[it], createdAt) }
        return shelf
    }

    private fun ties(sort: String, newestFirst: Boolean) {
        val tag = lounge.tag()
        val shelf = tiedShelf(tag, "2026-01-02 00:00:00")
        val params = listOf("keyword" to tag) + listOf("sort" to sort).filter { sort != NO_SORT }

        shelf.named(lounge.walk(params, 2)) shouldBe if (newestFirst) WRITTEN.reversed() else WRITTEN
    }

    private fun closedTies() {
        val tag = lounge.tag()
        val shelf = tiedShelf(tag, "2026-01-02 00:00:00")
        WRITTEN.forEach { lounge.setStatus(shelf[it], COMPLETED) }

        shelf.named(lounge.walk(listOf("keyword" to tag, "sort" to "deadline"), 2)) shouldBe WRITTEN.reversed()
    }

    private fun tiesWithoutConditions() {
        // Years no other test uses, so these posts open the newest and the oldest list.
        val newest = tiedShelf(lounge.tag(), "2037-01-01 00:00:00")
        val oldest = tiedShelf(lounge.tag(), "1999-01-01 00:00:00")

        firstFive(newest, emptyList()) shouldBe WRITTEN.reversed()
        firstFive(newest, listOf("sort" to "createdAt,desc")) shouldBe WRITTEN.reversed()
        firstFive(oldest, listOf("sort" to "createdAt,asc")) shouldBe WRITTEN
    }

    private fun firstFive(shelf: Shelf, params: List<Pair<String, String>>): List<String> =
        shelf.named((0..2).flatMap { lounge.uuids(lounge.page(params, it, 2)) }.take(WRITTEN.size))

    private fun wholeWalk(sort: String) {
        tiedShelf(lounge.tag(), "2026-01-02 00:00:00")
        val params = listOf("sort" to sort)

        val walked = lounge.walk(params, WALK_SIZE)

        walked.toSet().size shouldBe walked.size
        walked.size.toLong() shouldBe api.total(lounge.page(params, 0, 1))
    }

    companion object {
        private const val NO_SORT = "없음"
        private const val WALK_SIZE = 7
        private val WRITTEN = listOf("1", "2", "3", "4", "5")
        private val SORTED = mapOf(
            "createdAt,desc" to listOf("5", "4", "3", "2", "1"),
            "createdAt,asc" to listOf("1", "2", "3", "4", "5"),
            "views" to listOf("3", "1", "5", "4", "2"),
            "deadline" to listOf("2", "4", "1", "5", "3"),
        )

        /** Sort to whether equal posts come newest id first. */
        private val TIE_ORDERS = mapOf(
            NO_SORT to true, "createdAt,desc" to true, "createdAt,asc" to false, "joined,desc" to true,
            "joined,asc" to false, "views" to true, "views,asc" to true, "deadline" to true, "deadline,asc" to true,
        )
        private val WALKED_SORTS = listOf("createdAt,desc", "createdAt,asc", "joined,desc", "views", "deadline")
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/PreferenceOptionAcceptanceTest.kt`
Cases: AC7, AC22

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.NOT_SMOKE
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.OTHER_DIET
import com.dogGetDrunk.meetjyou.support.GoogleIdTokenStubs
import com.fasterxml.jackson.databind.JsonNode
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
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.test.context.ActiveProfiles
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * The new values, diet "기타" and etc "비흡연자", are saved and read back through sign-up, profile update and
 * a post's companion spec (AC7), also next to "흡연" (AC22).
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
class PreferenceOptionAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }
    private val api get() = lounge.api
    private val addresses = AtomicInteger()

    init {
        extensions(SpringExtension())

        given("AC7 가입") {
            then("AC7 새 값으로 가입하면 내 프로필에서 그대로 읽힌다") { signUp() }
        }
        given("AC7 프로필 수정") {
            then("AC7 새 값으로 바꾸면 그대로 읽히고, 옛 값으로 되돌리면 새 값이 없어진다") { updateProfile() }
            then("AC7 옛 값과 새 값을 함께 저장할 수 있다") { mixedProfile() }
        }
        given("AC7 모집글 동행자 조건") {
            then("AC7 새 값으로 쓴 글이 상세와 목록에서 그대로 읽힌다") { createPost() }
            then("AC7 글을 새 값으로 고치면 그대로 읽힌다") { updatePost() }
        }
        given("AC22 '흡연'과 '비흡연자'를 함께 저장") {
            then("AC22 프로필에 막지 않고 저장된다") { bothOnProfile() }
        }
    }

    private fun profileBody(diet: List<String>, etc: List<String>): Map<String, Any?> = mapOf(
        "nickname" to lounge.tag(), "bio" to null, "gender" to "F", "age" to "TWENTY",
        "personalities" to listOf("SOCIAL"), "travelStyles" to listOf("FOOD"), "diet" to diet, "etc" to etc,
    )

    private fun profile(token: String): JsonNode =
        api.ok(lounge.reply(lounge.send(HttpMethod.GET, "/users/me/profile", token)))

    private fun update(token: String, diet: List<String>, etc: List<String>) {
        api.ok(lounge.reply(lounge.send(HttpMethod.PUT, "/users/me", token, profileBody(diet, etc))))
    }

    private fun values(node: JsonNode, field: String): List<String> = node.path(field).map { it.asText() }

    /** Signs up with Google, whose token check is the only mocked step, and returns the access token. */
    private fun register(diet: List<String>, etc: List<String>): String {
        // Auth routes are limited per address, so every sign-up comes from its own.
        val address = mapOf("X-Forwarded-For" to "10.64.0.${addresses.incrementAndGet()}")
        val issued = lounge.send(HttpMethod.POST, "/auth/nonce", null, null, address)
        val cookie = issued.headers[HttpHeaders.SET_COOKIE].orEmpty()
            .first { it.startsWith("JSESSIONID") }.substringBefore(";")
        val nonce = lounge.reply(issued).json.path("nonce").asText()
        val subject = "lounge-${UUID.randomUUID()}"
        val verifier = context.getBean(GoogleIdTokenVerifier::class.java)
        val idToken = GoogleIdTokenStubs.acceptAs(verifier, subject, "$subject@gmail.com", nonce)
        val body = profileBody(diet, etc) + mapOf(
            "authProvider" to "GOOGLE", "idToken" to idToken, "agreedTermsUuids" to emptyList<String>(),
        )
        val headers = address + (HttpHeaders.COOKIE to cookie)
        val joined = lounge.reply(lounge.send(HttpMethod.POST, "/auth/registration", null, body, headers))
        return api.ok(joined).path("accessToken").asText()
    }

    private fun signUp() {
        val saved = profile(register(listOf(OTHER_DIET), listOf(NOT_SMOKE)))

        values(saved, "diet") shouldBe listOf(OTHER_DIET)
        values(saved, "etc") shouldBe listOf(NOT_SMOKE)
    }

    private fun updateProfile() {
        val token = api.token(api.profiledUser())

        update(token, listOf(OTHER_DIET), listOf(NOT_SMOKE))
        values(profile(token), "diet") shouldBe listOf(OTHER_DIET)
        values(profile(token), "etc") shouldBe listOf(NOT_SMOKE)

        update(token, listOf("VEGAN"), listOf("DRINK"))
        values(profile(token), "diet") shouldBe listOf("VEGAN")
        values(profile(token), "etc") shouldBe listOf("DRINK")
    }

    private fun mixedProfile() {
        val token = api.token(api.profiledUser())

        update(token, listOf("VEGAN", OTHER_DIET), listOf("DRINK", NOT_SMOKE))

        values(profile(token), "diet") shouldContainExactlyInAnyOrder listOf("VEGAN", OTHER_DIET)
        values(profile(token), "etc") shouldContainExactlyInAnyOrder listOf("DRINK", NOT_SMOKE)
    }

    private fun createPost() {
        val tag = lounge.tag()
        val wants = mapOf("diet" to listOf(OTHER_DIET), "etc" to listOf(NOT_SMOKE))
        val listing = lounge.write(Draft(content = tag, wants = wants))

        val listed = api.items(lounge.page(listOf("keyword" to tag), 0, 10)).single()

        listOf(lounge.detail(listing), listed).forEach { post ->
            values(post.path("companionSpec"), "diet") shouldBe listOf(OTHER_DIET)
            values(post.path("companionSpec"), "etc") shouldBe listOf(NOT_SMOKE)
        }
    }

    private fun updatePost() {
        val listing = lounge.write(Draft(wants = mapOf("diet" to listOf("VEGAN"), "etc" to listOf("SMOKE"))))
        val body = mapOf(
            "title" to "고친 글", "content" to "고친 내용", "isInstant" to false, "isPlanPublic" to null,
            "companionSpec" to mapOf("diet" to listOf(OTHER_DIET), "etc" to listOf(NOT_SMOKE)),
        )

        api.ok(api.put(listing.host, "/posts/${listing.uuid}", body))

        val spec = lounge.detail(listing).path("companionSpec")
        values(spec, "diet") shouldBe listOf(OTHER_DIET)
        values(spec, "etc") shouldBe listOf(NOT_SMOKE)
    }

    private fun bothOnProfile() {
        val token = api.token(api.profiledUser())

        update(token, emptyList(), listOf("SMOKE", NOT_SMOKE))

        values(profile(token), "etc") shouldContainExactlyInAnyOrder listOf("SMOKE", NOT_SMOKE)
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/lounge/LoungeSearchAcceptanceDockerTest.kt`
Cases: AC2, AC3, AC5, AC7, AC9, AC11, AC12, AC16

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.MeetjyouApplication
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.core.env.Environment
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.URI
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The lounge search on a Flyway-migrated MySQL: collation and escape characters (AC2, AC9), the two named
 * sorts (AC11, AC12) with their ties over pages (AC16), filters with a keyword (AC3, AC5) and the seeded
 * rows behind the new values (AC7). H2 compares text differently and has no seed, so it cannot show these.
 */
@SpringBootTest(
    classes = [MeetjyouApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@MockBean(FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class)
class LoungeSearchAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var environment: Environment

    private data class Draft(
        val title: String = "동행 구함",
        val content: String = "같이 가실 분",
        val location: String = "바다",
        val regionCode: String? = null,
        val wants: Map<String, List<String>>? = null,
    )

    private data class Listing(val uuid: String, val host: User)

    private val start: Instant by lazy { startOf(2) }

    init {
        extensions(SpringExtension())

        given("AC2 MySQL에서 검색") {
            then("AC2 제목, 내용, 여행지 이름, 지역 이름 중 하나에 든 글만 나온다") { fourPlaces() }
            then("AC2 영문은 대소문자를 가리지 않는다") { letterCase() }
        }
        given("AC9 MySQL에서 특수 문자 검색") {
            SYMBOLS.forEach { symbol -> then("AC9 '$symbol' 글자를 그대로 찾는다") { literal(symbol) } }
        }
        given("AC11 MySQL의 조회순") {
            then("AC11 조회수 많은 글부터, 집계 행이 없거나 0인 글은 뒤에 나온다") { mostViewedFirst() }
        }
        given("AC12 MySQL의 마감 임박 순") {
            then("AC12 오늘부터 가까운 순서, 그 뒤에 출발했거나 모집 완료된 글이 나온다") { onOneKstDay { deadlineOrder() } }
        }
        given("AC16 MySQL에서 정렬 값이 같은 글") {
            listOf("views", "deadline", "createdAt,desc").forEach { sort ->
                then("AC16 정렬 $sort: 쪽을 넘겨도 겹치거나 빠지지 않는다") { ties(sort) }
            }
        }
        given("AC5 MySQL에서 필터와 검색어") {
            then("AC3 AC5 '비흡연자' 필터와 검색어가 함께 적용되고 전체 개수도 걸러진 수다") { filterWithKeyword() }
        }
        given("AC7 MySQL에 새 값 저장") {
            then("AC7 프로필 수정과 모집글 조건에 저장되고 그대로 읽힌다") { savesNewValues() }
        }
    }

    private fun fourPlaces() {
        val shelf = shelf(
            "제목" to Draft(title = "가자 부산 여행"), "내용" to Draft(content = "이번에 부산에서 놀아요"),
            "여행지" to Draft(location = "부산역"), "지역" to Draft(location = "해운대", regionCode = "26350"),
            "없음" to Draft(location = "강릉"),
        )

        shown(shelf, "keyword" to "부산") shouldContainExactlyInAnyOrder listOf("제목", "내용", "여행지", "지역")
    }

    private fun letterCase() {
        val tag = tag()
        val shelf = shelf(
            "대문자 제목" to Draft(title = tag.uppercase()), "소문자 내용" to Draft(content = tag),
            "대문자 여행지" to Draft(location = tag.uppercase()), "없음" to Draft(),
        )

        listOf(tag, tag.uppercase()).forEach { keyword ->
            withClue(keyword) {
                shown(shelf, "keyword" to keyword) shouldContainExactlyInAnyOrder
                    listOf("대문자 제목", "소문자 내용", "대문자 여행지")
            }
        }
    }

    private fun literal(symbol: String) {
        val tag = tag()
        val exact = "$tag${symbol}끝"
        val shelf = shelf(
            "제목" to Draft(title = exact), "내용" to Draft(content = exact), "여행지" to Draft(location = exact),
            "다른 글자" to Draft(title = "$tag-끝", content = "${tag}가나끝", location = "${tag}x끝"),
            "글자 없음" to Draft(title = "${tag}끝", content = "${tag}끝", location = "${tag}끝"),
        )

        listOf(exact, "$tag$symbol", "${symbol}끝", symbol).forEach { keyword ->
            withClue(keyword) {
                shown(shelf, "keyword" to keyword) shouldContainExactlyInAnyOrder listOf("제목", "내용", "여행지")
            }
        }
    }

    private fun mostViewedFirst() {
        val shelf = shelf("한 번" to Draft(), "행 없음" to Draft(), "세 번" to Draft(), "0인 행" to Draft())
        mapOf("한 번" to 1, "세 번" to 3, "0인 행" to 0).forEach { (label, views) ->
            jdbc.update(
                "INSERT INTO post_view_counts (post_id, views) SELECT id, ? FROM post WHERE uuid = ?",
                views, shelf.getValue(label).uuid,
            )
        }

        shown(shelf, "sort" to "views") shouldBe listOf("세 번", "한 번", "0인 행", "행 없음")
    }

    private fun deadlineOrder() {
        val midnight = LocalDate.now(KST).atStartOfDay(KST).toInstant()
        val starts = listOf(
            "모레" to startOf(2), "어제 끝" to midnight.minusSeconds(1), "내일 모집 완료" to startOf(1),
            "그제" to startOf(-2), "내일" to startOf(1), "오늘 0시" to midnight, "오늘" to startOf(0),
        )
        val shelf = shelf(*starts.map { (label, _) -> label to Draft() }.toTypedArray())
        starts.forEach { (label, moved) -> moveStart(shelf.getValue(label), moved) }
        val closed = shelf.getValue("내일 모집 완료")
        val status = mapOf("status" to "RECRUITMENT_COMPLETED")
        call(closed.host, HttpMethod.PATCH, "/posts/${closed.uuid}/status", status)

        shown(shelf, "sort" to "deadline") shouldBe
            listOf("오늘 0시", "오늘", "내일", "모레", "내일 모집 완료", "어제 끝", "그제")
    }

    private fun ties(sort: String) {
        val tag = tag()
        val written = listOf("1", "2", "3", "4", "5")
        val shelf = shelf(*written.map { it to Draft(content = tag) }.toTypedArray())
        shelf.values.forEach {
            jdbc.update("UPDATE post SET created_at = '2026-01-02 00:00:00' WHERE uuid = ?", it.uuid)
        }
        val labels = shelf.entries.associate { (label, listing) -> listing.uuid to label }

        val pages = List(3) { list("keyword" to tag, "sort" to sort, "page" to "$it", "size" to "2") }

        pages.flatMap { uuids(it) }.map { labels[it] } shouldBe written.reversed()
        pages.map { total(it) } shouldBe listOf(5L, 5L, 5L)
    }

    private fun filterWithKeyword() {
        val tag = tag()
        val shelf = shelf(
            "비흡연자" to Draft(content = tag, wants = mapOf("etc" to listOf(NOT_SMOKE))),
            "흡연" to Draft(content = tag, wants = mapOf("etc" to listOf("SMOKE"))),
            "무관" to Draft(content = tag, wants = mapOf("etc" to listOf("DONT_CARE"))),
            "비움" to Draft(content = tag),
            "검색어 없음" to Draft(wants = mapOf("etc" to listOf(NOT_SMOKE))),
        )

        shown(shelf, "keyword" to tag, "etc" to NOT_SMOKE) shouldContainExactlyInAnyOrder listOf("비흡연자", "무관", "비움")
        total(list("keyword" to tag, "etc" to NOT_SMOKE, "size" to "1")) shouldBe 3L
    }

    private fun savesNewValues() {
        val user = user()
        val body = mapOf(
            "nickname" to tag(), "bio" to null, "gender" to "F", "age" to "TWENTY",
            "personalities" to listOf("SOCIAL"), "travelStyles" to emptyList<String>(),
            "diet" to listOf(OTHER_DIET), "etc" to listOf(NOT_SMOKE),
        )
        call(user, HttpMethod.PUT, "/users/me", body)
        val post = write(Draft(wants = mapOf("diet" to listOf(OTHER_DIET), "etc" to listOf(NOT_SMOKE))))

        val profile = call(user, HttpMethod.GET, "/users/me/profile")
        val spec = call(post.host, HttpMethod.GET, "/posts/${post.uuid}").path("companionSpec")

        listOf(profile, spec).forEach { saved ->
            saved.path("diet").map { it.asText() } shouldBe listOf(OTHER_DIET)
            saved.path("etc").map { it.asText() } shouldBe listOf(NOT_SMOKE)
        }
    }

    private fun tag(): String = List(TAG_LENGTH) { ('a'..'z').random() }.joinToString("")

    private fun user(): User {
        val tag = tag()
        return users.save(User(null, tag, AuthProvider.KAKAO, tag))
    }

    /** 10:00 KST [daysAhead] days from today. */
    private fun startOf(daysAhead: Long): Instant =
        LocalDate.now(KST).plusDays(daysAhead).atTime(START_HOUR, 0).atZone(KST).toInstant()

    private fun shelf(vararg drafts: Pair<String, Draft>): Map<String, Listing> =
        drafts.toMap().mapValues { write(it.value) }

    private fun write(draft: Draft): Listing {
        val host = user()
        val companion = mapOf(
            "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(TRIP_LENGTH).toString(),
            "location" to draft.location, "regionCode" to draft.regionCode,
        )
        val body = mapOf(
            "title" to draft.title, "content" to draft.content, "isInstant" to false,
            "companionSpec" to draft.wants, "companion" to companion,
        )
        return Listing(call(host, HttpMethod.POST, "/posts", body).path("uuid").asText(), host)
    }

    /** No route accepts a start in the past, so the stored one is shifted in SQL. */
    private fun moveStart(listing: Listing, to: Instant) {
        val seconds = Duration.between(start, to).seconds
        jdbc.update(
            "UPDATE post SET itin_start = TIMESTAMPADD(SECOND, ?, itin_start), " +
                "itin_finish = TIMESTAMPADD(SECOND, ?, itin_finish) WHERE uuid = ?",
            seconds, seconds, listing.uuid,
        )
    }

    private fun shown(shelf: Map<String, Listing>, vararg params: Pair<String, String>): List<String> {
        val labels = shelf.entries.associate { (label, listing) -> listing.uuid to label }
        return uuids(list(*params, "size" to "$BIG_PAGE")).mapNotNull { labels[it] }
    }

    private fun list(vararg params: Pair<String, String>): JsonNode {
        val query = params.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }
        return call(user(), HttpMethod.GET, "/posts?$query")
    }

    private fun uuids(page: JsonNode): List<String> = page.path("content").map { it.path("uuid").asText() }

    private fun total(page: JsonNode): Long =
        (page.get("totalElements") ?: page.path("page").path("totalElements")).asLong()

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null): JsonNode {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        // A ready URI: a string would go through template expansion and encode `%` a second time.
        val uri = URI.create("http://localhost:${environment.getRequiredProperty("local.server.port")}/api/v1$path")
        val response = rest.exchange(uri, method, HttpEntity(body, headers), String::class.java)
        withClue("$method $path: ${response.statusCode} ${response.body}") {
            response.statusCode.is2xxSuccessful shouldBe true
        }
        return mapper.readTree(response.body.orEmpty())
    }

    /** Runs a story that depends on today's date once more if midnight in Korea passed during it. */
    private fun onOneKstDay(story: () -> Unit) {
        val day = LocalDate.now(KST)
        val failure = runCatching(story).exceptionOrNull() ?: return
        if (day == LocalDate.now(KST)) throw failure
        story()
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val OTHER_DIET = "OTHER"
        private const val NOT_SMOKE = "NOT_SMOKE"
        private const val CAPACITY = 4
        private const val TAG_LENGTH = 8
        private const val START_HOUR = 10
        private const val BIG_PAGE = 500
        private val TRIP_LENGTH: Duration = Duration.ofDays(2)
        private val KST: ZoneId = ZoneId.of("Asia/Seoul")
        private val SYMBOLS = listOf("%", "_", "\\", "!", "|", "'")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
        }
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/lounge/PreferenceOptionMigrationAcceptanceDockerTest.kt`
Cases: AC19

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

        migrate(db)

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

- Q1: What does a filter parameter sent with an empty value (`gender=`, `isInstant=`) mean? The spec settles "absent = no condition" and "unknown value → 400" but not an empty value. No test covers it.
- Q2: How is an emoji counted in the 50-character keyword limit, as one character or as the two UTF-16 units a plain length check counts? The limit tests use only characters where both counts agree.
