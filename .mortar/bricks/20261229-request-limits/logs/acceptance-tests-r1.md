## Technique tables

### Equivalence partitioning

| Area / Cases | Parameter / Input | Valid partitions | Invalid partitions |
|---|---|---|---|
| Rate limit paths (AC1, AC2, AC3, AC4) | Request path & HTTP method | Existing 6 paths with any method (`/api/v1/auth/registration`, `/api/v1/auth/login`, `/api/v1/internal/load-test-token`, `/api/v1/internal/load-test-tokens` at 5/min; `/api/v1/auth/nonce`, `/api/v1/auth/refresh` at 10/min); `POST /api/v1/users/me/social-accounts` (5/min); same-handler variants (`;param`, percent-encoded segment, `contextPath` prefix) | Trailing-slash path (`/api/v1/auth/login/`, `/api/v1/users/me/social-accounts/` — treated as different path, not matched); non-POST on social-account link (`GET /users/me/social-accounts`, `DELETE /users/me/social-accounts/{provider}` — not rate-limited) |
| Rate limit auth state (AC3) | Caller authentication | Authenticated `POST /api/v1/users/me/social-accounts` (counted before controller; verifier called only within limit) | Unauthenticated `POST /api/v1/users/me/social-accounts` (counted before `JwtAuthFilter`, returns 401 within limit and 429 on 6th) |
| Rate limit client IP (AC1, AC4) | Client IP | Same IP sharing one `IP + matched pattern` bucket | Distinct IP using its own independent bucket |
| Sort parameter — property name (AC6, AC7, AC8, AC9, AC10) | `sort` property token across all 20 paged lists | Absent `sort` (default sort); empty `sort=` (AC12); explicit default sort; every allowlisted name per list (in ASC and DESC); multiple allowlisted names repeated or comma-listed | Real entity property outside allowlist (own field and associated entity field where associations exist); non-existent property; `views`/`deadline` on non-`/posts` post lists; `views`/`deadline` combined with another sort; mix of allowlisted and non-allowlisted names |
| Sort parameter — format (AC11, AC12) | `sort` syntax & modifiers | Valid `name`, `name,ASC`, `name,DESC` (case-insensitive direction); empty `sort=` | Space in name; punctuation in name; last value neither valid direction nor allowlisted name; `ignorecase` modifier |
| Sort error origin (AC13) | Presence of `sort` on bad path | `sort` present → 400 `INVALID_INPUT_VALUE`, `values=["sort"]`, no operational alert | `sort` absent (server default sort defect) → 500 `INTERNAL_SERVER_ERROR` with operational alert |
| Page size (AC14, AC15, AC16, AC17) | `size` query param & `max-page-size` config | Under prod cap 100: `1 <= size <= 100`; absent, `0`, negative, non-numeric (fallback to endpoint default: 10 for `/posts`, 20 for `/notices`) | Under prod cap 100: `size > 100` (`101`, `2000`) clamped to `100`; under test config override 2000: `size=2000` returns `size=2000` |

### Boundary value analysis

| Case | Dimension | Below / Min | Nominal / Limit | Above limit |
|---|---|---|---|---|
| AC1 | Requests/min for `registration`, `login`, `load-test-token`, `load-test-tokens` | 1st request allowed | 5th request allowed | 6th request → 429 `RATE_LIMIT_EXCEEDED` |
| AC1 | Requests/min for `nonce`, `refresh` | 1st request allowed | 10th request allowed | 11th request → 429 `RATE_LIMIT_EXCEEDED` |
| AC3 | Requests/min for `POST /api/v1/users/me/social-accounts` | 1st request allowed (verifier called for auth) | 5th request allowed | 6th request → 429 `RATE_LIMIT_EXCEEDED`, verifier not called |
| AC5 | Elapsed time on exhausted `nonce` bucket (10/min greedy = 1 token / 6 s) | Immediately after 10th request → 429 | After > 6 s (6.5 s) → 11th request allowed | — |
| AC14, AC15, AC16 | `size` under prod cap 100 (`GET /posts` default 10, `GET /notices` default 20) | `size=-1`, `size=0`, `size=abc` → default size (10 / 20); `size=1` → 1 item | `size=100` (105 rows) → `size=100`, 100 items | `size=101` (101 distinct-sort rows) → page 0: `size=100`, 100 items, page 1: `size=100`, 1 item (no overlap/gap); `size=2000` → `size=100`, 100 items |
| AC17 | `size` under test profile (`max-page-size=2000`) | — | `size=2000` → `size=2000` | — |

### Decision table testing

#### Rate-limit isolation after social-account link exhaustion (AC4)

| Social-link bucket exhausted for caller IP | Target endpoint | Caller IP | Expected status |
|---|---|---|---|
| Yes (5/5 consumed) | `POST /api/v1/users/me/social-accounts` | Same IP | 429 `RATE_LIMIT_EXCEEDED` |
| Yes (5/5 consumed) | `POST /api/v1/auth/login` | Same IP | Not 429 |
| Yes (5/5 consumed) | `GET /api/v1/users/me/social-accounts` | Same IP | Not 429 (200) |
| Yes (5/5 consumed) | `DELETE /api/v1/users/me/social-accounts/KAKAO` | Same IP | Not 429 |
| Yes (5/5 consumed) | `POST /api/v1/users/me/social-accounts` | Different IP | Not 429 |

#### Multiple / mixed `sort` values (AC10)

| Contains unknown property | Contains disallowed entity property | Multiple allowlisted names | Expected result |
|---|---|---|---|
| Yes | No | No | 400 `INVALID_INPUT_VALUE`, `values=["sort"]` |
| No | Yes | No | 400 `INVALID_INPUT_VALUE`, `values=["sort"]` |
| No | Yes | Yes (allowed + disallowed, either order, repeated or comma-listed) | 400 `INVALID_INPUT_VALUE`, `values=["sort"]` |
| No | No | Yes (repeated params or comma-listed in one value) | 200, ordered by requested properties |
| No | No | `views` or `deadline` combined with another sort on `GET /posts` | 400 `INVALID_INPUT_VALUE` |

