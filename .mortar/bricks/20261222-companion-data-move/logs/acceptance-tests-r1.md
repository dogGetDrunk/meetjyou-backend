## Technique tables

### Equivalence partitioning

| Input / state | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| DB before the migration | empty at the version before the companion migration; empty from version 0; old party data (party with post, party without post, members, applications, plan copy with marker, chat room, participants, messages, read cursor, companion spec, views, view logs) plus accounts, personal plans, markers and creation keys | — | AC1, AC2 |
| Foreign keys on `post.party_id` / `post.plan_id` | default names (one each); `party_id` renamed and doubled (two keys) with `plan_id` key dropped (zero) | — | AC1 |
| Idempotency keys before the migration | `CREATE_PARTY`, `CREATE_POST` (deleted); `CREATE_PLAN` (kept) | — | AC1, AC17 |
| Companion visibility | hidden after `POST /parties`; visible after `POST /posts`; hidden again after `DELETE /posts`; visible again after republishing | second attach while visible (409) | AC7, AC8, AC9, AC12, AC13, AC15 |
| Party uuid on an old route | legacy uuid of an existing companion | uuid that exists nowhere, which is how a migrated-away party looks to the API (404) | AC7, AC17 |
| Idempotency key on `POST /posts` | none; same key resent in sequence; same key sent at once (MySQL) | — | AC8 |
| Caller | current host; JOINED member; outsider; admin | non-host on host-only writes (403) | AC7, AC11, AC18 |
| Progress | in progress | completed: writes refused (409) | AC18, AC11 |
| Post status | RECRUITING (OPEN, apply accepted) | RECRUITMENT_COMPLETED (CLOSED, apply refused with `PARTY_RECRUITMENT_CLOSED`) | AC15 |
| Rename value | 20 characters | 21 characters, blank (400) | AC10 |
| Sort parameter | translated `party.X` on post and membership lists; `X` on `/parties`; flipped `recruitmentStatus`; default sort with no parameter | unknown path, post-only property on `/parties`, `post.X` on a membership list (all 400 `INVALID_INPUT_VALUE`) | AC16 |
| Image route target | visible companion (post image objects); hidden companion (upload goes to the hidden uuid, read gives 204 or null) | unknown party (404 or null); non-host (403); completed (409) | AC11 |
| Daily sweep objects | `image/post/` of a visible post or a hidden post (kept) | any `image/party/` object; `image/post/` of a uuid with no row (deleted) | AC11 |
| Exit | host with other members (hand-over); lone host with a visible post; lone host with a hidden post; done by leave and by withdrawal | — | AC20 |
| Notification | join request, approve, reject, auto-reject on completion; a resent pending request (deduplicated) | — | AC21 |
| Load-test tool | seed then cleanup; `plan` on the current schema | an undeclared foreign key to `post` (refused) | AC22 |
| Code and rule files | companion entities and repositories present | `Party`, `PartyRepository` and the other old entity or repository names present; a `paths:` glob that matches no file | AC4, AC5 |

### Boundary value analysis

| Ordered value | Boundaries tested |
|---|---|
| Rename length (`@Size(max = 20)`, `@NotBlank`) | 0 (blank → 400), 20 (accepted), 21 (400) |
| Foreign keys per column handled by the migration | 0 (`plan_id`), 1 (default), 2 (`party_id` renamed and doubled) |
| Other members when the host exits | 0 (companion deleted), 1 or more (hand-over to the earliest joined) |
| Data rows before the migration | 0 (empty DB), many (seeded scene) |
| `joined` after approve and leave | +1 then back to the original value, with `lastEditedAt` unchanged |
| Time window of a republish | `created_at` falls between the instant before the request and the instant after it, within 1 ms |

### Decision table: completed companion writes (AC18)

| Route | Host | JOINED non-host member | Any caller |
|---|---|---|---|
| `PUT /posts/{u}`, `PATCH /posts/{u}/status` (RECRUITING), `DELETE /posts/{u}`, post image upload and delete, party image upload, confirm and delete, `PATCH /parties/{p}`, `PUT /parties/{p}/plan`, `/plan/markers`, `/plan/notice` | 409 `PARTY_COMPLETED` | 403 | — |
| `POST /parties/{p}/join-requests` | — | — | 409 `PARTY_COMPLETED` |
| STOMP SEND on the room | `CHATROOM_ACCESS_DENIED` on `/user/queue/errors` | — | — |

### Decision table: old party image routes (AC11)

| Route | Visible, host | Hidden, host | Unknown party | Non-host | Completed, host |
|---|---|---|---|---|---|
| upload PAR | 200, PARs for `image/post/<post uuid>` original and thumbnail | 200, PARs for the hidden uuid, and publishing keeps that uuid | — | 403 | 409 |
| confirm | 204, no storage call | — | — | 403 | 409 |
| original download | 200, PAR for the post original | 204 | 404 | — | — |
| thumbnail batch | PAR | null | null | — | — |
| delete | 204, deletes both post objects and no `image/party/` object; the next read answers like the post image route | — | — | 403 | 409 |
| `imageState` | INHERITED | — | — | — | — |

### Decision table: host exit (AC20)

| Others JOINED | Post | Exit | Outcome |
|---|---|---|---|
| yes | visible | leave or withdraw | the earliest joined member becomes HOST and gets `PARTY_HOST_DELEGATED`; the post stays |
| no | visible | leave | post, members, applications, plan copy with markers, chat room and its rows are deleted; the pending applicant gets `PARTY_DELETED`; both post images are deleted |
| no | hidden | withdraw | same deletion, and the deleted images are those of the hidden uuid |

### Decision table: recruitment (AC15)

| Post status | `recruitmentStatus` | Join request |
|---|---|---|
| RECRUITING | OPEN | 201 |
| RECRUITMENT_COMPLETED | CLOSED | 409 `PARTY_RECRUITMENT_CLOSED` |
| closed, then deleted, then republished | OPEN | 201 |

### Decision table: races on MySQL (AC8, AC19)

| Pair | Allowed outcomes | Invariant afterwards |
|---|---|---|
| same-key publish × 2 | both 2xx with the same uuid | one visible post |
| complete × join request | complete 204; join 201 or 409 `PARTY_COMPLETED` | COMPLETED, no PENDING application |
| join × join (same pair) | both 201 | exactly one application, PENDING |
| post update × complete | complete 204; update 200 or 409 `PARTY_COMPLETED` | COMPLETED, post RECRUITMENT_COMPLETED |
| approve × withdrawal | withdrawal 2xx, or 409 `CONCURRENT_REQUEST_CONFLICT` with approve 204; approve never 5xx and never `CONCURRENT_REQUEST_CONFLICT` | `joined` = JOINED members; a withdrawn applicant is not JOINED |

### State transitions

| From | Event | To | Must not happen |
|---|---|---|---|
| (none) | `POST /parties` | hidden, RECRUITING, OPEN | listed among posts; counted in post totals |
| hidden | `POST /posts` | visible; createdAt = publish time; author = requester; `isPlanPublic` = request value | — |
| visible | `POST /posts` again | — | a second post (409) |
| visible | `DELETE /posts/{u}` | hidden; new uuid; empty content; no companion spec, views or view logs; image cleanup event | old uuid resolving on a post route; members or chat removed |
| RECRUITING | PATCH status closed | RECRUITMENT_COMPLETED (CLOSED) | — |
| closed and hidden | republish | RECRUITING (OPEN) | staying CLOSED |
| in progress | complete | COMPLETED, stored on the post row | later writes or chat sends succeeding |
| lone host companion | host leaves or withdraws | deleted | orphan rows |
| old schema | migration | companion schema | old party, post, application, membership or chat rows surviving; accounts or personal plans changing |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/support/LegacyApi.kt`
Cases: AC3, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16, AC17, AC18, AC20, AC21

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion.support

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

// Own in-memory database for the companion acceptance specs: list totals are compared before and
// after a request, so no other spec's rows may land in between. Same annotations in every spec,
// so Spring caches one context for all of them.
const val COMPANION_ACCEPTANCE_H2_URL =
    "jdbc:h2:mem:companion_acceptance;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

data class Reply(val status: Int, val body: String?, val json: JsonNode) {
    val errorCode: String? get() = json.path("errorCode").textValue()
}

data class PostRow(val id: Long, val uuid: UUID, val hidden: Boolean, val content: String, val authorId: Long)

data class OutboxRow(val type: String, val data: JsonNode, val dedupKey: String?)

/**
 * HTTP and SQL access shared by the companion acceptance specs. Requests go through the routes the
 * old app calls; SQL reads only the tables and columns the brick spec settles (post, companion_*,
 * chat_room, comp_preference, post_view_*, notification_outbox).
 */
class LegacyApi(context: ApplicationContext) {
    private val rest = context.getBean(TestRestTemplate::class.java)
    private val jwt = context.getBean(JwtProvider::class.java)
    private val users = context.getBean(UserRepository::class.java)
    private val preferences = context.getBean(PreferenceRepository::class.java)
    private val userPreferences = context.getBean(UserPreferenceRepository::class.java)
    private val mapper = context.getBean(ObjectMapper::class.java)
    val jdbc: JdbcTemplate = context.getBean(JdbcTemplate::class.java)

    fun user(role: Role = Role.USER): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, role))
    }

    /** A user holding the preferences sign-up requires, so the public profile route can read it. */
    fun profiledUser(): User {
        val user = user()
        val rows = REQUIRED_PREFERENCES.map { (type, name) -> preference(type, name) }
        userPreferences.saveAll(rows.map { UserPreference(user, it) })
        return user
    }

    fun token(user: User): String = jwt.generateAccessToken(user.uuid, user.role)

    fun call(user: User, method: HttpMethod, path: String, body: Any? = null, key: String? = null): Reply {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(token(user))
        if (key != null) headers.set(IDEMPOTENCY_HEADER, key)
        val response = rest.exchange("$API_PREFIX$path", method, HttpEntity(body, headers), String::class.java)
        val text = response.body
        val json = text?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        return Reply(response.statusCode.value(), text, json ?: mapper.createObjectNode())
    }

    fun get(user: User, path: String): Reply = call(user, HttpMethod.GET, path)

    fun post(user: User, path: String, body: Any? = null, key: String? = null): Reply =
        call(user, HttpMethod.POST, path, body, key)

    fun put(user: User, path: String, body: Any? = null): Reply = call(user, HttpMethod.PUT, path, body)

    fun patch(user: User, path: String, body: Any? = null): Reply = call(user, HttpMethod.PATCH, path, body)

    fun delete(user: User, path: String): Reply = call(user, HttpMethod.DELETE, path)

    fun ok(reply: Reply): JsonNode {
        withClue("HTTP ${reply.status} ${reply.body}") { reply.status / STATUS_CLASS shouldBe SUCCESS_CLASS }
        return reply.json
    }

    fun shouldFail(reply: Reply, status: HttpStatus, errorCode: String? = null) {
        withClue("HTTP ${reply.status} ${reply.body}") {
            reply.status shouldBe status.value()
            if (errorCode != null) reply.errorCode shouldBe errorCode
        }
    }

    /** 10:00 KST [daysAhead] days from today: a party and a plan made for the same day share it exactly. */
    fun startOf(daysAhead: Long): Instant =
        LocalDate.now(KST).plusDays(daysAhead).atTime(START_HOUR, 0).atZone(KST).toInstant()

    fun partyBody(
        name: String = PARTY_NAME,
        daysAhead: Long = DEFAULT_DAYS_AHEAD,
        planUuid: UUID? = null,
    ): Map<String, Any?> {
        val start = startOf(daysAhead)
        return mapOf(
            "name" to name, "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(TRIP_LENGTH).toString(), "location" to LOCATION,
            "planUuid" to planUuid?.toString(),
        )
    }

    fun createParty(
        host: User,
        name: String = PARTY_NAME,
        daysAhead: Long = DEFAULT_DAYS_AHEAD,
        planUuid: UUID? = null,
    ): JsonNode = ok(post(host, "/parties", partyBody(name, daysAhead, planUuid)))

    fun newCompanion(
        host: User,
        name: String = PARTY_NAME,
        daysAhead: Long = DEFAULT_DAYS_AHEAD,
        planUuid: UUID? = null,
    ): UUID = uuidOf(createParty(host, name, daysAhead, planUuid), "uuid")

    /** A personal plan with one marker on its first day, ready to be copied into a companion. */
    fun personalPlan(owner: User, daysAhead: Long = DEFAULT_DAYS_AHEAD): UUID {
        val start = startOf(daysAhead)
        val marker = mapOf(
            "lat" to LAT, "lng" to LNG, "date" to start.toString(), "dayNum" to 1, "idx" to 0,
            "place" to "장소", "memo" to null,
        )
        val body = mapOf(
            "title" to "계획", "itinStart" to start.toString(), "itinFinish" to start.plus(TRIP_LENGTH).toString(),
            "location" to LOCATION, "centerLat" to LAT, "centerLng" to LNG, "memo" to null,
            "markers" to listOf(marker),
        )
        return uuidOf(ok(post(owner, "/plans", body)), "uuid")
    }

    fun postBody(partyUuid: UUID, title: String = POST_TITLE, isPlanPublic: Boolean? = null): Map<String, Any?> {
        preference(PreferenceType.GENDER, Gender.M.name)
        return mapOf(
            "partyUuid" to partyUuid.toString(), "title" to title, "content" to POST_CONTENT, "isInstant" to false,
            "companionSpec" to mapOf("gender" to listOf(Gender.M.name)), "isPlanPublic" to isPlanPublic,
        )
    }

    fun publish(
        host: User,
        partyUuid: UUID,
        title: String = POST_TITLE,
        isPlanPublic: Boolean? = null,
        key: String? = null,
    ): Reply = post(host, "/posts", postBody(partyUuid, title, isPlanPublic), key)

    fun editBody(): Map<String, Any?> = mapOf(
        "title" to "수정", "content" to "수정 내용", "isInstant" to false, "companionSpec" to null, "isPlanPublic" to null,
    )

    fun requestJoin(applicant: User, partyUuid: UUID): Reply =
        post(applicant, "/parties/$partyUuid/join-requests", mapOf("applicationNote" to "같이 가요"))

    fun approve(host: User, partyUuid: UUID, applicant: User): Reply =
        post(host, "/parties/$partyUuid/join-requests/${applicant.uuid}/approve")

    fun join(host: User, partyUuid: UUID, member: User) {
        ok(requestJoin(member, partyUuid))
        ok(approve(host, partyUuid, member))
    }

    fun complete(host: User, partyUuid: UUID) {
        ok(post(host, "/parties/$partyUuid/complete"))
    }

    fun uuidOf(node: JsonNode, field: String): UUID = UUID.fromString(node.path(field).asText())

    fun items(page: JsonNode): List<JsonNode> = page.path("content").toList()

    fun total(page: JsonNode): Long =
        (page.get("totalElements") ?: page.path("page").path("totalElements")).asLong()

    fun texts(nodes: List<JsonNode>, field: String): List<String> = nodes.map { it.path(field).asText() }

    fun instant(node: JsonNode, field: String): Instant = Instant.parse(node.path(field).asText())

    fun postRow(partyUuid: UUID): PostRow? = jdbc.query(
        "SELECT id, uuid, hidden, content, author_id FROM post WHERE legacy_party_uuid = ?",
        { rs, _ ->
            PostRow(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getBoolean(3), rs.getString(4), rs.getLong(5))
        },
        partyUuid.toString(),
    ).singleOrNull()

    fun count(sql: String, arg: Any): Long = jdbc.queryForObject(sql, Long::class.java, arg) ?: 0L

    /** Seconds since the epoch of a stored timestamp, read in SQL so the JVM time zone plays no part. */
    fun epochOf(sql: String, arg: Any): BigDecimal =
        jdbc.queryForObject(sql, BigDecimal::class.java, arg) ?: error("no value for $arg")

    fun epochOf(instant: Instant): BigDecimal =
        BigDecimal.valueOf(instant.epochSecond).add(BigDecimal.valueOf(instant.nano.toLong(), NANO_SCALE))

    fun sameInstant(stored: BigDecimal, shown: Instant): Boolean = (stored - epochOf(shown)).abs() < MAX_DRIFT

    fun outbox(user: User): List<OutboxRow> = jdbc.query(
        """SELECT o.type, o.data_json, o.dedup_key FROM notification_outbox o
           JOIN user u ON u.id = o.user_id WHERE u.uuid = ? ORDER BY o.id""",
        { rs, _ -> OutboxRow(rs.getString(1), mapper.readTree(rs.getString(2)), rs.getString(3)) },
        user.uuid.toString(),
    )

    private fun preference(type: PreferenceType, name: String): Preference =
        preferences.findAllByTypeAndNameIn(type, listOf(name)).firstOrNull()
            ?: preferences.save(Preference(type, name))

    companion object {
        const val PARTY_NAME = "파티"
        const val POST_TITLE = "모집글"
        const val POST_CONTENT = "같이 여행해요"
        const val LOCATION = "Seoul"
        const val CAPACITY = 4
        const val DEFAULT_DAYS_AHEAD = 2L
        const val BIG_PAGE = 500
        private const val API_PREFIX = "/api/v1"
        private const val IDEMPOTENCY_HEADER = "Idempotency-Key"
        private const val NICKNAME_LENGTH = 10
        private const val START_HOUR = 10
        private const val LAT = 37.5
        private const val LNG = 127.0
        private const val STATUS_CLASS = 100
        private const val SUCCESS_CLASS = 2
        private const val NANO_SCALE = 9
        private val TRIP_LENGTH: Duration = Duration.ofDays(2)
        private val MAX_DRIFT: BigDecimal = BigDecimal("0.001")
        private val KST: ZoneId = ZoneId.of("Asia/Seoul")
        private val REQUIRED_PREFERENCES = listOf(
            PreferenceType.GENDER to Gender.M.name,
            PreferenceType.AGE to Age.TWENTY.name,
            PreferenceType.PERSONALITY to Personality.INTROVERTED.name,
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/LegacyTwoStepCreateAcceptanceTest.kt`
Cases: AC3, AC6, AC7, AC8, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.CAPACITY
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.LOCATION
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.PARTY_NAME
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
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
import java.time.Instant
import java.util.UUID

