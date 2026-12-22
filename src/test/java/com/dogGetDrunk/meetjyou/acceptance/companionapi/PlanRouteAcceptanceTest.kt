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
            then("AC11 계획을 공개하면 비멤버도 계획서를 보지만 공지는 403이다") {
                reads(isPlanPublic = true) shouldBe listOf(OK, OK, OK, FORBIDDEN)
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
