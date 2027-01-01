package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRequest
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageResponse
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper.TestData
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Guards issue #436: a chat room and its post are numbered separately, so a room's number can be
 * another post's number. Every other chat test creates the two side by side with equal numbers,
 * which hides a lookup that mixes them up.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    SimpMessagingTemplate::class,
)
class ChatRoomPostIdMismatchIntegrationTest : BehaviorSpec() {

    @Autowired private lateinit var chatService: ChatService
    @Autowired private lateinit var chatTestDataHelper: ChatTestDataHelper
    @Autowired private lateinit var messagingTemplate: SimpMessagingTemplate

    init {
        extensions(SpringExtension())

        afterEach {
            chatTestDataHelper.cleanup()
            Mockito.reset(messagingTemplate)
        }

        given("채팅방 번호와 같은 번호의 모집글이 없는 방") {
            `when`("그 방의 멤버가 메시지를 보내면") {
                then("그 방에 저장된다") {
                    val data = chatTestDataHelper.createTestData()
                    chatTestDataHelper.moveRoomIdPastPosts(data.roomUuid)
                    chatTestDataHelper.postIds() shouldNotContain chatTestDataHelper.roomId(data.roomUuid)

                    send(data.roomUuid, data.userUuid)

                    savedRoomUuids() shouldBe listOf(data.roomUuid)
                }
            }
        }

        given("채팅방 번호가 다른 모집글의 번호와 겹치는 방") {
            `when`("자기 방의 멤버이기만 한 사람이 보내면") {
                then("그 방에 저장된다") {
                    val data = chatTestDataHelper.createTestData()
                    overlapWithNewRoom(data)

                    send(data.roomUuid, data.userUuid)

                    savedRoomUuids() shouldBe listOf(data.roomUuid)
                }
            }

            `when`("번호가 겹친 모집글의 멤버이기만 한 사람이 보내면") {
                then("거절되고 메시지와 푸시가 남지 않는다") {
                    val data = chatTestDataHelper.createTestData()
                    val other = overlapWithNewRoom(data)

                    val exception = shouldThrow<ChatRoomAccessDeniedException> {
                        send(data.roomUuid, other.userUuid)
                    }

                    exception.errorCode shouldBe ErrorCode.CHATROOM_ACCESS_DENIED
                    savedRoomUuids().shouldBeEmpty()
                    chatTestDataHelper.outboxRecipientUuids().shouldBeEmpty()
                }
            }

            `when`("양쪽 모두의 멤버가 보내면") {
                then("푸시, 안 읽은 수, 읽음 위치가 모두 그 방의 멤버를 따른다") {
                    val data = chatTestDataHelper.createTestData()
                    val roomMembers = listOf("room-1", "room-2").map { nickname ->
                        chatTestDataHelper.addMember(data.roomUuid, nickname, MemberStatus.JOINED)
                    }
                    val otherRoomUuid = chatTestDataHelper.addRoomFor(data.userUuid)
                    chatTestDataHelper.addMember(otherRoomUuid, "other-1", MemberStatus.JOINED)
                    overlap(data.roomUuid, otherRoomUuid)

                    send(data.roomUuid, data.userUuid)

                    chatTestDataHelper.outboxRecipientUuids() shouldBe roomMembers.toSet()
                    broadcastMessage().unreadCount shouldBe roomMembers.size.toLong()
                    val (_, messageId) = chatTestDataHelper.messageIdsByRoom().single()
                    chatTestDataHelper.readCursor(data.roomUuid, data.userUuid) shouldBe messageId
                    chatTestDataHelper.readCursor(otherRoomUuid, data.userUuid) shouldBe null
                }
            }
        }
    }

    private fun overlapWithNewRoom(data: TestData): TestData {
        val other = chatTestDataHelper.addRoomWithMember("other")
        overlap(data.roomUuid, other.roomUuid)
        return other
    }

    // The check keeps the tests from passing on equal numbers, where a mixed-up lookup works by luck.
    private fun overlap(roomUuid: UUID, otherRoomUuid: UUID) {
        chatTestDataHelper.overlapRoomIdWithPostOf(roomUuid, otherRoomUuid)
        chatTestDataHelper.roomId(roomUuid) shouldBe chatTestDataHelper.postId(otherRoomUuid)
    }

    private fun send(roomUuid: UUID, senderUuid: UUID) {
        chatService.handleChatMessage(ChatMessageRequest(roomUuid = roomUuid, message = "hello"), senderUuid)
    }

    private fun savedRoomUuids(): List<UUID> = chatTestDataHelper.messageIdsByRoom().map { (roomUuid, _) -> roomUuid }

    private fun broadcastMessage(): ChatMessageResponse =
        Mockito.mockingDetails(messagingTemplate).invocations
            .flatMap { it.arguments.toList() }
            .filterIsInstance<ChatMessageResponse>()
            .single()
}
