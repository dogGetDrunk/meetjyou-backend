package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.ChatController
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompErrorHandler
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.mockk.mockk
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.core.MethodParameter
import org.springframework.messaging.handler.annotation.MessageExceptionHandler
import org.springframework.messaging.handler.invocation.MethodArgumentResolutionException
import org.springframework.messaging.support.GenericMessage
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.lang.reflect.Method
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatMalformedBodyAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val clients = mutableListOf<WireClient>()
    private val controllerLogger = LoggerFactory.getLogger(ChatController::class.java) as Logger
    private val errorHandlerLogger = LoggerFactory.getLogger(ChatStompErrorHandler::class.java) as Logger
    private var controllerAppender: ListAppender<ILoggingEvent>? = null
    private var errorHandlerAppender: ListAppender<ILoggingEvent>? = null

    private class WireClient(
        val session: WebSocketSession,
        val frames: LinkedBlockingQueue<String>,
        val closeStatus: CompletableFuture<CloseStatus>,
    ) {
        fun send(frame: String) = session.sendMessage(TextMessage(frame))

        fun awaitMatching(timeoutMillis: Long, predicate: (String) -> Boolean): String? {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
            var found: String? = null
            while (found == null) {
                val remaining = deadline - System.nanoTime()
                val frame = if (remaining > 0L) frames.poll(remaining, TimeUnit.NANOSECONDS) else null
                if (frame == null) break
                if (predicate(frame)) found = frame
            }
            return found
        }

        fun close() {
            if (session.isOpen) session.close()
        }

        companion object {
            fun open(port: Int, clients: MutableList<WireClient>): WireClient {
                val frames = LinkedBlockingQueue<String>()
                val closeStatus = CompletableFuture<CloseStatus>()
                val handler = object : TextWebSocketHandler() {
                    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
                        frames.add(message.payload)
                    }

                    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
                        closeStatus.complete(status)
                    }
                }
                val session = StandardWebSocketClient()
                    .execute(handler, "ws://localhost:$port/ws-chat")
                    .get(OPEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                return WireClient(session, frames, closeStatus).also { clients.add(it) }
            }
        }
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            val ctrlAppender = ListAppender<ILoggingEvent>().apply { start() }
            val errAppender = ListAppender<ILoggingEvent>().apply { start() }
            controllerAppender = ctrlAppender
            errorHandlerAppender = errAppender
            controllerLogger.addAppender(ctrlAppender)
            errorHandlerLogger.addAppender(errAppender)
        }

        afterEach {
            controllerAppender?.let {
                controllerLogger.detachAppender(it)
                it.stop()
            }
            errorHandlerAppender?.let {
                errorHandlerLogger.detachAppender(it)
                it.stop()
            }
            controllerAppender = null
            errorHandlerAppender = null
            clients.forEach { it.close() }
            clients.clear()
            chatTestDataHelper.cleanup()
        }

        given("AC15 malformed SEND bodies") {
            val cases = listOf(
                "malformed JSON" to { _: UUID -> "{broken-$BODY_SENTINEL" },
                "missing roomUuid" to { _: UUID -> """{"message":"$BODY_SENTINEL"}""" },
                "missing message" to { roomUuid: UUID -> """{"roomUuid":"$roomUuid","extra":"$BODY_SENTINEL"}""" },
                "invalid roomUuid" to { _: UUID -> """{"roomUuid":"bad-uuid-$BODY_SENTINEL","message":"hello"}""" },
                "invalid clientMessageId" to { roomUuid: UUID ->
                    """{"roomUuid":"$roomUuid","message":"hello","clientMessageId":"bad-$BODY_SENTINEL"}"""
                },
                "empty body" to { _: UUID -> "" },
            )
            cases.forEach { (label, payloadBuilder) ->
                `when`("client sends $label") {
                    then("INVALID_INPUT_VALUE arrives on error queue without ERROR log or leaked body") {
                        val data = chatTestDataHelper.createTestData()
                        val client = connectedWithErrorQueue(data.roomUuid, data.userUuid)
                        val payload = payloadBuilder(data.roomUuid)
                        val frame =
                            "SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$payload$NUL"
                        client.send(frame)

                        val rawJson = awaitErrorQueueJson(client)
                        val parsed = objectMapper.readValue(rawJson, Map::class.java)
                        parsed["errorCode"] shouldBe ErrorCode.INVALID_INPUT_VALUE.name
                        parsed["status"] shouldBe ErrorCode.INVALID_INPUT_VALUE.status.value()
                        rawJson shouldNotContain BODY_SENTINEL

                        client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
                        client.session.isOpen shouldBe true
                        chatTestDataHelper.messageUuids().shouldBeEmpty()
                        controllerAppender?.list.orEmpty().filter { it.level == Level.ERROR }.shouldBeEmpty()
                        controllerAppender?.list.orEmpty()
                            .filter { it.formattedMessage.contains(BODY_SENTINEL) }.shouldBeEmpty()
                        errorHandlerAppender?.list.orEmpty().filter { it.level == Level.ERROR }.shouldBeEmpty()
                    }
                }
            }
        }

        given("AC15 existing message validation codes remain unchanged") {
            `when`("client sends whitespace-only message") {
                then("EMPTY_CHAT_MESSAGE arrives on error queue and connection stays open") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedWithErrorQueue(data.roomUuid, data.userUuid)
                    val payload = """{"roomUuid":"${data.roomUuid}","message":"   "}"""
                    client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$payload$NUL")

                    val parsed = objectMapper.readValue(awaitErrorQueueJson(client), Map::class.java)
                    parsed["errorCode"] shouldBe ErrorCode.EMPTY_CHAT_MESSAGE.name
                    parsed["status"] shouldBe ErrorCode.EMPTY_CHAT_MESSAGE.status.value()
                    client.session.isOpen shouldBe true
                    chatTestDataHelper.messageUuids().shouldBeEmpty()
                }
            }

            `when`("client sends a message longer than 1000 characters") {
                then("CHAT_MESSAGE_TOO_LONG arrives on error queue and connection stays open") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connectedWithErrorQueue(data.roomUuid, data.userUuid)
                    val tooLong = "a".repeat(MAX_MESSAGE_LENGTH + 1)
                    val payload = """{"roomUuid":"${data.roomUuid}","message":"$tooLong"}"""
                    client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$payload$NUL")

                    val parsed = objectMapper.readValue(awaitErrorQueueJson(client), Map::class.java)
                    parsed["errorCode"] shouldBe ErrorCode.CHAT_MESSAGE_TOO_LONG.name
                    parsed["status"] shouldBe ErrorCode.CHAT_MESSAGE_TOO_LONG.status.value()
                    client.session.isOpen shouldBe true
                    chatTestDataHelper.messageUuids().shouldBeEmpty()
                }
            }
        }

        given("AC15 non-body argument resolution failure") {
            `when`("ChatController handles MethodArgumentResolutionException") {
                then("it remains INTERNAL_SERVER_ERROR rather than INVALID_INPUT_VALUE") {
                    val controller = ChatController(mockk())
                    val method = ChatMalformedBodyAcceptanceTest::class.java
                        .getDeclaredMethod("sampleParam", String::class.java)
                    val parameter = MethodParameter(method, 0)
                    val exception = MethodArgumentResolutionException(
                        GenericMessage(ByteArray(0)),
                        parameter,
                        "non-body resolution failure",
                    )

                    val handler = findExceptionHandler(MethodArgumentResolutionException::class.java)
                    val response = handler.invoke(controller, exception) as ErrorResponse
                    response.errorCode shouldBe ErrorCode.INTERNAL_SERVER_ERROR.name
                    response.status shouldBe ErrorCode.INTERNAL_SERVER_ERROR.status.value()
                }
            }
        }
    }

    private fun connectedWithErrorQueue(roomUuid: UUID, userUuid: UUID): WireClient {
        val client = WireClient.open(port, clients)
        val token = jwtProvider.generateAccessToken(userUuid, Role.USER)
        val auth = "Authorization:Bearer $token\n"
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nroomUuid:$roomUuid\n$auth\n$NUL")
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        client.send("SUBSCRIBE\nid:$ERR_SUB\ndestination:$ERROR_QUEUE\n\n$NUL")
        Thread.sleep(ERR_QUEUE_WAIT_MILLIS)
        return client
    }

    private fun awaitErrorQueueJson(client: WireClient): String {
        val frame = client.awaitMatching(TIMEOUT_MILLIS) { it.contains("\nsubscription:$ERR_SUB\n") }.shouldNotBeNull()
        return frame.substringAfter("\n\n").trimEnd('\u0000')
    }

    private fun findExceptionHandler(exceptionType: Class<out Throwable>): Method {
        val candidates = ChatController::class.java.declaredMethods.flatMap { method ->
            val ann = method.getAnnotation(MessageExceptionHandler::class.java) ?: return@flatMap emptyList()
            val types = ann.value.map { it.java }.ifEmpty {
                method.parameterTypes.filter { Throwable::class.java.isAssignableFrom(it) }
            }
            types.filter { it.isAssignableFrom(exceptionType) }.map { it to method }
        }
        return candidates.minByOrNull { (declared, _) ->
            generateSequence<Class<*>>(exceptionType) { it.superclass }.indexOf(declared)
        }?.second ?: error("No @MessageExceptionHandler matches ${exceptionType.name}")
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    private fun sampleParam(value: String) = Unit

    private companion object {
        const val NUL = "\u0000"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val ERR_SUB = "err-sub"
        const val BODY_SENTINEL = "sentinel-payload-ac15"
        const val MAX_MESSAGE_LENGTH = 1000
        const val ERR_QUEUE_WAIT_MILLIS = 300L
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val SILENCE_MILLIS = 400L
    }
}
