### X-1 test-defect

- `LegacyPartyValuesAcceptanceTest.kt`, in `recruitmentStatusSort`: the descending request line is 122 characters. The ascending line next to it is exactly 120.
- detekt runs in `./gradlew build` with the project config, which has no `MaxLineLength` override, so the default limit of 120 applies. The `detekt` task covers `src/test/java` by default (`build.gradle.kts` only adds `src/loadtestData/kotlin` and `src/measurement/kotlin`). The gate command `./gradlew test build` therefore fails on this file whatever the implementation does. The test is at fault, not the product.
- Fix: both sort URLs are now built from one shared prefix (`byStatus`). The requests, the expected orders and every other assertion are unchanged.

### X-2 test-defect

- `CompanionChatAcceptanceTest.kt`, in `connect`: the `connectAsync` call line is about 125 characters. That is the same detekt `MaxLineLength` gate failure, and no implementation can fix it.
- Fix: the session handler moves into a local `val`, and the call uses the same arguments (URL, `null` handshake headers, the STOMP headers, the handler). Behaviour and assertions are unchanged.

### X-3 test-defect

- `CompanionExitAcceptanceTest.kt`, in `handOver`: the line that checks the second member's role is about 122 characters. This is the same gate failure.
- Fix: the role checks for both members now break before `.path("role")`. Each still uses `single` (exactly one row per member) and expects HOST for the earliest joiner and MEMBER for the other, as before.
- The locked dockerTest files also have lines over 120 characters, but `src/dockerTest/java` is not in detekt's default source set or in the extra `detekt { source.from(...) }` entries. They do not affect the gate, so they are left as they are.

## Technique tables

The tests keep the conditions derived in round 1. The tables below list the conditions the three rewritten files cover. No condition was added or dropped.

### Equivalence partitioning

| Case | Input or state | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC10 | new name in the old rename call | 1 to 20 characters, post visible; 1 to 20 characters, post hidden | empty; 21 or more characters (400, title unchanged) |
| AC14 | event on the companion | rename (edit time moves); approve or leave (only the count moves) | none |
| AC16 | `sort` on the old list routes | none; `party.itinStart`; `party.name`; `party.recruitmentStatus`; admin `itinStart` and `recruitmentStatus` | unknown path; a property that exists only on the post; a `post.` path on the membership list (all 400 `INVALID_INPUT_VALUE`) |
| AC6, AC7 | room of a companion made by the old POST /parties | member lists the room; member receives the host's message | none |
| AC18 | send to the room of a completed companion | none | refused on `/user/queue/errors` with `CHATROOM_ACCESS_DENIED` |
| AC20 | how the host exits | leave; withdraw | none |
| AC20 | in-progress companion | other members joined; host alone with the post visible; host alone with the post hidden | none |

### Boundary values

| Case | Value | Below | At | Above |
|---|---|---|---|---|
| AC10 | name length | 0 (400) | 20 (accepted) | 21 (400) |

### Decision table (AC20)

| Others joined | Post visible | Exit | Outcome |
|---|---|---|---|
| yes | yes | leave or withdraw | earliest joiner becomes HOST and gets `PARTY_HOST_DELEGATED`; the other stays MEMBER; the post stays |
| no | yes | leave | post, chat, applications, memberships and plan copy deleted; the pending applicant gets `PARTY_DELETED`; the post's images are deleted |
| no | no | withdraw | the same deletion; images are deleted under the hidden post's uuid |

### State transitions (AC16, AC18)

| From | Event | To | Must not happen |
|---|---|---|---|
| recruiting (OPEN) | post status set to `RECRUITMENT_COMPLETED` | CLOSED (sorts before OPEN ascending) | the order flipping when sorted by the status name |
| in progress | complete | completed | a chat send that still succeeds |

## Tests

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
        val byStatus = "/parties/user/${host.uuid}?sort=party.recruitmentStatus"

        val ascending = api.items(api.ok(api.get(admin, "$byStatus,asc")))
        api.texts(ascending, "recruitmentStatus") shouldBe listOf("CLOSED", "OPEN", "OPEN")
        ascending.first().path("uuid").asText() shouldBe closed.toString()
        val descending = api.items(api.ok(api.get(admin, "$byStatus,desc")))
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
        val handler = object : StompSessionHandlerAdapter() {}
        return client.connectAsync("ws://localhost:$port/ws-chat", null, headers, handler)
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
        members.single { it.path("userUuid").asText() == first.uuid.toString() }
            .path("role").asText() shouldBe "HOST"
        members.single { it.path("userUuid").asText() == second.uuid.toString() }
            .path("role").asText() shouldBe "MEMBER"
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

## Questions

None.
