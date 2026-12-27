package com.dogGetDrunk.meetjyou.acceptance.textlimit

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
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
import java.time.Duration
import java.util.UUID

/**
 * The text limits keep today's values: plan title 20 and memo 500 (AC15), post title 20 and content 500
 * (AC16), application note 500 (AC17). The numbers are written out here on purpose, so a constant that
 * changes fails. The longest text is stored whole, and one character more is a 400 that changes nothing.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class TextLimitAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())
        planLimits()
        postLimits()
        partyNameLimits()
        noteLimits()
    }

    private fun planLimits() {
        mapOf("title" to TITLE_MAX, "memo" to LONG_MAX).forEach { (field, max) ->
            given("AC15 계획서 $field 의 제한 $max") {
                then("AC15 $field ${max}자로 만들면 그대로 저장된다") { createsPlan(field, max) }
                then("AC15 $field ${max + 1}자로 만들면 400이고 계획서가 생기지 않는다") { refusesPlan(field, max + 1) }
                then("AC15 $field ${max}자로 고치면 그대로 저장된다") { editsPlan(field, max) }
                then("AC15 $field ${max + 1}자로 고치면 400이고 바뀌지 않는다") { refusesPlanEdit(field, max + 1) }
            }
        }
        RouteFamily.entries.forEach { family ->
            given("AC15 $family 경로의 동행 계획서 제목") {
                then("AC15 $family 20자는 저장되고 21자는 400이며 바뀌지 않는다") { companionPlanTitle(family) }
            }
        }
    }

    private fun postLimits() {
        mapOf("title" to TITLE_MAX, "content" to LONG_MAX).forEach { (field, max) ->
            given("AC16 모집글 $field 의 제한 $max") {
                then("AC16 $field ${max}자로 만들면 그대로 저장된다") { createsPost(field, max) }
                then("AC16 $field ${max + 1}자로 만들면 400이고 동행이 생기지 않는다") { refusesPost(field, max + 1) }
                then("AC16 옛 두 단계 만들기의 $field 는 ${max + 1}자가 400, ${max}자가 성공이다") { publishes(field, max) }
                then("AC16 $field ${max}자로 고치면 그대로 저장된다") { editsPost(field, max) }
                then("AC16 $field ${max + 1}자로 고치면 400이고 바뀌지 않는다") { refusesPostEdit(field, max + 1) }
            }
        }
    }

    private fun partyNameLimits() {
        given("AC16 모집글 제목에 저장되는 옛 파티 이름") {
            then("AC16 20자로 만들면 성공, 21자는 400이다") { createsParty() }
            then("AC16 20자로 바꾸면 모집글 제목이 되고 21자는 400이며 바뀌지 않는다") { renamesParty() }
        }
    }

    private fun noteLimits() {
        RouteFamily.entries.forEach { family ->
            given("AC17 $family 경로의 신청 메모") {
                then("AC17 $family 500자는 그대로 저장된다") { appliesWithNote(family) }
                then("AC17 $family 501자는 400이고 신청이 생기지 않는다") { refusesNote(family) }
            }
        }
    }

    private fun text(length: Int): String = "가".repeat(length)

    private fun shouldBeBadRequest(reply: Reply) {
        withClue("HTTP ${reply.status} ${reply.body}") { reply.status shouldBe HttpStatus.BAD_REQUEST.value() }
    }

    private fun planBody(field: String, value: String): Map<String, Any?> {
        val start = api.startOf(LegacyApi.DEFAULT_DAYS_AHEAD)
        val body = mapOf(
            "title" to "계획", "itinStart" to start.toString(), "itinFinish" to start.plus(TRIP_LENGTH).toString(),
            "location" to LegacyApi.LOCATION, "centerLat" to LAT, "centerLng" to LNG, "memo" to "처음 메모",
            "favorite" to false,
        )
        return body + (field to value)
    }

    private fun planField(owner: User, plan: UUID, field: String): String? =
        api.ok(api.get(owner, "/plans/$plan")).path(field).textValue()

    private fun createsPlan(field: String, length: Int) {
        val owner = api.user()

        val plan = api.uuidOf(api.ok(api.post(owner, "/plans", planBody(field, text(length)))), "uuid")

        planField(owner, plan, field) shouldBe text(length)
    }

    private fun refusesPlan(field: String, length: Int) {
        val owner = api.user()

        shouldBeBadRequest(api.post(owner, "/plans", planBody(field, text(length))))

        api.total(api.ok(api.get(api.user(Role.ADMIN), "/plans/user/${owner.uuid}"))) shouldBe 0L
    }

    private fun editsPlan(field: String, length: Int) {
        val owner = api.user()
        val plan = api.personalPlan(owner)

        api.ok(api.put(owner, "/plans/$plan", planBody(field, text(length))))

        planField(owner, plan, field) shouldBe text(length)
    }

    private fun refusesPlanEdit(field: String, length: Int) {
        val owner = api.user()
        val plan = api.personalPlan(owner)
        val before = api.ok(api.get(owner, "/plans/$plan"))

        shouldBeBadRequest(api.put(owner, "/plans/$plan", planBody(field, text(length))))

        api.ok(api.get(owner, "/plans/$plan")) shouldBe before
    }

    private fun companionPlanTitle(family: RouteFamily) {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))
        val body = mapOf("location" to LegacyApi.LOCATION, "centerLat" to LAT, "centerLng" to LNG)
        val path = "${family.of(scene)}/plan"

        api.ok(api.put(host, path, body + ("title" to text(TITLE_MAX))))
        shouldBeBadRequest(api.put(host, path, body + ("title" to "나".repeat(TITLE_MAX + 1))))

        scenes.planSeen(scene)?.path("title")?.textValue() shouldBe text(TITLE_MAX)
    }

    private fun postField(scene: Scene, field: String): String? = scenes.shown(scene).path(field).textValue()

    private fun newPost(field: String, length: Int): Map<String, Any?> =
        scenes.createBody(scenes.companionPart()) + (field to text(length))

    private fun createsPost(field: String, length: Int) {
        val host = api.user()

        val made = api.ok(api.post(host, "/posts", newPost(field, length)))

        val scene = scenes.sceneOf(host, api.uuidOf(made.path("chatRoom"), "partyUuid"))
        postField(scene, field) shouldBe text(length)
    }

    private fun refusesPost(field: String, length: Int) {
        val host = api.user()

        shouldBeBadRequest(api.post(host, "/posts", newPost(field, length)))

        api.ok(api.get(host, "/chat/rooms")).path("rooms").size() shouldBe 0
    }

    private fun publishes(field: String, max: Int) {
        val draft = scenes.draft()
        val body = api.postBody(draft.party)

        shouldBeBadRequest(api.post(draft.host, "/posts", body + (field to text(max + 1))))
        api.get(draft.host, "/posts/${draft.post}").status shouldBe HttpStatus.NOT_FOUND.value()

        api.ok(api.post(draft.host, "/posts", body + (field to text(max))))
        postField(draft, field) shouldBe text(max)
    }

    private fun editsPost(field: String, length: Int) {
        val scene = scenes.listed()

        api.ok(api.put(scene.host, "/posts/${scene.post}", api.editBody() + (field to text(length))))

        postField(scene, field) shouldBe text(length)
    }

    private fun refusesPostEdit(field: String, length: Int) {
        val scene = scenes.listed()
        val before = scenes.snapshot(scene)

        shouldBeBadRequest(api.put(scene.host, "/posts/${scene.post}", api.editBody() + (field to text(length))))

        scenes.snapshot(scene) shouldBe before
    }

    private fun createsParty() {
        val host = api.user()

        shouldBeBadRequest(api.post(host, "/parties", api.partyBody(name = text(TITLE_MAX + 1))))
        api.ok(api.post(host, "/parties", api.partyBody(name = text(TITLE_MAX))))

        val rooms = api.ok(api.get(host, "/chat/rooms")).path("rooms").toList()
        api.texts(rooms, "partyName") shouldBe listOf(text(TITLE_MAX))
    }

    private fun renamesParty() {
        val scene = scenes.listed()
        val path = "/parties/${scene.party}"

        api.ok(api.patch(scene.host, path, mapOf("name" to text(TITLE_MAX))))
        shouldBeBadRequest(api.patch(scene.host, path, mapOf("name" to "나".repeat(TITLE_MAX + 1))))

        postField(scene, "title") shouldBe text(TITLE_MAX)
    }

    private fun apply(family: RouteFamily, scene: Scene, user: User, length: Int): Reply =
        api.post(user, "${family.of(scene)}/join-requests", mapOf("applicationNote" to text(length)))

    private fun sentNotes(user: User): List<String> {
        val sent = api.ok(api.get(user, "/notification-center/sent-applications"))
        return api.texts(sent.path("applications").toList(), "applicationNote")
    }

    private fun appliesWithNote(family: RouteFamily) {
        val applicant = api.user()

        api.ok(apply(family, scenes.listed(), applicant, LONG_MAX))

        sentNotes(applicant) shouldBe listOf(text(LONG_MAX))
    }

    private fun refusesNote(family: RouteFamily) {
        val applicant = api.user()

        shouldBeBadRequest(apply(family, scenes.listed(), applicant, LONG_MAX + 1))

        sentNotes(applicant) shouldBe emptyList()
    }

    private companion object {
        const val TITLE_MAX = 20
        const val LONG_MAX = 500
        const val LAT = 37.5
        const val LNG = 127.0
        val TRIP_LENGTH: Duration = Duration.ofDays(2)
    }
}
