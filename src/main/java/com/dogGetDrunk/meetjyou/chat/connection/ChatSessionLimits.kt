package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatSubscriptionLimitExceededException
import com.dogGetDrunk.meetjyou.config.property.WebSocketProperties
import io.github.bucket4j.Bandwidth
import io.github.bucket4j.Bucket
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/**
 * How much one chat connection may send and subscribe to. The counters live in the connection's
 * session attributes: they disappear with it, and one connection never spends another's allowance.
 */
@Component
class ChatSessionLimits(
    private val properties: WebSocketProperties,
) {

    /** False when this SEND is over the rate, so the frame has to be dropped. */
    fun tryConsumeSend(attributes: MutableMap<String, Any>): Boolean {
        val bucket = attributes.computeIfAbsent(ChatSessionAttributes.SEND_BUCKET) { newSendBucket() } as Bucket
        return bucket.tryConsume(1)
    }

    /** Rejects a new subscription when the connection already holds the maximum. */
    fun validateSubscriptionSlot(attributes: MutableMap<String, Any>, subscriptionId: String) {
        val subscriptionIds = subscriptionIds(attributes)
        // The broker ignores a second SUBSCRIBE with a live id, so that one takes no new slot.
        if (subscriptionId in subscriptionIds || subscriptionIds.size < properties.maxSubscriptions) return
        throw ChatSubscriptionLimitExceededException(properties.maxSubscriptions.toString())
    }

    fun addSubscription(attributes: MutableMap<String, Any>, subscriptionId: String) {
        subscriptionIds(attributes).add(subscriptionId)
    }

    fun removeSubscription(attributes: MutableMap<String, Any>, subscriptionId: String) {
        subscriptionIds(attributes).remove(subscriptionId)
    }

    @Suppress("UNCHECKED_CAST")
    private fun subscriptionIds(attributes: MutableMap<String, Any>): MutableSet<String> =
        attributes.computeIfAbsent(ChatSessionAttributes.SUBSCRIPTION_IDS) {
            ConcurrentHashMap.newKeySet<String>()
        } as MutableSet<String>

    private fun newSendBucket(): Bucket {
        val limit = Bandwidth.builder()
            .capacity(properties.sendBurst)
            .refillGreedy(properties.sendRatePerSecond, REFILL_PERIOD)
            .build()
        return Bucket.builder().addLimit(limit).build()
    }

    private companion object {
        val REFILL_PERIOD: Duration = Duration.ofSeconds(1)
    }
}
