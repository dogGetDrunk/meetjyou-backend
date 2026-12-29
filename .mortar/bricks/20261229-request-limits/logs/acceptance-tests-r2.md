## Technique tables

### Equivalence partitioning

| Cases | Input / state dimension | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1 | Existing rate-limited paths (6 routes, IP bucket) | `/api/v1/auth/registration`, `/api/v1/auth/login`, `/api/v1/internal/load-test-token`, `/api/v1/internal/load-test-tokens` (5/min); `/api/v1/auth/nonce`, `/api/v1/auth/refresh` (10/min) | Request count above the route limit within the window (429 `RATE_LIMIT_EXCEEDED`) |
| AC2 | Path / method representation matching controller routing | Plain path, `;param=...` path parameter, percent-encoded path segment, non-empty `contextPath`, GET/POST on method-agnostic existing routes | Trailing slash `/` (distinct path, not merged into the non-trailing bucket) |
| AC3, AC4 | `POST /api/v1/users/me/social-accounts` auth & isolation | Authenticated POST (5/min), unauthenticated POST (counts toward the same IP bucket), GET list / DELETE unlink / other route / other IP (not counted in POST link bucket) | 6th POST from the same IP in one minute (429 `RATE_LIMIT_EXCEEDED`, social verifier not invoked) |
| AC5 | Refill window state | Bucket after greedy refill interval elapsed (accepts again) | Bucket exhausted before refill interval elapsed (429) |
| AC6, AC7, AC8, AC12 | `sort` parameter on 20 paged lists | Absent `sort`, empty `sort=`, explicit default sort, every allowlisted property with ASC/DESC, app default `createdAt,DESC` on `GET /posts` and `GET /posts/author/{uuid}` | None in this group (see AC9–AC11) |
| AC9 | Real entity / association properties outside allowlist | Allowlisted properties for each list | Own properties and associated entity properties not in the list's allowlist (400 `INVALID_INPUT_VALUE`, `values=["sort"]`, no operational alert) |
| AC10 | Unknown and multi-property `sort` | Multiple allowlisted properties repeated (`sort=a,ASC&sort=b,DESC`) or comma-listed (`sort=a,b,DESC`) | Non-existent property, non-existent `party.` property, mixed allowed + disallowed (repeated or comma-listed), `views` combined with another sort (400 `INVALID_INPUT_VALUE`) |
| AC11 | Malformed `sort` syntax | Valid `name` or `name,ASC|DESC` | Space in name, punctuation in name, invalid last token (`SIDEWAYS`), `ignorecase` modifier (400 `INVALID_INPUT_VALUE`, `values=["sort"]`, no operational alert) |
| AC13 | Server-side sort defect with no client `sort` | N/A | `PropertyReferenceException` or `InvalidDataAccessApiUsageException` wrapping `PathElementException` when no `sort` parameter is sent (500 `INTERNAL_SERVER_ERROR` + 1 operational alert) |
| AC14, AC15, AC16, AC17 | `size` query parameter & config | Production cap 100 (`application.yml` default doc only, no profile override); test cap 2000 (`src/test/resources/application-test.yml` and `src/dockerTest/resources/application-test.yml`); valid `size` in `[1, cap]`; absent / `0` / negative / non-numeric (fallback to list default: 10 on `/posts`, 20 on `/notices`) | Requests above cap (`101`, `2000` under prod cap 100) are clamped to 100 rather than returning >100 items or 5xx |

### Boundary value analysis

| Cases | Ordered dimension | Tested values | Expected outcome |
|---|---|---|---|
| AC1 | 5/min auth & internal routes | Request #5, request #6 | #5 passes (not 429, <500); #6 returns 429 `RATE_LIMIT_EXCEEDED` |
| AC1, AC5 | 10/min nonce & refresh routes | Request #10, request #11, request after 6.5 s (>6 s refill) | #10 passes; #11 returns 429; after 6.5 s returns 200 |
| AC3 | `POST /api/v1/users/me/social-accounts` | Request #5, request #6 | #5 passes (401 unauthenticated / non-429 authenticated); #6 returns 429 with 0 additional verifier calls |
| AC14, AC15 | `size` under production cap 100 | `size=100` (105 rows), `size=101` (101 distinct rows, page 0 & page 1), `size=2000` | `size=100` returns 100 items; `size=101` clamps to 100 on page 0 and leaves 1 oldest item on page 1; `size=2000` clamps to 100 |
| AC16 | Lower bound / invalid `size` | `size=1`, `size=0`, `size=-1`, `size=abc`, absent | `size=1` returns 1 item; others return list default (10 on `/posts`, 20 on `/notices`) |
| AC17 | `size` under test profile cap | `size=2000` | Response `size` is 2000; both test YAML files specify 2000 |

### Decision table testing

