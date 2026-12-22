package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * What the old app keeps seeing: the two-step creation (AC4), the keys of the old party routes, which
 * stay exactly as they are, and the old keys of the responses both apps share (AC24).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class OldContractAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC4 옛 앱의 POST /parties 다음 partyUuid를 넣은 POST /posts") {
            then("AC4 숨은 모집글이 공개되고 응답의 칸이 지금과 같다") { twoSteps() }
            then("AC4 호스트가 아니면 403이고 모집글은 숨은 채로 남는다") { strangerCannotPublish() }
            then("AC4 한 번에 만든 동행에 다시 붙이면 409 PARTY_POST_ALREADY_EXISTS") { alreadyListed() }
        }
        given("AC24 옛 /parties 경로의 응답") {
            then("AC24 신청과 대기 신청 목록의 키가 그대로다") { joinKeys() }
            then("AC24 멤버 목록과 공지의 키가 그대로다") { memberAndNoticeKeys() }
            then("AC24 내 파티 목록의 키가 그대로다") { myPartyKeys() }
            then("AC24 없는 파티의 멤버 목록과 대기 신청 목록은 403, 계획서는 404다") { unknownParty() }
        }
        given("AC24 옛 앱과 새 앱이 함께 쓰는 응답") {
            then("AC24 모집글 상세와 채팅방 목록에 옛 키가 남아 있다") { sharedPostAndRooms() }
            then("AC24 내 신청, 받은 신청, 보낸 신청에 옛 키가 남아 있다") { sharedApplications() }
        }
    }

    private fun twoSteps() {
        val draft = scenes.draft()
        val room = scenes.room(draft)
        api.get(draft.host, "/posts/${draft.post}").status shouldBe HttpStatus.NOT_FOUND.value()

        val reply = api.publish(draft.host, draft.party, TITLE)

        reply.status shouldBe HttpStatus.OK.value()
        scenes.keys(reply.json) shouldBe CREATE_POST_KEYS + ADDED_POST_KEYS
        reply.json.path("uuid").asText() shouldBe draft.post.toString()
        reply.json.path("partyName").asText() shouldBe TITLE
        reply.json.path("joined").asInt() shouldBe 1
        val chatRoom = reply.json.path("chatRoom")
        chatRoom.path("uuid").asText() shouldBe room
        chatRoom.path("partyUuid").asText() shouldBe draft.party.toString()
        api.ok(api.get(api.user(), "/posts/${draft.post}"))
        api.postRow(draft.party)?.hidden shouldBe false
    }

    private fun strangerCannotPublish() {
        val draft = scenes.draft()

        api.shouldFail(api.publish(api.user(), draft.party, TITLE), HttpStatus.FORBIDDEN)

        api.postRow(draft.party)?.hidden shouldBe true
    }

    private fun alreadyListed() {
        val scene = scenes.created()

        val again = api.publish(scene.host, scene.party, "두 번째 글")

        api.shouldFail(again, HttpStatus.CONFLICT, "PARTY_POST_ALREADY_EXISTS")
        scenes.shown(scene).path("title").asText() shouldBe TITLE
    }

    private fun joinKeys() {
        val scene = scenes.listed()

        val joined = scenes.request(OLD, scene, api.user())
        val pending = api.ok(scenes.pending(OLD, scene))

        joined.status shouldBe HttpStatus.CREATED.value()
        scenes.keys(joined.json) shouldBe setOf("partyUuid", "status")
        scenes.keys(pending) shouldBe setOf("partyUuid", "postUuid", "requests")
        scenes.keys(pending.path("requests").single()) shouldBe setOf(
            "userUuid", "nickname", "hasProfileImage", "isWithdrawn", "applicationNote", "appliedAt", "requestedAt",
        )
    }

    private fun memberAndNoticeKeys() {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))

        scenes.keys(api.ok(scenes.members(OLD, scene)).single()) shouldBe setOf(
            "userUuid", "nickname", "hasProfileImage", "isWithdrawn", "role", "appliedAt", "joinedAt",
        )
        val notice = api.ok(api.get(host, "/parties/${scene.party}/plan/notice"))
        scenes.keys(notice) shouldBe setOf("partyUuid", "content")
    }

    private fun myPartyKeys() {
        val scene = scenes.listed()
        val mine = api.items(api.ok(api.get(scene.host, "/users/me/parties"))).single()
        scenes.keys(mine) shouldBe setOf(
            "partyUuid", "roomUuid", "name", "destination", "region", "place", "tourContentId", "itinStart",
            "itinFinish", "joined", "capacity", "progressStatus", "recruitmentStatus", "role", "appliedAt",
            "joinedAt", "createdAt", "lastEditedAt", "planUuid",
        )
    }

    private fun unknownParty() {
        val user = api.user()
        val gone = UUID.randomUUID()

        api.get(user, "/parties/$gone/members").status shouldBe HttpStatus.FORBIDDEN.value()
        api.get(user, "/parties/$gone/join-requests").status shouldBe HttpStatus.FORBIDDEN.value()
        api.get(user, "/parties/$gone/plan").status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun sharedPostAndRooms() {
        val scene = scenes.listed()

        val post = scenes.shown(scene)
        post.path("partyUuid").asText() shouldBe scene.party.toString()
        post.path("partyName").asText() shouldBe TITLE
        val room = api.ok(api.get(scene.host, "/chat/rooms")).path("rooms").single()
        scenes.keys(room) shouldContainAll listOf(
            "roomUuid", "partyUuid", "partyName", "lastMessage", "lastMessageAt", "unreadCount",
        )
        room.path("partyUuid").asText() shouldBe scene.party.toString()
        room.path("partyName").asText() shouldBe TITLE
    }

    private fun sharedApplications() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val shared = listOf("partyUuid", "partyName", "postUuid", "applicationNote", "appliedAt")

        val mine = api.items(api.ok(api.get(applicant, "/users/me/applications"))).single()
        val received = api.ok(api.get(scene.host, "/notification-center/received-applications"))
            .path("applications").single()
        val sent = api.ok(api.get(applicant, "/notification-center/sent-applications"))
            .path("applications").single()

        scenes.keys(mine) shouldContainAll shared + listOf("status", "statusChangedAt")
        scenes.keys(received) shouldContainAll shared + listOf("userUuid", "nickname", "read", "requestedAt")
        scenes.keys(sent) shouldContainAll shared + listOf("status", "statusChangedAt", "read")
    }

    private companion object {
        val CREATE_POST_KEYS = setOf(
            "uuid", "title", "content", "createdAt", "lastEditedAt", "postStatus", "authorUuid", "isInstant",
            "itinStart", "itinFinish", "location", "region", "place", "tourContentId", "capacity", "joined",
            "companionSpec", "partyName", "planUuid", "isPlanPublic", "chatRoom",
        )

        // Added for the new app; the old one ignores keys it does not know.
        val ADDED_POST_KEYS = setOf("isPublic", "status")
    }
}
