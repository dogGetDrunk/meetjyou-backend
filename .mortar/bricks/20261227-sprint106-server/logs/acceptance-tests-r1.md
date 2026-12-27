## Technique tables

Notes that apply to every table:
- The tests use HTTP routes, the documented source declarations (AC18) and the generated column widths (AC19).
- "Unread" means `read = false` in the sent list. For a row the list hides, it is the `applicant_read` column that REQ-002 names.
- No case needs a property-based testing tool. The one rule over several rows ("only that row changes") is checked by comparing the whole inbox before and after.
- Not repeated here: the comparison of every mapped column with the Flyway schema on MySQL. The spec assigns it to the existing `EntityColumnWidthDockerTest`. These tests pin the declared widths.

### Equivalence partitioning

| Input or state | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Rooms of the caller | none, one, several | - | AC1, AC2, AC3 |
| Post status of a room | `RECRUITING`, `RECRUITMENT_COMPLETED`, `COMPLETED` | - | AC1 |
| Post behind a room | published, hidden draft | - | AC1, AC4 |
| Messages of a room | none, one, several | - | AC5 |
| `postUuid` of the single read | post with the caller's shown application | unknown uuid, party uuid, hidden draft, not a uuid | AC6, AC10, AC11, AC21 |
| Caller | the applicant | another applicant, the host, someone who never applied, someone who cancelled, not logged in | AC9, AC10, AC11, AC20 |
| Shown application | accepted, rejected, pending, rejected by completion | - | AC6, AC8 |
| Hidden application | - | left, banned, became host | AC13 |
| Text length | up to the limit | over the limit | AC15, AC16, AC17 |
| Declaration of a limited field | names the settled constant | no declaration, a number, another constant | AC18 |

### Boundary value analysis

| Field | Maximum | Just outside | Ways in |
|---|---|---|---|
| Personal plan title | 20 | 21 | create, edit |
| Personal plan memo | 500 | 501 | create, edit |
| Companion plan title | 20 | 21 | old and new route |
| Post title | 20 | 21 | one-request create, publishing a draft, edit |
| Post content | 500 | 501 | one-request create, publishing a draft, edit |
| Old party name (stored as the post title) | 20 | 21 | create, rename |
| Application note | 500 | 501 | old and new route |

| Column | Declared width |
|---|---|
| `plan.title`, `companion_plan.title` | 20 |
| `plan.destination`, `companion_plan.destination`, `post.destination`, `post.title` | 50 |
| `marker.place`, `companion_plan_marker.place` | 100 |
| `plan.memo`, `marker.memo`, `post.content`, `companion_application.note` | 500 |

### Decision table: single read

| Logged in | Valid uuid | Post visible | Caller has a shown application | State | Outcome | Cases |
|---|---|---|---|---|---|---|
| no | yes | yes | - | - | 401, nothing changes | AC11 |
| yes | no | - | - | - | 400 | AC11 |
| yes | yes | unknown | - | - | 404 `SENT_APPLICATION_NOT_FOUND` | AC10 |
| yes | yes | hidden | no (draft) | decided | 404, still unread, bulk read clears it | AC21 |
| yes | yes | yes | no (only others applied) | decided | 404, the other stays unread | AC9 |
| yes | yes | yes | no (left, banned, became host) | accepted | 404, still unread | AC13 |
| yes | yes | yes | yes | unread result | 204, only that row becomes read | AC6, AC12, AC20 |
| yes | yes | yes | yes | read result | 204, nothing changes | AC7 |
| yes | yes | yes | yes | pending | 204, nothing changes | AC8 |

### State transitions

| From | Event | To | Must not happen | Cases |
|---|---|---|---|---|
| room `RECRUITING` | close, reopen, complete | the list shows each stored value | a stale or computed value | AC1 |
| pending | single read | pending | a later result that starts as read | AC8 |
| pending | accept or reject | unread result | - | AC8 |
| pending | companion completed | unread rejection | a refusal because the companion is completed | AC6 |
| unread result | single read | read | another row changing | AC6, AC20 |
| read | single read | read | an error or a change | AC7 |
| rejected, applied again, rejected | single read | latest result read, `changedCount` 0 | the older row being the target | AC12 |
| any unread results | bulk read | all read | - | AC14, AC21 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/roomlist/ChatRoomListAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4, AC5

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.roomlist

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant

/**
 * The chat room list gives the app what it needs to split current and past trips: the post's title, its
 * stored status and its period (AC1, AC4), next to the old fields and order (AC2, AC5), for a fixed number
 * of SQL statements (AC3).
 */
