package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
import org.springframework.test.context.ActiveProfiles

/**
 * The notification center and my applications name a companion by its post title and uuid, and keep
 * hiding the applications of members who left or were banned (AC23), also through the new routes.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class ApplicationInboxAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC23 새 경로로 낸 신청") {
            then("AC23 받은 신청, 보낸 신청, 내 신청의 이름은 모집글 제목이고 모집글 uuid가 있다") { namesPost() }
            then("AC23 모집글 제목을 바꾸면 세 목록의 이름도 바뀐다") { followsTitle() }
            then("AC23 거절된 신청은 REJECTED로 남아 보인다") { rejectedStays() }
        }
        given("AC23 승인된 뒤의 숨김 규칙") {
            then("AC23 나가면 보낸 신청과 내 신청에서 빠진다") {
                hiddenAfter { scene, member -> scenes.leave(NEW, scene, member) }
            }
            then("AC23 강퇴되면 보낸 신청과 내 신청에서 빠진다") {
                hiddenAfter { scene, member -> scenes.ban(NEW, scene, member) }
            }
        }
    }

    private fun applied(): Pair<Scene, User> {
        val scene = scenes.listed()
        val applicant = api.user()
        api.ok(scenes.request(NEW, scene, applicant))
        return scene to applicant
    }

    private fun received(host: User): List<JsonNode> =
        api.ok(api.get(host, "/notification-center/received-applications")).path("applications").toList()

    /** The applicant's own views: the sent list of the notification center and my applications. */
    private fun sent(applicant: User): List<JsonNode> =
        api.ok(api.get(applicant, "/notification-center/sent-applications")).path("applications").toList() +
            api.items(api.ok(api.get(applicant, "/users/me/applications")))

    private fun namesPost() {
        val (scene, applicant) = applied()

        val views = received(scene.host) + sent(applicant)

        api.texts(views, "partyName") shouldBe List(3) { TITLE }
        api.texts(views, "postUuid") shouldBe List(3) { scene.post.toString() }
        api.texts(views, "partyUuid") shouldBe List(3) { scene.party.toString() }
    }

    private fun followsTitle() {
        val (scene, applicant) = applied()

        api.ok(api.put(scene.host, "/posts/${scene.post}", api.editBody() + ("title" to "바뀐 제목")))

        api.texts(received(scene.host) + sent(applicant), "partyName") shouldBe List(3) { "바뀐 제목" }
    }

    private fun rejectedStays() {
        val (scene, applicant) = applied()

        api.ok(scenes.decide(NEW, scene, applicant, REJECT))

        api.texts(sent(applicant), "status") shouldBe listOf("REJECTED", "REJECTED")
        received(scene.host).shouldBeEmpty()
    }

    private fun hiddenAfter(remove: (Scene, User) -> Reply) {
        val (scene, member) = applied()
        api.ok(scenes.decide(NEW, scene, member, APPROVE))
        api.texts(sent(member), "status") shouldBe listOf("ACCEPTED", "ACCEPTED")

        api.ok(remove(scene, member))

        sent(member).shouldBeEmpty()
    }
}
