package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompErrorHandler
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.chat.support.ConnectedWriteHold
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
import org.mockito.Mockito
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.mock.mockito.SpyBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.messaging.Message
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.simp.SimpMessageType
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageBuilder
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.client.standard.StandardWebSocketClient
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@Import(ChatUpgradeFrameGuardAcceptanceTest.WriteHoldConfig::class)
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatUpgradeFrameGuardAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var chatTestDataHelper: ChatTestDataHelper

    @Autowired
    private lateinit var chatStompErrorHandler: ChatStompErrorHandler

    @Autowired
    private lateinit var messagingTemplate: SimpMessagingTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var connectedWrite: ConnectedWriteHold

    @SpyBean
    private lateinit var jwtProvider: JwtProvider

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val clients = mutableListOf<WireClient>()
    private val errorHandlerLogger = LoggerFactory.getLogger(ChatStompErrorHandler::class.java) as Logger

    @TestConfiguration
    class WriteHoldConfig {
        @Bean
        fun connectedWriteHold() = ConnectedWriteHold()
    }

    private class WireClient(
        val session: WebSocketSession,
        private val frames: LinkedBlockingQueue<String>,
        val receivedFrames: CopyOnWriteArrayList<String>,
        val closeStatus: CompletableFuture<CloseStatus>,
    ) {
        fun send(frame: String) = session.sendMessage(TextMessage(frame))

        fun clearFrames() {
            frames.clear()
            receivedFrames.clear()
        }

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
                val receivedFrames = CopyOnWriteArrayList<String>()
                val closeStatus = CompletableFuture<CloseStatus>()
                val handler = object : TextWebSocketHandler() {
                    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
                        receivedFrames.add(message.payload)
                        frames.add(message.payload)
                    }

                    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
                        closeStatus.complete(status)
                    }
                }
                val session = StandardWebSocketClient()
                    .execute(handler, "ws://localhost:$port/ws-chat")
                    .get(OPEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                return WireClient(session, frames, receivedFrames, closeStatus).also { clients.add(it) }
            }
        }
    }

    init {
        extensions(SpringExtension())

        afterEach {
            connectedWrite.disarm()
            Mockito.reset(jwtProvider)
            clients.forEach { it.close() }
            clients.clear()
            chatTestDataHelper.cleanup()
        }

        registerAc4Tests()
        registerAc5Tests()
        registerAc6Tests()
        registerAc7Tests()
        registerAc8Tests()
        registerAc10Tests()
        registerAc11EndToEndTests()
        registerAc11HandlerBoundaryTests()
        registerAc12Tests()
    }

    private fun registerAc4Tests() {
        given("AC4 duplicate login on an already connected session") {
            LOGIN_PAIRS.forEach { (first, second) ->
                listOf(false, true).forEach { sameRoom ->
                    val roomLabel = if (sameRoom) "same room" else "different room"
                    `when`("$second follows $first for the $roomLabel") {
                        then("ERROR(INVALID_INPUT_VALUE, value=roomUuid) closes it without binding another room") {
                            verifyDuplicateLoginRejected(first, second, sameRoom)
                        }
                    }
                }
            }
        }
    }

    private fun registerAc5Tests() {
        given("AC5 second login arrives while CONNECTED is still being written") {
            LOGIN_PAIRS.forEach { (first, second) ->
                `when`("$second overlaps CONNECTED for $first") {
                    then("ERROR(INVALID_INPUT_VALUE, value=roomUuid) closes the connection") {
                        verifyDuplicateLoginDuringWrite(first, second)
                    }
                }
            }
        }
    }

    private fun registerAc6Tests() {
        given("AC6 unauthenticated commands requiring login") {
            UNAUTH_COMMANDS.forEach { command ->
                `when`("an unauthenticated client sends $command") {
                    then("ERROR(UNAUTHENTICATED) closes the connection and persists no message") {
                        verifyUnauthenticatedCommandRejected(command)
                    }
                }
            }
        }
    }

    private fun registerAc7Tests() {
        given("AC7 non-allowlisted STOMP commands") {
            DISALLOWED_COMMANDS.forEach { command ->
                listOf(false, true).forEach { authenticated ->
                    val state = if (authenticated) "authenticated" else "unauthenticated"
                    `when`("$state client sends $command") {
                        then("ERROR(CHAT_COMMAND_NOT_ALLOWED) closes it and delivers nothing to subscribers") {
                            verifyDisallowedCommandRejected(command, authenticated)
                        }
                    }
                }
            }
        }
    }

    private fun registerAc8Tests() {
        given("AC8 DISCONNECT before authentication") {
            `when`("unauthenticated client sends DISCONNECT without receipt") {
                then("Session closed empty-body ERROR closes it without handler logs") {
                    verifyPreLoginDisconnectWithoutReceipt()
                }
            }
            `when`("unauthenticated client sends DISCONNECT with receipt") {
                then("RECEIPT with matching receipt-id arrives, no ERROR is sent, and no handler log is emitted") {
                    verifyPreLoginDisconnectWithReceipt()
                }
            }
            `when`("unauthenticated socket closes and server generates DISCONNECT") {
                then("ChatStompErrorHandler logs nothing at INFO or above") {
                    verifyServerGeneratedPreLoginDisconnect()
                }
            }
        }
    }

    private fun registerAc10Tests() {
        given("AC10 follow-up frame sent right after a refused login") {
            listOf(true, false).forEach { sameSocketMessage ->
                val delivery = if (sameSocketMessage) "same socket message" else "next socket message"
                `when`("a valid CONNECT follows a refused first CONNECT in the $delivery") {
                    then("only the first UNAUTHENTICATED ERROR arrives and no room is entered") {
                        verifyFollowUpAfterRefusedFirstLogin(sameSocketMessage, isConnectFollowUp = true)
                    }
                }
                `when`("a SEND follows a refused first CONNECT in the $delivery") {
                    then("only the first UNAUTHENTICATED ERROR arrives and no message is saved") {
                        verifyFollowUpAfterRefusedFirstLogin(sameSocketMessage, isConnectFollowUp = false)
                    }
                }
                `when`("another CONNECT follows a refused second CONNECT in the $delivery") {
                    then("only the first INVALID_INPUT_VALUE ERROR arrives and no other room is entered") {
                        verifyFollowUpAfterRefusedSecondLogin(sameSocketMessage, isConnectFollowUp = true)
                    }
                }
                `when`("a SEND follows a refused second CONNECT in the $delivery") {
                    then("only the first INVALID_INPUT_VALUE ERROR arrives and no message is saved") {
                        verifyFollowUpAfterRefusedSecondLogin(sameSocketMessage, isConnectFollowUp = false)
                    }
                }
            }
        }
    }

    private fun registerAc11EndToEndTests() {
        given("AC11 unparseable commands and unexpected login errors") {
            listOf(false, true).forEach { authenticated ->
                val state = if (authenticated) "authenticated" else "unauthenticated"
                `when`("$state client sends an unparseable command") {
                    then("ERROR(INTERNAL_SERVER_ERROR) closes the connection and logs ERROR") {
                        verifyUnknownCommandError(authenticated)
                    }
                }
            }
            `when`("CONNECT throws an unexpected IllegalStateException after Spring binds the session") {
                then("ERROR(INTERNAL_SERVER_ERROR) closes the connection and logs ERROR") {
                    verifyUnexpectedLoginException()
                }
            }
        }
    }

    private fun registerAc11HandlerBoundaryTests() {
        registerAc11InternalErrorBoundaryTests()
        registerAc11PreLoginBoundaryTests()
    }

    private fun registerAc11InternalErrorBoundaryTests() {
        given("AC11 direct ChatStompErrorHandler internal error boundaries") {
            `when`("a non-IllegalStateException arrives without simpSessionId") {
                then("it returns ERROR(INTERNAL_SERVER_ERROR) and logs ERROR") {
                    val message = buildCommandMessage(StompCommand.CONNECT, sessionId = null)
                    assertHandlerInternalError(message, RuntimeException(BOOM_MESSAGE))
                }
            }
            `when`("an IllegalStateException arrives with Spring simpSessionId set") {
                then("it returns ERROR(INTERNAL_SERVER_ERROR) and logs ERROR") {
                    val message = buildCommandMessage(StompCommand.CONNECT, sessionId = REAL_SESSION_ID)
                    assertHandlerInternalError(message, IllegalStateException(BOOM_MESSAGE))
                }
            }
            `when`("an IllegalStateException arrives with null clientMessage") {
                then("it returns ERROR(INTERNAL_SERVER_ERROR) and logs ERROR") {
                    assertHandlerInternalError(null, IllegalStateException(BOOM_MESSAGE))
                }
            }
            `when`("an IllegalStateException arrives for a non-heartbeat null-command message") {
                then("it returns ERROR(INTERNAL_SERVER_ERROR) and logs ERROR") {
                    verifyHandlerNonHeartbeatNullCommand()
                }
            }
        }
    }

    private fun registerAc11PreLoginBoundaryTests() {
        given("AC11 direct ChatStompErrorHandler pre-interceptor classification boundaries") {
            `when`("an IllegalStateException arrives with only a client-supplied native simpSessionId header") {
                then("it is still treated as refused before the interceptor and returns UNAUTHENTICATED") {
                    verifyNativeSessionIdCannotBypassPreCheck()
                }
            }
            `when`("an IllegalStateException arrives for a pre-login HEARTBEAT") {
                then("it returns null without logging at INFO or above") {
                    verifyHandlerHeartbeat()
                }
            }
            `when`("an IllegalStateException arrives for a pre-login DISCONNECT with receipt") {
                then("it returns RECEIPT with matching receipt-id without logging at INFO or above") {
                    verifyHandlerDisconnectWithReceipt()
                }
            }
            `when`("an IllegalStateException arrives for a pre-login DISCONNECT without receipt") {
                then("it returns Session closed empty-body ERROR without logging at INFO or above") {
                    verifyHandlerDisconnectWithoutReceipt()
                }
            }
        }
    }

    private fun registerAc12Tests() {
        given("AC12 full member chat lifecycle") {
            `when`("member connects, subscribes, sends, unsubscribes, and disconnects") {
                then("message is persisted, delivered, unsubscribe passes, and disconnect emits no rejection ERROR") {
                    verifyFullChatLifecycle()
                }
            }
        }
    }

    private fun verifyDuplicateLoginRejected(first: String, second: String, sameRoom: Boolean) {
        withErrorHandlerLogs { appender ->
            val data = chatTestDataHelper.createTestData()
            val otherRoomUuid = chatTestDataHelper.addRoomFor(data.userUuid)
            val targetRoomUuid = if (sameRoom) data.roomUuid else otherRoomUuid
            val client = connected(data.roomUuid, data.userUuid, first)

            client.send(connectFrame(second, targetRoomUuid, tokenOf(data.userUuid)))

            assertErrorResponse(client, ErrorCode.INVALID_INPUT_VALUE, listOf(ROOM_UUID_HEADER))
            if (!sameRoom) chatTestDataHelper.hasParticipant(otherRoomUuid, data.userUuid) shouldBe false
            appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
            appender.list.any { it.level == Level.INFO } shouldBe true
        }
    }

    private fun verifyDuplicateLoginDuringWrite(first: String, second: String) {
        val data = chatTestDataHelper.createTestData()
        val client = WireClient.open(port, clients)
        connectedWrite.arm()
        client.send(connectFrame(first, data.roomUuid, tokenOf(data.userUuid)))
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()

        client.send(connectFrame(second, data.roomUuid, tokenOf(data.userUuid)))

        assertErrorResponse(client, ErrorCode.INVALID_INPUT_VALUE, listOf(ROOM_UUID_HEADER))
        connectedWrite.overlapped shouldBe true
    }

    private fun verifyUnauthenticatedCommandRejected(command: String) {
        withErrorHandlerLogs { appender ->
            val data = chatTestDataHelper.createTestData()
            val client = WireClient.open(port, clients)
            client.send(unauthFrame(command, data.roomUuid))

            assertErrorResponse(client, ErrorCode.UNAUTHENTICATED, expectedValues = null)
            chatTestDataHelper.messageUuids().shouldBeEmpty()
            appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
            appender.list.any { it.level == Level.INFO } shouldBe true
        }
    }

    private fun verifyDisallowedCommandRejected(command: String, authenticated: Boolean) {
        val data = chatTestDataHelper.createTestData()
        val victimUuid = chatTestDataHelper.addMember(data.roomUuid, "vicAc7", MemberStatus.JOINED)
        val victim = connected(data.roomUuid, victimUuid)
        victim.send("SUBSCRIBE\nid:vic\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
        awaitRoomReady(victim, data.roomUuid)

        val actor = if (authenticated) connected(data.roomUuid, data.userUuid) else WireClient.open(port, clients)
        actor.send(disallowedFrame(command, data.roomUuid))

        assertErrorResponse(actor, ErrorCode.CHAT_COMMAND_NOT_ALLOWED, expectedValues = null)
        victim.awaitMatching(SILENCE_MILLIS) { it.contains(FORGED_MARKER) }.shouldBeNull()
    }

    private fun verifyPreLoginDisconnectWithoutReceipt() {
        withErrorHandlerLogs { appender ->
            val client = WireClient.open(port, clients)
            client.send("DISCONNECT\n\n$NUL")
            client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
            client.receivedFrames.filter { isRejectionError(it) }.shouldBeEmpty()
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyPreLoginDisconnectWithReceipt() {
        withErrorHandlerLogs { appender ->
            val client = WireClient.open(port, clients)
            client.send("DISCONNECT\nreceipt:$RECEIPT_ID\n\n$NUL")

            val receipt = client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("RECEIPT\n") }.shouldNotBeNull()
            receipt shouldContain "\nreceipt-id:$RECEIPT_ID\n"
            Thread.sleep(SILENCE_MILLIS)
            client.receivedFrames.filter { it.startsWith("ERROR\n") }.shouldBeEmpty()
            client.closeStatus.isDone shouldBe false
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
            client.close()
            client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
        }
    }

    private fun verifyServerGeneratedPreLoginDisconnect() {
        withErrorHandlerLogs { appender ->
            val client = WireClient.open(port, clients)
            client.close()
            client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
            Thread.sleep(SILENCE_MILLIS)
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyFollowUpAfterRefusedFirstLogin(sameSocketMessage: Boolean, isConnectFollowUp: Boolean) {
        val data = chatTestDataHelper.createTestData()
        val otherRoomUuid = chatTestDataHelper.addRoomFor(data.userUuid)
        val firstFrame = connectFrame(CONNECT_COMMAND, data.roomUuid, token = null)
        val followUp = followUpFrame(isConnectFollowUp, otherRoomUuid, data.roomUuid, tokenOf(data.userUuid))
        val client = WireClient.open(port, clients)

        sendFirstAndFollowUp(client, firstFrame, followUp, sameSocketMessage)

        assertSingleErrorAndClose(client, ErrorCode.UNAUTHENTICATED, expectedValues = null)
        chatTestDataHelper.hasParticipant(otherRoomUuid, data.userUuid) shouldBe false
        chatTestDataHelper.messageUuids().shouldBeEmpty()
    }

    private fun verifyFollowUpAfterRefusedSecondLogin(sameSocketMessage: Boolean, isConnectFollowUp: Boolean) {
        val data = chatTestDataHelper.createTestData()
        val roomB = chatTestDataHelper.addRoomFor(data.userUuid)
        val roomC = chatTestDataHelper.addRoomFor(data.userUuid)
        val token = tokenOf(data.userUuid)
        val client = connected(data.roomUuid, data.userUuid)
        client.clearFrames()

        val secondConnect = connectFrame(CONNECT_COMMAND, roomB, token)
        val followUp = followUpFrame(isConnectFollowUp, roomC, data.roomUuid, token)
        sendFirstAndFollowUp(client, secondConnect, followUp, sameSocketMessage)

        assertSingleErrorAndClose(client, ErrorCode.INVALID_INPUT_VALUE, listOf(ROOM_UUID_HEADER))
        chatTestDataHelper.hasParticipant(roomB, data.userUuid) shouldBe false
        chatTestDataHelper.hasParticipant(roomC, data.userUuid) shouldBe false
        chatTestDataHelper.messageUuids().shouldBeEmpty()
    }

    private fun verifyUnknownCommandError(authenticated: Boolean) {
        withErrorHandlerLogs { appender ->
            val data = chatTestDataHelper.createTestData()
            val client = if (authenticated) {
                connected(data.roomUuid, data.userUuid)
            } else {
                WireClient.open(port, clients)
            }
            client.send("$UNKNOWN_COMMAND\n\n$NUL")

            assertErrorResponse(client, ErrorCode.INTERNAL_SERVER_ERROR, emptyList())
            appender.list.any { it.level == Level.ERROR } shouldBe true
        }
    }

    private fun verifyUnexpectedLoginException() {
        withErrorHandlerLogs { appender ->
            val data = chatTestDataHelper.createTestData()
            Mockito.doThrow(IllegalStateException(BOOM_MESSAGE))
                .`when`(jwtProvider)
                .validateAccessTokenOrThrow(BOOM_TOKEN)
            val client = WireClient.open(port, clients)
            client.send(connectFrame(CONNECT_COMMAND, data.roomUuid, BOOM_TOKEN))

            assertErrorResponse(client, ErrorCode.INTERNAL_SERVER_ERROR, emptyList())
            appender.list.any { it.level == Level.ERROR } shouldBe true
        }
    }

    private fun verifyHandlerNonHeartbeatNullCommand() {
        val accessor = SimpMessageHeaderAccessor.create(SimpMessageType.OTHER)
        val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)
        assertHandlerInternalError(message, IllegalStateException(BOOM_MESSAGE))
    }

    private fun verifyNativeSessionIdCannotBypassPreCheck() {
        withErrorHandlerLogs { appender ->
            val accessor = StompHeaderAccessor.create(StompCommand.SEND)
            accessor.destination = SEND_DESTINATION
            accessor.setNativeHeader(SimpMessageHeaderAccessor.SESSION_ID_HEADER, FORGED_SESSION_ID)
            val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)

            val result = chatStompErrorHandler
                .handleClientMessageProcessingError(message, IllegalStateException(BOOM_MESSAGE))
                .shouldNotBeNull()

            assertMessageErrorCode(result, ErrorCode.UNAUTHENTICATED, expectedValues = null)
            appender.list.filter { it.level == Level.ERROR }.shouldBeEmpty()
            appender.list.any { it.level == Level.INFO } shouldBe true
        }
    }

    private fun verifyHandlerHeartbeat() {
        withErrorHandlerLogs { appender ->
            val accessor = SimpMessageHeaderAccessor.create(SimpMessageType.HEARTBEAT)
            val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)

            val result = chatStompErrorHandler
                .handleClientMessageProcessingError(message, IllegalStateException(BOOM_MESSAGE))

            result.shouldBeNull()
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyHandlerDisconnectWithReceipt() {
        withErrorHandlerLogs { appender ->
            val accessor = StompHeaderAccessor.create(StompCommand.DISCONNECT)
            accessor.receipt = RECEIPT_ID
            val message = MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)

            val result = chatStompErrorHandler
                .handleClientMessageProcessingError(message, IllegalStateException(BOOM_MESSAGE))
                .shouldNotBeNull()
            val resultAccessor = StompHeaderAccessor.wrap(result)
            resultAccessor.command shouldBe StompCommand.RECEIPT
            resultAccessor.receiptId shouldBe RECEIPT_ID
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyHandlerDisconnectWithoutReceipt() {
        withErrorHandlerLogs { appender ->
            val message = buildCommandMessage(StompCommand.DISCONNECT, sessionId = null)

            val result = chatStompErrorHandler
                .handleClientMessageProcessingError(message, IllegalStateException(BOOM_MESSAGE))
                .shouldNotBeNull()
            val resultAccessor = StompHeaderAccessor.wrap(result)
            resultAccessor.command shouldBe StompCommand.ERROR
            resultAccessor.message shouldBe SESSION_CLOSED_MESSAGE
            result.payload.isEmpty() shouldBe true
            appender.list.filter { it.level.isGreaterOrEqual(Level.INFO) }.shouldBeEmpty()
        }
    }

    private fun verifyFullChatLifecycle() {
        val data = chatTestDataHelper.createTestData()
        val peerUuid = chatTestDataHelper.addMember(data.roomUuid, "peerAc12", MemberStatus.JOINED)
        val sender = connected(data.roomUuid, data.userUuid)
        val receiver = connected(data.roomUuid, peerUuid)

        sender.send("SUBSCRIBE\nid:room\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
        sender.send("SUBSCRIBE\nid:ev\ndestination:/sub/chat/room/${data.roomUuid}/events\n\n$NUL")
        sender.send("SUBSCRIBE\nid:err\ndestination:$ERROR_QUEUE\n\n$NUL")
        receiver.send("SUBSCRIBE\nid:recv\ndestination:/sub/chat/room/${data.roomUuid}\n\n$NUL")
        awaitRoomReady(receiver, data.roomUuid)

        sender.send(sendMessageFrame(data.roomUuid, LIFECYCLE_MESSAGE))
        receiver.awaitMatching(TIMEOUT_MILLIS) { it.contains(LIFECYCLE_MESSAGE) }.shouldNotBeNull()
        chatTestDataHelper.messageUuids().shouldHaveSize(1)

        sender.send("UNSUBSCRIBE\nid:room\n\n$NUL")
        sender.send("UNSUBSCRIBE\nid:ev\n\n$NUL")
        sender.send("UNSUBSCRIBE\nid:err\n\n$NUL")
        sender.send("DISCONNECT\n\n$NUL")
        sender.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
        sender.receivedFrames.filter { isRejectionError(it) }.shouldBeEmpty()
    }

    private fun assertHandlerInternalError(message: Message<ByteArray>?, ex: Throwable) {
        withErrorHandlerLogs { appender ->
            val result = chatStompErrorHandler.handleClientMessageProcessingError(message, ex).shouldNotBeNull()
            assertMessageErrorCode(result, ErrorCode.INTERNAL_SERVER_ERROR, emptyList())
            appender.list.any { it.level == Level.ERROR } shouldBe true
        }
    }

    private fun assertMessageErrorCode(
        message: Message<ByteArray>,
        errorCode: ErrorCode,
        expectedValues: List<String?>?,
    ) {
        val accessor = StompHeaderAccessor.wrap(message)
        accessor.command shouldBe StompCommand.ERROR
        accessor.message shouldBe errorCode.name
        val parsed = objectMapper.readValue(message.payload, Map::class.java)
        assertParsedErrorBody(parsed, errorCode, expectedValues)
    }

    private fun assertSingleErrorAndClose(
        client: WireClient,
        errorCode: ErrorCode,
        expectedValues: List<String?>?,
    ) {
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("ERROR\n") }.shouldNotBeNull()
        client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
        Thread.sleep(SILENCE_MILLIS)

        val recorded = client.receivedFrames.toList()
        val errors = recorded.filter { it.startsWith("ERROR\n") }
        errors.shouldHaveSize(1)
        recorded.filter { it.startsWith("CONNECTED\n") }.shouldBeEmpty()
        assertErrorFrameContent(errors.single(), errorCode, expectedValues)
    }

    private fun assertErrorResponse(
        client: WireClient,
        errorCode: ErrorCode,
        expectedValues: List<String?>?,
    ) {
        val error = client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("ERROR\n") }.shouldNotBeNull()
        assertErrorFrameContent(error, errorCode, expectedValues)
        client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
    }

    private fun assertErrorFrameContent(frame: String, errorCode: ErrorCode, expectedValues: List<String?>?) {
        frame shouldContain "\nmessage:${errorCode.name}\n"
        val json = frame.substringAfter("\n\n").trimEnd(NUL_CHAR)
        val parsed = objectMapper.readValue(json, Map::class.java)
        assertParsedErrorBody(parsed, errorCode, expectedValues)
    }

    private fun assertParsedErrorBody(parsed: Map<*, *>, errorCode: ErrorCode, expectedValues: List<String?>?) {
        parsed["status"] shouldBe errorCode.status.value()
        parsed["errorCode"] shouldBe errorCode.name
        parsed["message"] shouldBe errorCode.message
        if (expectedValues != null) parsed["values"] shouldBe expectedValues
    }

    private fun connected(roomUuid: UUID, userUuid: UUID, command: String = CONNECT_COMMAND): WireClient {
        val client = WireClient.open(port, clients)
        client.send(connectFrame(command, roomUuid, tokenOf(userUuid)))
        client.awaitMatching(TIMEOUT_MILLIS) { it.startsWith("CONNECTED\n") }.shouldNotBeNull()
        chatTestDataHelper.awaitParticipant(roomUuid, userUuid)
        return client
    }

    private fun sendFirstAndFollowUp(client: WireClient, first: String, followUp: String, sameMessage: Boolean) {
        if (sameMessage) {
            client.send("$first$followUp")
        } else {
            client.send(first)
            runCatching { client.send(followUp) }
        }
    }

    private fun awaitRoomReady(client: WireClient, roomUuid: UUID) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            messagingTemplate.convertAndSend("/sub/chat/room/$roomUuid", mapOf("marker" to CONTROL_MARKER))
            if (client.awaitMatching(CONTROL_RETRY_MILLIS) { it.contains(CONTROL_MARKER) } != null) return
        }
        error("room subscription never became routable")
    }

    private fun withErrorHandlerLogs(block: (ListAppender<ILoggingEvent>) -> Unit) {
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        errorHandlerLogger.addAppender(appender)
        try {
            block(appender)
        } finally {
            errorHandlerLogger.detachAppender(appender)
            appender.stop()
        }
    }

    private fun buildCommandMessage(command: StompCommand, sessionId: String?): Message<ByteArray> {
        val accessor = StompHeaderAccessor.create(command)
        if (sessionId != null) accessor.sessionId = sessionId
        return MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)
    }

    private fun connectFrame(command: String, roomUuid: UUID, token: String?): String {
        val auth = token?.let { "Authorization:Bearer $it\n" } ?: ""
        return "$command\naccept-version:1.2\nhost:localhost\n$ROOM_UUID_HEADER:$roomUuid\n$auth\n$NUL"
    }

    private fun followUpFrame(
        isConnect: Boolean,
        connectRoomUuid: UUID,
        sendRoomUuid: UUID,
        token: String,
    ): String =
        if (isConnect) {
            connectFrame(CONNECT_COMMAND, connectRoomUuid, token)
        } else {
            sendMessageFrame(sendRoomUuid, FOLLOW_UP_MESSAGE)
        }

    private fun sendMessageFrame(roomUuid: UUID, message: String): String {
        val body = """{"$ROOM_UUID_HEADER":"$roomUuid","message":"$message"}"""
        return "SEND\ndestination:$SEND_DESTINATION\ncontent-type:application/json\n\n$body$NUL"
    }

    private fun isRejectionError(frame: String): Boolean {
        if (!frame.startsWith("ERROR\n")) return false
        val messageHeader = frame.substringBefore("\n\n")
            .lineSequence()
            .firstOrNull { it.startsWith("message:") }
            ?.removePrefix("message:")
        val body = frame.substringAfter("\n\n", "").trimEnd(NUL_CHAR)
        return messageHeader != SESSION_CLOSED_MESSAGE || body.isNotEmpty()
    }

    private fun tokenOf(userUuid: UUID): String = jwtProvider.generateAccessToken(userUuid, Role.USER)

    private companion object {
        const val NUL_CHAR = '\u0000'
        const val NUL = "\u0000"
        const val CONNECT_COMMAND = "CONNECT"
        const val STOMP_COMMAND = "STOMP"
        const val ROOM_UUID_HEADER = "roomUuid"
        const val SEND_DESTINATION = "/pub/chat/message"
        const val ERROR_QUEUE = "/user/queue/errors"
        const val RECEIPT_ID = "rcpt-ac8"
        const val SESSION_CLOSED_MESSAGE = "Session closed."
        const val UNKNOWN_COMMAND = "NOT_A_STOMP_COMMAND"
        const val FORGED_MARKER = "forged-ac7"
        const val CONTROL_MARKER = "control-ready"
        const val LIFECYCLE_MESSAGE = "lifecycle-ac12"
        const val FOLLOW_UP_MESSAGE = "follow-up-ac10"
        const val BOOM_MESSAGE = "unexpected-login-failure"
        const val BOOM_TOKEN = "boom-token-ac11"
        const val REAL_SESSION_ID = "real-session-id"
        const val FORGED_SESSION_ID = "forged-session-id"
        const val OPEN_TIMEOUT_SECONDS = 5L
        const val TIMEOUT_MILLIS = 5000L
        const val CONTROL_RETRY_MILLIS = 300L
        const val SILENCE_MILLIS = 500L

        val LOGIN_PAIRS = listOf(
            CONNECT_COMMAND to CONNECT_COMMAND,
            CONNECT_COMMAND to STOMP_COMMAND,
            STOMP_COMMAND to CONNECT_COMMAND,
            STOMP_COMMAND to STOMP_COMMAND,
        )
        val UNAUTH_COMMANDS = listOf("SUBSCRIBE", "UNSUBSCRIBE", "SEND", "ACK", "NACK")
        val DISALLOWED_COMMANDS = listOf("BEGIN", "COMMIT", "ABORT", "MESSAGE", "RECEIPT", "CONNECTED", "ERROR")

        fun unauthFrame(command: String, roomUuid: UUID): String = when (command) {
            "SUBSCRIBE" -> "SUBSCRIBE\nid:s1\ndestination:/sub/chat/room/$roomUuid\n\n$NUL"
            "UNSUBSCRIBE" -> "UNSUBSCRIBE\nid:u1\n\n$NUL"
            "SEND" -> {
                val body = """{"$ROOM_UUID_HEADER":"$roomUuid","message":"unauth-ac6"}"""
                "SEND\ndestination:$SEND_DESTINATION\ncontent-type:application/json\n\n$body$NUL"
            }
            "ACK" -> "ACK\nid:a1\n\n$NUL"
            else -> "NACK\nid:n1\n\n$NUL"
        }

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
