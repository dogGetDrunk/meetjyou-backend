package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.config.property.WebSocketProperties
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import java.time.Duration

class ChatFrameGuardConfigAcceptanceTest : BehaviorSpec({

    val contextRunner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesTestConfig::class.java)

    given("AC16 default WebSocketProperties") {
        `when`("no app.websocket limit properties are provided") {
            then("constructor defaults match 10s, 10/s, burst 20, and 10 subscriptions") {
                val props = WebSocketProperties()
                props.connectTimeout shouldBe Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS)
                props.sendRatePerSecond shouldBe DEFAULT_RATE
                props.sendBurst shouldBe DEFAULT_BURST
                props.maxSubscriptions shouldBe DEFAULT_MAX_SUBS
            }

            then("Spring binding without properties yields the same defaults") {
                contextRunner.run { context ->
                    context.startupFailure.shouldBeNull()
                    val props = context.getBean(WebSocketProperties::class.java)
                    props.connectTimeout shouldBe Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS)
                    props.sendRatePerSecond shouldBe DEFAULT_RATE
                    props.sendBurst shouldBe DEFAULT_BURST
                    props.maxSubscriptions shouldBe DEFAULT_MAX_SUBS
                }
            }
        }
    }

    given("AC16 positive minimum boundary configuration") {
        `when`("all four properties are set to their smallest valid positive values") {
            then("context starts cleanly and binds exact values") {
                contextRunner
                    .withPropertyValues(
                        "app.websocket.connect-timeout=1ms",
                        "app.websocket.send-rate-per-second=1",
                        "app.websocket.send-burst=1",
                        "app.websocket.max-subscriptions=1",
                    )
                    .run { context ->
                        context.startupFailure.shouldBeNull()
                        val props = context.getBean(WebSocketProperties::class.java)
                        props.connectTimeout shouldBe Duration.ofMillis(1L)
                        props.sendRatePerSecond shouldBe 1L
                        props.sendBurst shouldBe 1L
                        props.maxSubscriptions shouldBe 1
                    }
            }
        }
    }

    given("AC16 invalid zero and negative property values") {
        val invalidValues = listOf(
            "app.websocket.connect-timeout=0s",
            "app.websocket.connect-timeout=-1s",
            "app.websocket.send-rate-per-second=0",
            "app.websocket.send-rate-per-second=-1",
            "app.websocket.send-burst=0",
            "app.websocket.send-burst=-1",
            "app.websocket.max-subscriptions=0",
            "app.websocket.max-subscriptions=-1",
        )
        invalidValues.forEach { property ->
            `when`("$property is configured") {
                then("context startup fails") {
                    contextRunner.withPropertyValues(property).run { context ->
                        context.startupFailure.shouldNotBeNull()
                    }
                }
            }
        }
    }

    given("AC16 new chat ErrorCode entries") {
        `when`("CHAT_COMMAND_NOT_ALLOWED is inspected") {
            then("status is 400 and message matches spec") {
                ErrorCode.CHAT_COMMAND_NOT_ALLOWED.status shouldBe HttpStatus.BAD_REQUEST
                ErrorCode.CHAT_COMMAND_NOT_ALLOWED.message shouldBe "Chat command is not allowed"
            }
        }

        `when`("CHAT_SUBSCRIPTION_LIMIT_EXCEEDED is inspected") {
            then("status is 409 and message matches spec") {
                ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED.status shouldBe HttpStatus.CONFLICT
                ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED.message shouldBe "Too many subscriptions on this connection"
            }
        }
    }
}) {
    @Configuration
    @EnableConfigurationProperties(WebSocketProperties::class)
    class PropertiesTestConfig

    private companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 10L
        const val DEFAULT_RATE = 10L
        const val DEFAULT_BURST = 20L
        const val DEFAULT_MAX_SUBS = 10
    }
}
