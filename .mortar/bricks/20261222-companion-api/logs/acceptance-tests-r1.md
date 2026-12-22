# Acceptance tests, round 1

## Technique tables

Readings used below, all taken from the documents:

- `OLD` is `/parties/{partyUuid}/...`. `NEW` is `/posts/{postUuid}/...`.
- "Same as the old route" is checked by running one story on two equal companions, once per family, and comparing the answers.
- The rule "no `name` key" is checked outside `region`, `place` and `placeDetail`, which carry their own `name`.
- No case needs a property-based tool. The routes, notification types and gates are finite sets and are enumerated.

### Equivalence partitioning

| Input or state | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Create body | `companion` only, `partyUuid` only | both, neither, `companion: null`, `companion` missing one required field | AC1, AC2, AC4 |
| Plan on create or edit | none, own personal plan, the stored copy (edit) | someone else's, unknown, another companion's copy (edit) | AC1, AC2, AC5 |
| `Idempotency-Key` | none, new, same key with same body | same key with another title, same key with another nested capacity, key over the limit | AC3 |
| Edit body | post fields only, full `companion`, `companion` without `planUuid` | each required field missing, empty object, only `planUuid` | AC5, AC6 |
| Caller | current host, JOINED member, applicant, stranger, former host, admin | the wrong one for each gate | AC5, AC7, AC8, AC10, AC11, AC13, AC18, AC27 |
| Path uuid | listed post | unknown uuid, hidden draft (called by its host), old party uuid | AC13, AC19 |
| Post visibility | listed | hidden draft: `postUuid` null or absent, left out of the lists | AC18, AC20, AC21, AC29 |
| Pending applicants | 0, 2 | not applicable | AC7, AC14 |
| Creation path | old two steps, one request | not applicable | AC4, AC26 |

### Boundary value analysis

| Value | Accepted | Rejected | Cases |
|---|---|---|---|
| Capacity | 1, 10 | 0, 11 | AC1, AC2, AC5 |
| Capacity against joined (2) | 2 | 1 | AC5 |
| Start time | now | 10 minutes ago, 1 day ago | AC1, AC2, AC5 |
| Finish against start | after | equal, before | AC2, AC5 |
| Plan copy window (KST days) | first day 00:00:00, last day 23:59:59 | one second before the first day, 00:00:00 after the last day | AC1 |
| Key length | 255 | 256 | AC3 |
| Re-application after a rejection | 25 hours | 23 hours, at once | AC8 |

### Decision tables

`DELETE /posts/{uuid}`:

| Post | Caller | State | Other JOINED members | Result | Cases |
|---|---|---|---|---|---|
| listed | host | in progress | none (never, LEFT or BANNED only) | 2xx, all gone | AC14 |
| listed | host | in progress | one | 409 `COMPANION_HAS_MEMBERS` | AC12 |
| listed | host | completed | none or one | 409 `PARTY_COMPLETED` | AC13 |
| listed | member, applicant, stranger, former host | in progress | any | 403 | AC13 |
| listed | member | completed | any | 403 | AC13 |
| unknown, draft, old uuid | any | any | any | 404 | AC13 |

Plan and notice reads:

