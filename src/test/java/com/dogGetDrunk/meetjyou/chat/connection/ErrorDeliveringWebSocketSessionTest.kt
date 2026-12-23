package com.dogGetDrunk.meetjyou.chat.connection

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.slf4j.LoggerFactory
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketMessage
import org.springframework.web.socket.WebSocketSession
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ErrorDeliveringWebSocketSessionTest : BehaviorSpec() {

    init {
        given("메시지를 보내는 중이고 다음 메시지가 대기 중일 때") {
            `when`("ERROR를 보내고 연결을 닫으면") {
                then("보내던 메시지, ERROR 순서로 나가고 대기하던 메시지 없이 닫힌다") {
                    val socket = BlockedSocket()
                    val session = ErrorDeliveringWebSocketSession(socket, LONG_LIMIT_MILLIS, BUFFER_LIMIT_BYTES)
                    val sender = startBlockedWrite(session, socket)
                    session.sendMessage(TextMessage(QUEUED))

                    val refusal = thread { refuse(session) }
                    awaitWaitingForWrite(refusal)
                    socket.unblock()
                    sender.join(JOIN_MILLIS)
                    refusal.join(JOIN_MILLIS)

                    socket.events shouldContainExactly listOf(IN_PROGRESS, ERROR, CLOSED)
                }
            }
        }

        given("보내던 메시지가 제한 시간 안에 끝나지 않을 때") {
            `when`("ERROR를 보내고 연결을 닫으면") {
                then("ERROR를 포기하고 경고를 남긴 뒤 연결을 닫는다") {
                    val socket = BlockedSocket()
                    val session = ErrorDeliveringWebSocketSession(socket, SHORT_LIMIT_MILLIS, BUFFER_LIMIT_BYTES)
                    val sender = startBlockedWrite(session, socket)

                    // On its own thread, so that a lost limit fails here instead of hanging the build.
                    val warnings = warningsDuring { thread { refuse(session) }.join(JOIN_MILLIS) }
                    val eventsWhileBlocked = socket.events.toList()
                    socket.unblock()
                    sender.join(JOIN_MILLIS)

                    eventsWhileBlocked shouldContainExactly listOf(CLOSED)
                    socket.events shouldContainExactly listOf(CLOSED, IN_PROGRESS)
                    warnings.size shouldBe 1
                }
            }
        }

        given("ERROR를 보내는 중일 때") {
            `when`("다른 메시지와 ERROR를 더 보내면") {
                then("기다리지 않고 버려져 처음 ERROR만 나간다") {
                    val socket = BlockedSocket()
                    val session = ErrorDeliveringWebSocketSession(socket, LONG_LIMIT_MILLIS, BUFFER_LIMIT_BYTES)
                    val sender = startBlockedWrite(session, socket, ERROR)

                    val later = thread {
                        session.sendMessage(TextMessage(QUEUED))
                        session.sendMessage(TextMessage(ERROR))
                    }
                    later.join(JOIN_MILLIS)
                    val waited = later.isAlive
                    socket.unblock()
                    sender.join(JOIN_MILLIS)
                    later.join(JOIN_MILLIS)

                    waited shouldBe false
                    socket.events shouldContainExactly listOf(ERROR)
                }
            }
        }
    }

    private fun startBlockedWrite(
        session: WebSocketSession,
        socket: BlockedSocket,
        frame: String = IN_PROGRESS,
    ): Thread {
        val sender = thread { session.sendMessage(TextMessage(frame)) }
        check(socket.writeStarted.await(JOIN_MILLIS, TimeUnit.MILLISECONDS)) { "the write never started" }
        return sender
    }

    // What Spring does with a refused command.
    private fun refuse(session: WebSocketSession) {
        session.sendMessage(TextMessage(ERROR))
        session.close(CloseStatus.PROTOCOL_ERROR)
    }

    // Unblocking before the ERROR waits for the write would prove nothing about that wait.
    // A thread that ends without waiting is the defect itself, left for the assertion to report.
    private fun awaitWaitingForWrite(refusal: Thread) {
        val deadline = System.currentTimeMillis() + JOIN_MILLIS
        while (refusal.state != Thread.State.TIMED_WAITING && refusal.state != Thread.State.TERMINATED) {
            check(System.currentTimeMillis() < deadline) { "the ERROR never waited: ${refusal.state}" }
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun warningsDuring(block: () -> Unit): List<ILoggingEvent> {
        val logger = LoggerFactory.getLogger(ErrorDeliveringWebSocketSession::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>()
        appender.start()
        logger.addAppender(appender)
        try {
            block()
        } finally {
            logger.detachAppender(appender)
        }
        return appender.list.filter { it.level == Level.WARN }
    }

    /** Records what reaches the network, in order. Writes stay in progress until [unblock]. */
    private class BlockedSocket : WebSocketSession by mockk(relaxed = true) {
        val events: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val writeStarted = CountDownLatch(1)
        private val unblocked = CountDownLatch(1)

        fun unblock() = unblocked.countDown()

        override fun sendMessage(message: WebSocketMessage<*>) {
            writeStarted.countDown()
            unblocked.await()
            events.add(message.payload.toString())
        }

        override fun close(status: CloseStatus) {
            events.add(CLOSED)
        }
    }

    private companion object {
        const val IN_PROGRESS = "MESSAGE\n\nin progress"
        const val QUEUED = "MESSAGE\n\nqueued"
        const val ERROR = "ERROR\n\n"
        const val CLOSED = "closed"
        const val LONG_LIMIT_MILLIS = 10_000
        const val SHORT_LIMIT_MILLIS = 100
        const val BUFFER_LIMIT_BYTES = 1024
        const val JOIN_MILLIS = 2_000L
        const val POLL_MILLIS = 5L
    }
}
