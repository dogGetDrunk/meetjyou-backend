package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.filter.AuthRateLimitFilter
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import io.kotest.assertions.withClue
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import jakarta.servlet.FilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse

class AuthRateLimitFilterAcceptanceTest : BehaviorSpec() {

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private class FilterHarness {
        private val filter = AuthRateLimitFilter(ObjectMapper().registerKotlinModule())
        var passed: Int = 0
            private set
        private val chain = FilterChain { _, _ -> passed++ }

        fun send(
            method: String,
            requestUri: String,
            remoteAddr: String = CLIENT_IP,
            contextPath: String = "",
        ): MockHttpServletResponse {
            val request = MockHttpServletRequest(method, requestUri).apply {
                this.remoteAddr = remoteAddr
                this.contextPath = contextPath
            }
            val response = MockHttpServletResponse()
            filter.doFilter(request, response, chain)
            return response
        }
    }

    private fun assertRateLimited(response: MockHttpServletResponse) {
        response.status shouldBe HTTP_TOO_MANY_REQUESTS
        val body = ObjectMapper().readTree(response.contentAsString)
        body.get("status").asInt() shouldBe HTTP_TOO_MANY_REQUESTS
        body.get("errorCode").asText() shouldBe ErrorCode.RATE_LIMIT_EXCEEDED.name
    }

