package com.dogGetDrunk.meetjyou.acceptance.companionapi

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
 * Races through the new routes on MySQL (H2 is READ COMMITTED and shows neither): complete against a
 * join request (AC9), delete against an approval (AC15) and the same-key one-request create (AC3).
 * Each pair runs freely, and also queued in both orders behind a held post row so the two really overlap.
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
class CompanionRouteRaceAcceptanceDockerTest : BehaviorSpec() {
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

    /** How two requests are made to overlap. */
    private enum class Order { FREE, FIRST_QUEUED, SECOND_QUEUED }

    init {
        extensions(SpringExtension())

        given("AC3 같은 멱등 키의 한 번 생성을 MySQL에서 동시에 보내면") {
            then("AC3 둘 다 같은 모집글을 받고 동행은 하나다") { repeat(ROUNDS) { sameKeyCreate() } }
        }
        Order.entries.forEach { order ->
            given("AC9 새 경로의 완료와 신청이 겹치면 ($order)") {
                then("AC9 $order: 완료되고 대기 신청이 남지 않는다") { repeat(ROUNDS) { completeVersusJoin(order) } }
            }
            given("AC15 삭제와 승인이 겹치면 ($order)") {
                then("AC15 $order: 새 경로의 승인과 겹쳐도 하나만 성공한다") {
                    repeat(ROUNDS) { deleteVersusApprove(order) { "/posts/${it.post}" } }
                }
                then("AC15 $order: 옛 경로의 승인과 겹쳐도 하나만 성공한다") {
                    repeat(ROUNDS) { deleteVersusApprove(order) { "/parties/${it.party}" } }
                }
            }
        }
    }

