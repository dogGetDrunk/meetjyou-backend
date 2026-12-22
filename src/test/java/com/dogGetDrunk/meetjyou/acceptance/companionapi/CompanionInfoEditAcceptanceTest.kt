package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.FIRST_PLACE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.LAST_PLACE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.WIDE_PLAN_TITLE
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
import io.kotest.matchers.shouldNotBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * PUT /posts/{uuid} with a `companion` object has the gates of the old party-info update (AC5); the
 * old app's body still changes post fields only, and a partial object is refused whole (AC6).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionInfoEditAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private class Bad(
        val name: String,
        val status: HttpStatus,
        val errorCode: String? = null,
        val change: (CompanionScenes) -> Map<String, Any?>,
    )

    init {
        extensions(SpringExtension())

        given("AC5 진행 중 동행의 호스트가 보낸 새 본문") {
            then("AC5 정원, 일정, 여행지와 글이 함께 바뀌고 옛 파티 응답에도 보인다") { changesAll() }
            then("AC5 같은 계획서 사본 uuid면 사본이 그대로다") { keepsPlan() }
            then("AC5 내 다른 계획서면 새 사본으로 바뀐다") { switchesPlan() }
            then("AC5 계획서가 없던 동행에 내 계획서를 붙이면 사본이 생긴다") { addsPlan() }
            then("AC5 계획서 uuid가 null이면 사본이 지워진다") { removesPlan { it + ("planUuid" to null) } }
            then("AC5 정원이 현재 인원과 같으면 바뀐다") { capacityAtJoined() }
            then("AC5 이미 시작한 여행도 시작 시각을 바꾸지 않으면 정원이 바뀐다") { startedTrip() }
        }
        given("AC5 옛 파티 정보 수정이 거절하는 값") {
            INVALID.forEach { bad ->
                then("AC5 ${bad.name}: 옛 경로와 같은 ${bad.status.value()} 오류이고 아무것도 안 바뀐다") {
                    refusedLikeOldRoute(bad)
                }
            }
        }
        given("AC5 권한과 완료 상태") {
            then("AC5 멤버와 외부인은 403이고 아무것도 안 바뀐다") { nonHosts() }
            then("AC5 완료된 동행이면 호스트는 409 PARTY_COMPLETED, 멤버는 403이다") { completed() }
        }
        given("AC6 옛 앱 본문과 일부만 든 본문") {
            then("AC6 옛 앱 본문은 글만 바꾸고 동행 정보와 계획서 사본은 그대로다") { oldBody() }
            PARTIAL.forEach { (name, cut) ->
                then("AC6 $name 본문은 400이고 글도 동행도 안 바뀐다") { partial(cut) }
            }
            then("AC6 계획서 uuid 칸을 뺀 새 본문은 사본을 지운다") { removesPlan { it - "planUuid" } }
        }
    }

    private fun edit(scene: Scene, part: Map<String, Any?>, user: User = scene.host): Reply =
        api.put(user, "/posts/${scene.post}", api.editBody() + ("companion" to part))

    private fun planned(): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host))
    }

    private fun copyOf(scene: Scene): String = scenes.planSeen(scene)?.path("uuid")?.asText() ?: error("no plan")

    /** The companion's current values, its plan copy included. */
    private fun current(scene: Scene): Map<String, Any?> = scenes.companionPart() + ("planUuid" to copyOf(scene))

    private fun refused(scene: Scene, part: Map<String, Any?>, user: User = scene.host): Answer {
        val before = scenes.snapshot(scene)
        val reply = edit(scene, part, user)
        withClue("HTTP ${reply.status} ${reply.body}") { scenes.snapshot(scene) shouldBe before }
        return scenes.answer(reply)
    }

    private fun changesAll() {
        val scene = planned()
        val part = mapOf(
            "capacity" to 7, "itinStart" to api.startOf(5).toString(), "itinFinish" to api.startOf(8).toString(),
            "location" to "Busan", "planUuid" to copyOf(scene),
        )

        val reply = edit(scene, part)

        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
        listOf(reply.json, scenes.shown(scene)).forEach { seen ->
            seen.path("capacity").asInt() shouldBe 7
            api.instant(seen, "itinStart") shouldBe api.startOf(5)
            api.instant(seen, "itinFinish") shouldBe api.startOf(8)
            seen.path("location").asText() shouldBe "Busan"
            seen.path("title").asText() shouldBe "수정"
        }
        val old = api.ok(api.get(api.user(Role.ADMIN), "/parties/${scene.party}"))
        old.path("capacity").asInt() shouldBe 7
        old.path("destination").asText() shouldBe "Busan"
    }

    private fun keepsPlan() {
        val scene = planned()
        val before = scenes.planSeen(scene).toString()

        val reply = api.ok(edit(scene, current(scene) + ("capacity" to 5)))

        reply.path("planUuid").asText() shouldBe copyOf(scene)
        scenes.planSeen(scene).toString() shouldBe before
    }

    private fun switchesPlan() {
        val scene = planned()
        val old = copyOf(scene)
        val other = scenes.widePlan(scene.host)

        api.ok(edit(scene, current(scene) + ("planUuid" to other.toString())))

        val plan = scenes.planSeen(scene) ?: error("no plan")
        plan.path("title").asText() shouldBe WIDE_PLAN_TITLE
        scenes.places(plan) shouldBe listOf(FIRST_PLACE, LAST_PLACE)
        plan.path("uuid").asText() shouldNotBe old
        plan.path("uuid").asText() shouldNotBe other.toString()
        scenes.childRows(scene.postId)["companion_plan"] shouldBe 1L
    }

    private fun addsPlan() {
        val scene = scenes.listed()
        val plan = api.personalPlan(scene.host)

        api.ok(edit(scene, scenes.companionPart(plan)))

        copyOf(scene) shouldNotBe plan.toString()
        scenes.shown(scene).path("planUuid").asText() shouldBe copyOf(scene)
    }

    private fun removesPlan(change: (Map<String, Any?>) -> Map<String, Any?>) {
        val scene = planned()

        val reply = api.ok(edit(scene, change(current(scene))))

        reply.path("planUuid").isNull shouldBe true
        scenes.planSeen(scene) shouldBe null
        scenes.childRows(scene.postId)["companion_plan"] shouldBe 0L
    }

    private fun capacityAtJoined() {
        val scene = planned()
        scenes.member(scene)

        api.ok(edit(scene, current(scene) + ("capacity" to 2)))

        scenes.shown(scene).path("capacity").asInt() shouldBe 2
    }

    // Creation refuses a past start, so the row is moved back to stand for a trip that has begun.
    private fun startedTrip() {
        val scene = scenes.listed()
        api.jdbc.update("UPDATE post SET itin_start = DATEADD(DAY, -10, itin_start) WHERE id = ?", scene.postId)
        val start = scenes.shown(scene).path("itinStart").asText()

        api.ok(edit(scene, scenes.companionPart() + mapOf("itinStart" to start, "capacity" to 6)))

        scenes.shown(scene).path("capacity").asInt() shouldBe 6
        api.instant(scenes.shown(scene), "itinStart") shouldBe Instant.parse(start)
    }

    private fun refusedLikeOldRoute(bad: Bad) {
        val scene = planned()
        scenes.member(scene)
        val part = current(scene) + bad.change(scenes)

        val new = refused(scene, part)

        new.status shouldBe bad.status.value()
        if (bad.errorCode != null) new.errorCode shouldBe bad.errorCode
        new shouldBe scenes.answer(api.put(scene.host, "/parties/${scene.party}", part))
    }

    private fun nonHosts() {
        val scene = planned()
        val part = current(scene) + ("capacity" to 5)
        val member = scenes.member(scene)

        listOf(member, api.user()).forEach {
            refused(scene, part, it).status shouldBe HttpStatus.FORBIDDEN.value()
        }
    }

    private fun completed() {
        val scene = planned()
        val member = scenes.member(scene)
        val part = current(scene) + ("capacity" to 5)
        api.complete(scene.host, scene.party)

        refused(scene, part) shouldBe Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED")
        refused(scene, part, member).status shouldBe HttpStatus.FORBIDDEN.value()
    }

    private fun oldBody() {
        val scene = planned()
        val before = scenes.shown(scene)
        val plan = scenes.planSeen(scene).toString()

        api.ok(api.put(scene.host, "/posts/${scene.post}", api.editBody()))

        val after = scenes.shown(scene)
        after.path("title").asText() shouldBe "수정"
        after.path("content").asText() shouldBe "수정 내용"
        COMPANION_FIELDS.forEach { field ->
            withClue(field) { after.path(field).toString() shouldBe before.path(field).toString() }
        }
        scenes.planSeen(scene).toString() shouldBe plan
    }

    private fun partial(cut: (Map<String, Any?>) -> Map<String, Any?>) {
        val scene = planned()
        refused(scene, cut(current(scene))).status shouldBe HttpStatus.BAD_REQUEST.value()
    }

    private companion object {
        const val BELOW_JOINED = "PARTY_CAPACITY_BELOW_JOINED"
        val COMPANION_FIELDS = listOf(
            "capacity", "joined", "itinStart", "itinFinish", "location", "region", "place", "planUuid", "postStatus",
        )
        val PARTIAL: Map<String, (Map<String, Any?>) -> Map<String, Any?>> = mapOf(
            "정원이 빠진" to { it - "capacity" },
            "시작이 빠진" to { it - "itinStart" },
            "끝이 빠진" to { it - "itinFinish" },
            "여행지가 빠진" to { it - "location" },
            "계획서 uuid만 든" to { it.filterKeys { key -> key == "planUuid" } },
            "동행 칸이 빈" to { emptyMap() },
        )

        fun yesterday(): String = Instant.now().minus(Duration.ofDays(1)).toString()

        fun othersPlan(scenes: CompanionScenes): String = scenes.api.personalPlan(scenes.api.user()).toString()

        val INVALID = listOf(
            Bad("바뀐 시작이 과거", HttpStatus.BAD_REQUEST) { mapOf("itinStart" to yesterday()) },
            Bad("인원 2명에 정원 1", HttpStatus.CONFLICT, BELOW_JOINED) { mapOf("capacity" to 1) },
            Bad("정원 0", HttpStatus.BAD_REQUEST) { mapOf("capacity" to 0) },
            Bad("정원 11", HttpStatus.BAD_REQUEST) { mapOf("capacity" to 11) },
            Bad("시작과 같은 끝", HttpStatus.BAD_REQUEST) { mapOf("itinFinish" to it.api.startOf(2).toString()) },
            Bad("빈 여행지", HttpStatus.BAD_REQUEST) { mapOf("location" to " ") },
            Bad("남의 계획서", HttpStatus.FORBIDDEN) { mapOf("planUuid" to othersPlan(it)) },
            Bad("없는 계획서", HttpStatus.NOT_FOUND) { mapOf("planUuid" to UUID.randomUUID().toString()) },
            Bad("다른 동행의 계획서 사본", HttpStatus.NOT_FOUND) {
                val host = it.api.user()
                val other = it.listed(host, planUuid = it.api.personalPlan(host))
                mapOf("planUuid" to it.planSeen(other)?.path("uuid")?.asText())
            },
            Bad("과거 시작이면서 모자란 정원", HttpStatus.BAD_REQUEST) {
                mapOf("itinStart" to yesterday(), "capacity" to 1)
            },
            Bad("모자란 정원이면서 남의 계획서", HttpStatus.CONFLICT, BELOW_JOINED) {
                mapOf("capacity" to 1, "planUuid" to othersPlan(it))
            },
        )
    }
}
