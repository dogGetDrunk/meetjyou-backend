package com.dogGetDrunk.meetjyou.notification.sender

import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingException
import com.google.firebase.messaging.Message
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.Notification
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

@Component
class FcmNotificationSender : PushNotificationSender {
    private val log = LoggerFactory.getLogger(FcmNotificationSender::class.java)

    override fun send(
        token: String,
        title: String,
        body: String,
        data: Map<String, String>,
    ): SendResult {
        val message = Message.builder()
            .setToken(token)
            .setNotification(Notification.builder().setTitle(title).setBody(body).build())
            .putAllData(data)
            .build()

        return try {
            val messageId = FirebaseMessaging.getInstance()
                .send(message)
            log.debug("FCM sent ok: token={}, messageId={}", "${token.take(10)}...", messageId)
            SendResult(ok = true, messageId = messageId)
        } catch (e: FirebaseMessagingException) {
            // INVALID_ARGUMENT can also mean a malformed payload, so only UNREGISTERED marks the token as gone.
            // UNREGISTERED exists only on MessagingErrorCode; the base ErrorCode has no such value.
            val tokenInvalid = e.messagingErrorCode == MessagingErrorCode.UNREGISTERED
            val permanent = tokenInvalid || e.errorCode.name == ERROR_INVALID_ARGUMENT
            log.warn("FCM send failed: token={}, code={}, permanent={}", "${token.take(10)}...", e.errorCode, permanent, e)
            SendResult(
                ok = false,
                permanent = permanent,
                tokenInvalid = tokenInvalid,
                error = e.errorCode.name,
                outageSignal = outageSignalOf(e),
            )
        } catch (e: Exception) {
            log.error("FCM unexpected error", e)
            SendResult(ok = false, permanent = false, error = e.message)
        }
    }

    // Whether the failure says the service is down, or only that this device or credential was refused.
    private fun outageSignalOf(e: FirebaseMessagingException): OutageSignal = when (e.messagingErrorCode) {
        MessagingErrorCode.UNREGISTERED,
        MessagingErrorCode.INVALID_ARGUMENT,
        MessagingErrorCode.SENDER_ID_MISMATCH,
        -> OutageSignal.RESPONDED
        // Only the APNs or web push credential is wrong; other platforms still receive.
        MessagingErrorCode.THIRD_PARTY_AUTH_ERROR -> OutageSignal.IGNORED
        MessagingErrorCode.QUOTA_EXCEEDED,
        MessagingErrorCode.UNAVAILABLE,
        MessagingErrorCode.INTERNAL,
        -> OutageSignal.UNAVAILABLE
        null ->
            if (e.errorCode.name == ERROR_INVALID_ARGUMENT) OutageSignal.RESPONDED else OutageSignal.UNAVAILABLE
    }

    private companion object {
        const val ERROR_INVALID_ARGUMENT = "INVALID_ARGUMENT"
    }
}
