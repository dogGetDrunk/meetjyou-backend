package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccess
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccessRow
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.auth.UnauthenticatedException
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.CustomExpiredJwtException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.InvalidJwtException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.user.UserWithdrawnException
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.config.property.WebSocketProperties
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserStatus
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.messaging.MessageChannel
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageBuilder
import java.util.UUID

class ChatStompInterceptorConnectTest : BehaviorSpec() {

    private val jwtProvider = mockk<JwtProvider>()
    private val chatRoomRepository = mockk<ChatRoomRepository>()
    private val companionMemberRepository = mockk<CompanionMemberRepository>()
    private val userRepository = mockk<UserRepository>()
    private val channel = mockk<MessageChannel>()
    private val chatRoomEntry = mockk<ChatRoomEntry>(relaxed = true)
    private val sessionLimits = ChatSessionLimits(WebSocketProperties())
    private val sut = ChatStompInterceptor(
        ChatConnectHandler(jwtProvider, chatRoomRepository, userRepository, chatRoomEntry),
        ChatSubscriptionHandler(chatRoomRepository, companionMemberRepository, sessionLimits),
        sessionLimits,
        mockk<ChatErrorQueueSender>(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private val roomUuid = UUID.randomUUID()
    private val partyUuid = UUID.randomUUID()
    private val postUuid = UUID.randomUUID()

    private fun connectMessage(token: String) =
        StompHeaderAccessor.create(StompCommand.CONNECT).run {
            addNativeHeader("roomUuid", roomUuid.toString())
            addNativeHeader("Authorization", "Bearer $token")
            sessionId = SESSION_ID
            setSessionAttributes(mutableMapOf())
            setLeaveMutable(true)
            MessageBuilder.createMessage(ByteArray(0), messageHeaders)
        }

    private fun accessRow(membershipId: Long?, memberStatus: MemberStatus?) = object : ChatRoomAccessRow {
        override val roomId = ROOM_ID
        override val partyUuid = this@ChatStompInterceptorConnectTest.partyUuid
        override val postUuid = this@ChatStompInterceptorConnectTest.postUuid
        override val hidden = false
        override val userId: Long? = USER_ID
        override val membershipId = membershipId
        override val memberStatus = memberStatus
    }

    private fun stubActiveMembership(userUuid: UUID) {
        every { chatRoomRepository.findAccess(roomUuid, userUuid) } returns
            accessRow(MEMBERSHIP_ID, MemberStatus.JOINED)
    }

    init {
        given("STOMP CONNECT 요청에서") {
            val user = UserFixtures.user()

            `when`("유효한 access token이고 활성 유저·멤버이면") {
                then("연결을 허용한다") {
                    every { jwtProvider.validateAccessTokenOrThrow("access") } returns Unit
                    every { jwtProvider.getUserUuid("access") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user
                    stubActiveMembership(user.uuid)

                    shouldNotThrowAny { sut.preSend(connectMessage("access"), channel) }

                    verify(exactly = 1) {
                        chatRoomEntry.enter(
                            ChatRoomAccess(
                                roomUuid, ROOM_ID, ChatRoomCompanion(partyUuid, postUuid),
                                MEMBERSHIP_ID, user.uuid, USER_ID,
                            ),
                            SESSION_ID,
                        )
                    }
                }
            }

            `when`("AT-001-1 방 입장 처리(참여 기록, 읽음)가 실패하면") {
                then("같은 예외를 던져 ERROR 프레임으로 연결을 거절한다") {
                    every { jwtProvider.validateAccessTokenOrThrow("access") } returns Unit
                    every { jwtProvider.getUserUuid("access") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user
                    stubActiveMembership(user.uuid)
                    every { chatRoomEntry.enter(any(), SESSION_ID) } throws
                        ChatRoomAccessDeniedException(roomUuid.toString())

                    shouldThrow<ChatRoomAccessDeniedException> { sut.preSend(connectMessage("access"), channel) }
                }
            }

            `when`("refresh token을 보내면") {
                then("연결을 거부한다") {
                    // Everything except the token-type check would let this connection through, so
                    // the rejection can only come from that check.
                    every { jwtProvider.validateAccessTokenOrThrow("refresh") } throws InvalidJwtException()
                    every { jwtProvider.getUserUuid("refresh") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user
                    stubActiveMembership(user.uuid)

                    shouldThrow<InvalidJwtException> { sut.preSend(connectMessage("refresh"), channel) }
                    verify(exactly = 0) { chatRoomEntry.enter(any(), any()) }
                }
            }

            `when`("탈퇴한 유저의 access token이면") {
                then("연결을 거부한다") {
                    user.status = UserStatus.DELETED
                    every { jwtProvider.validateAccessTokenOrThrow("access") } returns Unit
                    every { jwtProvider.getUserUuid("access") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user
                    stubActiveMembership(user.uuid)

                    shouldThrow<UserWithdrawnException> { sut.preSend(connectMessage("access"), channel) }
                    verify(exactly = 0) { chatRoomEntry.enter(any(), any()) }
                }
            }

            `when`("만료된 access token이면") {
                then("앱이 갱신 후 재연결할 수 있게 EXPIRED_TOKEN 예외를 그대로 던진다") {
                    every { jwtProvider.validateAccessTokenOrThrow("expired") } throws CustomExpiredJwtException(null)

                    shouldThrow<CustomExpiredJwtException> { sut.preSend(connectMessage("expired"), channel) }
                    verify(exactly = 0) { chatRoomEntry.enter(any(), any()) }
                }
            }

            `when`("Authorization 헤더가 없으면") {
                then("UnauthenticatedException을 던진다") {
                    val message = StompHeaderAccessor.create(StompCommand.CONNECT).run {
                        addNativeHeader("roomUuid", roomUuid.toString())
                        setSessionAttributes(mutableMapOf())
                        setLeaveMutable(true)
                        MessageBuilder.createMessage(ByteArray(0), messageHeaders)
                    }

                    shouldThrow<UnauthenticatedException> { sut.preSend(message, channel) }
                    verify(exactly = 0) { chatRoomEntry.enter(any(), any()) }
                }
            }

            `when`("채팅방이 없으면") {
                then("ChatRoomNotFoundException을 던진다") {
                    every { jwtProvider.validateAccessTokenOrThrow("access") } returns Unit
                    every { jwtProvider.getUserUuid("access") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user
                    every { chatRoomRepository.findAccess(roomUuid, user.uuid) } returns null

                    shouldThrow<ChatRoomNotFoundException> { sut.preSend(connectMessage("access"), channel) }
                    verify(exactly = 0) { chatRoomEntry.enter(any(), any()) }
                }
            }

            `when`("파티 활성 멤버가 아니면") {
                then("ChatRoomAccessDeniedException을 던진다") {
                    every { jwtProvider.validateAccessTokenOrThrow("access") } returns Unit
                    every { jwtProvider.getUserUuid("access") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user
                    every { chatRoomRepository.findAccess(roomUuid, user.uuid) } returns accessRow(null, null)

                    shouldThrow<ChatRoomAccessDeniedException> { sut.preSend(connectMessage("access"), channel) }
                    verify(exactly = 0) { chatRoomEntry.enter(any(), any()) }
                }
            }

            `when`("강퇴된 멤버이면") {
                then("ChatRoomAccessDeniedException을 던진다") {
                    every { jwtProvider.validateAccessTokenOrThrow("access") } returns Unit
                    every { jwtProvider.getUserUuid("access") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user
                    every { chatRoomRepository.findAccess(roomUuid, user.uuid) } returns
                        accessRow(MEMBERSHIP_ID, MemberStatus.BANNED)

                    shouldThrow<ChatRoomAccessDeniedException> { sut.preSend(connectMessage("access"), channel) }
                    verify(exactly = 0) { chatRoomEntry.enter(any(), any()) }
                }
            }

            `when`("파티를 나간 멤버이면") {
                then("ChatRoomAccessDeniedException을 던진다") {
                    every { jwtProvider.validateAccessTokenOrThrow("access") } returns Unit
                    every { jwtProvider.getUserUuid("access") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user
                    every { chatRoomRepository.findAccess(roomUuid, user.uuid) } returns
                        accessRow(MEMBERSHIP_ID, MemberStatus.LEFT)

                    shouldThrow<ChatRoomAccessDeniedException> { sut.preSend(connectMessage("access"), channel) }
                    verify(exactly = 0) { chatRoomEntry.enter(any(), any()) }
                }
            }
        }
    }

    companion object {
        private const val SESSION_ID = "session-1"
        private const val ROOM_ID = 10L
        private const val MEMBERSHIP_ID = 20L
        private const val USER_ID = 30L
    }
}
