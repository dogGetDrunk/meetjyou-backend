package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.MeetjyouApplication
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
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
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Visibility and the single status on a Flyway-migrated MySQL: private posts stay out of the lounge (AC2,
 * AC3), a completion overlapping another status change is never undone (AC22), and the old sort names keep
 * their order (AC23). H2 builds its schema from the entities and is READ COMMITTED, so it shows neither the
 * migrated columns nor the race.
 */
@SpringBootTest(
    classes = [MeetjyouApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@MockBean(FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class)
class PostVisibilityAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var mapper: ObjectMapper

    private data class Reply(val status: Int, val body: String?, val json: JsonNode) {
        val errorCode: String? get() = json.path("errorCode").textValue()
        val success: Boolean get() = status / STATUS_CLASS == SUCCESS_CLASS
        override fun toString(): String = "$status $body"
    }

    private data class Scene(val host: User, val party: String, val post: String, val postId: Long)

    /** How the completion and the other status change are made to overlap. */
    private enum class Order { FREE, COMPLETION_QUEUED_FIRST, CHANGE_QUEUED_FIRST }

    private enum class Completion { STATUS_ROUTE, NEW_ROUTE, OLD_ROUTE }

    init {
        extensions(SpringExtension())

        given("AC2 MySQL의 라운지 목록과 비공개 모집글") {
            CONDITIONS.forEach { condition ->
                then("AC2 '$condition': 공개 글만 나오고 전체 건수에도 공개 글만 들어간다") { leftOut(condition) }
            }
        }
        given("AC3 MySQL에서 공개 여부 수정") {
            then("AC3 공개하면 나오고 비공개로 바꾸면 사라진다") { switches() }
        }
        Order.entries.forEach { order ->
            Completion.entries.forEach { completion ->
                given("AC22 완료와 다른 상태 변경이 겹치면 ($order, $completion)") {
                    listOf(RECRUITING, CLOSED).forEach { rival ->
                        then("AC22 $order, $completion, $rival: 완료가 되돌아가지 않는다") {
                            repeat(ROUNDS) { completionWins(order, completion, rival) }
                        }
                    }
                }
            }
        }
        given("AC23 MySQL에서 옛 이름 정렬") {
            SORTS.forEach { (sort, expected) ->
                then("AC23 '$sort': 지금과 같은 순서다") { oldOrder(sort, expected) }
            }
        }
    }

    private fun tag(): String = List(TAG_LENGTH) { ('a'..'z').random() }.joinToString("")

    private fun user(): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag))
    }

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null): Reply {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        val response = rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
        val text = response.body
        val json = text?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        return Reply(response.statusCode.value(), text, json ?: mapper.createObjectNode())
    }

    private fun ok(reply: Reply): JsonNode {
        withClue(reply.toString()) { reply.success shouldBe true }
        return reply.json
    }

    private fun write(title: String, isPublic: Boolean, daysAhead: Long = 2, host: User = user()): Scene {
        val start = Instant.now().plus(daysAhead, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val companion = mapOf(
            "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(2, ChronoUnit.DAYS).toString(), "location" to "Seoul",
        )
        val body = mapOf(
            "title" to title, "content" to "본문", "isInstant" to false, "isPublic" to isPublic,
            "companion" to companion,
        )
        val created = ok(call(host, HttpMethod.POST, "/posts", body))
        val post = created.path("uuid").asText()
        val id = jdbc.queryForObject("SELECT id FROM post WHERE uuid = ?", Long::class.java, post) ?: error("no post row")
        return Scene(host, created.path("chatRoom").path("partyUuid").asText(), post, id)
    }

    private fun page(query: String, user: User = user()): JsonNode = ok(call(user, HttpMethod.GET, "/posts?$query"))

    private fun uuids(page: JsonNode, key: String = "uuid"): List<String> =
        page.path("content").map { it.path(key).asText() }

    private fun total(query: String): Long {
        val page = page("$query&size=1")
        return (page.get("totalElements") ?: page.path("page").path("totalElements")).asLong()
    }

    private fun leftOut(condition: String) {
        val tag = tag()
        val query = condition.replace(TAG_SLOT, tag)
        val before = total(query)
        val listed = write(tag, isPublic = true)
        val unlisted = write(tag, isPublic = false)

        val seen = uuids(page("$query&size=$BIG_PAGE"))

        seen shouldContain listed.post
        seen shouldNotContain unlisted.post
        total(query) shouldBe before + 1
    }

    private fun switches() {
        val tag = tag()
        val scene = write(tag, isPublic = false)

        listOf(true, false, true).forEach { isPublic ->
            val edit = mapOf("title" to tag, "content" to "본문", "isInstant" to false, "isPublic" to isPublic)
            ok(call(scene.host, HttpMethod.PUT, "/posts/${scene.post}", edit))

            withClue("isPublic=$isPublic") {
                uuids(page("keyword=$tag")) shouldBe if (isPublic) listOf(scene.post) else emptyList()
                (scene.post in uuids(page("size=$BIG_PAGE"))) shouldBe isPublic
            }
        }
    }

    private fun setStatus(scene: Scene, status: String): Reply =
        call(scene.host, HttpMethod.PATCH, "/posts/${scene.post}/status", mapOf("status" to status))

    private fun complete(scene: Scene, completion: Completion): Reply = when (completion) {
        Completion.STATUS_ROUTE -> setStatus(scene, COMPLETED)
        Completion.NEW_ROUTE -> call(scene.host, HttpMethod.POST, "/posts/${scene.post}/complete")
        Completion.OLD_ROUTE -> call(scene.host, HttpMethod.POST, "/parties/${scene.party}/complete")
    }

    private fun completionWins(order: Order, completion: Completion, rival: String) {
        val scene = write(tag(), isPublic = true)
        // Starts from the other value, so the rival request really writes.
        if (rival == RECRUITING) ok(setStatus(scene, CLOSED))

        val (completed, changed) = overlap(order, scene, { complete(scene, completion) }, { setStatus(scene, rival) })

        withClue("complete $completed / change $changed") {
            completed.success shouldBe true
            if (!changed.success) {
                changed.status shouldBe CONFLICT
                changed.errorCode shouldBe "PARTY_COMPLETED"
            }
            val shown = ok(call(scene.host, HttpMethod.GET, "/posts/${scene.post}"))
            shown.path("status").asText() shouldBe COMPLETED
            shown.path("postStatus").asText() shouldBe CLOSED
            setStatus(scene, rival).errorCode shouldBe "PARTY_COMPLETED"
        }
    }

    private fun overlap(
        order: Order, scene: Scene, completion: () -> Reply, change: () -> Reply,
    ): Pair<Reply, Reply> = when (order) {
        Order.FREE -> together(completion, change)
        Order.COMPLETION_QUEUED_FIRST -> queued(scene.postId, completion, change)
        Order.CHANGE_QUEUED_FIRST -> {
            val (changed, completed) = queued(scene.postId, change, completion)
            completed to changed
        }
    }

    private fun together(first: () -> Reply, second: () -> Reply): Pair<Reply, Reply> {
        val pool = Executors.newFixedThreadPool(2)
        try {
            val start = CountDownLatch(1)
            val a = pool.submit<Reply> { start.await(); first() }
            val b = pool.submit<Reply> { start.await(); second() }
            start.countDown()
            return a.get(WAIT_SECONDS, TimeUnit.SECONDS) to b.get(WAIT_SECONDS, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
    }

    /** Holds the post row while [first] and then [second] arrive, then lets both go. */
    private fun queued(postId: Long, first: () -> Reply, second: () -> Reply): Pair<Reply, Reply> {
        val pool = Executors.newFixedThreadPool(2)
        val gate = mysql.rootConnection()
        try {
            gate.autoCommit = false
            gate.createStatement().use { it.executeQuery("SELECT id FROM post WHERE id = $postId FOR UPDATE").close() }
            val a = pool.submit<Reply> { first() }
            awaitLockWaits(1)
            val b = pool.submit<Reply> { second() }
            awaitLockWaits(2)
            gate.rollback()
            return a.get(WAIT_SECONDS, TimeUnit.SECONDS) to b.get(WAIT_SECONDS, TimeUnit.SECONDS)
        } finally {
            gate.close()
            pool.shutdownNow()
        }
    }

    // Only widens the overlap: the case judges the outcome, whatever the requests wait on.
    private fun awaitLockWaits(count: Int) {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_MILLIS
        while (mysql.countLockWaits() < count && System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun oldOrder(sort: String, expected: List<String>) {
        val host = user()
        val tag = tag()
        val labels = STAGES.associate { (label, day, status) ->
            val scene = write(tag, isPublic = true, daysAhead = day, host = host)
            if (status == CLOSED) ok(setStatus(scene, CLOSED))
            if (status == COMPLETED) ok(complete(scene, Completion.OLD_ROUTE))
            scene.post to label
        }
        val order = "size=$BIG_PAGE&sort=$sort&sort=party.itinStart,asc"
        val lists = mutableListOf("/posts?" to "uuid", "/posts?keyword=$tag&" to "uuid", "/posts/author/${host.uuid}?" to "uuid")
        // Memberships never had the post's own column names.
        if (sort.startsWith("party.")) lists += "/users/me/companions?" to "postUuid"

        lists.forEach { (path, key) ->
            val seen = uuids(ok(call(host, HttpMethod.GET, "$path$order")), key)
            withClue(path) { seen.mapNotNull { labels[it] } shouldBe expected }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val ROUNDS = 3
        private const val CAPACITY = 4
        private const val BIG_PAGE = 1_000
        private const val TAG_LENGTH = 8
        private const val NICKNAME_LENGTH = 10
        private const val WAIT_SECONDS = 60L
        private const val LOCK_WAIT_MILLIS = 5_000L
        private const val POLL_MILLIS = 20L
        private const val STATUS_CLASS = 100
        private const val SUCCESS_CLASS = 2
        private const val CONFLICT = 409
        private const val TAG_SLOT = "TAG"
        private const val RECRUITING = "RECRUITING"
        private const val CLOSED = "RECRUITMENT_COMPLETED"
        private const val COMPLETED = "COMPLETED"
        private val CONDITIONS = listOf(
            "sort=createdAt,desc", "sort=createdAt,asc", "sort=views", "sort=deadline", "sort=joined,desc",
            "sort=party.place.name,asc", "keyword=TAG", "keyword=TAG&sort=views", "keyword=TAG&sort=deadline",
            "isInstant=false",
        )

        private const val DONE_2 = "완료 2일 뒤"
        private const val CLOSED_3 = "마감 3일 뒤"
        private const val OPEN_4 = "모집 4일 뒤"
        private const val OPEN_5 = "모집 5일 뒤"
        private const val DONE_6 = "완료 6일 뒤"
        private val STAGES = listOf(
            Triple(OPEN_5, 5L, RECRUITING), Triple(DONE_2, 2L, COMPLETED), Triple(CLOSED_3, 3L, CLOSED),
            Triple(DONE_6, 6L, COMPLETED), Triple(OPEN_4, 4L, RECRUITING),
        )
        private val COMPLETED_FIRST = listOf(DONE_2, DONE_6, CLOSED_3, OPEN_4, OPEN_5)
        private val COMPLETED_LAST = listOf(CLOSED_3, OPEN_4, OPEN_5, DONE_2, DONE_6)
        private val CLOSED_FIRST = listOf(DONE_2, CLOSED_3, DONE_6, OPEN_4, OPEN_5)
        private val OPEN_FIRST = listOf(OPEN_4, OPEN_5, DONE_2, CLOSED_3, DONE_6)
        private val SORTS = mapOf(
            "party.progressStatus,asc" to COMPLETED_FIRST, "party.progressStatus,desc" to COMPLETED_LAST,
            "party.recruitmentStatus,asc" to CLOSED_FIRST, "party.recruitmentStatus,desc" to OPEN_FIRST,
            "progressStatus,asc" to COMPLETED_FIRST, "progressStatus,desc" to COMPLETED_LAST,
            "status,asc" to OPEN_FIRST, "status,desc" to CLOSED_FIRST,
        )

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
        }
    }
}
