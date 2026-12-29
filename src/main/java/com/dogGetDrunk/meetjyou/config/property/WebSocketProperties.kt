package com.dogGetDrunk.meetjyou.config.property

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "app.websocket")
data class WebSocketProperties(
    val allowedOriginPatterns: List<String> = emptyList(),
    val connectTimeout: Duration = Duration.ZERO,
    val sendRatePerSecond: Long = 0,
    val sendBurst: Long = 0,
    val maxSubscriptions: Int = 0,
)
