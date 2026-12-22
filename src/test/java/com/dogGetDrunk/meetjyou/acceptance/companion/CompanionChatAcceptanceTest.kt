package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.ApplicationContext
import org.springframework.messaging.converter.MappingJackson2MessageConverter
import org.springframework.messaging.simp.stomp.StompFrameHandler
import org.springframework.messaging.simp.stomp.StompHeaders
import org.springframework.messaging.simp.stomp.StompSession
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.messaging.WebSocketStompClient
import java.lang.reflect.Type
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Chat of a companion made by the old POST /parties: the room comes with it and carries messages
 * between members (AC6, AC7), and a send after completion is refused on the error queue (AC18).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionChatAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    @LocalServerPort private var port: Int = 0

    private val api by lazy { LegacyApi(context) }

    init {
        extensions(SpringExtension())

        given("AC6 AC7 옛 POST /parties로 만든 동행의 채팅방") {
            then("AC6 AC7 채팅방 목록에 보이고 멤버끼리 메시지를 주고받는다") { chatBetweenMembers() }
        }
        given("AC18 완료된 동행의 채팅방") {
            then("AC18 보내기는 오류 큐로 CHATROOM_ACCESS_DENIED가 온다") { sendAfterCompletion() }
        }
    }

    private fun chatBetweenMembers() {
        val host = api.user()
        val member = api.user()
        val created = api.createParty(host)
        val party = api.uuidOf(created, "uuid")
        val room = created.path("chatRoom").path("uuid").asText()
        created.path("chatRoom").path("partyUuid").asText() shouldBe party.toString()
        api.join(host, party, member)
        api.texts(api.ok(api.get(member, "/chat/rooms")).path("rooms").toList(), "roomUuid") shouldContain room

        val listener = connect(member, room)
        val received = subscribe(listener, "/sub/chat/room/$room")
        val sender = connect(host, room)
        Thread.sleep(SETTLE_MILLIS)
        sender.send(SEND_DESTINATION, mapOf("roomUuid" to room, "message" to MESSAGE))

        received.get(WAIT_SECONDS, TimeUnit.SECONDS)["body"] shouldBe MESSAGE
        sender.disconnect()
        listener.disconnect()
    }

    private fun sendAfterCompletion() {
        val host = api.user()
        val created = api.createParty(host)
        val party = api.uuidOf(created, "uuid")
        val room = created.path("chatRoom").path("uuid").asText()
        val session = connect(host, room)
        val error = subscribe(session, ERROR_QUEUE)
        Thread.sleep(SETTLE_MILLIS)

        api.complete(host, party)
        session.send(SEND_DESTINATION, mapOf("roomUuid" to room, "message" to MESSAGE))

        error.get(WAIT_SECONDS, TimeUnit.SECONDS)["errorCode"] shouldBe "CHATROOM_ACCESS_DENIED"
        session.disconnect()
    }

    private fun connect(user: User, room: String): StompSession {
        val client = WebSocketStompClient(StandardWebSocketClient())
        client.messageConverter = MappingJackson2MessageConverter()
        val headers = StompHeaders()
        headers.add("roomUuid", room)
        headers.add("Authorization", "Bearer ${api.token(user)}")
        val handler = object : StompSessionHandlerAdapter() {}
        return client.connectAsync("ws://localhost:$port/ws-chat", null, headers, handler)
            .get(WAIT_SECONDS, TimeUnit.SECONDS)
    }

    private fun subscribe(session: StompSession, destination: String): CompletableFuture<Map<*, *>> {
        val frame = CompletableFuture<Map<*, *>>()
        session.subscribe(
            destination,
            object : StompFrameHandler {
                override fun getPayloadType(headers: StompHeaders): Type = Map::class.java

                override fun handleFrame(headers: StompHeaders, payload: Any?) {
                    (payload as? Map<*, *>)?.let { frame.complete(it) }
                }
            },
        )
        return frame
    }

    private companion object {
        const val SEND_DESTINATION = "/pub/chat/message"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val MESSAGE = "안녕하세요"
        const val WAIT_SECONDS = 5L
        const val SETTLE_MILLIS = 300L
    }
}