    init {
        given("AC1: the six existing auth and internal rate-limited paths") {
            EXISTING_LIMITS.forEach { (path, limit) ->
                `when`("a single IP calls $path more than $limit times within one minute") {
                    then("AC1: the first $limit requests pass and the next returns 429 RATE_LIMIT_EXCEEDED") {
                        val harness = FilterHarness()

                        repeat(limit) {
                            val res = harness.send(METHOD_POST, path)
                            withClue("$path request #${it + 1}") { res.status shouldBe HTTP_OK }
                        }
                        val blocked = harness.send(METHOD_POST, path)

                        harness.passed shouldBe limit
                        assertRateLimited(blocked)
                    }
                }
            }
        }

        given("AC2: requests routed to the same handler through equivalent paths or methods") {
            `when`("plain path and semicolon path-parameter requests share an IP") {
                then("AC2: they share the same 5-per-minute bucket") {
                    val harness = FilterHarness()

                    repeat(FIRST_PART) {
                        harness.send(METHOD_POST, LOGIN_PATH).status shouldBe HTTP_OK
                    }
                    repeat(SECOND_PART) {
                        harness.send(METHOD_POST, "$LOGIN_PATH;jsessionid=abc").status shouldBe HTTP_OK
                    }
                    val blocked = harness.send(METHOD_POST, LOGIN_PATH)

                    harness.passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("plain path and percent-encoded segment requests share an IP") {
                then("AC2: they share the same 5-per-minute bucket") {
                    val harness = FilterHarness()

                    repeat(FIRST_PART) {
                        harness.send(METHOD_POST, LOGIN_PATH).status shouldBe HTTP_OK
                    }
                    repeat(SECOND_PART) {
                        harness.send(METHOD_POST, LOGIN_ENCODED_PATH).status shouldBe HTTP_OK
                    }
                    val blocked = harness.send(METHOD_POST, LOGIN_ENCODED_PATH)

                    harness.passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("GET and POST hit an existing rate-limited path from the same IP") {
                then("AC2: they share the same bucket regardless of HTTP method") {
                    val harness = FilterHarness()

                    repeat(FIRST_PART) {
                        harness.send(METHOD_POST, LOGIN_PATH).status shouldBe HTTP_OK
                    }
                    repeat(SECOND_PART) {
                        harness.send(METHOD_GET, LOGIN_PATH).status shouldBe HTTP_OK
                    }
                    val blocked = harness.send(METHOD_POST, LOGIN_PATH)

                    harness.passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("requests arrive with a non-empty contextPath") {
                then("AC2: matching strips contextPath and combines plain and encoded variants") {
                    val harness = FilterHarness()

                    repeat(FIRST_PART) {
                        val res = harness.send(METHOD_POST, "$CONTEXT_PATH$LOGIN_PATH", contextPath = CONTEXT_PATH)
                        res.status shouldBe HTTP_OK
                    }
                    repeat(SECOND_PART) {
                        val uri = "$CONTEXT_PATH$LOGIN_ENCODED_PATH"
                        harness.send(METHOD_POST, uri, contextPath = CONTEXT_PATH).status shouldBe HTTP_OK
                    }
                    val blocked = harness.send(METHOD_POST, "$CONTEXT_PATH$LOGIN_PATH", contextPath = CONTEXT_PATH)

                    harness.passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("social account link requests mix plain, percent-encoded and path-parameter forms") {
                then("AC2: they share one 5-per-minute bucket") {
                    val harness = FilterHarness()

                    repeat(SECOND_PART) {
                        harness.send(METHOD_POST, SOCIAL_LINK_PATH).status shouldBe HTTP_OK
                    }
                    repeat(SECOND_PART) {
                        harness.send(METHOD_POST, SOCIAL_LINK_ENCODED_PATH).status shouldBe HTTP_OK
                    }
                    harness.send(METHOD_POST, "$SOCIAL_LINK_PATH;v=1").status shouldBe HTTP_OK
                    val blocked = harness.send(METHOD_POST, SOCIAL_LINK_PATH)

                    harness.passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("a request carries a trailing slash") {
                then("AC2: it is treated as a different path and does not share the bucket") {
                    val harness = FilterHarness()

                    repeat(LIMIT_FIVE + 1) {
                        harness.send(METHOD_POST, "$LOGIN_PATH/").status shouldBe HTTP_OK
                    }
                    repeat(LIMIT_FIVE) {
                        harness.send(METHOD_POST, LOGIN_PATH).status shouldBe HTTP_OK
                    }

                    harness.passed shouldBe (LIMIT_FIVE * 2 + 1)
                }
            }
        }

        given("AC3: POST social account link requests from one IP") {
            `when`("the same IP sends 6 POST requests in one minute") {
                then("AC3: 5 pass and the 6th returns 429 RATE_LIMIT_EXCEEDED without invoking the chain") {
                    val harness = FilterHarness()

                    repeat(LIMIT_FIVE) {
                        harness.send(METHOD_POST, SOCIAL_LINK_PATH).status shouldBe HTTP_OK
                    }
                    val blocked = harness.send(METHOD_POST, SOCIAL_LINK_PATH)

                    harness.passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }
        }

        given("AC4: social account link quota is exhausted for one IP") {
            `when`("other routes or another IP are called") {
                then("AC4: login, GET social accounts, DELETE unlink, and link from another IP all pass") {
                    val harness = FilterHarness()

                    repeat(LIMIT_FIVE) { harness.send(METHOD_POST, SOCIAL_LINK_PATH) }
                    assertRateLimited(harness.send(METHOD_POST, SOCIAL_LINK_PATH))

                    harness.send(METHOD_POST, LOGIN_PATH).status shouldBe HTTP_OK
                    harness.send(METHOD_GET, SOCIAL_LINK_PATH).status shouldBe HTTP_OK
                    harness.send(METHOD_DELETE, "$SOCIAL_LINK_PATH/KAKAO").status shouldBe HTTP_OK
                    harness.send(METHOD_POST, SOCIAL_LINK_PATH, OTHER_IP).status shouldBe HTTP_OK

                    harness.passed shouldBe LIMIT_FIVE + FOUR_ISOLATED_CALLS
                }
            }

            `when`("GET and DELETE on social accounts are called repeatedly") {
                then("AC4: they do not consume the POST social-link bucket") {
                    val harness = FilterHarness()

                    repeat(LIMIT_TEN) {
                        harness.send(METHOD_GET, SOCIAL_LINK_PATH).status shouldBe HTTP_OK
                        harness.send(METHOD_DELETE, "$SOCIAL_LINK_PATH/KAKAO").status shouldBe HTTP_OK
                    }
                    repeat(LIMIT_FIVE) {
                        harness.send(METHOD_POST, SOCIAL_LINK_PATH).status shouldBe HTTP_OK
                    }

                    harness.passed shouldBe (LIMIT_TEN * 2 + LIMIT_FIVE)
                }
            }
        }

        given("AC5: an exhausted nonce bucket (10 per minute greedy refill)") {
            `when`("more than one refill interval (6 s) passes") {
                then("AC5: a subsequent request is allowed again") {
                    val harness = FilterHarness()

                    repeat(LIMIT_TEN) {
                        harness.send(METHOD_POST, NONCE_PATH).status shouldBe HTTP_OK
                    }
                    assertRateLimited(harness.send(METHOD_POST, NONCE_PATH))

                    Thread.sleep(NONCE_REFILL_WAIT_MS)
                    val afterRefill = harness.send(METHOD_POST, NONCE_PATH)

                    afterRefill.status shouldBe HTTP_OK
                    harness.passed shouldBe LIMIT_TEN + 1
                }
            }
        }
    }

    private companion object {
        const val METHOD_POST = "POST"
        const val METHOD_GET = "GET"
        const val METHOD_DELETE = "DELETE"
        const val CLIENT_IP = "203.0.113.10"
        const val OTHER_IP = "203.0.113.11"
        const val CONTEXT_PATH = "/app"
        const val LOGIN_PATH = "/api/v1/auth/login"
        const val LOGIN_ENCODED_PATH = "/api/v1/auth/%6cogin"
        const val NONCE_PATH = "/api/v1/auth/nonce"
        const val SOCIAL_LINK_PATH = "/api/v1/users/me/social-accounts"
        const val SOCIAL_LINK_ENCODED_PATH = "/api/v1/users/me/%73ocial-accounts"
        const val FIRST_PART = 3
        const val SECOND_PART = 2
        const val LIMIT_FIVE = 5
        const val LIMIT_TEN = 10
        const val FOUR_ISOLATED_CALLS = 4
        const val HTTP_OK = 200
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val NONCE_REFILL_WAIT_MS = 6_500L

        val EXISTING_LIMITS = listOf(
            "/api/v1/auth/registration" to LIMIT_FIVE,
            "/api/v1/auth/login" to LIMIT_FIVE,
            "/api/v1/internal/load-test-token" to LIMIT_FIVE,
            "/api/v1/internal/load-test-tokens" to LIMIT_FIVE,
            "/api/v1/auth/nonce" to LIMIT_TEN,
            "/api/v1/auth/refresh" to LIMIT_TEN,
        )
    }
}
