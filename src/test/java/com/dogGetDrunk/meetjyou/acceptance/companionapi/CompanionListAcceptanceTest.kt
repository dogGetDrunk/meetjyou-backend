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
