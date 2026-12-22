package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatSessionTracker
import com.dogGetDrunk.meetjyou.chat.connection.ChatStompInterceptor
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEvent
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventType
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRequest
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageResponse
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.companion.PartyRepository
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.hibernate.resource.jdbc.spi.StatementInspector
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.messaging.MessageChannel
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageBuilder
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.Collections
import java.util.UUID

/** Records every SQL statement Hibernate prepares, with the thread that ran it. */
class ChatPathSqlInspector : StatementInspector {
    override fun inspect(sql: String): String {
        statements.add(Thread.currentThread().threadId() to sql)
        return sql
    }

    companion object {
        private val statements = Collections.synchronizedList(mutableListOf<Pair<Long, String>>())

        fun reset() = statements.clear()

        /** Statements of the calling thread: the paths under test run on it, background jobs do not. */
        fun ofThisThread(): List<String> = synchronized(statements) {
            val threadId = Thread.currentThread().threadId()
            statements.filter { it.first == threadId }.map { it.second.trim().lowercase() }
        }
    }
}

private const val INSPECTOR_KEY = "spring.jpa.properties.hibernate.session_factory.statement_inspector"
private const val LOCK_CLAUSE = "for update"
private const val SESSION_ID = "query-count-session"

/**
 * Pins how many SQL statements one STOMP CONNECT and one chat SEND run. In the production load
 * baseline (task 20261207-loadtest-round-1) these two broke the 1s p95 first: each request goes to
 * the DB many times in a row, and under CPU steal every round trip adds latency. A reintroduced
 * lookup shows up here as a changed count. It also pins the rejections those queries now decide.
 */
