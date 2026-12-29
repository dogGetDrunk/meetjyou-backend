## Technique tables

### Equivalence partitioning

| Case | Input / state dimension | Valid partitions | Invalid / rejected partitions |
|---|---|---|---|
| AC1 | Existing auth & internal route path | 6 rate-limited paths (`registration`, `login`, `load-test-token`, `load-test-tokens` at 5/min; `nonce`, `refresh` at 10/min) within limit | Same paths beyond limit -> 429 `RATE_LIMIT_EXCEEDED` |
| AC2 | Request path/method equivalence for a limited route | Plain path, percent-encoded segment, `;param` path parameter, non-empty `contextPath` + route, any HTTP method on existing 6 paths (all share one bucket) | Trailing-slash variant (distinct MVC path, separate bucket) |
| AC3 | `POST /api/v1/users/me/social-accounts` auth & count | Authenticated within 5/min (reaches verifier); unauthenticated within 5/min (401, still counted) | 6th+ request in window (authenticated or unauthenticated) -> 429 `RATE_LIMIT_EXCEEDED`, verifier not called |
| AC4 | Route, method, and client IP isolation | Same IP on login / `GET` social accounts / `DELETE` unlink; different IP on `POST` social link (all unaffected by exhausted link bucket) | Exhausted IP repeating `POST` social link -> 429 |
| AC5 | Elapsed time after bucket exhaustion | At least one greedy refill interval elapsed (`> 6s` for 10/min nonce) -> allowed again | Immediately after exhaustion -> 429 |
| AC6 | `sort` absence vs explicit default | Absent `sort`, explicit default `sort` matching each of the 20 lists (same 200 order) | N/A |
| AC7 | App default post list requests | `GET /posts?sort=createdAt,DESC`, `GET /posts/author/{uuid}?sort=createdAt,DESC` -> 200 newest first | N/A |
| AC8 | Allowed sort property & direction | Every allowed property from the 20-list spec table in `ASC` and `DESC` (notices stay newest first regardless of direction) | N/A |
| AC9 | Real entity properties outside allowlist | N/A | Disallowed own fields and associated entity fields across all 20 lists -> 400 `INVALID_INPUT_VALUE` (`values: ["sort"]`), no operational alert |
| AC10 | Non-existent & multi-property `sort` | Multiple allowed properties repeated or comma-listed -> 200 | Non-existent own/nested field; mixed allowed + disallowed; named sort (`views`) combined with another sort -> 400 `INVALID_INPUT_VALUE` (`values: ["sort"]`) |
| AC11 | Malformed `sort` syntax | N/A | Space or punctuation in property name, unknown direction/last token, `ignorecase` modifier -> 400 `INVALID_INPUT_VALUE` (`values: ["sort"]`), no operational alert |
| AC12 | Empty `sort` value | `sort=` -> 200 with list's default order | N/A |
| AC13 | Server-defined sort failure with no client `sort` | N/A | `PropertyReferenceException` or `InvalidDataAccessApiUsageException` wrapping `PathElementException` with no `sort` param -> 500 `INTERNAL_SERVER_ERROR` + 1 operational alert |
| AC14 | Production `max-page-size` config & value | `size=100` on 105 items -> 200, `size=100`, 100 items; default YAML doc sets `100`, no override in other docs or non-secret profiles | N/A |
| AC15 | Over-limit `size` under production cap 100 | `size=101` (pages 0 & 1 over 101 distinct timestamps) and `size=2000` -> 200 clamped to `size=100`, page 1 holds 1 oldest item | N/A |
| AC16 | Small, zero, negative, non-numeric, absent `size` | `size=1` -> 1 item; `size=0`, `size=-1`, `size=abc`, absent -> list default (10 for `/posts`, 20 for `/notices`) | N/A |
| AC17 | Test profile `max-page-size` override | `test` profile & `dockerTest` YAML set `max-page-size: 2000`; `GET /posts?size=2000` returns `size=2000` | N/A |

### Boundary value analysis

| Case | Dimension | Below / min | Valid boundary | Above / max |
|---|---|---|---|---|
| AC1, AC3 | Requests per minute per IP+pattern | 1 (allowed) | 5 (5/min routes & social link), 10 (nonce & refresh) | 6 (5/min routes & social link -> 429), 11 (nonce & refresh -> 429) |
| AC5 | Greedy refill interval (10/min nonce) | 0 ms after 10th call (429) | `> 6 s` (`6_500 ms`) -> 1 token refilled (200) | N/A |
| AC14, AC15, AC16 | Page `size` (production cap 100) | `-1`, `0`, non-numeric, absent (default 10 or 20) | `1` (1 item), `100` (100 items) | `101` (clamped to 100, remainder 1 on page 1), `2000` (clamped to 100) |
| AC17 | Page `size` (test profile cap 2000) | N/A | `2000` (response `size` 2000) | N/A |

### Decision table testing

| Case | Conditions | Outcome |
|---|---|---|
| AC3 | `POST /api/v1/users/me/social-accounts`, unauthenticated, count 1..5 / 6 | Count 1..5 -> 401, verifier not called; count 6 -> 429 `RATE_LIMIT_EXCEEDED`, verifier not called |
| AC3 | `POST /api/v1/users/me/social-accounts`, authenticated, count 1..5 / 6 | Count 1..5 -> non-429 and `< 500`, verifier called 5 times total; count 6 -> 429 `RATE_LIMIT_EXCEEDED`, verifier not called |
| AC4 | Social link bucket exhausted on IP A, then: login on A / `GET` social accounts on A / `DELETE` unlink on A / `POST` link on IP B | None return 429 |
| AC10 | Client `sort`: all allowed (repeated or comma-listed) / contains disallowed or unknown / named `views` + another sort | 200 / 400 `INVALID_INPUT_VALUE` (`sort`) / 400 `INVALID_INPUT_VALUE` |
| AC13 | Sort resolution exception with `sort` param absent | 500 `INTERNAL_SERVER_ERROR` + operational Discord alert |

### State transition testing

| Case | Start state | Event | Expected next state / outcome | Forbidden transition |
|---|---|---|---|---|
| AC1, AC3 | Bucket available (tokens > 0) | Request matching `(IP, pattern)` | Tokens decremented by 1; request forwarded (chain / auth / verifier) | Must not bypass counting via encoding, `;param`, contextPath, HTTP method (existing 6), or unauthenticated status (AC3) |
| AC1, AC3 | Bucket exhausted (tokens = 0) | Request matching `(IP, pattern)` within window | Stays exhausted; 429 `RATE_LIMIT_EXCEEDED`; chain / verifier skipped | Must not invoke filter chain or `SocialVerifier` |
| AC5 | Nonce bucket exhausted (tokens = 0) | `> 6 s` elapses, then request sent | Token refilled greedily; request passes (200) | Must not stay permanently blocked after refill interval |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/AuthRateLimitHttpAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4
```kotlin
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
```

## Questions
None.
