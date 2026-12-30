package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.sender.FcmNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.google.firebase.ErrorCode
import com.google.firebase.FirebaseException
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingException
import com.google.firebase.messaging.Message
import com.google.firebase.messaging.MessagingErrorCode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic

class PushOutageSignalAcceptanceTest : BehaviorSpec() {
    private val messaging = mockk<FirebaseMessaging>()
    private val sut = FcmNotificationSender()

    private fun fcmException(base: ErrorCode, messagingCode: MessagingErrorCode?): FirebaseMessagingException {
        val factory = FirebaseMessagingException::class.java.getDeclaredMethod(
            FACTORY_METHOD,
            FirebaseException::class.java,
            MessagingErrorCode::class.java,
        )
        factory.isAccessible = true
        return factory.invoke(null, FirebaseException(base, ERROR_MESSAGE, null), messagingCode)
            as FirebaseMessagingException
    }

    private fun send(): SendResult = sut.send(TOKEN, TITLE, BODY, emptyMap())

    private fun assertResult(
        result: SendResult,
        permanent: Boolean,
        tokenInvalid: Boolean,
        signal: OutageSignal,
    ) {
        result.ok shouldBe false
        result.permanent shouldBe permanent
        result.tokenInvalid shouldBe tokenInvalid
        result.outageSignal shouldBe signal
    }

    init {
        beforeSpec {
            mockkStatic(FirebaseMessaging::class)
            every { FirebaseMessaging.getInstance() } returns messaging
        }
        afterSpec { unmockkStatic(FirebaseMessaging::class) }

        given("AC4 device-level rejections from FCM") {
            `when`("UNREGISTERED is returned") {
                then("maps to RESPONDED with permanent and tokenInvalid true") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.NOT_FOUND, MessagingErrorCode.UNREGISTERED)
                    assertResult(send(), permanent = true, tokenInvalid = true, signal = OutageSignal.RESPONDED)
                }
            }
            `when`("INVALID_ARGUMENT messaging error is returned") {
                then("maps to RESPONDED with permanent true and tokenInvalid false") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.INVALID_ARGUMENT, MessagingErrorCode.INVALID_ARGUMENT)
                    assertResult(send(), permanent = true, tokenInvalid = false, signal = OutageSignal.RESPONDED)
                }
            }
            `when`("SENDER_ID_MISMATCH is returned") {
                then("maps to RESPONDED while staying retryable") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.PERMISSION_DENIED, MessagingErrorCode.SENDER_ID_MISMATCH)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.RESPONDED)
                }
            }
            `when`("platform INVALID_ARGUMENT without messaging code is returned") {
                then("maps to RESPONDED with permanent true and tokenInvalid false") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.INVALID_ARGUMENT, null)
                    assertResult(send(), permanent = true, tokenInvalid = false, signal = OutageSignal.RESPONDED)
                }
            }
        }

        given("AC5 platform-specific auth errors from FCM") {
            `when`("THIRD_PARTY_AUTH_ERROR is returned") {
                then("maps to IGNORED without marking permanent or tokenInvalid") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.UNAUTHENTICATED, MessagingErrorCode.THIRD_PARTY_AUTH_ERROR)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.IGNORED)
                }
            }
        }

        given("AC7 transient and quota errors from FCM") {
            `when`("QUOTA_EXCEEDED is returned") {
                then("maps to UNAVAILABLE and stays retryable") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.RESOURCE_EXHAUSTED, MessagingErrorCode.QUOTA_EXCEEDED)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
            `when`("UNAVAILABLE is returned") {
                then("maps to UNAVAILABLE") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.UNAVAILABLE, MessagingErrorCode.UNAVAILABLE)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
            `when`("INTERNAL is returned") {
                then("maps to UNAVAILABLE") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.INTERNAL, MessagingErrorCode.INTERNAL)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
            `when`("no messaging code with non-INVALID_ARGUMENT base error is returned") {
                then("maps to UNAVAILABLE") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.NOT_FOUND, null)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
            `when`("a non-Firebase exception is thrown") {
                then("maps to UNAVAILABLE") {
                    every { messaging.send(any<Message>()) } throws IllegalStateException(BOOM)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
        }

        given("SendResult defaults and PushDeliveryProperties defaults") {
            `when`("SendResult omits outageSignal") {
                then("derives RESPONDED for ok, permanent, or tokenInvalid and UNAVAILABLE otherwise") {
                    SendResult(ok = true).outageSignal shouldBe OutageSignal.RESPONDED
                    SendResult(ok = false, permanent = true).outageSignal shouldBe OutageSignal.RESPONDED
                    SendResult(ok = false, tokenInvalid = true).outageSignal shouldBe OutageSignal.RESPONDED
                    SendResult(ok = false).outageSignal shouldBe OutageSignal.UNAVAILABLE
                }
            }
            `when`("PushDeliveryProperties uses default values") {
                then("matches the settled configuration defaults") {
                    val props = PushDeliveryProperties()
                    props.outageBatchFailures shouldBe DEFAULT_BATCH_FAILURES
                    props.outageMinFailures shouldBe DEFAULT_MIN_FAILURES
                    props.outageMinDurationSeconds shouldBe DEFAULT_MIN_DURATION_SECONDS
                    props.outageProbeIntervalSeconds shouldBe DEFAULT_PROBE_INTERVAL_SECONDS
                    props.chatTtlSeconds shouldBe DEFAULT_CHAT_TTL_SECONDS
                    props.defaultTtlSeconds shouldBe DEFAULT_TTL_SECONDS
                    props.maxActiveTokensPerUser shouldBe DEFAULT_MAX_TOKENS
                }
            }
        }
    }

    private companion object {
        const val TOKEN = "token-abcdefghij"
        const val TITLE = "title"
        const val BODY = "body"
        const val ERROR_MESSAGE = "fcm error"
        const val BOOM = "boom"
        const val FACTORY_METHOD = "withMessagingErrorCode"
        const val DEFAULT_BATCH_FAILURES = 20
        const val DEFAULT_MIN_FAILURES = 3
        const val DEFAULT_MIN_DURATION_SECONDS = 60L
        const val DEFAULT_PROBE_INTERVAL_SECONDS = 60L
        const val DEFAULT_CHAT_TTL_SECONDS = 3600L
        const val DEFAULT_TTL_SECONDS = 86400L
        const val DEFAULT_MAX_TOKENS = 10
    }
}