@SpringBootTest(properties = ["$INSPECTOR_KEY=com.dogGetDrunk.meetjyou.chat.ChatPathSqlInspector"])
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatStompQueryCountIntegrationTest : BehaviorSpec() {

    @Autowired private lateinit var chatStompInterceptor: ChatStompInterceptor
    @Autowired private lateinit var chatService: ChatService
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var chatTestDataHelper: ChatTestDataHelper
    @Autowired private lateinit var chatSessionTracker: ChatSessionTracker
    @Autowired private lateinit var chatReadCursorStore: ChatReadCursorStore
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var partyRepository: PartyRepository
    @Autowired private lateinit var companionMemberRepository: CompanionMemberRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager
    @MockBean private lateinit var messagingTemplate: SimpMessagingTemplate

    private val channel = Mockito.mock(MessageChannel::class.java)
    private val connected = mutableListOf<Pair<UUID, UUID>>()

    init {
        extensions(SpringExtension())

        afterEach {
            connected.forEach { (room, user) -> chatSessionTracker.disconnectUser(room, user, SESSION_ID) }
            connected.clear()
            chatTestDataHelper.cleanup()
            Mockito.reset(messagingTemplate)
        }

        given("CONNECT") {
            `when`("AT-001-1 a member re-enters a room it entered before, with one new message") {
                then("runs 6 statements") {
                    val data = chatTestDataHelper.createTestData()
                    chatTestDataHelper.addMessage(data.roomUuid, data.userUuid)
                    connect(data.roomUuid, data.userUuid)
                    disconnect(data.roomUuid, data.userUuid)
                    chatTestDataHelper.addMessage(data.roomUuid, data.userUuid)

                    connect(data.roomUuid, data.userUuid) shouldHaveCount 6
                }
            }
            `when`("AT-001-2 a member enters a room with a message for the first time") {
                then("inserts the participant row in 8 statements") {
                    val data = chatTestDataHelper.createTestData()
                    chatTestDataHelper.addMessage(data.roomUuid, data.userUuid)

                    connect(data.roomUuid, data.userUuid) shouldHaveCount 8
                    chatTestDataHelper.hasParticipant(data.roomUuid, data.userUuid) shouldBe true
                }
            }
            `when`("AT-001-3 a joined member connects to a completed party's room") {
                then("is accepted, as no CONNECT step checks party completion") {
                    val data = chatTestDataHelper.createTestData()
                    completeParty(data.roomUuid)

                    connect(data.roomUuid, data.userUuid)
                    chatTestDataHelper.hasParticipant(data.roomUuid, data.userUuid) shouldBe true
                }
            }
        }

        // Membership is now decided by the access query (CONNECT) and the joined-members query (SEND),
        // so the rejections run against the real queries rather than mocks.
        given("a user who is not a joined member") {
            listOf(MemberStatus.LEFT, MemberStatus.BANNED).forEach { status ->
                `when`("AT-001 a $status member connects") {
                    then("is refused and no participant row is written") {
                        val data = chatTestDataHelper.createTestData()
                        val removed = chatTestDataHelper.addMember(data.roomUuid, "removed-member", status)

                        shouldThrow<ChatRoomAccessDeniedException> { connect(data.roomUuid, removed) }
                        chatTestDataHelper.hasParticipant(data.roomUuid, removed) shouldBe false
                    }
                }
                `when`("AT-002 a $status member sends") {
                    then("is refused and nothing is broadcast") {
                        val data = chatTestDataHelper.createTestData()
                        val removed = chatTestDataHelper.addMember(data.roomUuid, "removed-member", status)

                        shouldThrow<ChatRoomAccessDeniedException> {
                            send(SendFixture(data.roomUuid, removed, removed))
                        }
                        sentPayloads() shouldBe emptyList()
                    }
                }
            }
            `when`("AT-001 a user connects to a room that does not exist") {
                then("is refused with ChatRoomNotFoundException") {
                    val data = chatTestDataHelper.createTestData()

                    shouldThrow<ChatRoomNotFoundException> { connect(UUID.randomUUID(), data.userUuid) }
                }
            }
            `when`("AT-002 a member sends to a room that does not exist") {
                then("is refused with ChatRoomNotFoundException") {
                    val data = chatTestDataHelper.createTestData()

                    shouldThrow<ChatRoomNotFoundException> {
                        send(SendFixture(UUID.randomUUID(), data.userUuid, data.userUuid))
                    }
                }
            }
        }

        given("SEND from a member while another member is connected to the room") {
            `when`("AT-002-1 no member is offline") {
                then("runs 6 statements, 5 of them after the room lock") {
                    val room = sendFixture(offlineMembers = 0)

                    val statements = send(room)
                    statements shouldHaveCount 6
                    statements.afterRoomLock() shouldHaveCount 5
                }
            }
            `when`("AT-002-2 one member is offline") {
                then("adds only that member's 4 push statements (user, preference, dedup check, outbox insert)") {
                    val room = sendFixture(offlineMembers = 1)

                    send(room) shouldHaveCount 10
                }
            }
            `when`("AT-002-3 members' cursors differ") {
                then("counts unread for joined members behind the message, not the sender or former members") {
                    val room = sendFixture(offlineMembers = 1)
                    val readerAhead = chatTestDataHelper.addMember(room.roomUuid, "reader-ahead", MemberStatus.JOINED)
                    val left = chatTestDataHelper.addMember(room.roomUuid, "left-member", MemberStatus.LEFT)
                    val banned = chatTestDataHelper.addMember(room.roomUuid, "banned-member", MemberStatus.BANNED)
                    val earlier = chatTestDataHelper.addMessage(room.roomUuid, room.senderUuid)
                    listOf(readerAhead, left, banned).forEach { moveCursor(room.roomUuid, it, earlier) }

                    send(room)

                    // connected member, offline member (null cursors) and the reader behind the new message
                    sentMessage().unreadCount shouldBe 3L
                    readEvents() shouldBe setOf(
                        ReadEvent(room.senderUuid, null),
                        ReadEvent(room.connectedUuid, null),
                    )
                }
            }
        }
    }

    private data class SendFixture(val roomUuid: UUID, val senderUuid: UUID, val connectedUuid: UUID)

    private data class ReadEvent(val reader: UUID?, val previous: Long?)

    private fun sendFixture(offlineMembers: Int): SendFixture {
        val data = chatTestDataHelper.createTestData()
        val connectedUuid = chatTestDataHelper.addMember(data.roomUuid, "connected-member", MemberStatus.JOINED)
        chatSessionTracker.connectUser(data.roomUuid, connectedUuid, SESSION_ID)
        connected += data.roomUuid to connectedUuid
        repeat(offlineMembers) { index ->
            chatTestDataHelper.addMember(data.roomUuid, "offline-member-$index", MemberStatus.JOINED)
        }
        return SendFixture(data.roomUuid, data.userUuid, connectedUuid)
    }

    private fun connect(roomUuid: UUID, userUuid: UUID): List<String> {
        val message = StompHeaderAccessor.create(StompCommand.CONNECT).run {
            addNativeHeader("roomUuid", roomUuid.toString())
            addNativeHeader("Authorization", "Bearer ${jwtProvider.generateAccessToken(userUuid, Role.USER)}")
            sessionId = SESSION_ID
            setSessionAttributes(mutableMapOf())
            setLeaveMutable(true)
            MessageBuilder.createMessage(ByteArray(0), messageHeaders)
        }
        ChatPathSqlInspector.reset()
        chatStompInterceptor.preSend(message, channel)
        connected += roomUuid to userUuid
        return ChatPathSqlInspector.ofThisThread()
    }

    private fun disconnect(roomUuid: UUID, userUuid: UUID) {
        chatSessionTracker.disconnectUser(roomUuid, userUuid, SESSION_ID)
        connected -= roomUuid to userUuid
    }

    private fun send(fixture: SendFixture): List<String> {
        ChatPathSqlInspector.reset()
        val request = ChatMessageRequest(roomUuid = fixture.roomUuid, message = "hello")
        chatService.handleChatMessage(request, fixture.senderUuid)
        return ChatPathSqlInspector.ofThisThread()
    }

    private fun completeParty(roomUuid: UUID) {
        TransactionTemplate(transactionManager).executeWithoutResult {
            val party = chatRoomRepository.findByUuid(roomUuid)?.party ?: error("Room not found: $roomUuid")
            partyRepository.findById(party.id).orElseThrow().complete()
        }
    }

    private fun moveCursor(roomUuid: UUID, userUuid: UUID, messageId: Long) {
        TransactionTemplate(transactionManager).executeWithoutResult {
            val partyUuid = chatRoomRepository.findPartyUuidByRoomUuid(roomUuid) ?: error("Room not found: $roomUuid")
            val membership = companionMemberRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
                ?: error("Membership not found: $userUuid")
            chatReadCursorStore.advance(listOf(membership.id), messageId)
        }
    }

    private fun sentPayloads(): List<Any?> =
        Mockito.mockingDetails(messagingTemplate).invocations
            .filter { it.method.name == "convertAndSend" && it.arguments.size == 2 }
            .map { it.arguments[1] }

    private fun sentMessage(): ChatMessageResponse =
        sentPayloads().filterIsInstance<ChatMessageResponse>().single()

    private fun readEvents(): Set<ReadEvent> =
        sentPayloads().filterIsInstance<ChatRoomEvent>()
            .filter { it.type == ChatRoomEventType.CHAT_READ_UPDATED }
            .map { ReadEvent(it.readerUserUuid, it.previousLastReadMessageId) }
            .toSet()

    private fun List<String>.afterRoomLock(): List<String> =
        drop(indexOfFirst { it.contains("chat_room") && it.contains(LOCK_CLAUSE) } + 1)

    private infix fun List<String>.shouldHaveCount(expected: Int) {
        withClue("statements:\n${joinToString("\n")}") { size shouldBe expected }
    }
}
