package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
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
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/** Members, ban and leave under /posts/{uuid} behave as the old routes do (AC10). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class MemberRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC10 새 멤버 목록") {
            then("AC10 옛 목록과 같은 사람, 역할, 순서이고 옛 별칭 키가 없다") { memberList() }
            then("AC10 멤버가 아니면 403이다") { memberListGate() }
        }
        given("AC10 강퇴") {
            then("AC10 멤버의 강퇴는 403, 자기 강퇴는 400, 호스트의 강퇴는 204이고 강퇴된 사람은 못 들어온다") {
                scenes.onBoth(::banStory).map { it.status } shouldBe
                    listOf(FORBIDDEN, BAD_REQUEST, NO_CONTENT, FORBIDDEN, CONFLICT)
            }
        }
        RouteFamily.entries.forEach { family ->
            given("AC10 $family 경로로 나가기") {
                then("AC10 $family 멤버가 나가면 인원이 줄고 호스트는 그대로다") { memberLeaves(family) }
                then("AC10 $family 멤버가 있는 호스트가 나가면 먼저 합류한 멤버가 호스트가 된다") { handOver(family) }
                then("AC10 $family 혼자인 호스트가 나가면 동행이 지워지고 대기 신청자가 알림을 받는다") {
                    loneHostLeaves(family)
                }
                then("AC10 $family 완료된 동행의 호스트가 나가면 위임 없이 나가기만 된다") { leavesCompleted(family) }
            }
        }
        given("AC10 멤버가 아닌 사람의 나가기") {
            then("AC10 외부인은 403, 대기 신청자는 409다") {
                scenes.onBoth(::strangersLeave).map { it.status } shouldBe listOf(FORBIDDEN, CONFLICT)
            }
        }
    }

    private fun roles(family: RouteFamily, scene: Scene, by: User): Map<String, String> =
        api.ok(scenes.members(family, scene, by))
            .associate { it.path("userUuid").asText() to it.path("role").asText() }

    private fun memberList() {
        val scene = scenes.listed()
        val first = scenes.member(scene)
        Thread.sleep(PAUSE_MILLIS)
        val second = scenes.member(scene)

        val reply = scenes.members(NEW, scene, first)

        val items = api.ok(reply).toList()
        api.texts(items, "userUuid").toSet() shouldBe listOf(scene.host, first, second).map { "${it.uuid}" }.toSet()
        items.forEach { scenes.keys(it) shouldBe MEMBER_KEYS }
        val old = api.ok(scenes.members(OLD, scene, first)).toList()
        MEMBER_KEYS.forEach { key -> api.texts(items, key) shouldBe api.texts(old, key) }
        scenes.shouldSpeakPost(reply, scene)
    }

    private fun memberListGate() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        listOf(applicant, api.user()).forEach {
            scenes.answer(scenes.members(NEW, scene, it)) shouldBe scenes.answer(scenes.members(OLD, scene, it))
            scenes.members(NEW, scene, it).status shouldBe FORBIDDEN
        }
    }

    private fun banStory(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val target = scenes.member(scene)
        val other = scenes.member(scene)

        val answers = listOf(
            scenes.ban(family, scene, other, by = target),
            scenes.ban(family, scene, scene.host),
            scenes.ban(family, scene, target),
            scenes.members(family, scene, target),
            scenes.request(family, scene, target),
        )

        scenes.shown(scene).path("joined").asInt() shouldBe 2
        roles(family, scene, other).keys shouldBe setOf("${scene.host.uuid}", "${other.uuid}")
        return answers.map { scenes.answer(it) }
    }

    private fun memberLeaves(family: RouteFamily) {
        val scene = scenes.listed()
        val leaver = scenes.member(scene)
        val stayer = scenes.member(scene)

        scenes.leave(family, scene, leaver).status shouldBe NO_CONTENT

        roles(family, scene, stayer) shouldBe mapOf("${scene.host.uuid}" to HOST, "${stayer.uuid}" to MEMBER)
        scenes.shown(scene).path("joined").asInt() shouldBe 2
        scenes.pushes(stayer, DELEGATED).shouldBeEmpty()
    }

    private fun handOver(family: RouteFamily) {
        val scene = scenes.listed()
        val first = scenes.member(scene)
        Thread.sleep(PAUSE_MILLIS)
        val second = scenes.member(scene)
        val waiting = scenes.applicant(scene)

        scenes.leave(family, scene, scene.host).status shouldBe NO_CONTENT

        roles(family, scene, second) shouldBe mapOf("${first.uuid}" to HOST, "${second.uuid}" to MEMBER)
        scenes.pushes(first, DELEGATED).size shouldBe 1
        scenes.pushes(second, DELEGATED).shouldBeEmpty()
        val requests = api.ok(scenes.pending(family, scene, by = first)).path("requests").toList()
        api.texts(requests, "userUuid") shouldContain waiting.uuid.toString()
        scenes.pending(family, scene, by = scene.host).status shouldBe FORBIDDEN
    }

    private fun loneHostLeaves(family: RouteFamily) {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))
        val applicants = List(2) { scenes.applicant(scene) }

        scenes.leave(family, scene, host).status shouldBe NO_CONTENT

        api.postRow(scene.party) shouldBe null
        scenes.childRows(scene.postId).filterValues { it != 0L } shouldBe emptyMap()
        applicants.map { scenes.pushes(it, "PARTY_DELETED").size } shouldBe listOf(1, 1)
    }

    private fun leavesCompleted(family: RouteFamily) {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        api.complete(scene.host, scene.party)

        scenes.leave(family, scene, scene.host).status shouldBe NO_CONTENT

        roles(family, scene, member) shouldBe mapOf("${member.uuid}" to MEMBER)
        scenes.pushes(member, DELEGATED).shouldBeEmpty()
    }

    private fun strangersLeave(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        return listOf(api.user(), applicant).map { scenes.answer(scenes.leave(family, scene, it)) }
    }

    private companion object {
        const val HOST = "HOST"
        const val MEMBER = "MEMBER"
        const val DELEGATED = "PARTY_HOST_DELEGATED"
        const val PAUSE_MILLIS = 20L
        val NO_CONTENT = HttpStatus.NO_CONTENT.value()
        val BAD_REQUEST = HttpStatus.BAD_REQUEST.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val CONFLICT = HttpStatus.CONFLICT.value()
        val MEMBER_KEYS = setOf("userUuid", "nickname", "hasProfileImage", "isWithdrawn", "role", "appliedAt")
    }
}