| Cases | Conditions | Outcome |
|---|---|---|
| AC2 | Same IP + equivalent path (`;param`, `%6c`/`%73`, `contextPath` prefix) or different method on existing route | Shares single bucket; blocks on limit+1 with 429 |
| AC2 | Same IP + trailing slash variant | Separate path; does not consume non-trailing bucket |
| AC4 | Social link exhausted on IP-A + (`POST /auth/login` \| `GET /users/me/social-accounts` \| `DELETE /users/me/social-accounts/KAKAO`) on IP-A | Not 429 |
| AC4 | Social link exhausted on IP-A + `POST /users/me/social-accounts` on IP-B | Not 429 |
| AC4 | Repeated GET/DELETE on social accounts + subsequent 5 POST links on same IP | All 5 POST links pass |
| AC10 | Client `sort` contains only allowlisted names (excluding invalid `views` combo) | 200 in expected order |
| AC10 | Client `sort` mixes allowlisted + disallowed, or combines `views` with another sort | 400 `INVALID_INPUT_VALUE` |
| AC13 | Client `sort` absent + server sorting throws `PropertyReferenceException` or wrapped `PathElementException` | 500 `INTERNAL_SERVER_ERROR` + 1 operational alert |

### State transition testing

| Cases | From state | Event | To state | Forbidden transition |
|---|---|---|---|---|
| AC1, AC3 | Bucket has tokens (`remaining > 0`) | Matched request arrives | Passes; `remaining - 1` | Returning 429 while tokens remain |
| AC1, AC3 | Bucket exhausted (`remaining == 0`) | Matched request arrives before refill | Blocked (429 `RATE_LIMIT_EXCEEDED`), chain/verifier not invoked | Invoking downstream chain or social verifier |
| AC5 | Bucket exhausted (`remaining == 0`) | Elapsed time > refill interval (6.5 s for 10/min) | Refilled (>=1 token); request passes (200) | Remaining permanently blocked |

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
            jdbcTemplate.update(
                "UPDATE post SET created_at = ?, last_edited_at = ? WHERE id = ?",
                ts,
                ts,
                saved.id,
            )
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
                        .filter {
                            it.isFile &&
                                it.name.startsWith("application-") &&
                                !it.name.contains("secret", ignoreCase = true)
                        }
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

                    val baseQuery = "/posts?keyword=$tag&sort=createdAt,DESC"
                    val (s0, p0) = getJson("$baseQuery&page=0&size=$OVER_LIMIT_ONE", token)
                    val (s1, p1) = getJson("$baseQuery&page=1&size=$OVER_LIMIT_ONE", token)
                    val (s2, p2000) = getJson("$baseQuery&page=0&size=$OVER_LIMIT_LARGE", token)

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

    private object SortListCatalog {
        private val PARTY_PREFIXED = LEGACY_PARTY_NAMES.map { "party.$it" }
        private val POST_ALLOWED = listOf(
            "createdAt",
            "joined",
            "itinStart",
            "status",
            "progressStatus",
        ) + PARTY_PREFIXED
        private val POST_DISALLOWED = listOf(
            "content",
            "title",
            "isPublic",
            "author.nickname",
            "place.name",
            "party.content",
            "party.author.nickname",
        )
        private val PARTY_DISALLOWED = listOf(
            "content",
            "title",
            "isPublic",
            "author.nickname",
            "place.roadAddress",
        )
        private val MEMBER_ALLOWED = listOf("joinedAt") + PARTY_PREFIXED
        private val MEMBER_DISALLOWED = listOf(
            "role",
            "memberStatus",
            "statusChangedAt",
            "user.email",
            "post.title",
            "post.content",
        )
        private val APP_ALLOWED = listOf("statusChangedAt", "joinedAt") + PARTY_PREFIXED
        private val APP_DISALLOWED = listOf(
            "note",
            "status",
            "appliedAt",
            "applicant.email",
            "post.title",
            "post.content",
        )
        private val PLAN_USER_DISALLOWED = listOf(
            "title",
            "memo",
            "updatedAt",
            "createdAt",
            "owner.email",
            "place.name",
        )
        private val PLAN_ME_DISALLOWED = listOf(
            "title",
            "memo",
            "itinStart",
            "createdAt",
            "owner.email",
            "place.name",
        )
        private val NOTICE_DISALLOWED = listOf("title", "body", "id", "uuid", "lastEditedAt")
        private val USER_DISALLOWED = listOf(
            "email",
            "nickname",
            "externalId",
            "status",
            "role",
            "createdAt",
            "updatedAt",
        )

        fun build(f: SortFixture): List<ListSpec> =
            postLists(f) + partyLists(f) + memberLists(f) + applicationLists(f) + planNoticeUserLists(f)

        private fun postLists(f: SortFixture): List<ListSpec> {
            val extra = listOf("views", "deadline")
            return listOf(
                ListSpec(
                    "GET /posts", "/posts", f.memberToken,
                    "content", "uuid", "createdAt,DESC", POST_ALLOWED + extra, POST_DISALLOWED,
                ),
                ListSpec(
                    "GET /posts/author/{uuid}", "/posts/author/${f.host.uuid}", f.memberToken,
                    "content", "uuid", "createdAt,DESC", POST_ALLOWED, POST_DISALLOWED + extra,
                ),
                ListSpec(
                    "GET /users/me/posts", "/users/me/posts", f.hostToken,
                    "content", "uuid", "createdAt,DESC", POST_ALLOWED, POST_DISALLOWED + extra,
                ),
                ListSpec(
                    "GET /users/{uuid}/advanced-info", "/users/${f.host.uuid}/advanced-info", f.memberToken,
                    "posts.content", "uuid", "createdAt,DESC", POST_ALLOWED, POST_DISALLOWED + extra,
                ),
            )
        }

        private fun partyLists(f: SortFixture): List<ListSpec> = listOf(
            ListSpec(
                "GET /parties", "/parties", f.adminToken,
                "content", "uuid", "createdAt,DESC", LEGACY_PARTY_NAMES, PARTY_DISALLOWED,
            ),
            ListSpec(
                "GET /parties/plan/{uuid}", "/parties/plan/${f.planUuid}", f.adminToken,
                "content", "uuid", "createdAt,DESC", LEGACY_PARTY_NAMES, PARTY_DISALLOWED,
            ),
            ListSpec(
                "GET /admin/companions", "/admin/companions", f.adminToken,
                "content", "postUuid", "createdAt,DESC", LEGACY_PARTY_NAMES, PARTY_DISALLOWED,
            ),
            ListSpec(
                "GET /admin/plans/{uuid}/companions", "/admin/plans/${f.planUuid}/companions", f.adminToken,
                "content", "postUuid", "createdAt,DESC", LEGACY_PARTY_NAMES, PARTY_DISALLOWED,
            ),
        )

        private fun memberLists(f: SortFixture): List<ListSpec> = listOf(
            ListSpec(
                "GET /parties/user/{uuid}", "/parties/user/${f.member.uuid}", f.adminToken,
                "content", "uuid", "party.createdAt,DESC", MEMBER_ALLOWED, MEMBER_DISALLOWED,
            ),
            ListSpec(
                "GET /admin/users/{uuid}/companions", "/admin/users/${f.member.uuid}/companions", f.adminToken,
                "content", "postUuid", "party.createdAt,DESC", MEMBER_ALLOWED, MEMBER_DISALLOWED,
            ),
            ListSpec(
                "GET /users/me/parties", "/users/me/parties", f.memberToken,
                "content", "partyUuid", "joinedAt,DESC", MEMBER_ALLOWED, MEMBER_DISALLOWED,
            ),
            ListSpec(
                "GET /users/me/companions", "/users/me/companions", f.memberToken,
                "content", "postUuid", "joinedAt,DESC", MEMBER_ALLOWED, MEMBER_DISALLOWED,
            ),
        )

        private fun applicationLists(f: SortFixture): List<ListSpec> = listOf(
            ListSpec(
                "GET /users/me/applications", "/users/me/applications", f.applicantToken,
                "content", "partyUuid", "statusChangedAt,DESC", APP_ALLOWED, APP_DISALLOWED,
            ),
            ListSpec(
                "GET /notification-center/received-applications",
                "/notification-center/received-applications",
                f.hostToken,
                "applications",
                "partyUuid",
                "joinedAt,DESC",
                APP_ALLOWED,
                APP_DISALLOWED,
            ),
            ListSpec(
                "GET /notification-center/sent-applications",
                "/notification-center/sent-applications",
                f.applicantToken,
                "applications",
                "partyUuid",
                "statusChangedAt,DESC",
                APP_ALLOWED,
                APP_DISALLOWED,
            ),
        )

        private fun planNoticeUserLists(f: SortFixture): List<ListSpec> = listOf(
            ListSpec(
                "GET /plans/user/{uuid}", "/plans/user/${f.member.uuid}", f.adminToken,
                "content", "uuid", "itinStart,DESC", listOf("itinStart"), PLAN_USER_DISALLOWED,
            ),
            ListSpec(
                "GET /users/me/plans", "/users/me/plans", f.memberToken,
                "content", "uuid", "updatedAt,DESC", listOf("updatedAt"), PLAN_ME_DISALLOWED,
            ),
            ListSpec(
                "GET /notices", "/notices", f.memberToken,
                "content", "uuid", "createdAt,DESC", listOf("createdAt"), NOTICE_DISALLOWED,
            ),
            ListSpec(
                "GET /notification-center/notices", "/notification-center/notices", f.memberToken,
                "notices", "uuid", "createdAt,DESC", listOf("createdAt"), NOTICE_DISALLOWED,
            ),
            ListSpec(
                "GET /users", "/users", f.adminToken,
                "content", "uuid", "id,ASC", listOf("id"), USER_DISALLOWED,
            ),
        )
    }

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
        jdbcTemplate.update(
            "UPDATE post SET created_at = ?, last_edited_at = ? WHERE id = ?",
            ts,
            ts,
            saved.id,
        )
        memberRepository.save(CompanionMember(saved, host, CompanionRole.HOST, createdAt))
        memberRepository.save(CompanionMember.acceptedMember(saved, member, createdAt))
        chatRoomRepository.save(ChatRoom(saved))
        return saved
    }

    private fun seedPostsAndPlan(
        host: User,
        member: User,
        applicant: User,
        base: Instant,
    ): Pair<List<Post>, UUID> {
        val place1 = seedPlace("sl-p1", "AlphaPlace")
        val place2 = seedPlace("sl-p2", "BetaPlace")
        val p1 = seedPost(
            host, member, "Alpha", 2, 5,
            PostStatus.RECRUITING, base.plus(5, ChronoUnit.DAYS), base, place1,
        )
        val p2 = seedPost(
            host, member, "Beta", 2, 4,
            PostStatus.RECRUITMENT_COMPLETED, base.plus(10, ChronoUnit.DAYS), base.plusSeconds(10), null,
        )
        val p3 = seedPost(
            host, member, "Gamma", 3, 6,
            PostStatus.COMPLETED, base.plus(15, ChronoUnit.DAYS), base.plusSeconds(20), place2,
        )
        val cp1 = companionPlanRepository.save(CompanionPlan("PartyPlan1", "Seoul", 37.5, 127.0, p1))
        applicationRepository.save(CompanionApplication.submit(p1, applicant, "n1", base))
        applicationRepository.save(CompanionApplication.submit(p2, applicant, "n2", base.plusSeconds(10)))
        return listOf(p1, p2, p3) to cp1.uuid
    }

    private fun seedPersonalPlansAndNotices(member: User, base: Instant): List<Notice> {
        val plan1 = planRepository.saveAndFlush(
            Plan(
                "Plan1", base.plus(5, ChronoUnit.DAYS), base.plus(7, ChronoUnit.DAYS),
                "Seoul", 37.5, 127.0, owner = member,
            ),
        )
        val plan2 = planRepository.saveAndFlush(
            Plan(
                "Plan2", base.plus(10, ChronoUnit.DAYS), base.plus(12, ChronoUnit.DAYS),
                "Busan", 35.1, 129.0, owner = member,
            ),
        )
        val t10 = Timestamp.from(base.plusSeconds(10))
        jdbcTemplate.update("UPDATE plan SET updated_at = ? WHERE id = ?", Timestamp.from(base), plan1.id)
        jdbcTemplate.update("UPDATE plan SET updated_at = ? WHERE id = ?", t10, plan2.id)
        val n1 = noticeRepository.saveAndFlush(Notice("Notice1", "Body1"))
        val n2 = noticeRepository.saveAndFlush(Notice("Notice2", "Body2"))
        jdbcTemplate.update("UPDATE notice SET created_at = ? WHERE id = ?", Timestamp.from(base), n1.id)
        jdbcTemplate.update("UPDATE notice SET created_at = ? WHERE id = ?", t10, n2.id)
        return listOf(n2, n1)
    }

    private fun seedFixture(): SortFixture {
        val prefs = seedPreferences()
        val host = seedUser("slhost", Role.USER, prefs)
        val member = seedUser("slmem", Role.USER, prefs)
        val applicant = seedUser("slapp", Role.USER, prefs)
        val admin = seedUser("sladm", Role.ADMIN, prefs)
        val base = Instant.now().minus(ONE_DAY, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val (posts, planUuid) = seedPostsAndPlan(host, member, applicant, base)
        val notices = seedPersonalPlansAndNotices(member, base)
        return SortFixture(
            host = host,
            member = member,
            applicant = applicant,
            hostToken = jwtProvider.generateAccessToken(host.uuid, Role.USER),
            memberToken = jwtProvider.generateAccessToken(member.uuid, Role.USER),
            applicantToken = jwtProvider.generateAccessToken(applicant.uuid, Role.USER),
            adminToken = jwtProvider.generateAccessToken(admin.uuid, Role.ADMIN),
            postUuidsByAgeDesc = posts.reversed().map { it.uuid.toString() },
            noticeUuidsByAgeDesc = notices.map { it.uuid.toString() },
            planUuid = planUuid,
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
            lists = SortListCatalog.build(fixture)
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

## Questions

None.
