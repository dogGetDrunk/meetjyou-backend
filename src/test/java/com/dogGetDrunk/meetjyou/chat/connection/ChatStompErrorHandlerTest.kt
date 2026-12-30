package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.config.property.WebSocketProperties
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.springframework.messaging.Message
import org.springframework.messaging.MessageDeliveryException
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.messaging.support.MessageBuilder

/** Which failures count as "Spring stopped the frame before our interceptor", and the answer to each. */
class ChatStompErrorHandlerTest : BehaviorSpec() {

    private val objectMapper = jacksonObjectMapper()
    private val sessionLimits = ChatSessionLimits(WebSocketProperties())
    private val sut = ChatStompErrorHandler(
        objectMapper,
        ChatStompInterceptor(
            mockk<ChatConnectHandler>(),
            ChatSubscriptionHandler(mockk(), mockk(), sessionLimits),
            sessionLimits,
            mockk<ChatErrorQueueSender>(),
        ),
    )
    private val refusal = IllegalStateException("any text")

    private fun frame(accessor: StompHeaderAccessor, sessionId: String? = null): Message<ByteArray> {
        sessionId?.let { accessor.sessionId = it }
        return MessageBuilder.createMessage(ByteArray(0), accessor.messageHeaders)
    }

    private fun frame(command: StompCommand, sessionId: String? = null) =
        frame(StompHeaderAccessor.create(command), sessionId)

    private fun answer(clientMessage: Message<ByteArray>?, ex: Throwable = refusal): StompHeaderAccessor? =
        sut.handleClientMessageProcessingError(clientMessage, ex)?.let { StompHeaderAccessor.wrap(it) }

    init {
        given("a frame Spring refused before the interceptor") {
            val session = listOf(
                StompCommand.SUBSCRIBE,
                StompCommand.UNSUBSCRIBE,
                StompCommand.SEND,
                StompCommand.ACK,
                StompCommand.NACK,
            ).map { it to ErrorCode.UNAUTHENTICATED }
            val login = listOf(StompCommand.CONNECT, StompCommand.STOMP).map { it to ErrorCode.INVALID_INPUT_VALUE }
            val other = listOf(StompCommand.MESSAGE, StompCommand.BEGIN)
                .map { it to ErrorCode.CHAT_COMMAND_NOT_ALLOWED }

            (session + login + other).forEach { (command, errorCode) ->
                `when`("it is $command") {
                    then("the answer is ERROR ${errorCode.name} with the error body") {
                        val message = sut.handleClientMessageProcessingError(frame(command), refusal).shouldNotBeNull()
                        val accessor = StompHeaderAccessor.wrap(message)
                        accessor.command shouldBe StompCommand.ERROR
                        accessor.message shouldBe errorCode.name
                        objectMapper.readTree(message.payload)["errorCode"].asText() shouldBe errorCode.name
                    }
                }
            }

            `when`("it is a DISCONNECT") {
                then("the answer is Spring's own closing ERROR, with an empty body") {
                    val message = sut.handleClientMessageProcessingError(frame(StompCommand.DISCONNECT), refusal)
                        .shouldNotBeNull()
                    val accessor = StompHeaderAccessor.wrap(message)
                    accessor.command shouldBe StompCommand.ERROR
                    accessor.message shouldBe "Session closed."
                    message.payload.size shouldBe 0
                }
            }

            `when`("it is a DISCONNECT that asks for a receipt") {
                then("the answer is the RECEIPT") {
                    val disconnect = StompHeaderAccessor.create(StompCommand.DISCONNECT).apply { receipt = "r-1" }
                    val accessor = answer(frame(disconnect)).shouldNotBeNull()
                    accessor.command shouldBe StompCommand.RECEIPT
                    accessor.receiptId shouldBe "r-1"
                }
            }

            `when`("it is a heartbeat") {
                then("nothing is sent") {
                    answer(frame(StompHeaderAccessor.createForHeartbeat())).shouldBeNull()
                }
            }
        }

        given("a server error, which must not be blamed on the app") {
            `when`("the frame had passed Spring's check") {
                then("an IllegalStateException stays INTERNAL_SERVER_ERROR") {
                    answer(frame(StompCommand.CONNECT, sessionId = "s-1")).shouldNotBeNull()
                        .message shouldBe ErrorCode.INTERNAL_SERVER_ERROR.name
                }
            }

            `when`("another kind of exception came before the check was done") {
                then("it stays INTERNAL_SERVER_ERROR") {
                    listOf(NullPointerException("boom"), MessageDeliveryException("boom")).forEach {
                        answer(frame(StompCommand.CONNECT), it).shouldNotBeNull()
                            .message shouldBe ErrorCode.INTERNAL_SERVER_ERROR.name
                    }
                }
            }

            `when`("the frame could not be parsed") {
                then("it stays INTERNAL_SERVER_ERROR") {
                    answer(null).shouldNotBeNull().message shouldBe ErrorCode.INTERNAL_SERVER_ERROR.name
                }
            }
        }
    }
}
