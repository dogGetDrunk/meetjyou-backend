## Technique tables

### Equivalence partitioning

| Value | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| `isPublic` on create | `true`, `false`, absent | none settled | AC1, AC2, AC11 |
| `isPublic` on edit | `true`, `false`, absent | none settled | AC3, AC8, AC10, AC12 |
| Create shape | one request (`companion`), old two steps (`partyUuid`) | none new | AC2, AC9, AC11, AC13, AC24 |
| Lounge query path | plain, sorted by association, keyword, filter, keyword with filter, every sort | none new | AC2, AC23 |
| Viewer of a private post | host, member, applicant, stranger | none: the detail is not access-controlled | AC4, AC5, AC6, AC7 |
| Status sent | `RECRUITING`, `RECRUITMENT_COMPLETED`, `COMPLETED` | unknown name (400, malformed input) | AC14, AC15, AC16 |
| Pending applications at completion | 0, 2 | none | AC15 |
| Caller of a write | current host | member, applicant, stranger (403) | AC17, AC20 |
| Notice | written, never written | no plan (404) | AC19, AC20 |
| Plan visibility | public | private, hidden draft (403 for a non-member) | AC19, AC20 |
| Stored state before the migration | recruiting, closed, completed, `ONGOING` with either recruitment status, hidden draft | none | AC21 |

### Boundary value analysis

The new inputs are fixed values with no order, so they have no minimum or maximum. The countable outputs are checked at their edges:

| Ordered value | Points checked | Cases |
|---|---|---|
| Rows a stranger sees of one host | 0 (only a private post), 1 (one public and one private) | AC5 |
| Page of a list holding private posts | full first page, short last page, total equal to the public posts only | AC2 |
| Page size on per-host lists | 1 (forces the count query), 500 | AC5, AC6 |
| Completion events and pushes after a retry | exactly 1 | AC16 |

### Decision tables

Visibility and plan visibility in one request (AC8, AC9, AC10, AC12):

| Stored | `isPublic` sent | `isPlanPublic` sent | Outcome |
|---|---|---|---|
| none (create) | `false` | `true` | 400, nothing made, with or without a plan, in both shapes |
| none (create) | `false` | absent | private, plan private |
| public | `false` | `true` | 400, nothing changed |
| public, plan public | `false` | absent | private, plan becomes private |
| private | absent | `true` | 400, nothing changed |
| private | `false` | `true` | 400, nothing changed |
| private | absent | absent | stays private |
| private | `true` | absent | public, plan stays private |
| private | `true` | `true` | public, plan public |

Order of refusals for the refused pair on an edit: unknown post 404, not the host 403, completed 409, then 400.

Notice read by a non-member (AC19, AC20):

| Plan | Plan public | Notice | Outcome |
|---|---|---|---|
| none | n/a | n/a | 404 |
| exists | no | any | 403 |
| exists | yes | written | 200 with text and time (old route: text only) |
| exists | yes | none | 200 with nulls |

The last two rows are checked in progress and completed.

### State transitions

| From | Event | To | Cases |
|---|---|---|---|
| recruiting | `RECRUITMENT_COMPLETED` | closed | AC14 |
| closed | `RECRUITING` | recruiting | AC14 |
| recruiting, closed | `COMPLETED` | completed | AC15 |
| completed | `COMPLETED` | completed, no side effect | AC16 |
| completed | `RECRUITING`, `RECRUITMENT_COMPLETED`, visibility edit | must not happen, 409 | AC16 |
| completed | overlapping status change | must not leave completed | AC22 |
| private | edit to public, and back | public, private, creation time kept | AC3 |

### Notes

- No case needs generated inputs. The rules over many inputs (AC2, AC23) range over a finite set of sorts and filters, which the tests list one by one.
- `OldContractAcceptanceTest` is changed below although the spec keeps it as it is. It pins the exact key set of the create response, and AC1 with the settled `CreatePostResponse` adds `isPublic` and `status` to that response.
- Nothing was compiled or run: this run had read and search tools only.

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/support/VisiblePosts.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16, AC17, AC18, AC19, AC20, AC23, AC24
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility.support

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import org.springframework.context.ApplicationContext
import java.util.UUID

/**
 * Posts with a visibility and a status, made and changed over HTTP. The flags of a request are a map, so a
 * key can be left out the way an app that does not know it would.
 */
class VisiblePosts(context: ApplicationContext) {
    val scenes = CompanionScenes(context)
    val lounge = Lounge(context)
    val api: LegacyApi get() = scenes.api

    /** The one-request create. */
    fun create(
        host: User,
        flags: Map<String, Any?>,
        planUuid: UUID? = null,
        title: String = TITLE,
        key: String? = null,
    ): Reply = api.post(host, "/posts", scenes.createBody(scenes.companionPart(planUuid), title) + flags, key)

    fun made(
        host: User = api.user(),
        flags: Map<String, Any?> = PUBLIC,
        planUuid: UUID? = null,
        title: String = TITLE,
    ): Scene {
        val created = api.ok(create(host, flags, planUuid, title))
        return scenes.sceneOf(host, api.uuidOf(created.path("chatRoom"), "partyUuid"))
    }

    /** The second step of the old create. */
    fun publish(draft: Scene, flags: Map<String, Any?>, key: String? = null, title: String = TITLE): Reply =
        api.post(draft.host, "/posts", api.postBody(draft.party, title) + flags, key)

    fun edit(scene: Scene, changes: Map<String, Any?>, by: User = scene.host): Reply =
        api.put(by, "/posts/${scene.post}", api.editBody() + changes)

    fun setStatus(scene: Scene, status: String, by: User = scene.host): Reply =
        api.patch(by, "/posts/${scene.post}/status", mapOf("status" to status))

    /** Reaches [status] through the routes that exist without this brick. */
    fun bring(scene: Scene, status: String) {
        if (status == COMPLETED) api.complete(scene.host, scene.party) else api.ok(setStatus(scene, status))
    }

    fun detail(scene: Scene, by: User = scene.host): JsonNode = api.ok(api.get(by, "/posts/${scene.post}"))

    fun isPublic(node: JsonNode): Boolean =
        node.get(IS_PUBLIC)?.takeIf { it.isBoolean }?.booleanValue() ?: error("no $IS_PUBLIC in $node")

    /** How many posts of the lounge list match, whatever the page. */
    fun total(params: List<Pair<String, String>>): Long = api.total(lounge.page(params, 0, 1))

    fun watch(scene: Scene, user: User): RoomSocket {
        val room = scenes.room(scene)
        val socket = RoomSocket.connect(scenes.port, room, api.token(user))
        check(socket.isAccepted()) { "the room refused the connection" }
        return socket.subscribe("/sub/chat/room/$room/events")
    }

    /** Waits for the first event of [lastType] and returns every event that came before it. */
    fun eventsBefore(socket: RoomSocket, lastType: String): List<JsonNode> {
        val isLast = { body: JsonNode -> body.path("type").asText() == lastType }
        socket.awaitBody(isLast)
        val seen = mutableListOf<JsonNode>()
        // The awaited event is there already, so this one pass meets each earlier event once.
        socket.awaitBody { body ->
            val last = isLast(body)
            if (!last) seen.add(body)
            last
        }
        return seen
    }