/**
 * The old two-step creation after the companion root moved to the post: what POST /parties makes
 * (AC7), attaching the post (AC8), where the companion's values and children live (AC3), the old
 * response keys and app flow (AC6), and a party uuid that exists nowhere, as after the migration (AC17).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class LegacyTwoStepCreateAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val api by lazy { LegacyApi(context) }

    init {
        extensions(SpringExtension())

        given("AC7 옛 POST /parties 직후 모집글을 붙이기 전") {
            then("AC7 받은 partyUuid로 멤버, 신청, 계획서, 공지, 관리자 조회가 동작한다") { routesWorkBeforePost() }
            then("AC7 내 파티, 관리자 파티, 사용자별, 계획서별, 채팅방 목록에 보인다") { listedAsCompanion() }
            then("AC7 모집글 목록, 작성자별 목록, 내 모집글, 사용자 상세 정보와 총개수에는 없다") { absentFromPostLists() }
        }
        given("AC8 이어서 옛 POST /posts로 모집글을 붙이면") {
            then("AC8 목록에 나타나고 이름 자리가 모집글 제목이다") { publishShowsPost() }
            then("AC8 두 번째 붙이기는 409 PARTY_POST_ALREADY_EXISTS이고 모집글은 하나다") { secondAttachConflicts() }
            then("AC8 같은 멱등 키로 차례로 다시 보내면 같은 모집글이다") { sameKeyReplays() }
        }
        given("AC3 옛 두 단계로 만든 동행") {
            then("AC3 일정, 정원, 여행지, 인원 수, 진행 상태가 모집글 행에 있다") { valuesOnPostRow() }
            then("AC3 멤버십, 신청, 계획서 사본, 채팅방이 모집글 행을 가리키고 옛 테이블이 없다") { childrenPointAtPost() }
        }
        given("AC6 옛 경로의 응답과 흐름") {
            then("AC6 옛 파티 생성, 이름 변경, 단건 조회 응답의 키가 그대로다") { oldResponseKeys() }
            then("AC6 만들기, 붙이기, 신청, 승인, 완료가 지금처럼 동작한다") { oldAppFlow() }
        }
        given("AC17 이관 때 지워진 파티처럼 어디에도 없는 파티 uuid") {
            then("AC17 옛 경로 조회와 모집글 붙이기가 404다") { unknownPartyIsNotFound() }
        }
    }

    private fun routesWorkBeforePost() {
        val host = api.user()
        val applicant = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host, planUuid = api.personalPlan(host))

        val members = api.ok(api.get(host, "/parties/$party/members")).toList()
        api.texts(members, "userUuid") shouldContain host.uuid.toString()
        api.requestJoin(applicant, party).status shouldBe HttpStatus.CREATED.value()
        val pending = api.ok(api.get(host, "/parties/$party/join-requests"))
        api.texts(pending.path("requests").toList(), "userUuid") shouldContain applicant.uuid.toString()
        api.ok(api.get(host, "/parties/$party/plan"))
        api.ok(api.put(host, "/parties/$party/plan/notice", mapOf("content" to NOTICE)))
        api.ok(api.get(host, "/parties/$party/plan/notice")).path("content").asText() shouldBe NOTICE
        val asAdmin = api.ok(api.get(admin, "/parties/$party"))
        asAdmin.path("uuid").asText() shouldBe party.toString()
        asAdmin.path("name").asText() shouldBe PARTY_NAME
    }

    private fun listedAsCompanion() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = api.createParty(host, planUuid = api.personalPlan(host))
        val party = created.path("uuid").asText()
        val partyPlan = created.path("planUuid").asText()

        api.texts(api.items(api.ok(api.get(host, "/users/me/parties"))), "partyUuid") shouldContain party
        api.texts(api.items(api.ok(api.get(admin, "/parties?size=$BIG_PAGE"))), "uuid") shouldContain party
        api.texts(api.items(api.ok(api.get(admin, "/parties/user/${host.uuid}"))), "uuid") shouldContain party
        api.texts(api.items(api.ok(api.get(admin, "/parties/plan/$partyPlan"))), "uuid") shouldContain party
        val rooms = api.ok(api.get(host, "/chat/rooms")).path("rooms").toList()
        api.texts(rooms, "partyUuid") shouldContain party
    }

    private fun absentFromPostLists() {
        val host = api.profiledUser()
        val totalBefore = api.total(api.ok(api.get(host, "/posts?size=$BIG_PAGE")))
        val party = api.newCompanion(host).toString()

        val all = api.ok(api.get(host, "/posts?size=$BIG_PAGE"))
        api.total(all) shouldBe totalBefore
        api.texts(api.items(all), "partyUuid") shouldNotContain party
        api.total(api.ok(api.get(host, "/posts/author/${host.uuid}"))) shouldBe 0L
        api.total(api.ok(api.get(host, "/users/me/posts"))) shouldBe 0L
        api.total(api.ok(api.get(host, "/users/${host.uuid}/advanced-info")).path("posts")) shouldBe 0L
    }

    private fun publishShowsPost() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host, name = "파티이름")
        val totalBefore = api.total(api.ok(api.get(host, "/posts?size=$BIG_PAGE")))

        val post = api.ok(api.publish(host, party, title = TITLE)).path("uuid").asText()

        val all = api.ok(api.get(host, "/posts?size=$BIG_PAGE"))
        api.total(all) shouldBe totalBefore + 1
        api.texts(api.items(all), "uuid") shouldContain post
        val detail = api.ok(api.get(host, "/posts/$post"))
        detail.path("partyUuid").asText() shouldBe party.toString()
        detail.path("partyName").asText() shouldBe TITLE
        api.ok(api.get(admin, "/parties/$party")).path("name").asText() shouldBe TITLE
        val mine = api.items(api.ok(api.get(host, "/users/me/parties")))
            .single { it.path("partyUuid").asText() == party.toString() }
        mine.path("name").asText() shouldBe TITLE
    }

    private fun secondAttachConflicts() {
        val host = api.user()
        val party = api.newCompanion(host)
        api.ok(api.publish(host, party))

        api.shouldFail(api.publish(host, party, title = "두번째"), HttpStatus.CONFLICT, "PARTY_POST_ALREADY_EXISTS")

        api.total(api.ok(api.get(host, "/posts/author/${host.uuid}"))) shouldBe 1L
    }

    private fun sameKeyReplays() {
        val host = api.user()
        val party = api.newCompanion(host)
        val key = UUID.randomUUID().toString()

        val first = api.ok(api.publish(host, party, key = key)).path("uuid").asText()
        val second = api.ok(api.publish(host, party, key = key)).path("uuid").asText()

        second shouldBe first
        api.total(api.ok(api.get(host, "/posts/author/${host.uuid}"))) shouldBe 1L
    }

    private fun twoStepCompanion(): Pair<JsonNode, Long> {
        val host = api.user()
        val applicant = api.user()
        val created = api.createParty(host, planUuid = api.personalPlan(host))
        val party = api.uuidOf(created, "uuid")
        api.ok(api.publish(host, party))
        api.ok(api.requestJoin(applicant, party))
        val postId = api.postRow(party)?.id ?: error("no post row for $party")
        return created to postId
    }

    private fun valuesOnPostRow() {
        val (created, postId) = twoStepCompanion()
        val row = api.jdbc.queryForMap(
            "SELECT destination, capacity, joined, progress_status FROM post WHERE id = ?", postId,
        )

        row["destination"] shouldBe LOCATION
        (row["capacity"] as Number).toInt() shouldBe CAPACITY
        (row["joined"] as Number).toInt() shouldBe 1
        row["progress_status"] shouldBe created.path("progressStatus").asText()
        val start = api.epochOf("SELECT EXTRACT(EPOCH FROM itin_start) FROM post WHERE id = ?", postId)
        val finish = api.epochOf("SELECT EXTRACT(EPOCH FROM itin_finish) FROM post WHERE id = ?", postId)
        api.sameInstant(start, Instant.parse(created.path("itinStart").asText())) shouldBe true
        api.sameInstant(finish, Instant.parse(created.path("itinFinish").asText())) shouldBe true
    }

    private fun childrenPointAtPost() {
        val (_, postId) = twoStepCompanion()

        api.count("SELECT COUNT(*) FROM companion_member WHERE post_id = ?", postId) shouldBe 1L
        api.count("SELECT COUNT(*) FROM companion_application WHERE post_id = ?", postId) shouldBe 1L
        api.count("SELECT COUNT(*) FROM companion_plan WHERE post_id = ?", postId) shouldBe 1L
        api.count("SELECT COUNT(*) FROM chat_room WHERE post_id = ?", postId) shouldBe 1L
        LEGACY_TABLES.forEach { table ->
            api.count("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE LOWER(TABLE_NAME) = ?", table) shouldBe 0L
        }
    }

    private fun oldResponseKeys() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = api.createParty(host)
        keys(created) shouldBe CREATE_KEYS
        val party = api.uuidOf(created, "uuid")

        keys(api.ok(api.patch(host, "/parties/$party", mapOf("name" to "새이름")))) shouldBe UPDATE_KEYS
        keys(api.ok(api.get(admin, "/parties/$party"))) shouldBe GET_KEYS
        api.ok(api.publish(host, party))
        keys(api.ok(api.get(admin, "/parties/$party"))) shouldBe GET_KEYS
    }

    private fun oldAppFlow() {
        val host = api.user()
        val applicant = api.user()
        val admin = api.user(Role.ADMIN)
        val created = api.post(host, "/parties", api.partyBody())
        created.status shouldBe HttpStatus.CREATED.value()
        val party = api.uuidOf(created.json, "uuid")

        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        api.requestJoin(applicant, party).status shouldBe HttpStatus.CREATED.value()
        api.approve(host, party, applicant).status shouldBe HttpStatus.NO_CONTENT.value()
        val members = api.texts(api.ok(api.get(applicant, "/parties/$party/members")).toList(), "userUuid")
        members shouldContainExactlyInAnyOrder listOf(host, applicant).map { it.uuid.toString() }
        api.post(host, "/parties/$party/complete").status shouldBe HttpStatus.NO_CONTENT.value()

        val after = api.ok(api.get(admin, "/parties/$party"))
        after.path("progressStatus").asText() shouldBe "COMPLETED"
        after.path("recruitmentStatus").asText() shouldBe "CLOSED"
        after.path("joined").asInt() shouldBe 2
        api.ok(api.get(applicant, "/posts/$post")).path("postStatus").asText() shouldBe "RECRUITMENT_COMPLETED"
    }

    private fun unknownPartyIsNotFound() {
        val user = api.user()
        val admin = api.user(Role.ADMIN)
        val gone = UUID.randomUUID()

        api.shouldFail(api.get(admin, "/parties/$gone"), HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND")
        api.shouldFail(api.publish(user, gone), HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND")
        api.get(user, "/parties/$gone/members").status shouldBe HttpStatus.NOT_FOUND.value()
        api.get(user, "/parties/$gone/plan").status shouldBe HttpStatus.NOT_FOUND.value()
        api.requestJoin(user, gone).status shouldBe HttpStatus.NOT_FOUND.value()
        api.post(user, "/parties/$gone/img/original/par/download").status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun keys(node: JsonNode): Set<String> = node.fieldNames().asSequence().toSet()

    private companion object {
        const val NOTICE = "집합은 10시"
        const val TITLE = "모집글제목"
        val LEGACY_TABLES = listOf("party", "user_party", "party_application", "party_plan", "party_plan_marker")
        val CREATE_KEYS = setOf(
            "uuid", "name", "itinStart", "itinFinish", "destination", "region", "place", "tourContentId", "joined",
            "capacity", "createdAt", "progressStatus", "recruitmentStatus", "planUuid", "chatRoom",
        )
        val UPDATE_KEYS = setOf(
            "uuid", "itinStart", "itinFinish", "destination", "region", "place", "tourContentId", "joined",
            "capacity", "name", "createdAt", "lastEditedAt", "progressStatus", "recruitmentStatus", "planUuid",
        )
        val GET_KEYS = UPDATE_KEYS + "imageState"
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/HiddenPostAcceptanceTest.kt`
Cases: AC9, AC12, AC13, AC15

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.util.Collections
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * Hidden posts through the old routes: deleting a post hides it (AC9), republishing restarts it (AC9,
 * AC15), applications of a hidden post carry no post uuid (AC12) and a deleted plan-public post no
 * longer opens the plan to outsiders (AC13).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class HiddenPostAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private val api by lazy { LegacyApi(context) }
    private val deleted: MutableList<String> = Collections.synchronizedList(mutableListOf())

    private fun recordDeletes() {
        Mockito.doAnswer { invocation ->
            deleted += invocation.getArgument<DeleteObjectRequest>(0).objectName
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            deleted.clear()
            recordDeletes()
        }

        given("AC9 옛 DELETE /posts/{uuid}") {
            then("AC9 옛 uuid는 모든 모집글 경로에서 404이고 목록에서 빠지며 멤버와 채팅은 남고 조건, 조회 기록, 이미지가 정리된다") {
                hideKeepsCompanion()
            }
            then("AC9 다시 붙이면 새 uuid, 모집 중, 조회수 0, 작성자는 요청자, 계획서 공개는 요청값이다") { republish() }
        }
        given("AC12 숨은 모집글에 달린 신청") {
            then("AC12 대기 목록, 내 신청 목록, 받은 신청, 보낸 신청의 postUuid가 null이다") { applicationsOfHiddenPost() }
        }
        given("AC13 계획서를 공개한 모집글을 지운 뒤") {
            then("AC13 비멤버의 계획서 조회는 403이고 멤버는 계속 본다") { deletedPostClosesPlan() }
        }
        given("AC15 모집 상태와 신청은 모집글 상태를 따른다") {
            then("AC15 모집 중은 OPEN이고 신청되며 모집 완료는 CLOSED이고 PARTY_RECRUITMENT_CLOSED") { statusFollowsPost() }
            then("AC15 마감한 모집글을 지우고 다시 붙이면 OPEN이고 신청된다") { reopenAfterRepublish() }
        }
    }

    private suspend fun hideKeepsCompanion() {
        val host = api.user()
        val member = api.user()
        val party = api.newCompanion(host)
        api.join(host, party, member)
        val old = api.ok(api.publish(host, party)).path("uuid").asText()
        api.ok(api.get(api.user(), "/posts/$old"))
        val postId = api.postRow(party)?.id ?: error("no post row for $party")
        api.count(COMP_SQL, postId) shouldBeGreaterThan 0L
        api.count(VIEW_LOG_SQL, postId) shouldBeGreaterThan 0L
        val totalBefore = api.total(api.ok(api.get(host, "/posts?size=$BIG_PAGE")))

        api.ok(api.delete(host, "/posts/$old"))

        oldUuidStatuses(host, old).forEach { it shouldBe HttpStatus.NOT_FOUND.value() }
        val all = api.ok(api.get(host, "/posts?size=$BIG_PAGE"))
        api.total(all) shouldBe totalBefore - 1
        api.texts(api.items(all), "partyUuid") shouldNotContain party.toString()
        hiddenRowIsWiped(party, old)
        val members = api.texts(api.ok(api.get(member, "/parties/$party/members")).toList(), "userUuid")
        members shouldContainAll listOf(host, member).map { it.uuid.toString() }
        val rooms = api.ok(api.get(member, "/chat/rooms")).path("rooms").toList()
        api.texts(rooms, "partyUuid") shouldContain party.toString()
        eventually(EVENT_WAIT) { deleted.toList() shouldContainAll postImages(old) }
    }

    private fun oldUuidStatuses(host: User, old: String): List<Int> = listOf(
        api.get(host, "/posts/$old"),
        api.put(host, "/posts/$old", api.editBody()),
        api.patch(host, "/posts/$old/status", mapOf("status" to CLOSED)),
        api.delete(host, "/posts/$old"),
        api.post(host, "/posts/$old/img/par/upload"),
        api.delete(host, "/posts/$old/img"),
    ).map { it.status }

    private fun hiddenRowIsWiped(party: UUID, old: String) {
        val row = api.postRow(party) ?: error("the hidden post row of $party is gone")
        row.uuid.toString() shouldNotBe old
        row.hidden shouldBe true
        row.content shouldBe ""
        api.count(COMP_SQL, row.id) shouldBe 0L
        api.count(VIEW_LOG_SQL, row.id) shouldBe 0L
        api.count(VIEW_COUNT_ROWS_SQL, row.id) shouldBe 0L
    }

    private fun republish() {
        val writer = api.user()
        val successor = api.user()
        val party = api.newCompanion(writer, planUuid = api.personalPlan(writer))
        api.join(writer, party, successor)
        val first = api.ok(api.publish(writer, party, isPlanPublic = false)).path("uuid").asText()
        api.ok(api.post(writer, "/parties/$party/leave"))
        api.ok(api.delete(successor, "/posts/$first"))

        val start = Instant.now()
        val again = api.ok(api.publish(successor, party, isPlanPublic = true)).path("uuid").asText()
        val end = Instant.now()

        again shouldNotBe first
        republishedRow(party, again, successor, start, end)
        val shown = api.ok(api.get(successor, "/posts/$again"))
        shown.path("postStatus").asText() shouldBe "RECRUITING"
        shown.path("isPlanPublic").asBoolean() shouldBe true
        shown.path("authorUuid").asText() shouldBe successor.uuid.toString()
        api.get(successor, "/posts/$first").status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun republishedRow(party: UUID, again: String, requester: User, start: Instant, end: Instant) {
        val row = api.postRow(party) ?: error("no post row for $party")
        row.uuid.toString() shouldBe again
        row.hidden shouldBe false
        row.authorId shouldBe requester.id
        api.count(VIEW_LOG_SQL, row.id) shouldBe 0L
        api.count(VIEW_SUM_SQL, row.id) shouldBe 0L
        val createdAt = api.epochOf("SELECT EXTRACT(EPOCH FROM created_at) FROM post WHERE id = ?", row.id)
        (createdAt >= api.epochOf(start.minusMillis(DRIFT_MILLIS))) shouldBe true
        (createdAt <= api.epochOf(end.plusMillis(DRIFT_MILLIS))) shouldBe true
    }

    private fun applicationsOfHiddenPost() {
        val host = api.user()
        val applicant = api.user()
        val party = api.newCompanion(host)
        api.ok(api.requestJoin(applicant, party))

        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { null }

        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { post }
        api.ok(api.delete(host, "/posts/$post"))
        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { null }
    }

    /** postUuid of the pending list, my applications, the received and the sent notification center lists. */
    private fun postUuidsSeen(host: User, applicant: User, party: UUID): List<String?> {
        val pending = api.ok(api.get(host, "/parties/$party/join-requests"))
        val mine = ofParty(api.items(api.ok(api.get(applicant, "/users/me/applications"))), party)
        val received = api.ok(api.get(host, "/notification-center/received-applications")).path("applications")
        val sent = api.ok(api.get(applicant, "/notification-center/sent-applications")).path("applications")
        return listOf(pending, mine, ofParty(received.toList(), party), ofParty(sent.toList(), party))
            .map { it.path("postUuid").textValue() }
    }

    private fun ofParty(nodes: List<JsonNode>, party: UUID): JsonNode =
        nodes.single { it.path("partyUuid").asText() == party.toString() }

    private fun deletedPostClosesPlan() {
        val host = api.user()
        val outsider = api.user()
        val party = api.newCompanion(host, planUuid = api.personalPlan(host))
        val post = api.ok(api.publish(host, party, isPlanPublic = true)).path("uuid").asText()
        api.ok(api.get(outsider, "/parties/$party/plan"))

        api.ok(api.delete(host, "/posts/$post"))

        api.get(outsider, "/parties/$party/plan").status shouldBe HttpStatus.FORBIDDEN.value()
        api.ok(api.get(host, "/parties/$party/plan"))
    }

    private fun statusFollowsPost() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party)).path("uuid").asText()

        api.ok(api.get(admin, "/parties/$party")).path("recruitmentStatus").asText() shouldBe "OPEN"
        api.requestJoin(api.user(), party).status shouldBe HttpStatus.CREATED.value()

        api.ok(api.patch(host, "/posts/$post/status", mapOf("status" to CLOSED)))

        api.ok(api.get(admin, "/parties/$party")).path("recruitmentStatus").asText() shouldBe "CLOSED"
        api.shouldFail(api.requestJoin(api.user(), party), HttpStatus.CONFLICT, "PARTY_RECRUITMENT_CLOSED")
    }

    private fun reopenAfterRepublish() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        api.ok(api.patch(host, "/posts/$post/status", mapOf("status" to CLOSED)))
        api.ok(api.delete(host, "/posts/$post"))

        val again = api.ok(api.publish(host, party)).path("uuid").asText()

        api.ok(api.get(admin, "/parties/$party")).path("recruitmentStatus").asText() shouldBe "OPEN"
        api.ok(api.get(host, "/posts/$again")).path("postStatus").asText() shouldBe "RECRUITING"
        api.requestJoin(api.user(), party).status shouldBe HttpStatus.CREATED.value()
    }

    private fun postImages(uuid: String) = listOf("image/post/$uuid-original.jpg", "image/post/$uuid-thumbnail.jpg")

    private companion object {
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val APPLICATION_VIEWS = 4
        const val DRIFT_MILLIS = 1L
        const val COMP_SQL = "SELECT COUNT(*) FROM comp_preference WHERE post_id = ?"
        const val VIEW_LOG_SQL = "SELECT COUNT(*) FROM post_view_logs WHERE post_id = ?"
        const val VIEW_COUNT_ROWS_SQL = "SELECT COUNT(*) FROM post_view_counts WHERE post_id = ?"
        const val VIEW_SUM_SQL = "SELECT COALESCE(SUM(views), 0) FROM post_view_counts WHERE post_id = ?"
        val EVENT_WAIT = 10.seconds
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/LegacyPartyValuesAcceptanceTest.kt`
Cases: AC10, AC14, AC16

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Old party values read from the post: the name slot is the post title (AC10), the times are the
 * post's and member count changes leave them alone (AC14), and old party sorts keep their order (AC16).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class LegacyPartyValuesAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val api by lazy { LegacyApi(context) }

    init {
        extensions(SpringExtension())

        given("AC10 옛 이름 변경(PATCH /parties/{uuid})") {
            then("AC10 20자는 모집글 제목과 옛 응답의 이름이 함께 바뀐다") { renameAtLimit() }
            then("AC10 21자와 빈 이름은 400이고 제목은 그대로다") { renameOverLimit() }
            then("AC10 숨은 모집글도 20자 이름 변경이 제목에 쓰인다") { renameHidden() }
        }
        given("AC14 옛 파티 응답의 시각") {
            then("AC14 createdAt과 lastEditedAt이 있고 모집글의 시각과 같다") { timesFromPost() }
            then("AC14 숨은 모집글도 옛 응답의 시각이 모집글 행의 시각이다") { hiddenTimesFromPost() }
            then("AC14 승인과 나가기는 인원 수만 바꾸고 수정 시각은 그대로다") { countChangesKeepEditTime() }
        }
        given("AC16 옛 정렬") {
            then("AC16 관리자 사용자별 목록은 sort 없이 생성 최신순이다") { defaultSortNewestFirst() }
            then("AC16 party.itinStart와 party.name 정렬이 사용자별, 내 파티, 작성자별, 관리자 전체에서 지금 순서다") {
                translatedSorts()
            }
            then("AC16 모집 상태 정렬은 오름차순에서 CLOSED가 OPEN보다 앞이다") { recruitmentStatusSort() }
            then("AC16 모르는 경로, 모집글 전용 속성, 멤버십 목록의 post 경로는 400이다") { unknownSorts() }
        }
    }

    private fun renameAtLimit() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party, title = ORIGINAL_TITLE)).path("uuid").asText()
        val name = "가".repeat(NAME_MAX)

        api.ok(api.patch(host, "/parties/$party", mapOf("name" to name))).path("name").asText() shouldBe name

        api.ok(api.get(host, "/posts/$post")).path("title").asText() shouldBe name
        api.ok(api.get(admin, "/parties/$party")).path("name").asText() shouldBe name
    }

    private fun renameOverLimit() {
        val host = api.user()
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party, title = ORIGINAL_TITLE)).path("uuid").asText()

        api.patch(host, "/parties/$party", mapOf("name" to "가".repeat(NAME_MAX + 1))).status shouldBe BAD_REQUEST
        api.patch(host, "/parties/$party", mapOf("name" to "")).status shouldBe BAD_REQUEST

        api.ok(api.get(host, "/posts/$post")).path("title").asText() shouldBe ORIGINAL_TITLE
    }

    private fun renameHidden() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val name = "나".repeat(NAME_MAX)

        api.ok(api.patch(host, "/parties/$party", mapOf("name" to name)))

        title(party) shouldBe name
        api.ok(api.get(admin, "/parties/$party")).path("name").asText() shouldBe name
    }

    private fun timesFromPost() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = api.createParty(host)
        created.has("createdAt") shouldBe true
        val party = api.uuidOf(created, "uuid")
        val post = api.ok(api.publish(host, party)).path("uuid").asText()

        val renamed = api.ok(api.patch(host, "/parties/$party", mapOf("name" to "바뀐이름")))

        renamed.has("createdAt") shouldBe true
        renamed.has("lastEditedAt") shouldBe true
        val shown = api.ok(api.get(admin, "/parties/$party"))
        val postView = api.ok(api.get(host, "/posts/$post"))
        api.instant(shown, "createdAt") shouldBe api.instant(postView, "createdAt")
        api.instant(shown, "lastEditedAt") shouldBe api.instant(postView, "lastEditedAt")
    }

    private fun hiddenTimesFromPost() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val shown = api.ok(api.get(admin, "/parties/$party"))

        val createdAt = api.epochOf(TIME_SQL.format("created_at"), party.toString())
        val lastEditedAt = api.epochOf(TIME_SQL.format("last_edited_at"), party.toString())

        api.sameInstant(createdAt, api.instant(shown, "createdAt")) shouldBe true
        api.sameInstant(lastEditedAt, api.instant(shown, "lastEditedAt")) shouldBe true
    }

    private fun countChangesKeepEditTime() {
        val host = api.user()
        val member = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        val before = api.ok(api.get(host, "/posts/$post"))
        val edited = api.instant(before, "lastEditedAt")
        api.ok(api.requestJoin(member, party))
        Thread.sleep(PAUSE_MILLIS)

        api.ok(api.approve(host, party, member))
        val approved = api.ok(api.get(host, "/posts/$post"))
        approved.path("joined").asInt() shouldBe before.path("joined").asInt() + 1
        api.instant(approved, "lastEditedAt") shouldBe edited
        api.instant(api.ok(api.get(admin, "/parties/$party")), "lastEditedAt") shouldBe edited

        Thread.sleep(PAUSE_MILLIS)
        api.ok(api.post(member, "/parties/$party/leave"))
        val left = api.ok(api.get(host, "/posts/$post"))
        left.path("joined").asInt() shouldBe before.path("joined").asInt()
        api.instant(left, "lastEditedAt") shouldBe edited
    }

    /** Three companions in creation order: start in 3, 1 and 2 days, names 다, 가, 나. */
    private fun threeCompanions(host: User, publish: Boolean): List<UUID> =
        DAYS_AHEAD.zip(NAMES).map { (days, name) ->
            Thread.sleep(PAUSE_MILLIS)
            val party = api.newCompanion(host, name = name, daysAhead = days)
            if (publish) api.ok(api.publish(host, party, title = name))
            party
        }

    private fun uuids(path: String, user: User, field: String): List<String> =
        api.texts(api.items(api.ok(api.get(user, path))), field)

    private fun defaultSortNewestFirst() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = threeCompanions(host, publish = false).map { it.toString() }

        uuids("/parties/user/${host.uuid}", admin, "uuid") shouldBe created.reversed()
    }

    private fun translatedSorts() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = threeCompanions(host, publish = true)
        val byStart = listOf(created[1], created[2], created[0]).map { it.toString() }

        uuids("/parties/user/${host.uuid}?sort=party.itinStart,asc", admin, "uuid") shouldBe byStart
        uuids("/users/me/parties?sort=party.itinStart,desc", host, "partyUuid") shouldBe byStart.reversed()
        uuids("/posts/author/${host.uuid}?sort=party.itinStart,asc", host, "partyUuid") shouldBe byStart
        uuids("/parties?sort=itinStart,asc&size=$BIG_PAGE", admin, "uuid").filter { it in byStart } shouldBe byStart
        uuids("/users/me/parties?sort=party.name,asc", host, "partyUuid") shouldBe byStart
    }

    private fun recruitmentStatusSort() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = threeCompanions(host, publish = true)
        val closed = created[1]
        val closedPost = api.postRow(closed)?.uuid ?: error("no post row for $closed")
        api.ok(api.patch(host, "/posts/$closedPost/status", mapOf("status" to "RECRUITMENT_COMPLETED")))

        val ascending = api.items(api.ok(api.get(admin, "/parties/user/${host.uuid}?sort=party.recruitmentStatus,asc")))
        api.texts(ascending, "recruitmentStatus") shouldBe listOf("CLOSED", "OPEN", "OPEN")
        ascending.first().path("uuid").asText() shouldBe closed.toString()
        val descending = api.items(api.ok(api.get(admin, "/parties/user/${host.uuid}?sort=party.recruitmentStatus,desc")))
        api.texts(descending, "recruitmentStatus") shouldBe listOf("OPEN", "OPEN", "CLOSED")
        val mine = created.map { it.toString() }
        val all = api.items(api.ok(api.get(admin, "/parties?sort=recruitmentStatus,asc&size=$BIG_PAGE")))
            .filter { it.path("uuid").asText() in mine }
        api.texts(all, "recruitmentStatus") shouldBe listOf("CLOSED", "OPEN", "OPEN")
    }

    private fun unknownSorts() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        api.newCompanion(host)

        listOf(
            api.get(admin, "/parties/user/${host.uuid}?sort=party.nope"),
            api.get(admin, "/parties?sort=nope"),
            api.get(admin, "/parties?sort=content"),
            api.get(host, "/posts/author/${host.uuid}?sort=party.nope"),
            api.get(host, "/users/me/parties?sort=post.itinStart"),
        ).forEach { api.shouldFail(it, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE") }
    }

    private fun title(party: UUID): String? = api.jdbc.queryForObject(
        "SELECT title FROM post WHERE legacy_party_uuid = ?", String::class.java, party.toString(),
    )

    private companion object {
        const val NAME_MAX = 20
        const val ORIGINAL_TITLE = "원래제목"
        const val PAUSE_MILLIS = 20L
        const val TIME_SQL = "SELECT EXTRACT(EPOCH FROM %s) FROM post WHERE legacy_party_uuid = ?"
        val BAD_REQUEST = HttpStatus.BAD_REQUEST.value()
        val DAYS_AHEAD = listOf(3L, 1L, 2L)
        val NAMES = listOf("다", "가", "나")
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/LegacyPartyImageAcceptanceTest.kt`
Cases: AC11

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.image.cleanup.OrphanImageSweepScheduler
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.ListObjects
import com.oracle.bmc.objectstorage.model.ObjectSummary
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.requests.ListObjectsRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.objectstorage.responses.ListObjectsResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.Collections
import java.util.UUID

/**
 * Old party image routes work on the post's image objects (AC11): every storage call is recorded and
 * the cases check the object names, so a route that never reaches storage cannot pass.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class LegacyPartyImageAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient
    @Autowired private lateinit var sweeper: OrphanImageSweepScheduler

    private val api by lazy { LegacyApi(context) }
    private val calls: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())

    @Volatile private var listing: Map<String, List<String>> = emptyMap()

    private data class Scene(val host: User, val party: UUID, val post: UUID)

    private fun stubStorage() {
        Mockito.doAnswer { invocation ->
            val request = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            calls += PAR to request.createPreauthenticatedRequestDetails.objectName
            val par = PreauthenticatedRequest.builder().accessUri("/p/${UUID.randomUUID()}").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
        Mockito.doAnswer { invocation ->
            calls += DELETE to invocation.getArgument<DeleteObjectRequest>(0).objectName
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
        Mockito.doAnswer { invocation ->
            val prefix = invocation.getArgument<ListObjectsRequest>(0).prefix
            val summaries = listing[prefix].orEmpty().map { ObjectSummary.builder().name(it).build() }
            ListObjectsResponse.builder().listObjects(ListObjects.builder().objects(summaries).build()).build()
        }.`when`(objectStorage).listObjects(ArgumentMatchers.any())
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            calls.clear()
            listing = emptyMap()
            stubStorage()
        }

        given("AC11 옛 파티 이미지 업로드와 확정") {
            then("AC11 업로드 PAR은 모집글 이미지 객체로, 확정은 204이고 imageState는 INHERITED") { uploadToPost() }
            then("AC11 숨은 동행의 업로드는 숨은 uuid로 가고 공개 뒤 그 uuid가 모집글 uuid다") { uploadToHidden() }
        }
        given("AC11 옛 파티 이미지 읽기") {
            then("AC11 원본은 보이는 동행이면 모집글 이미지 PAR, 숨은 동행이면 204, 없는 파티면 404") { readOriginal() }
            then("AC11 썸네일 묶음은 보이는 동행만 모집글 썸네일이고 숨은 동행과 없는 파티는 null") { readThumbnails() }
        }
        given("AC11 옛 파티 이미지 삭제") {
            then("AC11 모집글 이미지 둘을 지우고 그 뒤 읽기는 모집글 이미지 읽기와 같은 응답이다") { deleteFromPost() }
        }
        given("AC11 권한과 완료 상태") {
            then("AC11 비호스트는 업로드, 확정, 삭제가 403") { nonHostForbidden() }
            then("AC11 완료된 동행은 업로드, 확정, 삭제가 409 PARTY_COMPLETED") { completedRefused() }
        }
        given("AC11 매일 이미지 정리") {
            then("AC11 image/party/ 객체는 지우고 있는 모집글(숨은 것 포함)의 이미지는 남긴다") { dailySweep() }
        }
    }

    private fun visible(): Scene {
        val host = api.user()
        val party = api.newCompanion(host)
        val post = api.uuidOf(api.ok(api.publish(host, party)), "uuid")
        return Scene(host, party, post)
    }

    private fun hidden(): Scene {
        val host = api.user()
        val party = api.newCompanion(host)
        val post = api.postRow(party)?.uuid ?: error("no post row for $party")
        return Scene(host, party, post)
    }

    private fun touching(uuid: UUID): List<Pair<String, String>> =
        calls.toList().filter { it.second.contains(uuid.toString()) }

    private fun uploadToPost() {
        val (host, party, post) = visible()
        val admin = api.user(Role.ADMIN)

        api.ok(api.post(host, "/parties/$party/img/par/upload"))
        touching(post) shouldContainExactly listOf(PAR to original(post), PAR to thumbnail(post))
        touching(party).shouldBeEmpty()

        calls.clear()
        api.put(host, "/parties/$party/img/confirm").status shouldBe HttpStatus.NO_CONTENT.value()
        touching(post).shouldBeEmpty()
        api.ok(api.get(admin, "/parties/$party")).path("imageState").asText() shouldBe INHERITED
    }

    private fun uploadToHidden() {
        val (host, party, hiddenUuid) = hidden()

        api.ok(api.post(host, "/parties/$party/img/par/upload"))

        touching(hiddenUuid) shouldContainExactly listOf(PAR to original(hiddenUuid), PAR to thumbnail(hiddenUuid))
        api.ok(api.publish(host, party)).path("uuid").asText() shouldBe hiddenUuid.toString()
    }

    private fun readOriginal() {
        val (host, party, post) = visible()
        val hiddenScene = hidden()

        api.ok(api.post(host, "/parties/$party/img/original/par/download"))
        touching(post) shouldContainExactly listOf(PAR to original(post))
        val hiddenRead = api.post(hiddenScene.host, "/parties/${hiddenScene.party}/img/original/par/download")
        hiddenRead.status shouldBe HttpStatus.NO_CONTENT.value()
        touching(hiddenScene.post).shouldBeEmpty()
        val unknown = api.post(host, "/parties/${UUID.randomUUID()}/img/original/par/download")
        unknown.status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun readThumbnails() {
        val (host, party, post) = visible()
        val hiddenScene = hidden()
        val asked = listOf(party, hiddenScene.party, UUID.randomUUID()).map { it.toString() }

        val slots = api.ok(api.post(host, "/parties/img/thumbnail/par/download", mapOf("uuid" to asked))).toList()

        slots.map { it.isNull } shouldBe listOf(false, true, true)
        touching(post) shouldContainExactly listOf(PAR to thumbnail(post))
        touching(hiddenScene.post).shouldBeEmpty()
    }

    private fun deleteFromPost() {
        val (host, party, post) = visible()
        val admin = api.user(Role.ADMIN)

        api.delete(host, "/parties/$party/img").status shouldBe HttpStatus.NO_CONTENT.value()

        touching(post) shouldContainExactlyInAnyOrder listOf(DELETE to original(post), DELETE to thumbnail(post))
        touching(party).shouldBeEmpty()
        val viaParty = api.post(host, "/parties/$party/img/original/par/download")
        val viaPost = api.post(host, "/posts/$post/img/original/par/download")
        viaParty.status shouldBe viaPost.status
        viaParty.status shouldBe HttpStatus.OK.value()
        api.ok(api.get(admin, "/parties/$party")).path("imageState").asText() shouldBe INHERITED
    }

    private fun nonHostForbidden() {
        val (host, party, post) = visible()
        val member = api.user()
        api.join(host, party, member)

        for (user in listOf(member, api.user())) {
            api.post(user, "/parties/$party/img/par/upload").status shouldBe HttpStatus.FORBIDDEN.value()
            api.put(user, "/parties/$party/img/confirm").status shouldBe HttpStatus.FORBIDDEN.value()
            api.delete(user, "/parties/$party/img").status shouldBe HttpStatus.FORBIDDEN.value()
        }
        touching(post).shouldBeEmpty()
    }

    private fun completedRefused() {
        val (host, party, post) = visible()
        api.complete(host, party)

        api.shouldFail(api.post(host, "/parties/$party/img/par/upload"), HttpStatus.CONFLICT, COMPLETED)
        api.shouldFail(api.put(host, "/parties/$party/img/confirm"), HttpStatus.CONFLICT, COMPLETED)
        api.shouldFail(api.delete(host, "/parties/$party/img"), HttpStatus.CONFLICT, COMPLETED)
        touching(post).shouldBeEmpty()
    }

    private fun dailySweep() {
        val shown = visible()
        val hiddenScene = hidden()
        val goneParty = UUID.randomUUID()
        val gonePost = UUID.randomUUID()
        listing = mapOf(
            PARTY_PREFIX to partyImages(shown.party) + partyImages(goneParty),
            POST_PREFIX to postImages(shown.post) + postImages(hiddenScene.post) + postImages(gonePost),
        )
        val listed = listing.values.flatten().toSet()

        sweeper.sweep()

        val swept = calls.toList().filter { it.first == DELETE && it.second in listed }.map { it.second }
        swept shouldContainExactlyInAnyOrder partyImages(shown.party) + partyImages(goneParty) + postImages(gonePost)
        swept.filter { it in postImages(hiddenScene.post) }.shouldBeEmpty()
        listed shouldContain original(hiddenScene.post)
    }

    private fun original(post: UUID) = "image/post/$post-original.jpg"

    private fun thumbnail(post: UUID) = "image/post/$post-thumbnail.jpg"

    private fun postImages(post: UUID) = listOf(original(post), thumbnail(post))

    private fun partyImages(party: UUID) = listOf("image/party/$party-original.jpg", "image/party/$party-thumbnail.jpg")

    private companion object {
        const val PAR = "PAR"
        const val DELETE = "DELETE"
        const val INHERITED = "INHERITED"
        const val COMPLETED = "PARTY_COMPLETED"
        const val PARTY_PREFIX = "image/party/"
        const val POST_PREFIX = "image/post/"
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompletedCompanionWriteAcceptanceTest.kt`
Cases: AC18

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * A completed companion refuses writes through the old routes (AC18): the host gets 409
 * PARTY_COMPLETED, a non-host gets 403 first, a join request is 409 for anyone, and the completed
 * state is stored on the post row. The chat part is in CompanionChatAcceptanceTest.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompletedCompanionWriteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val api by lazy { LegacyApi(context) }

    private data class Done(val host: User, val member: User, val party: UUID, val post: String)

    init {
        extensions(SpringExtension())

        given("AC18 완료된 동행") {
            then("AC18 호스트의 모집글 수정, 상태 변경, 삭제, 이미지, 이름, 계획서 쓰기는 409 PARTY_COMPLETED") {
                val done = completed()
                refusals(hostOnlyWrites(done, done.host)) { it.status == CONFLICT && it.errorCode == COMPLETED }
                    .shouldBeEmpty()
            }
            then("AC18 비호스트 멤버에게는 같은 쓰기가 403") {
                val done = completed()
                refusals(hostOnlyWrites(done, done.member)) { it.status == FORBIDDEN }.shouldBeEmpty()
            }
            then("AC18 신청은 누구에게나 409 PARTY_COMPLETED") {
                val done = completed()
                api.shouldFail(api.requestJoin(api.user(), done.party), HttpStatus.CONFLICT, COMPLETED)
            }
            then("AC18 완료 상태가 모집글 행에 있다") {
                val done = completed()
                val row = api.jdbc.queryForMap(
                    "SELECT progress_status, status FROM post WHERE legacy_party_uuid = ?", done.party.toString(),
                )
                row["progress_status"] shouldBe "COMPLETED"
                row["status"] shouldBe "RECRUITMENT_COMPLETED"
            }
        }
    }

    private fun completed(): Done {
        val host = api.user()
        val member = api.user()
        val party = api.newCompanion(host, planUuid = api.personalPlan(host))
        api.join(host, party, member)
        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        api.complete(host, party)
        return Done(host, member, party, post)
    }

    private fun hostOnlyWrites(d: Done, user: User): List<Pair<String, Reply>> = listOf(
        "PUT post" to api.put(user, "/posts/${d.post}", api.editBody()),
        "PATCH post status" to api.patch(user, "/posts/${d.post}/status", mapOf("status" to "RECRUITING")),
        "POST post image PAR" to api.post(user, "/posts/${d.post}/img/par/upload"),
        "DELETE post image" to api.delete(user, "/posts/${d.post}/img"),
        "POST party image PAR" to api.post(user, "/parties/${d.party}/img/par/upload"),
        "PUT party image confirm" to api.put(user, "/parties/${d.party}/img/confirm"),
        "DELETE party image" to api.delete(user, "/parties/${d.party}/img"),
        "PATCH party name" to api.patch(user, "/parties/${d.party}", mapOf("name" to "새이름")),
        "PUT party plan" to api.put(user, "/parties/${d.party}/plan", PLAN_BODY),
        "PUT party plan markers" to api.put(user, "/parties/${d.party}/plan/markers", MARKERS_BODY),
        "PUT party plan notice" to api.put(user, "/parties/${d.party}/plan/notice", mapOf("content" to "공지")),
        "DELETE post" to api.delete(user, "/posts/${d.post}"),
    )

    private fun refusals(writes: List<Pair<String, Reply>>, expected: (Reply) -> Boolean): List<String> =
        writes.filterNot { expected(it.second) }.map { (route, reply) -> "$route -> ${reply.status} ${reply.body}" }

    private companion object {
        const val COMPLETED = "PARTY_COMPLETED"
        val CONFLICT = HttpStatus.CONFLICT.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val PLAN_BODY = mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)
        val MARKERS_BODY = mapOf("markers" to emptyList<Any>())
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionChatAcceptanceTest.kt`
Cases: AC6, AC7, AC18

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.ApplicationContext
import org.springframework.messaging.converter.MappingJackson2MessageConverter
import org.springframework.messaging.simp.stomp.StompFrameHandler
import org.springframework.messaging.simp.stomp.StompHeaders
import org.springframework.messaging.simp.stomp.StompSession
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.messaging.WebSocketStompClient
import java.lang.reflect.Type
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Chat of a companion made by the old POST /parties: the room comes with it and carries messages
 * between members (AC6, AC7), and a send after completion is refused on the error queue (AC18).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionChatAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    @LocalServerPort private var port: Int = 0

    private val api by lazy { LegacyApi(context) }

    init {
        extensions(SpringExtension())

        given("AC6 AC7 옛 POST /parties로 만든 동행의 채팅방") {
            then("AC6 AC7 채팅방 목록에 보이고 멤버끼리 메시지를 주고받는다") { chatBetweenMembers() }
        }
        given("AC18 완료된 동행의 채팅방") {
            then("AC18 보내기는 오류 큐로 CHATROOM_ACCESS_DENIED가 온다") { sendAfterCompletion() }
        }
    }

    private fun chatBetweenMembers() {
        val host = api.user()
        val member = api.user()
        val created = api.createParty(host)
        val party = api.uuidOf(created, "uuid")
        val room = created.path("chatRoom").path("uuid").asText()
        created.path("chatRoom").path("partyUuid").asText() shouldBe party.toString()
        api.join(host, party, member)
        api.texts(api.ok(api.get(member, "/chat/rooms")).path("rooms").toList(), "roomUuid") shouldContain room

        val listener = connect(member, room)
        val received = subscribe(listener, "/sub/chat/room/$room")
        val sender = connect(host, room)
        Thread.sleep(SETTLE_MILLIS)
        sender.send(SEND_DESTINATION, mapOf("roomUuid" to room, "message" to MESSAGE))

        received.get(WAIT_SECONDS, TimeUnit.SECONDS)["body"] shouldBe MESSAGE
        sender.disconnect()
        listener.disconnect()
    }

    private fun sendAfterCompletion() {
        val host = api.user()
        val created = api.createParty(host)
        val party = api.uuidOf(created, "uuid")
        val room = created.path("chatRoom").path("uuid").asText()
        val session = connect(host, room)
        val error = subscribe(session, ERROR_QUEUE)
        Thread.sleep(SETTLE_MILLIS)

        api.complete(host, party)
        session.send(SEND_DESTINATION, mapOf("roomUuid" to room, "message" to MESSAGE))

        error.get(WAIT_SECONDS, TimeUnit.SECONDS)["errorCode"] shouldBe "CHATROOM_ACCESS_DENIED"
        session.disconnect()
    }

    private fun connect(user: User, room: String): StompSession {
        val client = WebSocketStompClient(StandardWebSocketClient())
        client.messageConverter = MappingJackson2MessageConverter()
        val headers = StompHeaders()
        headers.add("roomUuid", room)
        headers.add("Authorization", "Bearer ${api.token(user)}")
        return client.connectAsync("ws://localhost:$port/ws-chat", null, headers, object : StompSessionHandlerAdapter() {})
            .get(WAIT_SECONDS, TimeUnit.SECONDS)
    }

    private fun subscribe(session: StompSession, destination: String): CompletableFuture<Map<*, *>> {
        val frame = CompletableFuture<Map<*, *>>()
        session.subscribe(
            destination,
            object : StompFrameHandler {
                override fun getPayloadType(headers: StompHeaders): Type = Map::class.java

                override fun handleFrame(headers: StompHeaders, payload: Any?) {
                    (payload as? Map<*, *>)?.let { frame.complete(it) }
                }
            },
        )
        return frame
    }

    private companion object {
        const val SEND_DESTINATION = "/pub/chat/message"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val MESSAGE = "안녕하세요"
        const val WAIT_SECONDS = 5L
        const val SETTLE_MILLIS = 300L
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionExitAcceptanceTest.kt`
Cases: AC20

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.util.Collections
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * A host leaving or withdrawing from an in-progress companion (AC20): with other members the earliest
 * joined takes over; alone, the whole companion goes (post visible or hidden, chat, applications,
 * members, plan copy) with PARTY_DELETED to pending applicants and the post images cleaned up.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionExitAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private val api by lazy { LegacyApi(context) }
    private val deleted: MutableList<String> = Collections.synchronizedList(mutableListOf())

    private val leave: (User, UUID) -> Reply = { user, party -> api.post(user, "/parties/$party/leave") }
    private val withdraw: (User, UUID) -> Reply = { user, _ -> api.delete(user, "/users/me") }

    private fun recordDeletes() {
        Mockito.doAnswer { invocation ->
            deleted += invocation.getArgument<DeleteObjectRequest>(0).objectName
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            deleted.clear()
            recordDeletes()
        }

        given("AC20 다른 멤버가 있는 진행 중 동행의 호스트가") {
            then("AC20 나가면 가장 먼저 가입한 멤버가 호스트가 되고 PARTY_HOST_DELEGATED를 받는다") { handOver(leave) }
            then("AC20 탈퇴해도 가장 먼저 가입한 멤버가 호스트가 된다") { handOver(withdraw) }
        }
        given("AC20 혼자 남은 진행 중 동행의 호스트가") {
            then("AC20 나가면 공개 모집글과 채팅, 신청, 멤버십, 계획서 사본이 지워지고 PARTY_DELETED와 이미지 정리가 나간다") {
                loneHostDeletes(publish = true, exit = leave)
            }
            then("AC20 숨은 모집글이면 탈퇴해도 같게 지워지고 숨은 uuid의 이미지가 정리된다") {
                loneHostDeletes(publish = false, exit = withdraw)
            }
        }
    }

    private fun handOver(exit: (User, UUID) -> Reply) {
        val host = api.user()
        val first = api.user()
        val second = api.user()
        val party = api.newCompanion(host)
        api.ok(api.publish(host, party))
        api.join(host, party, first)
        Thread.sleep(PAUSE_MILLIS)
        api.join(host, party, second)

        api.ok(exit(host, party))

        val members = api.ok(api.get(first, "/parties/$party/members")).toList()
        members.single { it.path("userUuid").asText() == first.uuid.toString() }.path("role").asText() shouldBe "HOST"
        members.single { it.path("userUuid").asText() == second.uuid.toString() }.path("role").asText() shouldBe "MEMBER"
        api.outbox(first).map { it.type } shouldContain "PARTY_HOST_DELEGATED"
        api.postRow(party).shouldNotBeNull()
    }

    private suspend fun loneHostDeletes(publish: Boolean, exit: (User, UUID) -> Reply) {
        val host = api.user()
        val applicant = api.user()
        val party = api.newCompanion(host, planUuid = api.personalPlan(host))
        if (publish) api.ok(api.publish(host, party))
        api.ok(api.requestJoin(applicant, party))
        val row = api.postRow(party) ?: error("no post row for $party")
        val room = api.count("SELECT room_id FROM chat_room WHERE post_id = ?", row.id)
        val plan = api.count("SELECT id FROM companion_plan WHERE post_id = ?", row.id)

        api.ok(exit(host, party))

        api.postRow(party) shouldBe null
        CHILD_COUNTS_BY_POST.forEach { sql -> api.count(sql, row.id) shouldBe 0L }
        api.count("SELECT COUNT(*) FROM companion_plan_marker WHERE companion_plan_id = ?", plan) shouldBe 0L
        api.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", room) shouldBe 0L
        api.count("SELECT COUNT(*) FROM chat_participant WHERE room_id = ?", room) shouldBe 0L
        val deletedNotices = api.outbox(applicant).filter { it.type == "PARTY_DELETED" }
        deletedNotices.map { it.data.path("partyUuid").asText() } shouldContain party.toString()
        val images = listOf("image/post/${row.uuid}-original.jpg", "image/post/${row.uuid}-thumbnail.jpg")
        eventually(EVENT_WAIT) { deleted.toList() shouldContainAll images }
    }

    private companion object {
        const val PAUSE_MILLIS = 20L
        val EVENT_WAIT = 10.seconds
        val CHILD_COUNTS_BY_POST = listOf(
            "SELECT COUNT(*) FROM companion_member WHERE post_id = ?",
            "SELECT COUNT(*) FROM companion_application WHERE post_id = ?",
            "SELECT COUNT(*) FROM companion_plan WHERE post_id = ?",
            "SELECT COUNT(*) FROM chat_room WHERE post_id = ?",
            "SELECT COUNT(*) FROM comp_preference WHERE post_id = ?",
            "SELECT COUNT(*) FROM post_view_logs WHERE post_id = ?",
            "SELECT COUNT(*) FROM post_view_counts WHERE post_id = ?",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionNotificationAcceptanceTest.kt`
Cases: AC21

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.OutboxRow
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Pushes and the notification center after the root moved (AC21): `partyUuid` is the legacy party
 * uuid the old routes take, the name slot is the post title, and deduplication is unchanged.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionNotificationAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val api by lazy { LegacyApi(context) }

    private data class Scene(val host: User, val applicant: User, val party: UUID)

    init {
        extensions(SpringExtension())

        given("AC21 신청, 승인, 거절, 완료의 푸시") {
            then("AC21 신청 푸시는 옛 경로로 쓸 수 있는 partyUuid와 모집글 제목을 싣고 같은 대기 신청은 한 번만 간다") {
                joinRequestPush()
            }
            then("AC21 승인 푸시의 partyUuid, 이름, 중복 방지 키가 지금 형식이다") { acceptedPush() }
            then("AC21 거절 푸시의 partyUuid, 이름, 중복 방지 키가 지금 형식이다") { rejectedPush() }
            then("AC21 완료 자동 거절 푸시의 partyUuid, 이름, 중복 방지 키가 지금 형식이다") { autoRejectedPush() }
        }
        given("AC21 알림 센터") {
            then("AC21 받은 신청과 보낸 신청의 partyUuid는 옛 값이고 이름 자리는 모집글 제목이다") { centerLists() }
        }
    }

    private fun applied(): Scene {
        val host = api.user()
        val applicant = api.user()
        val party = api.newCompanion(host, name = PARTY_NAME)
        api.ok(api.publish(host, party, title = TITLE))
        api.ok(api.requestJoin(applicant, party))
        return Scene(host, applicant, party)
    }

    private fun pushOf(user: User, type: String): OutboxRow = api.outbox(user).single { it.type == type }

    private fun shouldName(push: OutboxRow, party: UUID) {
        push.data.path("partyUuid").asText() shouldBe party.toString()
        push.data.path("partyName").asText() shouldBe TITLE
    }

    private fun joinRequestPush() {
        val scene = applied()
        api.ok(api.requestJoin(scene.applicant, scene.party))

        val pushes = api.outbox(scene.host).filter { it.type == "PARTY_JOIN_REQUEST" }
        pushes.size shouldBe 1
        val push = pushes.single()
        shouldName(push, scene.party)
        push.dedupKey.orEmpty() shouldStartWith "join_request:${scene.party}:${scene.applicant.uuid}:"
        api.ok(api.get(scene.host, "/parties/${push.data.path("partyUuid").asText()}/members"))
    }

    private fun acceptedPush() {
        val scene = applied()
        api.ok(api.approve(scene.host, scene.party, scene.applicant))

        val push = pushOf(scene.applicant, "PARTY_JOIN_ACCEPTED")
        shouldName(push, scene.party)
        push.dedupKey shouldBe "join_accepted:${scene.party}:${scene.applicant.uuid}"
    }

    private fun rejectedPush() {
        val scene = applied()
        api.ok(api.post(scene.host, "/parties/${scene.party}/join-requests/${scene.applicant.uuid}/reject"))

        val push = pushOf(scene.applicant, "PARTY_JOIN_REJECTED")
        shouldName(push, scene.party)
        push.dedupKey.orEmpty() shouldStartWith "join_rejected:${scene.party}:${scene.applicant.uuid}:"
    }

    private fun autoRejectedPush() {
        val scene = applied()
        api.complete(scene.host, scene.party)

        val push = pushOf(scene.applicant, "PARTY_JOIN_AUTO_REJECTED")
        shouldName(push, scene.party)
        push.dedupKey.orEmpty() shouldStartWith "join_rejected:${scene.party}:${scene.applicant.uuid}:"
    }

    private fun centerLists() {
        val scene = applied()
        val party = scene.party.toString()

        val received = api.ok(api.get(scene.host, "/notification-center/received-applications"))
            .path("applications").single { it.path("partyUuid").asText() == party }
        val sent = api.ok(api.get(scene.applicant, "/notification-center/sent-applications"))
            .path("applications").single { it.path("partyUuid").asText() == party }

        received.path("partyName").asText() shouldBe TITLE
        sent.path("partyName").asText() shouldBe TITLE
    }

    private companion object {
        const val PARTY_NAME = "파티이름"
        const val TITLE = "모집글제목"
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/convention/CompanionPackageAcceptanceTest.kt`
Cases: AC4

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.convention

import com.lemonappdev.konsist.api.Konsist
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import jakarta.persistence.Entity
import org.springframework.data.repository.Repository

/**
 * AC4: no party entity or party repository is left in the service code, and the companion entities
 * and repositories the spec names live in the companion package.
 */
class CompanionPackageAcceptanceTest : BehaviorSpec({
    val scope = Konsist.scopeFromProduction()

    Given("AC4 서비스 코드(src/main)") {
        Then("AC4 파티 엔티티와 파티 저장소가 없다") {
            val classes = scope.classes()
            val names = classes.map { it.name } + scope.interfaces().map { it.name }
            names.shouldNotBeEmpty()

            names.filter { it in REMOVED }.shouldBeEmpty()
            classes.filter { declaration -> declaration.annotations.any { it.name == "Entity" } }
                .map { it.name }
                .filter { "Party" in it }
                .shouldBeEmpty()
            names.filter { it.endsWith("Repository") && "Party" in it }.shouldBeEmpty()
        }
        Then("AC4 동행 엔티티와 저장소가 companion 패키지에 있다") {
            ENTITIES.forEach { name ->
                val type = runCatching { Class.forName("$BASE.$name") }.getOrNull()
                withClue(name) {
                    type.shouldNotBeNull()
                    type.isAnnotationPresent(Entity::class.java) shouldBe true
                }
            }
            REPOSITORIES.forEach { name ->
                val type = runCatching { Class.forName("$BASE.$name") }.getOrNull()
                withClue(name) {
                    type.shouldNotBeNull()
                    Repository::class.java.isAssignableFrom(type) shouldBe true
                }
            }
        }
    }
}) {
    private companion object {
        const val BASE = "com.dogGetDrunk.meetjyou"
        val REMOVED = setOf(
            "Party", "PartyRepository", "PartyRowLock", "UserParty", "UserPartyRepository", "PartyApplication",
            "PartyApplicationRepository", "PartyPlan", "PartyPlanMarker", "PartyPlanRepository",
            "PartyPlanMarkerRepository",
        )
        val ENTITIES = listOf(
            "companion.member.CompanionMember",
            "companion.application.CompanionApplication",
            "companion.plan.CompanionPlan",
            "companion.plan.CompanionPlanMarker",
        )
        val REPOSITORIES = listOf(
            "companion.member.CompanionMemberRepository",
            "companion.application.CompanionApplicationRepository",
            "companion.plan.CompanionPlanRepository",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/convention/RulePathsAcceptanceTest.kt`
Cases: AC5

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.convention

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Paths

private const val RULES_DIR = ".claude/rules"
private const val FENCE = "---"
private const val PATHS_KEY = "paths:"

// Build output and hidden folders hold no source; the rule globs point at the code.
private val SKIPPED_DIRS = setOf("build", "out", "node_modules")

private fun frontMatter(lines: List<String>): List<String> {
    if (lines.firstOrNull()?.trim() != FENCE) return emptyList()
    val end = lines.drop(1).indexOfFirst { it.trim() == FENCE }
    return if (end < 0) emptyList() else lines.subList(1, end + 1)
}

private fun globsOf(file: File): List<String> =
    frontMatter(file.readLines())
        .dropWhile { it.trim() != PATHS_KEY }
        .drop(1)
        .takeWhile { it.trimStart().startsWith("-") }
        .map { it.trim().removePrefix("-").trim().removeSurrounding("\"").removeSurrounding("'") }

private fun projectFiles(root: File): List<String> =
    root.walkTopDown()
        .onEnter { dir -> dir == root || (!dir.name.startsWith(".") && dir.name !in SKIPPED_DIRS) }
        .filter { it.isFile }
        .map { it.relativeTo(root).invariantSeparatorsPath }
        .toList()

private fun matchesAny(glob: String, files: List<String>): Boolean {
    val matcher = FileSystems.getDefault().getPathMatcher("glob:$glob")
    return files.any { matcher.matches(Paths.get(it)) }
}

/** AC5: every `paths:` glob of the module rule files still loads its rules, i.e. matches a real file. */
class RulePathsAcceptanceTest : BehaviorSpec({
    Given("AC5 .claude/rules 규칙 파일의 paths:") {
        Then("AC5 모든 패턴이 실제 파일 하나 이상과 맞는다") {
            val root = File(".").canonicalFile
            val rules = File(root, RULES_DIR).listFiles()?.filter { it.extension == "md" }.orEmpty()
            val globs = rules.associate { it.name to globsOf(it) }.filterValues { it.isNotEmpty() }
            // An empty scan (wrong working directory) would pass vacuously.
            withClue("no rule file with paths: under ${root.path}") { globs.isNotEmpty() shouldBe true }
            val files = projectFiles(root)

            val unmatched = globs.flatMap { (rule, patterns) ->
                patterns.filterNot { matchesAny(it, files) }.map { "$rule: $it" }
            }

            unmatched shouldBe emptyList()
        }
    }
})
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionMigrationAcceptanceDockerTest.kt`
Cases: AC1, AC2, AC3, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.support.PlaceDb
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContainIgnoringCase
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.PreparedStatementCreator
import org.springframework.jdbc.support.GeneratedKeyHolder
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * The companion migration on MySQL: it runs to the end on an empty database and on one holding old
 * party data, whatever the post foreign keys are named or however many there are (AC1, AC2); old party
 * rows and creation keys are gone while accounts and personal plans stay (AC1, AC17); the new schema
 * has the post as the only parent (AC3). The H2 test schema comes from entities, so only MySQL shows this.
 */
class CompanionMigrationAcceptanceDockerTest : BehaviorSpec() {

    /** Old-schema rows written by plain SQL at the version before the companion migration. */
    private class OldData(private val db: PlaceDb) {
        private val preferenceId: Long by lazy {
            db.jdbc.queryForObject("SELECT MIN(id) FROM preference", Long::class.java) ?: error("no preference")
        }

        fun insert(sql: String, vararg args: Any?): Long {
            val keys = GeneratedKeyHolder()
            db.jdbc.update(
                PreparedStatementCreator { connection ->
                    val statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)
                    args.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
                    statement
                },
                keys,
            )
            return keys.keyList.firstOrNull()?.values?.firstOrNull()?.let { (it as Number).toLong() } ?: 0L
        }

        fun user(): Long = insert(
            "INSERT INTO user (uuid, email, nickname, auth_provider, external_id, role) VALUES (?, NULL, ?, 'KAKAO', ?, 'USER')",
            uuid(), "m${UUID.randomUUID().toString().take(TAG_LENGTH)}", uuid(),
        )

        fun plan(owner: Long): Long {
            val plan = insert(
                """INSERT INTO plan (uuid, title, itin_start, itin_finish, destination, center_lat, center_lng, owner_id,
                   region_code) VALUES (?, '계획', ?, ?, '제주', 33.5, 126.5, ?, '00')""",
                uuid(), at(T0), at(T1), owner,
            )
            insert(
                "INSERT INTO marker (uuid, lat, lng, date, day_num, idx, place, memo, plan_id) VALUES (?, 33.5, 126.5, ?, 1, 0, '장소', '메모', ?)",
                uuid(), at(T0), plan,
            )
            return plan
        }

        fun party(planId: Long?): Pair<Long, String> {
            val uuid = uuid()
            val id = insert(
                """INSERT INTO party (uuid, itin_start, itin_finish, destination, joined, capacity, name, created_at,
                   image_state, region_code, plan_id) VALUES (?, ?, ?, '제주', 2, 4, '파티', ?, 'NONE', '00', ?)""",
                uuid, at(T0), at(T1), at(T0), planId,
            )
            insert("INSERT INTO chat_room (room_id, uuid) VALUES (?, ?)", id, uuid())
            return id to uuid
        }

        fun post(party: Long, author: Long, planId: Long?, viewer: Long): Pair<Long, String> {
            val uuid = uuid()
            val id = insert(
                """INSERT INTO post (uuid, title, content, created_at, last_edited_at, is_plan_public, author_id,
                   party_id, plan_id) VALUES (?, '모집글', '본문', ?, ?, TRUE, ?, ?, ?)""",
                uuid, at(T0), at(T0), author, party, planId,
            )
            insert("INSERT INTO comp_preference (post_id, preference_id) VALUES (?, ?)", id, preferenceId)
            insert("INSERT INTO post_view_counts (post_id, views) VALUES (?, 1)", id)
            insert("INSERT INTO post_view_logs (user_id, post_id, viewed_at) VALUES (?, ?, ?)", viewer, id, at(T1))
            return id to uuid
        }

        fun member(party: Long, user: Long, role: String) {
            insert(
                """INSERT INTO user_party (role, joined_at, member_status, party_id, user_id, status_changed_at)
                   VALUES (?, ?, 'JOINED', ?, ?, ?)""",
                role, at(T0), party, user, at(T0),
            )
            insert("INSERT INTO chat_participant (user_id, room_id) VALUES (?, ?)", user, party)
        }

        fun application(party: Long, applicant: Long, status: String) {
            insert(
                "INSERT INTO party_application (party_id, applicant_id, status, applied_at, status_changed_at) VALUES (?, ?, ?, ?, ?)",
                party, applicant, status, at(T0), at(T1),
            )
        }

        fun partyPlan(party: Long) {
            val plan = insert(
                """INSERT INTO party_plan (uuid, title, destination, center_lat, center_lng, party_id, region_code)
                   VALUES (?, '사본', '제주', 33.5, 126.5, ?, '00')""",
                uuid(), party,
            )
            insert(
                """INSERT INTO party_plan_marker (uuid, lat, lng, date, day_num, idx, place, party_plan_id)
                   VALUES (?, 33.5, 126.5, ?, 1, 0, '장소', ?)""",
                uuid(), at(T0), plan,
            )
        }

        fun message(party: Long, sender: Long): Long = insert(
            "INSERT INTO chat_message (uuid, room_id, sender_id, body, created_at) VALUES (?, ?, ?, '안녕', ?)",
            uuid(), party, sender, at(T1),
        )

        fun key(user: Long, scope: String, resource: String) {
            insert(
                "INSERT INTO idempotency_key (scope, idempotency_key, resource_uuid, request_hash, user_id) VALUES (?, ?, ?, ?, ?)",
                scope, uuid(), resource, "0".repeat(HASH_LENGTH), user,
            )
        }

        /** Two parties (with and without a post) with every child kind, plus a bystander's own plan. */
        fun seed() {
            val host = user()
            val member = user()
            val applicant = user()
            val bystander = user()
            val hostPlan = plan(host)
            plan(bystander)
            val (withPost, withPostUuid) = party(hostPlan)
            val (postId, postUuid) = post(withPost, host, hostPlan, member)
            member(withPost, host, "HOST")
            member(withPost, member, "MEMBER")
            application(withPost, member, "ACCEPTED")
            application(withPost, applicant, "PENDING")
            partyPlan(withPost)
            message(withPost, host)
            val cursor = message(withPost, member)
            db.jdbc.update("UPDATE user_party SET last_read_message_id = ? WHERE user_id = ?", cursor, member)
            val (withoutPost, _) = party(null)
            member(withoutPost, host, "HOST")
            application(withoutPost, applicant, "PENDING")
            message(withoutPost, host)
            key(host, "CREATE_PARTY", withPostUuid)
            key(host, "CREATE_POST", postUuid)
            key(host, "CREATE_PLAN", uuid())
            check(postId > 0) { "post not inserted" }
        }

        private fun uuid() = UUID.randomUUID().toString()

        private fun at(instant: Instant) = Timestamp.from(instant)
    }

    private fun companionVersion(): Int {
        val resources = PathMatchingResourcePatternResolver().getResources(MIGRATION_PATTERN)
        val name = resources.singleOrNull()?.filename ?: error("no single migration matching $MIGRATION_PATTERN")
        return name.removePrefix("V").substringBefore("__").toInt()
    }

    private fun previousVersion(): String = (companionVersion() - 1).toString()

    private fun count(db: PlaceDb, sql: String): Long = db.jdbc.queryForObject(sql, Long::class.java) ?: -1L

    private fun tables(db: PlaceDb, names: List<String>): List<String> = db.jdbc.queryForList(
        "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE()", String::class.java,
    ).filter { it in names }

    private fun columns(db: PlaceDb, table: String): List<String> = db.jdbc.queryForList(
        "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
        String::class.java, table,
    )

    private fun constraints(db: PlaceDb, table: String): List<String> = db.jdbc.queryForList(
        "SELECT CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
        String::class.java, table,
    )

    private fun indexes(db: PlaceDb, table: String): List<String> = db.jdbc.queryForList(
        "SELECT DISTINCT INDEX_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
        String::class.java, table,
    )

    private fun parents(db: PlaceDb, table: String): Set<String> = db.jdbc.queryForList(
        """SELECT DISTINCT REFERENCED_TABLE_NAME FROM information_schema.KEY_COLUMN_USAGE
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND REFERENCED_TABLE_NAME IS NOT NULL""",
        String::class.java, table,
    ).toSet()

    private fun postForeignKeys(db: PlaceDb, column: String): List<String> = db.jdbc.queryForList(
        """SELECT CONSTRAINT_NAME FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA = DATABASE()
           AND TABLE_NAME = 'post' AND COLUMN_NAME = ? AND REFERENCED_TABLE_NAME IS NOT NULL""",
        String::class.java, column,
    )

    /** Accounts, personal plans, their markers and plan creation keys, every column of every row. */
    private fun keptRows(db: PlaceDb): Map<String, List<Map<String, Any?>>> = mapOf(
        "user" to db.jdbc.queryForList("SELECT * FROM user ORDER BY id"),
        "plan" to db.jdbc.queryForList("SELECT * FROM plan ORDER BY id"),
        "marker" to db.jdbc.queryForList("SELECT * FROM marker ORDER BY id"),
        "plan keys" to db.jdbc.queryForList("SELECT * FROM idempotency_key WHERE scope = 'CREATE_PLAN' ORDER BY id"),
    )

    private fun shouldHoldNoCompanionData(db: PlaceDb) {
        tables(db, LEGACY_TABLES).shouldBeEmpty()
        EMPTIED_TABLES.forEach { table -> withClue(table) { count(db, "SELECT COUNT(*) FROM $table") shouldBe 0L } }
        count(db, "SELECT COUNT(*) FROM idempotency_key WHERE scope IN ('CREATE_PARTY', 'CREATE_POST')") shouldBe 0L
    }

    private fun migrateSeeded(db: PlaceDb) {
        OldData(db).seed()
        val kept = keptRows(db)
        withClue("seeded plan rows") { kept.getValue("plan").size shouldBe 2 }

        db.migrate()

        succeeded(db) shouldBe true
        shouldHoldNoCompanionData(db)
        keptRows(db) shouldBe kept
    }

    private fun renamePostForeignKeys(db: PlaceDb) {
        (postForeignKeys(db, "party_id") + postForeignKeys(db, "plan_id")).forEach {
            db.jdbc.execute("ALTER TABLE post DROP FOREIGN KEY `$it`")
        }
        db.jdbc.execute(
            """ALTER TABLE post ADD CONSTRAINT fk_legacy_post_party_a FOREIGN KEY (party_id) REFERENCES party (id),
               ADD CONSTRAINT fk_legacy_post_party_b FOREIGN KEY (party_id) REFERENCES party (id)""",
        )
        postForeignKeys(db, "party_id").sorted() shouldBe listOf("fk_legacy_post_party_a", "fk_legacy_post_party_b")
        postForeignKeys(db, "plan_id").shouldBeEmpty()
    }

    private fun succeeded(db: PlaceDb): Boolean = db.jdbc.queryForObject(
        "SELECT success FROM flyway_schema_history WHERE version = ?", Boolean::class.java, companionVersion().toString(),
    ) ?: false

    /** Runs [sql] with foreign key checks off on one connection and returns the error message, or null. */
    private fun insertError(db: PlaceDb, sql: String, args: List<Any?>): String? =
        db.jdbc.execute(
            ConnectionCallback<String?> { connection ->
                connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 0") }
                try {
                    runCatching {
                        connection.prepareStatement(sql).use { statement ->
                            args.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
                            statement.executeUpdate()
                        }
                    }.exceptionOrNull()?.let { it.message ?: it.toString() }
                } finally {
                    connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 1") }
                }
            },
        )

    private fun shouldRejectBoth(db: PlaceDb, sql: String, constraint: String) {
        withClue("$constraint, tour id only") { insertError(db, sql, listOf(UUID.randomUUID().toString(), null, TOUR_ID)).shouldBeNull() }
        withClue("$constraint, place only") { insertError(db, sql, listOf(UUID.randomUUID().toString(), 1L, null)).shouldBeNull() }
        val both = insertError(db, sql, listOf(UUID.randomUUID().toString(), 1L, TOUR_ID))
        withClue("$constraint, both") {
            both.shouldNotBeNull()
            both shouldContainIgnoringCase constraint
        }
    }

    init {
        given("AC1 지금 스키마에 옛 파티 데이터와 계정, 개인 계획서가 있을 때") {
            then("AC1 migration이 끝까지 돌고 옛 파티, 모집글, 신청, 멤버십, 채팅 행이 없으며 계정, 개인 계획서, 마커는 값까지 그대로다") {
                migrateSeeded(PlaceDb(target = previousVersion()))
            }
            then("AC1 post.party_id 외래 키가 다른 이름으로 둘이고 post.plan_id 외래 키가 없어도 같은 결과다") {
                val db = PlaceDb(target = previousVersion())
                renamePostForeignKeys(db)
                migrateSeeded(db)
            }
        }

        given("AC2 데이터가 없는 DB") {
            then("AC2 직전 버전의 빈 DB에서 migration이 끝까지 돈다") {
                val db = PlaceDb(target = previousVersion())
                db.migrate()
                succeeded(db) shouldBe true
                tables(db, NEW_TABLES).sorted() shouldBe NEW_TABLES.sorted()
            }
            then("AC2 아무것도 없는 DB에서 처음부터 끝까지 돈다") {
                val db = PlaceDb(target = companionVersion().toString())
                succeeded(db) shouldBe true
                tables(db, LEGACY_TABLES).shouldBeEmpty()
            }
        }

        given("AC3 migration 뒤 스키마") {
            then("AC3 옛 테이블 5개와 post.party_id, post.plan_id가 없고 일정, 정원, 여행지, 인원 수, 진행 상태가 모집글에 있다") {
                val db = PlaceDb()
                tables(db, LEGACY_TABLES).shouldBeEmpty()
                val postColumns = columns(db, "post")
                postColumns.filter { it in listOf("party_id", "plan_id") }.shouldBeEmpty()
                postColumns shouldContainAll POST_COLUMNS
                columns(db, "chat_room") shouldContainAll listOf("room_id", "uuid", "post_id")
            }
            then("AC3 멤버십, 신청, 계획서 사본, 채팅방의 부모는 모집글뿐이고 모집글을 가리키는 외래 키는 연쇄 삭제가 없다") {
                val db = PlaceDb()
                PARENTS.forEach { (table, expected) -> withClue(table) { parents(db, table) shouldBe expected } }
                db.jdbc.queryForList(
                    """SELECT CONSTRAINT_NAME FROM information_schema.REFERENTIAL_CONSTRAINTS
                       WHERE CONSTRAINT_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME = 'post'
                       AND DELETE_RULE IN ('CASCADE', 'SET NULL')""",
                    String::class.java,
                ).shouldBeEmpty()
            }
            then("AC3 정해진 제약과 인덱스가 있고 옛 인덱스는 없다") {
                val db = PlaceDb()
                CONSTRAINTS.forEach { (table, names) -> withClue(table) { constraints(db, table) shouldContainAll names } }
                INDEXES.forEach { (table, names) -> withClue(table) { indexes(db, table) shouldContainAll names } }
                indexes(db, "post").filter { it in listOf("idx_post_created_at", "uk_post_party") }.shouldBeEmpty()
                db.jdbc.queryForList(
                    """SELECT COLUMN_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()
                       AND TABLE_NAME = 'post' AND INDEX_NAME = 'idx_post_hidden_created_at' ORDER BY SEQ_IN_INDEX""",
                    String::class.java,
                ) shouldBe listOf("hidden", "created_at")
            }
            then("AC3 장소 CHECK 셋이 상점과 관광공사 값을 함께 가진 행을 거절한다") {
                val db = PlaceDb()
                shouldRejectBoth(db, POST_INSERT, "chk_post_single_place")
                shouldRejectBoth(db, PLAN_INSERT, "chk_companion_plan_single_place")
                shouldRejectBoth(db, MARKER_INSERT, "chk_companion_plan_marker_single_place")
            }
        }

        given("AC17 이관 전 쓴 생성 멱등 키") {
            then("AC17 파티와 모집글 생성 키는 지워지고 계획서 생성 키는 남는다") {
                val db = PlaceDb(target = previousVersion())
                OldData(db).seed()
                db.migrate()
                count(db, "SELECT COUNT(*) FROM idempotency_key WHERE scope IN ('CREATE_PARTY', 'CREATE_POST')") shouldBe 0L
                count(db, "SELECT COUNT(*) FROM idempotency_key WHERE scope = 'CREATE_PLAN'") shouldBe 1L
            }
        }
    }

    private companion object {
        const val MIGRATION_PATTERN = "classpath*:db/migration/V*__companion_on_post.sql"
        const val TAG_LENGTH = 8
        const val HASH_LENGTH = 64
        const val TOUR_ID = "126508"
        val T0: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val T1: Instant = Instant.parse("2026-11-03T00:00:00Z")
        val LEGACY_TABLES = listOf("party", "user_party", "party_application", "party_plan", "party_plan_marker")
        val NEW_TABLES = listOf(
            "companion_member", "companion_application", "companion_plan", "companion_plan_marker",
            "chat_room", "chat_message", "chat_participant",
        )
        val EMPTIED_TABLES = listOf(
            "post", "comp_preference", "post_view_counts", "post_view_logs", "companion_member",
            "companion_application", "companion_plan", "companion_plan_marker", "chat_room", "chat_message",
            "chat_participant",
        )
        val POST_COLUMNS = listOf(
            "legacy_party_uuid", "hidden", "itin_start", "itin_finish", "destination", "joined", "capacity",
            "progress_status", "region_code", "place_id", "tour_content_id",
        )
        val PARENTS = mapOf(
            "companion_member" to setOf("post", "user"),
            "companion_application" to setOf("post", "user"),
            "companion_plan" to setOf("post", "region", "place"),
            "companion_plan_marker" to setOf("companion_plan", "place"),
            "chat_room" to setOf("post"),
            "chat_message" to setOf("chat_room", "user"),
            "chat_participant" to setOf("chat_room", "user"),
        )
        val CONSTRAINTS = mapOf(
            "post" to listOf("uk_post_legacy_party_uuid", "fk_post_region", "fk_post_place", "chk_post_single_place"),
            "companion_member" to listOf(
                "uk_companion_member_user_post", "fk_companion_member_post", "fk_companion_member_user",
            ),
            "companion_application" to listOf("fk_companion_application_post", "fk_companion_application_applicant"),
            "companion_plan" to listOf(
                "uk_companion_plan_uuid", "uk_companion_plan_post", "fk_companion_plan_post",
                "fk_companion_plan_region", "fk_companion_plan_place", "chk_companion_plan_single_place",
            ),
            "companion_plan_marker" to listOf(
                "uk_companion_plan_marker_uuid", "fk_companion_plan_marker_plan", "fk_companion_plan_marker_place",
                "chk_companion_plan_marker_single_place",
            ),
            "chat_room" to listOf("uk_chat_room_uuid", "uk_chat_room_post", "fk_chat_room_post"),
        )
        val INDEXES = mapOf(
            "post" to listOf("idx_post_hidden_created_at"),
            "companion_member" to listOf("idx_companion_member_post_user"),
            "companion_application" to listOf(
                "idx_companion_application_post_status", "idx_companion_application_applicant_post",
            ),
            "companion_plan_marker" to listOf("idx_companion_plan_marker_plan_day_idx"),
        )
        const val POST_INSERT = """INSERT INTO post (uuid, title, content, author_id, legacy_party_uuid, itin_start,
            itin_finish, destination, joined, capacity, place_id, tour_content_id)
            VALUES (?, 't', 'c', 1, UUID(), NOW(), NOW(), 'd', 1, 2, ?, ?)"""
        const val PLAN_INSERT = """INSERT INTO companion_plan (uuid, post_id, title, destination, center_lat, center_lng,
            place_id, tour_content_id) VALUES (?, 1, 't', 'd', 37.5, 127.0, ?, ?)"""
        const val MARKER_INSERT = """INSERT INTO companion_plan_marker (uuid, companion_plan_id, lat, lng, date, day_num,
            idx, place, place_id, tour_content_id) VALUES (?, 1, 37.5, 127.0, NOW(), 1, 0, 'p', ?, ?)"""
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionConcurrencyAcceptanceDockerTest.kt`
Cases: AC8, AC19

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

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
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Races through the old HTTP routes on MySQL, where REPEATABLE READ and gap locks exist (H2 has
 * neither). Each pair starts together over several rounds; the outcomes are the ones the existing
 * race tests pin, now with the post row as the one root lock (AC19), and the same-key publish
 * returns the same post (AC8).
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
class CompanionConcurrencyAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var mapper: ObjectMapper

    private data class Reply(val status: Int, val body: String?, val json: JsonNode) {
        val errorCode: String? get() = json.path("errorCode").textValue()
        val success: Boolean get() = status / STATUS_CLASS == SUCCESS_CLASS
    }

    private fun user(): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag))
    }

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null, key: String? = null): Reply {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        if (key != null) headers.set("Idempotency-Key", key)
        val response = rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
        val text = response.body
        val json = text?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        return Reply(response.statusCode.value(), text, json ?: mapper.createObjectNode())
    }

    private fun ok(reply: Reply): JsonNode {
        withClue("HTTP ${reply.status} ${reply.body}") { reply.success shouldBe true }
        return reply.json
    }

    private fun companion(host: User): UUID {
        val start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val body = mapOf(
            "name" to "파티", "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(2, ChronoUnit.DAYS).toString(), "location" to "Seoul",
        )
        return UUID.fromString(ok(call(host, HttpMethod.POST, "/parties", body)).path("uuid").asText())
    }

    private fun publish(host: User, party: UUID, key: String? = null): Reply {
        val body = mapOf("partyUuid" to party.toString(), "title" to "모집글", "content" to "본문", "isInstant" to false)
        return call(host, HttpMethod.POST, "/posts", body, key)
    }

    private fun requestJoin(applicant: User, party: UUID): Reply =
        call(applicant, HttpMethod.POST, "/parties/$party/join-requests", mapOf("applicationNote" to "같이 가요"))

    private fun complete(host: User, party: UUID): Reply = call(host, HttpMethod.POST, "/parties/$party/complete")

    private fun <A, B> race(first: () -> A, second: () -> B): Pair<A, B> {
        val pool = Executors.newFixedThreadPool(2)
        try {
            val start = CountDownLatch(1)
            val a = pool.submit<A> { start.await(); first() }
            val b = pool.submit<B> { start.await(); second() }
            start.countDown()
            return a.get(WAIT_SECONDS, TimeUnit.SECONDS) to b.get(WAIT_SECONDS, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
    }

    private fun long(sql: String, vararg args: Any): Long = jdbc.queryForObject(sql, Long::class.java, *args) ?: -1L

    private fun text(sql: String, party: UUID): String? = jdbc.queryForObject(sql, String::class.java, party.toString())

    private fun sameKeyPublish() {
        val host = user()
        val party = companion(host)
        val key = UUID.randomUUID().toString()

        val (a, b) = race({ publish(host, party, key) }, { publish(host, party, key) })

        ok(a).path("uuid").asText() shouldBe ok(b).path("uuid").asText()
        long("SELECT COUNT(*) FROM post WHERE legacy_party_uuid = ? AND hidden = FALSE", party.toString()) shouldBe 1L
    }

    private fun completeVersusJoin() {
        val host = user()
        val applicant = user()
        val party = companion(host)

        val (completion, join) = race({ complete(host, party) }, { requestJoin(applicant, party) })

        withClue("complete ${completion.status} ${completion.body}") { completion.success shouldBe true }
        withClue("join ${join.status} ${join.body}") {
            (join.success || (join.status == CONFLICT && join.errorCode == "PARTY_COMPLETED")) shouldBe true
        }
        text(PROGRESS_SQL, party) shouldBe "COMPLETED"
        long(PENDING_SQL, party.toString()) shouldBe 0L
    }

    private fun samePairJoins() {
        val host = user()
        val applicant = user()
        val party = companion(host)

        val (a, b) = race({ requestJoin(applicant, party) }, { requestJoin(applicant, party) })

        withClue("${a.status} ${a.body} / ${b.status} ${b.body}") { (a.success && b.success) shouldBe true }
        long(APPLICATIONS_OF_SQL, party.toString(), applicant.id) shouldBe 1L
        long(PENDING_SQL, party.toString()) shouldBe 1L
    }

    private fun updateVersusComplete() {
        val host = user()
        val party = companion(host)
        val post = ok(publish(host, party)).path("uuid").asText()
        val edit = mapOf("title" to "수정", "content" to "수정 내용", "isInstant" to false)

        val (update, completion) = race({ call(host, HttpMethod.PUT, "/posts/$post", edit) }, { complete(host, party) })

        withClue("complete ${completion.status} ${completion.body}") { completion.success shouldBe true }
        withClue("update ${update.status} ${update.body}") {
            (update.success || (update.status == CONFLICT && update.errorCode == "PARTY_COMPLETED")) shouldBe true
        }
        text(PROGRESS_SQL, party) shouldBe "COMPLETED"
        text("SELECT status FROM post WHERE legacy_party_uuid = ?", party) shouldBe "RECRUITMENT_COMPLETED"
    }

    private fun approveVersusWithdraw() {
        val host = user()
        val applicant = user()
        val party = companion(host)
        ok(requestJoin(applicant, party))

        val (approve, withdraw) = race(
            { call(host, HttpMethod.POST, "/parties/$party/join-requests/${applicant.uuid}/approve") },
            { call(applicant, HttpMethod.DELETE, "/users/me") },
        )

        withClue("approve ${approve.status} ${approve.body} / withdraw ${withdraw.status} ${withdraw.body}") {
            (approve.status < SERVER_ERROR) shouldBe true
            approve.errorCode shouldNotBe RETRY_CODE
            (withdraw.success || (withdraw.status == CONFLICT && withdraw.errorCode == RETRY_CODE)) shouldBe true
            long(JOINED_MISMATCH_SQL, party.toString()) shouldBe 0L
            val joined = long(APPLICANT_JOINED_SQL, party.toString(), applicant.id)
            if (withdraw.success) joined shouldBe 0L else joined shouldBe 1L
        }
    }

    init {
        extensions(SpringExtension())

        given("AC8 같은 멱등 키의 옛 POST /posts를 MySQL에서 동시에 보내면") {
            then("AC8 둘 다 같은 모집글을 받고 보이는 모집글은 하나다") { repeat(ROUNDS) { sameKeyPublish() } }
        }
        given("AC19 모집글 행 → 신청 → 멤버십 순서의 경합") {
            then("AC19 완료와 신청: 대기 신청이 완료된 동행에 남지 않는다") { repeat(ROUNDS) { completeVersusJoin() } }
            then("AC19 같은 쌍의 동시 신청: 둘 다 성공하고 대기 신청은 하나다") { repeat(ROUNDS) { samePairJoins() } }
            then("AC19 모집글 수정과 완료: 교착 없이 완료되고 모집글이 마감된다") { repeat(ROUNDS) { updateVersusComplete() } }
            then("AC19 승인과 탈퇴: 인원 수가 멤버십과 맞고 탈퇴한 신청자는 멤버가 아니다") {
                repeat(ROUNDS) { approveVersusWithdraw() }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val ROUNDS = 5
        private const val CAPACITY = 4
        private const val NICKNAME_LENGTH = 10
        private const val WAIT_SECONDS = 30L
        private const val STATUS_CLASS = 100
        private const val SUCCESS_CLASS = 2
        private const val CONFLICT = 409
        private const val SERVER_ERROR = 500
        private const val RETRY_CODE = "CONCURRENT_REQUEST_CONFLICT"
        private const val PROGRESS_SQL = "SELECT progress_status FROM post WHERE legacy_party_uuid = ?"
        private const val PENDING_SQL = """SELECT COUNT(*) FROM companion_application a JOIN post p ON p.id = a.post_id
            WHERE p.legacy_party_uuid = ? AND a.status = 'PENDING'"""
        private const val APPLICATIONS_OF_SQL = """SELECT COUNT(*) FROM companion_application a
            JOIN post p ON p.id = a.post_id WHERE p.legacy_party_uuid = ? AND a.applicant_id = ?"""
        private const val JOINED_MISMATCH_SQL = """SELECT p.joined - (SELECT COUNT(*) FROM companion_member m
            WHERE m.post_id = p.id AND m.member_status = 'JOINED') FROM post p WHERE p.legacy_party_uuid = ?"""
        private const val APPLICANT_JOINED_SQL = """SELECT COUNT(*) FROM companion_member m JOIN post p ON p.id = m.post_id
            WHERE p.legacy_party_uuid = ? AND m.user_id = ? AND m.member_status = 'JOINED'"""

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

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/loadtestdata/LoadtestCompanionAcceptanceDockerTest.kt`
Cases: AC22

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.loadtestdata

import com.dogGetDrunk.meetjyou.loadtestdata.ENV_PASSWORD
import com.dogGetDrunk.meetjyou.loadtestdata.ENV_URL
import com.dogGetDrunk.meetjyou.loadtestdata.ENV_USER
import com.dogGetDrunk.meetjyou.loadtestdata.ExitCode
import com.dogGetDrunk.meetjyou.loadtestdata.LoadtestDataCli
import com.dogGetDrunk.meetjyou.support.MySqlDatabase
import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.util.UUID

private data class CliRun(val exit: Int, val output: String)

private fun cli(db: MySqlDatabase, vararg args: String): CliRun {
    val buffer = ByteArrayOutputStream()
    val env = mapOf(ENV_URL to db.jdbcUrl, ENV_USER to db.username, ENV_PASSWORD to db.password)
    val exit = PrintStream(buffer, true, Charsets.UTF_8).use { LoadtestDataCli.run(args.toList(), env, it) }
    return CliRun(exit, buffer.toString(Charsets.UTF_8))
}

private fun jdbc(db: MySqlDatabase) = JdbcTemplate(DriverManagerDataSource(db.jdbcUrl, db.username, db.password))

private fun JdbcTemplate.count(sql: String): Long = queryForObject(sql, Long::class.java) ?: -1L

private val COMPANION_TABLES = listOf(
    "post", "companion_member", "companion_application", "companion_plan", "companion_plan_marker", "chat_room",
    "chat_message", "chat_participant", "comp_preference", "post_view_counts", "post_view_logs",
)

/** AC22: the load-test data tool writes the companion tables, removes all it wrote, and guards the new schema. */
class LoadtestCompanionAcceptanceDockerTest : BehaviorSpec({
    Given("AC22 마이그레이션된 DB에 실제 계정과 개인 계획서가 있을 때") {
        Then("AC22 seed는 모집글, companion 표, 새 chat_room에 쓰고 cleanup은 쓴 것을 남김없이 지운다") {
            val db = SharedMySql.newMigratedDatabase()
            val sql = jdbc(db)
            val realUser = UUID.randomUUID().toString()
            sql.update(
                "INSERT INTO `user` (uuid, nickname, auth_provider, external_id) VALUES (?, 'realusr1', 'KAKAO', '4100000999')",
                realUser,
            )
            sql.update(
                """INSERT INTO plan (uuid, title, itin_start, itin_finish, destination, center_lat, center_lng, owner_id,
                   region_code) SELECT ?, '내 계획', NOW(), NOW(), '제주', 33.5, 126.5, id, '00' FROM `user` WHERE uuid = ?""",
                UUID.randomUUID().toString(), realUser,
            )

            val seed = cli(db, "seed", "--users", "8", "--messages-per-party", "3", "--confirm", db.name)
            withClue(seed.output) { seed.exit shouldBe ExitCode.OK }
            sql.count("SELECT COUNT(*) FROM post") shouldBe 2L
            sql.count("SELECT COUNT(*) FROM chat_room WHERE post_id IS NOT NULL") shouldBe 2L
            sql.count("SELECT COUNT(*) FROM companion_member WHERE member_status = 'JOINED'") shouldBe 8L
            sql.count("SELECT COUNT(*) FROM companion_application WHERE status = 'ACCEPTED'") shouldBe 6L
            sql.count("SELECT COUNT(*) FROM companion_application WHERE status = 'PENDING'") shouldBe 1L
            sql.count("SELECT COUNT(*) FROM chat_message") shouldBe 6L
            sql.count("SELECT COUNT(*) FROM companion_plan") shouldBeGreaterThan 0L

            val cleanup = cli(db, "cleanup", "--confirm", db.name)
            withClue(cleanup.output) { cleanup.exit shouldBe ExitCode.OK }
            COMPANION_TABLES.forEach { table -> withClue(table) { sql.count("SELECT COUNT(*) FROM $table") shouldBe 0L } }
            sql.count("SELECT COUNT(*) FROM `user` WHERE external_id LIKE 'loadtest-seed-%'") shouldBe 0L
            sql.count("SELECT COUNT(*) FROM user_social_account WHERE external_id LIKE 'loadtest-seed-%'") shouldBe 0L
            sql.count("SELECT COUNT(*) FROM `user` WHERE nickname = 'realusr1'") shouldBe 1L
            sql.count("SELECT COUNT(*) FROM plan WHERE title = '내 계획'") shouldBe 1L
        }
    }

    Given("AC22 스키마 검사") {
        Then("AC22 Flyway가 만든 지금 스키마에서는 plan 명령이 통과한다") {
            val run = cli(SharedMySql.newMigratedDatabase(), "plan")
            withClue(run.output) { run.exit shouldBe ExitCode.OK }
        }
        Then("AC22 post를 가리키는 선언 안 된 외래 키가 생기면 plan이 알리고 거부한다") {
            val db = SharedMySql.newMigratedDatabase()
            jdbc(db).execute(
                "CREATE TABLE loadtest_probe (id INT PRIMARY KEY, post_id INT NOT NULL, FOREIGN KEY (post_id) REFERENCES post (id))",
            )

            val run = cli(db, "plan")

            withClue(run.output) { run.exit shouldBe ExitCode.REFUSED }
            run.output shouldContain "undeclared foreign key loadtest_probe.post_id -> post"
        }
    }
})
```

## Questions

- Q1: The spec says a hidden post's old uuid gets a 404 on "every post route". But the post image download routes (`POST /posts/{uuid}/img/original/par/download`, `/posts/img/thumbnail/par/download`) never read the database today; they issue a PAR for any uuid. Should these routes also answer 404, or `null` in a thumbnail slot, for an old hidden uuid? The tests check only the routes that look a post up (GET, PUT, status PATCH, DELETE, image upload, image delete).
- Q2: When a host approves an applicant who is withdrawing at the same moment, and the withdrawal wins, which status and error code should the approve get? The documents don't settle it (it could be a not-found or a conflict). The race test only requires that it is not a server error and not `CONCURRENT_REQUEST_CONFLICT`.
- Q3: Should the companions written by the load-test seed be hidden or visible posts? The spec says only that the tool writes `post` plus the `companion_*` tables, so the test doesn't check `post.hidden` for seeded rows.
