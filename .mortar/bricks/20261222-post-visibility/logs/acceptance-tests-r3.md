## Technique tables

Only the conditions added in this round are listed. The tables of `acceptance-tests-r1.md` and `acceptance-tests-r2.md` still hold, except the two rows marked "extends".

### Equivalence partitioning

| Value | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| `isPlanPublic` sent together with a private post (extends the r1 decision table, which had only `true` and absent) | `false`, with a plan and without one | `true` (400, covered in r1) | AC8, AC9, AC10, AC12 |
| `isPublic` value type (extends r1, which listed no invalid partition) | `true`, `false`, absent (covered in r1) | text, object: malformed input, 400 by the project's error rule | AC1, AC3 |
| Host of a private post | the writer (covered in r1 and r2), a member who took over after the writer left | the former host, who wrote the post | AC5, AC6, AC17 |
| Companions equal in every requested order | several with the same status and the same start date | none | AC23 |
| List sorted by an old status name | lounge, lounge search, author list, my posts, my parties, my companions, the four admin lists | none | AC23 |

### Boundary value analysis

| Ordered value | Points checked | Cases |
|---|---|---|
| Page edge inside a group of equal rows | page size 5 over groups of 4 and 8 equal rows, so page edges fall inside a group; lists shared with other tests use a tenth of the total | AC23 |
| Rows the former host sees of the new host | 0 | AC5 |
| Rows the new host sees of their own | 1 | AC6 |

### Decision tables

| Stored | `isPublic` sent | `isPlanPublic` sent | Outcome |
|---|---|---|---|
| none (create, both shapes) | `false` | `false` | made, private, plan private (`null` without a plan) |
| public, plan public | `false` | `false` | private, plan private |
| private | absent | `false` | stays private, plan private |
| private | `true` | `false` | public, plan private |

### State transitions

| From | Event | To | Cases |
|---|---|---|---|
| private, hosted by its writer | the writer leaves, a member takes over | private, listed for the new host only | AC5, AC6 |
| private, handed over | the former host sends a status or a visibility | must not happen, 403 | AC17 |
| private, handed over | the new host makes it public | public, in the lounge | AC3, AC17 |

### Notes

