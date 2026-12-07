package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.connection.ChatSessionTracker
import com.dogGetDrunk.meetjyou.chat.event.ChatMessageBroadcastEvent
import com.dogGetDrunk.meetjyou.chat.message.ChatMessage
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRequest
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.user.UserWithdrawnException
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import java.time.Instant

class ChatServiceTest : BehaviorSpec() {

    private val chatMessageRepository = mockk<ChatMessageRepository>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val chatSessionTracker = mockk<ChatSessionTracker>(relaxed = true)
    private val chatReadService = mockk<ChatReadService>(relaxed = true)
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val sut = ChatService(
        chatMessageRepository, chatRoomRepository,
        userRepository, userPartyRepository,
        chatSessionTracker, chatReadService, publisher,
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        given("handleChatMessage 호출 시") {
            val sender = UserFixtures.user()
            val senderUuid = sender.uuid
            val party = NotificationCenterFixtures.party()
            val room = ChatRoom(party = party)
            val roomUuid = room.uuid
            val request = ChatMessageRequest(roomUuid = roomUuid, message = "hello")

            beforeEach {
                every { chatRoomRepository.lockByUuid(roomUuid) } returns room
                every { userRepository.findByUuid(senderUuid) } returns sender
                every { chatSessionTracker.getConnectedUsers(roomUuid) } returns emptySet()
                every {
                    userPartyRepository.findAllWithUserAndPartyByPartyIdAndMemberStatus(room.id, MemberStatus.JOINED)
                } returns emptyList()
            }

            `when`("JOINED 상태 멤버가 메시지를 전송하면") {
                then("메시지가 저장되고 커밋 후 전송용 이벤트가 발행된다") {
                    val membership = NotificationCenterFixtures.hostUserParty(party, sender)
                    every {
                        userPartyRepository.findAllWithUserAndPartyByPartyIdAndMemberStatus(room.id, MemberStatus.JOINED)
                    } returns listOf(membership)
                    every { chatMessageRepository.save(any()) } returns mockk(relaxed = true)

                    sut.handleChatMessage(request, senderUuid)

                    verify(exactly = 1) { chatMessageRepository.save(any<ChatMessage>()) }
                    verify(exactly = 1) {
                        publisher.publishEvent(
                            match<Any> { it is ChatMessageBroadcastEvent && it.roomUuid == roomUuid }
                        )
                    }
                }
            }

            // AT-003b: the live broadcast goes through the same display rule as history reads.
            // Only active users get past CONNECT and SEND, so the sender is never masked here.
            `when`("JOINED 상태 멤버의 메시지가 브로드캐스트되면") {
                then("페이로드에 발신자 닉네임과 isWithdrawn=false가 담긴다") {
                    val membership = NotificationCenterFixtures.hostUserParty(party, sender)
                    every {
                        userPartyRepository.findAllWithUserAndPartyByPartyIdAndMemberStatus(room.id, MemberStatus.JOINED)
                    } returns listOf(membership)
                    every { chatMessageRepository.save(any()) } answers { firstArg() }
                    val events = mutableListOf<Any>()
                    every { publisher.publishEvent(capture(events)) } returns Unit

                    sut.handleChatMessage(request, senderUuid)

                    val message = events.filterIsInstance<ChatMessageBroadcastEvent>().single().message
                    message.senderUuid shouldBe senderUuid.toString()
                    message.senderNickname shouldBe sender.nickname
                    message.isWithdrawn shouldBe false
                }
            }

            `when`("동일한 clientMessageId로 이미 저장된 메시지가 있으면") {
                then("재저장/재알림 없이 조용히 무시한다") {
                    val clientMessageId = java.util.UUID.randomUUID()
                    val retryRequest = request.copy(clientMessageId = clientMessageId)
                    val membership = NotificationCenterFixtures.hostUserParty(party, sender)
                    every {
                        userPartyRepository.findAllWithUserAndPartyByPartyIdAndMemberStatus(room.id, MemberStatus.JOINED)
                    } returns listOf(membership)
                    every {
                        chatMessageRepository.findByRoom_UuidAndSender_UuidAndClientMessageId(roomUuid, senderUuid, clientMessageId)
                    } returns mockk(relaxed = true)

                    sut.handleChatMessage(retryRequest, senderUuid)

                    verify(exactly = 0) { chatMessageRepository.save(any()) }
                    verify(exactly = 0) { publisher.publishEvent(any()) }
                }
            }

            `when`("파티에 가입되지 않은 유저가 메시지를 전송하면") {
                then("ChatRoomAccessDeniedException을 던진다") {
                    // The joined-members query returns no row for the sender.

                    shouldThrow<ChatRoomAccessDeniedException> {
                        sut.handleChatMessage(request, senderUuid)
                    }
                }
            }

            `when`("강퇴된 멤버가 메시지를 전송하면") {
                then("ChatRoomAccessDeniedException을 던진다") {
                    // Banned rows are filtered out by the joined-members query: only another member is left.
                    val other = NotificationCenterFixtures.memberUserParty(party, UserFixtures.user())
                    every {
                        userPartyRepository.findAllWithUserAndPartyByPartyIdAndMemberStatus(room.id, MemberStatus.JOINED)
                    } returns listOf(other)

                    shouldThrow<ChatRoomAccessDeniedException> {
                        sut.handleChatMessage(request, senderUuid)
                    }
                }
            }

            `when`("탈퇴한 유저가 이미 열려 있던 세션으로 메시지를 전송하면") {
                then("UserWithdrawnException을 던지고 저장하지 않는다") {
                    sender.withdraw(Instant.now())
                    val membership = NotificationCenterFixtures.hostUserParty(party, sender)
                    every {
                        userPartyRepository.findAllWithUserAndPartyByPartyIdAndMemberStatus(room.id, MemberStatus.JOINED)
                    } returns listOf(membership)

                    shouldThrow<UserWithdrawnException> {
                        sut.handleChatMessage(request, senderUuid)
                    }
                    verify(exactly = 0) { chatMessageRepository.save(any()) }
                }
            }

            `when`("COMPLETED 상태 파티의 채팅방에 메시지를 전송하면") {
                then("ChatRoomAccessDeniedException을 던진다") {
                    val completedParty = NotificationCenterFixtures.party().also { it.complete() }
                    val membership = NotificationCenterFixtures.hostUserParty(completedParty, sender)
                    every {
                        userPartyRepository.findAllWithUserAndPartyByPartyIdAndMemberStatus(room.id, MemberStatus.JOINED)
                    } returns listOf(membership)

                    shouldThrow<ChatRoomAccessDeniedException> {
                        sut.handleChatMessage(request, senderUuid)
                    }
                }
            }
        }
    }
}
