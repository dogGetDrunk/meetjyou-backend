package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRequest
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldMatch
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeout
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.messaging.converter.MappingJackson2MessageConverter
import org.springframework.messaging.simp.stomp.StompFrameHandler
import org.springframework.messaging.simp.stomp.StompHeaders
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.messaging.WebSocketStompClient
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
class ChatIntegrationTest : BehaviorSpec() {

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var rest: TestRestTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Value("\${local.server.port}")
    private var port: Int = 0

    @MockBean
    private lateinit var firebaseApp: FirebaseApp

    @MockBean
    private lateinit var ociAuthProvider: AuthenticationDetailsProvider

    @MockBean
    private lateinit var objectStorageClient: ObjectStorageClient

    @MockBean
    private lateinit var workRequestClient: WorkRequestClient

    init {
        extensions(SpringExtension())

        given("valid JWT and active party membership") {
            lateinit var token: String
            lateinit var roomUuid: UUID
            lateinit var userUuid: UUID

            beforeEach {
                val data = chatTestDataHelper.createTestData()
                token = jwtProvider.generateAccessToken(data.userUuid, com.dogGetDrunk.meetjyou.user.Role.USER)
                roomUuid = data.roomUuid
                userUuid = data.userUuid
            }

            afterEach {
                chatTestDataHelper.cleanup()
            }

            `when`("user connects via STOMP and sends a message") {
                then("broadcast is received on the chat room subscription") {
                    val received = CompletableFuture<Map<*, *>>()

                    val client = WebSocketStompClient(StandardWebSocketClient()).apply {
                        messageConverter = MappingJackson2MessageConverter()
                    }

                    val connectHeaders = StompHeaders().apply {
                        add("roomUuid", roomUuid.toString())
                        add("Authorization", "Bearer $token")
                    }

                    val connectError = CompletableFuture<Throwable>()
                    val session = client.connectAsync(
                        "ws://localhost:$port/ws-chat",
                        null,
                        connectHeaders,
                        object : StompSessionHandlerAdapter() {
                            override fun handleException(
                                s: org.springframework.messaging.simp.stomp.StompSession,
                                command: org.springframework.messaging.simp.stomp.StompCommand?,
                                headers: StompHeaders,
                                payload: ByteArray,
                                exception: Throwable,
                            ) { connectError.complete(exception) }

                            override fun handleTransportError(
                                s: org.springframework.messaging.simp.stomp.StompSession,
                                exception: Throwable,
                            ) { connectError.complete(exception) }
                        },
                    ).get(5, TimeUnit.SECONDS)

                    session shouldNotBe null

                    session.subscribe(
                        "/sub/chat/room/$roomUuid",
                        object : StompFrameHandler {
                            override fun getPayloadType(headers: StompHeaders) = Map::class.java
                            override fun handleFrame(headers: StompHeaders, payload: Any?) {
                                (payload as? Map<*, *>)?.let { received.complete(it) }
                            }
                        },
                    )

                    delay(300)

                    if (connectError.isDone) throw connectError.get()

                    session.send(
                        "/pub/chat/message",
                        ChatMessageRequest(roomUuid = roomUuid, message = "hello from test"),
                    )

                    // The broadcast is sent after commit, so cleanup() can't race a pending insert.
                    val message = withTimeout(5000L) { received.await() }
                    message["body"] shouldBe "hello from test"
                    message["createdAt"].toString() shouldMatch UTC_MILLIS

                    session.disconnect()
                }
            }

            `when`("소수 초가 0인 시각으로 저장된 메시지를 지난 메시지 조회로 받으면") {
                then("createdAt이 소수 초 3자리로 온다") {
                    val messageId = chatTestDataHelper.addMessage(roomUuid, userUuid)
                    chatTestDataHelper.setMessageCreatedAt(messageId, Instant.parse("2026-12-31T01:02:03Z"))

                    val messages = getJson("/api/v1/chat/rooms/$roomUuid/messages", token).path("messages")

                    messages.single().path("createdAt").asText() shouldBe "2026-12-31T01:02:03.000Z"
                }
            }

            `when`("API 문서에서 채팅 메시지 응답을 보면") {
                then("createdAt에 소수 초 3자리 형식의 설명과 예시가 있다") {
                    val createdAt = getJson("/v3/api-docs", token)
                        .at("/components/schemas/ChatMessageResponse/properties/createdAt")

                    createdAt.path("description").asText() shouldContain "소수 초 3자리"
                    createdAt.path("example").asText() shouldMatch UTC_MILLIS
                }
            }

            `when`("빈 메시지를 SEND하면") {
                then("연결은 유지되고 보낸 사람의 /user/queue/errors로 EMPTY_CHAT_MESSAGE가 온다") {
                    val error = CompletableFuture<Map<*, *>>()
                    val session = stompClient().connectAsync(
                        wsUrl(),
                        null,
                        connectHeaders(roomUuid, token),
                        object : StompSessionHandlerAdapter() {},
                    ).get(5, TimeUnit.SECONDS)

                    session.subscribe(
                        "/user${ChatController.ERROR_QUEUE}",
                        object : StompFrameHandler {
                            override fun getPayloadType(headers: StompHeaders) = Map::class.java
                            override fun handleFrame(headers: StompHeaders, payload: Any?) {
                                error.complete(payload as Map<*, *>)
                            }
                        },
                    )
                    delay(300)

                    session.send("/pub/chat/message", ChatMessageRequest(roomUuid = roomUuid, message = "   "))

                    val body = withTimeout(5000L) { error.await() }
                    body["errorCode"] shouldBe ErrorCode.EMPTY_CHAT_MESSAGE.name
                    session.isConnected shouldBe true
                    session.disconnect()
                }
            }

            `when`("만료된 access token으로 CONNECT하면") {
                then("ERROR 프레임 본문에 EXPIRED_TOKEN이 와서 앱이 갱신 후 재연결할 수 있다") {
                    val expired = jwtProvider.generateAccessToken(
                        userUuid,
                        com.dogGetDrunk.meetjyou.user.Role.USER,
                        EXPIRED_MILLIS,
                    )
                    val errorFrame = CompletableFuture<Pair<String?, Map<*, *>>>()

                    stompClient().connectAsync(
                        wsUrl(),
                        null,
                        connectHeaders(roomUuid, expired),
                        object : StompSessionHandlerAdapter() {
                            override fun getPayloadType(headers: StompHeaders) = Map::class.java
                            override fun handleFrame(headers: StompHeaders, payload: Any?) {
                                errorFrame.complete(headers.getFirst("message") to payload as Map<*, *>)
                            }
                        },
                    )

                    val (messageHeader, body) = withTimeout(5000L) { errorFrame.await() }
                    messageHeader shouldBe ErrorCode.EXPIRED_TOKEN.name
                    body["errorCode"] shouldBe ErrorCode.EXPIRED_TOKEN.name
                    body["status"] shouldBe HttpStatus.UNAUTHORIZED.value()
                }
            }
        }
    }

    private fun getJson(path: String, token: String): JsonNode {
        val headers = HttpHeaders().apply { setBearerAuth(token) }
        val response = rest.exchange(path, HttpMethod.GET, HttpEntity<Void>(headers), String::class.java)
        response.statusCode shouldBe HttpStatus.OK
        return objectMapper.readTree(response.body)
    }

    private fun stompClient() = WebSocketStompClient(StandardWebSocketClient()).apply {
        messageConverter = MappingJackson2MessageConverter()
    }

    private fun wsUrl() = "ws://localhost:$port/ws-chat"

    private fun connectHeaders(roomUuid: UUID, token: String) = StompHeaders().apply {
        add("roomUuid", roomUuid.toString())
        add("Authorization", "Bearer $token")
    }

    companion object {
        private const val EXPIRED_MILLIS = -60_000L
        private val UTC_MILLIS = Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z")
    }
}