### State transition testing

#### Per-(IP, matched pattern) token bucket (AC1, AC3, AC5)

| Current state | Event | Next state | Response |
|---|---|---|---|
| Tokens remaining (`n > 0`) | Matching request | `n - 1` tokens remaining | Request forwarded (not 429) |
| Empty (`0` tokens) | Matching request before refill window | Empty (`0` tokens) | 429 `RATE_LIMIT_EXCEEDED`, chain/verifier not invoked |
| Empty (`0` tokens) | Wait `>= 6 s` on `nonce` (10/min greedy) | Refilled (`>= 1` token) | Next request forwarded (not 429) |
| Any state | Request on non-matching path/method or trailing slash | Unchanged | Request forwarded (not 429) |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/AuthRateLimitFilterAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4, AC5

```kotlin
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

    private fun newFilter(): AuthRateLimitFilter =
        AuthRateLimitFilter(ObjectMapper().registerKotlinModule())

    private fun send(
        filter: AuthRateLimitFilter,
        method: String,
        requestUri: String,
        remoteAddr: String,
        chain: FilterChain,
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
                        val filter = newFilter()
                        var passed = 0
                        val chain = FilterChain { _, _ -> passed++ }

                        repeat(limit) {
                            val res = send(filter, METHOD_POST, path, CLIENT_IP, chain)
                            withClue("$path request #${it + 1}") { res.status shouldBe HTTP_OK }
                        }
                        val blocked = send(filter, METHOD_POST, path, CLIENT_IP, chain)

                        passed shouldBe limit
                        assertRateLimited(blocked)
                    }
                }
            }
        }

        given("AC2: requests routed to the same handler through equivalent paths or methods") {
            `when`("plain path and semicolon path-parameter requests share an IP") {
                then("AC2: they share the same 5-per-minute bucket") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(3) { send(filter, METHOD_POST, LOGIN_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK }
                    repeat(2) {
                        send(filter, METHOD_POST, "$LOGIN_PATH;jsessionid=abc", CLIENT_IP, chain).status shouldBe HTTP_OK
                    }
                    val blocked = send(filter, METHOD_POST, LOGIN_PATH, CLIENT_IP, chain)

                    passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("plain path and percent-encoded segment requests share an IP") {
                then("AC2: they share the same 5-per-minute bucket") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(3) { send(filter, METHOD_POST, LOGIN_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK }
                    repeat(2) { send(filter, METHOD_POST, LOGIN_ENCODED_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK }
                    val blocked = send(filter, METHOD_POST, LOGIN_ENCODED_PATH, CLIENT_IP, chain)

                    passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("GET and POST hit an existing rate-limited path from the same IP") {
                then("AC2: they share the same bucket regardless of HTTP method") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(3) { send(filter, METHOD_POST, LOGIN_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK }
                    repeat(2) { send(filter, METHOD_GET, LOGIN_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK }
                    val blocked = send(filter, METHOD_POST, LOGIN_PATH, CLIENT_IP, chain)

                    passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("requests arrive with a non-empty contextPath") {
                then("AC2: matching strips contextPath and combines plain and encoded variants") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(3) {
                        send(filter, METHOD_POST, "$CONTEXT_PATH$LOGIN_PATH", CLIENT_IP, chain, CONTEXT_PATH)
                            .status shouldBe HTTP_OK
                    }
                    repeat(2) {
                        send(filter, METHOD_POST, "$CONTEXT_PATH$LOGIN_ENCODED_PATH", CLIENT_IP, chain, CONTEXT_PATH)
                            .status shouldBe HTTP_OK
                    }
                    val blocked = send(filter, METHOD_POST, "$CONTEXT_PATH$LOGIN_PATH", CLIENT_IP, chain, CONTEXT_PATH)

                    passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("social account link requests mix plain, percent-encoded and path-parameter forms") {
                then("AC2: they share one 5-per-minute bucket") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(2) { send(filter, METHOD_POST, SOCIAL_LINK_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK }
                    repeat(2) {
                        send(filter, METHOD_POST, SOCIAL_LINK_ENCODED_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK
                    }
                    send(filter, METHOD_POST, "$SOCIAL_LINK_PATH;v=1", CLIENT_IP, chain).status shouldBe HTTP_OK
                    val blocked = send(filter, METHOD_POST, SOCIAL_LINK_PATH, CLIENT_IP, chain)

                    passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }

            `when`("a request carries a trailing slash") {
                then("AC2: it is treated as a different path and does not share the bucket") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(LIMIT_FIVE + 1) {
                        send(filter, METHOD_POST, "$LOGIN_PATH/", CLIENT_IP, chain).status shouldBe HTTP_OK
                    }
                    repeat(LIMIT_FIVE) {
                        send(filter, METHOD_POST, LOGIN_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK
                    }

                    passed shouldBe (LIMIT_FIVE * 2 + 1)
                }
            }
        }

        given("AC3: POST social account link requests from one IP") {
            `when`("the same IP sends 6 POST requests in one minute") {
                then("AC3: 5 pass and the 6th returns 429 RATE_LIMIT_EXCEEDED without invoking the chain") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(LIMIT_FIVE) {
                        send(filter, METHOD_POST, SOCIAL_LINK_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK
                    }
                    val blocked = send(filter, METHOD_POST, SOCIAL_LINK_PATH, CLIENT_IP, chain)

                    passed shouldBe LIMIT_FIVE
                    assertRateLimited(blocked)
                }
            }
        }

        given("AC4: social account link quota is exhausted for one IP") {
            `when`("other routes or another IP are called") {
                then("AC4: login, GET social accounts, DELETE unlink, and link from another IP all pass") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(LIMIT_FIVE) { send(filter, METHOD_POST, SOCIAL_LINK_PATH, CLIENT_IP, chain) }
                    assertRateLimited(send(filter, METHOD_POST, SOCIAL_LINK_PATH, CLIENT_IP, chain))

                    send(filter, METHOD_POST, LOGIN_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK
                    send(filter, METHOD_GET, SOCIAL_LINK_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK
                    send(filter, METHOD_DELETE, "$SOCIAL_LINK_PATH/KAKAO", CLIENT_IP, chain).status shouldBe HTTP_OK
                    send(filter, METHOD_POST, SOCIAL_LINK_PATH, OTHER_IP, chain).status shouldBe HTTP_OK

                    passed shouldBe LIMIT_FIVE + FOUR_ISOLATED_CALLS
                }
            }

            `when`("GET and DELETE on social accounts are called repeatedly") {
                then("AC4: they do not consume the POST social-link bucket") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(LIMIT_TEN) {
                        send(filter, METHOD_GET, SOCIAL_LINK_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK
                        send(filter, METHOD_DELETE, "$SOCIAL_LINK_PATH/KAKAO", CLIENT_IP, chain).status shouldBe HTTP_OK
                    }
                    repeat(LIMIT_FIVE) {
                        send(filter, METHOD_POST, SOCIAL_LINK_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK
                    }

                    passed shouldBe (LIMIT_TEN * 2 + LIMIT_FIVE)
                }
            }
        }

        given("AC5: an exhausted nonce bucket (10 per minute greedy refill)") {
            `when`("more than one refill interval (6 s) passes") {
                then("AC5: a subsequent request is allowed again") {
                    val filter = newFilter()
                    var passed = 0
                    val chain = FilterChain { _, _ -> passed++ }

                    repeat(LIMIT_TEN) { send(filter, METHOD_POST, NONCE_PATH, CLIENT_IP, chain).status shouldBe HTTP_OK }
                    assertRateLimited(send(filter, METHOD_POST, NONCE_PATH, CLIENT_IP, chain))

                    Thread.sleep(NONCE_REFILL_WAIT_MS)
                    val afterRefill = send(filter, METHOD_POST, NONCE_PATH, CLIENT_IP, chain)

                    afterRefill.status shouldBe HTTP_OK
                    passed shouldBe LIMIT_TEN + 1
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/AuthRateLimitHttpAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.auth.social.SocialPrincipal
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
        val verifier = SocialVerifier { _, _ ->
            verifierCalls.incrementAndGet()
            SocialPrincipal(AuthProvider.KAKAO, subject, email = null)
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/SortAllowlistAcceptanceTest.kt`
Cases: AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.place.PlaceSource
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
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
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.yaml.snakeyaml.Yaml
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Suppress("LongParameterList")
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class SortAllowlistAcceptanceTest : BehaviorSpec() {

    @Autowired private lateinit var restTemplate: TestRestTemplate
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var userPreferenceRepository: UserPreferenceRepository
    @Autowired private lateinit var placeRepository: PlaceRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var memberRepository: CompanionMemberRepository
    @Autowired private lateinit var applicationRepository: CompanionApplicationRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var planRepository: PlanRepository
    @Autowired private lateinit var noticeRepository: NoticeRepository

    @MockBean
    private lateinit var discordAlertService: DiscordAlertService

    @Value("\${local.server.port}")
    private var port: Int = 0

    private lateinit var fixture: SortFixture
    private lateinit var lists: List<ListSpec>

    private data class SortFixture(
        val host: User,
        val member: User,
        val applicant: User,
        val hostToken: String,
        val memberToken: String,
        val applicantToken: String,
        val adminToken: String,
        val postUuidsByAgeDesc: List<String>,
        val noticeUuidsByAgeDesc: List<String>,
        val planUuid: UUID,
    )

    private data class ListSpec(
        val label: String,
        val path: String,
        val token: String,
        val itemsField: String,
        val idField: String,
        val defaultSort: String,
        val allowed: List<String>,
        val disallowed: List<String>,
    )

    private fun seedPreferences(): List<Preference> = listOf(
        preferenceRepository.save(Preference(PreferenceType.GENDER, Gender.M.name)),
        preferenceRepository.save(Preference(PreferenceType.AGE, Age.TWENTY.name)),
        preferenceRepository.save(Preference(PreferenceType.PERSONALITY, Personality.INTROVERTED.name)),
    )

    private fun seedUser(prefix: String, role: Role, prefs: List<Preference>): User {
        val user = userRepository.save(
            User(
                email = "$prefix@test.local",
                nickname = prefix.take(MAX_NICK_LEN),
                authProvider = AuthProvider.KAKAO,
                externalId = "ext-$prefix",
                role = role,
            ),
        )
        prefs.forEach { userPreferenceRepository.save(UserPreference(user, it)) }
        return user
    }

    private fun seedPlace(key: String, name: String): Place = placeRepository.save(
        Place(
            source = PlaceSource.SBIZ,
            sourceKey = key,
            name = name,
            branchName = null,
            searchName = name,
            categoryCode = "Q1",
            categoryName = "Cafe",
            regionCode = "11",
            roadAddress = "Seoul Test-ro 1",
            lat = 37.5,
            lng = 127.0,
            active = true,
        ),
    )

    private fun seedPost(
        host: User,
        member: User,
        title: String,
        joined: Int,
        capacity: Int,
        status: PostStatus,
        itinStart: Instant,
        createdAt: Instant,
        place: Place?,
    ): Post {
        val post = Post(itinStart, itinStart.plus(TWO_DAYS, ChronoUnit.DAYS), "Seoul", joined, capacity, title)
        post.publish(host, title, "body-$title", isInstant = false)
        post.status = status
        post.place = place
        val saved = postRepository.saveAndFlush(post)
        val ts = Timestamp.from(createdAt)
        jdbcTemplate.update("UPDATE post SET created_at = ?, last_edited_at = ? WHERE id = ?", ts, ts, saved.id)
        memberRepository.save(CompanionMember(saved, host, CompanionRole.HOST, createdAt))
        memberRepository.save(CompanionMember.acceptedMember(saved, member, createdAt))
        chatRoomRepository.save(ChatRoom(saved))
        return saved
    }

    private fun seedFixture(): SortFixture {
        val prefs = seedPreferences()
        val host = seedUser("slhost", Role.USER, prefs)
        val member = seedUser("slmem", Role.USER, prefs)
        val applicant = seedUser("slapp", Role.USER, prefs)
        val admin = seedUser("sladm", Role.ADMIN, prefs)
        val place1 = seedPlace("sl-p1", "AlphaPlace")
        val place2 = seedPlace("sl-p2", "BetaPlace")
        val base = Instant.now().minus(ONE_DAY, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val p1 = seedPost(host, member, "Alpha", 2, 5, PostStatus.RECRUITING, base.plus(5, ChronoUnit.DAYS), base, place1)
        val p2 = seedPost(host, member, "Beta", 2, 4, PostStatus.RECRUITMENT_COMPLETED, base.plus(10, ChronoUnit.DAYS), base.plusSeconds(10), null)
        val p3 = seedPost(host, member, "Gamma", 3, 6, PostStatus.COMPLETED, base.plus(15, ChronoUnit.DAYS), base.plusSeconds(20), place2)
        val cp1 = companionPlanRepository.save(CompanionPlan("PartyPlan1", "Seoul", 37.5, 127.0, p1))
        applicationRepository.save(CompanionApplication.submit(p1, applicant, "n1", base))
        applicationRepository.save(CompanionApplication.submit(p2, applicant, "n2", base.plusSeconds(10)))
        val plan1 = planRepository.saveAndFlush(Plan("Plan1", base.plus(5, ChronoUnit.DAYS), base.plus(7, ChronoUnit.DAYS), "Seoul", 37.5, 127.0, owner = member))
        val plan2 = planRepository.saveAndFlush(Plan("Plan2", base.plus(10, ChronoUnit.DAYS), base.plus(12, ChronoUnit.DAYS), "Busan", 35.1, 129.0, owner = member))
        jdbcTemplate.update("UPDATE plan SET updated_at = ? WHERE id = ?", Timestamp.from(base), plan1.id)
        jdbcTemplate.update("UPDATE plan SET updated_at = ? WHERE id = ?", Timestamp.from(base.plusSeconds(10)), plan2.id)
        val n1 = noticeRepository.saveAndFlush(Notice("Notice1", "Body1"))
        val n2 = noticeRepository.saveAndFlush(Notice("Notice2", "Body2"))
        jdbcTemplate.update("UPDATE notice SET created_at = ? WHERE id = ?", Timestamp.from(base), n1.id)
        jdbcTemplate.update("UPDATE notice SET created_at = ? WHERE id = ?", Timestamp.from(base.plusSeconds(10)), n2.id)
        return SortFixture(
            host = host, member = member, applicant = applicant,
            hostToken = jwtProvider.generateAccessToken(host.uuid, Role.USER),
            memberToken = jwtProvider.generateAccessToken(member.uuid, Role.USER),
            applicantToken = jwtProvider.generateAccessToken(applicant.uuid, Role.USER),
            adminToken = jwtProvider.generateAccessToken(admin.uuid, Role.ADMIN),
            postUuidsByAgeDesc = listOf(p3.uuid.toString(), p2.uuid.toString(), p1.uuid.toString()),
            noticeUuidsByAgeDesc = listOf(n2.uuid.toString(), n1.uuid.toString()),
            planUuid = cp1.uuid,
        )
    }

    private fun buildLists(f: SortFixture): List<ListSpec> {
        val partyPrefixed = LEGACY_PARTY_NAMES.map { "party.$it" }
        val postCommon = listOf("createdAt", "joined", "itinStart", "status", "progressStatus") + partyPrefixed
        val postDisallowed = listOf("content", "title", "isPublic", "author.nickname", "place.name", "party.content", "party.author.nickname")
        val partyDisallowed = listOf("content", "title", "isPublic", "author.nickname", "place.roadAddress")
        val memberAllowed = listOf("joinedAt") + partyPrefixed
        val memberDisallowed = listOf("role", "memberStatus", "statusChangedAt", "user.email", "post.title", "post.content")
        val appAllowed = listOf("statusChangedAt", "joinedAt") + partyPrefixed
        val appDisallowed = listOf("note", "status", "appliedAt", "applicant.email", "post.title", "post.content")
        return listOf(
            ListSpec("GET /posts", "/posts", f.memberToken, "content", "uuid", "createdAt,DESC", postCommon + listOf("views", "deadline"), postDisallowed),
            ListSpec("GET /posts/author/{uuid}", "/posts/author/${f.host.uuid}", f.memberToken, "content", "uuid", "createdAt,DESC", postCommon, postDisallowed + listOf("views", "deadline")),
            ListSpec("GET /users/me/posts", "/users/me/posts", f.hostToken, "content", "uuid", "createdAt,DESC", postCommon, postDisallowed + listOf("views", "deadline")),
            ListSpec("GET /users/{uuid}/advanced-info", "/users/${f.host.uuid}/advanced-info", f.memberToken, "posts.content", "uuid", "createdAt,DESC", postCommon, postDisallowed + listOf("views", "deadline")),
            ListSpec("GET /parties", "/parties", f.adminToken, "content", "uuid", "createdAt,DESC", LEGACY_PARTY_NAMES, partyDisallowed),
            ListSpec("GET /parties/plan/{uuid}", "/parties/plan/${f.planUuid}", f.adminToken, "content", "uuid", "createdAt,DESC", LEGACY_PARTY_NAMES, partyDisallowed),
            ListSpec("GET /admin/companions", "/admin/companions", f.adminToken, "content", "postUuid", "createdAt,DESC", LEGACY_PARTY_NAMES, partyDisallowed),
            ListSpec("GET /admin/plans/{uuid}/companions", "/admin/plans/${f.planUuid}/companions", f.adminToken, "content", "postUuid", "createdAt,DESC", LEGACY_PARTY_NAMES, partyDisallowed),
            ListSpec("GET /parties/user/{uuid}", "/parties/user/${f.member.uuid}", f.adminToken, "content", "uuid", "party.createdAt,DESC", memberAllowed, memberDisallowed),
            ListSpec("GET /admin/users/{uuid}/companions", "/admin/users/${f.member.uuid}/companions", f.adminToken, "content", "postUuid", "party.createdAt,DESC", memberAllowed, memberDisallowed),
            ListSpec("GET /users/me/parties", "/users/me/parties", f.memberToken, "content", "partyUuid", "joinedAt,DESC", memberAllowed, memberDisallowed),
            ListSpec("GET /users/me/companions", "/users/me/companions", f.memberToken, "content", "postUuid", "joinedAt,DESC", memberAllowed, memberDisallowed),
            ListSpec("GET /users/me/applications", "/users/me/applications", f.applicantToken, "content", "partyUuid", "statusChangedAt,DESC", appAllowed, appDisallowed),
            ListSpec("GET /notification-center/received-applications", "/notification-center/received-applications", f.hostToken, "applications", "partyUuid", "joinedAt,DESC", appAllowed, appDisallowed),
            ListSpec("GET /notification-center/sent-applications", "/notification-center/sent-applications", f.applicantToken, "applications", "partyUuid", "statusChangedAt,DESC", appAllowed, appDisallowed),
            ListSpec("GET /plans/user/{uuid}", "/plans/user/${f.member.uuid}", f.adminToken, "content", "uuid", "itinStart,DESC", listOf("itinStart"), listOf("title", "memo", "updatedAt", "createdAt", "owner.email", "place.name")),
            ListSpec("GET /users/me/plans", "/users/me/plans", f.memberToken, "content", "uuid", "updatedAt,DESC", listOf("updatedAt"), listOf("title", "memo", "itinStart", "createdAt", "owner.email", "place.name")),
            ListSpec("GET /notices", "/notices", f.memberToken, "content", "uuid", "createdAt,DESC", listOf("createdAt"), listOf("title", "body", "id", "uuid", "lastEditedAt")),
            ListSpec("GET /notification-center/notices", "/notification-center/notices", f.memberToken, "notices", "uuid", "createdAt,DESC", listOf("createdAt"), listOf("title", "body", "id", "uuid", "lastEditedAt")),
            ListSpec("GET /users", "/users", f.adminToken, "content", "uuid", "id,ASC", listOf("id"), listOf("email", "nickname", "externalId", "status", "role", "createdAt", "updatedAt")),
        )
    }

    private fun get(path: String, token: String): ResponseEntity<String> {
        val headers = HttpHeaders().apply { setBearerAuth(token) }
        return restTemplate.exchange(
            URI.create("http://localhost:$port/api/v1$path"),
            HttpMethod.GET,
            HttpEntity<Void>(headers),
            String::class.java,
        )
    }

    private fun idsOf(response: ResponseEntity<String>, itemsField: String, idField: String): List<String> {
        var node = objectMapper.readTree(response.body)
        itemsField.split(".").forEach { node = node.get(it) }
        return node.map { it.get(idField).asText() }
    }

    private fun assertRejectedSort(response: ResponseEntity<String>, clue: String) {
        withClue(clue) {
            response.statusCode.value() shouldBe HTTP_BAD_REQUEST
            val body = objectMapper.readTree(response.body)
            body.get("errorCode").asText() shouldBe ErrorCode.INVALID_INPUT_VALUE.name
            body.get("values").map { it.asText() } shouldBe listOf(SORT_PARAM)
        }
    }

    private fun snapshotOperationalAlertCount(): Int =
        Mockito.mockingDetails(discordAlertService).invocations.count { invocation ->
            when (invocation.method.name) {
                "sendAlert" -> (invocation.arguments[1] as? Int ?: 0) >= HTTP_SERVER_ERROR
                "sendObservationAlert", "sendOperationalAlert" -> true
                else -> false
            }
        }

    private fun findMaxPageSize(node: Any?): List<Any?> = when (node) {
        is Map<*, *> -> node.entries.flatMap { (k, v) ->
            val key = k?.toString().orEmpty()
            if (key == MAX_PAGE_SIZE_KEY || key == FULL_MAX_PAGE_SIZE_KEY) listOf(v) else findMaxPageSize(v)
        }
        is List<*> -> node.flatMap { findMaxPageSize(it) }
        else -> emptyList()
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")

    init {
        extensions(SpringExtension())

        beforeSpec {
            fixture = seedFixture()
            lists = buildLists(fixture)
        }

        given("AC6: all 20 paged lists") {
            `when`("requested without sort and with their explicit default sort") {
                then("AC6: both return 200 with the exact same item order") {
                    lists.forEach { spec ->
                        val withoutSort = get(spec.path, spec.token)
                        val withDefault = get("${spec.path}?sort=${spec.defaultSort}", spec.token)
                        withClue(spec.label) {
                            withoutSort.statusCode.value() shouldBe HTTP_OK
                            withDefault.statusCode.value() shouldBe HTTP_OK
                            val defaultIds = idsOf(withoutSort, spec.itemsField, spec.idField)
                            defaultIds.shouldNotBeEmpty()
                            idsOf(withDefault, spec.itemsField, spec.idField) shouldBe defaultIds
                        }
                    }
                }
            }
        }

        given("AC7: app default post list requests") {
            `when`("GET /posts and GET /posts/author/{uuid} are called with sort=createdAt,DESC") {
                then("AC7: both return 200 ordered newest first") {
                    val lounge = get("/posts?sort=createdAt,DESC", fixture.memberToken)
                    val byAuthor = get("/posts/author/${fixture.host.uuid}?sort=createdAt,DESC", fixture.memberToken)

                    lounge.statusCode.value() shouldBe HTTP_OK
                    byAuthor.statusCode.value() shouldBe HTTP_OK
                    idsOf(lounge, "content", "uuid") shouldBe fixture.postUuidsByAgeDesc
                    idsOf(byAuthor, "content", "uuid") shouldBe fixture.postUuidsByAgeDesc
                }
            }
        }

        given("AC8: every allowed sort name in both ASC and DESC on all 20 lists") {
            `when`("each list is queried with every allowed property in both directions") {
                then("AC8: every call returns 200 and notice lists stay newest first even for ASC") {
                    lists.forEach { spec ->
                        spec.allowed.forEach { name ->
                            listOf("ASC", "DESC").forEach { dir ->
                                val res = get("${spec.path}?sort=$name,$dir", spec.token)
                                withClue("${spec.label} sort=$name,$dir") {
                                    res.statusCode.value() shouldBe HTTP_OK
                                }
                            }
                        }
                    }
                    val noticesAsc = get("/notices?sort=createdAt,ASC", fixture.memberToken)
                    val centerAsc = get("/notification-center/notices?sort=createdAt,ASC", fixture.memberToken)
                    idsOf(noticesAsc, "content", "uuid") shouldBe fixture.noticeUuidsByAgeDesc
                    idsOf(centerAsc, "notices", "uuid") shouldBe fixture.noticeUuidsByAgeDesc
                }
            }
        }

        given("AC9: real entity properties outside the allowlist on all 20 lists") {
            `when`("each list is sorted by a disallowed own or associated property") {
                then("AC9: every call returns 400 INVALID_INPUT_VALUE naming sort with no operational alert") {
                    val alertsBefore = snapshotOperationalAlertCount()
                    lists.forEach { spec ->
                        spec.disallowed.forEach { prop ->
                            val res = get("${spec.path}?sort=$prop,ASC", spec.token)
                            assertRejectedSort(res, "${spec.label} sort=$prop,ASC")
                        }
                    }
                    snapshotOperationalAlertCount() shouldBe alertsBefore
                }
            }
        }

        given("AC10: non-existent, mixed, and multi-property sort parameters") {
            `when`("unknown or mixed allowed+disallowed properties are sent") {
                then("AC10: they return 400 INVALID_INPUT_VALUE naming sort") {
                    listOf(
                        "/posts?sort=noSuchField,DESC",
                        "/posts?sort=party.noSuchField,ASC",
                        "/posts?sort=createdAt,DESC&sort=content,ASC",
                        "/posts?sort=createdAt,content,DESC",
                        "/posts?sort=content,createdAt,DESC",
                    ).forEach { path ->
                        assertRejectedSort(get(path, fixture.memberToken), path)
                    }
                }
            }

            `when`("multiple allowed properties are sent repeatedly or comma-listed") {
                then("AC10: they return 200 in the expected order, while views combined with another sort is 400") {
                    val repeated = get("/posts?sort=joined,ASC&sort=createdAt,DESC", fixture.memberToken)
                    val commaListed = get("/posts?sort=joined,createdAt,DESC", fixture.memberToken)
                    val namedMixed = get("/posts?sort=views&sort=createdAt,DESC", fixture.memberToken)

                    repeated.statusCode.value() shouldBe HTTP_OK
                    commaListed.statusCode.value() shouldBe HTTP_OK
                    val ascOrder = listOf(
                        fixture.postUuidsByAgeDesc[1],
                        fixture.postUuidsByAgeDesc[2],
                        fixture.postUuidsByAgeDesc[0],
                    )
                    idsOf(repeated, "content", "uuid") shouldBe ascOrder
                    idsOf(commaListed, "content", "uuid") shouldBe fixture.postUuidsByAgeDesc
                    namedMixed.statusCode.value() shouldBe HTTP_BAD_REQUEST
                    objectMapper.readTree(namedMixed.body).get("errorCode").asText() shouldBe
                        ErrorCode.INVALID_INPUT_VALUE.name
                }
            }
        }

        given("AC11: malformed sort values across all 20 lists") {
            `when`("name has space or punctuation, last value is invalid, or ignorecase is attached") {
                then("AC11: every list returns 400 INVALID_INPUT_VALUE naming sort with no operational alert") {
                    val alertsBefore = snapshotOperationalAlertCount()
                    lists.forEach { spec ->
                        val base = spec.allowed.first()
                        val badValues = listOf(
                            "$base name",
                            "$base!",
                            "$base,SIDEWAYS",
                            "$base,ASC,ignorecase",
                            "$base,ignorecase",
                        )
                        badValues.forEach { raw ->
                            val res = get("${spec.path}?sort=${encode(raw)}", spec.token)
                            assertRejectedSort(res, "${spec.label} sort=$raw")
                        }
                    }
                    snapshotOperationalAlertCount() shouldBe alertsBefore
                }
            }
        }

        given("AC12: empty sort parameter on all 20 lists") {
            `when`("sort= is sent") {
                then("AC12: every list returns 200 with its default order") {
                    lists.forEach { spec ->
                        val withoutSort = get(spec.path, spec.token)
                        val emptySort = get("${spec.path}?sort=", spec.token)
                        withClue(spec.label) {
                            emptySort.statusCode.value() shouldBe HTTP_OK
                            idsOf(emptySort, spec.itemsField, spec.idField) shouldBe
                                idsOf(withoutSort, spec.itemsField, spec.idField)
                        }
                    }
                }
            }
        }

        given("AC17: default test configuration keeps the 2000 page size cap for existing acceptance tests") {
            `when`("size=2000 is requested under test profile and test YAML files are inspected") {
                then("AC17: GET /posts?size=2000 returns size 2000 and both test configs set max-page-size to 2000") {
                    val res = get("/posts?size=$TEST_MAX_PAGE_SIZE", fixture.memberToken)
                    res.statusCode.value() shouldBe HTTP_OK
                    objectMapper.readTree(res.body).get("size").asInt() shouldBe TEST_MAX_PAGE_SIZE

                    val testDocs = Yaml().loadAll(File(TEST_CONFIG_PATH).readText()).toList()
                    findMaxPageSize(testDocs.first()) shouldBe listOf(TEST_MAX_PAGE_SIZE)

                    val dockerFile = File(DOCKER_TEST_CONFIG_PATH)
                    dockerFile.exists() shouldBe true
                    val dockerDocs = Yaml().loadAll(dockerFile.readText()).toList()
                    dockerDocs.size shouldBe 1
                    findMaxPageSize(dockerDocs.first()) shouldBe listOf(TEST_MAX_PAGE_SIZE)
                }
            }
        }
    }

    private companion object {
        const val HTTP_OK = 200
        const val HTTP_BAD_REQUEST = 400
        const val HTTP_SERVER_ERROR = 500
        const val MAX_NICK_LEN = 10
        const val ONE_DAY = 1L
        const val TWO_DAYS = 2L
        const val SORT_PARAM = "sort"
        const val TEST_MAX_PAGE_SIZE = 2000
        const val MAX_PAGE_SIZE_KEY = "max-page-size"
        const val FULL_MAX_PAGE_SIZE_KEY = "spring.data.web.pageable.max-page-size"
        const val TEST_CONFIG_PATH = "src/test/resources/application-test.yml"
        const val DOCKER_TEST_CONFIG_PATH = "src/dockerTest/resources/application-test.yml"

        val LEGACY_PARTY_NAMES = listOf(
            "name", "uuid", "id", "itinStart", "itinFinish", "destination", "joined", "capacity",
            "createdAt", "lastEditedAt", "regionCode", "tourContentId", "place.name",
            "recruitmentStatus", "progressStatus", "imageState",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ServerDefaultSortErrorAcceptanceTest.kt`
Cases: AC13

```kotlin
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
                val exception = PropertyReferenceException("broken", TypeInformation.of(String::class.java), emptyList())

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
                val exception = InvalidDataAccessApiUsageException(
                    "could not resolve attribute",
                    IllegalArgumentException(PathElementException("Could not resolve attribute 'broken' of 'Post'")),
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PageSizeLimitAcceptanceTest.kt`
Cases: AC14, AC15, AC16

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.yaml.snakeyaml.Yaml
import java.io.File
import java.net.URI
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@SpringBootTest(
    webEnvironment = RANDOM_PORT,
    properties = ["spring.data.web.pageable.max-page-size=100"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class PageSizeLimitAcceptanceTest : BehaviorSpec() {

    @Autowired private lateinit var restTemplate: TestRestTemplate
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var noticeRepository: NoticeRepository

    @Value("\${local.server.port}")
    private var port: Int = 0

    private fun createUserAndToken(): Pair<User, String> {
        val suffix = UUID.randomUUID().toString().take(NICK_SUFFIX_LEN)
        val user = userRepository.save(
            User(
                email = null,
                nickname = "pg$suffix",
                authProvider = AuthProvider.KAKAO,
                externalId = "pg-$suffix",
            ),
        )
        return user to jwtProvider.generateAccessToken(user.uuid, Role.USER)
    }

    /** Seeds [count] public posts tagged with [tag] and strictly increasing createdAt timestamps. */
    private fun seedTaggedPosts(author: User, tag: String, count: Int): List<String> {
        val base = Instant.now().minus(ONE_DAY, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val start = base.plus(TWO_DAYS, ChronoUnit.DAYS)
        val finish = start.plus(ONE_DAY, ChronoUnit.DAYS)
        return (0 until count).map { idx ->
            val post = Post(start, finish, "Seoul", 1, DEFAULT_CAPACITY, "$tag-$idx")
            post.publish(author, "$tag-$idx", "content-$tag-$idx", isInstant = false)
            val saved = postRepository.saveAndFlush(post)
            val ts = Timestamp.from(base.plusSeconds(idx.toLong()))
            jdbcTemplate.update("UPDATE post SET created_at = ?, last_edited_at = ? WHERE id = ?", ts, ts, saved.id)
            saved.uuid.toString()
        }
    }

    private fun getJson(path: String, token: String): Pair<Int, JsonNode> {
        val headers = HttpHeaders().apply { setBearerAuth(token) }
        val response = restTemplate.exchange(
            URI.create("http://localhost:$port/api/v1$path"),
            HttpMethod.GET,
            HttpEntity<Void>(headers),
            String::class.java,
        )
        return response.statusCode.value() to objectMapper.readTree(response.body)
    }

    private fun findMaxPageSize(node: Any?): List<Any?> = when (node) {
        is Map<*, *> -> node.entries.flatMap { (k, v) ->
            val key = k?.toString().orEmpty()
            if (key == MAX_PAGE_SIZE_KEY || key == FULL_MAX_PAGE_SIZE_KEY) listOf(v) else findMaxPageSize(v)
        }
        is List<*> -> node.flatMap { findMaxPageSize(it) }
        else -> emptyList()
    }

    init {
        extensions(SpringExtension())

        given("AC14: production configuration sets max-page-size to 100") {
            `when`("size=100 is requested with 105 matching posts") {
                then("AC14: returns 200 with response size 100 and 100 items") {
                    val (user, token) = createUserAndToken()
                    val tag = "ac14${UUID.randomUUID().toString().take(TAG_LEN)}"
                    seedTaggedPosts(user, tag, AC14_POST_COUNT)

                    val (status, json) = getJson("/posts?keyword=$tag&page=0&size=$PROD_MAX_PAGE_SIZE", token)

                    status shouldBe HTTP_OK
                    json.get("size").asInt() shouldBe PROD_MAX_PAGE_SIZE
                    json.get("content").size() shouldBe PROD_MAX_PAGE_SIZE
                    json.get("totalElements").asInt() shouldBe AC14_POST_COUNT
                }
            }

            `when`("application.yml and non-secret profile files are inspected") {
                then("AC14: only application.yml default document defines max-page-size as 100") {
                    val docs = Yaml().loadAll(File(APP_CONFIG_PATH).readText()).toList()
                    findMaxPageSize(docs.first()) shouldBe listOf(PROD_MAX_PAGE_SIZE)
                    docs.drop(1).flatMap { findMaxPageSize(it) }.shouldBeEmpty()

                    val otherFiles = File(RESOURCES_DIR).walkTopDown()
                        .filter { it.isFile && it.name.startsWith("application-") && !it.name.contains("secret", ignoreCase = true) }
                        .filter { it.extension in setOf("yml", "yaml", "properties") }
                        .toList()
                    otherFiles.forEach { file ->
                        val found = if (file.extension == "properties") {
                            file.readLines().filter { it.trimStart().startsWith(FULL_MAX_PAGE_SIZE_KEY) }
                        } else {
                            Yaml().loadAll(file.readText()).flatMap { findMaxPageSize(it) }
                        }
                        withClue(file.path) { found.shouldBeEmpty() }
                    }
                }
            }
        }

        given("AC15: requesting more than 100 items under production cap 100") {
            `when`("size=101 and size=2000 are requested over 101 posts with distinct createdAt values") {
                then("AC15: responses clamp size to 100 and page 1 returns the single remaining oldest item") {
                    val (user, token) = createUserAndToken()
                    val tag = "ac15${UUID.randomUUID().toString().take(TAG_LEN)}"
                    val createdOldestFirst = seedTaggedPosts(user, tag, AC15_POST_COUNT)

                    val (s0, p0) = getJson("/posts?keyword=$tag&page=0&size=$OVER_LIMIT_ONE&sort=createdAt,DESC", token)
                    val (s1, p1) = getJson("/posts?keyword=$tag&page=1&size=$OVER_LIMIT_ONE&sort=createdAt,DESC", token)
                    val (s2, p2000) = getJson("/posts?keyword=$tag&page=0&size=$OVER_LIMIT_LARGE&sort=createdAt,DESC", token)

                    s0 shouldBe HTTP_OK
                    s1 shouldBe HTTP_OK
                    s2 shouldBe HTTP_OK
                    p0.get("size").asInt() shouldBe PROD_MAX_PAGE_SIZE
                    p0.get("content").size() shouldBe PROD_MAX_PAGE_SIZE
                    p0.get("totalElements").asInt() shouldBe AC15_POST_COUNT
                    p0.get("totalPages").asInt() shouldBe 2
                    p1.get("size").asInt() shouldBe PROD_MAX_PAGE_SIZE
                    val page0Ids = p0.get("content").map { it.get("uuid").asText() }
                    val page1Ids = p1.get("content").map { it.get("uuid").asText() }
                    page1Ids shouldBe listOf(createdOldestFirst.first())
                    (page0Ids + page1Ids).toSet() shouldBe createdOldestFirst.toSet()
                    p2000.get("size").asInt() shouldBe PROD_MAX_PAGE_SIZE
                    p2000.get("content").size() shouldBe PROD_MAX_PAGE_SIZE
                }
            }
        }

        given("AC16: size=1, 0, negative, non-numeric, and absent") {
            `when`("requested on GET /posts (default 10)") {
                then("AC16: size=1 returns 1 item and the others return the default size 10") {
                    val (user, token) = createUserAndToken()
                    val tag = "ac16${UUID.randomUUID().toString().take(TAG_LEN)}"
                    seedTaggedPosts(user, tag, AC16_POST_COUNT)

                    val (sOne, one) = getJson("/posts?keyword=$tag&size=1", token)
                    sOne shouldBe HTTP_OK
                    one.get("size").asInt() shouldBe 1
                    one.get("content").size() shouldBe 1

                    listOf("size=0", "size=-1", "size=abc", "").forEach { query ->
                        val suffix = if (query.isEmpty()) "" else "&$query"
                        val (status, json) = getJson("/posts?keyword=$tag$suffix", token)
                        withClue("GET /posts $query") {
                            status shouldBe HTTP_OK
                            json.get("size").asInt() shouldBe POSTS_DEFAULT_SIZE
                            json.get("content").size() shouldBe POSTS_DEFAULT_SIZE
                        }
                    }
                }
            }

            `when`("requested on GET /notices (default 20)") {
                then("AC16: size=1 returns 1 item and the others return the default size 20") {
                    val (_, token) = createUserAndToken()
                    repeat(AC16_NOTICE_COUNT) { idx ->
                        noticeRepository.save(Notice("pg-notice-$idx", "body-$idx"))
                    }

                    val (sOne, one) = getJson("/notices?size=1", token)
                    sOne shouldBe HTTP_OK
                    one.get("size").asInt() shouldBe 1
                    one.get("content").size() shouldBe 1

                    listOf("size=0", "size=-1", "size=abc", "").forEach { query ->
                        val suffix = if (query.isEmpty()) "" else "?$query"
                        val (status, json) = getJson("/notices$suffix", token)
                        withClue("GET /notices $query") {
                            status shouldBe HTTP_OK
                            json.get("size").asInt() shouldBe NOTICES_DEFAULT_SIZE
                            json.get("content").size() shouldBe NOTICES_DEFAULT_SIZE
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val HTTP_OK = 200
        const val NICK_SUFFIX_LEN = 8
        const val TAG_LEN = 8
        const val ONE_DAY = 1L
        const val TWO_DAYS = 2L
        const val DEFAULT_CAPACITY = 5
        const val PROD_MAX_PAGE_SIZE = 100
        const val OVER_LIMIT_ONE = 101
        const val OVER_LIMIT_LARGE = 2000
        const val AC14_POST_COUNT = 105
        const val AC15_POST_COUNT = 101
        const val AC16_POST_COUNT = 11
        const val AC16_NOTICE_COUNT = 21
        const val POSTS_DEFAULT_SIZE = 10
        const val NOTICES_DEFAULT_SIZE = 20
        const val RESOURCES_DIR = "src/main/resources"
        const val APP_CONFIG_PATH = "src/main/resources/application.yml"
        const val MAX_PAGE_SIZE_KEY = "max-page-size"
        const val FULL_MAX_PAGE_SIZE_KEY = "spring.data.web.pageable.max-page-size"
    }
}
```

## Questions

None.
