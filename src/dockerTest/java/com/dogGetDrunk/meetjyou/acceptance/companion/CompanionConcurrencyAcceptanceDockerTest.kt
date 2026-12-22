package com.dogGetDrunk.meetjyou.acceptance.companion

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
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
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
 * Races through the old HTTP routes on MySQL, where REPEATABLE READ and gap locks exist (H2 has
 * neither). Each pair starts together over several rounds; the outcomes are the ones the existing
 * race tests pin, now with the post row as the one root lock (AC19), and the same-key publish
 * returns the same post (AC8).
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
class CompanionConcurrencyAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var mapper: ObjectMapper

    private data class Reply(val status: Int, val body: String?, val json: JsonNode) {
        val errorCode: String? get() = json.path("errorCode").textValue()
        val success: Boolean get() = status / STATUS_CLASS == SUCCESS_CLASS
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
        withClue("HTTP ${reply.status} ${reply.body}") { reply.success shouldBe true }
        return reply.json
    }

    private fun companion(host: User): UUID {
        val start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val body = mapOf(
            "name" to "파티", "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(2, ChronoUnit.DAYS).toString(), "location" to "Seoul",
        )
        return UUID.fromString(ok(call(host, HttpMethod.POST, "/parties", body)).path("uuid").asText())
    }

    private fun publish(host: User, party: UUID, key: String? = null): Reply {
        val body = mapOf("partyUuid" to party.toString(), "title" to "모집글", "content" to "본문", "isInstant" to false)
        return call(host, HttpMethod.POST, "/posts", body, key)
    }

    private fun requestJoin(applicant: User, party: UUID): Reply =
        call(applicant, HttpMethod.POST, "/parties/$party/join-requests", mapOf("applicationNote" to "같이 가요"))

    private fun complete(host: User, party: UUID): Reply = call(host, HttpMethod.POST, "/parties/$party/complete")

    private fun <A, B> race(first: () -> A, second: () -> B): Pair<A, B> {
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

    private fun long(sql: String, vararg args: Any): Long = jdbc.queryForObject(sql, Long::class.java, *args) ?: -1L

    private fun text(sql: String, party: UUID): String? = jdbc.queryForObject(sql, String::class.java, party.toString())

    private fun sameKeyPublish() {
        val host = user()
        val party = companion(host)
        val key = UUID.randomUUID().toString()

        val (a, b) = race({ publish(host, party, key) }, { publish(host, party, key) })

        ok(a).path("uuid").asText() shouldBe ok(b).path("uuid").asText()
        long("SELECT COUNT(*) FROM post WHERE legacy_party_uuid = ? AND hidden = FALSE", party.toString()) shouldBe 1L
    }

    private fun completeVersusJoin() {
        val host = user()
        val applicant = user()
        val party = companion(host)

        val (completion, join) = race({ complete(host, party) }, { requestJoin(applicant, party) })

        withClue("complete ${completion.status} ${completion.body}") { completion.success shouldBe true }
        withClue("join ${join.status} ${join.body}") {
            (join.success || (join.status == CONFLICT && join.errorCode == "PARTY_COMPLETED")) shouldBe true
        }
        text(PROGRESS_SQL, party) shouldBe "COMPLETED"
        long(PENDING_SQL, party.toString()) shouldBe 0L
    }

    private fun samePairJoins() {
        val host = user()
        val applicant = user()
        val party = companion(host)

        val (a, b) = race({ requestJoin(applicant, party) }, { requestJoin(applicant, party) })

        withClue("${a.status} ${a.body} / ${b.status} ${b.body}") { (a.success && b.success) shouldBe true }
        long(APPLICATIONS_OF_SQL, party.toString(), applicant.id) shouldBe 1L
        long(PENDING_SQL, party.toString()) shouldBe 1L
    }

    private fun updateVersusComplete() {
        val host = user()
        val party = companion(host)
        val post = ok(publish(host, party)).path("uuid").asText()
        val edit = mapOf("title" to "수정", "content" to "수정 내용", "isInstant" to false)

        val (update, completion) = race({ call(host, HttpMethod.PUT, "/posts/$post", edit) }, { complete(host, party) })

        withClue("complete ${completion.status} ${completion.body}") { completion.success shouldBe true }
        withClue("update ${update.status} ${update.body}") {
            (update.success || (update.status == CONFLICT && update.errorCode == "PARTY_COMPLETED")) shouldBe true
        }
        text(PROGRESS_SQL, party) shouldBe "COMPLETED"
        text("SELECT status FROM post WHERE legacy_party_uuid = ?", party) shouldBe "RECRUITMENT_COMPLETED"
    }

    private fun approveVersusWithdraw() {
        val host = user()
        val applicant = user()
        val party = companion(host)
        ok(requestJoin(applicant, party))

        val (approve, withdraw) = race(
            { call(host, HttpMethod.POST, "/parties/$party/join-requests/${applicant.uuid}/approve") },
            { call(applicant, HttpMethod.DELETE, "/users/me") },
        )

        withClue("approve ${approve.status} ${approve.body} / withdraw ${withdraw.status} ${withdraw.body}") {
            (approve.status < SERVER_ERROR) shouldBe true
            approve.errorCode shouldNotBe RETRY_CODE
            (withdraw.success || (withdraw.status == CONFLICT && withdraw.errorCode == RETRY_CODE)) shouldBe true
            long(JOINED_MISMATCH_SQL, party.toString()) shouldBe 0L
            val joined = long(APPLICANT_JOINED_SQL, party.toString(), applicant.id)
            if (withdraw.success) joined shouldBe 0L else joined shouldBe 1L
        }
    }

    init {
        extensions(SpringExtension())

        given("AC8 같은 멱등 키의 옛 POST /posts를 MySQL에서 동시에 보내면") {
            then("AC8 둘 다 같은 모집글을 받고 보이는 모집글은 하나다") { repeat(ROUNDS) { sameKeyPublish() } }
        }
        given("AC19 모집글 행 → 신청 → 멤버십 순서의 경합") {
            then("AC19 완료와 신청: 대기 신청이 완료된 동행에 남지 않는다") { repeat(ROUNDS) { completeVersusJoin() } }
            then("AC19 같은 쌍의 동시 신청: 둘 다 성공하고 대기 신청은 하나다") { repeat(ROUNDS) { samePairJoins() } }
            then("AC19 모집글 수정과 완료: 교착 없이 완료되고 모집글이 마감된다") { repeat(ROUNDS) { updateVersusComplete() } }
            then("AC19 승인과 탈퇴: 인원 수가 멤버십과 맞고 탈퇴한 신청자는 멤버가 아니다") {
                repeat(ROUNDS) { approveVersusWithdraw() }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val ROUNDS = 5
        private const val CAPACITY = 4
        private const val NICKNAME_LENGTH = 10
        private const val WAIT_SECONDS = 30L
        private const val STATUS_CLASS = 100
        private const val SUCCESS_CLASS = 2
        private const val CONFLICT = 409
        private const val SERVER_ERROR = 500
        private const val RETRY_CODE = "CONCURRENT_REQUEST_CONFLICT"
        private const val PROGRESS_SQL = "SELECT progress_status FROM post WHERE legacy_party_uuid = ?"
        private const val PENDING_SQL = """SELECT COUNT(*) FROM companion_application a JOIN post p ON p.id = a.post_id
            WHERE p.legacy_party_uuid = ? AND a.status = 'PENDING'"""
        private const val APPLICATIONS_OF_SQL = """SELECT COUNT(*) FROM companion_application a
            JOIN post p ON p.id = a.post_id WHERE p.legacy_party_uuid = ? AND a.applicant_id = ?"""
        private const val JOINED_MISMATCH_SQL = """SELECT p.joined - (SELECT COUNT(*) FROM companion_member m
            WHERE m.post_id = p.id AND m.member_status = 'JOINED') FROM post p WHERE p.legacy_party_uuid = ?"""
        private const val APPLICANT_JOINED_SQL = """SELECT COUNT(*) FROM companion_member m JOIN post p ON p.id = m.post_id
            WHERE p.legacy_party_uuid = ? AND m.user_id = ? AND m.member_status = 'JOINED'"""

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
