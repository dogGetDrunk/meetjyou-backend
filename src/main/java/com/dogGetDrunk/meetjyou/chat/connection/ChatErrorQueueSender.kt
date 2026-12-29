package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.chat.ChatController
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import org.springframework.context.annotation.Lazy
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.simp.SimpMessageType
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.stereotype.Component

/**
 * Replies on the sending connection's `/user/queue/errors` for a frame [ChatStompInterceptor] drops
 * while keeping the connection; an exception there would send an ERROR frame and close it.
 */
@Component
class ChatErrorQueueSender(
    // Lazy: the template is built from the channels, which are configured with the interceptor.
    @Lazy private val messagingTemplate: SimpMessagingTemplate,
) {

    fun send(sessionId: String, response: ErrorResponse) {
        // The same addressing as @SendToUser(broadcast = false): the session id stands for the user.
        val accessor = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE)
        accessor.sessionId = sessionId
        accessor.setLeaveMutable(true)
        messagingTemplate.convertAndSendToUser(
            sessionId,
            ChatController.ERROR_QUEUE,
            response,
            accessor.messageHeaders,
        )
    }
}