- The paging test covers a decision recorded after round 1: sorting by an old status name ends with the id, because equal rows were lost or repeated between pages (`decisions.md`, last row of `spec-changelog.md`). The direction of the id is not settled, so the test only asks that each companion appears exactly once. It is checked as a property over every list, name and direction.
- The locked files are unchanged. No dispute is open: X-1 and X-2 were judged in round 2.
- I found no further contradiction between an earlier brick's test and this brick. By file times, no acceptance test file is newer than round 2.
- The local results under `build/test-results/test` show no failure, but they predate the merge of main. There are no `dockerTest` results, so AC21, AC22 and the MySQL part of AC2, AC3 and AC23 still depend on CI.
- Nothing was compiled or run in this round: this run had read and search tools only.

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/StatusSortPagingAcceptanceTest.kt`
Cases: AC23

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.STATUSES
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Paging through a list sorted by the old names of the completion and the recruitment status (AC23). Several
 * companions share both the status and the start date, so the requested order alone does not separate them;
 * each must still be on exactly one page.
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
class StatusSortPagingAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val api get() = posts.api

    /** The key a list names its rows by, and which uuid of a companion it holds. */
    private enum class Id(val field: String, val of: (Scene) -> UUID) {
        POST("uuid", Scene::post),
        PARTY("uuid", Scene::party),
        NAMED_POST("postUuid", Scene::post),
        NAMED_PARTY("partyUuid", Scene::party),
    }

    /** One list; {user} stands for the host's uuid and {tag} for the title of the shelf's posts. */
    private class Listed(
        val name: String,
        val path: String,
        val id: Id,
        val sorts: List<String>,
        val adminOnly: Boolean = false,
    )

    private class Shelf(val host: User, val tag: String, val scenes: List<Scene>)

    init {
        extensions(SpringExtension())

        LISTS.forEach { list ->
            given("AC23 상태와 시작일이 같은 동행이 여럿인 ${list.name}") {
                then("AC23 ${list.name}: 옛 상태 이름으로 정렬해 쪽을 넘기면 모두 한 번씩만 나온다") { onceEach(list) }
            }
        }
    }

    private fun inStatus(host: User, tag: String, status: String): Scene {
        val scene = posts.made(host, title = tag)
        if (status != RECRUITING) posts.bring(scene, status)
        return scene
    }

    /** Companions of one host with one start date, the same number in each status. */
    private fun shelf(): Shelf {
        val host = api.user()
        val tag = posts.lounge.tag()
        val made = STATUSES.flatMap { status -> List(SAME_STATUS) { inStatus(host, tag, status) } }
        return Shelf(host, tag, made)
    }

    /** Small enough to cut through equal rows, large enough to walk a list that other tests fill too. */
    private fun pageSize(caller: User, path: String): Long =
        maxOf(SMALL_PAGE, api.total(api.ok(api.get(caller, "${path}size=1"))) / PAGES)

    private fun walk(caller: User, path: String, size: Long, key: String): List<String> {
        val seen = mutableListOf<String>()
        var number = 0
        do {
            val page = api.texts(api.items(api.ok(api.get(caller, "$path&size=$size&page=$number"))), key)
            seen += page
            number++
        } while (page.size.toLong() == size)
        return seen
    }

    private fun onceEach(list: Listed) {
        val shelf = shelf()
        val caller = if (list.adminOnly) api.user(Role.ADMIN) else shelf.host
        val path = list.path.replace("{user}", shelf.host.uuid.toString()).replace("{tag}", shelf.tag)
        val expected = shelf.scenes.map { list.id.of(it).toString() }
        val size = pageSize(caller, path)

        list.sorts.forEach { sort ->
            val seen = walk(caller, "$path$sort", size, list.id.field)

            withClue("$sort, size=$size") {
                seen.filter { it in expected } shouldContainExactlyInAnyOrder expected
            }
        }
    }

    private companion object {
        const val SAME_STATUS = 4
        const val SMALL_PAGE = 5L
        const val PAGES = 10L

        /** Each name in both directions, alone and followed by the start date, which is equal as well. */
        fun sorts(names: List<String>, start: String): List<String> = names.flatMap { name ->
            listOf("asc", "desc").flatMap { way -> listOf("sort=$name,$way", "sort=$name,$way&sort=$start,asc") }
        }

        val OF_POSTS = sorts(
            listOf("party.progressStatus", "party.recruitmentStatus", "progressStatus", "status"), "party.itinStart",
        )
        val OF_MEMBERSHIPS = sorts(listOf("party.progressStatus", "party.recruitmentStatus"), "party.itinStart")
        val OF_COMPANIONS = sorts(listOf("progressStatus", "recruitmentStatus"), "itinStart")
        val LISTS = listOf(
            Listed("라운지 목록", "/posts?", Id.POST, OF_POSTS),
            Listed("라운지 검색", "/posts?keyword={tag}&", Id.POST, OF_POSTS),
            Listed("작성자별 목록", "/posts/author/{user}?", Id.POST, OF_POSTS),
            Listed("내 모집글", "/users/me/posts?", Id.POST, OF_POSTS),
            Listed("내 파티 목록", "/users/me/parties?", Id.NAMED_PARTY, OF_MEMBERSHIPS),
            Listed("내 동행 목록", "/users/me/companions?", Id.NAMED_POST, OF_MEMBERSHIPS),
            Listed("사용자별 파티 목록", "/parties/user/{user}?", Id.PARTY, OF_MEMBERSHIPS, adminOnly = true),
            Listed("사용자별 동행 목록", "/admin/users/{user}/companions?", Id.NAMED_POST, OF_MEMBERSHIPS, adminOnly = true),
            Listed("관리자 파티 목록", "/parties?", Id.PARTY, OF_COMPANIONS, adminOnly = true),
            Listed("관리자 동행 목록", "/admin/companions?", Id.NAMED_POST, OF_COMPANIONS, adminOnly = true),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/ExplicitPlanChoiceAcceptanceTest.kt`
Cases: AC1, AC3, AC8, AC9, AC10, AC12

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.IS_PLAN_PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.IS_PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PLAN_PUBLIC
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
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * Requests that name both choices without contradicting each other: a plan kept private fits a private post
 * (AC8, AC9, AC12) and a public one (AC10). A visibility that is neither true nor false is malformed (AC1, AC3).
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
class ExplicitPlanChoiceAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    init {
        extensions(SpringExtension())

