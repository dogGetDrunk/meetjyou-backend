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
