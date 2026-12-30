package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.common.exception.business.BusinessException
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.messaging.Message
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageBuilder
import org.springframework.messaging.support.MessageHeaderAccessor
import org.springframework.stereotype.Component
import org.springframework.util.MimeTypeUtils
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler

/**
 * Turns a rejected CONNECT / SUBSCRIBE (thrown by [ChatStompInterceptor]) into an ERROR frame with
 * the same [ErrorResponse] body the HTTP API returns, so the app can branch on `errorCode` (e.g.
 * EXPIRED_TOKEN → refresh and reconnect). Anything that isn't a domain exception gets a generic
 * body: its message may carry internals.
 *
 * Spring checks the order of a connection's frames before [ChatStompInterceptor] sees them: it refuses
 * a second CONNECT, and anything sent before the first. Those frames get the answer the interceptor's
 * rules give, so the app can't tell which of the two checks stopped it.
 */
@Component
class ChatStompErrorHandler(
    private val objectMapper: ObjectMapper,
    private val chatStompInterceptor: ChatStompInterceptor,
) : StompSubProtocolErrorHandler() {

    private val log = LoggerFactory.getLogger(ChatStompErrorHandler::class.java)

    override fun handleClientMessageProcessingError(
        clientMessage: Message<ByteArray>?,
        ex: Throwable,
    ): Message<ByteArray>? =
        if (clientMessage != null && isRefusedBySpring(clientMessage, ex)) {
            answerRefusedFrame(clientMessage, ex)
        } else {
            errorFrame(clientMessage, ex)
        }

    // Spring puts the session id on a frame right after its check, so only a frame that failed the
    // check comes without one. Its exception text says the same but may change in any release.
    private fun isRefusedBySpring(clientMessage: Message<ByteArray>, ex: Throwable): Boolean =
        ex is IllegalStateException && SimpMessageHeaderAccessor.getSessionId(clientMessage.headers) == null

    // Null sends nothing and keeps the connection open.
    private fun answerRefusedFrame(clientMessage: Message<ByteArray>, ex: Throwable): Message<ByteArray>? {
        val accessor = StompHeaderAccessor.wrap(clientMessage)
        return when (accessor.command) {
            null -> if (accessor.isHeartbeat) null else errorFrame(clientMessage, ex)
            StompCommand.CONNECT, StompCommand.STOMP -> errorFrame(clientMessage, alreadyConnected())
            StompCommand.DISCONNECT -> disconnectAnswer(accessor.receipt)
            else -> errorFrame(clientMessage, chatStompInterceptor.refusalWithoutLogin(clientMessage) ?: ex)
        }
    }

    private fun alreadyConnected() = InvalidInputException(
        value = ChatConnectHandler.ROOM_UUID_HEADER,
        message = "Connection already sent a CONNECT",
    )

    // What Spring itself sends for the broker's answer to a DISCONNECT. An ERROR makes it close the
    // connection; after a RECEIPT the client closes.
    private fun disconnectAnswer(receipt: String?): Message<ByteArray> {
        val accessor = if (receipt != null) {
            StompHeaderAccessor.create(StompCommand.RECEIPT).apply { receiptId = receipt }
        } else {
            StompHeaderAccessor.create(StompCommand.ERROR).apply { message = SESSION_CLOSED }
        }
        accessor.setLeaveMutable(true)
        return MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)
    }

    private fun errorFrame(clientMessage: Message<ByteArray>?, ex: Throwable): Message<ByteArray>? {
        val business = findBusinessException(ex)
        val body = if (business != null) {
            log.info("STOMP frame rejected: {}", business.errorCode)
            ErrorResponse(business.errorCode, business.value)
        } else {
            log.error("Unexpected error while processing a STOMP frame.", ex)
            ErrorResponse(ErrorCode.INTERNAL_SERVER_ERROR)
        }

        val errorAccessor = StompHeaderAccessor.create(StompCommand.ERROR)
        errorAccessor.message = body.errorCode
        errorAccessor.setContentType(MimeTypeUtils.APPLICATION_JSON)
        errorAccessor.setLeaveMutable(true)

        val clientAccessor = clientMessage?.let {
            MessageHeaderAccessor.getAccessor(it, StompHeaderAccessor::class.java)
        }
        return handleInternal(errorAccessor, objectMapper.writeValueAsBytes(body), ex, clientAccessor)
    }

    // Interceptor exceptions arrive wrapped (MessageDeliveryException), so walk the cause chain.
    private fun findBusinessException(ex: Throwable): BusinessException? =
        generateSequence(ex) { it.cause }.filterIsInstance<BusinessException>().firstOrNull()

    private companion object {
        const val SESSION_CLOSED = "Session closed."
    }
}
