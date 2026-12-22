package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles

/**
 * Chat of a companion for the new app: a completed companion's room refuses messages (AC17), rooms name
 * their post next to the old keys (AC20), and so does every room event (AC29).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class ChatRoomPostAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** [act] changes the room through a route family; its target is a member unless [byApplicant]. */
    private class RoomStory(
        val type: String,
        val byApplicant: Boolean = false,
        val act: (CompanionScenes, RouteFamily, Scene, User) -> Reply,
    )

    init {
        extensions(SpringExtension())

        given("AC17 새 경로로 완료한 동행의 채팅방") {
            then("AC17 멤버의 메시지는 오류 큐의 CHATROOM_ACCESS_DENIED이고 저장되지 않는다") { refusesMessages() }
        }
        given("AC20 채팅방 목록과 채팅방 응답") {
            then("AC20 공개된 동행의 방은 모집글 uuid와 옛 키를 함께 준다") { roomNamesPost() }
            then("AC20 숨은 초안의 방은 모집글 uuid가 null이고 공개하면 생긴다") { draftRoom() }
            then("AC20 생성 응답의 채팅방도 모집글 uuid를 준다") { roomInCreateResponse() }
        }
        STORIES.forEach { story ->
            given("AC29 방 이벤트 ${story.type}") {
                RouteFamily.entries.forEach { family ->
                    then("AC29 $family 경로로 일어난 ${story.type}에 postUuid와 partyUuid가 있다") {
                        eventNamesPost(story, family)
                    }
                }
            }
        }
        given("AC29 나머지 방 이벤트") {
            then("AC29 읽음 이벤트에도 postUuid와 partyUuid가 있다") { readEvent() }
            then("AC29 숨은 초안의 방 이벤트는 postUuid가 null이고 partyUuid는 있다") { draftEvent() }
        }
    }

    private fun connect(scene: Scene, user: User): RoomSocket {
        val socket = RoomSocket.connect(scenes.port, scenes.room(scene), api.token(user))
        socket.isAccepted() shouldBe true
        return socket
    }

    private fun watch(scene: Scene, user: User): RoomSocket =
        connect(scene, user).subscribe("/sub/chat/room/${scenes.room(scene)}/events")

    private fun messages(scene: Scene): Long =
        api.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", scenes.roomId(scene))

    private fun roomOf(user: User, scene: Scene): JsonNode = api.ok(api.get(user, "/chat/rooms")).path("rooms")
        .single { it.path("partyUuid").asText() == scene.party.toString() }

    private fun refusesMessages() {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val room = scenes.room(scene)
        connect(scene, member).use { socket ->
            socket.subscribe("/sub/chat/room/$room").subscribe("/user/queue/errors")
            socket.say(room, "완료 전")
            socket.awaitBody { it.path("body").asText() == "완료 전" }
            messages(scene) shouldBe 1L
            api.ok(scenes.complete(NEW, scene))

            socket.say(room, "완료 뒤")

            socket.awaitBody { it.has("errorCode") }.path("errorCode").asText() shouldBe "CHATROOM_ACCESS_DENIED"
            messages(scene) shouldBe 1L
        }
    }

    private fun roomNamesPost() {
        val scene = scenes.listed()
        val member = scenes.member(scene)

        listOf(scene.host, member).map { roomOf(it, scene) }.forEach { room ->
            room.path("postUuid").asText() shouldBe scene.post.toString()
            room.path("partyUuid").asText() shouldBe scene.party.toString()
            room.path("partyName").asText() shouldBe TITLE
        }
    }

    private fun draftRoom() {
        val draft = scenes.draft()

        roomOf(draft.host, draft).path("postUuid").textValue() shouldBe null
        val scene = scenes.publish(draft)

        roomOf(scene.host, scene).path("postUuid").asText() shouldBe scene.post.toString()
    }

    private fun roomInCreateResponse() {
        val host = api.user()
        val drafted = api.createParty(host)
        val party = api.uuidOf(drafted, "uuid")
        val published = api.ok(api.publish(host, party))
        val oneRequest = api.ok(scenes.create(host, scenes.companionPart()))

        drafted.path("chatRoom").path("postUuid").textValue() shouldBe null
        drafted.path("chatRoom").path("partyUuid").asText() shouldBe party.toString()
        listOf(published, oneRequest).forEach {
            it.path("chatRoom").path("postUuid").asText() shouldBe it.path("uuid").asText()
        }
    }

    private fun shouldName(event: JsonNode, scene: Scene) {
        event.path("postUuid").asText() shouldBe scene.post.toString()
        event.path("partyUuid").asText() shouldBe scene.party.toString()
    }

    private fun eventNamesPost(story: RoomStory, family: RouteFamily) {
        val scene = scenes.listed()
        val watcher = scenes.member(scene)
        val target = if (story.byApplicant) scenes.applicant(scene) else scenes.member(scene)
        watch(scene, watcher).use { socket ->
            api.ok(story.act(scenes, family, scene, target))

            shouldName(socket.awaitBody { it.path("type").asText() == story.type }, scene)
        }
    }

    private fun readEvent() {
        val scene = scenes.listed()
        val watcher = scenes.member(scene)
        watch(scene, watcher).use { socket ->
            connect(scene, scene.host).use { it.say(scenes.room(scene), "읽어 주세요") }

            shouldName(socket.awaitBody { it.path("type").asText() == "CHAT_READ_UPDATED" }, scene)
        }
    }

    private fun draftEvent() {
        val draft = scenes.draft()
        val watcher = scenes.member(draft)
        val applicant = scenes.applicant(draft)
        watch(draft, watcher).use { socket ->
            api.ok(scenes.decide(OLD, draft, applicant, APPROVE))

            val event = socket.awaitBody { it.path("type").asText() == "MEMBER_JOINED" }
            event.path("postUuid").textValue() shouldBe null
            event.path("partyUuid").asText() shouldBe draft.party.toString()
        }
    }

    private companion object {
        val STORIES = listOf(
            RoomStory("MEMBER_JOINED", byApplicant = true) { scenes, family, scene, user ->
                scenes.decide(family, scene, user, APPROVE)
            },
            RoomStory("MEMBER_BANNED") { scenes, family, scene, user -> scenes.ban(family, scene, user) },
            RoomStory("MEMBER_LEFT") { scenes, family, scene, user -> scenes.leave(family, scene, user) },
            RoomStory("PARTY_COMPLETED") { scenes, family, scene, _ -> scenes.complete(family, scene) },
        )
    }
}
