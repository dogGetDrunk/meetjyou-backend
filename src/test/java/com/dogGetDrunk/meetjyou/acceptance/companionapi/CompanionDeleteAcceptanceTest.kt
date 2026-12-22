package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.POLICY_VIOLATION
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.Collections
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * DELETE /posts/{uuid} deletes the whole companion: refused while another member is in it (AC12), for
 * anyone but the current host, once completed or for an unknown post (AC13), and otherwise complete
 * with its notifications, image cleanup and chat disconnection (AC14).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionDeleteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api
    private val deleted: MutableList<String> = Collections.synchronizedList(mutableListOf())

    init {
        extensions(SpringExtension())

        beforeEach {
            deleted.clear()
            Mockito.doAnswer { invocation ->
                deleted += invocation.getArgument<DeleteObjectRequest>(0).objectName
                DeleteObjectResponse.builder().build()
            }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
        }

        given("AC12 다른 JOINED 멤버가 있는 진행 중 동행") {
            then("AC12 호스트의 삭제는 409 COMPANION_HAS_MEMBERS이고 아무것도 안 지워지고 알림도 없다") { hasMembers() }
        }
        given("AC13 삭제할 수 없는 사람과 상태") {
            then("AC13 멤버, 대기 신청자, 외부인은 403이다") { nonHosts() }
            then("AC13 호스트를 넘기고 나간 사람은 403이다") { formerHost() }
            then("AC13 완료된 동행은 멤버가 있든 없든 호스트에게 409 PARTY_COMPLETED, 멤버에게 403이다") { completed() }
            then("AC13 없는 uuid, 숨은 초안, 옛 파티 uuid는 404다") { unknownPosts() }
        }
        given("AC14 호스트 혼자인 진행 중 동행") {
            then("AC14 대기 신청 0건이면 전부 지워지고 삭제 알림이 없다") { deletesAll(applicantCount = 0) }
            then("AC14 대기 신청 2건이면 전부 지워지고 신청자마다 PARTY_DELETED가 하나다") {
                deletesAll(applicantCount = 2)
            }
            then("AC14 모집글 이미지 둘이 한 번씩 정리된다") { cleansImages() }
            then("AC14 호스트의 채팅 접속이 COMPANION_DELETED로 끊긴다") { closesChat() }
            then("AC14 나가기로 끊길 때의 사유는 지금처럼 MEMBER_LEFT다") { leaveKeepsReason() }
            then("AC14 지운 뒤 새 상세와 옛 조회, 다시 삭제가 404이고 목록과 채팅방에서 빠진다") { goneAfterwards() }
            then("AC14 거절된 신청자는 알림을 받지 않는다") { rejectedApplicant() }
            then("AC14 원본 계획서와 호스트의 다른 동행은 남는다") { keepsOthers() }
        }
        given("AC14 멤버가 나갔거나 강퇴되어 다시 혼자인 호스트") {
            then("AC14 나간 멤버만 있으면 지워진다") { deletesAfter { scene, user -> scenes.leave(OLD, scene, user) } }
            then("AC14 강퇴된 멤버만 있으면 지워진다") { deletesAfter { scene, user -> scenes.ban(OLD, scene, user) } }
        }
    }

    private fun delete(scene: Scene, by: User = scene.host): Reply = api.delete(by, "/posts/${scene.post}")

    private fun planned(): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host))
    }

    private fun connect(scene: Scene, user: User = scene.host): RoomSocket =
        RoomSocket.connect(scenes.port, scenes.room(scene), api.token(user))

    private fun leaveMessage(scene: Scene) {
        val room = scenes.room(scene)
        connect(scene).use { socket ->
            socket.isAccepted() shouldBe true
            socket.subscribe("/sub/chat/room/$room").say(room, "안녕")
            socket.awaitBody { it.path("body").asText() == "안녕" }
        }
    }

    private fun refused(scene: Scene, by: User): Answer {
        val before = scenes.snapshot(scene)
        val reply = delete(scene, by)
        withClue("HTTP ${reply.status} ${reply.body}") { scenes.snapshot(scene) shouldBe before }
        return scenes.answer(reply)
    }

    private fun hasMembers() {
        val scene = planned()
        val everyone = listOf(scene.host, scenes.member(scene), scenes.applicant(scene))
        leaveMessage(scene)
        val roomId = scenes.roomId(scene)
        val pushesBefore = everyone.map { scenes.pushes(it).size }

        refused(scene, scene.host) shouldBe Answer(CONFLICT, "COMPANION_HAS_MEMBERS")

        api.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", roomId) shouldBe 1L
        everyone.map { scenes.pushes(it).size } shouldBe pushesBefore
        deleted.filter { scene.post.toString() in it }.shouldBeEmpty()
    }

    private fun nonHosts() {
        val scene = planned()
        listOf(scenes.member(scene), scenes.applicant(scene), api.user()).forEach {
            refused(scene, it).status shouldBe FORBIDDEN
        }
    }

    private fun formerHost() {
        val scene = scenes.listed()
        val successor = scenes.member(scene)
        api.ok(scenes.leave(OLD, scene, scene.host))

        delete(scene, scene.host).status shouldBe FORBIDDEN

        api.ok(api.get(successor, "/posts/${scene.post}"))
        scenes.childRows(scene.postId)["companion_member"] shouldBe 2L
    }

    private fun completed() {
        val alone = planned()
        val together = planned()
        val member = scenes.member(together)
        listOf(alone, together).forEach { api.complete(it.host, it.party) }

        listOf(alone, together).forEach {
            refused(it, it.host) shouldBe Answer(CONFLICT, "PARTY_COMPLETED")
        }
        refused(together, member).status shouldBe FORBIDDEN
    }

    private fun unknownPosts() {
        val scene = scenes.listed()
        val draft = scenes.draft(scene.host)

        listOf(UUID.randomUUID(), draft.post, scene.party).forEach {
            api.shouldFail(api.delete(scene.host, "/posts/$it"), HttpStatus.NOT_FOUND, "POST_NOT_FOUND")
        }

        api.postRow(draft.party)?.hidden shouldBe true
        scenes.childRows(draft.postId)["companion_member"] shouldBe 1L
        api.ok(api.get(scene.host, "/posts/${scene.post}"))
    }

    private fun deletesAll(applicantCount: Int) {
        val scene = planned()
        val applicants = List(applicantCount) { scenes.applicant(scene) }
        leaveMessage(scene)
        api.ok(api.get(api.user(), "/posts/${scene.post}"))
        val roomId = scenes.roomId(scene)
        val planId = api.count("SELECT id FROM companion_plan WHERE post_id = ?", scene.postId)

        api.ok(delete(scene))

        api.count("SELECT COUNT(*) FROM post WHERE id = ?", scene.postId) shouldBe 0L
        scenes.childRows(scene.postId).filterValues { it != 0L } shouldBe emptyMap()
        api.count("SELECT COUNT(*) FROM companion_plan_marker WHERE companion_plan_id = ?", planId) shouldBe 0L
        api.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", roomId) shouldBe 0L
        api.count("SELECT COUNT(*) FROM chat_participant WHERE room_id = ?", roomId) shouldBe 0L
        applicants.forEach { applicant ->
            val push = scenes.pushes(applicant, DELETED).single()
            push.data.path("partyUuid").asText() shouldBe scene.party.toString()
        }
        val told = "SELECT COUNT(*) FROM notification_outbox WHERE type = 'PARTY_DELETED' AND data_json LIKE ?"
        api.count(told, "%${scene.party}%") shouldBe applicantCount.toLong()
    }

    private suspend fun cleansImages() {
        val scene = scenes.listed()
        val images = listOf("original", "thumbnail").map { "image/post/${scene.post}-$it.jpg" }

        api.ok(delete(scene))

        eventually(EVENT_WAIT) {
            deleted.toList().filter { scene.post.toString() in it } shouldContainExactlyInAnyOrder images
        }
    }

    private fun closesChat() {
        val scene = scenes.listed()
        connect(scene).use { socket ->
            socket.isAccepted() shouldBe true

            api.ok(delete(scene))

            val status = socket.awaitClose()
            status.code shouldBe POLICY_VIOLATION
            status.reason shouldBe "COMPANION_DELETED"
        }
    }

    private fun leaveKeepsReason() {
        val scene = scenes.listed()
        connect(scene).use { socket ->
            socket.isAccepted() shouldBe true
            api.ok(scenes.leave(OLD, scene, scene.host))
            socket.awaitClose().reason shouldBe "MEMBER_LEFT"
        }
    }

    private fun goneAfterwards() {
        val scene = scenes.listed()

        api.ok(delete(scene))

        api.get(scene.host, "/posts/${scene.post}").status shouldBe NOT_FOUND
        api.get(api.user(Role.ADMIN), "/parties/${scene.party}").status shouldBe NOT_FOUND
        delete(scene).status shouldBe NOT_FOUND
        api.total(api.ok(api.get(scene.host, "/users/me/parties"))) shouldBe 0L
        api.total(api.ok(api.get(scene.host, "/users/me/posts"))) shouldBe 0L
        api.ok(api.get(scene.host, "/chat/rooms")).path("rooms").toList().shouldBeEmpty()
    }

    private fun rejectedApplicant() {
        val scene = scenes.listed()
        val rejected = scenes.applicant(scene)
        api.ok(scenes.decide(OLD, scene, rejected, REJECT))

        api.ok(delete(scene))

        scenes.pushes(rejected, DELETED).shouldBeEmpty()
        scenes.childRows(scene.postId)["companion_application"] shouldBe 0L
    }

    private fun keepsOthers() {
        val host = api.user()
        val source = api.personalPlan(host)
        val doomed = scenes.listed(host, planUuid = source)
        val other = scenes.listed(host, planUuid = source)
        val before = scenes.snapshot(other)

        api.ok(delete(doomed))

        scenes.snapshot(other) shouldBe before
        scenes.places(api.ok(api.get(host, "/plans/$source"))).size shouldBe 1
    }

    private fun deletesAfter(removeMember: (Scene, User) -> Reply) {
        val scene = scenes.listed()
        val former = scenes.member(scene)
        api.ok(removeMember(scene, former))

        api.ok(delete(scene))

        api.postRow(scene.party) shouldBe null
        scenes.childRows(scene.postId).filterValues { it != 0L } shouldBe emptyMap()
        scenes.pushes(former, DELETED).shouldBeEmpty()
    }

    private companion object {
        const val DELETED = "PARTY_DELETED"
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val NOT_FOUND = HttpStatus.NOT_FOUND.value()
        val CONFLICT = HttpStatus.CONFLICT.value()
        val EVENT_WAIT = 10.seconds
    }
}
