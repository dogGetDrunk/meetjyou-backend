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
