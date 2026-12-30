package com.dogGetDrunk.meetjyou.notification

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("notification.push")
data class PushDeliveryProperties(
    val outageBatchFailures: Int = 20,
    val outageMinFailures: Int = 3,
    val outageMinDurationSeconds: Long = 60,
    val outageProbeIntervalSeconds: Long = 60,
    val chatTtlSeconds: Long = 3600,
    val defaultTtlSeconds: Long = 86400,
    val maxActiveTokensPerUser: Int = 10,
)
