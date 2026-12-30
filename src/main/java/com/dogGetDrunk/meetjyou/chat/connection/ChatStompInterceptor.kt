package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.common.exception.business.BusinessException
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.auth.UnauthenticatedException
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatCommandNotAllowedException
import org.slf4j.LoggerFactory
import org.springframework.messaging.Message
import org.springframework.messaging.MessageChannel
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.ChannelInterceptor
import org.springframework.stereotype.Component
import java.util.UUID

/** The entry of every frame a chat client sends. */
@Component
class ChatStompInterceptor(
    private val chatConnectHandler: ChatConnectHandler,
    private val chatSubscriptionHandler: ChatSubscriptionHandler,
    private val chatSessionLimits: ChatSessionLimits,
    private val chatErrorQueueSender: ChatErrorQueueSender,
) : ChannelInterceptor {

    private val log = LoggerFactory.getLogger(ChatStompInterceptor::class.java)

    // An allowlist: the simple broker forwards a command it was never meant to get from a client (a
    // MESSAGE, say) to every subscriber, so anything not listed here is refused.
    override fun preSend(message: Message<*>, channel: MessageChannel): Message<*>? = checkFrame(message)

    /**
     * Why [message] is refused on a connection without a login, or null if it isn't. For a frame that
     * Spring's own check stopped before it reached [preSend]: it carries no session attributes, so the
     * rules below see a connection that never logged in. Not for CONNECT, which would run the login.
     */
    fun refusalWithoutLogin(message: Message<*>): BusinessException? =
        try {
            checkFrame(message)
            null
        } catch (e: BusinessException) {
            e
        }

    private fun checkFrame(message: Message<*>): Message<*>? {
        val accessor = StompHeaderAccessor.wrap(message)
        // A frame without a command is a heartbeat.
        val command = accessor.command ?: return message

        // STOMP is the STOMP 1.2 alias of CONNECT; letting it fall through would open a connection
        // without any token check.
        return when (command) {
            StompCommand.CONNECT, StompCommand.STOMP -> chatConnectHandler.connect(accessor, message)
            // Passes even before CONNECT: the server sends one through here when any socket closes.
            StompCommand.DISCONNECT -> message
            StompCommand.SUBSCRIBE -> handleSubscribe(accessor, message)
            StompCommand.UNSUBSCRIBE -> handleUnsubscribe(accessor, message)
            StompCommand.SEND -> handleSend(accessor, message)
            StompCommand.ACK, StompCommand.NACK -> handleAcknowledgement(accessor, message)
            else -> rejectCommand(accessor, command)
        }
    }

    private fun handleSubscribe(
        accessor: StompHeaderAccessor,
        message: Message<*>,
    ): Message<*> {
        chatSubscriptionHandler.subscribe(accessor, requireConnectedSession(accessor))
        return message
    }

    private fun handleUnsubscribe(
        accessor: StompHeaderAccessor,
        message: Message<*>,
    ): Message<*> {
        chatSubscriptionHandler.unsubscribe(accessor, requireConnectedSession(accessor))
        return message
    }

    private fun handleAcknowledgement(
        accessor: StompHeaderAccessor,
        message: Message<*>,
    ): Message<*> {
        requireConnectedSession(accessor)
        return message
    }

    private fun rejectCommand(accessor: StompHeaderAccessor, command: StompCommand): Nothing {
        log.warn("STOMP command rejected. command={}, sessionId={}", command, accessor.sessionId)
        throw ChatCommandNotAllowedException(command.name)
    }

    // The session attributes of a connection that passed CONNECT.
    private fun requireConnectedSession(accessor: StompHeaderAccessor): MutableMap<String, Any> =
        accessor.sessionAttributes?.takeIf { it[ChatSessionAttributes.USER_UUID] is UUID }
            ?: throw UnauthenticatedException(accessor.destination ?: "${accessor.command}")

    private fun handleSend(
        accessor: StompHeaderAccessor,
        message: Message<*>,
    ): Message<*>? {
        val attributes = requireConnectedSession(accessor)
        validateSendDestination(accessor)
        if (chatSessionLimits.tryConsumeSend(attributes)) return message

        // Dropped here, before it takes a place in the inbound queue. The connection stays open, so
        // an app flushing queued messages after a reconnect loses only the excess.
        log.debug("STOMP SEND dropped by the rate limit. sessionId={}", accessor.sessionId)
        chatErrorQueueSender.send(accessor.requireSessionId(), ErrorResponse(ErrorCode.RATE_LIMIT_EXCEEDED))
        return null
    }

    // Only application destinations reach @MessageMapping and ChatService's membership check. The
    // simple broker also takes client SENDs to its own prefixes (/sub, /queue, /user) and hands them
    // straight to every subscriber, so those would let anyone inject frames into another room (#294).
    private fun validateSendDestination(accessor: StompHeaderAccessor) {
        accessor.destination
            ?.takeIf { it.startsWith(SEND_DESTINATION_PREFIX) }
            ?: run {
                log.warn(
                    "STOMP SEND rejected for a non-application destination. destination={}, sessionId={}",
                    accessor.destination,
                    accessor.sessionId,
                )
                throw InvalidInputException(
                    value = accessor.destination ?: "destination",
                    message = "Unsupported send destination",
                )
            }
    }

    companion object {
        const val APP_DESTINATION_PREFIX = "/pub"
        private const val SEND_DESTINATION_PREFIX = "$APP_DESTINATION_PREFIX/"
    }
}
