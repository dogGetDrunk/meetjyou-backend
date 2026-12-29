package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.GlobalExceptionHandler
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.hibernate.query.sqm.PathElementException
import org.springframework.dao.InvalidDataAccessApiUsageException
import org.springframework.data.mapping.PropertyReferenceException
import org.springframework.data.util.TypeInformation
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockHttpServletRequest

class ServerDefaultSortErrorAcceptanceTest : BehaviorSpec({

    val discordAlertService = mockk<DiscordAlertService>(relaxed = true)
    val handler = GlobalExceptionHandler(discordAlertService)

    given("AC13: a request carries no sort parameter and server-defined sorting fails") {
        `when`("PropertyReferenceException occurs") {
            then("AC13: responds 500 INTERNAL_SERVER_ERROR and sends one operational alert") {
                clearMocks(discordAlertService)
                val request = MockHttpServletRequest("GET", "/api/v1/notices")
                val exception = PropertyReferenceException(
                    "broken",
                    TypeInformation.of(String::class.java),
                    emptyList(),
                )

                val response = handler.handlePropertyReference(exception, request)

                response.statusCode shouldBe HttpStatus.INTERNAL_SERVER_ERROR
                response.body?.errorCode shouldBe ErrorCode.INTERNAL_SERVER_ERROR.name
                verify(exactly = 1) {
                    discordAlertService.sendAlert(any(), HTTP_SERVER_ERROR, any(), any(), any())
                }
            }
        }

        `when`("InvalidDataAccessApiUsageException wraps a PathElementException") {
            then("AC13: responds 500 INTERNAL_SERVER_ERROR and sends one operational alert") {
                clearMocks(discordAlertService)
                val request = MockHttpServletRequest("GET", "/api/v1/posts")
                val cause = PathElementException("Could not resolve attribute 'broken' of 'Post'")
                val exception = InvalidDataAccessApiUsageException(
                    "could not resolve attribute",
                    IllegalArgumentException(cause),
                )

                val response = handler.handleInvalidDataAccessApiUsage(exception, request)

                response.statusCode shouldBe HttpStatus.INTERNAL_SERVER_ERROR
                response.body?.errorCode shouldBe ErrorCode.INTERNAL_SERVER_ERROR.name
                verify(exactly = 1) {
                    discordAlertService.sendAlert(any(), HTTP_SERVER_ERROR, any(), any(), any())
                }
            }
        }
    }
}) {
    private companion object {
        const val HTTP_SERVER_ERROR = 500
    }
}