| Viewer | Plan public | Plan route | Notice route | Plan in `GET /posts/{uuid}` | Cases |
|---|---|---|---|---|---|
| member | yes | 200 | 200 | shown | AC11, AC26 |
| member | no | 200 | 200 | null (today's rule) | AC11, AC26 |
| stranger | yes | 200 | 403 | shown | AC11, AC26 |
| stranger | no | 403 | 403 | null | AC11, AC26 |
| host, no plan | not applicable | 404 | 404 | null | AC11 |

Edits that break two rules at once: past start and low capacity gives 400. Low capacity and someone else's plan gives 409 `PARTY_CAPACITY_BELOW_JOINED` (AC5).

### State transitions

| From | Event | To | Must not happen | Cases |
|---|---|---|---|---|
| none | one-request create | listed | a second listing through `partyUuid` | AC1, AC4 |
| hidden draft | old `POST /posts` | listed | visible before it | AC4 |
| in progress | complete | completed, pending rejected | a second notification on retry, a PENDING row left | AC7, AC9 |
| completed | any blocked write | completed | any change | AC16, AC17, AC28 |
| in progress, host alone | delete | gone | half-deleted rows, a member on a deleted companion | AC14, AC15 |
| in progress, with members | host leaves | in progress, new host | deletion | AC10 |
| application PENDING | resend, cancel, approve, reject | PENDING, none, ACCEPTED, REJECTED | two PENDING rows | AC8 |
| recruiting | status change | closed, then recruiting | a change after completion | AC28 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/support/CompanionScenes.kt`

Cases: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC10, AC11, AC12, AC13, AC14, AC16, AC17, AC18, AC19, AC20, AC21, AC22, AC23, AC24, AC25, AC26, AC27, AC28, AC29

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi.support

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.springframework.context.ApplicationContext
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** The two route families of one companion: the old app's party routes and the new post routes. */
enum class RouteFamily {
    OLD,
    NEW,
    ;

    fun of(scene: Scene): String = if (this == OLD) "/parties/${scene.party}" else "/posts/${scene.post}"
}

/** One companion as both apps name it: [party] is the old party uuid, [post] the post uuid. */
data class Scene(val host: User, val party: UUID, val post: UUID, val postId: Long)

/** What a caller learns from an answer besides its body. */
data class Answer(val status: Int, val errorCode: String?)

data class Push(val type: String, val title: String, val body: String, val data: JsonNode, val dedupKey: String)

/**
 * Companions built for the post-based API specs. They are set up through the old routes, so a broken
 * new route fails its own case and not the setup of every other one.
 */
class CompanionScenes(private val context: ApplicationContext) {
    val api = LegacyApi(context)
    private val mapper = context.getBean(ObjectMapper::class.java)

    val port: Int get() = context.environment.getRequiredProperty("local.server.port").toInt()

    fun draft(
        host: User = api.user(),
        planUuid: UUID? = null,
        capacity: Int = LegacyApi.CAPACITY,
        daysAhead: Long = LegacyApi.DEFAULT_DAYS_AHEAD,
    ): Scene {
        val body = api.partyBody(daysAhead = daysAhead, planUuid = planUuid) + ("capacity" to capacity)
        return sceneOf(host, api.uuidOf(api.ok(api.post(host, "/parties", body)), "uuid"))
    }

    fun publish(draft: Scene, title: String = TITLE, isPlanPublic: Boolean? = null): Scene {
        api.ok(api.publish(draft.host, draft.party, title, isPlanPublic))
        return sceneOf(draft.host, draft.party)
    }

    fun listed(
        host: User = api.user(),
        planUuid: UUID? = null,
        isPlanPublic: Boolean? = null,
        capacity: Int = LegacyApi.CAPACITY,
    ): Scene = publish(draft(host, planUuid, capacity), isPlanPublic = isPlanPublic)

    /** A companion made by the one-request create. */
    fun created(host: User = api.user(), planUuid: UUID? = null, isPlanPublic: Boolean? = null): Scene {
        val body = createBody(companionPart(planUuid), isPlanPublic = isPlanPublic)
        val made = api.ok(api.post(host, "/posts", body))
        return sceneOf(host, api.uuidOf(made.path("chatRoom"), "partyUuid"))
    }

    fun sceneOf(host: User, party: UUID): Scene {
        val row = api.postRow(party) ?: error("no post row for $party")
        return Scene(host, party, row.uuid, row.id)
    }

    fun companionPart(planUuid: UUID? = null, daysAhead: Long = LegacyApi.DEFAULT_DAYS_AHEAD): Map<String, Any?> =
        api.partyBody(daysAhead = daysAhead, planUuid = planUuid) - "name"

    fun createBody(
        companion: Map<String, Any?>,
        title: String = TITLE,
        isPlanPublic: Boolean? = null,
    ): Map<String, Any?> =
        (api.postBody(UUID.randomUUID(), title, isPlanPublic) - "partyUuid") + ("companion" to companion)

    fun create(host: User, companion: Map<String, Any?>, key: String? = null): Reply =
        api.post(host, "/posts", createBody(companion), key)

    fun member(scene: Scene): User {
        val user = api.user()
        api.join(scene.host, scene.party, user)
        return user
    }

    fun applicant(scene: Scene): User {
        val user = api.user()
        api.ok(api.requestJoin(user, scene.party))
        return user
    }

    fun marker(place: String, date: Instant, dayNum: Int): Map<String, Any?> = mapOf(
        "lat" to LAT, "lng" to LNG, "date" to date.toString(), "dayNum" to dayNum, "idx" to 0,
        "place" to place, "memo" to null,
    )

    /**
     * A personal plan one day longer than the default trip on both sides, with markers on the last
     * second before the trip, its first and last second, and the first second after it (KST days).
     */
    fun widePlan(owner: User): UUID {
        val firstMidnight = api.startOf(LegacyApi.DEFAULT_DAYS_AHEAD).minus(START_OF_DAY)
        val afterLastDay = firstMidnight.plus(TRIP_DAYS)
        val markers = listOf(
            marker("전날 자정 전", firstMidnight.minusSeconds(1), 1), marker(FIRST_PLACE, firstMidnight, 2),
            marker(LAST_PLACE, afterLastDay.minusSeconds(1), 4), marker("다음날 0시", afterLastDay, 5),
        )
        val body = mapOf(
            "title" to WIDE_PLAN_TITLE, "itinStart" to api.startOf(1).toString(),
            "itinFinish" to api.startOf(5).toString(), "location" to LegacyApi.LOCATION,
            "centerLat" to LAT, "centerLng" to LNG, "memo" to null, "markers" to markers,
        )
        return api.uuidOf(api.ok(api.post(owner, "/plans", body)), "uuid")
    }

    fun request(family: RouteFamily, scene: Scene, user: User): Reply =
        api.post(user, "${family.of(scene)}/join-requests", mapOf("applicationNote" to NOTE))

    fun cancel(family: RouteFamily, scene: Scene, user: User): Reply =
        api.delete(user, "${family.of(scene)}/join-requests/me")

    fun decide(
        family: RouteFamily, scene: Scene, applicant: User, verdict: String, by: User = scene.host,
    ): Reply = api.post(by, "${family.of(scene)}/join-requests/${applicant.uuid}/$verdict")

    fun pending(family: RouteFamily, scene: Scene, by: User = scene.host): Reply =
        api.get(by, "${family.of(scene)}/join-requests")

    fun members(family: RouteFamily, scene: Scene, by: User = scene.host): Reply =
        api.get(by, "${family.of(scene)}/members")

    fun ban(family: RouteFamily, scene: Scene, target: User, by: User = scene.host): Reply =
        api.post(by, "${family.of(scene)}/members/${target.uuid}/ban")

    fun leave(family: RouteFamily, scene: Scene, user: User): Reply = api.post(user, "${family.of(scene)}/leave")

    fun complete(family: RouteFamily, scene: Scene, by: User = scene.host): Reply =
        api.post(by, "${family.of(scene)}/complete")

    fun answer(reply: Reply): Answer = Answer(reply.status, reply.errorCode)

    /** Runs one story on two equal companions, through the new and then the old routes. */
    fun <T> onBoth(story: (RouteFamily) -> T): T {
        val seen = story(RouteFamily.NEW)
        val expected = story(RouteFamily.OLD)
        withClue("new routes against the old routes") { seen shouldBe expected }
        return seen
    }

    /** The post as its host sees it, without the view counter that reading it moves. */
    fun shown(scene: Scene): JsonNode {
        val post = api.ok(api.get(scene.host, "/posts/${scene.post}")) as ObjectNode
        post.remove("views")
        return post
    }

    fun planSeen(scene: Scene): JsonNode? =
        api.get(scene.host, "/parties/${scene.party}/plan").takeIf { it.status == OK }?.json

    fun places(plan: JsonNode?): List<String> = api.texts(plan?.path("markers")?.toList().orEmpty(), "place")

    fun childRows(postId: Long): Map<String, Long> =
        CHILD_TABLES.associateWith { api.count("SELECT COUNT(*) FROM $it WHERE post_id = ?", postId) }

    /** Everything a refused request must leave alone. View rows are out: reading the post adds them. */
    fun snapshot(scene: Scene): List<String> {
        val rows = childRows(scene.postId).filterKeys { !it.startsWith("post_view") }
        return listOf(shown(scene).toString(), planSeen(scene).toString(), rows.toString())
    }

    fun room(scene: Scene): String = api.ok(api.get(scene.host, "/chat/rooms")).path("rooms")
        .single { it.path("partyUuid").asText() == scene.party.toString() }.path("roomUuid").asText()

    fun roomId(scene: Scene): Long = api.count("SELECT room_id FROM chat_room WHERE post_id = ?", scene.postId)

    fun progress(scene: Scene): String = api.items(api.ok(api.get(scene.host, "/users/me/parties")))
        .single { it.path("partyUuid").asText() == scene.party.toString() }.path("progressStatus").asText()

    fun applicationStatus(user: User, scene: Scene): String? =
        api.items(api.ok(api.get(user, "/users/me/applications")))
            .firstOrNull { it.path("partyUuid").asText() == scene.party.toString() }?.path("status")?.asText()

    fun pushes(user: User): List<Push> = api.jdbc.query(
        """SELECT o.type, o.title, o.body, o.data_json, o.dedup_key FROM notification_outbox o
           JOIN user u ON u.id = o.user_id WHERE u.uuid = ? ORDER BY o.id""",
        { rs, _ ->
            Push(
                rs.getString(1), rs.getString(2).orEmpty(), rs.getString(3).orEmpty(),
                mapper.readTree(rs.getString(4)), rs.getString(5).orEmpty(),
            )
        },
        user.uuid.toString(),
    )

    fun pushes(user: User, type: String): List<Push> = pushes(user).filter { it.type == type }

    fun keys(node: JsonNode): Set<String> = node.fieldNames().asSequence().toSet()

    /** Every key at any depth, except inside region and place objects, which name themselves. */
    fun keysIn(node: JsonNode): Set<String> {
        if (node.isArray) return node.flatMap { keysIn(it) }.toSet()
        val own = keys(node)
        return own + own.filterNot { it in PLACE_OBJECTS }.flatMap { keysIn(node.path(it)) }
    }

    /** A new route's answer names the companion by its post only. */
    fun shouldSpeakPost(reply: Reply, scene: Scene) {
        withClue(reply.body) {
            (keysIn(reply.json) intersect OLD_KEYS).shouldBeEmpty()
            reply.body.orEmpty() shouldNotContain scene.party.toString()
        }
    }

    companion object {
        const val TITLE = "제주 한 바퀴"
        const val NOTE = "같이 가요"
        const val APPROVE = "approve"
        const val REJECT = "reject"
        const val WIDE_PLAN_TITLE = "넓은 계획"
        const val FIRST_PLACE = "첫날 0시"
        const val LAST_PLACE = "끝날 자정 전"
        const val POLICY_VIOLATION = 1008
        private const val OK = 200
        private const val LAT = 37.5
        private const val LNG = 127.0
        private val START_OF_DAY: Duration = Duration.ofHours(10)
        private val TRIP_DAYS: Duration = Duration.ofDays(3)
        private val PLACE_OBJECTS = setOf("region", "place", "placeDetail")
        private val OLD_KEYS = setOf("partyUuid", "partyName", "name", "imageState")
        private val CHILD_TABLES = listOf(
            "companion_member", "companion_application", "companion_plan", "chat_room", "comp_preference",
            "post_view_logs", "post_view_counts",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/support/RoomSocket.kt`

Cases: AC14, AC17, AC25, AC29

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi.support

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * One chat connection speaking STOMP over a plain WebSocket, so a test reads every frame and the
 * close status exactly as the app would; the STOMP client hides the close reason.
 */
class RoomSocket private constructor(
    private val session: WebSocketSession,
    private val frames: CopyOnWriteArrayList<String>,
    private val closing: CompletableFuture<CloseStatus>,
) : AutoCloseable {
    private val mapper = ObjectMapper()

    /** Whether the server let this connection into the room. */
    fun isAccepted(): Boolean {
        val first = poll { frames.firstOrNull { it.startsWith(CONNECTED) || it.startsWith("ERROR") } }
        return first?.startsWith(CONNECTED) ?: false
    }

    fun subscribe(destination: String): RoomSocket {
        transmit("SUBSCRIBE\nid:sub-${UUID.randomUUID()}\ndestination:$destination\n\n$NUL")
        Thread.sleep(SETTLE_MILLIS)
        return this
    }

    fun say(room: String, text: String) {
        val body = """{"roomUuid":"$room","message":"$text"}"""
        transmit("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
    }

    /** The first message body matching [wanted], whatever arrived before it. */
    fun awaitBody(wanted: (JsonNode) -> Boolean): JsonNode =
        poll { frames.mapNotNull { bodyOf(it) }.firstOrNull(wanted) } ?: error("no such message in $frames")

    fun awaitClose(): CloseStatus = closing.get(WAIT_SECONDS, TimeUnit.SECONDS)

    override fun close() {
        if (session.isOpen) session.close()
    }

    private fun transmit(frame: String) = session.sendMessage(TextMessage(frame))

    private fun bodyOf(frame: String): JsonNode? {
        if (!frame.startsWith("MESSAGE")) return null
        return runCatching { mapper.readTree(frame.substringAfter("\n\n").trimEnd(NUL)) }.getOrNull()
    }

    private fun <T : Any> poll(read: () -> T?): T? {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS)
        var found = read()
        while (found == null && System.nanoTime() < deadline) {
            Thread.sleep(POLL_MILLIS)
            found = read()
        }
        return found
    }

    companion object {
        private const val NUL = '\u0000'
        private const val CONNECTED = "CONNECTED"
        private const val WAIT_SECONDS = 10L
        private const val POLL_MILLIS = 50L
        private const val SETTLE_MILLIS = 300L

        fun connect(port: Int, room: String, token: String): RoomSocket {
            val frames = CopyOnWriteArrayList<String>()
            val closing = CompletableFuture<CloseStatus>()
            val handler = object : TextWebSocketHandler() {
                override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
                    frames.add(message.payload)
                }

                override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
                    closing.complete(status)
                }
            }
            val session = StandardWebSocketClient().execute(handler, "ws://localhost:$port/ws-chat")
                .get(WAIT_SECONDS, TimeUnit.SECONDS)
            val socket = RoomSocket(session, frames, closing)
            socket.transmit(
                "CONNECT\naccept-version:1.2\nhost:localhost\nroomUuid:$room\nAuthorization:Bearer $token\n\n$NUL",
            )
            return socket
        }
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/OneRequestCreateAcceptanceTest.kt`

Cases: AC1, AC2, AC3

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.FIRST_PLACE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.LAST_PLACE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * POST /posts with a `companion` object makes the whole companion in one request (AC1), refuses what
 * POST /parties refuses and leaves nothing behind (AC2), and replays by Idempotency-Key (AC3).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class OneRequestCreateAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private class Bad(
        val name: String,
        val status: HttpStatus,
        val change: (CompanionScenes) -> Map<String, Any?>,
    )

    init {
        extensions(SpringExtension())

        given("AC1 partyUuid 없이 동행 정보와 글을 담은 POST /posts") {
            then("AC1 공개된 모집글 하나가 라운지 목록과 상세에 보이고 알림은 없다") { listsPost() }
            then("AC1 요청자 혼자 HOST로 가입해 있고 채팅방이 하나다") { hostAndRoom() }
            then("AC1 계획서 사본은 일정 첫날 0시부터 끝날 자정 전까지의 장소만 담는다") { planIsCut() }
            then("AC1 응답 칸이 옛 두 단계 생성의 응답과 같고 옛 키가 남아 있다") { sameResponseShape() }
            then("AC1 계획서 없이도 만들어지고 계획서는 404다") { withoutPlan() }
            then("AC1 정원 최솟값 1로 만들어진다") { accepts("capacity", 1) }
            then("AC1 정원 최댓값 10으로 만들어진다") { accepts("capacity", 10) }
            then("AC1 지금 시작하는 일정으로 만들어진다") { accepts("itinStart", Instant.now().toString()) }
        }
        given("AC2 옛 POST /parties가 거절하는 동행 정보") {
            INVALID.forEach { bad ->
                then("AC2 ${bad.name}: 옛 경로와 같은 ${bad.status.value()} 오류이고 아무 행도 없다") { refused(bad) }
            }
            REQUIRED_FIELDS.forEach { field ->
                then("AC2 companion에 $field 칸이 없으면 400이고 아무 행도 없다") { missingField(field) }
            }
            then("AC2 거절된 요청은 멱등 키도 남기지 않아 같은 키로 고쳐 보내면 만들어진다") { refusalKeepsKeyFree() }
        }
        given("AC2 partyUuid와 companion의 짝") {
            then("AC2 둘 다 없으면 400 INVALID_INPUT_VALUE이고 아무 행도 없다") { neitherSource() }
            then("AC2 둘 다 있으면 400이고 초안은 숨은 채로 남는다") { bothSources() }
        }
        given("AC3 Idempotency-Key를 붙인 한 번 생성") {
            then("AC3 같은 키와 같은 본문을 두 번 보내면 같은 모집글이고 동행은 하나다") { replays() }
            then("AC3 같은 키에 제목이 다르면 409이고 동행은 하나다") { conflicts(title = "다른 제목") }
            then("AC3 같은 키에 companion 안의 정원이 다르면 409이고 동행은 하나다") { conflicts(capacity = 5) }
            then("AC3 키가 없으면 두 번 보낸 만큼 만들어진다") { withoutKey() }
            then("AC3 키 255자는 받고 256자는 400이다") { keyLength() }
        }
    }

    private fun postsOf(host: User): Long = api.count("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id)

    private fun nothingMade(host: User) {
        postsOf(host) shouldBe 0L
        api.count("SELECT COUNT(*) FROM companion_member WHERE user_id = ?", host.id) shouldBe 0L
        api.ok(api.get(host, "/chat/rooms")).path("rooms").toList().shouldBeEmpty()
    }

    private fun listsPost() {
        val host = api.user()
        val reply = scenes.create(host, scenes.companionPart())

        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
        val post = reply.json.path("uuid").asText()
        val lounge = api.items(api.ok(api.get(api.user(), "/posts?size=${LegacyApi.BIG_PAGE}")))
        api.texts(lounge, "uuid") shouldContain post
        val shown = api.ok(api.get(api.user(), "/posts/$post"))
        shown.path("title").asText() shouldBe TITLE
        shown.path("joined").asInt() shouldBe 1
        shown.path("capacity").asInt() shouldBe LegacyApi.CAPACITY
        shown.path("location").asText() shouldBe LegacyApi.LOCATION
        shown.path("postStatus").asText() shouldBe "RECRUITING"
        shown.path("authorUuid").asText() shouldBe host.uuid.toString()
        api.instant(shown, "itinStart") shouldBe api.startOf(LegacyApi.DEFAULT_DAYS_AHEAD)
        postsOf(host) shouldBe 1L
        scenes.pushes(host).shouldBeEmpty()
    }

    private fun hostAndRoom() {
        val scene = scenes.created()

        val members = api.ok(api.get(scene.host, "/parties/${scene.party}/members")).toList()
        api.texts(members, "userUuid") shouldBe listOf(scene.host.uuid.toString())
        api.texts(members, "role") shouldBe listOf("HOST")
        val rooms = api.ok(api.get(scene.host, "/chat/rooms")).path("rooms").toList()
        api.texts(rooms, "partyUuid") shouldBe listOf(scene.party.toString())
    }

    private fun planIsCut() {
        val host = api.user()
        val source = scenes.widePlan(host)

        val scene = scenes.created(host, planUuid = source, isPlanPublic = true)

        val copy = scenes.planSeen(scene) ?: error("the companion has no plan")
        copy.path("uuid").asText() shouldNotBe source.toString()
        scenes.places(copy) shouldBe listOf(FIRST_PLACE, LAST_PLACE)
        copy.path("markers").map { it.path("dayNum").asInt() } shouldBe listOf(1, 3)
        scenes.places(api.ok(api.get(host, "/plans/$source"))).size shouldBe 4
        val seen = api.ok(api.get(api.user(), "/posts/${scene.post}"))
        seen.path("planUuid").asText() shouldBe copy.path("uuid").asText()
        seen.path("isPlanPublic").asBoolean() shouldBe true
    }

    private fun sameResponseShape() {
        val host = api.user()
        val plan = api.personalPlan(host)
        val body = scenes.createBody(scenes.companionPart(plan), isPlanPublic = true)

        val one = api.ok(api.post(host, "/posts", body))
        val two = api.ok(api.publish(host, api.newCompanion(host, planUuid = plan), TITLE, isPlanPublic = true))

        scenes.keys(one) shouldBe scenes.keys(two)
        scenes.keysIn(one) shouldBe scenes.keysIn(two)
        one.path("partyName").asText() shouldBe TITLE
        val party = api.uuidOf(one.path("chatRoom"), "partyUuid")
        api.postRow(party)?.uuid.toString() shouldBe one.path("uuid").asText()
        party.toString() shouldNotBe one.path("uuid").asText()
    }

    private fun withoutPlan() {
        val scene = scenes.created()

        scenes.shown(scene).path("planUuid").isNull shouldBe true
        api.get(scene.host, "/parties/${scene.party}/plan").status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun accepts(field: String, value: Any) {
        val reply = scenes.create(api.user(), scenes.companionPart() + (field to value))
        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
    }

    private fun refused(bad: Bad) {
        val host = api.user()
        val change = bad.change(scenes)

        val old = api.post(host, "/parties", api.partyBody() + change)
        val new = scenes.create(host, scenes.companionPart() + change)

        withClue("old ${old.body}") { old.status shouldBe bad.status.value() }
        withClue("new ${new.body}") { scenes.answer(new) shouldBe scenes.answer(old) }
        nothingMade(host)
    }

    private fun missingField(field: String) {
        val host = api.user()
        val reply = scenes.create(host, scenes.companionPart() - field)
        withClue(reply.body) { reply.status shouldBe HttpStatus.BAD_REQUEST.value() }
        nothingMade(host)
    }

    private fun refusalKeepsKeyFree() {
        val host = api.user()
        val key = UUID.randomUUID().toString()
        val othersPlan = api.personalPlan(api.user())

        api.shouldFail(scenes.create(host, scenes.companionPart(othersPlan), key), HttpStatus.FORBIDDEN)
        api.ok(scenes.create(host, scenes.companionPart(), key))

        postsOf(host) shouldBe 1L
    }

    private fun neitherSource() {
        val host = api.user()
        val body = scenes.createBody(scenes.companionPart())

        listOf(body - "companion", body + ("companion" to null)).forEach {
            api.shouldFail(api.post(host, "/posts", it), HttpStatus.BAD_REQUEST, INVALID_INPUT)
        }
        nothingMade(host)
    }

    private fun bothSources() {
        val draft = scenes.draft()
        val body = scenes.createBody(scenes.companionPart()) + ("partyUuid" to draft.party.toString())

        api.shouldFail(api.post(draft.host, "/posts", body), HttpStatus.BAD_REQUEST, INVALID_INPUT)

        api.postRow(draft.party)?.hidden shouldBe true
        postsOf(draft.host) shouldBe 1L
    }

    private fun replays() {
        val host = api.user()
        val key = UUID.randomUUID().toString()
        val part = scenes.companionPart()

        val first = api.ok(scenes.create(host, part, key)).path("uuid").asText()
        val second = api.ok(scenes.create(host, part, key)).path("uuid").asText()

        second shouldBe first
        postsOf(host) shouldBe 1L
        api.ok(api.get(host, "/chat/rooms")).path("rooms").size() shouldBe 1
    }

    private fun conflicts(title: String = TITLE, capacity: Int = LegacyApi.CAPACITY) {
        val host = api.user()
        val key = UUID.randomUUID().toString()
        val part = scenes.companionPart()
        api.ok(scenes.create(host, part, key))

        val other = scenes.createBody(part + ("capacity" to capacity), title)
        api.shouldFail(api.post(host, "/posts", other, key), HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED")

        postsOf(host) shouldBe 1L
    }

    private fun withoutKey() {
        val host = api.user()
        val uuids = List(2) { api.ok(scenes.create(host, scenes.companionPart())).path("uuid").asText() }
        uuids.toSet().size shouldBe 2
        postsOf(host) shouldBe 2L
    }

    private fun keyLength() {
        val host = api.user()
        val tooLong = scenes.create(host, scenes.companionPart(), "k".repeat(KEY_MAX + 1))
        api.shouldFail(tooLong, HttpStatus.BAD_REQUEST, INVALID_INPUT)
        nothingMade(host)

        api.ok(scenes.create(host, scenes.companionPart(), "k".repeat(KEY_MAX)))
    }

    private companion object {
        const val INVALID_INPUT = "INVALID_INPUT_VALUE"
        const val KEY_MAX = 255
        val REQUIRED_FIELDS = listOf("capacity", "itinStart", "itinFinish", "location")

        fun ago(duration: Duration): String = Instant.now().minus(duration).toString()

        val INVALID = listOf(
            Bad("정원 11", HttpStatus.BAD_REQUEST) { mapOf("capacity" to 11) },
            Bad("정원 0", HttpStatus.BAD_REQUEST) { mapOf("capacity" to 0) },
            Bad("하루 전 시작", HttpStatus.BAD_REQUEST) { mapOf("itinStart" to ago(Duration.ofDays(1))) },
            Bad("10분 전 시작", HttpStatus.BAD_REQUEST) { mapOf("itinStart" to ago(Duration.ofMinutes(10))) },
            Bad("시작보다 앞선 끝", HttpStatus.BAD_REQUEST) { mapOf("itinFinish" to it.api.startOf(1).toString()) },
            Bad("시작과 같은 끝", HttpStatus.BAD_REQUEST) { mapOf("itinFinish" to it.api.startOf(2).toString()) },
            Bad("빈 여행지", HttpStatus.BAD_REQUEST) { mapOf("location" to " ") },
            Bad("남의 계획서", HttpStatus.FORBIDDEN) {
                mapOf("planUuid" to it.api.personalPlan(it.api.user()).toString())
            },
            Bad("없는 계획서", HttpStatus.NOT_FOUND) { mapOf("planUuid" to UUID.randomUUID().toString()) },
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/OldContractAcceptanceTest.kt`

Cases: AC4, AC24

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * What the old app keeps seeing: the two-step creation (AC4), the keys of the old party routes, which
 * stay exactly as they are, and the old keys of the responses both apps share (AC24).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class OldContractAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC4 옛 앱의 POST /parties 다음 partyUuid를 넣은 POST /posts") {
            then("AC4 숨은 모집글이 공개되고 응답의 칸이 지금과 같다") { twoSteps() }
            then("AC4 호스트가 아니면 403이고 모집글은 숨은 채로 남는다") { strangerCannotPublish() }
            then("AC4 한 번에 만든 동행에 다시 붙이면 409 PARTY_POST_ALREADY_EXISTS") { alreadyListed() }
        }
        given("AC24 옛 /parties 경로의 응답") {
            then("AC24 신청과 대기 신청 목록의 키가 그대로다") { joinKeys() }
            then("AC24 멤버 목록과 공지의 키가 그대로다") { memberAndNoticeKeys() }
            then("AC24 내 파티 목록의 키가 그대로다") { myPartyKeys() }
            then("AC24 없는 파티의 멤버 목록과 대기 신청 목록은 403, 계획서는 404다") { unknownParty() }
        }
        given("AC24 옛 앱과 새 앱이 함께 쓰는 응답") {
            then("AC24 모집글 상세와 채팅방 목록에 옛 키가 남아 있다") { sharedPostAndRooms() }
            then("AC24 내 신청, 받은 신청, 보낸 신청에 옛 키가 남아 있다") { sharedApplications() }
        }
    }

    private fun twoSteps() {
        val draft = scenes.draft()
        val room = scenes.room(draft)
        api.get(draft.host, "/posts/${draft.post}").status shouldBe HttpStatus.NOT_FOUND.value()

        val reply = api.publish(draft.host, draft.party, TITLE)

        reply.status shouldBe HttpStatus.OK.value()
        scenes.keys(reply.json) shouldBe CREATE_POST_KEYS
        reply.json.path("uuid").asText() shouldBe draft.post.toString()
        reply.json.path("partyName").asText() shouldBe TITLE
        reply.json.path("joined").asInt() shouldBe 1
        val chatRoom = reply.json.path("chatRoom")
        chatRoom.path("uuid").asText() shouldBe room
        chatRoom.path("partyUuid").asText() shouldBe draft.party.toString()
        api.ok(api.get(api.user(), "/posts/${draft.post}"))
        api.postRow(draft.party)?.hidden shouldBe false
    }

    private fun strangerCannotPublish() {
        val draft = scenes.draft()

        api.shouldFail(api.publish(api.user(), draft.party, TITLE), HttpStatus.FORBIDDEN)

        api.postRow(draft.party)?.hidden shouldBe true
    }

    private fun alreadyListed() {
        val scene = scenes.created()

        val again = api.publish(scene.host, scene.party, "두 번째 글")

        api.shouldFail(again, HttpStatus.CONFLICT, "PARTY_POST_ALREADY_EXISTS")
        scenes.shown(scene).path("title").asText() shouldBe TITLE
    }

    private fun joinKeys() {
        val scene = scenes.listed()

        val joined = scenes.request(OLD, scene, api.user())
        val pending = api.ok(scenes.pending(OLD, scene))

        joined.status shouldBe HttpStatus.CREATED.value()
        scenes.keys(joined.json) shouldBe setOf("partyUuid", "status")
        scenes.keys(pending) shouldBe setOf("partyUuid", "postUuid", "requests")
        scenes.keys(pending.path("requests").single()) shouldBe setOf(
            "userUuid", "nickname", "hasProfileImage", "isWithdrawn", "applicationNote", "appliedAt", "requestedAt",
        )
    }

    private fun memberAndNoticeKeys() {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))

        scenes.keys(api.ok(scenes.members(OLD, scene)).single()) shouldBe setOf(
            "userUuid", "nickname", "hasProfileImage", "isWithdrawn", "role", "appliedAt", "joinedAt",
        )
        val notice = api.ok(api.get(host, "/parties/${scene.party}/plan/notice"))
        scenes.keys(notice) shouldBe setOf("partyUuid", "content")
    }

    private fun myPartyKeys() {
        val scene = scenes.listed()
        val mine = api.items(api.ok(api.get(scene.host, "/users/me/parties"))).single()
        scenes.keys(mine) shouldBe setOf(
            "partyUuid", "roomUuid", "name", "destination", "region", "place", "tourContentId", "itinStart",
            "itinFinish", "joined", "capacity", "progressStatus", "recruitmentStatus", "role", "appliedAt",
            "joinedAt", "createdAt", "lastEditedAt", "planUuid",
        )
    }

    private fun unknownParty() {
        val user = api.user()
        val gone = UUID.randomUUID()

        api.get(user, "/parties/$gone/members").status shouldBe HttpStatus.FORBIDDEN.value()
        api.get(user, "/parties/$gone/join-requests").status shouldBe HttpStatus.FORBIDDEN.value()
        api.get(user, "/parties/$gone/plan").status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun sharedPostAndRooms() {
        val scene = scenes.listed()

        val post = scenes.shown(scene)
        post.path("partyUuid").asText() shouldBe scene.party.toString()
        post.path("partyName").asText() shouldBe TITLE
        val room = api.ok(api.get(scene.host, "/chat/rooms")).path("rooms").single()
        scenes.keys(room) shouldContainAll listOf(
            "roomUuid", "partyUuid", "partyName", "lastMessage", "lastMessageAt", "unreadCount",
        )
        room.path("partyUuid").asText() shouldBe scene.party.toString()
        room.path("partyName").asText() shouldBe TITLE
    }

    private fun sharedApplications() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val shared = listOf("partyUuid", "partyName", "postUuid", "applicationNote", "appliedAt")

        val mine = api.items(api.ok(api.get(applicant, "/users/me/applications"))).single()
        val received = api.ok(api.get(scene.host, "/notification-center/received-applications"))
            .path("applications").single()
        val sent = api.ok(api.get(applicant, "/notification-center/sent-applications"))
            .path("applications").single()

        scenes.keys(mine) shouldContainAll shared + listOf("status", "statusChangedAt")
        scenes.keys(received) shouldContainAll shared + listOf("userUuid", "nickname", "read", "requestedAt")
        scenes.keys(sent) shouldContainAll shared + listOf("status", "statusChangedAt", "read")
    }

    private companion object {
        val CREATE_POST_KEYS = setOf(
            "uuid", "title", "content", "createdAt", "lastEditedAt", "postStatus", "authorUuid", "isInstant",
            "itinStart", "itinFinish", "location", "region", "place", "tourContentId", "capacity", "joined",
            "companionSpec", "partyName", "planUuid", "isPlanPublic", "chatRoom",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionInfoEditAcceptanceTest.kt`

Cases: AC5, AC6

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.FIRST_PLACE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.LAST_PLACE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.WIDE_PLAN_TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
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
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * PUT /posts/{uuid} with a `companion` object has the gates of the old party-info update (AC5); the
 * old app's body still changes post fields only, and a partial object is refused whole (AC6).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionInfoEditAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private class Bad(
        val name: String,
        val status: HttpStatus,
        val errorCode: String? = null,
        val change: (CompanionScenes) -> Map<String, Any?>,
    )

    init {
        extensions(SpringExtension())

        given("AC5 진행 중 동행의 호스트가 보낸 새 본문") {
            then("AC5 정원, 일정, 여행지와 글이 함께 바뀌고 옛 파티 응답에도 보인다") { changesAll() }
            then("AC5 같은 계획서 사본 uuid면 사본이 그대로다") { keepsPlan() }
            then("AC5 내 다른 계획서면 새 사본으로 바뀐다") { switchesPlan() }
            then("AC5 계획서가 없던 동행에 내 계획서를 붙이면 사본이 생긴다") { addsPlan() }
            then("AC5 계획서 uuid가 null이면 사본이 지워진다") { removesPlan { it + ("planUuid" to null) } }
            then("AC5 정원이 현재 인원과 같으면 바뀐다") { capacityAtJoined() }
            then("AC5 이미 시작한 여행도 시작 시각을 바꾸지 않으면 정원이 바뀐다") { startedTrip() }
        }
        given("AC5 옛 파티 정보 수정이 거절하는 값") {
            INVALID.forEach { bad ->
                then("AC5 ${bad.name}: 옛 경로와 같은 ${bad.status.value()} 오류이고 아무것도 안 바뀐다") {
                    refusedLikeOldRoute(bad)
                }
            }
        }
        given("AC5 권한과 완료 상태") {
            then("AC5 멤버와 외부인은 403이고 아무것도 안 바뀐다") { nonHosts() }
            then("AC5 완료된 동행이면 호스트는 409 PARTY_COMPLETED, 멤버는 403이다") { completed() }
        }
        given("AC6 옛 앱 본문과 일부만 든 본문") {
            then("AC6 옛 앱 본문은 글만 바꾸고 동행 정보와 계획서 사본은 그대로다") { oldBody() }
            PARTIAL.forEach { (name, cut) ->
                then("AC6 $name 본문은 400이고 글도 동행도 안 바뀐다") { partial(cut) }
            }
            then("AC6 계획서 uuid 칸을 뺀 새 본문은 사본을 지운다") { removesPlan { it - "planUuid" } }
        }
    }

    private fun edit(scene: Scene, part: Map<String, Any?>, user: User = scene.host): Reply =
        api.put(user, "/posts/${scene.post}", api.editBody() + ("companion" to part))

    private fun planned(): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host))
    }

    private fun copyOf(scene: Scene): String = scenes.planSeen(scene)?.path("uuid")?.asText() ?: error("no plan")

    /** The companion's current values, its plan copy included. */
    private fun current(scene: Scene): Map<String, Any?> = scenes.companionPart() + ("planUuid" to copyOf(scene))

    private fun refused(scene: Scene, part: Map<String, Any?>, user: User = scene.host): Answer {
        val before = scenes.snapshot(scene)
        val reply = edit(scene, part, user)
        withClue("HTTP ${reply.status} ${reply.body}") { scenes.snapshot(scene) shouldBe before }
        return scenes.answer(reply)
    }

    private fun changesAll() {
        val scene = planned()
        val part = mapOf(
            "capacity" to 7, "itinStart" to api.startOf(5).toString(), "itinFinish" to api.startOf(8).toString(),
            "location" to "Busan", "planUuid" to copyOf(scene),
        )

        val reply = edit(scene, part)

        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
        listOf(reply.json, scenes.shown(scene)).forEach { seen ->
            seen.path("capacity").asInt() shouldBe 7
            api.instant(seen, "itinStart") shouldBe api.startOf(5)
            api.instant(seen, "itinFinish") shouldBe api.startOf(8)
            seen.path("location").asText() shouldBe "Busan"
            seen.path("title").asText() shouldBe "수정"
        }
        val old = api.ok(api.get(api.user(Role.ADMIN), "/parties/${scene.party}"))
        old.path("capacity").asInt() shouldBe 7
        old.path("destination").asText() shouldBe "Busan"
    }

    private fun keepsPlan() {
        val scene = planned()
        val before = scenes.planSeen(scene).toString()

        val reply = api.ok(edit(scene, current(scene) + ("capacity" to 5)))

        reply.path("planUuid").asText() shouldBe copyOf(scene)
        scenes.planSeen(scene).toString() shouldBe before
    }

    private fun switchesPlan() {
        val scene = planned()
        val old = copyOf(scene)
        val other = scenes.widePlan(scene.host)

        api.ok(edit(scene, current(scene) + ("planUuid" to other.toString())))

        val plan = scenes.planSeen(scene) ?: error("no plan")
        plan.path("title").asText() shouldBe WIDE_PLAN_TITLE
        scenes.places(plan) shouldBe listOf(FIRST_PLACE, LAST_PLACE)
        plan.path("uuid").asText() shouldNotBe old
        plan.path("uuid").asText() shouldNotBe other.toString()
        scenes.childRows(scene.postId)["companion_plan"] shouldBe 1L
    }

    private fun addsPlan() {
        val scene = scenes.listed()
        val plan = api.personalPlan(scene.host)

        api.ok(edit(scene, scenes.companionPart(plan)))

        copyOf(scene) shouldNotBe plan.toString()
        scenes.shown(scene).path("planUuid").asText() shouldBe copyOf(scene)
    }

    private fun removesPlan(change: (Map<String, Any?>) -> Map<String, Any?>) {
        val scene = planned()

        val reply = api.ok(edit(scene, change(current(scene))))

        reply.path("planUuid").isNull shouldBe true
        scenes.planSeen(scene) shouldBe null
        scenes.childRows(scene.postId)["companion_plan"] shouldBe 0L
    }

    private fun capacityAtJoined() {
        val scene = planned()
        scenes.member(scene)

        api.ok(edit(scene, current(scene) + ("capacity" to 2)))

        scenes.shown(scene).path("capacity").asInt() shouldBe 2
    }

    // Creation refuses a past start, so the row is moved back to stand for a trip that has begun.
    private fun startedTrip() {
        val scene = scenes.listed()
        api.jdbc.update("UPDATE post SET itin_start = DATEADD(DAY, -10, itin_start) WHERE id = ?", scene.postId)
        val start = scenes.shown(scene).path("itinStart").asText()

        api.ok(edit(scene, scenes.companionPart() + mapOf("itinStart" to start, "capacity" to 6)))

        scenes.shown(scene).path("capacity").asInt() shouldBe 6
        api.instant(scenes.shown(scene), "itinStart") shouldBe Instant.parse(start)
    }

    private fun refusedLikeOldRoute(bad: Bad) {
        val scene = planned()
        scenes.member(scene)
        val part = current(scene) + bad.change(scenes)

        val new = refused(scene, part)

        new.status shouldBe bad.status.value()
        if (bad.errorCode != null) new.errorCode shouldBe bad.errorCode
        new shouldBe scenes.answer(api.put(scene.host, "/parties/${scene.party}", part))
    }

    private fun nonHosts() {
        val scene = planned()
        val part = current(scene) + ("capacity" to 5)
        val member = scenes.member(scene)

        listOf(member, api.user()).forEach {
            refused(scene, part, it).status shouldBe HttpStatus.FORBIDDEN.value()
        }
    }

    private fun completed() {
        val scene = planned()
        val member = scenes.member(scene)
        val part = current(scene) + ("capacity" to 5)
        api.complete(scene.host, scene.party)

        refused(scene, part) shouldBe Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED")
        refused(scene, part, member).status shouldBe HttpStatus.FORBIDDEN.value()
    }

    private fun oldBody() {
        val scene = planned()
        val before = scenes.shown(scene)
        val plan = scenes.planSeen(scene).toString()

        api.ok(api.put(scene.host, "/posts/${scene.post}", api.editBody()))

        val after = scenes.shown(scene)
        after.path("title").asText() shouldBe "수정"
        after.path("content").asText() shouldBe "수정 내용"
        COMPANION_FIELDS.forEach { field ->
            withClue(field) { after.path(field).toString() shouldBe before.path(field).toString() }
        }
        scenes.planSeen(scene).toString() shouldBe plan
    }

    private fun partial(cut: (Map<String, Any?>) -> Map<String, Any?>) {
        val scene = planned()
        refused(scene, cut(current(scene))).status shouldBe HttpStatus.BAD_REQUEST.value()
    }

    private companion object {
        const val BELOW_JOINED = "PARTY_CAPACITY_BELOW_JOINED"
        val COMPANION_FIELDS = listOf(
            "capacity", "joined", "itinStart", "itinFinish", "location", "region", "place", "planUuid", "postStatus",
        )
        val PARTIAL: Map<String, (Map<String, Any?>) -> Map<String, Any?>> = mapOf(
            "정원이 빠진" to { it - "capacity" },
            "시작이 빠진" to { it - "itinStart" },
            "끝이 빠진" to { it - "itinFinish" },
            "여행지가 빠진" to { it - "location" },
            "계획서 uuid만 든" to { it.filterKeys { key -> key == "planUuid" } },
            "동행 칸이 빈" to { emptyMap() },
        )

        fun yesterday(): String = Instant.now().minus(Duration.ofDays(1)).toString()

        fun othersPlan(scenes: CompanionScenes): String = scenes.api.personalPlan(scenes.api.user()).toString()

        val INVALID = listOf(
            Bad("바뀐 시작이 과거", HttpStatus.BAD_REQUEST) { mapOf("itinStart" to yesterday()) },
            Bad("인원 2명에 정원 1", HttpStatus.CONFLICT, BELOW_JOINED) { mapOf("capacity" to 1) },
            Bad("정원 0", HttpStatus.BAD_REQUEST) { mapOf("capacity" to 0) },
            Bad("정원 11", HttpStatus.BAD_REQUEST) { mapOf("capacity" to 11) },
            Bad("시작과 같은 끝", HttpStatus.BAD_REQUEST) { mapOf("itinFinish" to it.api.startOf(2).toString()) },
            Bad("빈 여행지", HttpStatus.BAD_REQUEST) { mapOf("location" to " ") },
            Bad("남의 계획서", HttpStatus.FORBIDDEN) { mapOf("planUuid" to othersPlan(it)) },
            Bad("없는 계획서", HttpStatus.NOT_FOUND) { mapOf("planUuid" to UUID.randomUUID().toString()) },
            Bad("다른 동행의 계획서 사본", HttpStatus.NOT_FOUND) {
                val host = it.api.user()
                val other = it.listed(host, planUuid = it.api.personalPlan(host))
                mapOf("planUuid" to it.planSeen(other)?.path("uuid")?.asText())
            },
            Bad("과거 시작이면서 모자란 정원", HttpStatus.BAD_REQUEST) {
                mapOf("itinStart" to yesterday(), "capacity" to 1)
            },
            Bad("모자란 정원이면서 남의 계획서", HttpStatus.CONFLICT, BELOW_JOINED) {
                mapOf("capacity" to 1, "planUuid" to othersPlan(it))
            },
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompletionRouteAcceptanceTest.kt`

Cases: AC7

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/** POST /posts/{uuid}/complete ends a companion as the old route does (AC7). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompletionRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private data class Ending(
        val answers: List<Answer>,
        val postStatus: String,
        val progress: String,
        val applications: List<String?>,
        val closingPushes: List<Int>,
    )

    init {
        extensions(SpringExtension())

        given("AC7 대기 신청 2건이 있는 진행 중 동행") {
            then("AC7 완료와 재시도가 204이고 모집 마감, 신청 거절, 알림 한 번씩이 옛 완료와 같다") { ends() }
            then("AC7 자동 거절 알림의 중복 방지 키가 옛 형식이다") { dedupKeys() }
            then("AC7 호스트가 아니면 403이고 아무것도 안 바뀐다") { nonHosts() }
        }
        given("AC7 대기 신청이 없는 진행 중 동행") {
            then("AC7 완료되고 아무에게도 자동 거절 알림이 없다") { endsWithoutApplicants() }
        }
    }

    private fun story(family: RouteFamily): Ending {
        val scene = scenes.listed()
        scenes.member(scene)
        val applicants = List(2) { scenes.applicant(scene) }

        val answers = List(2) { scenes.answer(scenes.complete(family, scene)) }

        return Ending(
            answers,
            scenes.shown(scene).path("postStatus").asText(),
            scenes.progress(scene),
            applicants.map { scenes.applicationStatus(it, scene) },
            applicants.map { scenes.pushes(it, AUTO_REJECTED).size },
        )
    }

    private fun ends() {
        val noContent = Answer(HttpStatus.NO_CONTENT.value(), null)
        scenes.onBoth(::story) shouldBe Ending(
            answers = listOf(noContent, noContent),
            postStatus = "RECRUITMENT_COMPLETED",
            progress = "COMPLETED",
            applications = listOf("REJECTED", "REJECTED"),
            closingPushes = listOf(1, 1),
        )
    }

    private fun dedupKeys() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        api.ok(scenes.complete(NEW, scene))

        val push = scenes.pushes(applicant, AUTO_REJECTED).single()
        push.dedupKey shouldStartWith "join_rejected:${scene.party}:${applicant.uuid}:"
    }

    private fun nonHosts() {
        val scene = scenes.listed()
        val callers = listOf(scenes.member(scene), scenes.applicant(scene), api.user())
        val before = scenes.snapshot(scene) to scenes.progress(scene)

        callers.map { scenes.complete(NEW, scene, it).status } shouldBe List(3) { HttpStatus.FORBIDDEN.value() }

        (scenes.snapshot(scene) to scenes.progress(scene)) shouldBe before
        scenes.applicationStatus(callers[1], scene) shouldBe "PENDING"
    }

    private fun endsWithoutApplicants() {
        val scene = scenes.listed()
        val member = scenes.member(scene)

        scenes.complete(NEW, scene).status shouldBe HttpStatus.NO_CONTENT.value()

        scenes.progress(scene) shouldBe "COMPLETED"
        listOf(scene.host, member).flatMap { scenes.pushes(it, AUTO_REJECTED) }.shouldBeEmpty()
    }

    private companion object {
        const val AUTO_REJECTED = "PARTY_JOIN_AUTO_REJECTED"
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/JoinRequestRouteAcceptanceTest.kt`

Cases: AC8

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.NOTE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * Applying, cancelling, approving, rejecting and the pending list under /posts/{uuid} answer and notify
 * as the old routes do (AC8). Each story runs on two equal companions, one per route family.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class JoinRequestRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC8 진행 중 동행의 신청") {
            then("AC8 신청과 재전송은 201이고 대기 신청과 호스트 알림은 하나다") {
                statuses(scenes.onBoth(::resend)) shouldBe listOf(CREATED, CREATED)
            }
            then("AC8 신청 응답은 모집글 uuid와 PENDING만 담는다") { joinResponse() }
            then("AC8 모집이 마감된 동행의 신청은 409 PARTY_RECRUITMENT_CLOSED") {
                scenes.onBoth(::closed) shouldBe Answer(CONFLICT, "PARTY_RECRUITMENT_CLOSED")
            }
            then("AC8 취소하면 대기 신청이 없어지고, 다시 취소하면 404, 승인된 신청의 취소는 409다") {
                statuses(scenes.onBoth(::cancelled)) shouldBe listOf(NO_CONTENT, NOT_FOUND, CONFLICT)
            }
        }
        given("AC8 호스트의 결정") {
            then("AC8 승인과 재시도는 204이고 신청자와 기존 멤버가 알림을 한 번씩 받는다") {
                statuses(scenes.onBoth(::approved)) shouldBe listOf(NO_CONTENT, NO_CONTENT)
            }
            then("AC8 거절은 204, 재시도도 204, 24시간 안 재신청은 409이고 거절 알림은 한 번이다") {
                scenes.onBoth(::rejected) shouldBe listOf(DONE, DONE, COOLDOWN)
            }
            then("AC8 거절 23시간 뒤 재신청은 409다") { scenes.onBoth { reapply(it, 23) } shouldBe COOLDOWN }
            then("AC8 거절 25시간 뒤 재신청은 새 신청이고 호스트가 다시 알림을 받는다") {
                scenes.onBoth { reapply(it, 25) } shouldBe Answer(CREATED, null)
            }
            then("AC8 정원이 차면 다른 대기 신청의 승인은 409이고 그 신청은 대기로 남는다") {
                statuses(scenes.onBoth(::full)) shouldBe listOf(NO_CONTENT, CONFLICT)
            }
            then("AC8 호스트가 아니면 승인, 거절, 대기 목록이 403이고 신청한 적 없는 사람의 결정은 404다") {
                statuses(scenes.onBoth(::gates)) shouldBe List(6) { FORBIDDEN } + List(2) { NOT_FOUND }
            }
        }
        given("AC8 완료된 동행") {
            then("AC8 신청, 취소, 승인은 409 PARTY_COMPLETED이고 거절 재시도는 204다") {
                val completed = Answer(CONFLICT, "PARTY_COMPLETED")
                scenes.onBoth(::afterCompletion) shouldBe listOf(completed, completed, completed, completed, DONE)
            }
        }
        given("AC8 새 대기 신청 목록") {
            then("AC8 먼저 신청한 순서이고 값이 옛 목록과 같으며 옛 키가 없다") { pendingList() }
        }
    }

    private fun statuses(answers: List<Answer>): List<Int> = answers.map { it.status }

    private fun waiting(family: RouteFamily, scene: com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene) =
        api.texts(api.ok(scenes.pending(family, scene)).path("requests").toList(), "userUuid")

    private fun resend(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = api.user()

        val answers = List(2) { scenes.answer(scenes.request(family, scene, applicant)) }

        waiting(family, scene) shouldBe listOf(applicant.uuid.toString())
        val push = scenes.pushes(scene.host, JOIN_REQUEST).single()
        push.dedupKey shouldStartWith "join_request:${scene.party}:${applicant.uuid}:"
        return answers
    }

    private fun joinResponse() {
        val scene = scenes.listed()

        val reply = scenes.request(NEW, scene, api.user())

        scenes.keys(reply.json) shouldBe setOf("postUuid", "status")
        reply.json.path("postUuid").asText() shouldBe scene.post.toString()
        reply.json.path("status").asText() shouldBe "PENDING"
        scenes.shouldSpeakPost(reply, scene)
        api.post(api.user(), "/posts/${scene.post}/join-requests").status shouldBe CREATED
    }

    private fun closed(family: RouteFamily): Answer {
        val scene = scenes.listed()
        api.ok(api.patch(scene.host, "/posts/${scene.post}/status", mapOf("status" to "RECRUITMENT_COMPLETED")))
        return scenes.answer(scenes.request(family, scene, api.user()))
    }

    private fun cancelled(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val member = scenes.member(scene)

        val first = scenes.answer(scenes.cancel(family, scene, applicant))
        waiting(family, scene).shouldBeEmpty()

        return listOf(first) + listOf(applicant, member).map { scenes.answer(scenes.cancel(family, scene, it)) }
    }

    private fun approved(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val applicant = scenes.applicant(scene)

        val answers = List(2) { scenes.answer(scenes.decide(family, scene, applicant, APPROVE)) }

        scenes.shown(scene).path("joined").asInt() shouldBe 3
        scenes.applicationStatus(applicant, scene) shouldBe "ACCEPTED"
        val accepted = scenes.pushes(applicant, "PARTY_JOIN_ACCEPTED").single()
        accepted.dedupKey shouldBe "join_accepted:${scene.party}:${applicant.uuid}"
        scenes.pushes(member, "PARTY_MEMBER_JOINED").size shouldBe 1
        return answers
    }

    private fun rejected(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        val answers = List(2) { scenes.answer(scenes.decide(family, scene, applicant, REJECT)) }

        scenes.applicationStatus(applicant, scene) shouldBe "REJECTED"
        val push = scenes.pushes(applicant, "PARTY_JOIN_REJECTED").single()
        push.dedupKey shouldStartWith "join_rejected:${scene.party}:${applicant.uuid}:"
        return answers + scenes.answer(scenes.request(family, scene, applicant))
    }

    // The clock cannot be moved over HTTP, so the rejection is moved back instead.
    private fun reapply(family: RouteFamily, hours: Int): Answer {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.decide(family, scene, applicant, REJECT))
        api.jdbc.update(
            "UPDATE companion_application SET status_changed_at = DATEADD(HOUR, -$hours, status_changed_at) " +
                "WHERE post_id = ?",
            scene.postId,
        )

        val answer = scenes.answer(scenes.request(family, scene, applicant))

        val accepted = answer.status == CREATED
        val keys = scenes.pushes(scene.host, JOIN_REQUEST).map { it.dedupKey }
        keys.distinct().size shouldBe if (accepted) 2 else 1
        scenes.applicationStatus(applicant, scene) shouldBe if (accepted) "PENDING" else "REJECTED"
        return answer
    }

    private fun full(family: RouteFamily): List<Answer> {
        val scene = scenes.listed(capacity = 2)
        val applicants = List(2) { scenes.applicant(scene) }

        val answers = applicants.map { scenes.answer(scenes.decide(family, scene, it, APPROVE)) }

        scenes.shown(scene).path("joined").asInt() shouldBe 2
        scenes.applicationStatus(applicants.last(), scene) shouldBe "PENDING"
        scenes.pushes(applicants.last(), "PARTY_JOIN_ACCEPTED").shouldBeEmpty()
        return answers
    }

    private fun gates(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val applicant = scenes.applicant(scene)
        val byOthers = listOf(member, api.user()).flatMap { caller ->
            listOf(
                scenes.decide(family, scene, applicant, APPROVE, by = caller),
                scenes.decide(family, scene, applicant, REJECT, by = caller),
                scenes.pending(family, scene, by = caller),
            )
        }
        val neverApplied = listOf(APPROVE, REJECT).map { scenes.decide(family, scene, api.user(), it) }

        scenes.applicationStatus(applicant, scene) shouldBe "PENDING"
        return (byOthers + neverApplied).map { scenes.answer(it) }
    }

    private fun afterCompletion(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.complete(scene.host, scene.party)

        return listOf(
            scenes.request(family, scene, api.user()),
            scenes.request(family, scene, applicant),
            scenes.cancel(family, scene, applicant),
            scenes.decide(family, scene, applicant, APPROVE),
            scenes.decide(family, scene, applicant, REJECT),
        ).map { scenes.answer(it) }
    }

    private fun pendingList() {
        val scene = scenes.listed()
        val first = scenes.applicant(scene)
        Thread.sleep(PAUSE_MILLIS)
        val second = scenes.applicant(scene)

        val reply = scenes.pending(NEW, scene)

        scenes.keys(api.ok(reply)) shouldBe setOf("postUuid", "requests")
        reply.json.path("postUuid").asText() shouldBe scene.post.toString()
        val items = reply.json.path("requests").toList()
        api.texts(items, "userUuid") shouldBe listOf(first, second).map { it.uuid.toString() }
        api.texts(items, "applicationNote") shouldBe listOf(NOTE, NOTE)
        items.forEach { scenes.keys(it) shouldBe REQUEST_KEYS }
        val old = api.ok(scenes.pending(OLD, scene)).path("requests").toList()
        REQUEST_KEYS.forEach { key -> api.texts(items, key) shouldBe api.texts(old, key) }
        scenes.shouldSpeakPost(reply, scene)
    }

    private companion object {
        const val JOIN_REQUEST = "PARTY_JOIN_REQUEST"
        const val PAUSE_MILLIS = 20L
        val CREATED = HttpStatus.CREATED.value()
        val NO_CONTENT = HttpStatus.NO_CONTENT.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val NOT_FOUND = HttpStatus.NOT_FOUND.value()
        val CONFLICT = HttpStatus.CONFLICT.value()
        val DONE = Answer(NO_CONTENT, null)
        val COOLDOWN = Answer(CONFLICT, "PARTY_JOIN_REJECTED_COOLDOWN")
        val REQUEST_KEYS = setOf(
            "userUuid", "nickname", "hasProfileImage", "isWithdrawn", "applicationNote", "appliedAt",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/MemberRouteAcceptanceTest.kt`

Cases: AC10

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/** Members, ban and leave under /posts/{uuid} behave as the old routes do (AC10). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class MemberRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC10 새 멤버 목록") {
            then("AC10 옛 목록과 같은 사람, 역할, 순서이고 옛 별칭 키가 없다") { memberList() }
            then("AC10 멤버가 아니면 403이다") { memberListGate() }
        }
        given("AC10 강퇴") {
            then("AC10 멤버의 강퇴는 403, 자기 강퇴는 400, 호스트의 강퇴는 204이고 강퇴된 사람은 못 들어온다") {
                scenes.onBoth(::banStory).map { it.status } shouldBe
                    listOf(FORBIDDEN, BAD_REQUEST, NO_CONTENT, FORBIDDEN, CONFLICT)
            }
        }
        RouteFamily.entries.forEach { family ->
            given("AC10 $family 경로로 나가기") {
                then("AC10 $family 멤버가 나가면 인원이 줄고 호스트는 그대로다") { memberLeaves(family) }
                then("AC10 $family 멤버가 있는 호스트가 나가면 먼저 합류한 멤버가 호스트가 된다") { handOver(family) }
                then("AC10 $family 혼자인 호스트가 나가면 동행이 지워지고 대기 신청자가 알림을 받는다") {
                    loneHostLeaves(family)
                }
                then("AC10 $family 완료된 동행의 호스트가 나가면 위임 없이 나가기만 된다") { leavesCompleted(family) }
            }
        }
        given("AC10 멤버가 아닌 사람의 나가기") {
            then("AC10 외부인은 403, 대기 신청자는 409다") {
                scenes.onBoth(::strangersLeave).map { it.status } shouldBe listOf(FORBIDDEN, CONFLICT)
            }
        }
    }

    private fun roles(family: RouteFamily, scene: Scene, by: User): Map<String, String> =
        api.ok(scenes.members(family, scene, by))
            .associate { it.path("userUuid").asText() to it.path("role").asText() }

    private fun memberList() {
        val scene = scenes.listed()
        val first = scenes.member(scene)
        Thread.sleep(PAUSE_MILLIS)
        val second = scenes.member(scene)

        val reply = scenes.members(NEW, scene, first)

        val items = api.ok(reply).toList()
        api.texts(items, "userUuid").toSet() shouldBe listOf(scene.host, first, second).map { "${it.uuid}" }.toSet()
        items.forEach { scenes.keys(it) shouldBe MEMBER_KEYS }
        val old = api.ok(scenes.members(OLD, scene, first)).toList()
        MEMBER_KEYS.forEach { key -> api.texts(items, key) shouldBe api.texts(old, key) }
        scenes.shouldSpeakPost(reply, scene)
    }

    private fun memberListGate() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        listOf(applicant, api.user()).forEach {
            scenes.answer(scenes.members(NEW, scene, it)) shouldBe scenes.answer(scenes.members(OLD, scene, it))
            scenes.members(NEW, scene, it).status shouldBe FORBIDDEN
        }
    }

    private fun banStory(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val target = scenes.member(scene)
        val other = scenes.member(scene)

        val answers = listOf(
            scenes.ban(family, scene, other, by = target),
            scenes.ban(family, scene, scene.host),
            scenes.ban(family, scene, target),
            scenes.members(family, scene, target),
            scenes.request(family, scene, target),
        )

        scenes.shown(scene).path("joined").asInt() shouldBe 2
        roles(family, scene, other).keys shouldBe setOf("${scene.host.uuid}", "${other.uuid}")
        return answers.map { scenes.answer(it) }
    }

    private fun memberLeaves(family: RouteFamily) {
        val scene = scenes.listed()
        val leaver = scenes.member(scene)
        val stayer = scenes.member(scene)

        scenes.leave(family, scene, leaver).status shouldBe NO_CONTENT

        roles(family, scene, stayer) shouldBe mapOf("${scene.host.uuid}" to HOST, "${stayer.uuid}" to MEMBER)
        scenes.shown(scene).path("joined").asInt() shouldBe 2
        scenes.pushes(stayer, DELEGATED).shouldBeEmpty()
    }

    private fun handOver(family: RouteFamily) {
        val scene = scenes.listed()
        val first = scenes.member(scene)
        Thread.sleep(PAUSE_MILLIS)
        val second = scenes.member(scene)
        val waiting = scenes.applicant(scene)

        scenes.leave(family, scene, scene.host).status shouldBe NO_CONTENT

        roles(family, scene, second) shouldBe mapOf("${first.uuid}" to HOST, "${second.uuid}" to MEMBER)
        scenes.pushes(first, DELEGATED).size shouldBe 1
        scenes.pushes(second, DELEGATED).shouldBeEmpty()
        val requests = api.ok(scenes.pending(family, scene, by = first)).path("requests").toList()
        api.texts(requests, "userUuid") shouldContain waiting.uuid.toString()
        scenes.pending(family, scene, by = scene.host).status shouldBe FORBIDDEN
    }

    private fun loneHostLeaves(family: RouteFamily) {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))
        val applicants = List(2) { scenes.applicant(scene) }

        scenes.leave(family, scene, host).status shouldBe NO_CONTENT

        api.postRow(scene.party) shouldBe null
        scenes.childRows(scene.postId).filterValues { it != 0L } shouldBe emptyMap()
        applicants.map { scenes.pushes(it, "PARTY_DELETED").size } shouldBe listOf(1, 1)
    }

    private fun leavesCompleted(family: RouteFamily) {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        api.complete(scene.host, scene.party)

        scenes.leave(family, scene, scene.host).status shouldBe NO_CONTENT

        roles(family, scene, member) shouldBe mapOf("${member.uuid}" to MEMBER)
        scenes.pushes(member, DELEGATED).shouldBeEmpty()
    }

    private fun strangersLeave(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        return listOf(api.user(), applicant).map { scenes.answer(scenes.leave(family, scene, it)) }
    }

    private companion object {
        const val HOST = "HOST"
        const val MEMBER = "MEMBER"
        const val DELEGATED = "PARTY_HOST_DELEGATED"
        const val PAUSE_MILLIS = 20L
        val NO_CONTENT = HttpStatus.NO_CONTENT.value()
        val BAD_REQUEST = HttpStatus.BAD_REQUEST.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val CONFLICT = HttpStatus.CONFLICT.value()
        val MEMBER_KEYS = setOf("userUuid", "nickname", "hasProfileImage", "isWithdrawn", "role", "appliedAt")
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/PlanRouteAcceptanceTest.kt`

Cases: AC11

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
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

/** The companion's plan, its markers and its notice under /posts/{uuid}/plan (AC11). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class PlanRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC11 계획서가 없는 동행") {
            then("AC11 계획서와 공지의 조회와 쓰기가 옛 경로와 같은 404다") {
                scenes.onBoth(::withoutPlan).map { it.status } shouldBe List(5) { NOT_FOUND }
            }
        }
        given("AC11 계획서와 공지의 조회 권한") {
            then("AC11 계획을 공개하면 비멤버도 계획서를 보지만 공지는 403이다") {
                reads(isPlanPublic = true) shouldBe listOf(OK, OK, OK, FORBIDDEN)
            }
            then("AC11 계획을 공개하지 않으면 비멤버는 계획서와 공지 모두 403이다") {
                reads(isPlanPublic = false) shouldBe listOf(OK, OK, FORBIDDEN, FORBIDDEN)
            }
            then("AC11 계획서 조회 응답이 옛 경로와 같고 옛 키가 없다") { samePlan() }
        }
        given("AC11 호스트의 쓰기") {
            then("AC11 계획서 제목과 여행지를 고치면 옛 경로로도 보인다") { editsPlan() }
            then("AC11 마커를 교체하면 보낸 목록 그대로이고 빈 목록이면 비워진다") { replacesMarkers() }
            then("AC11 공지를 저장하면 멤버가 보고 빈 값이면 비워진다") { writesNotice() }
            then("AC11 멤버와 비멤버의 쓰기는 403이고 아무것도 안 바뀐다") { onlyHostWrites() }
        }
        given("AC11 완료된 동행") {
            then("AC11 호스트의 쓰기는 409 PARTY_COMPLETED, 멤버의 쓰기는 403, 멤버의 조회는 된다") { completed() }
        }
    }

    private fun planned(isPlanPublic: Boolean? = null): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host), isPlanPublic = isPlanPublic)
    }

    private fun markers(vararg places: String): Map<String, Any> = mapOf(
        "markers" to places.mapIndexed { idx, place ->
            scenes.marker(place, api.startOf(2), 1) + ("idx" to idx)
        },
    )

    private fun writes(family: RouteFamily, scene: Scene, user: User): List<Reply> = listOf(
        api.put(user, "${family.of(scene)}/plan", PLAN_BODY),
        api.put(user, "${family.of(scene)}/plan/markers", markers("성산")),
        api.put(user, "${family.of(scene)}/plan/notice", mapOf("content" to NOTICE)),
    )

    private fun views(family: RouteFamily, scene: Scene, user: User): List<Reply> =
        listOf("plan", "plan/notice").map { api.get(user, "${family.of(scene)}/$it") }

    private fun withoutPlan(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        return (views(family, scene, scene.host) + writes(family, scene, scene.host)).map { scenes.answer(it) }
    }

    /** Statuses of member plan, member notice, stranger plan, stranger notice. */
    private fun reads(isPlanPublic: Boolean): List<Int> {
        val scene = planned(isPlanPublic)
        val viewers = listOf(scenes.member(scene), api.user())
        val new = viewers.flatMap { views(NEW, scene, it) }.map { scenes.answer(it) }
        new shouldBe viewers.flatMap { views(OLD, scene, it) }.map { scenes.answer(it) }
        return new.map { it.status }
    }

    private fun samePlan() {
        val scene = planned()
        val (plan, notice) = views(NEW, scene, scenes.member(scene))

        api.ok(plan).toString() shouldBe scenes.planSeen(scene).toString()
        scenes.places(plan.json).size shouldBe 1
        scenes.keys(api.ok(notice)) shouldBe setOf("postUuid", "content")
        notice.json.path("postUuid").asText() shouldBe scene.post.toString()
        notice.json.path("content").isNull shouldBe true
        listOf(plan, notice).forEach { scenes.shouldSpeakPost(it, scene) }
    }

    private fun editsPlan() {
        val scene = planned()

        val reply = api.put(scene.host, "/posts/${scene.post}/plan", PLAN_BODY)

        listOf(api.ok(reply), scenes.planSeen(scene)).forEach {
            it?.path("title")?.asText() shouldBe "새 계획"
            it?.path("destination")?.asText() shouldBe "제주"
        }
        scenes.shouldSpeakPost(reply, scene)
    }

    private fun replacesMarkers() {
        val scene = planned()
        val path = "/posts/${scene.post}/plan/markers"

        val reply = api.put(scene.host, path, markers("성산", "우도"))

        api.texts(api.ok(reply).toList(), "place") shouldBe listOf("성산", "우도")
        scenes.places(scenes.planSeen(scene)) shouldBe listOf("성산", "우도")
        scenes.shouldSpeakPost(reply, scene)
        api.ok(api.put(scene.host, path, markers()))
        scenes.places(scenes.planSeen(scene)) shouldBe emptyList()
    }

    private fun writesNotice() {
        val scene = planned()
        val member = scenes.member(scene)
        val path = "/posts/${scene.post}/plan/notice"

        val saved = api.put(scene.host, path, mapOf("content" to NOTICE))

        scenes.keys(api.ok(saved)) shouldBe setOf("postUuid", "content")
        saved.json.path("postUuid").asText() shouldBe scene.post.toString()
        listOf(NEW, OLD).forEach {
            views(it, scene, member).last().json.path("content").asText() shouldBe NOTICE
        }
        scenes.shouldSpeakPost(saved, scene)
        api.ok(api.put(scene.host, path, mapOf("content" to "  ")))
        api.ok(api.get(member, path)).path("content").isNull shouldBe true
    }

    private fun onlyHostWrites() {
        val scene = planned(isPlanPublic = true)
        val member = scenes.member(scene)
        val before = scenes.snapshot(scene)

        listOf(member, api.user()).forEach { caller ->
            writes(NEW, scene, caller).map { it.status } shouldBe List(3) { FORBIDDEN }
        }

        scenes.snapshot(scene) shouldBe before
        views(NEW, scene, member).last().json.path("content").isNull shouldBe true
    }

    private fun completed() {
        val scene = planned()
        val member = scenes.member(scene)
        api.complete(scene.host, scene.party)
        val before = scenes.snapshot(scene)

        val refused = Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED")
        writes(NEW, scene, scene.host).map { scenes.answer(it) } shouldBe List(3) { refused }
        writes(NEW, scene, member).map { it.status } shouldBe List(3) { FORBIDDEN }

        views(NEW, scene, member).map { it.status } shouldBe listOf(OK, OK)
        scenes.snapshot(scene) shouldBe before
    }

    private companion object {
        const val NOTICE = "집합은 10시"
        val OK = HttpStatus.OK.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val NOT_FOUND = HttpStatus.NOT_FOUND.value()
        val PLAN_BODY = mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionDeleteAcceptanceTest.kt`

Cases: AC12, AC13, AC14

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.POLICY_VIOLATION
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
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
import kotlin.time.Duration.Companion.seconds

/**
 * DELETE /posts/{uuid} deletes the whole companion: refused while another member is in it (AC12), for
 * anyone but the current host, once completed or for an unknown post (AC13), and otherwise complete
 * with its notifications, image cleanup and chat disconnection (AC14).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionDeleteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api
    private val deleted: MutableList<String> = Collections.synchronizedList(mutableListOf())

    init {
        extensions(SpringExtension())

        beforeEach {
            deleted.clear()
            Mockito.doAnswer { invocation ->
                deleted += invocation.getArgument<DeleteObjectRequest>(0).objectName
                DeleteObjectResponse.builder().build()
            }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
        }

        given("AC12 다른 JOINED 멤버가 있는 진행 중 동행") {
            then("AC12 호스트의 삭제는 409 COMPANION_HAS_MEMBERS이고 아무것도 안 지워지고 알림도 없다") { hasMembers() }
        }
        given("AC13 삭제할 수 없는 사람과 상태") {
            then("AC13 멤버, 대기 신청자, 외부인은 403이다") { nonHosts() }
            then("AC13 호스트를 넘기고 나간 사람은 403이다") { formerHost() }
            then("AC13 완료된 동행은 멤버가 있든 없든 호스트에게 409 PARTY_COMPLETED, 멤버에게 403이다") { completed() }
            then("AC13 없는 uuid, 숨은 초안, 옛 파티 uuid는 404다") { unknownPosts() }
        }
        given("AC14 호스트 혼자인 진행 중 동행") {
            then("AC14 대기 신청 0건이면 전부 지워지고 삭제 알림이 없다") { deletesAll(applicantCount = 0) }
            then("AC14 대기 신청 2건이면 전부 지워지고 신청자마다 PARTY_DELETED가 하나다") {
                deletesAll(applicantCount = 2)
            }
            then("AC14 모집글 이미지 둘이 한 번씩 정리된다") { cleansImages() }
            then("AC14 호스트의 채팅 접속이 COMPANION_DELETED로 끊긴다") { closesChat() }
            then("AC14 나가기로 끊길 때의 사유는 지금처럼 MEMBER_LEFT다") { leaveKeepsReason() }
            then("AC14 지운 뒤 새 상세와 옛 조회, 다시 삭제가 404이고 목록과 채팅방에서 빠진다") { goneAfterwards() }
            then("AC14 거절된 신청자는 알림을 받지 않는다") { rejectedApplicant() }
            then("AC14 원본 계획서와 호스트의 다른 동행은 남는다") { keepsOthers() }
        }
        given("AC14 멤버가 나갔거나 강퇴되어 다시 혼자인 호스트") {
            then("AC14 나간 멤버만 있으면 지워진다") { deletesAfter { scene, user -> scenes.leave(OLD, scene, user) } }
            then("AC14 강퇴된 멤버만 있으면 지워진다") { deletesAfter { scene, user -> scenes.ban(OLD, scene, user) } }
        }
    }

    private fun delete(scene: Scene, by: User = scene.host): Reply = api.delete(by, "/posts/${scene.post}")

    private fun planned(): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host))
    }

    private fun connect(scene: Scene, user: User = scene.host): RoomSocket =
        RoomSocket.connect(scenes.port, scenes.room(scene), api.token(user))

    private fun leaveMessage(scene: Scene) {
        val room = scenes.room(scene)
        connect(scene).use { socket ->
            socket.isAccepted() shouldBe true
            socket.subscribe("/sub/chat/room/$room").say(room, "안녕")
            socket.awaitBody { it.path("body").asText() == "안녕" }
        }
    }

    private fun refused(scene: Scene, by: User): Answer {
        val before = scenes.snapshot(scene)
        val reply = delete(scene, by)
        withClue("HTTP ${reply.status} ${reply.body}") { scenes.snapshot(scene) shouldBe before }
        return scenes.answer(reply)
    }

    private fun hasMembers() {
        val scene = planned()
        val everyone = listOf(scene.host, scenes.member(scene), scenes.applicant(scene))
        leaveMessage(scene)
        val roomId = scenes.roomId(scene)
        val pushesBefore = everyone.map { scenes.pushes(it).size }

        refused(scene, scene.host) shouldBe Answer(CONFLICT, "COMPANION_HAS_MEMBERS")

        api.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", roomId) shouldBe 1L
        everyone.map { scenes.pushes(it).size } shouldBe pushesBefore
        deleted.filter { scene.post.toString() in it }.shouldBeEmpty()
    }

    private fun nonHosts() {
        val scene = planned()
        listOf(scenes.member(scene), scenes.applicant(scene), api.user()).forEach {
            refused(scene, it).status shouldBe FORBIDDEN
        }
    }

    private fun formerHost() {
        val scene = scenes.listed()
        val successor = scenes.member(scene)
        api.ok(scenes.leave(OLD, scene, scene.host))

        delete(scene, scene.host).status shouldBe FORBIDDEN

        api.ok(api.get(successor, "/posts/${scene.post}"))
        scenes.childRows(scene.postId)["companion_member"] shouldBe 2L
    }

    private fun completed() {
        val alone = planned()
        val together = planned()
        val member = scenes.member(together)
        listOf(alone, together).forEach { api.complete(it.host, it.party) }

        listOf(alone, together).forEach {
            refused(it, it.host) shouldBe Answer(CONFLICT, "PARTY_COMPLETED")
        }
        refused(together, member).status shouldBe FORBIDDEN
    }

    private fun unknownPosts() {
        val scene = scenes.listed()
        val draft = scenes.draft(scene.host)

        listOf(UUID.randomUUID(), draft.post, scene.party).forEach {
            api.shouldFail(api.delete(scene.host, "/posts/$it"), HttpStatus.NOT_FOUND, "POST_NOT_FOUND")
        }

        api.postRow(draft.party)?.hidden shouldBe true
        scenes.childRows(draft.postId)["companion_member"] shouldBe 1L
        api.ok(api.get(scene.host, "/posts/${scene.post}"))
    }

    private fun deletesAll(applicantCount: Int) {
        val scene = planned()
        val applicants = List(applicantCount) { scenes.applicant(scene) }
        leaveMessage(scene)
        api.ok(api.get(api.user(), "/posts/${scene.post}"))
        val roomId = scenes.roomId(scene)
        val planId = api.count("SELECT id FROM companion_plan WHERE post_id = ?", scene.postId)

        api.ok(delete(scene))

        api.count("SELECT COUNT(*) FROM post WHERE id = ?", scene.postId) shouldBe 0L
        scenes.childRows(scene.postId).filterValues { it != 0L } shouldBe emptyMap()
        api.count("SELECT COUNT(*) FROM companion_plan_marker WHERE companion_plan_id = ?", planId) shouldBe 0L
        api.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", roomId) shouldBe 0L
        api.count("SELECT COUNT(*) FROM chat_participant WHERE room_id = ?", roomId) shouldBe 0L
        applicants.forEach { applicant ->
            val push = scenes.pushes(applicant, DELETED).single()
            push.data.path("partyUuid").asText() shouldBe scene.party.toString()
        }
        val told = "SELECT COUNT(*) FROM notification_outbox WHERE type = 'PARTY_DELETED' AND data_json LIKE ?"
        api.count(told, "%${scene.party}%") shouldBe applicantCount.toLong()
    }

    private suspend fun cleansImages() {
        val scene = scenes.listed()
        val images = listOf("original", "thumbnail").map { "image/post/${scene.post}-$it.jpg" }

        api.ok(delete(scene))

        eventually(EVENT_WAIT) {
            deleted.toList().filter { scene.post.toString() in it } shouldContainExactlyInAnyOrder images
        }
    }

    private fun closesChat() {
        val scene = scenes.listed()
        connect(scene).use { socket ->
            socket.isAccepted() shouldBe true

            api.ok(delete(scene))

            val status = socket.awaitClose()
            status.code shouldBe POLICY_VIOLATION
            status.reason shouldBe "COMPANION_DELETED"
        }
    }

    private fun leaveKeepsReason() {
        val scene = scenes.listed()
        connect(scene).use { socket ->
            socket.isAccepted() shouldBe true
            api.ok(scenes.leave(OLD, scene, scene.host))
            socket.awaitClose().reason shouldBe "MEMBER_LEFT"
        }
    }

    private fun goneAfterwards() {
        val scene = scenes.listed()

        api.ok(delete(scene))

        api.get(scene.host, "/posts/${scene.post}").status shouldBe NOT_FOUND
        api.get(api.user(Role.ADMIN), "/parties/${scene.party}").status shouldBe NOT_FOUND
        delete(scene).status shouldBe NOT_FOUND
        api.total(api.ok(api.get(scene.host, "/users/me/parties"))) shouldBe 0L
        api.total(api.ok(api.get(scene.host, "/users/me/posts"))) shouldBe 0L
        api.ok(api.get(scene.host, "/chat/rooms")).path("rooms").toList().shouldBeEmpty()
    }

    private fun rejectedApplicant() {
        val scene = scenes.listed()
        val rejected = scenes.applicant(scene)
        api.ok(scenes.decide(OLD, scene, rejected, REJECT))

        api.ok(delete(scene))

        scenes.pushes(rejected, DELETED).shouldBeEmpty()
        scenes.childRows(scene.postId)["companion_application"] shouldBe 0L
    }

    private fun keepsOthers() {
        val host = api.user()
        val source = api.personalPlan(host)
        val doomed = scenes.listed(host, planUuid = source)
        val other = scenes.listed(host, planUuid = source)
        val before = scenes.snapshot(other)

        api.ok(delete(doomed))

        scenes.snapshot(other) shouldBe before
        scenes.places(api.ok(api.get(host, "/plans/$source"))).size shouldBe 1
    }

    private fun deletesAfter(removeMember: (Scene, User) -> Reply) {
        val scene = scenes.listed()
        val former = scenes.member(scene)
        api.ok(removeMember(scene, former))

        api.ok(delete(scene))

        api.postRow(scene.party) shouldBe null
        scenes.childRows(scene.postId).filterValues { it != 0L } shouldBe emptyMap()
        scenes.pushes(former, DELETED).shouldBeEmpty()
    }

    private companion object {
        const val DELETED = "PARTY_DELETED"
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val NOT_FOUND = HttpStatus.NOT_FOUND.value()
        val CONFLICT = HttpStatus.CONFLICT.value()
        val EVENT_WAIT = 10.seconds
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompletedWriteRouteAcceptanceTest.kt`

Cases: AC16

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.bind.annotation.RequestMethod
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

/**
 * Every write route under /posts/{postUuid} is either blocked on a completed companion or allowed for
 * a stated reason (AC16). A route in neither list fails here until someone decides which it is.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompletedWriteRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private class Blocked(val byApplicant: Boolean = false, val body: Any? = null)

    private data class Done(val scene: Scene, val member: User, val applicant: User)

    init {
        extensions(SpringExtension())

        given("AC16 모집글에 쓰는 모든 경로") {
            then("AC16 막힘이나 허용(사유) 중 정확히 하나로 분류되어 있다") { everyRouteIsClassified() }
        }
        given("AC16 완료된 동행") {
            BLOCKED.forEach { (route, rule) ->
                then("AC16 막힘: $route 는 원래 부를 수 있는 사람에게 409 PARTY_COMPLETED") { blocked(route, rule) }
            }
            then("AC16 허용: 멤버의 나가기는 204다") {
                val done = completed()
                scenes.leave(NEW, done.scene, done.member).status shouldBe NO_CONTENT
            }
            then("AC16 허용: 호스트의 완료 재시도는 204다") {
                scenes.complete(NEW, completed().scene).status shouldBe NO_CONTENT
            }
            then("AC16 허용: 자동 거절된 신청의 거절 재시도는 204다") {
                val done = completed()
                scenes.decide(NEW, done.scene, done.applicant, "reject").status shouldBe NO_CONTENT
            }
            then("AC16 이미 멤버인 사람의 승인 재시도는 204다") {
                val done = completed()
                scenes.decide(NEW, done.scene, done.member, APPROVE).status shouldBe NO_CONTENT
            }
        }
    }

    private fun completed(): Done {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))
        val member = scenes.member(scene)
        val applicant = scenes.applicant(scene)
        api.complete(host, scene.party)
        return Done(scene, member, applicant)
    }

    private fun postWriteRoutes(): Set<String> {
        val mapping = context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping::class.java)
        return mapping.handlerMethods.keys.flatMap { info ->
            val methods = info.methodsCondition.methods.filter { it != RequestMethod.GET }
            info.patternValues.filter { "{postUuid}" in it }.flatMap { path -> methods.map { "${it.name} $path" } }
        }.toSet()
    }

    private fun everyRouteIsClassified() {
        val routes = postWriteRoutes()
        val classified = BLOCKED.keys + ALLOWED.keys

        (BLOCKED.keys intersect ALLOWED.keys).shouldBeEmpty()
        withClue("unclassified: ${routes - classified}, missing: ${classified - routes}") {
            routes shouldBe classified
        }
    }

    private fun blocked(route: String, rule: Blocked) {
        val done = completed()
        val before = scenes.snapshot(done.scene)

        val reply = call(route, rule, done)

        api.shouldFail(reply, HttpStatus.CONFLICT, "PARTY_COMPLETED")
        scenes.snapshot(done.scene) shouldBe before
    }

    private fun call(route: String, rule: Blocked, done: Done): Reply {
        val (method, template) = route.split(" ", limit = 2)
        val path = template.removePrefix("/api/v1")
            .replace("{postUuid}", done.scene.post.toString())
            .replace("{applicantUuid}", done.applicant.uuid.toString())
            .replace("{targetUserUuid}", done.member.uuid.toString())
        val caller = if (rule.byApplicant) done.applicant else done.scene.host
        return api.call(caller, HttpMethod.valueOf(method), path, rule.body)
    }

    private companion object {
        const val POST = "/api/v1/posts/{postUuid}"
        val NO_CONTENT = HttpStatus.NO_CONTENT.value()
        val EDIT = mapOf("title" to "수정", "content" to "수정 내용", "isInstant" to false)
        val PLAN = mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)

        val BLOCKED = mapOf(
            "PUT $POST" to Blocked(body = EDIT),
            "PATCH $POST/status" to Blocked(body = mapOf("status" to "RECRUITING")),
            "DELETE $POST" to Blocked(),
            "POST $POST/img/par/upload" to Blocked(),
            "DELETE $POST/img" to Blocked(),
            "POST $POST/join-requests" to Blocked(byApplicant = true, body = emptyMap<String, Any>()),
            "DELETE $POST/join-requests/me" to Blocked(byApplicant = true),
            "POST $POST/join-requests/{applicantUuid}/approve" to Blocked(),
            "POST $POST/members/{targetUserUuid}/ban" to Blocked(),
            "PUT $POST/plan" to Blocked(body = PLAN),
            "PUT $POST/plan/markers" to Blocked(body = mapOf("markers" to emptyList<Any>())),
            "PUT $POST/plan/notice" to Blocked(body = mapOf("content" to "공지")),
        )

        val ALLOWED = mapOf(
            "POST $POST/leave" to "members can still leave a finished companion",
            "POST $POST/complete" to "completing again is a retry of a reached state",
            "POST $POST/join-requests/{applicantUuid}/reject" to "completion already rejected it; a retry succeeds",
            "POST $POST/img/original/par/download" to "a read that only issues a download URL",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/ChatRoomPostAcceptanceTest.kt`

Cases: AC17, AC20, AC29

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
import org.springframework.test.context.ActiveProfiles

/**
 * Chat of a companion for the new app: a completed companion's room refuses messages (AC17), rooms name
 * their post next to the old keys (AC20), and so does every room event (AC29).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class ChatRoomPostAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** [act] changes the room through a route family; its target is a member unless [byApplicant]. */
    private class RoomStory(
        val type: String,
        val byApplicant: Boolean = false,
        val act: (CompanionScenes, RouteFamily, Scene, User) -> Reply,
    )

    init {
        extensions(SpringExtension())

        given("AC17 새 경로로 완료한 동행의 채팅방") {
            then("AC17 멤버의 메시지는 오류 큐의 CHATROOM_ACCESS_DENIED이고 저장되지 않는다") { refusesMessages() }
        }
        given("AC20 채팅방 목록과 채팅방 응답") {
            then("AC20 공개된 동행의 방은 모집글 uuid와 옛 키를 함께 준다") { roomNamesPost() }
            then("AC20 숨은 초안의 방은 모집글 uuid가 null이고 공개하면 생긴다") { draftRoom() }
            then("AC20 생성 응답의 채팅방도 모집글 uuid를 준다") { roomInCreateResponse() }
        }
        STORIES.forEach { story ->
            given("AC29 방 이벤트 ${story.type}") {
                RouteFamily.entries.forEach { family ->
                    then("AC29 $family 경로로 일어난 ${story.type}에 postUuid와 partyUuid가 있다") {
                        eventNamesPost(story, family)
                    }
                }
            }
        }
        given("AC29 나머지 방 이벤트") {
            then("AC29 읽음 이벤트에도 postUuid와 partyUuid가 있다") { readEvent() }
            then("AC29 숨은 초안의 방 이벤트는 postUuid가 null이고 partyUuid는 있다") { draftEvent() }
        }
    }

    private fun connect(scene: Scene, user: User): RoomSocket {
        val socket = RoomSocket.connect(scenes.port, scenes.room(scene), api.token(user))
        socket.isAccepted() shouldBe true
        return socket
    }

    private fun watch(scene: Scene, user: User): RoomSocket =
        connect(scene, user).subscribe("/sub/chat/room/${scenes.room(scene)}/events")

    private fun messages(scene: Scene): Long =
        api.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", scenes.roomId(scene))

    private fun roomOf(user: User, scene: Scene): JsonNode = api.ok(api.get(user, "/chat/rooms")).path("rooms")
        .single { it.path("partyUuid").asText() == scene.party.toString() }

    private fun refusesMessages() {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val room = scenes.room(scene)
        connect(scene, member).use { socket ->
            socket.subscribe("/sub/chat/room/$room").subscribe("/user/queue/errors")
            socket.say(room, "완료 전")
            socket.awaitBody { it.path("body").asText() == "완료 전" }
            messages(scene) shouldBe 1L
            api.ok(scenes.complete(NEW, scene))

            socket.say(room, "완료 뒤")

            socket.awaitBody { it.has("errorCode") }.path("errorCode").asText() shouldBe "CHATROOM_ACCESS_DENIED"
            messages(scene) shouldBe 1L
        }
    }

    private fun roomNamesPost() {
        val scene = scenes.listed()
        val member = scenes.member(scene)

        listOf(scene.host, member).map { roomOf(it, scene) }.forEach { room ->
            room.path("postUuid").asText() shouldBe scene.post.toString()
            room.path("partyUuid").asText() shouldBe scene.party.toString()
            room.path("partyName").asText() shouldBe TITLE
        }
    }

    private fun draftRoom() {
        val draft = scenes.draft()

        roomOf(draft.host, draft).path("postUuid").textValue() shouldBe null
        val scene = scenes.publish(draft)

        roomOf(scene.host, scene).path("postUuid").asText() shouldBe scene.post.toString()
    }

    private fun roomInCreateResponse() {
        val host = api.user()
        val drafted = api.createParty(host)
        val party = api.uuidOf(drafted, "uuid")
        val published = api.ok(api.publish(host, party))
        val oneRequest = api.ok(scenes.create(host, scenes.companionPart()))

        drafted.path("chatRoom").path("postUuid").textValue() shouldBe null
        drafted.path("chatRoom").path("partyUuid").asText() shouldBe party.toString()
        listOf(published, oneRequest).forEach {
            it.path("chatRoom").path("postUuid").asText() shouldBe it.path("uuid").asText()
        }
    }

    private fun shouldName(event: JsonNode, scene: Scene) {
        event.path("postUuid").asText() shouldBe scene.post.toString()
        event.path("partyUuid").asText() shouldBe scene.party.toString()
    }

    private fun eventNamesPost(story: RoomStory, family: RouteFamily) {
        val scene = scenes.listed()
        val watcher = scenes.member(scene)
        val target = if (story.byApplicant) scenes.applicant(scene) else scenes.member(scene)
        watch(scene, watcher).use { socket ->
            api.ok(story.act(scenes, family, scene, target))

            shouldName(socket.awaitBody { it.path("type").asText() == story.type }, scene)
        }
    }

    private fun readEvent() {
        val scene = scenes.listed()
        val watcher = scenes.member(scene)
        watch(scene, watcher).use { socket ->
            connect(scene, scene.host).use { it.say(scenes.room(scene), "읽어 주세요") }

            shouldName(socket.awaitBody { it.path("type").asText() == "CHAT_READ_UPDATED" }, scene)
        }
    }

    private fun draftEvent() {
        val draft = scenes.draft()
        val watcher = scenes.member(draft)
        val applicant = scenes.applicant(draft)
        watch(draft, watcher).use { socket ->
            api.ok(scenes.decide(OLD, draft, applicant, APPROVE))

            val event = socket.awaitBody { it.path("type").asText() == "MEMBER_JOINED" }
            event.path("postUuid").textValue() shouldBe null
            event.path("partyUuid").asText() shouldBe draft.party.toString()
        }
    }

    private companion object {
        val STORIES = listOf(
            RoomStory("MEMBER_JOINED", byApplicant = true) { scenes, family, scene, user ->
                scenes.decide(family, scene, user, APPROVE)
            },
            RoomStory("MEMBER_BANNED") { scenes, family, scene, user -> scenes.ban(family, scene, user) },
            RoomStory("MEMBER_LEFT") { scenes, family, scene, user -> scenes.leave(family, scene, user) },
            RoomStory("PARTY_COMPLETED") { scenes, family, scene, _ -> scenes.complete(family, scene) },
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionListAcceptanceTest.kt`

Cases: AC18

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * The new companion lists show the companions of the old party lists in the same order, named by their
 * post, without hidden drafts, and keep the admin gate (AC18).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionListAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** One old list and its new counterpart; {user} stands for the host's uuid. */
    private class ListPair(
        val name: String,
        val oldPath: String,
        val oldKey: String,
        val newPath: String,
        val sorts: List<String>,
        val keys: Set<String>,
    ) {
        val adminOnly: Boolean get() = newPath.startsWith("/admin")
    }

    private data class Shelf(val host: User, val listed: List<Scene>, val draft: Scene)

    init {
        extensions(SpringExtension())

        LISTS.forEach { pair ->
            given("AC18 ${pair.name}") {
                pair.sorts.forEach { sort ->
                    then("AC18 ${pair.name} 정렬 '$sort': 옛 목록과 같은 순서이고 숨은 초안은 없다") { sameOrder(pair, sort) }
                }
                then("AC18 ${pair.name}: 값이 옛 목록과 같고 모집글 uuid와 제목이 있으며 옛 키가 없다") { sameValues(pair) }
            }
        }
        given("AC18 계획서별 목록") {
            then("AC18 계획서 사본의 동행 하나가 나오고, 초안의 사본과 개인 계획서는 0건이다") { byPlan() }
        }
        given("AC18 내 동행 목록의 범위") {
            then("AC18 초안을 뺀 수로 쪽이 나뉘고 전체 수가 맞다") { pages() }
            then("AC18 멤버도 자기 목록에서 보고 나가면 빠지며 신청자와 새 사용자는 0건이다") { membership() }
        }
        given("AC18 관리자 목록의 권한") {
            then("AC18 관리자가 아니면 세 목록 모두 403이다") { adminGate() }
        }
    }

    /** Three listed companions with different days and titles, and a draft created between them. */
    private fun shelf(): Shelf {
        val host = api.user()
        val first = listed(host, daysAhead = 4, title = "다 여행")
        val draft = scenes.draft(host, daysAhead = 3)
        Thread.sleep(PAUSE_MILLIS)
        val rest = listOf(listed(host, daysAhead = 2, title = "가 여행"), listed(host, daysAhead = 6, title = "나 여행"))
        return Shelf(host, listOf(first) + rest, draft)
    }

    private fun listed(host: User, daysAhead: Long, title: String): Scene {
        val plan = api.personalPlan(host, daysAhead)
        val scene = scenes.publish(scenes.draft(host, planUuid = plan, daysAhead = daysAhead), title)
        Thread.sleep(PAUSE_MILLIS)
        return scene
    }

    private fun caller(pair: ListPair, shelf: Shelf): User = if (pair.adminOnly) api.user(Role.ADMIN) else shelf.host

    private fun list(user: User, path: String, shelf: Shelf, sort: String = ""): List<JsonNode> {
        val query = if (sort.isEmpty()) "size=$BIG_PAGE" else "size=$BIG_PAGE&sort=$sort"
        return api.items(api.ok(api.get(user, "${path.replace("{user}", "${shelf.host.uuid}")}?$query")))
    }

    private fun sameOrder(pair: ListPair, sort: String) {
        val shelf = shelf()
        val caller = caller(pair, shelf)
        val postOf = shelf.listed.associate { it.party.toString() to it.post.toString() }

        val old = api.texts(list(caller, pair.oldPath, shelf, sort), pair.oldKey).mapNotNull { postOf[it] }
        val new = api.texts(list(caller, pair.newPath, shelf, sort), "postUuid")

        old.size shouldBe 3
        new.filter { it in postOf.values } shouldBe old
        new shouldNotContain shelf.draft.post.toString()
    }

    private fun sameValues(pair: ListPair) {
        val shelf = shelf()
        val caller = caller(pair, shelf)
        val old = list(caller, pair.oldPath, shelf).associateBy { it.path(pair.oldKey).asText() }
        val new = list(caller, pair.newPath, shelf).associateBy { it.path("postUuid").asText() }

        shelf.listed.forEach { scene ->
            val before = old.getValue(scene.party.toString())
            val item = new.getValue(scene.post.toString())
            scenes.keys(item) shouldBe pair.keys
            item.path("title").asText() shouldBe before.path("name").asText()
            (pair.keys - setOf("postUuid", "title")).forEach { key ->
                withClue(key) { item.path(key).toString() shouldBe before.path(key).toString() }
            }
        }
    }

    private fun total(user: User, path: String): Long = api.total(api.ok(api.get(user, path)))

    private fun byPlan() {
        val admin = api.user(Role.ADMIN)
        val host = api.user()
        val source = api.personalPlan(host)
        val scene = scenes.listed(host, planUuid = source)
        val draft = scenes.draft(host, planUuid = source)
        val copy = scenes.planSeen(scene)?.path("uuid")?.asText()
        val draftCopy = scenes.planSeen(draft)?.path("uuid")?.asText()

        val found = api.items(api.ok(api.get(admin, "/admin/plans/$copy/companions")))

        api.texts(found, "postUuid") shouldBe listOf(scene.post.toString())
        found.single().path("planUuid").asText() shouldBe copy
        scenes.keys(found.single()) shouldBe SUMMARY_KEYS
        total(admin, "/admin/plans/$draftCopy/companions") shouldBe 0L
        total(admin, "/admin/plans/$source/companions") shouldBe 0L
    }

    private fun pages() {
        val shelf = shelf()

        val (first, second) = listOf(0, 1).map {
            api.ok(api.get(shelf.host, "/users/me/companions?size=2&page=$it"))
        }

        listOf(first, second).map { api.total(it) } shouldBe listOf(3L, 3L)
        listOf(first, second).map { api.items(it).size } shouldBe listOf(2, 1)
        val seen = api.texts(api.items(first) + api.items(second), "postUuid")
        seen.toSet() shouldBe shelf.listed.map { it.post.toString() }.toSet()
    }

    private fun membership() {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val mine = "/users/me/companions"

        val item = api.items(api.ok(api.get(member, mine))).single()
        item.path("postUuid").asText() shouldBe scene.post.toString()
        item.path("role").asText() shouldBe "MEMBER"
        total(scenes.applicant(scene), mine) shouldBe 0L
        total(api.user(), mine) shouldBe 0L
        api.ok(scenes.leave(OLD, scene, member))
        total(member, mine) shouldBe 0L
    }

    private fun adminGate() {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))
        val copy = scenes.planSeen(scene)?.path("uuid")?.asText()

        listOf("/admin/companions", "/admin/users/${host.uuid}/companions", "/admin/plans/$copy/companions").forEach {
            withClue(it) { api.get(host, it).status shouldBe HttpStatus.FORBIDDEN.value() }
        }
    }

    private companion object {
        const val PAUSE_MILLIS = 20L
        val SUMMARY_KEYS = setOf(
            "postUuid", "title", "itinStart", "itinFinish", "destination", "region", "place", "tourContentId",
            "joined", "capacity", "progressStatus", "recruitmentStatus", "createdAt", "lastEditedAt", "planUuid",
        )
        val MY_KEYS = SUMMARY_KEYS + setOf("roomUuid", "role", "appliedAt")
        val MEMBERSHIP_SORTS = listOf("", "party.itinStart,asc", "party.name,desc")
        val LISTS = listOf(
            ListPair(
                "내 동행 목록", "/users/me/parties", "partyUuid", "/users/me/companions", MEMBERSHIP_SORTS, MY_KEYS,
            ),
            ListPair(
                "사용자별 동행 목록", "/parties/user/{user}", "uuid", "/admin/users/{user}/companions",
                MEMBERSHIP_SORTS, SUMMARY_KEYS,
            ),
            ListPair(
                "관리자 전체 목록", "/parties", "uuid", "/admin/companions",
                listOf("", "itinStart,asc", "name,desc"), SUMMARY_KEYS,
            ),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/UnknownPostRouteAcceptanceTest.kt`

Cases: AC19

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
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
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Every new route finds the post first (AC19): an unknown uuid, the post uuid of a hidden draft called
 * by its own host, and an old party uuid are all 404 POST_NOT_FOUND, and the draft stays as it was.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class UnknownPostRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** {user} in [path] stands for an applicant of the companion. */
    private class Route(val method: HttpMethod, val path: String, val body: Any? = null)

    init {
        extensions(SpringExtension())

        given("AC19 새 경로에 없는 uuid, 숨은 초안의 uuid, 옛 파티 uuid") {
            ROUTES.forEach { route ->
                then("AC19 ${route.method} ${route.path}: 셋 다 404 POST_NOT_FOUND") { notFound(route) }
            }
            then("AC19 초안의 uuid로 모든 새 경로를 불러도 초안의 멤버, 신청, 계획서가 그대로다") { draftIsUntouched() }
        }
    }

    private fun call(route: Route, caller: User, uuid: UUID, applicant: User): Answer {
        val path = "/posts/$uuid${route.path.replace("{user}", applicant.uuid.toString())}"
        return scenes.answer(api.call(caller, route.method, path, route.body))
    }

    private fun notFound(route: Route) {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))
        val listed = scenes.listed(host, planUuid = api.personalPlan(host))
        val waitingOnDraft = scenes.applicant(draft)
        val waitingOnListed = scenes.applicant(listed)

        val answers = listOf(
            call(route, host, UUID.randomUUID(), waitingOnListed),
            call(route, host, draft.post, waitingOnDraft),
            call(route, host, listed.party, waitingOnListed),
        )

        answers shouldBe List(3) { Answer(HttpStatus.NOT_FOUND.value(), "POST_NOT_FOUND") }
    }

    private fun draftIsUntouched() {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))
        val applicant = scenes.applicant(draft)
        val before = Triple(scenes.childRows(draft.postId), scenes.progress(draft), scenes.planSeen(draft).toString())

        ROUTES.forEach { call(it, host, draft.post, applicant) }

        Triple(scenes.childRows(draft.postId), scenes.progress(draft), scenes.planSeen(draft).toString()) shouldBe before
        scenes.applicationStatus(applicant, draft) shouldBe "PENDING"
        api.texts(api.ok(scenes.members(OLD, draft)).toList(), "userUuid") shouldBe listOf(host.uuid.toString())
        api.postRow(draft.party)?.hidden shouldBe true
    }

    private companion object {
        val ROUTES = listOf(
            Route(HttpMethod.POST, "/join-requests", mapOf("applicationNote" to "같이 가요")),
            Route(HttpMethod.DELETE, "/join-requests/me"),
            Route(HttpMethod.GET, "/join-requests"),
            Route(HttpMethod.POST, "/join-requests/{user}/approve"),
            Route(HttpMethod.POST, "/join-requests/{user}/reject"),
            Route(HttpMethod.GET, "/members"),
            Route(HttpMethod.POST, "/members/{user}/ban"),
            Route(HttpMethod.POST, "/leave"),
            Route(HttpMethod.POST, "/complete"),
            Route(HttpMethod.GET, "/plan"),
            Route(
                HttpMethod.PUT, "/plan",
                mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0),
            ),
            Route(HttpMethod.PUT, "/plan/markers", mapOf("markers" to emptyList<Any>())),
            Route(HttpMethod.GET, "/plan/notice"),
            Route(HttpMethod.PUT, "/plan/notice", mapOf("content" to "공지")),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionPushAcceptanceTest.kt`

Cases: AC21, AC22

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Push
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.template.NotificationTemplateFactory
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.util.Locale

/**
 * Every PARTY_* push carries the post uuid next to the old party uuid (AC21) and speaks of the
 * companion by its post title, never of a party (AC22), whichever route family caused it.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionPushAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var templates: NotificationTemplateFactory

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        PUSH_TITLES.keys.forEach { type ->
            given("AC21 AC22 $type 푸시") {
                RouteFamily.entries.forEach { family ->
                    then("AC21 $family 경로의 $type 데이터에 postUuid와 partyUuid가 함께 있다") {
                        val (scene, receiver) = cause(type, family)
                        shouldNameBoth(scenes.pushes(receiver, type).single(), scene)
                    }
                    then("AC22 $family 경로의 $type 문구가 '동행'을 쓰고 '파티'가 없다") {
                        val (_, receiver) = cause(type, family)
                        shouldSayCompanion(scenes.pushes(receiver, type).single())
                    }
                }
            }
        }
        given("AC21 AC22 DELETE /posts/{uuid}로 지운 동행") {
            then("AC21 AC22 대기 신청자의 PARTY_DELETED도 두 uuid와 새 문구를 갖는다") { deletedByPostRoute() }
        }
        given("AC21 숨은 초안의 푸시") {
            then("AC21 postUuid 칸이 없고 partyUuid는 있다") { draftPush() }
        }
        given("AC22 이름을 모를 때의 문구") {
            then("AC22 모든 PARTY_* 문구에 '파티'가 없고 위임과 삭제는 정해진 기본 문구다") { fallbackWording() }
        }
    }

    /** Makes [type] happen through [family]; answers with the companion and who gets the push. */
    private fun cause(type: String, family: RouteFamily): Pair<Scene, User> {
        val scene = scenes.listed()
        val receiver = when (type) {
            "PARTY_JOIN_REQUEST" -> scene.host
            "PARTY_MEMBER_JOINED", "PARTY_HOST_DELEGATED" -> scenes.member(scene)
            else -> scenes.applicant(scene)
        }
        val reply = when (type) {
            "PARTY_JOIN_REQUEST" -> scenes.request(family, scene, api.user())
            "PARTY_JOIN_ACCEPTED" -> scenes.decide(family, scene, receiver, APPROVE)
            "PARTY_MEMBER_JOINED" -> scenes.decide(family, scene, scenes.applicant(scene), APPROVE)
            "PARTY_JOIN_REJECTED" -> scenes.decide(family, scene, receiver, REJECT)
            "PARTY_JOIN_AUTO_REJECTED" -> scenes.complete(family, scene)
            else -> scenes.leave(family, scene, scene.host)
        }
        api.ok(reply)
        return scene to receiver
    }

    private fun shouldNameBoth(push: Push, scene: Scene) {
        push.data.path("type").asText() shouldBe push.type
        push.data.path("postUuid").asText() shouldBe scene.post.toString()
        push.data.path("partyUuid").asText() shouldBe scene.party.toString()
        push.data.path("partyName").asText() shouldBe TITLE
    }

    private fun shouldSayCompanion(push: Push) {
        push.title shouldBe PUSH_TITLES[push.type]
        push.body shouldContain "동행"
        listOf(push.title, push.body).forEach { it shouldNotContain PARTY_WORD }
        when (push.type) {
            "PARTY_HOST_DELEGATED" -> push.body shouldBe "'$TITLE' 동행의 호스트가 되었어요."
            "PARTY_DELETED" -> push.body shouldBe "'$TITLE' 동행이 삭제되어 신청이 취소되었어요."
            "PARTY_JOIN_AUTO_REJECTED" -> push.body shouldContain TITLE
        }
    }

    private fun deletedByPostRoute() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        api.ok(api.delete(scene.host, "/posts/${scene.post}"))

        val push = scenes.pushes(applicant, "PARTY_DELETED").single()
        shouldNameBoth(push, scene)
        shouldSayCompanion(push)
    }

    private fun draftPush() {
        val draft = scenes.draft()

        api.ok(scenes.request(OLD, draft, api.user()))

        val push = scenes.pushes(draft.host, "PARTY_JOIN_REQUEST").single()
        push.data.has("postUuid") shouldBe false
        push.data.path("partyUuid").asText() shouldBe draft.party.toString()
    }

    private fun fallbackWording() {
        val titles = PUSH_TITLES + ("PARTY_CREATED" to "[새 동행 생성]")
        val bodies = NotificationType.entries.filter { it.name.startsWith("PARTY_") }.associate { type ->
            val template = templates.templateOf(type)
            val payload = NotificationPayload(type)
            template.makeTitle(Locale.KOREAN, payload) shouldBe titles[type.name]
            type.name to template.makeBody(Locale.KOREAN, payload)
        }

        bodies.keys shouldBe titles.keys
        bodies.values.forEach {
            it shouldContain "동행"
            it shouldNotContain PARTY_WORD
        }
        bodies["PARTY_HOST_DELEGATED"] shouldBe "동행의 호스트가 되었어요."
        bodies["PARTY_DELETED"] shouldBe "동행이 삭제되어 신청이 취소되었어요."
    }

    private companion object {
        const val PARTY_WORD = "파티"
        val PUSH_TITLES = mapOf(
            "PARTY_JOIN_REQUEST" to "[동행 참여 요청]",
            "PARTY_JOIN_ACCEPTED" to "[동행 참여 신청 승인]",
            "PARTY_JOIN_REJECTED" to "[동행 참여 신청 거절]",
            "PARTY_JOIN_AUTO_REJECTED" to "[동행 참여 신청 마감]",
            "PARTY_MEMBER_JOINED" to "[새 동행 멤버]",
            "PARTY_HOST_DELEGATED" to "[호스트 위임]",
            "PARTY_DELETED" to "[동행 삭제]",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/ApplicationInboxAcceptanceTest.kt`

Cases: AC23

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
import org.springframework.test.context.ActiveProfiles

/**
 * The notification center and my applications name a companion by its post title and uuid, and keep
 * hiding the applications of members who left or were banned (AC23), also through the new routes.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class ApplicationInboxAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC23 새 경로로 낸 신청") {
            then("AC23 받은 신청, 보낸 신청, 내 신청의 이름은 모집글 제목이고 모집글 uuid가 있다") { namesPost() }
            then("AC23 모집글 제목을 바꾸면 세 목록의 이름도 바뀐다") { followsTitle() }
            then("AC23 거절된 신청은 REJECTED로 남아 보인다") { rejectedStays() }
        }
        given("AC23 승인된 뒤의 숨김 규칙") {
            then("AC23 나가면 보낸 신청과 내 신청에서 빠진다") {
                hiddenAfter { scene, member -> scenes.leave(NEW, scene, member) }
            }
            then("AC23 강퇴되면 보낸 신청과 내 신청에서 빠진다") {
                hiddenAfter { scene, member -> scenes.ban(NEW, scene, member) }
            }
        }
    }

    private fun applied(): Pair<Scene, User> {
        val scene = scenes.listed()
        val applicant = api.user()
        api.ok(scenes.request(NEW, scene, applicant))
        return scene to applicant
    }

    private fun received(host: User): List<JsonNode> =
        api.ok(api.get(host, "/notification-center/received-applications")).path("applications").toList()

    /** The applicant's own views: the sent list of the notification center and my applications. */
    private fun sent(applicant: User): List<JsonNode> =
        api.ok(api.get(applicant, "/notification-center/sent-applications")).path("applications").toList() +
            api.items(api.ok(api.get(applicant, "/users/me/applications")))

    private fun namesPost() {
        val (scene, applicant) = applied()

        val views = received(scene.host) + sent(applicant)

        api.texts(views, "partyName") shouldBe List(3) { TITLE }
        api.texts(views, "postUuid") shouldBe List(3) { scene.post.toString() }
        api.texts(views, "partyUuid") shouldBe List(3) { scene.party.toString() }
    }

    private fun followsTitle() {
        val (scene, applicant) = applied()

        api.ok(api.put(scene.host, "/posts/${scene.post}", api.editBody() + ("title" to "바뀐 제목")))

        api.texts(received(scene.host) + sent(applicant), "partyName") shouldBe List(3) { "바뀐 제목" }
    }

    private fun rejectedStays() {
        val (scene, applicant) = applied()

        api.ok(scenes.decide(NEW, scene, applicant, REJECT))

        api.texts(sent(applicant), "status") shouldBe listOf("REJECTED", "REJECTED")
        received(scene.host).shouldBeEmpty()
    }

    private fun hiddenAfter(remove: (Scene, User) -> Reply) {
        val (scene, member) = applied()
        api.ok(scenes.decide(NEW, scene, member, APPROVE))
        api.texts(sent(member), "status") shouldBe listOf("ACCEPTED", "ACCEPTED")

        api.ok(remove(scene, member))

        sent(member).shouldBeEmpty()
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CurrentHostAcceptanceTest.kt`

Cases: AC25

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.WithdrawnUserPurgeService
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
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant

/**
 * What follows the membership stays as it is (AC25): withdrawal and purge, the post lists of the
 * current host, and chat access for JOINED members only.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CurrentHostAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var purgeService: WithdrawnUserPurgeService

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC25 회원 탈퇴와 정리") {
            then("AC25 한 번에 만든 동행의 혼자인 호스트가 탈퇴하면 동행이 지워지고 대기 신청자가 알림을 받는다") {
                loneHostWithdraws()
            }
            then("AC25 정리하면 거절된 신청과 나간 멤버십이 지워지고 남의 동행은 남는다") { purge() }
        }
        given("AC25 호스트 기준 모집글 목록") {
            then("AC25 호스트가 새 경로로 나가면 모집글이 새 호스트의 목록으로 옮겨 간다") { listsFollowHost() }
            then("AC25 호스트가 나간 완료 동행은 대표자가 null이고 누구의 목록에도 없다") { noHostLeft() }
        }
        given("AC25 채팅 접속") {
            then("AC25 JOINED 멤버만 들어가고 나간 사람, 강퇴된 사람, 신청자, 외부인은 거절된다") { chatAccess() }
        }
    }

    private fun loneHostWithdraws() {
        val host = api.user()
        val scene = scenes.created(host, planUuid = api.personalPlan(host))
        val applicant = scenes.applicant(scene)

        api.ok(api.delete(host, "/users/me"))

        api.postRow(scene.party) shouldBe null
        scenes.childRows(scene.postId).filterValues { it != 0L } shouldBe emptyMap()
        scenes.pushes(applicant, "PARTY_DELETED").size shouldBe 1
    }

    private fun purge() {
        val rejecting = scenes.listed()
        val left = scenes.listed()
        val user = scenes.applicant(rejecting)
        api.ok(scenes.decide(NEW, rejecting, user, REJECT))
        api.join(left.host, left.party, user)
        api.ok(scenes.leave(NEW, left, user))
        api.ok(api.delete(user, "/users/me"))
        activity(user) shouldBe listOf(2L, 1L)

        purgeService.purge(listOf(user.id), Instant.now().plus(PAST_GRACE)) shouldBe 1

        activity(user) shouldBe listOf(0L, 0L)
        listOf(rejecting, left).forEach { api.ok(api.get(it.host, "/posts/${it.post}")) }
    }

    /** Remaining application and membership rows of [user]. */
    private fun activity(user: User): List<Long> = listOf(
        api.count("SELECT COUNT(*) FROM companion_application WHERE applicant_id = ?", user.id),
        api.count("SELECT COUNT(*) FROM companion_member WHERE user_id = ?", user.id),
    )

    /** Post counts of /posts/author, /users/me/posts and the profile's advanced info. */
    private fun postCounts(user: User): List<Long> = listOf(
        api.total(api.ok(api.get(user, "/posts/author/${user.uuid}"))),
        api.total(api.ok(api.get(user, "/users/me/posts"))),
        api.total(api.ok(api.get(user, "/users/${user.uuid}/advanced-info")).path("posts")),
    )

    private fun listsFollowHost() {
        val host = api.profiledUser()
        val successor = api.profiledUser()
        val scene = scenes.listed(host)
        api.join(host, scene.party, successor)
        listOf(host, successor).map { postCounts(it) } shouldBe listOf(listOf(1L, 1L, 1L), listOf(0L, 0L, 0L))

        api.ok(scenes.leave(NEW, scene, host))

        listOf(host, successor).map { postCounts(it) } shouldBe listOf(listOf(0L, 0L, 0L), listOf(1L, 1L, 1L))
        val author = api.ok(api.get(host, "/posts/${scene.post}")).path("authorUuid").asText()
        author shouldBe successor.uuid.toString()
    }

    private fun noHostLeft() {
        val host = api.profiledUser()
        val scene = scenes.listed(host)
        val member = scenes.member(scene)
        api.ok(scenes.complete(NEW, scene))

        api.ok(scenes.leave(NEW, scene, host))

        val post = api.ok(api.get(member, "/posts/${scene.post}"))
        post.path("authorUuid").isNull shouldBe true
        post.path("author").isNull shouldBe true
        postCounts(host) shouldBe listOf(0L, 0L, 0L)
    }

    private fun canEnter(scene: Scene, user: User): Boolean =
        RoomSocket.connect(scenes.port, scenes.room(scene), api.token(user)).use { it.isAccepted() }

    private fun chatAccess() {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val leaver = scenes.member(scene)
        val banned = scenes.member(scene)
        api.ok(scenes.leave(NEW, scene, leaver))
        api.ok(scenes.ban(NEW, scene, banned))
        val outside = listOf(leaver, banned, scenes.applicant(scene), api.user())

        listOf(scene.host, member).map { canEnter(scene, it) } shouldBe listOf(true, true)
        outside.map { canEnter(scene, it) } shouldBe List(4) { false }
    }

    private companion object {
        val PAST_GRACE: Duration = Duration.ofDays(31)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/SharedPostRouteAcceptanceTest.kt`

Cases: AC26, AC27, AC28

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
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

/**
 * Post routes both apps share and this brick leaves alone: who sees the plan in the detail (AC26), the
 * image gates (AC27) and the recruitment status, now also seen by the new lists (AC28).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class SharedPostRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api
    private val touched: MutableList<String> = Collections.synchronizedList(mutableListOf())

    init {
        extensions(SpringExtension())

        beforeEach {
            touched.clear()
            stubStorage()
        }

        given("AC26 모집글 상세의 계획서") {
            then("AC26 공개면 비멤버와 멤버 모두 마커까지 본다") { publicPlan { host, plan -> twoSteps(host, plan, true) } }
            then("AC26 한 번에 만든 공개 동행도 같다") {
                publicPlan { host, plan -> scenes.created(host, planUuid = plan, isPlanPublic = true) }
            }
            then("AC26 비공개면 상세에는 비멤버에게도 멤버에게도 계획서가 없다") { privatePlan() }
        }
        given("AC27 모집글 이미지") {
            then("AC27 진행 중 동행의 호스트는 업로드 주소를 받고 지울 수 있다") { hostImages() }
            then("AC27 호스트가 아니면 업로드 주소와 삭제가 403이고 저장소를 부르지 않는다") { nonHostImages() }
            then("AC27 완료된 동행의 호스트는 409 PARTY_COMPLETED이고 저장소를 부르지 않는다") { completedImages() }
        }
        given("AC28 PATCH /posts/{uuid}/status") {
            then("AC28 진행 중이면 새 동행 목록과 옛 파티 응답의 모집 상태가 함께 바뀌고 되돌아온다") { statusFollows() }
            then("AC28 완료된 동행이면 409 PARTY_COMPLETED이고 마감인 채다") { completedStatus() }
            then("AC28 호스트가 아니면 403이고 모집 중인 채다") { nonHostStatus() }
        }
    }

    private fun stubStorage() {
        Mockito.doAnswer { invocation ->
            val request = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            touched += request.createPreauthenticatedRequestDetails.objectName
            val par = PreauthenticatedRequest.builder().accessUri("/p/upload").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
        Mockito.doAnswer { invocation ->
            touched += invocation.getArgument<DeleteObjectRequest>(0).objectName
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    private fun twoSteps(host: User, plan: java.util.UUID, isPlanPublic: Boolean): Scene =
        scenes.listed(host, planUuid = plan, isPlanPublic = isPlanPublic)

    private fun publicPlan(make: (User, java.util.UUID) -> Scene) {
        val host = api.user()
        val scene = make(host, api.personalPlan(host))

        listOf(api.user(), scenes.member(scene)).forEach { viewer ->
            val plan = api.ok(api.get(viewer, "/posts/${scene.post}")).path("plan")
            plan.path("uuid").asText() shouldBe scenes.planSeen(scene)?.path("uuid")?.asText()
            scenes.places(plan) shouldBe listOf("장소")
        }
    }

    private fun privatePlan() {
        val host = api.user()
        val scene = twoSteps(host, api.personalPlan(host), isPlanPublic = false)

        listOf(api.user(), scenes.member(scene)).forEach { viewer ->
            api.ok(api.get(viewer, "/posts/${scene.post}")).path("plan").isNull shouldBe true
        }
    }

    private fun imageWrites(scene: Scene, user: User): List<Reply> = listOf(
        api.post(user, "/posts/${scene.post}/img/par/upload"),
        api.delete(user, "/posts/${scene.post}/img"),
    )

    private fun touchedFor(scene: Scene): List<String> = touched.toList().filter { scene.post.toString() in it }

    private fun hostImages() {
        val scene = scenes.listed()

        imageWrites(scene, scene.host).forEach { api.ok(it) }

        val images = listOf("original", "thumbnail").map { "image/post/${scene.post}-$it.jpg" }
        touchedFor(scene).toSet() shouldBe images.toSet()
    }

    private fun nonHostImages() {
        val scene = scenes.listed()
        listOf(scenes.member(scene), api.user()).forEach { caller ->
            imageWrites(scene, caller).map { it.status } shouldBe List(2) { HttpStatus.FORBIDDEN.value() }
        }
        touchedFor(scene).shouldBeEmpty()
    }

    private fun completedImages() {
        val scene = scenes.listed()
        api.ok(scenes.complete(NEW, scene))

        imageWrites(scene, scene.host).map { scenes.answer(it) } shouldBe List(2) { COMPLETED }

        touchedFor(scene).shouldBeEmpty()
    }

    private fun setStatus(scene: Scene, status: String, by: User = scene.host): Reply =
        api.patch(by, "/posts/${scene.post}/status", mapOf("status" to status))

    /** The recruitment status in the new lists and in the old party responses. */
    private fun recruitment(scene: Scene): Set<String> {
        val admin = api.user(Role.ADMIN)
        val news = listOf(
            scene.host to "/users/me/companions",
            admin to "/admin/users/${scene.host.uuid}/companions",
            admin to "/admin/companions?size=$BIG_PAGE",
        ).map { (user, path) ->
            api.items(api.ok(api.get(user, path))).single { it.path("postUuid").asText() == scene.post.toString() }
        }
        val olds = listOf(
            api.ok(api.get(admin, "/parties/${scene.party}")),
            api.items(api.ok(api.get(scene.host, "/users/me/parties"))).single(),
        )
        return api.texts(news + olds, "recruitmentStatus").toSet()
    }

    private fun statusFollows() {
        val scene = scenes.listed()
        recruitment(scene) shouldBe setOf("OPEN")

        api.ok(setStatus(scene, CLOSED))
        recruitment(scene) shouldBe setOf("CLOSED")
        scenes.shown(scene).path("postStatus").asText() shouldBe CLOSED

        api.ok(setStatus(scene, RECRUITING))
        recruitment(scene) shouldBe setOf("OPEN")
    }

    private fun completedStatus() {
        val scene = scenes.listed()
        api.ok(scenes.complete(NEW, scene))

        scenes.answer(setStatus(scene, RECRUITING)) shouldBe COMPLETED

        recruitment(scene) shouldBe setOf("CLOSED")
    }

    private fun nonHostStatus() {
        val scene = scenes.listed()
        listOf(scenes.member(scene), api.user()).forEach {
            setStatus(scene, CLOSED, it).status shouldBe HttpStatus.FORBIDDEN.value()
        }
        scenes.shown(scene).path("postStatus").asText() shouldBe RECRUITING
    }

    private companion object {
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val RECRUITING = "RECRUITING"
        val COMPLETED = Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED")
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionRouteRaceAcceptanceDockerTest.kt`

Cases: AC3, AC9, AC15

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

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
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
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
 * Races through the new routes on MySQL (H2 is READ COMMITTED and shows neither): complete against a
 * join request (AC9), delete against an approval (AC15) and the same-key one-request create (AC3).
 * Each pair runs freely, and also queued in both orders behind a held post row so the two really overlap.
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
class CompanionRouteRaceAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var mapper: ObjectMapper

    private data class Reply(val status: Int, val body: String?, val json: JsonNode) {
        val errorCode: String? get() = json.path("errorCode").textValue()
        val success: Boolean get() = status / STATUS_CLASS == SUCCESS_CLASS
        override fun toString(): String = "$status $body"
    }

    private data class Scene(val host: User, val party: String, val post: String, val postId: Long)

    /** How two requests are made to overlap. */
    private enum class Order { FREE, FIRST_QUEUED, SECOND_QUEUED }

    init {
        extensions(SpringExtension())

        given("AC3 같은 멱등 키의 한 번 생성을 MySQL에서 동시에 보내면") {
            then("AC3 둘 다 같은 모집글을 받고 동행은 하나다") { repeat(ROUNDS) { sameKeyCreate() } }
        }
        Order.entries.forEach { order ->
            given("AC9 새 경로의 완료와 신청이 겹치면 ($order)") {
                then("AC9 $order: 완료되고 대기 신청이 남지 않는다") { repeat(ROUNDS) { completeVersusJoin(order) } }
            }
            given("AC15 삭제와 승인이 겹치면 ($order)") {
                then("AC15 $order: 새 경로의 승인과 겹쳐도 하나만 성공한다") {
                    repeat(ROUNDS) { deleteVersusApprove(order) { "/posts/${it.post}" } }
                }
                then("AC15 $order: 옛 경로의 승인과 겹쳐도 하나만 성공한다") {
                    repeat(ROUNDS) { deleteVersusApprove(order) { "/parties/${it.party}" } }
                }
            }
        }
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
        withClue(reply.toString()) { reply.success shouldBe true }
        return reply.json
    }

    private fun info(): Map<String, Any> {
        val start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        return mapOf(
            "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(2, ChronoUnit.DAYS).toString(), "location" to "Seoul",
        )
    }

    private fun scene(): Scene {
        val host = user()
        val party = ok(call(host, HttpMethod.POST, "/parties", info() + ("name" to "초안"))).path("uuid").asText()
        val post = ok(call(host, HttpMethod.POST, "/posts", POST_FIELDS + ("partyUuid" to party))).path("uuid").asText()
        return Scene(host, party, post, long("SELECT id FROM post WHERE legacy_party_uuid = ?", party))
    }

    private fun applicant(scene: Scene): User {
        val user = user()
        ok(join(scene, user))
        return user
    }

    private fun join(scene: Scene, user: User): Reply =
        call(user, HttpMethod.POST, "/posts/${scene.post}/join-requests", mapOf("applicationNote" to "같이 가요"))

    private fun long(sql: String, vararg args: Any): Long = jdbc.queryForObject(sql, Long::class.java, *args) ?: -1L

    private fun <A, B> overlap(order: Order, scene: Scene, first: () -> A, second: () -> B): Pair<A, B> = when (order) {
        Order.FREE -> together(first, second)
        Order.FIRST_QUEUED -> queued(scene.postId, first, second)
        Order.SECOND_QUEUED -> {
            val (b, a) = queued(scene.postId, second, first)
            a to b
        }
    }

    private fun <A, B> together(first: () -> A, second: () -> B): Pair<A, B> {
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

    /** Holds the post row while [first] and then [second] arrive, then lets both go. */
    private fun <A, B> queued(postId: Long, first: () -> A, second: () -> B): Pair<A, B> {
        val pool = Executors.newFixedThreadPool(2)
        val gate = mysql.rootConnection()
        try {
            gate.autoCommit = false
            gate.createStatement().use { it.executeQuery("SELECT id FROM post WHERE id = $postId FOR UPDATE").close() }
            val a = pool.submit<A> { first() }
            awaitLockWaits(1)
            val b = pool.submit<B> { second() }
            awaitLockWaits(2)
            gate.rollback()
            return a.get(WAIT_SECONDS, TimeUnit.SECONDS) to b.get(WAIT_SECONDS, TimeUnit.SECONDS)
        } finally {
            gate.close()
            pool.shutdownNow()
        }
    }

    // Only widens the overlap: the cases judge the outcome, whatever the requests wait on.
    private fun awaitLockWaits(count: Int) {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_MILLIS
        while (mysql.countLockWaits() < count && System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun sameKeyCreate() {
        val host = user()
        val key = UUID.randomUUID().toString()
        val body = POST_FIELDS + ("companion" to info())
        val create = { call(host, HttpMethod.POST, "/posts", body, key) }

        val (a, b) = together(create, create)

        ok(a).path("uuid").asText() shouldBe ok(b).path("uuid").asText()
        long("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id) shouldBe 1L
        long("SELECT COUNT(*) FROM companion_member WHERE user_id = ?", host.id) shouldBe 1L
    }

    private fun completeVersusJoin(order: Order) {
        val scene = scene()
        val applicant = user()

        val (completion, join) = overlap(
            order, scene,
            { call(scene.host, HttpMethod.POST, "/posts/${scene.post}/complete") },
            { join(scene, applicant) },
        )

        withClue("complete $completion / join $join") {
            completion.success shouldBe true
            if (!join.success) {
                join.status shouldBe CONFLICT
                join.errorCode shouldBe "PARTY_COMPLETED"
            }
            long("SELECT COUNT(*) FROM post WHERE id = ? AND progress_status = 'COMPLETED'", scene.postId) shouldBe 1L
            long(APPLICATIONS_SQL, scene.postId, "PENDING") shouldBe 0L
            long(APPLICATIONS_SQL, scene.postId, "REJECTED") shouldBe if (join.success) 1L else 0L
        }
    }

    private fun deleteVersusApprove(order: Order, approvalBase: (Scene) -> String) {
        val scene = scene()
        val applicant = applicant(scene)
        val approval = "${approvalBase(scene)}/join-requests/${applicant.uuid}/approve"

        val (deletion, approve) = overlap(
            order, scene,
            { call(scene.host, HttpMethod.DELETE, "/posts/${scene.post}") },
            { call(scene.host, HttpMethod.POST, approval) },
        )

        withClue("delete $deletion / approve $approve") {
            if (deletion.success) deletedWhole(scene, applicant, approve) else keptWhole(scene, applicant, deletion, approve)
        }
    }

    private fun deletedWhole(scene: Scene, applicant: User, approve: Reply) {
        listOf(FORBIDDEN, NOT_FOUND) shouldContain approve.status
        long("SELECT COUNT(*) FROM post WHERE id = ?", scene.postId) shouldBe 0L
        CHILD_TABLES.forEach { table ->
            withClue(table) { long("SELECT COUNT(*) FROM $table WHERE post_id = ?", scene.postId) shouldBe 0L }
        }
        long(DELETED_PUSH_SQL, applicant.id) shouldBe 1L
    }

    private fun keptWhole(scene: Scene, applicant: User, deletion: Reply, approve: Reply) {
        deletion.status shouldBe CONFLICT
        deletion.errorCode shouldBe "COMPANION_HAS_MEMBERS"
        approve.success shouldBe true
        long("SELECT joined FROM post WHERE id = ?", scene.postId) shouldBe 2L
        long(JOINED_SQL, scene.postId, scene.host.id) shouldBe 1L
        long(JOINED_SQL, scene.postId, applicant.id) shouldBe 1L
        long("SELECT COUNT(*) FROM chat_room WHERE post_id = ?", scene.postId) shouldBe 1L
        long(DELETED_PUSH_SQL, applicant.id) shouldBe 0L
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val ROUNDS = 5
        private const val CAPACITY = 4
        private const val NICKNAME_LENGTH = 10
        private const val WAIT_SECONDS = 60L
        private const val LOCK_WAIT_MILLIS = 5_000L
        private const val POLL_MILLIS = 20L
        private const val STATUS_CLASS = 100
        private const val SUCCESS_CLASS = 2
        private const val FORBIDDEN = 403
        private const val NOT_FOUND = 404
        private const val CONFLICT = 409
        private const val APPLICATIONS_SQL = "SELECT COUNT(*) FROM companion_application WHERE post_id = ? AND status = ?"
        private const val JOINED_SQL =
            "SELECT COUNT(*) FROM companion_member WHERE post_id = ? AND user_id = ? AND member_status = 'JOINED'"
        private const val DELETED_PUSH_SQL =
            "SELECT COUNT(*) FROM notification_outbox WHERE user_id = ? AND type = 'PARTY_DELETED'"
        private val POST_FIELDS = mapOf<String, Any>("title" to "제주 한 바퀴", "content" to "본문", "isInstant" to false)
        private val CHILD_TABLES = listOf(
            "companion_member", "companion_application", "companion_plan", "chat_room", "comp_preference",
            "post_view_logs", "post_view_counts",
        )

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

## Earlier tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/HiddenPostAcceptanceTest.kt`

Contradicts: AC14, goal

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
 * Hidden posts through the old routes: applications of a companion not published yet carry no post uuid
 * (AC12), and recruitment follows the post status (AC15). A post is hidden only before its first
 * publication: deleting one deletes the companion, which the post-based API specs cover.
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

    private val api by lazy { LegacyApi(context) }

    init {
        extensions(SpringExtension())

        given("AC12 숨은 모집글에 달린 신청") {
            then("AC12 대기 목록, 내 신청 목록, 받은 신청, 보낸 신청의 postUuid가 null이고 공개하면 생긴다") {
                applicationsOfHiddenPost()
            }
        }
        given("AC15 모집 상태와 신청은 모집글 상태를 따른다") {
            then("AC15 모집 중은 OPEN이고 신청되며 모집 완료는 CLOSED이고 PARTY_RECRUITMENT_CLOSED") { statusFollowsPost() }
        }
    }

    private fun applicationsOfHiddenPost() {
        val host = api.user()
        val applicant = api.user()
        val party = api.newCompanion(host)
        api.ok(api.requestJoin(applicant, party))

        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { null }

        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { post }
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

    private companion object {
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val APPLICATION_VIEWS = 4
    }
}
```

## Questions

- Q1: Since the companion fields moved into the nested `companion` object, what should `PUT /posts/{postUuid}` do with a body that carries some of them at the top level (for example `capacity` next to `title`, with no `companion`)? Intent AC6 says a body with only some of the fields is 400, but the recorded decision only covers a partial `companion` object, so a flat field could also be ignored as an unknown key while the request succeeds as the old app's body. No test covers this.