    companion object {
        const val IS_PUBLIC = "isPublic"
        const val IS_PLAN_PUBLIC = "isPlanPublic"
        const val RECRUITING = "RECRUITING"
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val COMPLETED = "COMPLETED"
        const val AUTO_REJECTED = "PARTY_JOIN_AUTO_REJECTED"
        val STATUSES = listOf(RECRUITING, CLOSED, COMPLETED)
        val UNSET: Map<String, Any?> = emptyMap()
        val PUBLIC: Map<String, Any?> = mapOf(IS_PUBLIC to true)
        val PRIVATE: Map<String, Any?> = mapOf(IS_PUBLIC to false)
        val PLAN_PUBLIC: Map<String, Any?> = mapOf(IS_PLAN_PUBLIC to true)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/LoungeVisibilityAcceptanceTest.kt`
Cases: AC1, AC2, AC3
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.IS_PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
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
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/** A public post is in the lounge list (AC1), a private one is not (AC2), and an edit moves it in and out (AC3). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class LoungeVisibilityAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val lounge get() = posts.lounge
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    init {
        extensions(SpringExtension())

        given("AC1 공개로 작성한 모집글") {
            then("AC1 라운지 목록과 검색에 나오고 작성, 목록, 상세 응답의 공개 여부가 공개다") { publicIsListed() }
        }
        given("AC2 비공개로 작성한 모집글") {
            CONDITIONS.forEach { (name, params) ->
                then("AC2 $name: 공개 글만 나오고 전체 건수에도 공개 글만 들어간다") { leftOut(params) }
            }
            then("AC2 작성 응답의 공개 여부가 비공개다") { createAnswersPrivate() }
            then("AC2 옛 2단계로 비공개로 붙여도 목록과 검색에 없다") { twoStepIsLeftOut() }
            then("AC2 호스트와 멤버가 라운지를 봐도 나오지 않는다") { leftOutForItsOwnPeople() }
            then("AC2 공개 글 사이에 섞여도 쪽마다 공개 글만 채워지고 건수가 맞다") { pagesHoldPublicOnly() }
        }
        given("AC3 비공개 모집글의 공개 여부 수정") {
            then("AC3 공개하면 나오고 비공개로 바꾸면 사라지며 작성 시각은 그대로다") { switches() }
            then("AC3 공개 여부만 바뀌어도 수정 시각은 뒤로 간다") { switchMovesEditTime() }
        }
    }

    private fun publicIsListed() {
        val tag = lounge.tag()
        val host = api.user()

        val reply = posts.create(host, PUBLIC, title = tag)

        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
        posts.isPublic(reply.json) shouldBe true
        val post = reply.json.path("uuid").asText()
        lounge.walk(emptyList()) shouldContain post
        val found = api.items(lounge.page(listOf("keyword" to tag), 0, BIG_PAGE)).single()
        found.path("uuid").asText() shouldBe post
        posts.isPublic(found) shouldBe true
        posts.isPublic(api.ok(api.get(api.user(), "/posts/$post"))) shouldBe true
    }

    private fun leftOut(template: List<Pair<String, String>>) {
        val tag = lounge.tag()
        val params = template.map { (name, value) -> name to value.replace(TAG_SLOT, tag) }
        val before = posts.total(params)
        val listed = posts.made(flags = PUBLIC, title = tag)
        val unlisted = posts.made(flags = PRIVATE, title = tag)

        val seen = lounge.walk(params)

        seen.count { it == listed.post.toString() } shouldBe 1
        seen shouldNotContain unlisted.post.toString()
        posts.total(params) shouldBe before + 1
    }

    private fun createAnswersPrivate() {
        val created = api.ok(posts.create(api.user(), PRIVATE))

        posts.isPublic(created) shouldBe false
    }

    private fun twoStepIsLeftOut() {
        val tag = lounge.tag()
        val before = posts.total(emptyList())
        val draft = scenes.draft()

        val published = api.ok(posts.publish(draft, PRIVATE, title = tag))

        posts.isPublic(published) shouldBe false
        posts.total(listOf("keyword" to tag)) shouldBe 0L
        posts.total(emptyList()) shouldBe before
        lounge.walk(emptyList()) shouldNotContain draft.post.toString()
    }

    private fun leftOutForItsOwnPeople() {
        val tag = lounge.tag()
        val scene = posts.made(flags = PRIVATE, title = tag)

        listOf(scene.host, scenes.member(scene)).forEach { viewer ->
            val token = api.token(viewer)
            api.total(api.ok(lounge.list(listOf("keyword" to tag), token))) shouldBe 0L
            val newest = api.ok(lounge.list(listOf("size" to "$BIG_PAGE"), token))
            lounge.uuids(newest) shouldNotContain scene.post.toString()
        }
    }

    private fun pagesHoldPublicOnly() {
        val tag = lounge.tag()
        val made = List(MIXED_POSTS) { index ->
            index to posts.made(flags = if (index % 2 == 0) PUBLIC else PRIVATE, title = tag)
        }
        val listed = made.filter { (index, _) -> index % 2 == 0 }.map { (_, scene) -> scene.post.toString() }

        val pages = List(2) { lounge.page(listOf("keyword" to tag), it, 2) }

        pages.map { lounge.uuids(it).size } shouldBe listOf(2, 1)
        pages.flatMap { lounge.uuids(it) } shouldBe listed.reversed()
        pages.map { api.total(it) } shouldBe listOf(3L, 3L)
    }

    private fun switches() {
        val tag = lounge.tag()
        val scene = posts.made(flags = PRIVATE, title = tag)
        val post = scene.post.toString()
        val createdAt = posts.detail(scene).path("createdAt").asText()

        listOf(PUBLIC, PRIVATE, PUBLIC).forEach { flags ->
            val shown = flags.getValue(IS_PUBLIC) == true
            withClue("isPublic=$shown") {
                val edited = api.ok(posts.edit(scene, flags + ("title" to tag)))

                posts.isPublic(edited) shouldBe shown
                lounge.walk(listOf("keyword" to tag)) shouldBe if (shown) listOf(post) else emptyList()
                (post in lounge.walk(emptyList())) shouldBe shown
                posts.isPublic(posts.detail(scene)) shouldBe shown
                posts.detail(scene).path("createdAt").asText() shouldBe createdAt
            }
        }
    }

    private fun switchMovesEditTime() {
        val scene = posts.made(flags = PUBLIC)
        api.ok(posts.edit(scene, PUBLIC))
        val before = api.instant(posts.detail(scene), "lastEditedAt")
        Thread.sleep(PAUSE_MILLIS)

        api.ok(posts.edit(scene, PRIVATE))

        api.instant(posts.detail(scene), "lastEditedAt") shouldBeGreaterThan before
    }

    private companion object {
        const val TAG_SLOT = "{tag}"
        const val MIXED_POSTS = 5
        const val PAUSE_MILLIS = 20L
        val CONDITIONS: Map<String, List<Pair<String, String>>> = mapOf(
            "조건 없음" to emptyList(),
            "검색어" to listOf("keyword" to TAG_SLOT),
            "성별 필터" to listOf("gender" to "M"),
            "번개 필터" to listOf("isInstant" to "false"),
            "검색어와 필터" to listOf("keyword" to TAG_SLOT, "gender" to "M", "isInstant" to "false"),
            "최신순" to listOf("sort" to "createdAt,desc"),
            "오래된 순" to listOf("sort" to "createdAt,asc"),
            "조회순" to listOf("sort" to "views"),
            "마감 임박 순" to listOf("sort" to "deadline"),
            "참여 인원 순" to listOf("sort" to "joined,desc"),
            "옛 시작일 정렬" to listOf("sort" to "party.itinStart,asc"),
            "옛 이름 정렬" to listOf("sort" to "party.name,desc"),
            "옛 장소 정렬" to listOf("sort" to "party.place.name,asc"),
            "옛 모집 상태 정렬" to listOf("sort" to "party.recruitmentStatus,asc"),
            "옛 완료 여부 정렬" to listOf("sort" to "party.progressStatus,asc"),
            "상태 칸 정렬" to listOf("sort" to "status,asc"),
            "완료 여부 칸 정렬" to listOf("sort" to "progressStatus,desc"),
            "검색어와 최신순" to listOf("keyword" to TAG_SLOT, "sort" to "createdAt,desc"),
            "검색어와 조회순" to listOf("keyword" to TAG_SLOT, "sort" to "views"),
            "검색어와 마감 임박 순" to listOf("keyword" to TAG_SLOT, "sort" to "deadline"),
            "검색어와 참여 인원 순" to listOf("keyword" to TAG_SLOT, "sort" to "joined,desc"),
            "검색어와 옛 시작일 정렬" to listOf("keyword" to TAG_SLOT, "sort" to "party.itinStart,asc"),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/PrivatePostReachAcceptanceTest.kt`
Cases: AC4, AC5, AC6, AC7
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.CLOSED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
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
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * Who still reaches a private post: anyone with its address (AC4), its host in the per-host lists (AC6) and
 * its members in their companion list (AC7), but nobody else in the per-host lists (AC5).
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
class PrivatePostReachAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    private data class Row(
        val isPublic: Boolean,
        val status: String,
        val progressStatus: String,
        val recruitmentStatus: String,
    )

    init {
        extensions(SpringExtension())

        given("AC4 비공개 모집글의 상세") {
            then("AC4 멤버, 신청자, 주소를 아는 비멤버가 모두 200으로 본다") { detailStaysOpen() }
            then("AC4 비공개로 바꾸기 전에 가입하거나 신청한 사람도 그대로 본다") { detailStaysAfterSwitch() }
            then("AC4 비공개여도 비멤버의 신청은 지금처럼 접수된다") { joinRequestStays() }
        }
        given("AC5 다른 사람이 보는 호스트의 프로필과 작성자별 목록") {
            then("AC5 비멤버와 그 동행의 멤버 모두에게 공개 글만 나오고 건수도 공개 글만이다") { othersSeePublicOnly() }
            then("AC5 비공개 글뿐이면 0건이다") { othersSeeNothing() }
        }
        given("AC6 호스트가 보는 자기 목록") {
            then("AC6 내 모집글, 내 프로필, 내 작성자별 목록에 비공개 글도 나오고 건수에 들어간다") { hostSeesAll() }
        }
        given("AC7 멤버가 보는 내 동행 목록") {
            then("AC7 비공개 동행이 공개 여부와 세 값의 상태와 함께 나오고 지금 있는 칸의 값은 그대로다") { memberList() }
        }
    }

    private fun detailStaysOpen() {
        val scene = posts.made(flags = PRIVATE)

        listOf(scenes.member(scene), scenes.applicant(scene), api.user()).forEach { viewer ->
            val reply = api.get(viewer, "/posts/${scene.post}")
            withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
            reply.json.path("uuid").asText() shouldBe scene.post.toString()
            posts.isPublic(reply.json) shouldBe false
        }
    }

    private fun detailStaysAfterSwitch() {
        val scene = posts.made(flags = PUBLIC)
        val viewers = listOf(scenes.member(scene), scenes.applicant(scene))

        api.ok(posts.edit(scene, PRIVATE))

        viewers.map { api.get(it, "/posts/${scene.post}").status } shouldBe List(2) { HttpStatus.OK.value() }
        scenes.applicationStatus(viewers.last(), scene) shouldBe "PENDING"
    }

    private fun joinRequestStays() {
        val scene = posts.made(flags = PRIVATE)
        val applicant = api.user()

        val reply = scenes.request(NEW, scene, applicant)

        withClue(reply.body) { reply.status shouldBe HttpStatus.CREATED.value() }
        scenes.applicationStatus(applicant, scene) shouldBe "PENDING"
    }

    /** The author list and the profile's posts; a page of one row makes the server count the rest. */
    private fun hostLists(viewer: User, host: User, size: Int): List<JsonNode> = listOf(
        api.ok(api.get(viewer, "/posts/author/${host.uuid}?size=$size")),
        api.ok(api.get(viewer, "/users/${host.uuid}/advanced-info?size=$size")).path("posts"),
    )

    private fun uuids(page: JsonNode): Set<String> = api.texts(api.items(page), "uuid").toSet()

    private fun othersSeePublicOnly() {
        val host = api.profiledUser()
        val listed = posts.made(host, PUBLIC)
        val unlisted = posts.made(host, PRIVATE)

        listOf(api.user(), scenes.member(unlisted)).forEach { viewer ->
            hostLists(viewer, host, BIG_PAGE).forEach { page ->
                uuids(page) shouldBe setOf(listed.post.toString())
                api.total(page) shouldBe 1L
            }
            hostLists(viewer, host, 1).map { api.total(it) } shouldBe listOf(1L, 1L)
        }
    }

    private fun othersSeeNothing() {
        val host = api.profiledUser()
        val unlisted = posts.made(host, PRIVATE)

        listOf(api.user(), scenes.member(unlisted)).forEach { viewer ->
            hostLists(viewer, host, BIG_PAGE).forEach { page ->
                uuids(page) shouldBe emptySet()
                api.total(page) shouldBe 0L
            }
        }
    }

    private fun hostSeesAll() {
        val host = api.profiledUser()
        val listed = posts.made(host, PUBLIC)
        val unlisted = posts.made(host, PRIVATE)
        val expected = mapOf(listed.post.toString() to true, unlisted.post.toString() to false)

        val pages = hostLists(host, host, BIG_PAGE) + api.ok(api.get(host, "/users/me/posts?size=$BIG_PAGE"))
        val counted = hostLists(host, host, 1) + api.ok(api.get(host, "/users/me/posts?size=1"))

        pages.forEach { page ->
            api.items(page).associate { it.path("uuid").asText() to posts.isPublic(it) } shouldBe expected
        }
        (pages + counted).map { api.total(it) } shouldBe List(6) { 2L }
    }

    private fun memberList() {
        val member = api.user()
        val expected = listOf(
            Row(true, RECRUITING, "PLANNING", "OPEN"),
            Row(false, RECRUITING, "PLANNING", "OPEN"),
            Row(false, CLOSED, "PLANNING", "CLOSED"),
            Row(false, COMPLETED, "COMPLETED", "CLOSED"),
        ).associateBy { row ->
            val scene = posts.made(flags = if (row.isPublic) PUBLIC else PRIVATE)
            api.join(scene.host, scene.party, member)
            if (row.status != RECRUITING) posts.bring(scene, row.status)
            scene.post.toString()
        }

        val items = api.items(api.ok(api.get(member, "/users/me/companions?size=$BIG_PAGE")))

        items.associate { it.path("postUuid").asText() to rowOf(it) } shouldBe expected
    }

    private fun rowOf(item: JsonNode): Row = Row(
        posts.isPublic(item), item.path("status").asText(), item.path("progressStatus").asText(),
        item.path("recruitmentStatus").asText(),
    )
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/PrivatePlanAcceptanceTest.kt`
Cases: AC8, AC9, AC10
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.IS_PLAN_PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PLAN_PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.user.User
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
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
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/** A private post keeps its plan private (AC8), refuses the opposite (AC9), and stays so once public again (AC10). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class PrivatePlanAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    private class BadEdit(
        val name: String,
        val stored: Map<String, Any?>,
        val sent: Map<String, Any?>,
        val hasPlan: Boolean = true,
    )

    init {
        extensions(SpringExtension())

        given("AC8 계획서가 공개인 모집글을 비공개로 수정") {
            then("AC8 계획서도 비공개가 되고 비멤버의 계획서와 공지는 403, 상세에 계획서가 없다") { planTurnsPrivate() }
            then("AC8 멤버는 계획서와 공지를 그대로 본다") { membersKeepReading() }
        }
        given("AC8 처음부터 비공개인 모집글") {
            then("AC8 계획서가 있으면 계획서 공개 여부가 비공개이고 비멤버는 403이다") { startsPrivate() }
            then("AC8 나중에 계획서를 붙여도 비공개다") { attachedLater() }
        }
        given("AC9 비공개와 계획서 공개를 함께 보낸 작성") {
            then("AC9 한 번에 작성하면 계획서가 있든 없든 400이고 아무것도 안 만들어진다") { refusedCreate() }
            then("AC9 옛 2단계 작성도 400이고 초안은 숨은 채다") { refusedPublish() }
        }
        given("AC9 비공개와 계획서 공개가 만나는 수정") {
            BAD_EDITS.forEach { bad -> then("AC9 ${bad.name}: 400이고 아무것도 안 바뀐다") { refusedEdit(bad) } }
            then("AC9 호스트가 아니면 403, 완료된 글이면 409, 없는 글이면 404가 먼저다") { earlierRefusals() }
        }
        given("AC10 비공개가 되며 계획서도 비공개가 된 모집글을 다시 공개") {
            then("AC10 계획서 값을 안 보내면 계획서는 비공개로 남는다") { planStaysPrivate() }
            then("AC10 계획서 공개를 함께 보내면 공개된다") { planOpensWithPost() }
        }
    }

    private fun planned(flags: Map<String, Any?>): Scene {
        val host = api.user()
        return posts.made(host, flags, planUuid = api.personalPlan(host))
    }

    /** A public post with a public plan and a notice, turned private without naming the plan. */
    private fun turnedPrivate(): Scene {
        val scene = planned(PUBLIC + PLAN_PUBLIC)
        api.ok(api.put(scene.host, "/posts/${scene.post}/plan/notice", mapOf("content" to NOTICE)))
        val edited = api.ok(posts.edit(scene, PRIVATE))
        posts.isPublic(edited) shouldBe false
        withClue("$edited") { edited.path(IS_PLAN_PUBLIC).toString() shouldBe "false" }
        return scene
    }

    /** Statuses of the plan and the notice through both route families. */
    private fun reads(scene: Scene, viewer: User): List<Int> = RouteFamily.entries.flatMap { family ->
        listOf("plan", "plan/notice").map { api.get(viewer, "${family.of(scene)}/$it").status }
    }

    private fun planFlag(scene: Scene): String = posts.detail(scene).path(IS_PLAN_PUBLIC).toString()

    private fun planTurnsPrivate() {
        val scene = turnedPrivate()
        val stranger = api.user()

        planFlag(scene) shouldBe "false"
        reads(scene, stranger) shouldBe List(4) { FORBIDDEN }
        posts.detail(scene, stranger).path("plan").isNull shouldBe true
    }

    private fun membersKeepReading() {
        val scene = turnedPrivate()
        val member = scenes.member(scene)

        reads(scene, member) shouldBe List(4) { OK }
        val notice = api.ok(api.get(member, "/posts/${scene.post}/plan/notice"))
        notice.path("content").asText() shouldBe NOTICE
    }

    private fun startsPrivate() {
        val scene = planned(PRIVATE)

        planFlag(scene) shouldBe "false"
        reads(scene, api.user()) shouldBe List(4) { FORBIDDEN }
        planFlag(posts.made(flags = PRIVATE)) shouldBe "null"
    }

    private fun attachedLater() {
        val scene = posts.made(flags = PRIVATE)
        val plan = api.personalPlan(scene.host)

        api.ok(posts.edit(scene, mapOf("companion" to scenes.companionPart(plan))))

        posts.isPublic(posts.detail(scene)) shouldBe false
        planFlag(scene) shouldBe "false"
        reads(scene, api.user()) shouldBe List(4) { FORBIDDEN }
    }

    private fun shouldBeInvalid(reply: Reply) = api.shouldFail(reply, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE")

    private fun refusedCreate() {
        val host = api.user()

        listOf(null, api.personalPlan(host)).forEach { plan ->
            shouldBeInvalid(posts.create(host, PRIVATE + PLAN_PUBLIC, planUuid = plan))
        }

        api.count("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id) shouldBe 0L
        api.count("SELECT COUNT(*) FROM companion_member WHERE user_id = ?", host.id) shouldBe 0L
        api.ok(api.get(host, "/chat/rooms")).path("rooms").toList().shouldBeEmpty()
    }

    private fun refusedPublish() {
        val host = api.user()
        val drafts = listOf(scenes.draft(host), scenes.draft(host, planUuid = api.personalPlan(host)))

        drafts.forEach { draft ->
            shouldBeInvalid(posts.publish(draft, PRIVATE + PLAN_PUBLIC))
            api.postRow(draft.party)?.hidden shouldBe true
            api.get(host, "/posts/${draft.post}").status shouldBe HttpStatus.NOT_FOUND.value()
        }

        // The refused publish leaves the draft usable.
        api.ok(posts.publish(drafts.last(), PUBLIC + PLAN_PUBLIC))
    }

    private fun refusedEdit(bad: BadEdit) {
        val scene = if (bad.hasPlan) planned(bad.stored) else posts.made(flags = bad.stored)
        val before = scenes.snapshot(scene)

        shouldBeInvalid(posts.edit(scene, bad.sent))

        scenes.snapshot(scene) shouldBe before
    }

    private fun earlierRefusals() {
        val scene = planned(PUBLIC)
        val sent = PRIVATE + PLAN_PUBLIC
        posts.edit(scene, sent, by = scenes.member(scene)).status shouldBe FORBIDDEN
        posts.edit(scene.copy(post = scene.party), sent).status shouldBe HttpStatus.NOT_FOUND.value()

        api.complete(scene.host, scene.party)

        scenes.answer(posts.edit(scene, sent)) shouldBe Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED")
        posts.isPublic(posts.detail(scene)) shouldBe true
    }

    private fun planStaysPrivate() {
        val scene = turnedPrivate()

        val edited = api.ok(posts.edit(scene, PUBLIC))

        posts.isPublic(edited) shouldBe true
        planFlag(scene) shouldBe "false"
        reads(scene, api.user()) shouldBe List(4) { FORBIDDEN }
    }

    private fun planOpensWithPost() {
        val scene = turnedPrivate()
        val stranger = api.user()

        val edited = api.ok(posts.edit(scene, PUBLIC + PLAN_PUBLIC))

        posts.isPublic(edited) shouldBe true
        planFlag(scene) shouldBe "true"
        reads(scene, stranger) shouldBe List(4) { OK }
        posts.detail(scene, stranger).path("plan").isObject shouldBe true
    }

    private companion object {
        const val NOTICE = "집합은 10시"
        val OK = HttpStatus.OK.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val BAD_EDITS = listOf(
            BadEdit("공개 글에 비공개와 계획서 공개", PUBLIC, PRIVATE + PLAN_PUBLIC),
            BadEdit("계획서가 공개인 글에 비공개와 계획서 공개", PUBLIC + PLAN_PUBLIC, PRIVATE + PLAN_PUBLIC),
            BadEdit("비공개 글에 계획서 공개만", PRIVATE, PLAN_PUBLIC),
            BadEdit("비공개 글에 비공개와 계획서 공개", PRIVATE, PRIVATE + PLAN_PUBLIC),
            BadEdit("계획서 없는 공개 글에 비공개와 계획서 공개", PUBLIC, PRIVATE + PLAN_PUBLIC, hasPlan = false),
            BadEdit("계획서 없는 비공개 글에 계획서 공개만", PRIVATE, PLAN_PUBLIC, hasPlan = false),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/VisibilityOmittedAcceptanceTest.kt`
Cases: AC11, AC12, AC13
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.IS_PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.UNSET
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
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
import java.security.MessageDigest
import java.util.UUID

/**
 * Requests of an app that does not know the visibility: a create is public (AC11), an edit keeps the stored
 * value (AC12), and a create repeated with its idempotency key still finds its post (AC13).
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
class VisibilityOmittedAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    /** The two bodies the current app creates a post with, without the visibility. */
    private enum class Shape { ONE_REQUEST, TWO_STEPS }

    init {
        extensions(SpringExtension())

        Shape.entries.forEach { shape ->
            given("AC11 공개 여부가 없는 작성 요청 ($shape)") {
                then("AC11 $shape: 공개로 저장되고 라운지에 나온다") { storedAsPublic(shape) }
            }
            given("AC13 같은 멱등 키의 재시도 ($shape)") {
                then("AC13 $shape: 공개 여부가 없는 같은 본문이면 처음 만든 모집글이고 하나뿐이다") { replays(shape) }
                then("AC13 $shape: 공개 여부가 없는 본문의 해시는 이 칸이 생기기 전과 같다") { keepsHash(shape) }
                then("AC13 $shape: 공개 여부만 더한 본문이면 409이고 공개인 채다") { conflicts(shape, UNSET, PRIVATE) }
                then("AC13 $shape: 공개 여부만 바꾼 본문이면 409이고 비공개인 채다") { conflicts(shape, PRIVATE, PUBLIC) }
            }
        }
        given("AC12 비공개 모집글에 공개 여부 없이 보낸 수정") {
            then("AC12 다른 칸만 바뀌고 비공개로 남는다") { staysPrivate() }
            then("AC12 일정과 정원을 함께 고쳐도 비공개로 남는다") { staysPrivateWithCompanion() }
            then("AC12 옛 이름 변경에도 비공개로 남는다") { staysPrivateOnRename() }
        }
    }

    private fun body(shape: Shape, host: User): Map<String, Any?> = when (shape) {
        Shape.ONE_REQUEST -> scenes.createBody(scenes.companionPart())
        Shape.TWO_STEPS -> api.postBody(scenes.draft(host).party)
    }

    private fun send(host: User, body: Map<String, Any?>, key: String? = null): Reply =
        api.post(host, "/posts", body, key)

    private fun storedAsPublic(shape: Shape) {
        val host = api.user()

        val created = api.ok(send(host, body(shape, host)))

        posts.isPublic(created) shouldBe true
        val post = created.path("uuid").asText()
        posts.isPublic(api.ok(api.get(api.user(), "/posts/$post"))) shouldBe true
        posts.lounge.walk(emptyList()) shouldContain post
    }

    private fun postsOf(host: User): Long = api.count("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id)

    private fun replays(shape: Shape) {
        val host = api.user()
        val body = body(shape, host)
        val key = UUID.randomUUID().toString()

        val answers = List(2) { api.ok(send(host, body, key)) }

        answers.map { it.path("uuid").asText() }.toSet().size shouldBe 1
        postsOf(host) shouldBe 1L
    }

    private fun keepsHash(shape: Shape) {
        val host = api.user()
        val body = body(shape, host)
        val key = UUID.randomUUID().toString()

        api.ok(send(host, body, key))

        val stored = api.jdbc.queryForObject(
            "SELECT request_hash FROM idempotency_key WHERE idempotency_key = ?", String::class.java, key,
        )
        stored shouldBe hashWithoutVisibility(body)
    }

    /** The hash a server without the new field records: SHA-256 of the serialized request. */
    private fun hashWithoutVisibility(body: Map<String, Any?>): String {
        val mapper = context.getBean(ObjectMapper::class.java)
        val request = mapper.readValue(mapper.writeValueAsString(body), CreatePostRequest::class.java)
        val serialized = mapper.readTree(mapper.writeValueAsString(request)) as ObjectNode
        serialized.remove(IS_PUBLIC)
        val digest = MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(serialized))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun conflicts(shape: Shape, first: Map<String, Any?>, second: Map<String, Any?>) {
        val host = api.user()
        val body = body(shape, host)
        val key = UUID.randomUUID().toString()
        val post = api.ok(send(host, body + first, key)).path("uuid").asText()

        api.shouldFail(send(host, body + second, key), HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED")

        postsOf(host) shouldBe 1L
        posts.isPublic(api.ok(api.get(host, "/posts/$post"))) shouldBe (first != PRIVATE)
    }

    private fun shouldBePrivate(scene: Scene) {
        posts.isPublic(posts.detail(scene)) shouldBe false
        posts.lounge.walk(emptyList()) shouldNotContain scene.post.toString()
    }

    private fun staysPrivate() {
        val scene = posts.made(flags = PRIVATE)

        val edited = api.ok(posts.edit(scene, mapOf("title" to "바뀐 제목")))

        posts.isPublic(edited) shouldBe false
        posts.detail(scene).path("title").asText() shouldBe "바뀐 제목"
        shouldBePrivate(scene)
    }

    private fun staysPrivateWithCompanion() {
        val scene = posts.made(flags = PRIVATE)
        val companion = scenes.companionPart(daysAhead = 5) + ("capacity" to 7)

        api.ok(posts.edit(scene, mapOf("companion" to companion)))

        posts.detail(scene).path("capacity").asInt() shouldBe 7
        shouldBePrivate(scene)
    }

    private fun staysPrivateOnRename() {
        val scene = posts.made(flags = PRIVATE)

        api.ok(api.patch(scene.host, "/parties/${scene.party}", mapOf("name" to "새이름")))

        posts.detail(scene).path("title").asText() shouldBe "새이름"
        shouldBePrivate(scene)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/PostStatusRouteAcceptanceTest.kt`
Cases: AC14, AC15, AC16, AC17
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Push
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.AUTO_REJECTED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.CLOSED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.STATUSES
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
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * PATCH /posts/{uuid}/status with its three values: back and forth while recruiting (AC14), completing as the
 * old route does (AC15), what a completed post still answers (AC16), and who may change anything (AC17).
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
class PostStatusRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    private enum class Way { STATUS_ROUTE, OLD_COMPLETE }

    /** An automatic rejection push without the ids that differ from one companion to the next. */
    private data class Notice(val title: String, val body: String, val dataKeys: Set<String>, val keyForm: String)

    private data class RoomNotice(
        val keys: Set<String>,
        val ownParty: Boolean,
        val ownPost: Boolean,
        val byHost: Boolean,
    )

    private data class Ending(
        val status: String,
        val postStatus: String,
        val progress: String,
        val applications: List<String?>,
        val notices: List<List<Notice>>,
        val bystanderNotices: Int,
        val room: RoomNotice,
    )

    init {
        extensions(SpringExtension())

        given("AC14 모집 중과 모집 마감 사이의 상태 변경") {
            listOf(PUBLIC, PRIVATE).forEach { flags ->
                then("AC14 $flags 글: 보낸 상태로 바뀌고 공개 여부는 그대로다") { movesBetween(flags) }
            }
            then("AC14 없는 상태 이름은 400이고 아무것도 안 바뀐다") { unknownStatus() }
        }
        listOf(0, 2).forEach { pending ->
            given("AC15 대기 신청 ${pending}건인 모집글에 완료를 보냄") {
                then("AC15 대기 ${pending}건: 상태, 자동 거절, 알림, 채팅방 알림이 옛 완료와 같다") { completesAsOldRoute(pending) }
            }
        }
        given("AC15 모집 마감인 모집글에 완료를 보냄") {
            then("AC15 완료가 되고 공개 여부는 그대로다") { completesClosed() }
        }
        Way.entries.forEach { way ->
            given("AC16 완료된 모집글 ($way)") {
                then("AC16 $way: 완료를 다시 보내면 성공이고 알림이 다시 가지 않는다") { retries(way) }
                then("AC16 $way: 모집 중, 모집 마감, 공개 여부 수정은 409이고 아무것도 안 바뀐다") { refusesChanges(way) }
            }
        }
        given("AC17 호스트가 아닌 사람") {
            then("AC17 상태와 공개 여부 변경이 모두 403이고 아무것도 안 바뀐다") { onlyHost() }
            then("AC17 완료된 모집글에서도 403이 먼저다") { onlyHostWhenCompleted() }
        }
        given("AC17 없는 모집글과 숨은 초안") {
            then("AC17 완료를 보내면 404이고 초안은 그대로다") { notFound() }
        }
    }

    private fun shouldShow(node: JsonNode, status: String, postStatus: String) {
        withClue("$node") {
            node.path("status").asText() shouldBe status
            node.path("postStatus").asText() shouldBe postStatus
        }
    }

    private fun movesBetween(flags: Map<String, Any?>) {
        val scene = posts.made(flags = flags)
        shouldShow(posts.detail(scene), RECRUITING, RECRUITING)

        listOf(CLOSED, CLOSED, RECRUITING, RECRUITING, CLOSED).forEach { status ->
            val changed = posts.setStatus(scene, status)

            withClue(changed.body) { changed.status shouldBe HttpStatus.OK.value() }
            changed.json.path("uuid").asText() shouldBe scene.post.toString()
            changed.json.path("status").asText() shouldBe status
            val shown = posts.detail(scene)
            shouldShow(shown, status, status)
            posts.isPublic(shown) shouldBe (flags == PUBLIC)
        }
    }

    private fun unknownStatus() {
        val scene = posts.made()
        val before = scenes.snapshot(scene)

        listOf("ONGOING", "CLOSED", "").forEach { status ->
            withClue(status) { posts.setStatus(scene, status).status shouldBe HttpStatus.BAD_REQUEST.value() }
        }

        scenes.snapshot(scene) shouldBe before
    }

    private fun finish(way: Way, scene: Scene): Reply = when (way) {
        Way.STATUS_ROUTE -> posts.setStatus(scene, COMPLETED)
        Way.OLD_COMPLETE -> scenes.complete(OLD, scene)
    }

    private fun completesAsOldRoute(pending: Int) {
        val seen = ending(Way.STATUS_ROUTE, pending)

        seen.status shouldBe COMPLETED
        seen.postStatus shouldBe CLOSED
        seen.progress shouldBe "COMPLETED"
        seen.applications shouldBe List(pending) { "REJECTED" }
        seen.notices.map { it.size } shouldBe List(pending) { 1 }
        seen.bystanderNotices shouldBe 0
        seen shouldBe ending(Way.OLD_COMPLETE, pending)
    }

    private fun ending(way: Way, pending: Int): Ending {
        val scene = posts.made()
        val member = scenes.member(scene)
        val applicants = List(pending) { scenes.applicant(scene) }
        posts.watch(scene, member).use { socket ->
            val reply = finish(way, scene)
            api.ok(reply)
            if (way == Way.STATUS_ROUTE) reply.json.path("status").asText() shouldBe COMPLETED
            val event = socket.awaitBody { it.path("type").asText() == ROOM_COMPLETED }
            val shown = posts.detail(scene)
            return Ending(
                shown.path("status").asText(), shown.path("postStatus").asText(), scenes.progress(scene),
                applicants.map { scenes.applicationStatus(it, scene) },
                applicants.map { user -> scenes.pushes(user, AUTO_REJECTED).map { noticeOf(it, scene, user) } },
                listOf(scene.host, member).sumOf { scenes.pushes(it, AUTO_REJECTED).size },
                roomNoticeOf(event, scene),
            )
        }
    }

    private fun noticeOf(push: Push, scene: Scene, user: User): Notice {
        val form = push.dedupKey.replace(scene.party.toString(), "party").replace(user.uuid.toString(), "user")
        return Notice(push.title, push.body, scenes.keys(push.data), form.substringBeforeLast(":"))
    }

    private fun roomNoticeOf(event: JsonNode, scene: Scene): RoomNotice = RoomNotice(
        scenes.keys(event),
        event.path("partyUuid").asText() == scene.party.toString(),
        event.path("postUuid").asText() == scene.post.toString(),
        event.path("actorUserUuid").asText() == scene.host.uuid.toString(),
    )

    private fun completesClosed() {
        val scene = posts.made(flags = PRIVATE)
        api.ok(posts.setStatus(scene, CLOSED))

        val reply = posts.setStatus(scene, COMPLETED)

        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
        val shown = posts.detail(scene)
        shouldShow(shown, COMPLETED, CLOSED)
        posts.isPublic(shown) shouldBe false
    }

    private fun retries(way: Way) {
        val scene = posts.made()
        val leaver = scenes.member(scene)
        val applicant = scenes.applicant(scene)
        posts.watch(scene, scene.host).use { socket ->
            api.ok(finish(way, scene))
            val before = scenes.snapshot(scene)

            val again = posts.setStatus(scene, COMPLETED)

            withClue(again.body) { again.status shouldBe HttpStatus.OK.value() }
            again.json.path("status").asText() shouldBe COMPLETED
            scenes.complete(OLD, scene).status shouldBe HttpStatus.NO_CONTENT.value()
            scenes.snapshot(scene) shouldBe before
            scenes.pushes(applicant, AUTO_REJECTED).size shouldBe 1
            // Leaving a completed companion is allowed and marks the end of what the room was told.
            api.ok(scenes.leave(NEW, scene, leaver))
            val told = posts.eventsBefore(socket, "MEMBER_LEFT")
            told.count { it.path("type").asText() == ROOM_COMPLETED } shouldBe 1
        }
    }

    private fun refusesChanges(way: Way) {
        val scene = posts.made(flags = PRIVATE)
        api.ok(finish(way, scene))
        val before = scenes.snapshot(scene)

        val replies = listOf(
            posts.setStatus(scene, RECRUITING), posts.setStatus(scene, CLOSED),
            posts.edit(scene, PUBLIC), posts.edit(scene, PRIVATE),
        )

        replies.map { scenes.answer(it) } shouldBe
            List(replies.size) { Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED") }
        scenes.snapshot(scene) shouldBe before
        shouldShow(posts.detail(scene), COMPLETED, CLOSED)
    }

    private fun writes(scene: Scene, by: User): List<Int> =
        STATUSES.map { posts.setStatus(scene, it, by).status } +
            listOf(PRIVATE, PUBLIC).map { posts.edit(scene, it, by).status }

    private fun onlyHost() {
        val scene = posts.made()
        val applicant = scenes.applicant(scene)
        val callers = listOf(scenes.member(scene), applicant, api.user())
        val before = scenes.snapshot(scene)

        callers.forEach { caller -> writes(scene, caller) shouldBe List(5) { FORBIDDEN } }

        scenes.snapshot(scene) shouldBe before
        scenes.applicationStatus(applicant, scene) shouldBe "PENDING"
        scenes.pushes(applicant, AUTO_REJECTED).size shouldBe 0
    }

    private fun onlyHostWhenCompleted() {
        val scene = posts.made()
        val member = scenes.member(scene)
        api.complete(scene.host, scene.party)

        listOf(member, api.user()).forEach { caller -> writes(scene, caller) shouldBe List(5) { FORBIDDEN } }
    }

    private fun notFound() {
        val draft = scenes.draft()
        val unknown = draft.copy(post = draft.party)

        listOf(draft, unknown).forEach {
            posts.setStatus(it, COMPLETED).status shouldBe HttpStatus.NOT_FOUND.value()
        }

        scenes.progress(draft) shouldBe "PLANNING"
    }

    private companion object {
        const val ROOM_COMPLETED = "PARTY_COMPLETED"
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/CurrentAppAcceptanceTest.kt`
Cases: AC18, AC24
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.CLOSED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.JsonNode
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

/**
 * The app in use today: after its completion request the old values stay and only the new keys tell the
 * completion (AC18), and each of its requests gets the same status code and keys, with new keys added (AC24).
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
class CurrentAppAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    init {
        extensions(SpringExtension())

        RouteFamily.entries.forEach { family ->
            given("AC18 완료 요청으로 완료한 모집글 ($family)") {
                then("AC18 $family: 모집글 상세와 목록의 새 칸은 완료, 지금 칸은 모집 마감이다") { postsAfterCompletion(family) }
                then("AC18 $family: 내 동행 목록의 새 칸은 완료이고 지금 칸은 그대로다") { companionsAfterCompletion(family) }
                then("AC18 $family: 옛 파티 응답의 값과 키가 그대로다") { partiesAfterCompletion(family) }
            }
        }
        given("AC24 지금 앱의 작성") {
            then("AC24 옛 2단계 작성은 201과 200이고 지금 칸에 새 칸만 더해진다") { twoStepCreate() }
            then("AC24 한 번에 작성은 200이고 지금 칸에 새 칸만 더해진다") { oneRequestCreate() }
        }
        given("AC24 지금 앱의 수정과 상태 변경") {
            then("AC24 수정은 200이고 지금 칸에 새 칸만 더해진다") { edit() }
            then("AC24 상태 변경은 200이고 응답 칸이 그대로다") { status() }
        }
        given("AC24 지금 앱의 조회") {
            then("AC24 상세와 목록은 200이고 지금 칸의 값이 그대로이며 새 칸만 더해진다") { reads() }
        }
        given("AC24 지금 앱의 신청, 완료, 공지") {
            then("AC24 신청 201, 승인과 완료 204, 완료 뒤 신청 409다") { joinAndComplete() }
            then("AC24 멤버의 공지 조회는 200, 계획서가 비공개면 비멤버는 403이다") { notice() }
        }
    }

    private fun completed(family: RouteFamily): Scene {
        val scene = scenes.listed()
        scenes.complete(family, scene).status shouldBe HttpStatus.NO_CONTENT.value()
        return scene
    }

    private fun postsAfterCompletion(family: RouteFamily) {
        val tag = posts.lounge.tag()
        val scene = scenes.publish(scenes.draft(), tag)
        scenes.complete(family, scene).status shouldBe HttpStatus.NO_CONTENT.value()

        val shown = listOf(
            posts.detail(scene),
            posts.detail(scene, api.user()),
            api.items(posts.lounge.page(listOf("keyword" to tag), 0, BIG_PAGE)).single(),
            api.items(api.ok(api.get(api.user(), "/posts/author/${scene.host.uuid}"))).single(),
            api.items(api.ok(api.get(scene.host, "/users/me/posts"))).single(),
        )

        api.texts(shown, "status") shouldBe List(shown.size) { COMPLETED }
        api.texts(shown, "postStatus") shouldBe List(shown.size) { CLOSED }
    }

    private fun companionsAfterCompletion(family: RouteFamily) {
        val scene = completed(family)

        val mine = api.items(api.ok(api.get(scene.host, "/users/me/companions"))).single()

        mine.path("status").asText() shouldBe COMPLETED
        mine.path("progressStatus").asText() shouldBe "COMPLETED"
        mine.path("recruitmentStatus").asText() shouldBe "CLOSED"
    }

    private fun partiesAfterCompletion(family: RouteFamily) {
        val scene = completed(family)
        val admin = api.user(Role.ADMIN)

        val mine = api.items(api.ok(api.get(scene.host, "/users/me/parties"))).single()
        val single = api.ok(api.get(admin, "/parties/${scene.party}"))
        val ofUser = api.items(api.ok(api.get(admin, "/parties/user/${scene.host.uuid}"))).single()

        scenes.keys(mine) shouldBe MY_PARTY_KEYS
        listOf(single, ofUser).forEach { scenes.keys(it) shouldBe PARTY_KEYS }
        listOf(mine, single, ofUser).forEach {
            it.path("progressStatus").asText() shouldBe "COMPLETED"
            it.path("recruitmentStatus").asText() shouldBe "CLOSED"
        }
    }

    private fun shouldAnswer(reply: Reply, status: HttpStatus): JsonNode {
        withClue(reply.body) { reply.status shouldBe status.value() }
        return reply.json
    }

    private fun twoStepCreate() {
        val host = api.user()
        val party = shouldAnswer(api.post(host, "/parties", api.partyBody()), HttpStatus.CREATED)
        party.path("progressStatus").asText() shouldBe "PLANNING"
        party.path("recruitmentStatus").asText() shouldBe "OPEN"

        val created = shouldAnswer(api.publish(host, api.uuidOf(party, "uuid")), HttpStatus.OK)

        scenes.keys(created) shouldBe CREATE_KEYS + NEW_KEYS
        created.path("postStatus").asText() shouldBe RECRUITING
        created.path("title").asText() shouldBe LegacyApi.POST_TITLE
    }

    private fun oneRequestCreate() {
        val created = shouldAnswer(scenes.create(api.user(), scenes.companionPart()), HttpStatus.OK)

        scenes.keys(created) shouldBe CREATE_KEYS + NEW_KEYS
        created.path("postStatus").asText() shouldBe RECRUITING
        created.path("capacity").asInt() shouldBe LegacyApi.CAPACITY
    }

    private fun edit() {
        val scene = scenes.listed()

        val edited = shouldAnswer(api.put(scene.host, "/posts/${scene.post}", api.editBody()), HttpStatus.OK)

        scenes.keys(edited) shouldBe EDIT_KEYS + NEW_KEYS
        edited.path("title").asText() shouldBe "수정"
        edited.path("content").asText() shouldBe "수정 내용"
        edited.path("postStatus").asText() shouldBe RECRUITING
    }

    private fun status() {
        val scene = scenes.listed()

        listOf(CLOSED, RECRUITING).forEach { status ->
            val changed = shouldAnswer(posts.setStatus(scene, status), HttpStatus.OK)

            scenes.keys(changed) shouldBe setOf("uuid", "status")
            changed.path("status").asText() shouldBe status
            posts.detail(scene).path("postStatus").asText() shouldBe status
        }
    }

    private fun reads() {
        val tag = posts.lounge.tag()
        val scene = scenes.publish(scenes.draft(), tag)

        val detail = shouldAnswer(api.get(api.user(), "/posts/${scene.post}"), HttpStatus.OK)
        val listed = api.items(posts.lounge.page(listOf("keyword" to tag), 0, BIG_PAGE)).single()

        listOf(detail, listed).forEach { post ->
            scenes.keys(post) shouldBe GET_KEYS + NEW_KEYS
            post.path("title").asText() shouldBe tag
            post.path("content").asText() shouldBe LegacyApi.POST_CONTENT
            post.path("postStatus").asText() shouldBe RECRUITING
            post.path("partyUuid").asText() shouldBe scene.party.toString()
            post.path("authorUuid").asText() shouldBe scene.host.uuid.toString()
            post.path("joined").asInt() shouldBe 1
            post.path("isPlanPublic").isNull shouldBe true
        }
    }

    private fun joinAndComplete() {
        RouteFamily.entries.forEach { family ->
            val scene = scenes.listed()
            val applicant = api.user()

            shouldAnswer(scenes.request(family, scene, applicant), HttpStatus.CREATED)
            shouldAnswer(scenes.decide(family, scene, applicant, "approve"), HttpStatus.NO_CONTENT)
            shouldAnswer(scenes.complete(family, scene), HttpStatus.NO_CONTENT)
            api.shouldFail(scenes.request(family, scene, api.user()), HttpStatus.CONFLICT, "PARTY_COMPLETED")
        }
    }

    private fun notice() {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host), isPlanPublic = false)
        val member = scenes.member(scene)
        val content = mapOf("content" to "집합은 10시")
        val keys = mapOf(
            OLD to setOf("partyUuid", "content"), NEW to setOf("postUuid", "content", "noticeUpdatedAt"),
        )

        keys.forEach { (family, expected) ->
            val path = "${family.of(scene)}/plan/notice"
            scenes.keys(shouldAnswer(api.put(host, path, content), HttpStatus.OK)) shouldBe expected
            scenes.keys(shouldAnswer(api.get(member, path), HttpStatus.OK)) shouldBe expected
            shouldAnswer(api.get(api.user(), path), HttpStatus.FORBIDDEN)
        }
    }

    private companion object {
        val NEW_KEYS = setOf("isPublic", "status")
        val EDIT_KEYS = setOf(
            "uuid", "title", "content", "createdAt", "lastEditedAt", "postStatus", "authorUuid", "isInstant",
            "itinStart", "itinFinish", "location", "region", "place", "tourContentId", "capacity", "joined",
            "companionSpec", "partyName", "planUuid", "isPlanPublic",
        )
        val CREATE_KEYS = EDIT_KEYS + "chatRoom"
        val GET_KEYS = EDIT_KEYS + setOf("views", "author", "partyUuid", "plan", "myApplicationStatus")
        val PARTY_KEYS = setOf(
            "uuid", "itinStart", "itinFinish", "destination", "region", "place", "tourContentId", "joined",
            "capacity", "name", "createdAt", "lastEditedAt", "progressStatus", "recruitmentStatus", "planUuid",
            "imageState",
        )
        val MY_PARTY_KEYS = setOf(
            "partyUuid", "roomUuid", "name", "destination", "region", "place", "tourContentId", "itinStart",
            "itinFinish", "joined", "capacity", "progressStatus", "recruitmentStatus", "role", "appliedAt",
            "joinedAt", "createdAt", "lastEditedAt", "planUuid",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/PublicPlanNoticeAcceptanceTest.kt`
Cases: AC19, AC20
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.FIRST
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.NO_NOTICE
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.SECOND
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.UPDATED_AT
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeView
import com.dogGetDrunk.meetjyou.user.User
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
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

/** The notice inside a plan is read by whoever may read the plan (AC19) and by nobody else (AC20). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class PublicPlanNoticeAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val board by lazy { NoticeBoard(context) }
    private val scenes: CompanionScenes get() = board.scenes
    private val api get() = board.api

    init {
        extensions(SpringExtension())

        listOf(false, true).forEach { completed ->
            given("AC19 계획서를 공개한 모집글의 공지 (완료 $completed)") {
                then("AC19 완료 $completed: 비멤버와 신청자가 내용과 수정 시각을 보고 옛 주소로는 내용만 본다") {
                    outsidersRead(completed)
                }
                then("AC19 완료 $completed: 공지가 없으면 내용과 수정 시각이 모두 null이다") { outsidersReadNothing(completed) }
            }
        }
        given("AC20 계획서가 비공개인 모집글의 공지") {
            then("AC20 비멤버의 조회는 두 주소 모두 403이다") { privatePlan() }
            then("AC20 아직 모집글이 없는 초안의 공지도 비멤버에게 403이다") { draftPlan() }
        }
        given("AC20 계획서가 없는 모집글의 공지") {
            then("AC20 비멤버와 호스트의 조회가 두 주소 모두 404다") { withoutPlan() }
        }
        given("AC20 비멤버의 공지 수정") {
            then("AC20 계획서가 공개여도 두 주소 모두 403이고 공지와 시각이 그대로다") { outsidersCannotWrite() }
        }
    }

    private fun planned(isPlanPublic: Boolean): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host), isPlanPublic = isPlanPublic)
    }

    private fun statuses(scene: Scene, user: User): List<Int> =
        RouteFamily.entries.map { api.get(user, "${it.of(scene)}/plan/notice").status }

    /** The new route shows [expected]; the old one the same text and no time. */
    private fun shouldRead(scene: Scene, user: User, expected: NoticeView) {
        board.seen(scene, user) shouldBe expected
        val old = board.read(OLD, scene, user)
        scenes.keys(old) shouldBe setOf("partyUuid", "content")
        old.path("content").textValue() shouldBe expected.content
        old.has(UPDATED_AT) shouldBe false
    }

    private fun outsidersRead(completed: Boolean) {
        val scene = planned(isPlanPublic = true)
        val applicant = scenes.applicant(scene)
        val time = board.written(scene, FIRST)
        if (completed) api.complete(scene.host, scene.party)

        listOf(api.user(), applicant).forEach { shouldRead(scene, it, NoticeView(FIRST, time)) }
    }

    private fun outsidersReadNothing(completed: Boolean) {
        val neverWritten = planned(isPlanPublic = true)
        val cleared = planned(isPlanPublic = true)
        board.written(cleared, FIRST)
        api.ok(board.write(cleared, null))

        listOf(neverWritten, cleared).forEach { scene ->
            if (completed) api.complete(scene.host, scene.party)
            shouldRead(scene, api.user(), NO_NOTICE)
        }
    }

    private fun privatePlan() {
        val scene = planned(isPlanPublic = false)
        val member = scenes.member(scene)
        val time = board.written(scene, FIRST)

        statuses(scene, api.user()) shouldBe List(2) { FORBIDDEN }
        shouldRead(scene, member, NoticeView(FIRST, time))
        api.complete(scene.host, scene.party)
        statuses(scene, api.user()) shouldBe List(2) { FORBIDDEN }
    }

    private fun draftPlan() {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))

        api.get(api.user(), "/parties/${draft.party}/plan/notice").status shouldBe FORBIDDEN
    }

    private fun withoutPlan() {
        val scene = scenes.listed()

        listOf(api.user(), scene.host).forEach {
            statuses(scene, it) shouldBe List(2) { HttpStatus.NOT_FOUND.value() }
        }
    }

    private fun outsidersCannotWrite() {
        val scene = planned(isPlanPublic = true)
        val time = board.written(scene, FIRST)

        listOf(NEW, OLD).forEach { family ->
            board.write(scene, SECOND, family, by = api.user()).status shouldBe FORBIDDEN
        }

        board.seen(scene) shouldBe NoticeView(FIRST, time)
    }

    private companion object {
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/OldStatusSortAcceptanceTest.kt`
Cases: AC23, AC24
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.CLOSED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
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
 * Lists sorted by the old names of the completion and the recruitment status, with recruiting, closed and
 * completed companions mixed (AC23). Every request adds the start date as a second order, which shows that
 * closed and completed companions still count as equal when sorted by recruitment.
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
class OldStatusSortAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    /** One list; {user} stands for the host's uuid and {tag} for the title of the shelf's posts. */
    private class Listed(
        val name: String,
        val path: String,
        val key: String,
        val prefix: String,
        val adminOnly: Boolean = false,
    )

    private class Shelf(val host: User, val tag: String, val labels: Map<String, String>)

    init {
        extensions(SpringExtension())

        (POST_LISTS + COMPANION_LISTS).forEach { list ->
            given("AC23 ${list.name}") {
                OLD_ORDERS.forEach { (sort, expected) ->
                    then("AC23 ${list.name} 정렬 '$sort': 지금과 같은 순서다") {
                        sorted(list, "${list.prefix}$sort") shouldBe expected
                    }
                }
            }
        }
        POST_LISTS.forEach { list ->
            given("AC23 ${list.name}의 모집글 칸 이름 정렬") {
                POST_ORDERS.forEach { (sort, expected) ->
                    then("AC23 ${list.name} 정렬 '$sort': 지금과 같은 순서다") { sorted(list, sort) shouldBe expected }
                }
            }
        }
        given("AC24 완료된 모집글이 섞인 마감 임박 순") {
            then("AC24 완료된 글은 모집 마감 글과 함께 뒤에 나온다") { deadline() }
        }
    }

    /** Five companions of one host, made in an order no expected result has. */
    private fun shelf(): Shelf {
        val host = api.user()
        val tag = posts.lounge.tag()
        val made: List<Pair<String, Scene>> = STAGES.map { (label, day, status) ->
            val scene = scenes.publish(scenes.draft(host, daysAhead = day), tag)
            if (status != RECRUITING) posts.bring(scene, status)
            label to scene
        }
        val labels = made.flatMap { (label, scene) ->
            listOf(scene.party.toString() to label, scene.post.toString() to label)
        }
        return Shelf(host, tag, labels.toMap())
    }

    private fun sorted(list: Listed, sort: String): List<String> {
        val shelf = shelf()
        val caller = if (list.adminOnly) api.user(Role.ADMIN) else shelf.host
        val path = list.path.replace("{user}", shelf.host.uuid.toString()).replace("{tag}", shelf.tag)
        val query = "size=$BIG_PAGE&sort=$sort&sort=${list.prefix}itinStart,asc"
        return walk(caller, "$path$query", list.key).mapNotNull { shelf.labels[it] }
    }

    private fun walk(caller: User, path: String, key: String): List<String> {
        val seen = mutableListOf<String>()
        var number = 0
        do {
            val page = api.texts(api.items(api.ok(api.get(caller, "$path&page=$number"))), key)
            seen += page
            number++
        } while (page.size == BIG_PAGE)
        return seen
    }

    private fun deadline() {
        val shelf = shelf()

        val seen = walk(shelf.host, "/posts?keyword=${shelf.tag}&size=$BIG_PAGE&sort=deadline", "uuid")

        seen.map { shelf.labels[it] } shouldBe listOf(OPEN_4, OPEN_5, DONE_6, CLOSED_3, DONE_2)
    }

    private companion object {
        const val DONE_2 = "완료 2일 뒤"
        const val CLOSED_3 = "마감 3일 뒤"
        const val OPEN_4 = "모집 4일 뒤"
        const val OPEN_5 = "모집 5일 뒤"
        const val DONE_6 = "완료 6일 뒤"
        val STAGES = listOf(
            Triple(OPEN_5, 5L, RECRUITING), Triple(DONE_2, 2L, COMPLETED), Triple(CLOSED_3, 3L, CLOSED),
            Triple(DONE_6, 6L, COMPLETED), Triple(OPEN_4, 4L, RECRUITING),
        )
        val COMPLETED_FIRST = listOf(DONE_2, DONE_6, CLOSED_3, OPEN_4, OPEN_5)
        val COMPLETED_LAST = listOf(CLOSED_3, OPEN_4, OPEN_5, DONE_2, DONE_6)
        val CLOSED_FIRST = listOf(DONE_2, CLOSED_3, DONE_6, OPEN_4, OPEN_5)
        val OPEN_FIRST = listOf(OPEN_4, OPEN_5, DONE_2, CLOSED_3, DONE_6)

        // COMPLETED sorts before PLANNING, and CLOSED before OPEN.
        val OLD_ORDERS = mapOf(
            "progressStatus,asc" to COMPLETED_FIRST, "progressStatus,desc" to COMPLETED_LAST,
            "recruitmentStatus,asc" to CLOSED_FIRST, "recruitmentStatus,desc" to OPEN_FIRST,
        )

        // The post's own column holds RECRUITING, which sorts before RECRUITMENT_COMPLETED.
        val POST_ORDERS = mapOf(
            "progressStatus,asc" to COMPLETED_FIRST, "progressStatus,desc" to COMPLETED_LAST,
            "status,asc" to OPEN_FIRST, "status,desc" to CLOSED_FIRST,
        )
        val POST_LISTS = listOf(
            Listed("라운지 목록", "/posts?", "uuid", "party."),
            Listed("라운지 검색", "/posts?keyword={tag}&", "uuid", "party."),
            Listed("작성자별 목록", "/posts/author/{user}?", "uuid", "party."),
            Listed("내 모집글", "/users/me/posts?", "uuid", "party."),
        )
        val COMPANION_LISTS = listOf(
            Listed("내 파티 목록", "/users/me/parties?", "partyUuid", "party."),
            Listed("내 동행 목록", "/users/me/companions?", "postUuid", "party."),
            Listed("사용자별 파티 목록", "/parties/user/{user}?", "uuid", "party.", adminOnly = true),
            Listed("사용자별 동행 목록", "/admin/users/{user}/companions?", "postUuid", "party.", adminOnly = true),
            Listed("관리자 파티 목록", "/parties?", "uuid", "", adminOnly = true),
            Listed("관리자 동행 목록", "/admin/companions?", "postUuid", "", adminOnly = true),
        )
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/visibility/PostVisibilityAcceptanceDockerTest.kt`
Cases: AC2, AC3, AC22, AC23
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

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
import io.kotest.matchers.collections.shouldNotContain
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
 * Visibility and the single status on a Flyway-migrated MySQL: private posts stay out of the lounge (AC2,
 * AC3), a completion overlapping another status change is never undone (AC22), and the old sort names keep
 * their order (AC23). H2 builds its schema from the entities and is READ COMMITTED, so it shows neither the
 * migrated columns nor the race.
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
class PostVisibilityAcceptanceDockerTest : BehaviorSpec() {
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

    /** How the completion and the other status change are made to overlap. */
    private enum class Order { FREE, COMPLETION_QUEUED_FIRST, CHANGE_QUEUED_FIRST }

    private enum class Completion { STATUS_ROUTE, NEW_ROUTE, OLD_ROUTE }

    init {
        extensions(SpringExtension())

        given("AC2 MySQL의 라운지 목록과 비공개 모집글") {
            CONDITIONS.forEach { condition ->
                then("AC2 '$condition': 공개 글만 나오고 전체 건수에도 공개 글만 들어간다") { leftOut(condition) }
            }
        }
        given("AC3 MySQL에서 공개 여부 수정") {
            then("AC3 공개하면 나오고 비공개로 바꾸면 사라진다") { switches() }
        }
        Order.entries.forEach { order ->
            Completion.entries.forEach { completion ->
                given("AC22 완료와 다른 상태 변경이 겹치면 ($order, $completion)") {
                    listOf(RECRUITING, CLOSED).forEach { rival ->
                        then("AC22 $order, $completion, $rival: 완료가 되돌아가지 않는다") {
                            repeat(ROUNDS) { completionWins(order, completion, rival) }
                        }
                    }
                }
            }
        }
        given("AC23 MySQL에서 옛 이름 정렬") {
            SORTS.forEach { (sort, expected) ->
                then("AC23 '$sort': 지금과 같은 순서다") { oldOrder(sort, expected) }
            }
        }
    }

    private fun tag(): String = List(TAG_LENGTH) { ('a'..'z').random() }.joinToString("")

    private fun user(): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag))
    }

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null): Reply {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        val response = rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
        val text = response.body
        val json = text?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        return Reply(response.statusCode.value(), text, json ?: mapper.createObjectNode())
    }

