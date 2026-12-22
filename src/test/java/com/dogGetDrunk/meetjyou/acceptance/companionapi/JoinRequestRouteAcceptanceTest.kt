package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.NOTE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * Applying, cancelling, approving, rejecting and the pending list under /posts/{uuid} answer and notify
 * as the old routes do (AC8). Each story runs on two equal companions, one per route family.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class JoinRequestRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC8 진행 중 동행의 신청") {
            then("AC8 신청과 재전송은 201이고 대기 신청과 호스트 알림은 하나다") {
                statuses(scenes.onBoth(::resend)) shouldBe listOf(CREATED, CREATED)
            }
            then("AC8 신청 응답은 모집글 uuid와 PENDING만 담는다") { joinResponse() }
            then("AC8 모집이 마감된 동행의 신청은 409 PARTY_RECRUITMENT_CLOSED") {
                scenes.onBoth(::closed) shouldBe Answer(CONFLICT, "PARTY_RECRUITMENT_CLOSED")
            }
            then("AC8 취소하면 대기 신청이 없어지고, 다시 취소하면 404, 승인된 신청의 취소는 409다") {
                statuses(scenes.onBoth(::cancelled)) shouldBe listOf(NO_CONTENT, NOT_FOUND, CONFLICT)
            }
        }
        given("AC8 호스트의 결정") {
            then("AC8 승인과 재시도는 204이고 신청자와 기존 멤버가 알림을 한 번씩 받는다") {
                statuses(scenes.onBoth(::approved)) shouldBe listOf(NO_CONTENT, NO_CONTENT)
            }
            then("AC8 거절은 204, 재시도도 204, 24시간 안 재신청은 409이고 거절 알림은 한 번이다") {
                scenes.onBoth(::rejected) shouldBe listOf(DONE, DONE, COOLDOWN)
            }
            then("AC8 거절 23시간 뒤 재신청은 409다") { scenes.onBoth { reapply(it, 23) } shouldBe COOLDOWN }
            then("AC8 거절 25시간 뒤 재신청은 새 신청이고 호스트가 다시 알림을 받는다") {
                scenes.onBoth { reapply(it, 25) } shouldBe Answer(CREATED, null)
            }
            then("AC8 정원이 차면 다른 대기 신청의 승인은 409이고 그 신청은 대기로 남는다") {
                statuses(scenes.onBoth(::full)) shouldBe listOf(NO_CONTENT, CONFLICT)
            }
            then("AC8 호스트가 아니면 승인, 거절, 대기 목록이 403이고 신청한 적 없는 사람의 결정은 404다") {
                statuses(scenes.onBoth(::gates)) shouldBe List(6) { FORBIDDEN } + List(2) { NOT_FOUND }
            }
        }
        given("AC8 완료된 동행") {
            then("AC8 신청, 취소, 승인은 409 PARTY_COMPLETED이고 거절 재시도는 204다") {
                val completed = Answer(CONFLICT, "PARTY_COMPLETED")
                scenes.onBoth(::afterCompletion) shouldBe listOf(completed, completed, completed, completed, DONE)
            }
        }
        given("AC8 새 대기 신청 목록") {
            then("AC8 먼저 신청한 순서이고 값이 옛 목록과 같으며 옛 키가 없다") { pendingList() }
        }
    }

    private fun statuses(answers: List<Answer>): List<Int> = answers.map { it.status }

    private fun waiting(family: RouteFamily, scene: com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene) =
        api.texts(api.ok(scenes.pending(family, scene)).path("requests").toList(), "userUuid")

    private fun resend(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = api.user()

        val answers = List(2) { scenes.answer(scenes.request(family, scene, applicant)) }

        waiting(family, scene) shouldBe listOf(applicant.uuid.toString())
        val push = scenes.pushes(scene.host, JOIN_REQUEST).single()
        push.dedupKey shouldStartWith "join_request:${scene.party}:${applicant.uuid}:"
        return answers
    }

    private fun joinResponse() {
        val scene = scenes.listed()

        val reply = scenes.request(NEW, scene, api.user())

        scenes.keys(reply.json) shouldBe setOf("postUuid", "status")
        reply.json.path("postUuid").asText() shouldBe scene.post.toString()
        reply.json.path("status").asText() shouldBe "PENDING"
        scenes.shouldSpeakPost(reply, scene)
        api.post(api.user(), "/posts/${scene.post}/join-requests").status shouldBe CREATED
    }

    private fun closed(family: RouteFamily): Answer {
        val scene = scenes.listed()
        api.ok(api.patch(scene.host, "/posts/${scene.post}/status", mapOf("status" to "RECRUITMENT_COMPLETED")))
        return scenes.answer(scenes.request(family, scene, api.user()))
    }

    private fun cancelled(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val member = scenes.member(scene)

        val first = scenes.answer(scenes.cancel(family, scene, applicant))
        waiting(family, scene).shouldBeEmpty()

        return listOf(first) + listOf(applicant, member).map { scenes.answer(scenes.cancel(family, scene, it)) }
    }

    private fun approved(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val applicant = scenes.applicant(scene)

        val answers = List(2) { scenes.answer(scenes.decide(family, scene, applicant, APPROVE)) }

        scenes.shown(scene).path("joined").asInt() shouldBe 3
        scenes.applicationStatus(applicant, scene) shouldBe "ACCEPTED"
        val accepted = scenes.pushes(applicant, "PARTY_JOIN_ACCEPTED").single()
        accepted.dedupKey shouldBe "join_accepted:${scene.party}:${applicant.uuid}"
        scenes.pushes(member, "PARTY_MEMBER_JOINED").size shouldBe 1
        return answers
    }

    private fun rejected(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        val answers = List(2) { scenes.answer(scenes.decide(family, scene, applicant, REJECT)) }

        scenes.applicationStatus(applicant, scene) shouldBe "REJECTED"
        val push = scenes.pushes(applicant, "PARTY_JOIN_REJECTED").single()
        push.dedupKey shouldStartWith "join_rejected:${scene.party}:${applicant.uuid}:"
        return answers + scenes.answer(scenes.request(family, scene, applicant))
    }

    // The clock cannot be moved over HTTP, so the rejection is moved back instead.
    private fun reapply(family: RouteFamily, hours: Int): Answer {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.decide(family, scene, applicant, REJECT))
        api.jdbc.update(
            "UPDATE companion_application SET status_changed_at = DATEADD(HOUR, -$hours, status_changed_at) " +
                "WHERE post_id = ?",
            scene.postId,
        )

        val answer = scenes.answer(scenes.request(family, scene, applicant))

        val accepted = answer.status == CREATED
        val keys = scenes.pushes(scene.host, JOIN_REQUEST).map { it.dedupKey }
        keys.distinct().size shouldBe if (accepted) 2 else 1
        scenes.applicationStatus(applicant, scene) shouldBe if (accepted) "PENDING" else "REJECTED"
        return answer
    }

    private fun full(family: RouteFamily): List<Answer> {
        val scene = scenes.listed(capacity = 2)
        val applicants = List(2) { scenes.applicant(scene) }

        val answers = applicants.map { scenes.answer(scenes.decide(family, scene, it, APPROVE)) }

        scenes.shown(scene).path("joined").asInt() shouldBe 2
        scenes.applicationStatus(applicants.last(), scene) shouldBe "PENDING"
        scenes.pushes(applicants.last(), "PARTY_JOIN_ACCEPTED").shouldBeEmpty()
        return answers
    }

    private fun gates(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val applicant = scenes.applicant(scene)
        val byOthers = listOf(member, api.user()).flatMap { caller ->
            listOf(
                scenes.decide(family, scene, applicant, APPROVE, by = caller),
                scenes.decide(family, scene, applicant, REJECT, by = caller),
                scenes.pending(family, scene, by = caller),
            )
        }
        val neverApplied = listOf(APPROVE, REJECT).map { scenes.decide(family, scene, api.user(), it) }

        scenes.applicationStatus(applicant, scene) shouldBe "PENDING"
        return (byOthers + neverApplied).map { scenes.answer(it) }
    }

    private fun afterCompletion(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.complete(scene.host, scene.party)

        return listOf(
            scenes.request(family, scene, api.user()),
            scenes.request(family, scene, applicant),
            scenes.cancel(family, scene, applicant),
            scenes.decide(family, scene, applicant, APPROVE),
            scenes.decide(family, scene, applicant, REJECT),
        ).map { scenes.answer(it) }
    }

    private fun pendingList() {
        val scene = scenes.listed()
        val first = scenes.applicant(scene)
        Thread.sleep(PAUSE_MILLIS)
        val second = scenes.applicant(scene)

        val reply = scenes.pending(NEW, scene)

        scenes.keys(api.ok(reply)) shouldBe setOf("postUuid", "requests")
        reply.json.path("postUuid").asText() shouldBe scene.post.toString()
        val items = reply.json.path("requests").toList()
        api.texts(items, "userUuid") shouldBe listOf(first, second).map { it.uuid.toString() }
        api.texts(items, "applicationNote") shouldBe listOf(NOTE, NOTE)
        items.forEach { scenes.keys(it) shouldBe REQUEST_KEYS }
        val old = api.ok(scenes.pending(OLD, scene)).path("requests").toList()
        REQUEST_KEYS.forEach { key -> api.texts(items, key) shouldBe api.texts(old, key) }
        scenes.shouldSpeakPost(reply, scene)
    }

    private companion object {
        const val JOIN_REQUEST = "PARTY_JOIN_REQUEST"
        const val PAUSE_MILLIS = 20L
        val CREATED = HttpStatus.CREATED.value()
        val NO_CONTENT = HttpStatus.NO_CONTENT.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val NOT_FOUND = HttpStatus.NOT_FOUND.value()
        val CONFLICT = HttpStatus.CONFLICT.value()
        val DONE = Answer(NO_CONTENT, null)
        val COOLDOWN = Answer(CONFLICT, "PARTY_JOIN_REJECTED_COOLDOWN")
        val REQUEST_KEYS = setOf(
            "userUuid", "nickname", "hasProfileImage", "isWithdrawn", "applicationNote", "appliedAt",
        )
    }
}
