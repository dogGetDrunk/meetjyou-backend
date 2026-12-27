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
 * Every write route that names a post by {postUuid} is either blocked on a completed companion or allowed
 * for a stated reason (AC16). A route in neither list fails here until someone decides which it is.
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
        const val SENT_APPLICATION = "/api/v1/notification-center/sent-applications/{postUuid}"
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
            "POST $SENT_APPLICATION/read" to "the caller's own read state, not a write to the companion",
        )
    }
}
