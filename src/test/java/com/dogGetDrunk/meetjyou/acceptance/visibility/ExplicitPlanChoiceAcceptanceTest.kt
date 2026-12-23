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
