package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.NOTE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.WithdrawnUserActivityPurger
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

/**
 * What a cancelled or rejected application does over HTTP, on both route families: who is refused and
 * with which code, and that a cancelled one is otherwise invisible. The clock cannot be moved over HTTP,
 * so the stored decision times are moved back instead.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class ReapplicationFlowIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var purger: WithdrawnUserActivityPurger
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private fun apply(scene: Scene, user: User, family: RouteFamily = NEW): Answer =
        scenes.answer(scenes.request(family, scene, user))

    private fun cancelled(scene: Scene): User =
        scenes.applicant(scene).also { api.ok(scenes.cancel(NEW, scene, it)) }

    private fun reject(scene: Scene, user: User) = api.ok(scenes.decide(NEW, scene, user, REJECT))

    private fun age(scene: Scene, unit: String, amount: Int) = api.jdbc.update(
        "UPDATE companion_application SET status_changed_at = DATEADD($unit, -$amount, status_changed_at) " +
            "WHERE post_id = ?",
        scene.postId,
    )

    private fun statuses(scene: Scene): List<String> = api.jdbc.queryForList(
        "SELECT status FROM companion_application WHERE post_id = ? ORDER BY id", String::class.java, scene.postId,
    )

    private fun rejectedTwice(scene: Scene, user: User) {
        reject(scene, user)
        age(scene, "HOUR", PAST_REJECTION_HOURS)
        apply(scene, user) shouldBe APPLIED
        reject(scene, user)
    }

    init {
        extensions(SpringExtension())

        given("재신청이 막힌 사람") {
            then("두 경로가 같은 코드로 거절하고, 호스트 알림은 늘지 않는다") {
                val refused = scenes.onBoth { family ->
                    val scene = scenes.listed()
                    val canceller = cancelled(scene)
                    val rejected = scenes.applicant(scene).also { reject(scene, it) }
                    val exhausted = scenes.applicant(scene).also { reject(scene, it) }
                    age(scene, "HOUR", PAST_REJECTION_HOURS)
                    apply(scene, exhausted) shouldBe APPLIED
                    reject(scene, exhausted)
                    apply(scene, canceller) shouldBe APPLIED
                    api.ok(scenes.cancel(family, scene, canceller))
                    apply(scene, rejected) shouldBe APPLIED
                    val pushes = scenes.pushes(scene.host).size

                    listOf(canceller, exhausted).map { apply(scene, it, family) }
                        .also { scenes.pushes(scene.host).size shouldBe pushes }
                }
                refused shouldBe listOf(CANCELLED_COOLDOWN, EXHAUSTED)
            }
            then("다른 동행에는 신청할 수 있고, 다른 사람은 그 동행에 신청할 수 있다") {
                val scene = scenes.listed()
                val blocked = cancelled(scene)

                apply(scene, blocked) shouldBe CANCELLED_COOLDOWN
                apply(scenes.listed(), blocked) shouldBe APPLIED
                apply(scene, api.user()) shouldBe APPLIED
            }
            then("정원 초과, 모집 마감, 완료는 재신청 제한보다 먼저 답한다") {
                val full = scenes.listed(capacity = 2)
                val blocked = cancelled(full)
                scenes.member(full)
                apply(full, blocked) shouldBe Answer(CONFLICT, "PARTY_FULL")

                val scene = scenes.listed()
                val other = cancelled(scene)
                api.ok(api.patch(scene.host, "/posts/${scene.post}/status", mapOf("status" to "RECRUITMENT_COMPLETED")))
                apply(scene, other) shouldBe Answer(CONFLICT, "PARTY_RECRUITMENT_CLOSED")
                api.ok(scenes.complete(NEW, scene))
                apply(scene, other) shouldBe Answer(CONFLICT, "PARTY_COMPLETED")
            }
            then("거절 뒤의 신청을 취소해도 거절 제한과 소진이 먼저다") {
                val scene = scenes.listed()
                val user = scenes.applicant(scene)
                reject(scene, user)
                age(scene, "HOUR", PAST_REJECTION_HOURS)
                apply(scene, user) shouldBe APPLIED
                api.ok(scenes.cancel(NEW, scene, user))
                api.jdbc.update(
                    "UPDATE companion_application SET status_changed_at = DATEADD(HOUR, 48, status_changed_at) " +
                        "WHERE post_id = ? AND status = 'REJECTED'",
                    scene.postId,
                )
                age(scene, "MINUTE", PAST_CANCEL_MINUTES)
                apply(scene, user) shouldBe REJECTED_COOLDOWN

                val second = scenes.listed()
                val exhausted = scenes.applicant(second)
                rejectedTwice(second, exhausted)
                apply(second, exhausted) shouldBe EXHAUSTED
            }
        }

        given("취소한 신청") {
            then("메모와 신청 시각은 그대로고 취소 시각이 남는다") {
                val scene = scenes.listed()
                val user = api.user()
                apply(scene, user) shouldBe APPLIED
                age(scene, "MINUTE", 1)
                val before = row(scene)
                api.ok(scenes.cancel(NEW, scene, user))
                val after = row(scene)

                after["note"] shouldBe NOTE
                after["applied_at"] shouldBe before["applied_at"]
                after["status"] shouldBe "CANCELLED"
                (after["status_changed_at"] == before["status_changed_at"]) shouldBe false
            }
            then("어느 목록, 수, 상태에도 나오지 않고 1건 읽음은 404다") {
                val scene = scenes.listed()
                val user = cancelled(scene)

                scenes.applicationStatus(user, scene) shouldBe null
                api.ok(scenes.pending(NEW, scene)).path("requests").toList().shouldBeEmpty()
                val received = api.ok(api.get(scene.host, "/notification-center/received-applications"))
                received.path("totalCount").asInt() shouldBe 0
                received.path("unreadCount").asInt() shouldBe 0
                val sent = api.ok(api.get(user, "/notification-center/sent-applications"))
                listOf("totalCount", "pendingCount", "changedCount").map { sent.path(it).asInt() } shouldBe
                    listOf(0, 0, 0)
                api.ok(api.get(user, "/posts/${scene.post}")).path("myApplicationStatus").textValue() shouldBe null
                api.post(user, "/notification-center/sent-applications/${scene.post}/read").status shouldBe NOT_FOUND
                scenes.decide(NEW, scene, user, APPROVE).status shouldBe NOT_FOUND
            }
            then("완료해도 거절로 바뀌거나 알림이 가지 않는다") {
                val scene = scenes.listed()
                val user = cancelled(scene)
                api.ok(scenes.complete(NEW, scene))

                statuses(scene) shouldBe listOf("CANCELLED")
                scenes.pushes(user).shouldBeEmpty()
            }
            then("모집글을 지우거나 계정을 완전히 지우면 함께 사라진다") {
                val scene = scenes.listed()
                cancelled(scene)
                api.ok(api.delete(scene.host, "/posts/${scene.post}"))
                statuses(scene).shouldBeEmpty()

                val other = scenes.listed()
                val user = cancelled(other)
                TransactionTemplate(transactionManager).execute { purger.deletePartyRecordsAndPlans(listOf(user.id)) }
                statuses(other).shouldBeEmpty()
            }
        }
    }

    private fun row(scene: Scene): Map<String, Any?> = api.jdbc.queryForMap(
        "SELECT note, applied_at, status, status_changed_at FROM companion_application WHERE post_id = ?", scene.postId,
    )

    private companion object {
        val CONFLICT = HttpStatus.CONFLICT.value()
        val NOT_FOUND = HttpStatus.NOT_FOUND.value()
        val APPLIED = Answer(HttpStatus.CREATED.value(), null)
        val CANCELLED_COOLDOWN = Answer(CONFLICT, "PARTY_JOIN_CANCELLED_COOLDOWN")
        val REJECTED_COOLDOWN = Answer(CONFLICT, "PARTY_JOIN_REJECTED_COOLDOWN")
        val EXHAUSTED = Answer(CONFLICT, "PARTY_JOIN_REAPPLY_EXHAUSTED")
        const val PAST_REJECTION_HOURS = 73
        const val PAST_CANCEL_MINUTES = 31
    }
}