    private fun ok(reply: Reply): JsonNode {
        withClue(reply.toString()) { reply.success shouldBe true }
        return reply.json
    }

    private fun write(title: String, isPublic: Boolean, daysAhead: Long = 2, host: User = user()): Scene {
        val start = Instant.now().plus(daysAhead, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val companion = mapOf(
            "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(2, ChronoUnit.DAYS).toString(), "location" to "Seoul",
        )
        val body = mapOf(
            "title" to title, "content" to "본문", "isInstant" to false, "isPublic" to isPublic,
            "companion" to companion,
        )
        val created = ok(call(host, HttpMethod.POST, "/posts", body))
        val post = created.path("uuid").asText()
        val id = jdbc.queryForObject("SELECT id FROM post WHERE uuid = ?", Long::class.java, post) ?: error("no post row")
        return Scene(host, created.path("chatRoom").path("partyUuid").asText(), post, id)
    }

    private fun page(query: String, user: User = user()): JsonNode = ok(call(user, HttpMethod.GET, "/posts?$query"))

    private fun uuids(page: JsonNode, key: String = "uuid"): List<String> =
        page.path("content").map { it.path(key).asText() }

    private fun total(query: String): Long {
        val page = page("$query&size=1")
        return (page.get("totalElements") ?: page.path("page").path("totalElements")).asLong()
    }

    private fun leftOut(condition: String) {
        val tag = tag()
        val query = condition.replace(TAG_SLOT, tag)
        val before = total(query)
        val listed = write(tag, isPublic = true)
        val unlisted = write(tag, isPublic = false)

        val seen = uuids(page("$query&size=$BIG_PAGE"))

        seen shouldContain listed.post
        seen shouldNotContain unlisted.post
        total(query) shouldBe before + 1
    }

    private fun switches() {
        val tag = tag()
        val scene = write(tag, isPublic = false)

        listOf(true, false, true).forEach { isPublic ->
            val edit = mapOf("title" to tag, "content" to "본문", "isInstant" to false, "isPublic" to isPublic)
            ok(call(scene.host, HttpMethod.PUT, "/posts/${scene.post}", edit))

            withClue("isPublic=$isPublic") {
                uuids(page("keyword=$tag")) shouldBe if (isPublic) listOf(scene.post) else emptyList()
                (scene.post in uuids(page("size=$BIG_PAGE"))) shouldBe isPublic
            }
        }
    }

    private fun setStatus(scene: Scene, status: String): Reply =
        call(scene.host, HttpMethod.PATCH, "/posts/${scene.post}/status", mapOf("status" to status))

    private fun complete(scene: Scene, completion: Completion): Reply = when (completion) {
        Completion.STATUS_ROUTE -> setStatus(scene, COMPLETED)
        Completion.NEW_ROUTE -> call(scene.host, HttpMethod.POST, "/posts/${scene.post}/complete")
        Completion.OLD_ROUTE -> call(scene.host, HttpMethod.POST, "/parties/${scene.party}/complete")
    }

    private fun completionWins(order: Order, completion: Completion, rival: String) {
        val scene = write(tag(), isPublic = true)
        // Starts from the other value, so the rival request really writes.
        if (rival == RECRUITING) ok(setStatus(scene, CLOSED))

        val (completed, changed) = overlap(order, scene, { complete(scene, completion) }, { setStatus(scene, rival) })

        withClue("complete $completed / change $changed") {
            completed.success shouldBe true
            if (!changed.success) {
                changed.status shouldBe CONFLICT
                changed.errorCode shouldBe "PARTY_COMPLETED"
            }
            val shown = ok(call(scene.host, HttpMethod.GET, "/posts/${scene.post}"))
            shown.path("status").asText() shouldBe COMPLETED
            shown.path("postStatus").asText() shouldBe CLOSED
            setStatus(scene, rival).errorCode shouldBe "PARTY_COMPLETED"
        }
    }

    private fun overlap(
        order: Order, scene: Scene, completion: () -> Reply, change: () -> Reply,
    ): Pair<Reply, Reply> = when (order) {
        Order.FREE -> together(completion, change)
        Order.COMPLETION_QUEUED_FIRST -> queued(scene.postId, completion, change)
        Order.CHANGE_QUEUED_FIRST -> {
            val (changed, completed) = queued(scene.postId, change, completion)
            completed to changed
        }
    }

    private fun together(first: () -> Reply, second: () -> Reply): Pair<Reply, Reply> {
        val pool = Executors.newFixedThreadPool(2)
        try {
            val start = CountDownLatch(1)
            val a = pool.submit<Reply> { start.await(); first() }
            val b = pool.submit<Reply> { start.await(); second() }
            start.countDown()
            return a.get(WAIT_SECONDS, TimeUnit.SECONDS) to b.get(WAIT_SECONDS, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
    }

    /** Holds the post row while [first] and then [second] arrive, then lets both go. */
    private fun queued(postId: Long, first: () -> Reply, second: () -> Reply): Pair<Reply, Reply> {
        val pool = Executors.newFixedThreadPool(2)
        val gate = mysql.rootConnection()
        try {
            gate.autoCommit = false
            gate.createStatement().use { it.executeQuery("SELECT id FROM post WHERE id = $postId FOR UPDATE").close() }
            val a = pool.submit<Reply> { first() }
            awaitLockWaits(1)
            val b = pool.submit<Reply> { second() }
            awaitLockWaits(2)
            gate.rollback()
            return a.get(WAIT_SECONDS, TimeUnit.SECONDS) to b.get(WAIT_SECONDS, TimeUnit.SECONDS)
        } finally {
            gate.close()
            pool.shutdownNow()
        }
    }

    // Only widens the overlap: the case judges the outcome, whatever the requests wait on.
    private fun awaitLockWaits(count: Int) {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_MILLIS
        while (mysql.countLockWaits() < count && System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun oldOrder(sort: String, expected: List<String>) {
        val host = user()
        val tag = tag()
        val labels = STAGES.associate { (label, day, status) ->
            val scene = write(tag, isPublic = true, daysAhead = day, host = host)
            if (status == CLOSED) ok(setStatus(scene, CLOSED))
            if (status == COMPLETED) ok(complete(scene, Completion.OLD_ROUTE))
            scene.post to label
        }
        val order = "size=$BIG_PAGE&sort=$sort&sort=party.itinStart,asc"
        val lists = mutableListOf("/posts?" to "uuid", "/posts?keyword=$tag&" to "uuid", "/posts/author/${host.uuid}?" to "uuid")
        // Memberships never had the post's own column names.
        if (sort.startsWith("party.")) lists += "/users/me/companions?" to "postUuid"

        lists.forEach { (path, key) ->
            val seen = uuids(ok(call(host, HttpMethod.GET, "$path$order")), key)
            withClue(path) { seen.mapNotNull { labels[it] } shouldBe expected }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val ROUNDS = 3
        private const val CAPACITY = 4
        private const val BIG_PAGE = 1_000
        private const val TAG_LENGTH = 8
        private const val NICKNAME_LENGTH = 10
        private const val WAIT_SECONDS = 60L
        private const val LOCK_WAIT_MILLIS = 5_000L
        private const val POLL_MILLIS = 20L
        private const val STATUS_CLASS = 100
        private const val SUCCESS_CLASS = 2
        private const val CONFLICT = 409
        private const val TAG_SLOT = "TAG"
        private const val RECRUITING = "RECRUITING"
        private const val CLOSED = "RECRUITMENT_COMPLETED"
        private const val COMPLETED = "COMPLETED"
        private val CONDITIONS = listOf(
            "sort=createdAt,desc", "sort=createdAt,asc", "sort=views", "sort=deadline", "sort=joined,desc",
            "sort=party.place.name,asc", "keyword=TAG", "keyword=TAG&sort=views", "keyword=TAG&sort=deadline",
            "isInstant=false",
        )

        private const val DONE_2 = "완료 2일 뒤"
        private const val CLOSED_3 = "마감 3일 뒤"
        private const val OPEN_4 = "모집 4일 뒤"
        private const val OPEN_5 = "모집 5일 뒤"
        private const val DONE_6 = "완료 6일 뒤"
        private val STAGES = listOf(
            Triple(OPEN_5, 5L, RECRUITING), Triple(DONE_2, 2L, COMPLETED), Triple(CLOSED_3, 3L, CLOSED),
            Triple(DONE_6, 6L, COMPLETED), Triple(OPEN_4, 4L, RECRUITING),
        )
        private val COMPLETED_FIRST = listOf(DONE_2, DONE_6, CLOSED_3, OPEN_4, OPEN_5)
        private val COMPLETED_LAST = listOf(CLOSED_3, OPEN_4, OPEN_5, DONE_2, DONE_6)
        private val CLOSED_FIRST = listOf(DONE_2, CLOSED_3, DONE_6, OPEN_4, OPEN_5)
        private val OPEN_FIRST = listOf(OPEN_4, OPEN_5, DONE_2, CLOSED_3, DONE_6)
        private val SORTS = mapOf(
            "party.progressStatus,asc" to COMPLETED_FIRST, "party.progressStatus,desc" to COMPLETED_LAST,
            "party.recruitmentStatus,asc" to CLOSED_FIRST, "party.recruitmentStatus,desc" to OPEN_FIRST,
            "progressStatus,asc" to COMPLETED_FIRST, "progressStatus,desc" to COMPLETED_LAST,
            "status,asc" to OPEN_FIRST, "status,desc" to CLOSED_FIRST,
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

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/visibility/PostVisibilityMigrationAcceptanceDockerTest.kt`
Cases: AC21
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.support.PlaceDb
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * The migration to the visibility and the single status on MySQL (AC21): every stored post becomes public,
 * its two old state columns become one, and nothing else of the row changes. The H2 schema comes from the
 * entities, so only MySQL runs it.
 */
class PostVisibilityMigrationAcceptanceDockerTest : BehaviorSpec() {

    /** One stored post before the migration and the status it must have afterwards. */
    private class Stored(
        val title: String,
        val status: String,
        val progress: String,
        val expected: String,
        val hidden: Boolean = false,
    )

    init {
        given("AC21 여러 상태의 모집글이 있는 이관 전 DB") {
            then("AC21 완료는 완료로, 나머지는 원래 모집 상태로 옮겨진다") { movesStatus() }
            then("AC21 모두 공개가 되고 옛 완료 칸이 없다") { allPublic() }
            then("AC21 다른 칸의 값과 모집글 수는 그대로다") { keepsTheRest() }
        }
        given("AC21 모집글이 없는 DB") {
            then("AC21 이관이 끝까지 돌고 옛 완료 칸이 없다") {
                val db = PlaceDb(target = previousVersion())
                migrate(db)
                columns(db) shouldNotContain OLD_COLUMN
                columns(db) shouldContain NEW_COLUMN
            }
        }
    }

    private fun version(): Int {
        val resources = PathMatchingResourcePatternResolver().getResources(MIGRATION_PATTERN)
        val name = resources.singleOrNull()?.filename ?: error("no single migration matching $MIGRATION_PATTERN")
        return name.removePrefix("V").substringBefore("__").toInt()
    }

    private fun previousVersion(): String = (version() - 1).toString()

    private fun migrate(db: PlaceDb) {
        val version = version().toString()
        db.migrate(target = version)
        db.jdbc.queryForObject(
            "SELECT success FROM flyway_schema_history WHERE version = ?", Boolean::class.java, version,
        ) shouldBe true
    }

    private fun seeded(): PlaceDb {
        val db = PlaceDb(target = previousVersion())
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        db.jdbc.update(
            """INSERT INTO user (uuid, email, nickname, auth_provider, external_id, role)
               VALUES (?, NULL, ?, 'KAKAO', ?, 'USER')""",
            UUID.randomUUID().toString(), tag, tag,
        )
        val author = db.jdbc.queryForObject("SELECT id FROM user WHERE nickname = ?", Long::class.java, tag)
            ?: error("no user row")
        STORED.forEach { insert(db, it, author) }
        return db
    }

    private fun insert(db: PlaceDb, post: Stored, author: Long) {
        db.jdbc.update(
            """INSERT INTO post (uuid, title, content, author_id, legacy_party_uuid, itin_start, itin_finish,
               destination, joined, capacity, created_at, last_edited_at, hidden, is_plan_public, status,
               progress_status) VALUES (?, ?, '본문', ?, ?, ?, ?, '제주', 2, 4, ?, ?, ?, TRUE, ?, ?)""",
            UUID.randomUUID().toString(), post.title, author, UUID.randomUUID().toString(), at(START), at(FINISH),
            at(CREATED), at(EDITED), post.hidden, post.status, post.progress,
        )
    }

    private fun at(instant: Instant): Timestamp = Timestamp.from(instant)

    private fun columns(db: PlaceDb): List<String> = db.jdbc.queryForList(
        """SELECT LOWER(COLUMN_NAME) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'post'""",
        String::class.java,
    )

    private fun movesStatus() {
        val db = seeded()

        migrate(db)

        val moved = db.jdbc.queryForList("SELECT title, status FROM post")
            .associate { it["title"].toString() to it["status"].toString() }
        moved shouldBe STORED.associate { it.title to it.expected }
    }

    private fun allPublic() {
        val db = seeded()

        migrate(db)

        val public = db.jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE is_public = TRUE", Long::class.java)
        public shouldBe STORED.size.toLong()
        columns(db) shouldNotContain OLD_COLUMN
    }

    /** Every row without the columns this migration is about. */
    private fun untouched(db: PlaceDb): List<Map<String, Any?>> =
        db.jdbc.queryForList("SELECT * FROM post ORDER BY id").map { row ->
            row.entries.associate { (name, value) -> name.lowercase() to value } - MIGRATED_COLUMNS
        }

    private fun keepsTheRest() {
        val db = seeded()
        val before = untouched(db)
        before.size shouldBe STORED.size

        migrate(db)

        untouched(db) shouldBe before
    }

    private companion object {
        const val MIGRATION_PATTERN = "classpath*:db/migration/V*__post_visibility_and_single_status.sql"
        const val TAG_LENGTH = 8
        const val OLD_COLUMN = "progress_status"
        const val NEW_COLUMN = "is_public"
        const val RECRUITING = "RECRUITING"
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val COMPLETED = "COMPLETED"
        const val PLANNING = "PLANNING"
        const val ONGOING = "ONGOING"
        val MIGRATED_COLUMNS = setOf("status", OLD_COLUMN, NEW_COLUMN)
        val START: Instant = Instant.parse("2026-12-28T00:00:00Z")
        val FINISH: Instant = Instant.parse("2026-12-30T00:00:00Z")
        val CREATED: Instant = Instant.parse("2026-12-01T00:00:00Z")
        val EDITED: Instant = Instant.parse("2026-12-02T00:00:00Z")
        val STORED = listOf(
            Stored("모집 중", RECRUITING, PLANNING, RECRUITING),
            Stored("모집 마감", CLOSED, PLANNING, CLOSED),
            Stored("완료", CLOSED, COMPLETED, COMPLETED),
            Stored("모집 중인데 완료", RECRUITING, COMPLETED, COMPLETED),
            Stored("진행 중이고 모집 중", RECRUITING, ONGOING, RECRUITING),
            Stored("진행 중이고 모집 마감", CLOSED, ONGOING, CLOSED),
            Stored("숨은 초안", RECRUITING, PLANNING, RECRUITING, hidden = true),
        )
    }
}
```

## Earlier tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/LegacyTwoStepCreateAcceptanceTest.kt`
Contradicts: AC21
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
            "SELECT destination, capacity, joined, status FROM post WHERE id = ?", postId,
        )

        row["destination"] shouldBe LOCATION
        (row["capacity"] as Number).toInt() shouldBe CAPACITY
        (row["joined"] as Number).toInt() shouldBe 1
        // One column holds the whole progress; the old response derives its two values from it.
        row["status"].toString() shouldBe "RECRUITING"
        created.path("progressStatus").asText() shouldBe "PLANNING"
        created.path("recruitmentStatus").asText() shouldBe "OPEN"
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

    // The members list is left out on purpose: whether an unknown party answers 404 there (AC17) or
    // the membership-first 403 it gave before the move (G3) is an open question of this brick.
    private fun unknownPartyIsNotFound() {
        val user = api.user()
        val admin = api.user(Role.ADMIN)
        val gone = UUID.randomUUID()

        api.shouldFail(api.get(admin, "/parties/$gone"), HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND")
        api.shouldFail(api.publish(user, gone), HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND")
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompletedCompanionWriteAcceptanceTest.kt`
Contradicts: AC21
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
                    "SELECT status FROM post WHERE legacy_party_uuid = ?", done.party.toString(),
                )
                row["status"].toString() shouldBe "COMPLETED"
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/PlanRouteAcceptanceTest.kt`
Contradicts: AC19, goal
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
            then("AC11 계획을 공개하면 비멤버도 계획서와 그 안의 공지를 본다") {
                reads(isPlanPublic = true) shouldBe listOf(OK, OK, OK, OK)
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
        scenes.keys(api.ok(notice)) shouldBe NOTICE_KEYS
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

        scenes.keys(api.ok(saved)) shouldBe NOTICE_KEYS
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
        val NOTICE_KEYS = setOf("postUuid", "content", "noticeUpdatedAt")
        val PLAN_BODY = mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionListAcceptanceTest.kt`
Contradicts: AC7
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

    /**
     * One old list and its new counterpart; {user} stands for the host's uuid. [added] are the keys only
     * the new list has, with the value each of the shelf's companions shows there.
     */
    private class ListPair(
        val name: String,
        val oldPath: String,
        val oldKey: String,
        val newPath: String,
        val sorts: List<String>,
        val keys: Set<String>,
        val added: Map<String, String> = emptyMap(),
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
            scenes.keys(item) shouldBe pair.keys + pair.added.keys
            item.path("title").asText() shouldBe before.path("name").asText()
            (pair.keys - setOf("postUuid", "title")).forEach { key ->
                withClue(key) { item.path(key).toString() shouldBe before.path(key).toString() }
            }
            pair.added.forEach { (key, value) -> withClue(key) { item.path(key).asText() shouldBe value } }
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
        val MY_ADDED = mapOf("isPublic" to "true", "status" to "RECRUITING")
        val MEMBERSHIP_SORTS = listOf("", "party.itinStart,asc", "party.name,desc")
        val LISTS = listOf(
            ListPair(
                "내 동행 목록", "/users/me/parties", "partyUuid", "/users/me/companions", MEMBERSHIP_SORTS, MY_KEYS,
                MY_ADDED,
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/OldContractAcceptanceTest.kt`
Contradicts: AC1, AC24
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
        scenes.keys(reply.json) shouldBe CREATE_POST_KEYS + ADDED_POST_KEYS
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

        // Added for the new app; the old one ignores keys it does not know.
        val ADDED_POST_KEYS = setOf("isPublic", "status")
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionRouteRaceAcceptanceDockerTest.kt`
Contradicts: AC21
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
            long("SELECT COUNT(*) FROM post WHERE id = ? AND status = 'COMPLETED'", scene.postId) shouldBe 1L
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

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionConcurrencyAcceptanceDockerTest.kt`
Contradicts: AC21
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
        text(STATUS_SQL, party) shouldBe "COMPLETED"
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
        text(STATUS_SQL, party) shouldBe "COMPLETED"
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
            then("AC19 모집글 수정과 완료: 교착 없이 완료되고 완료 상태로 남는다") { repeat(ROUNDS) { updateVersusComplete() } }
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
        private const val STATUS_SQL = "SELECT status FROM post WHERE legacy_party_uuid = ?"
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

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionMigrationAcceptanceDockerTest.kt`
Contradicts: AC21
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

    /** An empty database right after the companion migration, whatever later migrations change. */
    private fun migratedDb(): PlaceDb = PlaceDb(target = companionVersion().toString())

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

    /**
     * Foreign keys from the companion tables and the chat room to the post that cascade or set null.
     * The spec limits the rule to those tables; older post children keep the delete rule they were made with.
     */
    private fun cascadingCompanionKeys(db: PlaceDb): List<String> = db.jdbc.queryForList(
        """SELECT CONSTRAINT_NAME FROM information_schema.REFERENTIAL_CONSTRAINTS
           WHERE CONSTRAINT_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME = 'post'
           AND (TABLE_NAME = 'chat_room' OR TABLE_NAME LIKE 'companion%')
           AND DELETE_RULE IN ('CASCADE', 'SET NULL')""",
        String::class.java,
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

    /**
     * [row] builds the parameters of one new row from its store id and tour id. Each call must give a row
     * no unique key collides with, so only the CHECK can reject it.
     */
    private fun shouldRejectBoth(db: PlaceDb, sql: String, constraint: String, row: (Long?, String?) -> List<Any?>) {
        withClue("$constraint, tour id only") { insertError(db, sql, row(null, TOUR_ID)).shouldBeNull() }
        withClue("$constraint, place only") { insertError(db, sql, row(PLACE_ID, null)).shouldBeNull() }
        val both = insertError(db, sql, row(PLACE_ID, TOUR_ID))
        withClue("$constraint, both") {
            both.shouldNotBeNull()
            both shouldContainIgnoringCase constraint
        }
    }

    private fun newUuid(): String = UUID.randomUUID().toString()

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
                val db = migratedDb()
                succeeded(db) shouldBe true
                tables(db, LEGACY_TABLES).shouldBeEmpty()
            }
        }

        given("AC3 migration 뒤 스키마") {
            then("AC3 옛 테이블 5개와 post.party_id, post.plan_id가 없고 일정, 정원, 여행지, 인원 수, 진행 상태가 모집글에 있다") {
                val db = migratedDb()
                tables(db, LEGACY_TABLES).shouldBeEmpty()
                val postColumns = columns(db, "post")
                postColumns.filter { it in listOf("party_id", "plan_id") }.shouldBeEmpty()
                postColumns shouldContainAll POST_COLUMNS
                columns(db, "chat_room") shouldContainAll listOf("room_id", "uuid", "post_id")
            }
            then("AC3 멤버십, 신청, 계획서 사본, 채팅방의 부모는 모집글뿐이고 이들이 모집글을 가리키는 외래 키는 연쇄 삭제가 없다") {
                val db = migratedDb()
                PARENTS.forEach { (table, expected) -> withClue(table) { parents(db, table) shouldBe expected } }
                cascadingCompanionKeys(db).shouldBeEmpty()
            }
            then("AC3 정해진 제약과 인덱스가 있고 옛 인덱스는 없다") {
                val db = migratedDb()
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
                val db = migratedDb()
                shouldRejectBoth(db, POST_INSERT, "chk_post_single_place") { place, tour ->
                    listOf(newUuid(), place, tour)
                }
                // One plan copy per post (uk_companion_plan_post): every plan row gets its own post id.
                var planPostId = PLAN_POST_ID_BASE
                shouldRejectBoth(db, PLAN_INSERT, "chk_companion_plan_single_place") { place, tour ->
                    planPostId += 1
                    listOf(newUuid(), planPostId, place, tour)
                }
                shouldRejectBoth(db, MARKER_INSERT, "chk_companion_plan_marker_single_place") { place, tour ->
                    listOf(newUuid(), place, tour)
                }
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
        const val PLACE_ID = 1L
        const val PLAN_POST_ID_BASE = 1000L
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
            place_id, tour_content_id) VALUES (?, ?, 't', 'd', 37.5, 127.0, ?, ?)"""
        const val MARKER_INSERT = """INSERT INTO companion_plan_marker (uuid, companion_plan_id, lat, lng, date, day_num,
            idx, place, place_id, tour_content_id) VALUES (?, 1, 37.5, 127.0, NOW(), 1, 0, 'p', ?, ?)"""
    }
}
```

## Questions

None.