// Same context settings as TravelDestinationApiIntegrationTest on purpose: one cached context, and it
// already counts SQL statements.
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=$TRAVEL_DESTINATION_H2_URL", "spring.jpa.properties.hibernate.generate_statistics=true",
    ],
)
@ActiveProfiles("test")
@Import(CountingTourConfig::class)
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class ChatRoomListAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** The added fields of one room; a missing one is null, so it fails as a difference. */
    private data class Trip(val title: String?, val status: String?, val start: Instant?, val finish: Instant?)

    private data class OldFields(
        val roomUuid: String?,
        val partyUuid: String?,
        val postUuid: String?,
        val partyName: String?,
        val lastMessage: String?,
        val unreadCount: Long,
    )

    init {
        extensions(SpringExtension())

        given("AC1 모집 중, 모집 마감, 완료 상태의 채팅방에 참여한 사용자") {
            then("AC1 방마다 그 모집글의 제목, 상태, 여행 시작과 끝이 나온다") { showsEachTrip() }
            then("AC1 상태를 바꾸면 목록의 상태도 저장된 값 그대로 따라간다") { followsStatus() }
            then("AC1 모집글의 제목과 기간을 고치면 목록에도 고친 값이 나온다") { followsEdit() }
        }
        given("AC2 참여한 채팅방이 없는 사용자") {
            then("AC2 200과 빈 목록이다") { emptyList() }
        }
        given("AC3 메시지가 있는 방 1개와 4개") {
            then("AC3 목록 조회의 SQL 문 수가 같다") { fixedStatements() }
        }
        given("AC4 모집글을 아직 쓰지 않은 옛 방식 동행의 채팅방") {
            then("AC4 postUuid는 null이고 제목은 partyName과 같으며 상태와 기간이 나온다") { draftRoom() }
            then("AC4 모집글을 쓰면 제목과 partyName이 모집글 제목이 된다") { publishedDraft() }
        }
        given("AC5 메시지가 있는 방과 없는 방에 참여한 사용자") {
            then("AC5 옛 필드의 이름과 값이 그대로다") { keepsOldFields() }
            then("AC5 마지막 메시지가 늦은 방부터이고 메시지 없는 방이 뒤에 온다") { keepsOrder() }
        }
    }

    private fun listed(title: String, daysAhead: Long): Scene =
        scenes.publish(scenes.draft(daysAhead = daysAhead), title)

    private fun joined(member: User, title: String, daysAhead: Long): Scene {
        val scene = listed(title, daysAhead)
        api.join(scene.host, scene.party, member)
        return scene
    }

    private fun setStatus(scene: Scene, status: String) {
        api.ok(api.patch(scene.host, "/posts/${scene.post}/status", mapOf("status" to status)))
    }

    private fun rooms(user: User): List<JsonNode> = api.ok(api.get(user, "/chat/rooms")).path("rooms").toList()

    private fun roomOf(user: User, scene: Scene): JsonNode =
        rooms(user).single { it.path("partyUuid").asText() == scene.party.toString() }

    private fun instantOf(room: JsonNode, field: String): Instant? = room.path(field).textValue()?.let(Instant::parse)

    private fun tripOf(room: JsonNode): Trip = Trip(
        room.path("title").textValue(), room.path("status").textValue(),
        instantOf(room, "itinStart"), instantOf(room, "itinFinish"),
    )

    private fun trip(title: String, status: String, daysAhead: Long): Trip {
        val start = api.startOf(daysAhead)
        return Trip(title, status, start, start.plus(TRIP_LENGTH))
    }

    private fun oldFieldsOf(room: JsonNode): OldFields = OldFields(
        room.path("roomUuid").textValue(), room.path("partyUuid").textValue(), room.path("postUuid").textValue(),
        room.path("partyName").textValue(), room.path("lastMessage").textValue(), room.path("unreadCount").asLong(-1),
    )

    /** The host sends [texts] one after another, each stored before the next. */
    private fun say(scene: Scene, vararg texts: String) {
        val room = scenes.room(scene)
        RoomSocket.connect(scenes.port, room, api.token(scene.host)).use { socket ->
            socket.isAccepted() shouldBe true
            socket.subscribe("/sub/chat/room/$room")
            texts.forEach { text ->
                socket.say(room, text)
                socket.awaitBody { it.path("body").asText() == text }
            }
        }
    }

    private fun showsEachTrip() {
        val member = api.user()
        val open = joined(member, "모집 중 여행", 2)
        val closed = joined(member, "마감된 여행", 3)
        val done = joined(member, "끝난 여행", 4)
        setStatus(closed, CLOSED)
        api.complete(done.host, done.party)

        val shown = rooms(member).associate { it.path("partyUuid").asText() to tripOf(it) }

        shown shouldBe mapOf(
            open.party.toString() to trip("모집 중 여행", RECRUITING, 2),
            closed.party.toString() to trip("마감된 여행", CLOSED, 3),
            done.party.toString() to trip("끝난 여행", COMPLETED, 4),
        )
        tripOf(roomOf(done.host, done)) shouldBe trip("끝난 여행", COMPLETED, 4)
    }

    private fun followsStatus() {
        val scene = listed("상태 여행", 2)

        val seen = listOf(CLOSED, RECRUITING, COMPLETED).map { status ->
            setStatus(scene, status)
            roomOf(scene.host, scene).path("status").textValue()
        }

        seen shouldBe listOf(CLOSED, RECRUITING, COMPLETED)
    }

    private fun followsEdit() {
        val member = api.user()
        val scene = joined(member, "처음 제목", 2)
        val changes = mapOf("title" to "고친 제목", "companion" to scenes.companionPart(daysAhead = 6))

        api.ok(api.put(scene.host, "/posts/${scene.post}", api.editBody() + changes))

        val room = roomOf(member, scene)
        tripOf(room) shouldBe trip("고친 제목", RECRUITING, 6)
        room.path("partyName").textValue() shouldBe "고친 제목"
    }

    private fun emptyList() {
        val reply = api.get(api.user(), "/chat/rooms")

        reply.status shouldBe HttpStatus.OK.value()
        reply.json.path("rooms").isArray shouldBe true
        reply.json.path("rooms").size() shouldBe 0
    }

    private fun memberOf(count: Int): User {
        val member = api.user()
        repeat(count) { index -> say(joined(member, "여행 $index", 2), "안녕하세요") }
        return member
    }

    // The counter covers the whole context, so a scheduled job can add to one run but not to every run.
    private fun statements(user: User, size: Int): Long {
        val factory = context.getBean(EntityManagerFactory::class.java)
        val statistics = factory.unwrap(SessionFactory::class.java).statistics
        return (1..RUNS).minOf {
            val before = statistics.prepareStatementCount
            val shown = rooms(user)
            val used = statistics.prepareStatementCount - before
            shown.map { it.path("title").textValue() }.toSet() shouldBe List(size) { "여행 $it" }.toSet()
            used
        }
    }

    private fun fixedStatements() {
        val one = memberOf(1)
        val many = memberOf(MANY)

        statements(many, MANY) shouldBe statements(one, 1)
    }

    private fun draftRoom() {
        val draft = scenes.draft(daysAhead = 3)
        val member = scenes.member(draft)

        listOf(draft.host, member).map { roomOf(it, draft) }.forEach { room ->
            room.has("postUuid") shouldBe true
            room.path("postUuid").textValue() shouldBe null
            room.path("partyName").textValue() shouldBe LegacyApi.PARTY_NAME
            tripOf(room) shouldBe trip(LegacyApi.PARTY_NAME, RECRUITING, 3)
        }
    }

    private fun publishedDraft() {
        val scene = scenes.publish(scenes.draft(daysAhead = 3), "새 모집글")

        val room = roomOf(scene.host, scene)

        room.path("postUuid").textValue() shouldBe scene.post.toString()
        room.path("partyName").textValue() shouldBe "새 모집글"
        tripOf(room) shouldBe trip("새 모집글", RECRUITING, 3)
    }

    private fun keepsOldFields() {
        val member = api.user()
        val busy = joined(member, "말 많은 방", 2)
        val quiet = joined(member, "조용한 방", 3)
        say(busy, "하나", "둘")

        val busyRoom = roomOf(member, busy)
        val quietRoom = roomOf(member, quiet)

        listOf(busyRoom, quietRoom).forEach { scenes.keys(it) shouldContainAll OLD_KEYS }
        oldFieldsOf(busyRoom) shouldBe OldFields(
            scenes.room(busy), busy.party.toString(), busy.post.toString(), "말 많은 방", "둘", 2,
        )
        oldFieldsOf(quietRoom) shouldBe OldFields(
            scenes.room(quiet), quiet.party.toString(), quiet.post.toString(), "조용한 방", null, 0,
        )
        (instantOf(busyRoom, "lastMessageAt") != null) shouldBe true
        instantOf(quietRoom, "lastMessageAt") shouldBe null
    }

    private fun keepsOrder() {
        val member = api.user()
        val quiet = listOf(joined(member, "조용한 방 1", 2), joined(member, "조용한 방 2", 3))
        val earlier = joined(member, "먼저 말한 방", 4)
        val later = joined(member, "나중에 말한 방", 5)
        say(earlier, "먼저")
        say(later, "나중")
        // A past trip keeps its place: the server gives the status and leaves the split to the app.
        api.complete(later.host, later.party)

        val order = api.texts(rooms(member), "roomUuid")

        val silent = quiet.map { scenes.room(it) }.sortedDescending()
        order shouldBe listOf(scenes.room(later), scenes.room(earlier)) + silent
    }

    private companion object {
        const val RECRUITING = "RECRUITING"
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val COMPLETED = "COMPLETED"
        const val MANY = 4
        const val RUNS = 3
        val TRIP_LENGTH: Duration = Duration.ofDays(2)
        val OLD_KEYS = listOf(
            "roomUuid", "partyUuid", "postUuid", "partyName", "lastMessage", "lastMessageAt", "unreadCount",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/sentread/SentApplicationReadAcceptanceTest.kt`
Cases: AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC20, AC21

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.sentread

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

/**
 * Reading one sent application by its post (AC6 to AC8, AC12, AC20), what the request must refuse without
 * changing anything (AC9 to AC11, AC13, AC21), and the bulk read next to it (AC14).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class SentApplicationReadAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** The whole sent list as its owner sees it; [read] is by party uuid, which a draft has too. */
    private data class Inbox(val pending: Int, val changed: Int, val total: Long, val read: Map<String, Boolean>)

    init {
        extensions(SpringExtension())
        readingOne()
        refused()
        wholeList()
    }

    private fun readingOne() {
        given("AC6 수락된 신청과 거절된 신청이 안 읽음일 때 1건 읽음") {
            listOf(APPROVE, REJECT).forEach { verdict ->
                then("AC6 $verdict 된 신청의 postUuid로 읽으면 그 건만 읽음이고 changedCount는 1이다") { readsOnly(verdict) }
            }
            then("AC6 완료로 자동 거절된 신청도 204이고 읽음이 된다") { readsAfterCompletion() }
        }
        given("AC7 이미 읽은 신청") {
            then("AC7 다시 읽음을 요청하면 204이고 아무것도 바뀌지 않는다") { readsTwice() }
        }
        given("AC8 아직 결정되지 않은 신청에 읽음 요청") {
            listOf(APPROVE, REJECT).forEach { verdict ->
                then("AC8 204이고 나중에 $verdict 되면 안 읽음으로 나타난다") { readsBeforeDecision(verdict) }
            }
        }
        given("AC12 거절된 뒤 다시 신청해 또 거절된 모집글") {
            then("AC12 최근 신청이 읽음이 되고 changedCount에서 빠진다") { readsLatest() }
        }
        given("AC20 같은 모집글에 두 사람의 결과가 안 읽음") {
            listOf(0, 1).forEach { reader ->
                then("AC20 ${reader + 1}번째 신청자가 읽으면 그 사람의 신청만 읽음이다") { readsOwn(reader) }
            }
        }
    }

    private fun refused() {
        given("AC9 다른 사람만 신청한 모집글") {
            then("AC9 신청하지 않은 사람의 요청은 404이고 신청자의 결과는 안 읽음 그대로다") { othersOnly(byHost = false) }
            then("AC9 호스트의 요청도 404이고 신청자의 결과는 안 읽음 그대로다") { othersOnly(byHost = true) }
        }
        given("AC10 읽을 신청이 없는 모집글") {
            then("AC10 없는 모집글은 404다") { shouldBeMissing(read(api.user(), UUID.randomUUID())) }
            then("AC10 신청한 적 없는 모집글은 404다") { shouldBeMissing(read(api.user(), scenes.listed().post)) }
            then("AC10 신청을 취소한 모집글은 404다") { cancelled() }
            then("AC10 모집글 uuid 대신 옛 파티 uuid를 보내면 404이고 안 읽음 그대로다") { partyUuid() }
        }
        given("AC11 잘못된 요청") {
            listOf("not-a-uuid", "12345").forEach { value ->
                then("AC11 postUuid 자리의 $value 는 400이다") {
                    read(api.user(), value).status shouldBe HttpStatus.BAD_REQUEST.value()
                }
            }
            then("AC11 로그인하지 않으면 401이고 안 읽음 그대로다") { anonymous() }
        }
        given("AC13 수락된 뒤 보낸 신청 목록에서 사라진 신청") {
            then("AC13 나간 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, member -> scenes.leave(NEW, scene, member) }
            }
            then("AC13 강퇴된 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, member -> scenes.ban(NEW, scene, member) }
            }
            then("AC13 호스트를 넘겨받은 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, _ -> scenes.leave(NEW, scene, scene.host) }
            }
        }
    }

    private fun wholeList() {
        given("AC14 기존 전체 읽음") {
            then("AC14 수락과 거절 결과가 모두 읽음이 된다") { readsAll(afterOne = false) }
            then("AC14 1건을 읽은 뒤에도 나머지까지 모두 읽음이 된다") { readsAll(afterOne = true) }
        }
        given("AC21 모집글을 아직 쓰지 않은 옛 방식 동행에 보낸 신청") {
            then("AC21 숨은 모집글 uuid로는 404이고 전체 읽음으로 읽음이 된다") { draftApplication() }
            then("AC21 모집글을 쓴 뒤에는 그 postUuid로 읽을 수 있다") { publishedLater() }
        }
    }

    private fun read(user: User, post: Any): Reply = api.post(user, "$SENT/$post/read")

    private fun readAll(user: User): Reply = api.post(user, "$SENT/read")

    private fun shouldBeDone(reply: Reply) {
        withClue("HTTP ${reply.status} ${reply.body}") {
            reply.status shouldBe HttpStatus.NO_CONTENT.value()
            reply.body.isNullOrEmpty() shouldBe true
        }
    }

    private fun shouldBeMissing(reply: Reply) = api.shouldFail(reply, HttpStatus.NOT_FOUND, NOT_FOUND_CODE)

    private fun sent(user: User): JsonNode = api.ok(api.get(user, SENT))

    private fun inbox(user: User): Inbox {
        val list = sent(user)
        val read = list.path("applications").associate { it.path("partyUuid").asText() to it.path("read").asBoolean() }
        return Inbox(
            list.path("pendingCount").asInt(), list.path("changedCount").asInt(), list.path("totalCount").asLong(), read,
        )
    }

    private fun isRead(user: User, scene: Scene): Boolean? = inbox(user).read[scene.party.toString()]

    private fun decided(user: User, verdict: String, scene: Scene = scenes.listed()): Scene {
        api.ok(scenes.request(NEW, scene, user))
        api.ok(scenes.decide(NEW, scene, user, verdict))
        return scene
    }

    /** Unread results of a post, also those the sent list no longer shows. */
    private fun unreadRows(scene: Scene): Long = api.count(
        "SELECT COUNT(*) FROM companion_application WHERE post_id = ? AND applicant_read = FALSE", scene.postId,
    )

    private fun readsOnly(verdict: String) {
        val user = api.user()
        val results = mapOf(APPROVE to decided(user, APPROVE), REJECT to decided(user, REJECT))
        val target = results.getValue(verdict)
        api.ok(scenes.request(NEW, scenes.listed(), user))
        val before = inbox(user)
        before.changed shouldBe 2
        results.values.map { before.read[it.party.toString()] } shouldBe listOf(false, false)

        shouldBeDone(read(user, target.post))

        inbox(user) shouldBe before.copy(changed = 1, read = before.read + (target.party.toString() to true))
    }

    private fun readsAfterCompletion() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.complete(NEW, scene))
        inbox(applicant).changed shouldBe 1

        shouldBeDone(read(applicant, scene.post))

        isRead(applicant, scene) shouldBe true
        inbox(applicant).changed shouldBe 0
    }

    private fun readsTwice() {
        val user = api.user()
        val scene = decided(user, REJECT)
        decided(user, APPROVE)
        shouldBeDone(read(user, scene.post))
        val before = sent(user)
        isRead(user, scene) shouldBe true

        shouldBeDone(read(user, scene.post))

        sent(user) shouldBe before
    }

    private fun readsBeforeDecision(verdict: String) {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val before = sent(applicant)

        shouldBeDone(read(applicant, scene.post))

        sent(applicant) shouldBe before
        api.ok(scenes.decide(NEW, scene, applicant, verdict))
        isRead(applicant, scene) shouldBe false
        inbox(applicant).changed shouldBe 1
    }

    // The clock cannot be moved over HTTP, so the rejection is moved back past the 24 hour wait instead.
    private fun readsLatest() {
        val user = api.user()
        val scene = decided(user, REJECT)
        api.jdbc.update(
            "UPDATE companion_application SET status_changed_at = DATEADD(HOUR, -25, status_changed_at) WHERE post_id = ?",
            scene.postId,
        )
        decided(user, REJECT, scene)
        inbox(user).total shouldBe 1L
        isRead(user, scene) shouldBe false

        shouldBeDone(read(user, scene.post))

        isRead(user, scene) shouldBe true
        inbox(user).changed shouldBe 0
    }

    private fun readsOwn(reader: Int) {
        val scene = scenes.listed()
        val applicants = List(2) { api.user() }
        applicants.forEach { decided(it, REJECT, scene) }
        val other = applicants[1 - reader]
        val before = inbox(other)

        shouldBeDone(read(applicants[reader], scene.post))

        isRead(applicants[reader], scene) shouldBe true
        inbox(other) shouldBe before
        isRead(other, scene) shouldBe false
    }

    private fun othersOnly(byHost: Boolean) {
        val applicant = api.user()
        val scene = decided(applicant, REJECT)

        shouldBeMissing(read(if (byHost) scene.host else api.user(), scene.post))

        isRead(applicant, scene) shouldBe false
        inbox(applicant).changed shouldBe 1
    }

    private fun cancelled() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.cancel(NEW, scene, applicant))

        shouldBeMissing(read(applicant, scene.post))
    }

    private fun partyUuid() {
        val user = api.user()
        val scene = decided(user, REJECT)

        shouldBeMissing(read(user, scene.party))

        isRead(user, scene) shouldBe false
    }

    private fun anonymous() {
        val user = api.user()
        val scene = decided(user, REJECT)
        val uri = URI.create("http://localhost:${scenes.port}/api/v1$SENT/${scene.post}/read")
        val request = HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.noBody()).build()

        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())

        response.statusCode() shouldBe HttpStatus.UNAUTHORIZED.value()
        isRead(user, scene) shouldBe false
    }

    private fun hiddenAfter(change: (Scene, User) -> Reply) {
        val member = api.user()
        val scene = decided(member, APPROVE)
        api.ok(change(scene, member))
        isRead(member, scene) shouldBe null

        shouldBeMissing(read(member, scene.post))

        unreadRows(scene) shouldBe 1L
    }

    private fun readsAll(afterOne: Boolean) {
        val user = api.user()
        val results = listOf(decided(user, APPROVE), decided(user, REJECT), decided(user, REJECT))
        if (afterOne) shouldBeDone(read(user, results.first().post))

        shouldBeDone(readAll(user))

        val after = inbox(user)
        after.changed shouldBe 0
        after.read shouldBe results.associate { it.party.toString() to true }
    }

    private fun rejectedOnDraft(user: User): Scene {
        val draft = scenes.draft()
        api.ok(scenes.request(OLD, draft, user))
        api.ok(scenes.decide(OLD, draft, user, REJECT))
        return draft
    }

    private fun draftApplication() {
        val user = api.user()
        val draft = rejectedOnDraft(user)

        shouldBeMissing(read(user, draft.post))

        isRead(user, draft) shouldBe false
        shouldBeDone(readAll(user))
        isRead(user, draft) shouldBe true
        inbox(user).changed shouldBe 0
    }

    private fun publishedLater() {
        val user = api.user()
        val scene = scenes.publish(rejectedOnDraft(user))

        shouldBeDone(read(user, scene.post))

        isRead(user, scene) shouldBe true
    }

    private companion object {
        const val SENT = "/notification-center/sent-applications"
        const val NOT_FOUND_CODE = "SENT_APPLICATION_NOT_FOUND"
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/textlimit/TextLimitAcceptanceTest.kt`
Cases: AC15, AC16, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.textlimit

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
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
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.util.UUID

/**
 * The text limits keep today's values: plan title 20 and memo 500 (AC15), post title 20 and content 500
 * (AC16), application note 500 (AC17). The numbers are written out here on purpose, so a constant that
 * changes fails. The longest text is stored whole, and one character more is a 400 that changes nothing.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class TextLimitAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())
        planLimits()
        postLimits()
        partyNameLimits()
        noteLimits()
    }

    private fun planLimits() {
        mapOf("title" to TITLE_MAX, "memo" to LONG_MAX).forEach { (field, max) ->
            given("AC15 계획서 $field 의 제한 $max") {
                then("AC15 $field ${max}자로 만들면 그대로 저장된다") { createsPlan(field, max) }
                then("AC15 $field ${max + 1}자로 만들면 400이고 계획서가 생기지 않는다") { refusesPlan(field, max + 1) }
                then("AC15 $field ${max}자로 고치면 그대로 저장된다") { editsPlan(field, max) }
                then("AC15 $field ${max + 1}자로 고치면 400이고 바뀌지 않는다") { refusesPlanEdit(field, max + 1) }
            }
        }
        RouteFamily.entries.forEach { family ->
            given("AC15 $family 경로의 동행 계획서 제목") {
                then("AC15 $family 20자는 저장되고 21자는 400이며 바뀌지 않는다") { companionPlanTitle(family) }
            }
        }
    }

    private fun postLimits() {
        mapOf("title" to TITLE_MAX, "content" to LONG_MAX).forEach { (field, max) ->
            given("AC16 모집글 $field 의 제한 $max") {
                then("AC16 $field ${max}자로 만들면 그대로 저장된다") { createsPost(field, max) }
                then("AC16 $field ${max + 1}자로 만들면 400이고 동행이 생기지 않는다") { refusesPost(field, max + 1) }
                then("AC16 옛 두 단계 만들기의 $field 는 ${max + 1}자가 400, ${max}자가 성공이다") { publishes(field, max) }
                then("AC16 $field ${max}자로 고치면 그대로 저장된다") { editsPost(field, max) }
                then("AC16 $field ${max + 1}자로 고치면 400이고 바뀌지 않는다") { refusesPostEdit(field, max + 1) }
            }
        }
    }

    private fun partyNameLimits() {
        given("AC16 모집글 제목에 저장되는 옛 파티 이름") {
            then("AC16 20자로 만들면 성공, 21자는 400이다") { createsParty() }
            then("AC16 20자로 바꾸면 모집글 제목이 되고 21자는 400이며 바뀌지 않는다") { renamesParty() }
        }
    }

    private fun noteLimits() {
        RouteFamily.entries.forEach { family ->
            given("AC17 $family 경로의 신청 메모") {
                then("AC17 $family 500자는 그대로 저장된다") { appliesWithNote(family) }
                then("AC17 $family 501자는 400이고 신청이 생기지 않는다") { refusesNote(family) }
            }
        }
    }

    private fun text(length: Int): String = "가".repeat(length)

    private fun shouldBeBadRequest(reply: Reply) {
        withClue("HTTP ${reply.status} ${reply.body}") { reply.status shouldBe HttpStatus.BAD_REQUEST.value() }
    }

    private fun planBody(field: String, value: String): Map<String, Any?> {
        val start = api.startOf(LegacyApi.DEFAULT_DAYS_AHEAD)
        val body = mapOf(
            "title" to "계획", "itinStart" to start.toString(), "itinFinish" to start.plus(TRIP_LENGTH).toString(),
            "location" to LegacyApi.LOCATION, "centerLat" to LAT, "centerLng" to LNG, "memo" to "처음 메모",
            "favorite" to false,
        )
        return body + (field to value)
    }

    private fun planField(owner: User, plan: UUID, field: String): String? =
        api.ok(api.get(owner, "/plans/$plan")).path(field).textValue()

    private fun createsPlan(field: String, length: Int) {
        val owner = api.user()

        val plan = api.uuidOf(api.ok(api.post(owner, "/plans", planBody(field, text(length)))), "uuid")

        planField(owner, plan, field) shouldBe text(length)
    }

    private fun refusesPlan(field: String, length: Int) {
        val owner = api.user()

        shouldBeBadRequest(api.post(owner, "/plans", planBody(field, text(length))))

        api.total(api.ok(api.get(api.user(Role.ADMIN), "/plans/user/${owner.uuid}"))) shouldBe 0L
    }

    private fun editsPlan(field: String, length: Int) {
        val owner = api.user()
        val plan = api.personalPlan(owner)

        api.ok(api.put(owner, "/plans/$plan", planBody(field, text(length))))

        planField(owner, plan, field) shouldBe text(length)
    }

    private fun refusesPlanEdit(field: String, length: Int) {
        val owner = api.user()
        val plan = api.personalPlan(owner)
        val before = api.ok(api.get(owner, "/plans/$plan"))

        shouldBeBadRequest(api.put(owner, "/plans/$plan", planBody(field, text(length))))

        api.ok(api.get(owner, "/plans/$plan")) shouldBe before
    }

    private fun companionPlanTitle(family: RouteFamily) {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))
        val body = mapOf("location" to LegacyApi.LOCATION, "centerLat" to LAT, "centerLng" to LNG)
        val path = "${family.of(scene)}/plan"

        api.ok(api.put(host, path, body + ("title" to text(TITLE_MAX))))
        shouldBeBadRequest(api.put(host, path, body + ("title" to "나".repeat(TITLE_MAX + 1))))

        scenes.planSeen(scene)?.path("title")?.textValue() shouldBe text(TITLE_MAX)
    }

    private fun postField(scene: Scene, field: String): String? = scenes.shown(scene).path(field).textValue()

    private fun newPost(field: String, length: Int): Map<String, Any?> =
        scenes.createBody(scenes.companionPart()) + (field to text(length))

    private fun createsPost(field: String, length: Int) {
        val host = api.user()

        val made = api.ok(api.post(host, "/posts", newPost(field, length)))

        val scene = scenes.sceneOf(host, api.uuidOf(made.path("chatRoom"), "partyUuid"))
        postField(scene, field) shouldBe text(length)
    }

    private fun refusesPost(field: String, length: Int) {
        val host = api.user()

        shouldBeBadRequest(api.post(host, "/posts", newPost(field, length)))

        api.ok(api.get(host, "/chat/rooms")).path("rooms").size() shouldBe 0
    }

    private fun publishes(field: String, max: Int) {
        val draft = scenes.draft()
        val body = api.postBody(draft.party)

        shouldBeBadRequest(api.post(draft.host, "/posts", body + (field to text(max + 1))))
        api.get(draft.host, "/posts/${draft.post}").status shouldBe HttpStatus.NOT_FOUND.value()

        api.ok(api.post(draft.host, "/posts", body + (field to text(max))))
        postField(draft, field) shouldBe text(max)
    }

    private fun editsPost(field: String, length: Int) {
        val scene = scenes.listed()

        api.ok(api.put(scene.host, "/posts/${scene.post}", api.editBody() + (field to text(length))))

        postField(scene, field) shouldBe text(length)
    }

    private fun refusesPostEdit(field: String, length: Int) {
        val scene = scenes.listed()
        val before = scenes.snapshot(scene)

        shouldBeBadRequest(api.put(scene.host, "/posts/${scene.post}", api.editBody() + (field to text(length))))

        scenes.snapshot(scene) shouldBe before
    }

    private fun createsParty() {
        val host = api.user()

        shouldBeBadRequest(api.post(host, "/parties", api.partyBody(name = text(TITLE_MAX + 1))))
        api.ok(api.post(host, "/parties", api.partyBody(name = text(TITLE_MAX))))

        val rooms = api.ok(api.get(host, "/chat/rooms")).path("rooms").toList()
        api.texts(rooms, "partyName") shouldBe listOf(text(TITLE_MAX))
    }

    private fun renamesParty() {
        val scene = scenes.listed()
        val path = "/parties/${scene.party}"

        api.ok(api.patch(scene.host, path, mapOf("name" to text(TITLE_MAX))))
        shouldBeBadRequest(api.patch(scene.host, path, mapOf("name" to "나".repeat(TITLE_MAX + 1))))

        postField(scene, "title") shouldBe text(TITLE_MAX)
    }

    private fun apply(family: RouteFamily, scene: Scene, user: User, length: Int): Reply =
        api.post(user, "${family.of(scene)}/join-requests", mapOf("applicationNote" to text(length)))

    private fun sentNotes(user: User): List<String> {
        val sent = api.ok(api.get(user, "/notification-center/sent-applications"))
        return api.texts(sent.path("applications").toList(), "applicationNote")
    }

    private fun appliesWithNote(family: RouteFamily) {
        val applicant = api.user()

        api.ok(apply(family, scenes.listed(), applicant, LONG_MAX))

        sentNotes(applicant) shouldBe listOf(text(LONG_MAX))
    }

    private fun refusesNote(family: RouteFamily) {
        val applicant = api.user()

        shouldBeBadRequest(apply(family, scenes.listed(), applicant, LONG_MAX + 1))

        sentNotes(applicant) shouldBe emptyList()
    }

    private companion object {
        const val TITLE_MAX = 20
        const val LONG_MAX = 500
        const val LAT = 37.5
        const val LNG = 127.0
        val TRIP_LENGTH: Duration = Duration.ofDays(2)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/textlimit/TextLimitSourceAcceptanceTest.kt`
Cases: AC18

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.textlimit

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.io.File

private const val SOURCE_ROOT = "src/main/java/com/dogGetDrunk/meetjyou"

private const val PLAN_TITLE = "PlanFields.TITLE_MAX_LENGTH"
private const val DESTINATION = "TravelDestination.NAME_MAX_LENGTH"
private const val PLAN_MEMO = "Plan.MEMO_MAX_LENGTH"
private const val MARKER_PLACE = "MarkerFields.PLACE_MAX_LENGTH"
private const val MARKER_MEMO = "Marker.MEMO_MAX_LENGTH"
private const val POST_TITLE_INPUT = "Post.TITLE_MAX_LENGTH"
private const val POST_TITLE_COLUMN = "Post.TITLE_COLUMN_LENGTH"
private const val POST_CONTENT = "Post.CONTENT_MAX_LENGTH"
private const val NOTE = "CompanionApplication.NOTE_MAX_LENGTH"

private val BLOCK_COMMENT = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
private val LINE_COMMENT = Regex("""//[^\n]*""")
private val DECLARATION = Regex("""\bva[lr]\s+\w+""")
private val SIZE_MAX = Regex("""\bSize\s*\([^()]*\bmax\s*=\s*([\w.]+)""")
private val COLUMN_LENGTH = Regex("""\bColumn\s*\([^()]*\blength\s*=\s*([\w.]+)""")

/** One limited field: where it is declared and the constant its annotation has to name. */
private data class LimitedField(val path: String, val property: String, val constant: String)

private val REQUEST_FIELDS = listOf(
    LimitedField("plan/dto/CreatePlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("companion/plan/UpdatePartyPlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("plan/dto/CreatePlanRequest.kt", "location", DESTINATION),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "location", DESTINATION),
    LimitedField("companion/plan/UpdatePartyPlanRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/CreatePartyRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/UpdatePartyInfoRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/CompanionInfoRequest.kt", "location", DESTINATION),
    LimitedField("plan/dto/CreatePlanRequest.kt", "memo", PLAN_MEMO),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "memo", PLAN_MEMO),
    LimitedField("plan/dto/CreateMarkerRequest.kt", "place", MARKER_PLACE),
    LimitedField("plan/dto/CreateMarkerRequest.kt", "memo", MARKER_MEMO),
    LimitedField("post/dto/CreatePostRequest.kt", "title", POST_TITLE_INPUT),
    LimitedField("post/dto/UpdatePostRequest.kt", "title", POST_TITLE_INPUT),
    LimitedField("companion/dto/CreatePartyRequest.kt", "name", POST_TITLE_INPUT),
    LimitedField("companion/dto/UpdatePartyNameRequest.kt", "name", POST_TITLE_INPUT),
    LimitedField("post/dto/CreatePostRequest.kt", "content", POST_CONTENT),
    LimitedField("post/dto/UpdatePostRequest.kt", "content", POST_CONTENT),
    LimitedField("companion/dto/JoinPartyRequest.kt", "applicationNote", NOTE),
)

private val ENTITY_FIELDS = listOf(
    LimitedField("plan/PlanFields.kt", "title", PLAN_TITLE),
    LimitedField("plan/PlanFields.kt", "destination", DESTINATION),
    LimitedField("plan/Plan.kt", "memo", PLAN_MEMO),
    LimitedField("plan/MarkerFields.kt", "place", MARKER_PLACE),
    LimitedField("plan/Marker.kt", "memo", MARKER_MEMO),
    LimitedField("post/Post.kt", "title", POST_TITLE_COLUMN),
    LimitedField("post/Post.kt", "content", POST_CONTENT),
    LimitedField("post/Post.kt", "destination", DESTINATION),
    LimitedField("companion/application/CompanionApplication.kt", "note", NOTE),
)

/** The annotations of [property]: the text between the declaration before it and its own. */
private fun annotationsOf(source: String, property: String): String {
    val own = Regex("""\bva[lr]\s+$property\s*:""").find(source) ?: return ""
    val before = source.substring(0, own.range.first)
    val previous = DECLARATION.findAll(before).lastOrNull() ?: return before
    return before.substring(previous.range.last + 1)
}

/** `Owner.NAME`, however the file writes it: qualified, through an import, or bare inside the owner. */
private fun qualified(written: String, source: String, file: File): String {
    val parts = written.split('.').filter { it != "Companion" }
    if (parts.size > 1) return parts.takeLast(2).joinToString(".")
    val imported = Regex("""import\s+([\w.]+)\.${parts.single()}\b""").find(source)?.groupValues?.get(1)
    val owner = imported?.split('.')?.last { it != "Companion" } ?: file.nameWithoutExtension
    return "$owner.${parts.single()}"
}

private fun declaredLimit(field: LimitedField, limit: Regex): String? {
    val file = File("$SOURCE_ROOT/${field.path}")
    val source = file.readText().replace(BLOCK_COMMENT, " ").replace(LINE_COMMENT, " ")
    val written = limit.find(annotationsOf(source, field.property))?.groupValues?.get(1) ?: return null
    return qualified(written, source, file)
}

/**
 * AC18: each limited text has one constant, named by its request DTOs and its entity. A constant becomes a
 * number when it is compiled, so only the source text can show it. The post title is the one exception:
 * its input limit is shorter than its column.
 */
class TextLimitSourceAcceptanceTest : BehaviorSpec({
    given("AC18 글자 수 제한이 있는 요청 DTO의 필드") {
        REQUEST_FIELDS.forEach { field ->
            then("AC18 ${field.path} 의 ${field.property} 는 @Size에 ${field.constant} 를 쓴다") {
                withClue("@Size(max) of ${field.property} in ${field.path}") {
                    declaredLimit(field, SIZE_MAX) shouldBe field.constant
                }
            }
        }
    }
    given("AC18 글자 수 제한이 있는 엔티티의 필드") {
        ENTITY_FIELDS.forEach { field ->
            then("AC18 ${field.path} 의 ${field.property} 는 @Column에 ${field.constant} 를 쓴다") {
                withClue("@Column(length) of ${field.property} in ${field.path}") {
                    declaredLimit(field, COLUMN_LENGTH) shouldBe field.constant
                }
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/textlimit/TextColumnWidthAcceptanceTest.kt`
Cases: AC19

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.textlimit

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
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
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles

/**
 * AC19: the width each entity declares. H2 builds its tables from the entities, so a column without a
 * declared length shows up as 255. EntityColumnWidthDockerTest compares the same mapping with MySQL.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class TextColumnWidthAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var jdbc: JdbcTemplate

    init {
        extensions(SpringExtension())

        given("AC19 엔티티가 선언한 글자 칸의 너비") {
            WIDTHS.forEach { (column, width) ->
                then("AC19 $column 은 ${width}자다") { declaredWidths(column) shouldBe listOf(width) }
            }
        }
    }

    private fun declaredWidths(column: String): List<Long> {
        val (table, name) = column.split('.')
        return jdbc.query(
            """SELECT CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS
               WHERE LOWER(TABLE_NAME) = ? AND LOWER(COLUMN_NAME) = ?""",
            { rs, _ -> rs.getLong(1) },
            table, name,
        )
    }

    private companion object {
        val WIDTHS = mapOf(
            "post.title" to 50L,
            "post.destination" to 50L,
            "post.content" to 500L,
            "plan.title" to 20L,
            "plan.destination" to 50L,
            "plan.memo" to 500L,
            "companion_plan.title" to 20L,
            "companion_plan.destination" to 50L,
            "marker.place" to 100L,
            "marker.memo" to 500L,
            "companion_plan_marker.place" to 100L,
            "companion_application.note" to 500L,
        )
    }
}
```

## Questions

None.