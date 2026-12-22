package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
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
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Every new route finds the post first (AC19): an unknown uuid, the post uuid of a hidden draft called
 * by its own host, and an old party uuid are all 404 POST_NOT_FOUND, and the draft stays as it was.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class UnknownPostRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** {user} in [path] stands for an applicant of the companion. */
    private class Route(val method: HttpMethod, val path: String, val body: Any? = null)

    init {
        extensions(SpringExtension())

        given("AC19 새 경로에 없는 uuid, 숨은 초안의 uuid, 옛 파티 uuid") {
            ROUTES.forEach { route ->
                then("AC19 ${route.method} ${route.path}: 셋 다 404 POST_NOT_FOUND") { notFound(route) }
            }
            then("AC19 초안의 uuid로 모든 새 경로를 불러도 초안의 멤버, 신청, 계획서가 그대로다") { draftIsUntouched() }
        }
    }

    private fun call(route: Route, caller: User, uuid: UUID, applicant: User): Answer {
        val path = "/posts/$uuid${route.path.replace("{user}", applicant.uuid.toString())}"
        return scenes.answer(api.call(caller, route.method, path, route.body))
    }

    private fun notFound(route: Route) {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))
        val listed = scenes.listed(host, planUuid = api.personalPlan(host))
        val waitingOnDraft = scenes.applicant(draft)
        val waitingOnListed = scenes.applicant(listed)

        val answers = listOf(
            call(route, host, UUID.randomUUID(), waitingOnListed),
            call(route, host, draft.post, waitingOnDraft),
            call(route, host, listed.party, waitingOnListed),
        )

        answers shouldBe List(3) { Answer(HttpStatus.NOT_FOUND.value(), "POST_NOT_FOUND") }
    }

    /** Child rows, progress and plan of the draft, as its host sees them. */
    private fun stateOf(draft: Scene): List<Any> =
        listOf(scenes.childRows(draft.postId), scenes.progress(draft), scenes.planSeen(draft).toString())

    private fun draftIsUntouched() {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))
        val applicant = scenes.applicant(draft)
        val before = stateOf(draft)

        ROUTES.forEach { call(it, host, draft.post, applicant) }

        stateOf(draft) shouldBe before
        scenes.applicationStatus(applicant, draft) shouldBe "PENDING"
        api.texts(api.ok(scenes.members(OLD, draft)).toList(), "userUuid") shouldBe listOf(host.uuid.toString())
        api.postRow(draft.party)?.hidden shouldBe true
    }

    private companion object {
        val ROUTES = listOf(
            Route(HttpMethod.POST, "/join-requests", mapOf("applicationNote" to "같이 가요")),
            Route(HttpMethod.DELETE, "/join-requests/me"),
            Route(HttpMethod.GET, "/join-requests"),
            Route(HttpMethod.POST, "/join-requests/{user}/approve"),
            Route(HttpMethod.POST, "/join-requests/{user}/reject"),
            Route(HttpMethod.GET, "/members"),
            Route(HttpMethod.POST, "/members/{user}/ban"),
            Route(HttpMethod.POST, "/leave"),
            Route(HttpMethod.POST, "/complete"),
            Route(HttpMethod.GET, "/plan"),
            Route(
                HttpMethod.PUT, "/plan",
                mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0),
            ),
            Route(HttpMethod.PUT, "/plan/markers", mapOf("markers" to emptyList<Any>())),
            Route(HttpMethod.GET, "/plan/notice"),
            Route(HttpMethod.PUT, "/plan/notice", mapOf("content" to "공지")),
        )
    }
}
