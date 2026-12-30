package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccess
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.auth.UnauthenticatedException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.CustomJwtException
import com.dogGetDrunk.meetjyou.common.exception.business.user.UserWithdrawnException
import com.dogGetDrunk.meetjyou.user.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.messaging.Message
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageBuilder
import org.springframework.stereotype.Component
import java.security.Principal
import java.util.UUID

/** The CONNECT check: token, user and room membership, then the room entry. */
@Component
class ChatConnectHandler(
    private val jwtProvider: JwtProvider,
    private val chatRoomRepository: ChatRoomRepository,
    private val userRepository: UserRepository,
    private val chatRoomEntry: ChatRoomEntry,
) {

    private val log = LoggerFactory.getLogger(ChatConnectHandler::class.java)

    fun connect(
        accessor: StompHeaderAccessor,
        message: Message<*>,
    ): Message<*> {
        rejectIfAlreadyConnected(accessor)

        val roomUuid = accessor.getFirstNativeHeader(ROOM_UUID_HEADER)
            ?.let { rawRoomUuid -> runCatching { UUID.fromString(rawRoomUuid) }.getOrNull() }
            ?: throw InvalidInputException(value = ROOM_UUID_HEADER, message = "roomUuid header is missing or invalid")

        val userUuid = resolveUserUuidForConnect(accessor, roomUuid)
        validateActiveUser(userUuid, roomUuid)
        // Room, party and membership in one round trip; the room entry reuses the result instead of
        // looking them up again.
        val access = ChatRoomAccess.from(
            chatRoomRepository.findAccess(roomUuid, userUuid), roomUuid, userUuid, deniedValue = roomUuid.toString(),
        )
        val sessionId = accessor.requireSessionId()

        accessor.sessionAttributes?.put(ChatSessionAttributes.ROOM_UUID, roomUuid)
        accessor.sessionAttributes?.put(ChatSessionAttributes.USER_UUID, userUuid)
        accessor.user = ChatPrincipal(userUuid)

        log.info("STOMP CONNECT authorized. roomUuid={}, userUuid={}", roomUuid, userUuid)
        // Runs before the broker sends CONNECTED, so a failed entry becomes an ERROR frame and the
        // connection closes instead of staying open untracked.
        chatRoomEntry.enter(access, sessionId)

        return MessageBuilder.createMessage(message.payload, accessor.messageHeaders)
    }

    // Spring refuses a second CONNECT itself but then forgets the connection, so the next one would
    // get through to here. Rebinding the connection to another room would leave it open, still
    // subscribed, after a kick from the first (#295).
    private fun rejectIfAlreadyConnected(accessor: StompHeaderAccessor) {
        val boundRoomUuid = accessor.sessionAttributes?.get(ChatSessionAttributes.ROOM_UUID) ?: return
        log.warn(
            "STOMP CONNECT rejected because the connection is already bound to a room. boundRoomUuid={}, sessionId={}",
            boundRoomUuid,
            accessor.sessionId,
        )
        throw InvalidInputException(value = ROOM_UUID_HEADER, message = "Connection is already bound to a room")
    }

    private fun resolveUserUuidForConnect(
        accessor: StompHeaderAccessor,
        roomUuid: UUID,
    ): UUID {
        val token = accessor.getFirstNativeHeader("Authorization")
            ?.removePrefix("Bearer ")
            ?.trim()

        if (token.isNullOrBlank()) {
            log.warn("STOMP CONNECT rejected because Authorization header was missing. roomUuid={}", roomUuid)
            throw UnauthenticatedException(roomUuid.toString())
        }

        // Keep the JWT exception as is: an expired token (EXPIRED_TOKEN) tells the app to refresh
        // and reconnect, a forged one (INVALID_JWT) does not.
        return try {
            jwtProvider.validateAccessTokenOrThrow(token)
            jwtProvider.getUserUuid(token)
        } catch (e: CustomJwtException) {
            log.warn("STOMP CONNECT rejected: {}. roomUuid={}", e.errorCode, roomUuid)
            throw e
        }
    }

    private fun validateActiveUser(userUuid: UUID, roomUuid: UUID) {
        userRepository.findByUuid(userUuid)
            ?.takeIf { it.isActive() }
            ?: run {
                log.warn(
                    "STOMP CONNECT rejected because the user is withdrawn or unknown. roomUuid={}, userUuid={}",
                    roomUuid,
                    userUuid,
                )
                throw UserWithdrawnException(userUuid.toString(), message = "Withdrawn or unknown user on CONNECT")
            }
    }

    private class ChatPrincipal(
        private val userUuid: UUID,
    ) : Principal {
        override fun getName(): String = userUuid.toString()
    }

    companion object {
        const val ROOM_UUID_HEADER = "roomUuid"
    }
}

// Spring always sets it on an inbound frame; presence and error replies are per session.
internal fun StompHeaderAccessor.requireSessionId(): String =
    sessionId ?: throw InvalidInputException(value = "sessionId", message = "STOMP session id is missing")
