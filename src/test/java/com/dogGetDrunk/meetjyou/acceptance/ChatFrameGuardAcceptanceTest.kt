package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompErrorHandler
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.handler.TextWebSocketHandler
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
class ChatFrameGuardAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var messagingTemplate: SimpMessagingTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val clients = mutableListOf<WireClient>()
    private val errorHandlerLogger = LoggerFactory.getLogger(ChatStompErrorHandler::class.java) as Logger
    private var logAppender: ListAppender<ILoggingEvent>? = null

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

        afterEach {
            logAppender?.let {
                errorHandlerLogger.detachAppender(it)
                it.stop()
            }
            logAppender = null
            clients.forEach { it.close() }
            clients.clear()
            chatTestDataHelper.cleanup()
        }

        given("AC1 normal chat lifecycle") {
            `when`("member connects, subscribes to room, events, and error queue, sends, and disconnects") {
                then("message is persisted, delivered, and disconnect finishes without rejection ERROR") {
                    val data = chatTestDataHelper.createTestData()
                    val peerUuid = chatTestDataHelper.addMember(data.roomUuid, "peerAc1", MemberStatus.JOINED)
                    val sender = connected(data.roomUuid, data.userUuid)
                    val receiver = connected(data.roomUuid, peerUuid)

                    sender.send("SUBSCRIBE\nid:room\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    sender.send("SUBSCRIBE\nid:ev\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL")
                    sender.send("SUBSCRIBE\nid:err\ndestination:$ERROR_QUEUE\n\n$NUL")
                    receiver.send("SUBSCRIBE\nid:recv\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    awaitRoomReady(receiver, data.roomUuid)

                    val body = """{"roomUuid":"${data.roomUuid}","message":"hello-ac1"}"""
                    sender.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")

                    receiver.awaitMatching(TIMEOUT_MILLIS) { it.contains("hello-ac1") }.shouldNotBeNull()
                    chatTestDataHelper.messageUuids().shouldHaveSize(1)
                    sender.send("DISCONNECT\n\n$NUL")
                    sender.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                    sender.frames.filter { isRejectionError(it) }.shouldBeEmpty()
                }
            }
        }

        given("AC2 authenticated control commands and heartbeat") {
            `when`("authenticated client sends UNSUBSCRIBE (with and without id), ACK, NACK, and heartbeat") {
                then("all pass without ERROR and the connection stays open and usable") {
                    val data = chatTestDataHelper.createTestData()
                    val client = connected(data.roomUuid, data.userUuid)
                    client.send("SUBSCRIBE\nid:s1\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                    client.send("SUBSCRIBE\nid:s2\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL")
                    awaitRoomReady(client, data.roomUuid)

                    client.send("UNSUBSCRIBE\nid:s2\n\n$NUL")
                    client.send("UNSUBSCRIBE\n\n$NUL")
                    client.send("ACK\nid:ack-1\n\n$NUL")
                    client.send("NACK\nid:nack-1\n\n$NUL")
                    client.send("\n")

                    client.awaitMatching(SILENCE_MILLIS) { it.startsWith("ERROR\n") }.shouldBeNull()
                    client.session.isOpen shouldBe true
                    val body = """{"roomUuid":"${data.roomUuid}","message":"still-alive-ac2"}"""
                    client.send("SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL")
                    client.awaitMatching(TIMEOUT_MILLIS) { it.contains("still-alive-ac2") }.shouldNotBeNull()
                }
            }
        }

        given("AC3 non-allowlisted standard STOMP commands") {
            DISALLOWED_COMMANDS.forEach { command ->
                listOf(false, true).forEach { authenticated ->
                    val state = if (authenticated) "authenticated" else "unauthenticated"
                    `when`("$state client sends $command") {
                        then("ERROR(CHAT_COMMAND_NOT_ALLOWED) closes connection and nothing reaches victim") {
                            val data = chatTestDataHelper.createTestData()
                            val victimUuid = chatTestDataHelper.addMember(
                                data.roomUuid,
                                "vicAc3",
                                MemberStatus.JOINED,
                            )
                            val victim = connected(data.roomUuid, victimUuid)
                            victim.send("SUBSCRIBE\nid:vic\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
                            awaitRoomReady(victim, data.roomUuid)

                            val actor = if (authenticated) {
                                connected(data.roomUuid, data.userUuid)
                            } else {
                                WireClient.open(port, clients)
                            }
                            actor.send(disallowedFrame(command, data.roomUuid))

                            assertRejected(actor, ErrorCode.CHAT_COMMAND_NOT_ALLOWED)
                            victim.awaitMatching(SILENCE_MILLIS) { it.contains(FORGED_MARKER) }.shouldBeNull()
                        }
                    }
                }
            }
        }

        given("AC4 unauthenticated commands that require login") {
            `when`("unauthenticated client sends SUBSCRIBE (room, events, error queue, no id)") {
                then("each returns ERROR(UNAUTHENTICATED) and closes the connection") {
                    val data = chatTestDataHelper.createTestData()
                    val frames = listOf(
                        "SUBSCRIBE\nid:r\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL",
                        "SUBSCRIBE\nid:e\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL",
                        "SUBSCRIBE\nid:q\ndestination:$ERROR_QUEUE\n\n$NUL",
                        "SUBSCRIBE\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL",
                    )
                    frames.forEach { frame ->
                        val client = WireClient.open(port, clients)
                        client.send(frame)
                        assertRejected(client, ErrorCode.UNAUTHENTICATED)
                    }
                }
            }

            `when`("unauthenticated client sends SEND, UNSUBSCRIBE, ACK, or NACK") {
                then("each returns ERROR(UNAUTHENTICATED), closes connection, and saves no message") {
                    val data = chatTestDataHelper.createTestData()
                    val body = """{"roomUuid":"${data.roomUuid}","message":"unauth-ac4"}"""
                    val frames = listOf(
                        "SEND\ndestination:/pub/chat/message\ncontent-type:application/json\n\n$body$NUL",
                        "UNSUBSCRIBE\nid:u1\n\n$NUL",
                        "UNSUBSCRIBE\n\n$NUL",
                        "ACK\nid:a1\n\n$NUL",
                        "NACK\nid:n1\n\n$NUL",
                    )
                    frames.forEach { frame ->
                        val client = WireClient.open(port, clients)
                        client.send(frame)
                        assertRejected(client, ErrorCode.UNAUTHENTICATED)
                    }
                    chatTestDataHelper.messageUuids().shouldBeEmpty()
                }
            }
        }

        given("AC5 DISCONNECT before authentication") {
            `when`("unauthenticated client sends DISCONNECT") {
                then("it is not rejected with a rejection ERROR or logged as an error and closes the session") {
                    val appender = ListAppender<ILoggingEvent>().apply { start() }
                    logAppender = appender
                    errorHandlerLogger.addAppender(appender)

                    val client = WireClient.open(port, clients)
                    client.send("DISCONNECT\n\n$NUL")

                    client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                    client.frames.filter { isRejectionError(it) }.shouldBeEmpty()
                    appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
                    appender.list.filter { it.formattedMessage.contains("STOMP frame rejected") }.shouldBeEmpty()
                }
            }

            `when`("unauthenticated socket closes and server generates DISCONNECT") {
                then("it is not rejected or logged as an error") {
                    val appender = ListAppender<ILoggingEvent>().apply { start() }
                    logAppender = appender
                    errorHandlerLogger.addAppender(appender)

                    val client = WireClient.open(port, clients)
                    client.close()
                    client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                    Thread.sleep(SILENCE_MILLIS)

                    appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
                    appender.list.filter { it.formattedMessage.contains("STOMP frame rejected") }.shouldBeEmpty()
                }
            }
        }

        given("AC17 duplicate CONNECT/STOMP and unknown command regressions") {
            listOf(
                "CONNECT" to "CONNECT",
                "CONNECT" to "STOMP",
                "STOMP" to "CONNECT",
                "STOMP" to "STOMP",
            ).forEach { (first, second) ->
                `when`("client sends $second after $first") {
                    then("ERROR(INVALID_INPUT_VALUE) closes the connection") {
                        val data = chatTestDataHelper.createTestData()
                        val otherRoomUuid = chatTestDataHelper.addRoomFor(data.userUuid)
                        val client = connected(data.roomUuid, data.userUuid, first)
                        val token = jwtProvider.generateAccessToken(data.userUuid, Role.USER)
                        val auth = "Authorization:Bearer $token\n"
                        val frame =
                            "$second\naccept-version:1.2\nhost:localhost\nroomUuid:$otherRoomUuid\n$auth\n$NUL"
                        client.send(frame)
                        assertRejected(client, ErrorCode.INVALID_INPUT_VALUE)
                    }
                }
            }

            listOf(false, true).forEach { authenticated ->
                val state = if (authenticated) "authenticated" else "unauthenticated"
                `when`("$state client sends an unknown non-STOMP command") {
                    then("ERROR(INTERNAL_SERVER_ERROR) closes the connection") {
                        val data = chatTestDataHelper.createTestData()
                        val client = if (authenticated) {
                            connected(data.roomUuid, data.userUuid)
                        } else {
                            WireClient.open(port, clients)
                        }
                        client.send("$UNKNOWN_COMMAND\n\n$NUL")
                        assertRejected(client, ErrorCode.INTERNAL_SERVER_ERROR)
                    }
                }
            }
        }
    }

    private fun connected(roomUuid: UUID, userUuid: UUID, command: String = "CONNECT"): WireClient {
        val client = WireClient.open(port, clients)
        val token = jwtProvider.generateAccessToken(userUuid, Role.USER)
        val auth = "Authorization:Bearer $token\n"
        client.send("$command\naccept-version:1.2\nhost:localhost\nroomUuid:$roomUuid\n$auth\n$NUL")
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        return client
    }

    // Spring's StompSubProtocolHandler translates a receipt-less DISCONNECT_ACK into an empty-body
    // ERROR frame with message "Session closed."; ChatStompErrorHandler always emits an errorCode
    // message header and a non-empty ErrorResponse JSON body.
    private fun isRejectionError(frame: String): Boolean {
        if (!frame.startsWith("ERROR\n")) return false
        val messageHeader = frame.substringBefore("\n\n")
            .lineSequence()
            .firstOrNull { it.startsWith("message:") }
            ?.removePrefix("message:")
        val body = frame.substringAfter("\n\n", "").trimEnd('\u0000')
        return messageHeader != SESSION_CLOSED_MESSAGE || body.isNotEmpty()
    }

    private fun assertRejected(client: WireClient, errorCode: ErrorCode) {
        val error = client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("ERROR\n") }.shouldNotBeNull()
        error shouldContain "\nmessage:${errorCode.name}\n"
        val json = error.substringAfter("\n\n").trimEnd('\u0000')
        val parsed = objectMapper.readValue(json, Map::class.java)
        parsed["errorCode"] shouldBe errorCode.name
        parsed["status"] shouldBe errorCode.status.value()
        client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
    }

    private fun awaitRoomReady(client: WireClient, roomUuid: UUID) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            messagingTemplate.convertAndSend("/sub/chat/room/$roomUuid", mapOf("marker" to CONTROL_MARKER))
            if (client.awaitMatching(CONTROL_RETRY_MILLIS) { it.contains(CONTROL_MARKER) } != null) return
        }
        error("room subscription never became routable")
    }

    private companion object {
        const val NUL = "\u0000"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val FORGED_MARKER = "forged-ac3"
        const val CONTROL_MARKER = "control-ready"
        const val SESSION_CLOSED_MESSAGE = "Session closed."
        const val UNKNOWN_COMMAND = "NOT_A_STOMP_COMMAND"
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val CONTROL_RETRY_MILLIS = 300L
        const val SILENCE_MILLIS = 500L
        val DISALLOWED_COMMANDS = listOf("BEGIN", "COMMIT", "ABORT", "MESSAGE", "RECEIPT", "CONNECTED", "ERROR")

        fun disallowedFrame(command: String, roomUuid: UUID): String = when (command) {
            "BEGIN", "COMMIT", "ABORT" -> "$command\ntransaction:tx-1\n\n$NUL"
            "MESSAGE" ->
                "MESSAGE\ndestination:/sub/chat/room/$roomUuid\nmessage-id:m1\nsubscription:s1\n\n$FORGED_MARKER$NUL"
            "RECEIPT" -> "RECEIPT\nreceipt-id:r-1\n\n$NUL"
            "CONNECTED" -> "CONNECTED\nversion:1.2\n\n$NUL"
            else -> "$command\nmessage:fake\n\n$FORGED_MARKER$NUL"
        }
    }
}
