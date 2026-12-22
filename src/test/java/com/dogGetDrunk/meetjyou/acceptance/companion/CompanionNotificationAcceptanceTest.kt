package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.OutboxRow
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Pushes and the notification center after the root moved (AC21): `partyUuid` is the legacy party
 * uuid the old routes take, the name slot is the post title, and deduplication is unchanged.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionNotificationAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val api by lazy { LegacyApi(context) }

    private data class Scene(val host: User, val applicant: User, val party: UUID)

    init {
        extensions(SpringExtension())

        given("AC21 신청, 승인, 거절, 완료의 푸시") {
            then("AC21 신청 푸시는 옛 경로로 쓸 수 있는 partyUuid와 모집글 제목을 싣고 같은 대기 신청은 한 번만 간다") {
                joinRequestPush()
            }
            then("AC21 승인 푸시의 partyUuid, 이름, 중복 방지 키가 지금 형식이다") { acceptedPush() }
            then("AC21 거절 푸시의 partyUuid, 이름, 중복 방지 키가 지금 형식이다") { rejectedPush() }
            then("AC21 완료 자동 거절 푸시의 partyUuid, 이름, 중복 방지 키가 지금 형식이다") { autoRejectedPush() }
        }
        given("AC21 알림 센터") {
            then("AC21 받은 신청과 보낸 신청의 partyUuid는 옛 값이고 이름 자리는 모집글 제목이다") { centerLists() }
        }
    }

    private fun applied(): Scene {
        val host = api.user()
        val applicant = api.user()
        val party = api.newCompanion(host, name = PARTY_NAME)
        api.ok(api.publish(host, party, title = TITLE))
        api.ok(api.requestJoin(applicant, party))
        return Scene(host, applicant, party)
    }

    private fun pushOf(user: User, type: String): OutboxRow = api.outbox(user).single { it.type == type }

    private fun shouldName(push: OutboxRow, party: UUID) {
        push.data.path("partyUuid").asText() shouldBe party.toString()
        push.data.path("partyName").asText() shouldBe TITLE
    }

    private fun joinRequestPush() {
        val scene = applied()
        api.ok(api.requestJoin(scene.applicant, scene.party))

        val pushes = api.outbox(scene.host).filter { it.type == "PARTY_JOIN_REQUEST" }
        pushes.size shouldBe 1
        val push = pushes.single()
        shouldName(push, scene.party)
        push.dedupKey.orEmpty() shouldStartWith "join_request:${scene.party}:${scene.applicant.uuid}:"
        api.ok(api.get(scene.host, "/parties/${push.data.path("partyUuid").asText()}/members"))
    }

    private fun acceptedPush() {
        val scene = applied()
        api.ok(api.approve(scene.host, scene.party, scene.applicant))

        val push = pushOf(scene.applicant, "PARTY_JOIN_ACCEPTED")
        shouldName(push, scene.party)
        push.dedupKey shouldBe "join_accepted:${scene.party}:${scene.applicant.uuid}"
    }

    private fun rejectedPush() {
        val scene = applied()
        api.ok(api.post(scene.host, "/parties/${scene.party}/join-requests/${scene.applicant.uuid}/reject"))

        val push = pushOf(scene.applicant, "PARTY_JOIN_REJECTED")
        shouldName(push, scene.party)
        push.dedupKey.orEmpty() shouldStartWith "join_rejected:${scene.party}:${scene.applicant.uuid}:"
    }

    private fun autoRejectedPush() {
        val scene = applied()
        api.complete(scene.host, scene.party)

        val push = pushOf(scene.applicant, "PARTY_JOIN_AUTO_REJECTED")
        shouldName(push, scene.party)
        push.dedupKey.orEmpty() shouldStartWith "join_rejected:${scene.party}:${scene.applicant.uuid}:"
    }

    private fun centerLists() {
        val scene = applied()
        val party = scene.party.toString()

        val received = api.ok(api.get(scene.host, "/notification-center/received-applications"))
            .path("applications").single { it.path("partyUuid").asText() == party }
        val sent = api.ok(api.get(scene.applicant, "/notification-center/sent-applications"))
            .path("applications").single { it.path("partyUuid").asText() == party }

        received.path("partyName").asText() shouldBe TITLE
        sent.path("partyName").asText() shouldBe TITLE
    }

    private companion object {
        const val PARTY_NAME = "파티이름"
        const val TITLE = "모집글제목"
    }
}
