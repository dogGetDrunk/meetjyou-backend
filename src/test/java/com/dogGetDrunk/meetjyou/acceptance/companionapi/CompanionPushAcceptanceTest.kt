package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Push
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.template.NotificationTemplateFactory
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.util.Locale

/**
 * Every PARTY_* push carries the post uuid next to the old party uuid (AC21) and speaks of the
 * companion by its post title, never of a party (AC22), whichever route family caused it.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionPushAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var templates: NotificationTemplateFactory

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        PUSH_TITLES.keys.forEach { type ->
            given("AC21 AC22 $type 푸시") {
                RouteFamily.entries.forEach { family ->
                    then("AC21 $family 경로의 $type 데이터에 postUuid와 partyUuid가 함께 있다") {
                        val (scene, receiver) = cause(type, family)
                        shouldNameBoth(scenes.pushes(receiver, type).single(), scene)
                    }
                    then("AC22 $family 경로의 $type 문구가 '동행'을 쓰고 '파티'가 없다") {
                        val (_, receiver) = cause(type, family)
                        shouldSayCompanion(scenes.pushes(receiver, type).single())
                    }
                }
            }
        }
        given("AC21 AC22 DELETE /posts/{uuid}로 지운 동행") {
            then("AC21 AC22 대기 신청자의 PARTY_DELETED도 두 uuid와 새 문구를 갖는다") { deletedByPostRoute() }
        }
        given("AC21 숨은 초안의 푸시") {
            then("AC21 postUuid 칸이 없고 partyUuid는 있다") { draftPush() }
        }
        given("AC22 이름을 모를 때의 문구") {
            then("AC22 모든 PARTY_* 문구에 '파티'가 없고 위임과 삭제는 정해진 기본 문구다") { fallbackWording() }
        }
    }

    /** Makes [type] happen through [family]; answers with the companion and who gets the push. */
    private fun cause(type: String, family: RouteFamily): Pair<Scene, User> {
        val scene = scenes.listed()
        val receiver = when (type) {
            "PARTY_JOIN_REQUEST" -> scene.host
            "PARTY_MEMBER_JOINED", "PARTY_HOST_DELEGATED" -> scenes.member(scene)
            else -> scenes.applicant(scene)
        }
        val reply = when (type) {
            "PARTY_JOIN_REQUEST" -> scenes.request(family, scene, api.user())
            "PARTY_JOIN_ACCEPTED" -> scenes.decide(family, scene, receiver, APPROVE)
            "PARTY_MEMBER_JOINED" -> scenes.decide(family, scene, scenes.applicant(scene), APPROVE)
            "PARTY_JOIN_REJECTED" -> scenes.decide(family, scene, receiver, REJECT)
            "PARTY_JOIN_AUTO_REJECTED" -> scenes.complete(family, scene)
            else -> scenes.leave(family, scene, scene.host)
        }
        api.ok(reply)
        return scene to receiver
    }

    private fun shouldNameBoth(push: Push, scene: Scene) {
        push.data.path("type").asText() shouldBe push.type
        push.data.path("postUuid").asText() shouldBe scene.post.toString()
        push.data.path("partyUuid").asText() shouldBe scene.party.toString()
        push.data.path("partyName").asText() shouldBe TITLE
    }

    private fun shouldSayCompanion(push: Push) {
        push.title shouldBe PUSH_TITLES[push.type]
        push.body shouldContain "동행"
        listOf(push.title, push.body).forEach { it shouldNotContain PARTY_WORD }
        when (push.type) {
            "PARTY_HOST_DELEGATED" -> push.body shouldBe "'$TITLE' 동행의 호스트가 되었어요."
            "PARTY_DELETED" -> push.body shouldBe "'$TITLE' 동행이 삭제되어 신청이 취소되었어요."
            "PARTY_JOIN_AUTO_REJECTED" -> push.body shouldContain TITLE
        }
    }

    private fun deletedByPostRoute() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        api.ok(api.delete(scene.host, "/posts/${scene.post}"))

        val push = scenes.pushes(applicant, "PARTY_DELETED").single()
        shouldNameBoth(push, scene)
        shouldSayCompanion(push)
    }

    private fun draftPush() {
        val draft = scenes.draft()

        api.ok(scenes.request(OLD, draft, api.user()))

        val push = scenes.pushes(draft.host, "PARTY_JOIN_REQUEST").single()
        push.data.has("postUuid") shouldBe false
        push.data.path("partyUuid").asText() shouldBe draft.party.toString()
    }

    private fun fallbackWording() {
        val titles = PUSH_TITLES + ("PARTY_CREATED" to "[새 동행 생성]")
        val bodies = NotificationType.entries.filter { it.name.startsWith("PARTY_") }.associate { type ->
            val template = templates.templateOf(type)
            val payload = NotificationPayload(type)
            template.makeTitle(Locale.KOREAN, payload) shouldBe titles[type.name]
            type.name to template.makeBody(Locale.KOREAN, payload)
        }

        bodies.keys shouldBe titles.keys
        bodies.values.forEach {
            it shouldContain "동행"
            it shouldNotContain PARTY_WORD
        }
        bodies["PARTY_HOST_DELEGATED"] shouldBe "동행의 호스트가 되었어요."
        bodies["PARTY_DELETED"] shouldBe "동행이 삭제되어 신청이 취소되었어요."
    }

    private companion object {
        const val PARTY_WORD = "파티"
        val PUSH_TITLES = mapOf(
            "PARTY_JOIN_REQUEST" to "[동행 참여 요청]",
            "PARTY_JOIN_ACCEPTED" to "[동행 참여 신청 승인]",
            "PARTY_JOIN_REJECTED" to "[동행 참여 신청 거절]",
            "PARTY_JOIN_AUTO_REJECTED" to "[동행 참여 신청 마감]",
            "PARTY_MEMBER_JOINED" to "[새 동행 멤버]",
            "PARTY_HOST_DELEGATED" to "[호스트 위임]",
            "PARTY_DELETED" to "[동행 삭제]",
        )
    }
}
