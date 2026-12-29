package com.dogGetDrunk.meetjyou.config.property

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "app.websocket")
data class WebSocketProperties(
    val allowedOriginPatterns: List<String> = emptyList(),
    /** A socket that has not passed STOMP CONNECT after this long is closed. */
    val connectTimeout: Duration = DEFAULT_CONNECT_TIMEOUT,
    /** Steady SEND rate of one connection. */
    val sendRatePerSecond: Long = DEFAULT_SEND_RATE_PER_SECOND,
    /** SENDs one connection may make at once, for example queued messages after a reconnect. */
    val sendBurst: Long = DEFAULT_SEND_BURST,
    /** Live subscriptions one connection may hold. An app needs three: room, room events, error queue. */
    val maxSubscriptions: Int = DEFAULT_MAX_SUBSCRIPTIONS,
) {

    init {
        // A zero or negative limit would only show up at the first connection, so fail at start-up.
        require(connectTimeout > Duration.ZERO) { "app.websocket.connect-timeout must be positive" }
        require(sendRatePerSecond > 0) { "app.websocket.send-rate-per-second must be positive" }
        require(sendBurst > 0) { "app.websocket.send-burst must be positive" }
        require(maxSubscriptions > 0) { "app.websocket.max-subscriptions must be positive" }
    }

    private companion object {
        val DEFAULT_CONNECT_TIMEOUT: Duration = Duration.ofSeconds(10)
        const val DEFAULT_SEND_RATE_PER_SECOND = 10L
        const val DEFAULT_SEND_BURST = 20L
        const val DEFAULT_MAX_SUBSCRIPTIONS = 10
    }
}
