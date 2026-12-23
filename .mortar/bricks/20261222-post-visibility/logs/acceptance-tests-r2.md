### X-1 test-defect

- AC6 and REQ-002 settle the expected result: the host sees both the public and the private post in `GET /users/me/posts`, in their own profile and in their own author list. `totalElements` counts both. The assertions in `hostSeesAll` ask for exactly that and stay.
- The defect is in how the test collects the responses. `JsonNode` implements `Iterable<JsonNode>`, so `List<JsonNode> + JsonNode` resolves to the overload that adds every child of the node, not the node itself. The list then holds the `content` array and the paging values of `/users/me/posts` instead of its response. None of those has a `content` key, which gives the empty map the dispute reports, whatever the server answered.
- Fix: one helper, `ownLists`, adds the third response with `plusElement`, which always adds a single element. The expected posts, visibility values and totals are unchanged.
- I searched for ` + ` in the other visibility tests and in the docker acceptance tests, and for `+` followed by a call in the `companionapi` tests. No other place adds a single `JsonNode` to a list this way.

### X-2 test-defect

- My round 1 change for AC7 gave the `ListPair` constructor a seventh parameter. `config/detekt/detekt.yml` builds on the detekt defaults and does not override `LongParameterList`, so seven constructor parameters are reported. The gate `./gradlew test build` therefore fails because of the test file, whatever the implementation does.
- Fix: the old list's path and its uuid key, which always go together, become one `OldList` value, so `ListPair` takes six parameters. No `@Suppress` and no baseline entry is needed.
- What the test checks is unchanged: the same three list pairs, sorts, key sets, and added values for `isPublic` and `status`.
- This is an earlier brick's test, so it is written under `## Earlier tests`. The contradiction with AC7 is the same as in round 1: the settled `MyCompanionResponse` gains two keys.

## Technique tables

Only the conditions behind the two rewritten files are listed. All other tables of `acceptance-tests-r1.md` stay as they are, and no condition was added or dropped.

### Equivalence partitioning

| Value | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Viewer of a private post's detail | member, applicant, stranger with the address | none: the detail is not access-controlled | AC4 |
| Viewer of a host's post lists | the host, a member of the private companion, a stranger | none | AC5, AC6 |
| Host's own list | `/users/me/posts`, own profile, own author list | none | AC6 |
| Status in the member's companion list | `RECRUITING`, `RECRUITMENT_COMPLETED`, `COMPLETED` | none | AC7 |
| Visibility in the member's companion list | public, private | none | AC7 |
| Companion list compared with its old counterpart | my companions (gains `isPublic`, `status`), admin by user, admin all (both unchanged) | none | AC7 |

### Boundary value analysis

| Ordered value | Points checked | Cases |
|---|---|---|
| Rows another viewer sees of one host | 0 (only a private post), 1 (one public and one private) | AC5 |
| Page size on per-host lists | 1 (the total exceeds the page), `BIG_PAGE` (all rows on one page) | AC5, AC6 |

### Decision tables

Is a private post listed, and counted in `totalElements`:

| Route | Caller is the host | Caller is a member or a stranger |
|---|---|---|
| `/posts/author/{uuid}` | yes | no |
| `/users/{uuid}/advanced-info` | yes | no |
| `/users/me/posts` | yes | n/a, always the caller's own posts |

### State transitions

| From | Event | To | Cases |
|---|---|---|---|
| public, with a member and a pending applicant | host edits to private | private; both still read the detail with 200, the application stays pending | AC4 |

### Notes

- Nothing was compiled or run: this run had read and search tools only.

## Tests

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

    /**
     * The three lists a host has of their own posts. A JsonNode is an Iterable of its children, so the plus
     * operator would add those instead of the response itself.
     */
    private fun ownLists(host: User, size: Int): List<JsonNode> =
        hostLists(host, host, size).plusElement(api.ok(api.get(host, "/users/me/posts?size=$size")))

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

        val pages = ownLists(host, BIG_PAGE)
        val counted = ownLists(host, 1)

        pages.forEach { page ->
            api.items(page).associate { it.path("uuid").asText() to posts.isPublic(it) } shouldBe expected
        }
        pages.map { api.total(it) } shouldBe List(3) { 2L }
        counted.map { api.total(it) } shouldBe List(3) { 2L }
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

## Earlier tests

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

    /** An old party list and the key its items carry the party's uuid under. */
    private class OldList(val path: String, val key: String)

    /**
     * One old list and its new counterpart; {user} stands for the host's uuid. [added] are the keys only
     * the new list has, with the value each of the shelf's companions shows there.
     */
    private class ListPair(
        val name: String,
        val old: OldList,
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

        val old = api.texts(list(caller, pair.old.path, shelf, sort), pair.old.key).mapNotNull { postOf[it] }
        val new = api.texts(list(caller, pair.newPath, shelf, sort), "postUuid")

        old.size shouldBe 3
        new.filter { it in postOf.values } shouldBe old
        new shouldNotContain shelf.draft.post.toString()
    }

    private fun sameValues(pair: ListPair) {
        val shelf = shelf()
        val caller = caller(pair, shelf)
        val old = list(caller, pair.old.path, shelf).associateBy { it.path(pair.old.key).asText() }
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
                "내 동행 목록", OldList("/users/me/parties", "partyUuid"), "/users/me/companions",
                MEMBERSHIP_SORTS, MY_KEYS, MY_ADDED,
            ),
            ListPair(
                "사용자별 동행 목록", OldList("/parties/user/{user}", "uuid"), "/admin/users/{user}/companions",
                MEMBERSHIP_SORTS, SUMMARY_KEYS,
            ),
            ListPair(
                "관리자 전체 목록", OldList("/parties", "uuid"), "/admin/companions",
                listOf("", "itinStart,asc", "name,desc"), SUMMARY_KEYS,
            ),
        )
    }
}
```

## Questions

None.