        given("AC8 계획서가 공개인 모집글에 비공개와 계획서 비공개를 함께 보낸 수정") {
            then("AC8 200이고 모집글과 계획서가 모두 비공개다") { bothTurnPrivate() }
        }
        given("AC9 비공개와 계획서 비공개를 함께 보낸 작성") {
            then("AC9 한 번에 작성하면 거절되지 않고 모집글과 계획서가 모두 비공개다") { createdPrivate() }
            then("AC9 계획서가 없어도 거절되지 않고 계획서 공개 여부는 비어 있다") { createdWithoutPlan() }
            then("AC9 옛 2단계로 작성해도 거절되지 않고 모두 비공개다") { publishedPrivate() }
        }
        given("AC10 비공개 모집글에 공개와 계획서 비공개를 함께 보낸 수정") {
            then("AC10 모집글만 공개되고 계획서는 비공개다") { onlyPostOpens() }
        }
        given("AC12 비공개 모집글에 계획서 비공개만 보낸 수정") {
            then("AC12 200이고 모집글은 비공개로 남는다") { staysPrivate() }
        }
        given("AC1 공개 여부가 참도 거짓도 아닌 작성") {
            then("AC1 400이고 아무것도 만들어지지 않는다") { malformedCreate() }
        }
        given("AC3 공개 여부가 참도 거짓도 아닌 수정") {
            then("AC3 400이고 아무것도 바뀌지 않는다") { malformedEdit() }
        }
    }

    private fun planned(flags: Map<String, Any?>): Scene {
        val host = api.user()
        return posts.made(host, flags, planUuid = api.personalPlan(host))
    }

    private fun shouldShow(scene: Scene, isPublic: Boolean, planFlag: String) {
        val shown = posts.detail(scene)
        posts.isPublic(shown) shouldBe isPublic
        withClue("$shown") { shown.path(IS_PLAN_PUBLIC).toString() shouldBe planFlag }
    }

    /** A stranger is refused the plan and its notice through both route families. */
    private fun shouldHidePlan(scene: Scene) {
        val stranger = api.user()
        val statuses = RouteFamily.entries.flatMap { family ->
            listOf("plan", "plan/notice").map { api.get(stranger, "${family.of(scene)}/$it").status }
        }
        statuses shouldBe List(statuses.size) { HttpStatus.FORBIDDEN.value() }
    }

    private fun bothTurnPrivate() {
        val scene = planned(PUBLIC + PLAN_PUBLIC)

        val edited = posts.edit(scene, PRIVATE + PLAN_PRIVATE)

        withClue(edited.body) { edited.status shouldBe HttpStatus.OK.value() }
        shouldShow(scene, isPublic = false, planFlag = "false")
        shouldHidePlan(scene)
    }

    private fun createdPrivate() {
        val scene = planned(PRIVATE + PLAN_PRIVATE)

        shouldShow(scene, isPublic = false, planFlag = "false")
        shouldHidePlan(scene)
    }

    private fun createdWithoutPlan() {
        val scene = posts.made(flags = PRIVATE + PLAN_PRIVATE)

        shouldShow(scene, isPublic = false, planFlag = "null")
    }

    private fun publishedPrivate() {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))

        val published = posts.publish(draft, PRIVATE + PLAN_PRIVATE)

        withClue(published.body) { published.status shouldBe HttpStatus.OK.value() }
        shouldShow(draft, isPublic = false, planFlag = "false")
        shouldHidePlan(draft)
    }

    private fun onlyPostOpens() {
        val scene = planned(PRIVATE)

        val edited = posts.edit(scene, PUBLIC + PLAN_PRIVATE)

        withClue(edited.body) { edited.status shouldBe HttpStatus.OK.value() }
        shouldShow(scene, isPublic = true, planFlag = "false")
        shouldHidePlan(scene)
    }

    private fun staysPrivate() {
        val scene = planned(PRIVATE)

        val edited = posts.edit(scene, PLAN_PRIVATE)

        withClue(edited.body) { edited.status shouldBe HttpStatus.OK.value() }
        shouldShow(scene, isPublic = false, planFlag = "false")
    }

    private fun malformedCreate() {
        val host = api.user()

        MALFORMED.forEach { value ->
            val reply = posts.create(host, mapOf(IS_PUBLIC to value))
            withClue("$value: ${reply.body}") { reply.status shouldBe HttpStatus.BAD_REQUEST.value() }
        }

        api.count("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id) shouldBe 0L
    }

    private fun malformedEdit() {
        val scene = posts.made(flags = PRIVATE)
        val before = scenes.snapshot(scene)

        MALFORMED.forEach { value ->
            val reply = posts.edit(scene, mapOf(IS_PUBLIC to value))
            withClue("$value: ${reply.body}") { reply.status shouldBe HttpStatus.BAD_REQUEST.value() }
        }

        scenes.snapshot(scene) shouldBe before
    }

    private companion object {
        val PLAN_PRIVATE: Map<String, Any?> = mapOf(IS_PLAN_PUBLIC to false)
        val MALFORMED: List<Any> = listOf("비공개", emptyMap<String, Any>())
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/visibility/HandedOverPostAcceptanceTest.kt`
Cases: AC3, AC5, AC6, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.STATUSES
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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

/**
 * A private post whose writer left and handed it to a member: it belongs to the current host's lists (AC6),
 * the writer is one of the others now (AC5), and only the current host changes it (AC3, AC17).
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
class HandedOverPostAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    /** [scene] names the new host; [writer] wrote the post and left. */
    private class Handed(val writer: User, val scene: Scene)

    private data class Page(val uuids: List<String>, val total: Long)

    init {
        extensions(SpringExtension())

        given("AC6 작성자가 나가 호스트가 바뀐 비공개 모집글") {
            then("AC6 새 호스트의 내 모집글, 내 작성자별 목록, 내 프로필에 나오고 건수에 들어간다") { newHostSees() }
        }
        given("AC5 작성자가 나가 호스트가 바뀐 비공개 모집글") {
            then("AC5 글을 쓴 옛 호스트가 새 호스트의 목록을 봐도 나오지 않고 건수에도 없다") { writerSeesNothing() }
            then("AC5 옛 호스트 자신의 목록에도 없다") { writerListsNothing() }
        }
        given("AC17 작성자가 나가 호스트가 바뀐 비공개 모집글") {
            then("AC17 옛 호스트의 상태와 공개 여부 변경은 모두 403이고 아무것도 안 바뀐다") { writerIsRefused() }
        }
        given("AC3 작성자가 나가 호스트가 바뀐 비공개 모집글") {
            then("AC3 새 호스트가 공개로 바꾸면 라운지에 나온다") { newHostOpens() }
        }
    }

    private fun handedOver(): Handed {
        val writer = api.profiledUser()
        val successor = api.profiledUser()
        val made = posts.made(writer, PRIVATE)
        api.join(writer, made.party, successor)
        api.ok(scenes.leave(NEW, made, writer))
        return Handed(writer, made.copy(host = successor))
    }

    private fun page(node: JsonNode): Page = Page(api.texts(api.items(node), "uuid"), api.total(node))

    private fun authorList(viewer: User, host: User): Page =
        page(api.ok(api.get(viewer, "/posts/author/${host.uuid}?size=$BIG_PAGE")))

    private fun profile(viewer: User, host: User): Page =
        page(api.ok(api.get(viewer, "/users/${host.uuid}/advanced-info?size=$BIG_PAGE")).path("posts"))

    private fun ownLists(user: User): List<Page> = listOf(
        page(api.ok(api.get(user, "/users/me/posts?size=$BIG_PAGE"))), authorList(user, user), profile(user, user),
    )

    private fun newHostSees() {
        val scene = handedOver().scene

        ownLists(scene.host) shouldBe List(3) { Page(listOf(scene.post.toString()), 1L) }
    }

    private fun writerSeesNothing() {
        val handed = handedOver()
        val host = handed.scene.host

        listOf(authorList(handed.writer, host), profile(handed.writer, host)) shouldBe List(2) { NOTHING }
    }

    private fun writerListsNothing() {
        val handed = handedOver()

        ownLists(handed.writer) shouldBe List(3) { NOTHING }
    }

    private fun writerIsRefused() {
        val handed = handedOver()
        val scene = handed.scene
        val before = scenes.snapshot(scene)

        val statuses = STATUSES.map { posts.setStatus(scene, it, handed.writer).status }
        val edits = listOf(PUBLIC, PRIVATE).map { posts.edit(scene, it, handed.writer).status }

        statuses shouldBe List(statuses.size) { HttpStatus.FORBIDDEN.value() }
        edits shouldBe List(edits.size) { HttpStatus.FORBIDDEN.value() }
        scenes.snapshot(scene) shouldBe before
    }

    private fun newHostOpens() {
        val scene = handedOver().scene
        val tag = posts.lounge.tag()

        val edited = api.ok(posts.edit(scene, PUBLIC + ("title" to tag)))

        posts.isPublic(edited) shouldBe true
        posts.lounge.walk(listOf("keyword" to tag)) shouldBe listOf(scene.post.toString())
    }

    private companion object {
        val NOTHING = Page(emptyList(), 0L)
    }
}
```

## Questions

None.
