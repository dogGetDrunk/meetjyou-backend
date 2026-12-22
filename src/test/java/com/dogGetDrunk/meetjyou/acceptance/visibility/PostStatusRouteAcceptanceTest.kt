package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Push
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.AUTO_REJECTED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.CLOSED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.STATUSES
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
 * PATCH /posts/{uuid}/status with its three values: back and forth while recruiting (AC14), completing as the
 * old route does (AC15), what a completed post still answers (AC16), and who may change anything (AC17).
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
class PostStatusRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    private enum class Way { STATUS_ROUTE, OLD_COMPLETE }

    /** An automatic rejection push without the ids that differ from one companion to the next. */
    private data class Notice(val title: String, val body: String, val dataKeys: Set<String>, val keyForm: String)

    private data class RoomNotice(
        val keys: Set<String>,
        val ownParty: Boolean,
        val ownPost: Boolean,
        val byHost: Boolean,
    )

    private data class Ending(
        val status: String,
        val postStatus: String,
        val progress: String,
        val applications: List<String?>,
        val notices: List<List<Notice>>,
        val bystanderNotices: Int,
        val room: RoomNotice,
    )

    init {
        extensions(SpringExtension())

        given("AC14 모집 중과 모집 마감 사이의 상태 변경") {
            listOf(PUBLIC, PRIVATE).forEach { flags ->
                then("AC14 $flags 글: 보낸 상태로 바뀌고 공개 여부는 그대로다") { movesBetween(flags) }
            }
            then("AC14 없는 상태 이름은 400이고 아무것도 안 바뀐다") { unknownStatus() }
        }
        listOf(0, 2).forEach { pending ->
            given("AC15 대기 신청 ${pending}건인 모집글에 완료를 보냄") {
                then("AC15 대기 ${pending}건: 상태, 자동 거절, 알림, 채팅방 알림이 옛 완료와 같다") { completesAsOldRoute(pending) }
            }
        }
        given("AC15 모집 마감인 모집글에 완료를 보냄") {
            then("AC15 완료가 되고 공개 여부는 그대로다") { completesClosed() }
        }
        Way.entries.forEach { way ->
            given("AC16 완료된 모집글 ($way)") {
                then("AC16 $way: 완료를 다시 보내면 성공이고 알림이 다시 가지 않는다") { retries(way) }
                then("AC16 $way: 모집 중, 모집 마감, 공개 여부 수정은 409이고 아무것도 안 바뀐다") { refusesChanges(way) }
            }
        }
        given("AC17 호스트가 아닌 사람") {
            then("AC17 상태와 공개 여부 변경이 모두 403이고 아무것도 안 바뀐다") { onlyHost() }
            then("AC17 완료된 모집글에서도 403이 먼저다") { onlyHostWhenCompleted() }
        }
        given("AC17 없는 모집글과 숨은 초안") {
            then("AC17 완료를 보내면 404이고 초안은 그대로다") { notFound() }
        }
    }

    private fun shouldShow(node: JsonNode, status: String, postStatus: String) {
        withClue("$node") {
            node.path("status").asText() shouldBe status
            node.path("postStatus").asText() shouldBe postStatus
        }
    }

    private fun movesBetween(flags: Map<String, Any?>) {
        val scene = posts.made(flags = flags)
        shouldShow(posts.detail(scene), RECRUITING, RECRUITING)

        listOf(CLOSED, CLOSED, RECRUITING, RECRUITING, CLOSED).forEach { status ->
            val changed = posts.setStatus(scene, status)

            withClue(changed.body) { changed.status shouldBe HttpStatus.OK.value() }
            changed.json.path("uuid").asText() shouldBe scene.post.toString()
            changed.json.path("status").asText() shouldBe status
            val shown = posts.detail(scene)
            shouldShow(shown, status, status)
            posts.isPublic(shown) shouldBe (flags == PUBLIC)
        }
    }

    private fun unknownStatus() {
        val scene = posts.made()
        val before = scenes.snapshot(scene)

        listOf("ONGOING", "CLOSED", "").forEach { status ->
            withClue(status) { posts.setStatus(scene, status).status shouldBe HttpStatus.BAD_REQUEST.value() }
        }

        scenes.snapshot(scene) shouldBe before
    }

    private fun finish(way: Way, scene: Scene): Reply = when (way) {
        Way.STATUS_ROUTE -> posts.setStatus(scene, COMPLETED)
        Way.OLD_COMPLETE -> scenes.complete(OLD, scene)
    }

    private fun completesAsOldRoute(pending: Int) {
        val seen = ending(Way.STATUS_ROUTE, pending)

        seen.status shouldBe COMPLETED
        seen.postStatus shouldBe CLOSED
        seen.progress shouldBe "COMPLETED"
        seen.applications shouldBe List(pending) { "REJECTED" }
        seen.notices.map { it.size } shouldBe List(pending) { 1 }
        seen.bystanderNotices shouldBe 0
        seen shouldBe ending(Way.OLD_COMPLETE, pending)
    }

    private fun ending(way: Way, pending: Int): Ending {
        val scene = posts.made()
        val member = scenes.member(scene)
        val applicants = List(pending) { scenes.applicant(scene) }
        posts.watch(scene, member).use { socket ->
            val reply = finish(way, scene)
            api.ok(reply)
            if (way == Way.STATUS_ROUTE) reply.json.path("status").asText() shouldBe COMPLETED
            val event = socket.awaitBody { it.path("type").asText() == ROOM_COMPLETED }
            val shown = posts.detail(scene)
            return Ending(
                shown.path("status").asText(), shown.path("postStatus").asText(), scenes.progress(scene),
                applicants.map { scenes.applicationStatus(it, scene) },
                applicants.map { user -> scenes.pushes(user, AUTO_REJECTED).map { noticeOf(it, scene, user) } },
                listOf(scene.host, member).sumOf { scenes.pushes(it, AUTO_REJECTED).size },
                roomNoticeOf(event, scene),
            )
        }
    }

    private fun noticeOf(push: Push, scene: Scene, user: User): Notice {
        val form = push.dedupKey.replace(scene.party.toString(), "party").replace(user.uuid.toString(), "user")
        return Notice(push.title, push.body, scenes.keys(push.data), form.substringBeforeLast(":"))
    }

    private fun roomNoticeOf(event: JsonNode, scene: Scene): RoomNotice = RoomNotice(
        scenes.keys(event),
        event.path("partyUuid").asText() == scene.party.toString(),
        event.path("postUuid").asText() == scene.post.toString(),
        event.path("actorUserUuid").asText() == scene.host.uuid.toString(),
    )

    private fun completesClosed() {
        val scene = posts.made(flags = PRIVATE)
        api.ok(posts.setStatus(scene, CLOSED))

        val reply = posts.setStatus(scene, COMPLETED)

        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
        val shown = posts.detail(scene)
        shouldShow(shown, COMPLETED, CLOSED)
        posts.isPublic(shown) shouldBe false
    }

    private fun retries(way: Way) {
        val scene = posts.made()
        val leaver = scenes.member(scene)
        val applicant = scenes.applicant(scene)
        posts.watch(scene, scene.host).use { socket ->
            api.ok(finish(way, scene))
            val before = scenes.snapshot(scene)

            val again = posts.setStatus(scene, COMPLETED)

            withClue(again.body) { again.status shouldBe HttpStatus.OK.value() }
            again.json.path("status").asText() shouldBe COMPLETED
            scenes.complete(OLD, scene).status shouldBe HttpStatus.NO_CONTENT.value()
            scenes.snapshot(scene) shouldBe before
            scenes.pushes(applicant, AUTO_REJECTED).size shouldBe 1
            // Leaving a completed companion is allowed and marks the end of what the room was told.
            api.ok(scenes.leave(NEW, scene, leaver))
            val told = posts.eventsBefore(socket, "MEMBER_LEFT")
            told.count { it.path("type").asText() == ROOM_COMPLETED } shouldBe 1
        }
    }

    private fun refusesChanges(way: Way) {
        val scene = posts.made(flags = PRIVATE)
        api.ok(finish(way, scene))
        val before = scenes.snapshot(scene)

        val replies = listOf(
            posts.setStatus(scene, RECRUITING), posts.setStatus(scene, CLOSED),
            posts.edit(scene, PUBLIC), posts.edit(scene, PRIVATE),
        )

        replies.map { scenes.answer(it) } shouldBe
            List(replies.size) { Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED") }
        scenes.snapshot(scene) shouldBe before
        shouldShow(posts.detail(scene), COMPLETED, CLOSED)
    }

    private fun writes(scene: Scene, by: User): List<Int> =
        STATUSES.map { posts.setStatus(scene, it, by).status } +
            listOf(PRIVATE, PUBLIC).map { posts.edit(scene, it, by).status }

    private fun onlyHost() {
        val scene = posts.made()
        val applicant = scenes.applicant(scene)
        val callers = listOf(scenes.member(scene), applicant, api.user())
        val before = scenes.snapshot(scene)

        callers.forEach { caller -> writes(scene, caller) shouldBe List(5) { FORBIDDEN } }

        scenes.snapshot(scene) shouldBe before
        scenes.applicationStatus(applicant, scene) shouldBe "PENDING"
        scenes.pushes(applicant, AUTO_REJECTED).size shouldBe 0
    }

    private fun onlyHostWhenCompleted() {
        val scene = posts.made()
        val member = scenes.member(scene)
        api.complete(scene.host, scene.party)

        listOf(member, api.user()).forEach { caller -> writes(scene, caller) shouldBe List(5) { FORBIDDEN } }
    }

    private fun notFound() {
        val draft = scenes.draft()
        val unknown = draft.copy(post = draft.party)

        listOf(draft, unknown).forEach {
            posts.setStatus(it, COMPLETED).status shouldBe HttpStatus.NOT_FOUND.value()
        }

        scenes.progress(draft) shouldBe "PLANNING"
    }

    private companion object {
        const val ROOM_COMPLETED = "PARTY_COMPLETED"
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
    }
}