    private fun user(): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag))
    }

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null, key: String? = null): Reply {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        if (key != null) headers.set("Idempotency-Key", key)
        val response = rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
        val text = response.body
        val json = text?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        return Reply(response.statusCode.value(), text, json ?: mapper.createObjectNode())
    }

    private fun ok(reply: Reply): JsonNode {
        withClue(reply.toString()) { reply.success shouldBe true }
        return reply.json
    }

    private fun info(): Map<String, Any> {
        val start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        return mapOf(
            "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(2, ChronoUnit.DAYS).toString(), "location" to "Seoul",
        )
    }

    private fun scene(): Scene {
        val host = user()
        val party = ok(call(host, HttpMethod.POST, "/parties", info() + ("name" to "초안"))).path("uuid").asText()
        val post = ok(call(host, HttpMethod.POST, "/posts", POST_FIELDS + ("partyUuid" to party))).path("uuid").asText()
        return Scene(host, party, post, long("SELECT id FROM post WHERE legacy_party_uuid = ?", party))
    }

    private fun applicant(scene: Scene): User {
        val user = user()
        ok(join(scene, user))
        return user
    }

    private fun join(scene: Scene, user: User): Reply =
        call(user, HttpMethod.POST, "/posts/${scene.post}/join-requests", mapOf("applicationNote" to "같이 가요"))

    private fun long(sql: String, vararg args: Any): Long = jdbc.queryForObject(sql, Long::class.java, *args) ?: -1L

    private fun <A, B> overlap(order: Order, scene: Scene, first: () -> A, second: () -> B): Pair<A, B> = when (order) {
        Order.FREE -> together(first, second)
        Order.FIRST_QUEUED -> queued(scene.postId, first, second)
        Order.SECOND_QUEUED -> {
            val (b, a) = queued(scene.postId, second, first)
            a to b
        }
    }

    private fun <A, B> together(first: () -> A, second: () -> B): Pair<A, B> {
        val pool = Executors.newFixedThreadPool(2)
        try {
            val start = CountDownLatch(1)
            val a = pool.submit<A> { start.await(); first() }
            val b = pool.submit<B> { start.await(); second() }
            start.countDown()
            return a.get(WAIT_SECONDS, TimeUnit.SECONDS) to b.get(WAIT_SECONDS, TimeUnit.SECONDS)
        } finally {
            pool.shutdownNow()
        }
    }

    /** Holds the post row while [first] and then [second] arrive, then lets both go. */
    private fun <A, B> queued(postId: Long, first: () -> A, second: () -> B): Pair<A, B> {
        val pool = Executors.newFixedThreadPool(2)
        val gate = mysql.rootConnection()
        try {
            gate.autoCommit = false
            gate.createStatement().use { it.executeQuery("SELECT id FROM post WHERE id = $postId FOR UPDATE").close() }
            val a = pool.submit<A> { first() }
            awaitLockWaits(1)
            val b = pool.submit<B> { second() }
            awaitLockWaits(2)
            gate.rollback()
            return a.get(WAIT_SECONDS, TimeUnit.SECONDS) to b.get(WAIT_SECONDS, TimeUnit.SECONDS)
        } finally {
            gate.close()
            pool.shutdownNow()
        }
    }

    // Only widens the overlap: the cases judge the outcome, whatever the requests wait on.
    private fun awaitLockWaits(count: Int) {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_MILLIS
        while (mysql.countLockWaits() < count && System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun sameKeyCreate() {
        val host = user()
        val key = UUID.randomUUID().toString()
        val body = POST_FIELDS + ("companion" to info())
        val create = { call(host, HttpMethod.POST, "/posts", body, key) }

        val (a, b) = together(create, create)

        ok(a).path("uuid").asText() shouldBe ok(b).path("uuid").asText()
        long("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id) shouldBe 1L
        long("SELECT COUNT(*) FROM companion_member WHERE user_id = ?", host.id) shouldBe 1L
    }

    private fun completeVersusJoin(order: Order) {
        val scene = scene()
        val applicant = user()

        val (completion, join) = overlap(
            order, scene,
            { call(scene.host, HttpMethod.POST, "/posts/${scene.post}/complete") },
            { join(scene, applicant) },
        )

        withClue("complete $completion / join $join") {
            completion.success shouldBe true
            if (!join.success) {
                join.status shouldBe CONFLICT
                join.errorCode shouldBe "PARTY_COMPLETED"
            }
            long("SELECT COUNT(*) FROM post WHERE id = ? AND progress_status = 'COMPLETED'", scene.postId) shouldBe 1L
            long(APPLICATIONS_SQL, scene.postId, "PENDING") shouldBe 0L
            long(APPLICATIONS_SQL, scene.postId, "REJECTED") shouldBe if (join.success) 1L else 0L
        }
    }

    private fun deleteVersusApprove(order: Order, approvalBase: (Scene) -> String) {
        val scene = scene()
        val applicant = applicant(scene)
        val approval = "${approvalBase(scene)}/join-requests/${applicant.uuid}/approve"

        val (deletion, approve) = overlap(
            order, scene,
            { call(scene.host, HttpMethod.DELETE, "/posts/${scene.post}") },
            { call(scene.host, HttpMethod.POST, approval) },
        )

        withClue("delete $deletion / approve $approve") {
            if (deletion.success) deletedWhole(scene, applicant, approve) else keptWhole(scene, applicant, deletion, approve)
        }
    }

    private fun deletedWhole(scene: Scene, applicant: User, approve: Reply) {
        listOf(FORBIDDEN, NOT_FOUND) shouldContain approve.status
        long("SELECT COUNT(*) FROM post WHERE id = ?", scene.postId) shouldBe 0L
        CHILD_TABLES.forEach { table ->
            withClue(table) { long("SELECT COUNT(*) FROM $table WHERE post_id = ?", scene.postId) shouldBe 0L }
        }
        long(DELETED_PUSH_SQL, applicant.id) shouldBe 1L
    }

    private fun keptWhole(scene: Scene, applicant: User, deletion: Reply, approve: Reply) {
        deletion.status shouldBe CONFLICT
        deletion.errorCode shouldBe "COMPANION_HAS_MEMBERS"
        approve.success shouldBe true
        long("SELECT joined FROM post WHERE id = ?", scene.postId) shouldBe 2L
        long(JOINED_SQL, scene.postId, scene.host.id) shouldBe 1L
        long(JOINED_SQL, scene.postId, applicant.id) shouldBe 1L
        long("SELECT COUNT(*) FROM chat_room WHERE post_id = ?", scene.postId) shouldBe 1L
        long(DELETED_PUSH_SQL, applicant.id) shouldBe 0L
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val ROUNDS = 5
        private const val CAPACITY = 4
        private const val NICKNAME_LENGTH = 10
        private const val WAIT_SECONDS = 60L
        private const val LOCK_WAIT_MILLIS = 5_000L
        private const val POLL_MILLIS = 20L
        private const val STATUS_CLASS = 100
        private const val SUCCESS_CLASS = 2
        private const val FORBIDDEN = 403
        private const val NOT_FOUND = 404
        private const val CONFLICT = 409
        private const val APPLICATIONS_SQL = "SELECT COUNT(*) FROM companion_application WHERE post_id = ? AND status = ?"
        private const val JOINED_SQL =
            "SELECT COUNT(*) FROM companion_member WHERE post_id = ? AND user_id = ? AND member_status = 'JOINED'"
        private const val DELETED_PUSH_SQL =
            "SELECT COUNT(*) FROM notification_outbox WHERE user_id = ? AND type = 'PARTY_DELETED'"
        private val POST_FIELDS = mapOf<String, Any>("title" to "제주 한 바퀴", "content" to "본문", "isInstant" to false)
        private val CHILD_TABLES = listOf(
            "companion_member", "companion_application", "companion_plan", "chat_room", "comp_preference",
            "post_view_logs", "post_view_counts",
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
