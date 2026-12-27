package com.dogGetDrunk.meetjyou.acceptance.sentread

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

/**
 * Reading one sent application by its post (AC6 to AC8, AC12, AC20), what the request must refuse without
 * changing anything (AC9 to AC11, AC13, AC21), and the bulk read next to it (AC14).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class SentApplicationReadAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** The whole sent list as its owner sees it; [read] is by party uuid, which a draft has too. */
    private data class Inbox(val pending: Int, val changed: Int, val total: Long, val read: Map<String, Boolean>)

    init {
        extensions(SpringExtension())
        readingOne()
        nothingToRead()
        badRequests()
        hiddenFromList()
        wholeList()
    }

    private fun readingOne() {
        given("AC6 수락된 신청과 거절된 신청이 안 읽음일 때 1건 읽음") {
            listOf(APPROVE, REJECT).forEach { verdict ->
                then("AC6 $verdict 된 신청의 postUuid로 읽으면 그 건만 읽음이고 changedCount는 1이다") { readsOnly(verdict) }
            }
            then("AC6 완료로 자동 거절된 신청도 204이고 읽음이 된다") { readsAfterCompletion() }
        }
        given("AC7 이미 읽은 신청") {
            then("AC7 다시 읽음을 요청하면 204이고 아무것도 바뀌지 않는다") { readsTwice() }
        }
        given("AC8 아직 결정되지 않은 신청에 읽음 요청") {
            listOf(APPROVE, REJECT).forEach { verdict ->
                then("AC8 204이고 나중에 $verdict 되면 안 읽음으로 나타난다") { readsBeforeDecision(verdict) }
            }
        }
        given("AC12 거절된 뒤 다시 신청해 또 거절된 모집글") {
            then("AC12 최근 신청이 읽음이 되고 changedCount에서 빠진다") { readsLatest() }
        }
        given("AC20 같은 모집글에 두 사람의 결과가 안 읽음") {
            listOf(0, 1).forEach { reader ->
                then("AC20 ${reader + 1}번째 신청자가 읽으면 그 사람의 신청만 읽음이다") { readsOwn(reader) }
            }
        }
    }

    private fun nothingToRead() {
        given("AC9 다른 사람만 신청한 모집글") {
            then("AC9 신청하지 않은 사람의 요청은 404이고 신청자의 결과는 안 읽음 그대로다") { othersOnly(byHost = false) }
            then("AC9 호스트의 요청도 404이고 신청자의 결과는 안 읽음 그대로다") { othersOnly(byHost = true) }
        }
        given("AC10 읽을 신청이 없는 모집글") {
            then("AC10 없는 모집글은 404다") { shouldBeMissing(read(api.user(), UUID.randomUUID())) }
            then("AC10 신청한 적 없는 모집글은 404다") { shouldBeMissing(read(api.user(), scenes.listed().post)) }
            then("AC10 신청을 취소한 모집글은 404다") { cancelled() }
            then("AC10 모집글 uuid 대신 옛 파티 uuid를 보내면 404이고 안 읽음 그대로다") { partyUuid() }
        }
    }

    private fun badRequests() {
        given("AC11 잘못된 요청") {
            listOf("not-a-uuid", "12345").forEach { value ->
                then("AC11 postUuid 자리의 $value 는 400이다") {
                    read(api.user(), value).status shouldBe HttpStatus.BAD_REQUEST.value()
                }
            }
            then("AC11 로그인하지 않으면 401이고 안 읽음 그대로다") { anonymous() }
        }
    }

    private fun hiddenFromList() {
        given("AC13 수락된 뒤 보낸 신청 목록에서 사라진 신청") {
            then("AC13 나간 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, member -> scenes.leave(NEW, scene, member) }
            }
            then("AC13 강퇴된 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, member -> scenes.ban(NEW, scene, member) }
            }
            then("AC13 호스트를 넘겨받은 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, _ -> scenes.leave(NEW, scene, scene.host) }
            }
        }
    }

    private fun wholeList() {
        given("AC14 기존 전체 읽음") {
            then("AC14 수락과 거절 결과가 모두 읽음이 된다") { readsAll(afterOne = false) }
            then("AC14 1건을 읽은 뒤에도 나머지까지 모두 읽음이 된다") { readsAll(afterOne = true) }
        }
        given("AC21 모집글을 아직 쓰지 않은 옛 방식 동행에 보낸 신청") {
            then("AC21 숨은 모집글 uuid로는 404이고 전체 읽음으로 읽음이 된다") { draftApplication() }
            then("AC21 모집글을 쓴 뒤에는 그 postUuid로 읽을 수 있다") { publishedLater() }
        }
    }

    private fun read(user: User, post: Any): Reply = api.post(user, "$SENT/$post/read")

    private fun readAll(user: User): Reply = api.post(user, "$SENT/read")

    private fun shouldBeDone(reply: Reply) {
        withClue("HTTP ${reply.status} ${reply.body}") {
            reply.status shouldBe HttpStatus.NO_CONTENT.value()
            reply.body.isNullOrEmpty() shouldBe true
        }
    }

    private fun shouldBeMissing(reply: Reply) = api.shouldFail(reply, HttpStatus.NOT_FOUND, NOT_FOUND_CODE)

    private fun sent(user: User): JsonNode = api.ok(api.get(user, SENT))

    private fun inbox(user: User): Inbox {
        val list = sent(user)
        val read = list.path("applications").associate {
            it.path("partyUuid").asText() to it.path("read").asBoolean()
        }
        return Inbox(
            pending = list.path("pendingCount").asInt(),
            changed = list.path("changedCount").asInt(),
            total = list.path("totalCount").asLong(),
            read = read,
        )
    }

    private fun isRead(user: User, scene: Scene): Boolean? = inbox(user).read[scene.party.toString()]

    private fun decided(user: User, verdict: String, scene: Scene = scenes.listed()): Scene {
        api.ok(scenes.request(NEW, scene, user))
        api.ok(scenes.decide(NEW, scene, user, verdict))
        return scene
    }

    /** Unread results of a post, also those the sent list no longer shows. */
    private fun unreadRows(scene: Scene): Long = api.count(
        "SELECT COUNT(*) FROM companion_application WHERE post_id = ? AND applicant_read = FALSE",
        scene.postId,
    )

    private fun readsOnly(verdict: String) {
        val user = api.user()
        val results = mapOf(APPROVE to decided(user, APPROVE), REJECT to decided(user, REJECT))
        val target = results.getValue(verdict)
        api.ok(scenes.request(NEW, scenes.listed(), user))
        val before = inbox(user)
        before.changed shouldBe 2
        results.values.map { before.read[it.party.toString()] } shouldBe listOf(false, false)

        shouldBeDone(read(user, target.post))

        val expected = before.read + (target.party.toString() to true)
        inbox(user) shouldBe before.copy(changed = 1, read = expected)
    }

    private fun readsAfterCompletion() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.complete(NEW, scene))
        inbox(applicant).changed shouldBe 1

        shouldBeDone(read(applicant, scene.post))

        isRead(applicant, scene) shouldBe true
        inbox(applicant).changed shouldBe 0
    }

    private fun readsTwice() {
        val user = api.user()
        val scene = decided(user, REJECT)
        decided(user, APPROVE)
        shouldBeDone(read(user, scene.post))
        val before = sent(user)
        isRead(user, scene) shouldBe true

        shouldBeDone(read(user, scene.post))

        sent(user) shouldBe before
    }

    private fun readsBeforeDecision(verdict: String) {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val before = sent(applicant)

        shouldBeDone(read(applicant, scene.post))

        sent(applicant) shouldBe before
        api.ok(scenes.decide(NEW, scene, applicant, verdict))
        isRead(applicant, scene) shouldBe false
        inbox(applicant).changed shouldBe 1
    }

    // The clock cannot be moved over HTTP, so the rejection is moved back past the 24 hour wait instead.
    private fun readsLatest() {
        val user = api.user()
        val scene = decided(user, REJECT)
        api.jdbc.update(
            """UPDATE companion_application SET status_changed_at = DATEADD(HOUR, -25, status_changed_at)
               WHERE post_id = ?""",
            scene.postId,
        )
        decided(user, REJECT, scene)
        inbox(user).total shouldBe 1L
        isRead(user, scene) shouldBe false

        shouldBeDone(read(user, scene.post))

        isRead(user, scene) shouldBe true
        inbox(user).changed shouldBe 0
    }

    private fun readsOwn(reader: Int) {
        val scene = scenes.listed()
        val applicants = List(2) { api.user() }
        applicants.forEach { decided(it, REJECT, scene) }
        val other = applicants[1 - reader]
        val before = inbox(other)

        shouldBeDone(read(applicants[reader], scene.post))

        isRead(applicants[reader], scene) shouldBe true
        inbox(other) shouldBe before
        isRead(other, scene) shouldBe false
    }

    private fun othersOnly(byHost: Boolean) {
        val applicant = api.user()
        val scene = decided(applicant, REJECT)

        shouldBeMissing(read(if (byHost) scene.host else api.user(), scene.post))

        isRead(applicant, scene) shouldBe false
        inbox(applicant).changed shouldBe 1
    }

    private fun cancelled() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.cancel(NEW, scene, applicant))

        shouldBeMissing(read(applicant, scene.post))
    }

    private fun partyUuid() {
        val user = api.user()
        val scene = decided(user, REJECT)

        shouldBeMissing(read(user, scene.party))

        isRead(user, scene) shouldBe false
    }

    private fun anonymous() {
        val user = api.user()
        val scene = decided(user, REJECT)
        val uri = URI.create("http://localhost:${scenes.port}/api/v1$SENT/${scene.post}/read")
        val request = HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.noBody()).build()

        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())

        response.statusCode() shouldBe HttpStatus.UNAUTHORIZED.value()
        isRead(user, scene) shouldBe false
    }

    private fun hiddenAfter(change: (Scene, User) -> Reply) {
        val member = api.user()
        val scene = decided(member, APPROVE)
        api.ok(change(scene, member))
        isRead(member, scene) shouldBe null

        shouldBeMissing(read(member, scene.post))

        unreadRows(scene) shouldBe 1L
    }

    private fun readsAll(afterOne: Boolean) {
        val user = api.user()
        val results = listOf(decided(user, APPROVE), decided(user, REJECT), decided(user, REJECT))
        if (afterOne) shouldBeDone(read(user, results.first().post))

        shouldBeDone(readAll(user))

        val after = inbox(user)
        after.changed shouldBe 0
        after.read shouldBe results.associate { it.party.toString() to true }
    }

    private fun rejectedOnDraft(user: User): Scene {
        val draft = scenes.draft()
        api.ok(scenes.request(OLD, draft, user))
        api.ok(scenes.decide(OLD, draft, user, REJECT))
        return draft
    }

    private fun draftApplication() {
        val user = api.user()
        val draft = rejectedOnDraft(user)

        shouldBeMissing(read(user, draft.post))

        isRead(user, draft) shouldBe false
        shouldBeDone(readAll(user))
        isRead(user, draft) shouldBe true
        inbox(user).changed shouldBe 0
    }

    private fun publishedLater() {
        val user = api.user()
        val scene = scenes.publish(rejectedOnDraft(user))

        shouldBeDone(read(user, scene.post))

        isRead(user, scene) shouldBe true
    }

    private companion object {
        const val SENT = "/notification-center/sent-applications"
        const val NOT_FOUND_CODE = "SENT_APPLICATION_NOT_FOUND"
    }
}
