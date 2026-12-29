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
