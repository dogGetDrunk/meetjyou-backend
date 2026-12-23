package com.dogGetDrunk.meetjyou.chat.connection

import org.slf4j.LoggerFactory
import org.springframework.messaging.simp.stomp.StompCommand
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator
import org.springframework.web.socket.handler.WebSocketSessionDecorator
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Gets the ERROR of a refused command to the app before the connection closes, even while another
 * frame is being written.
 *
 * Spring closes right after it sends an ERROR. When another thread is writing at that moment, its
 * session only queues the ERROR, and closing drops the queue, so the app saw a close with no reason
 * (spring-projects/spring-framework#37328). Here the ERROR skips the queue: it waits for the write in
 * progress, goes out next, and nothing follows it. Every other frame keeps Spring's handling.
 */
class ErrorDeliveringWebSocketSession private constructor(
    private val socket: SingleWriterSession,
    sendTimeLimit: Int,
    bufferSizeLimit: Int,
) : ConcurrentWebSocketSessionDecorator(socket, sendTimeLimit, bufferSizeLimit) {

    constructor(socket: WebSocketSession, sendTimeLimit: Int, bufferSizeLimit: Int) :
        this(SingleWriterSession(socket), sendTimeLimit, bufferSizeLimit)

    override fun sendMessage(message: WebSocketMessage<*>) {
        if (!isErrorFrame(message)) {
            super.sendMessage(message)
            return
        }
        // Bounded: this is a Tomcat request thread, and an app that stopped reading can block the write
        // ahead of the ERROR. After giving up, Spring still closes the connection.
        if (!socket.sendLast(message, sendTimeLimit.toLong())) {
            log.warn("ERROR frame not sent: the write before it did not finish in time. sessionId={}", id)
        }
    }

    // A STOMP frame starts with its command, so text a user typed can never match.
    private fun isErrorFrame(message: WebSocketMessage<*>): Boolean =
        message is TextMessage && message.payload.startsWith(ERROR_FRAME_START)

    private companion object {
        val log = LoggerFactory.getLogger(ErrorDeliveringWebSocketSession::class.java)
        val ERROR_FRAME_START = "${StompCommand.ERROR.name}\n"
    }
}

/** Lets one thread write at a time, since the ERROR no longer goes through Spring's own queue and lock. */
private class SingleWriterSession(socket: WebSocketSession) : WebSocketSessionDecorator(socket) {

    private val writeLock = ReentrantLock()
    private val ending = AtomicBoolean()

    override fun sendMessage(message: WebSocketMessage<*>) {
        // Checked twice: before the lock, so the few chat threads never wait behind an ERROR that a
        // stalled app is not reading; inside it, because the ERROR may have gone out in between.
        if (ending.get()) return
        writeLock.withLock {
            if (!ending.get()) super.sendMessage(message)
        }
    }

    /**
     * Sends [message] right after the write in progress and drops every other one from now on. False
     * if that write outlasts [waitMillis].
     */
    fun sendLast(message: WebSocketMessage<*>, waitMillis: Long): Boolean {
        if (!ending.compareAndSet(false, true)) return true
        val writable = writeLock.tryLock(waitMillis, TimeUnit.MILLISECONDS)
        if (writable) {
            try {
                super.sendMessage(message)
            } finally {
                writeLock.unlock()
            }
        }
        return writable
    }
}
