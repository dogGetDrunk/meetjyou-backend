package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatSessionTracker
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.chat.support.RawStompClient
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.mockito.Mockito
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.reset
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.mock.mockito.SpyBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.test.context.ActiveProfiles
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * The room entry (presence, participant row, read cursor) runs on CONNECT itself. Before, a
 * SessionConnectEvent listener ran it after the connection was accepted: Spring swallowed its
 * failure, leaving an open but untracked connection, and CONNECTED did not mean the entry was done.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@Import(ChatConnectEntryIntegrationTest.SlowTrackerConfig::class)
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatConnectEntryIntegrationTest : BehaviorSpec() {

    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var chatTestDataHelper: ChatTestDataHelper
    @Autowired private lateinit var chatSessionTracker: ChatSessionTracker
    @SpyBean private lateinit var chatReadService: ChatReadService

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val clients = mutableListOf<RawStompClient>()

    /** Delays presence registration on demand, so a test can tell whether CONNECTED waited for it. */
    class SlowChatSessionTracker : ChatSessionTracker() {
        val delayMillis = AtomicLong(0)

        override fun connectUser(roomUuid: UUID, userUuid: UUID, sessionId: String) {
            Thread.sleep(delayMillis.get())
            super.connectUser(roomUuid, userUuid, sessionId)
        }
    }

    @TestConfiguration
    class SlowTrackerConfig {
        @Bean
        @Primary
        fun slowChatSessionTracker() = SlowChatSessionTracker()
    }

    init {
        extensions(SpringExtension())

        afterEach {
            clients.forEach { it.close() }
            clients.clear()
            reset(chatReadService)
            (chatSessionTracker as SlowChatSessionTracker).delayMillis.set(0)
            chatTestDataHelper.cleanup()
        }

        given("멤버가 메시지가 있는 방에 연결할 때") {
            `when`("AT-001-2 참여 기록 뒤 읽음 처리가 실패하면") {
                then("CONNECTED 없이 ERROR(errorCode)를 받고 연결이 닫히며 접속 목록에 남지 않는다") {
                    val data = chatTestDataHelper.createTestData()
                    doThrow(ChatRoomAccessDeniedException(data.roomUuid.toString()))
                        .`when`(chatReadService).markLatestMessageAsReadOnEntry(anyValue())
                    val client = open()

                    client.connect(data.roomUuid, tokenOf(data.userUuid))

                    // The first frame of any kind: a CONNECTED ahead of the ERROR is the old behavior.
                    val firstFrame = client.awaitContaining("").shouldNotBeNull()
                    firstFrame shouldStartWith "ERROR\n"
                    firstFrame shouldContain "\nmessage:${ErrorCode.CHATROOM_ACCESS_DENIED.name}\n"
                    client.closeStatus.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).shouldNotBeNull()
                    chatSessionTracker.isUserConnected(data.roomUuid, data.userUuid) shouldBe false
                    // Each entry step commits by itself: the participant insert stands, as designed.
                    chatTestDataHelper.hasParticipant(data.roomUuid, data.userUuid) shouldBe true
                }
            }

            `when`("AT-002-1 접속 등록이 늦어져도") {
                then("CONNECTED를 받은 즉시 참여 기록, 최신 메시지까지 읽음, 접속 등록이 끝나 있다") {
                    val data = chatTestDataHelper.createTestData()
                    val senderUuid = chatTestDataHelper.addMember(data.roomUuid, "sender", MemberStatus.JOINED)
                    chatTestDataHelper.addMessage(data.roomUuid, senderUuid)
                    val latestMessageId = chatTestDataHelper.addMessage(data.roomUuid, senderUuid)
                    (chatSessionTracker as SlowChatSessionTracker).delayMillis.set(ENTRY_DELAY_MILLIS)
                    val client = open()

                    client.connect(data.roomUuid, tokenOf(data.userUuid))
                    client.awaitFrame("CONNECTED").shouldNotBeNull()

                    chatSessionTracker.isUserConnected(data.roomUuid, data.userUuid) shouldBe true
                    chatTestDataHelper.hasParticipant(data.roomUuid, data.userUuid) shouldBe true
                    chatTestDataHelper.readCursor(data.roomUuid, data.userUuid) shouldBe latestMessageId
                }
            }
        }
    }

    private fun open(): RawStompClient {
        val client = RawStompClient.open(port)
        clients.add(client)
        return client
    }

    private fun tokenOf(userUuid: UUID) = jwtProvider.generateAccessToken(userUuid, Role.USER)

    // Mockito's any() returns null, which Kotlin rejects for a non-null parameter at the call site;
    // a generic return carries no such check, and the spy never runs the real method while stubbing.
    @Suppress("UNCHECKED_CAST")
    private fun <T> anyValue(): T {
        Mockito.any<T>()
        return null as T
    }

    companion object {
        private const val TIMEOUT_MILLIS = 5000L
        private const val ENTRY_DELAY_MILLIS = 300L
    }
}
