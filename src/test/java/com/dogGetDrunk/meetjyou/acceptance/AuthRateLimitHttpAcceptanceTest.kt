package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.auth.social.SocialPrincipal
import com.dogGetDrunk.meetjyou.auth.social.SocialToken
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifier
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifierRegistry
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class AuthRateLimitHttpAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var userRepository: UserRepository

    @MockBean
    private lateinit var socialVerifierRegistry: SocialVerifierRegistry

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val ipSequence = AtomicInteger(INITIAL_IP_OCTET)
    private val verifierCalls = AtomicInteger(0)

    private fun nextIp(): String = "203.0.113.${ipSequence.getAndIncrement()}"

    private fun stubVerifier(subject: String) {
        val verifier = object : SocialVerifier {
            override fun verifyAndExtract(token: SocialToken, nonce: String?): SocialPrincipal {
                verifierCalls.incrementAndGet()
                return SocialPrincipal(AuthProvider.KAKAO, subject, email = null)
            }
        }
        given(socialVerifierRegistry.get(AuthProvider.KAKAO)).willReturn(verifier)
    }

    private fun createUserWithToken(): Pair<User, String> {
        val suffix = UUID.randomUUID().toString().take(NICK_SUFFIX_LEN)
        val user = userRepository.save(
            User(
                email = null,
                nickname = "rl$suffix",
                authProvider = AuthProvider.KAKAO,
                externalId = "rl-$suffix",
            ),
        )
        return user to jwtProvider.generateAccessToken(user.uuid, Role.USER)
    }

    private fun callRaw(
        method: HttpMethod,
        rawPath: String,
        ip: String,
        body: String? = null,
        token: String? = null,
    ): ResponseEntity<String> {
        val headers = HttpHeaders().apply {
            contentType = MediaType.APPLICATION_JSON
            set("X-Forwarded-For", ip)
            if (token != null) setBearerAuth(token)
        }
        return restTemplate.exchange(
            URI.create("http://localhost:$port$rawPath"),
            method,
            HttpEntity(body, headers),
            String::class.java,
        )
    }

    private fun assertRateLimited(response: ResponseEntity<String>) {
        response.statusCode.value() shouldBe HTTP_TOO_MANY_REQUESTS
        val json = objectMapper.readTree(response.body)
        json.get("errorCode").asText() shouldBe ErrorCode.RATE_LIMIT_EXCEEDED.name
    }

    init {
        extensions(SpringExtension())

        given("AC1: existing auth and internal rate-limited routes over HTTP") {
            EXISTING_HTTP_LIMITS.forEach { (path, limit, body) ->
                `when`("one IP calls $path past its limit of $limit") {
                    then("AC1: the first $limit requests are not 429 or 5xx and the next is 429 RATE_LIMIT_EXCEEDED") {
                        val ip = nextIp()
                        repeat(limit) {
                            val res = callRaw(HttpMethod.POST, path, ip, body)
                            withClue("$path request #${it + 1}") {
                                res.statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                                res.statusCode.value() shouldBeLessThan HTTP_SERVER_ERROR
                            }
                        }
                        assertRateLimited(callRaw(HttpMethod.POST, path, ip, body))
                    }
                }
            }
        }

        given("AC2: equivalent path and method forms over HTTP") {
            `when`("plain and percent-encoded login paths are mixed from one IP") {
                then("AC2: they share the 5-per-minute bucket and the 6th returns 429") {
                    val ip = nextIp()
                    repeat(3) {
                        val res = callRaw(HttpMethod.POST, LOGIN_PATH, ip, EMPTY_JSON)
                        res.statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                    }
                    repeat(2) {
                        val res = callRaw(HttpMethod.POST, LOGIN_ENCODED_PATH, ip, EMPTY_JSON)
                        res.statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                    }
                    assertRateLimited(callRaw(HttpMethod.POST, LOGIN_ENCODED_PATH, ip, EMPTY_JSON))
                }
            }

            `when`("POST and GET hit the login route from one IP") {
                then("AC2: they share the 5-per-minute bucket and the 6th returns 429") {
                    val ip = nextIp()
                    repeat(3) {
                        callRaw(HttpMethod.POST, LOGIN_PATH, ip, EMPTY_JSON)
                            .statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                    }
                    repeat(2) {
                        callRaw(HttpMethod.GET, LOGIN_PATH, ip)
                            .statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                    }
                    assertRateLimited(callRaw(HttpMethod.POST, LOGIN_PATH, ip, EMPTY_JSON))
                }
            }

            `when`("a trailing slash is appended to login") {
                then("AC2: it does not share the login bucket") {
                    val ip = nextIp()
                    repeat(LIMIT_FIVE + 1) {
                        callRaw(HttpMethod.POST, "$LOGIN_PATH/", ip, EMPTY_JSON)
                            .statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                    }
                }
            }
        }

        given("AC3: POST /api/v1/users/me/social-accounts over HTTP") {
            `when`("an unauthenticated IP sends 6 POST requests in one minute") {
                then("AC3: the first 5 return 401 and the 6th returns 429 without calling the social verifier") {
                    val ip = nextIp()
                    val before = verifierCalls.get()
                    stubVerifier("unauth-${UUID.randomUUID()}")

                    repeat(LIMIT_FIVE) {
                        val res = callRaw(HttpMethod.POST, SOCIAL_LINK_PATH, ip, LINK_JSON)
                        res.statusCode.value() shouldBe HTTP_UNAUTHORIZED
                    }
                    val blocked = callRaw(HttpMethod.POST, SOCIAL_LINK_PATH, ip, LINK_JSON)

                    assertRateLimited(blocked)
                    verifierCalls.get() shouldBe before
                }
            }

            `when`("an authenticated IP sends 6 POST requests in one minute") {
                then("AC3: the first 5 reach the verifier and the 6th returns 429 without calling it") {
                    val ip = nextIp()
                    val (_, token) = createUserWithToken()
                    val before = verifierCalls.get()
                    stubVerifier("auth-${UUID.randomUUID()}")

                    repeat(LIMIT_FIVE) {
                        val res = callRaw(HttpMethod.POST, SOCIAL_LINK_PATH, ip, LINK_JSON, token)
                        res.statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                        res.statusCode.value() shouldBeLessThan HTTP_SERVER_ERROR
                    }
                    val blocked = callRaw(HttpMethod.POST, SOCIAL_LINK_PATH, ip, LINK_JSON, token)

                    assertRateLimited(blocked)
                    (verifierCalls.get() - before) shouldBe LIMIT_FIVE
                }
            }
        }

        given("AC4: social-link rate limit exhausted on one IP") {
            `when`("login, list linked accounts, unlink, and link from another IP are called") {
                then("AC4: none of them returns 429") {
                    val exhaustedIp = nextIp()
                    val otherIp = nextIp()
                    val (_, token) = createUserWithToken()
                    stubVerifier("iso-${UUID.randomUUID()}")

                    repeat(LIMIT_FIVE) { callRaw(HttpMethod.POST, SOCIAL_LINK_PATH, exhaustedIp, LINK_JSON, token) }
                    assertRateLimited(callRaw(HttpMethod.POST, SOCIAL_LINK_PATH, exhaustedIp, LINK_JSON, token))

                    val loginRes = callRaw(HttpMethod.POST, LOGIN_PATH, exhaustedIp, EMPTY_JSON)
                    val listRes = callRaw(HttpMethod.GET, SOCIAL_LINK_PATH, exhaustedIp, token = token)
                    val unlinkRes = callRaw(HttpMethod.DELETE, "$SOCIAL_LINK_PATH/KAKAO", exhaustedIp, token = token)
                    val otherIpLinkRes = callRaw(HttpMethod.POST, SOCIAL_LINK_PATH, otherIp, LINK_JSON, token)

                    loginRes.statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                    listRes.statusCode.value() shouldBe HTTP_OK
                    unlinkRes.statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                    otherIpLinkRes.statusCode.value() shouldNotBe HTTP_TOO_MANY_REQUESTS
                    otherIpLinkRes.statusCode.value() shouldBeLessThan HTTP_SERVER_ERROR
                }
            }
        }
    }

    private companion object {
        const val INITIAL_IP_OCTET = 50
        const val NICK_SUFFIX_LEN = 8
        const val LIMIT_FIVE = 5
        const val LIMIT_TEN = 10
        const val HTTP_OK = 200
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val HTTP_SERVER_ERROR = 500
        const val EMPTY_JSON = "{}"
        const val LINK_JSON = """{"authProvider":"KAKAO","accessToken":"tok"}"""
        const val LOGIN_PATH = "/api/v1/auth/login"
        const val LOGIN_ENCODED_PATH = "/api/v1/auth/%6cogin"
        const val SOCIAL_LINK_PATH = "/api/v1/users/me/social-accounts"

        val EXISTING_HTTP_LIMITS = listOf(
            Triple("/api/v1/auth/registration", LIMIT_FIVE, EMPTY_JSON),
            Triple("/api/v1/auth/login", LIMIT_FIVE, EMPTY_JSON),
            Triple("/api/v1/internal/load-test-token", LIMIT_FIVE, EMPTY_JSON),
            Triple("/api/v1/internal/load-test-tokens", LIMIT_FIVE, """{"count":1}"""),
            Triple("/api/v1/auth/nonce", LIMIT_TEN, EMPTY_JSON),
            Triple("/api/v1/auth/refresh", LIMIT_TEN, EMPTY_JSON),
        )
    }
}
