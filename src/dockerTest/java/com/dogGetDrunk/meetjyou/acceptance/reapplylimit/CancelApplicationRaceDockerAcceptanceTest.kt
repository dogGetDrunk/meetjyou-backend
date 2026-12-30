package com.dogGetDrunk.meetjyou.acceptance.reapplylimit

import com.dogGetDrunk.meetjyou.MeetjyouApplication
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.sql.Connection
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Real-MySQL acceptance tests for concurrent cancel vs approve (AC16) and cancel vs reject (AC21).
 * Contenders are ordered deterministically with JDBC row locks and verified via
 * performance_schema.data_lock_waits.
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
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class CancelApplicationRaceDockerAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var members: CompanionMemberRepository
    @Autowired private lateinit var chatRooms: ChatRoomRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var objectMapper: ObjectMapper

    private data class Scene(val post: Post, val host: User, val applicant: User, val pendingId: Long)

    private fun createUser(): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(TAG_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    private fun call(method: HttpMethod, path: String, user: User, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun apply(post: Post, applicant: User): ResponseEntity<String> =
        call(
            HttpMethod.POST,
            "/parties/${post.legacyPartyUuid}/join-requests",
            applicant,
            mapOf("applicationNote" to "hi"),
        )

    private fun cancel(s: Scene): ResponseEntity<String> =
        call(HttpMethod.DELETE, "/parties/${s.post.legacyPartyUuid}/join-requests/me", s.applicant)

    private fun approve(s: Scene): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/join-requests/${s.applicant.uuid}/approve", s.host)

    private fun reject(s: Scene): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/join-requests/${s.applicant.uuid}/reject", s.host)

    private fun seed(priorRejection: Boolean): Scene {
        val host = createUser()
        val applicant = createUser()
        val now = Instant.now()
        val post = Post(
            itinStart = now.plus(TRIP_START_DAYS, ChronoUnit.DAYS),
            itinFinish = now.plus(TRIP_FINISH_DAYS, ChronoUnit.DAYS),
            destination = DESTINATION,
            joined = INITIAL_JOINED,
            capacity = DEFAULT_CAPACITY,
            title = PARTY_TITLE,
        )
        post.publish(host, PARTY_TITLE, POST_CONTENT, isInstant = false)
        val saved = posts.save(post)
        members.save(CompanionMember(saved, host, CompanionRole.HOST))
        chatRooms.save(ChatRoom(post = saved))
        if (priorRejection) {
            apply(saved, applicant).statusCode shouldBe HttpStatus.CREATED
            call(HttpMethod.POST, "/parties/${saved.legacyPartyUuid}/join-requests/${applicant.uuid}/reject", host)
                .statusCode shouldBe HttpStatus.NO_CONTENT
            val firstId = latestApplicationId(saved, applicant)
            jdbc.update(
                "UPDATE companion_application SET status_changed_at = ? WHERE id = ?",
                Timestamp.from(now.minus(REJECT_WAIT_LONG)), firstId,
            )
        }
        apply(saved, applicant).statusCode shouldBe HttpStatus.CREATED
        return Scene(saved, host, applicant, latestApplicationId(saved, applicant))
    }

    private fun latestApplicationId(post: Post, applicant: User): Long =
        jdbc.queryForObject(
            "SELECT MAX(id) FROM companion_application WHERE post_id = ? AND applicant_id = ?",
            Long::class.java, post.id, applicant.id,
        ) ?: error("application missing")

    private fun statusOf(id: Long): String =
        jdbc.queryForObject("SELECT status FROM companion_application WHERE id = ?", String::class.java, id)
            ?: error("application missing")

    private fun rejectedCount(s: Scene): Int =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM companion_application WHERE post_id = ? AND applicant_id = ? AND status = ?",
            Int::class.java, s.post.id, s.applicant.id, STATUS_REJECTED,
        ) ?: 0

    private fun rejectedOutboxCount(s: Scene): Int =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM notification_outbox WHERE type = ? AND dedup_key LIKE ?",
            Int::class.java, TYPE_REJECTED, "join_rejected:${s.post.legacyPartyUuid}:${s.applicant.uuid}:%",
        ) ?: 0

    private fun memberStatus(s: Scene): String? =
        jdbc.queryForList(
            "SELECT member_status FROM companion_member WHERE post_id = ? AND user_id = ?",
            String::class.java, s.post.id, s.applicant.id,
        ).singleOrNull()

    private fun joinedCount(s: Scene): Int =
        jdbc.queryForObject("SELECT joined FROM post WHERE id = ?", Int::class.java, s.post.id) ?: 0

    private fun errorCode(response: ResponseEntity<String>): String =
        objectMapper.readTree(response.body).path("errorCode").asText()

    private fun holdRowLock(table: String, id: Long): Connection {
        val connection = mysql.rootConnection()
        connection.autoCommit = false
        connection.prepareStatement("SELECT id FROM $table WHERE id = ? FOR UPDATE").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rs -> check(rs.next()) { "row $table#$id missing" } }
        }
        return connection
    }

    private fun holdRejectGapLock(postId: Long): Connection {
        val connection = mysql.rootConnection()
        connection.autoCommit = false
        connection.prepareStatement(LOCK_REJECTED_GAP_SQL).use { statement ->
            statement.setLong(1, postId)
            statement.setString(2, STATUS_REJECTED)
            statement.executeQuery().use { rs ->
                while (rs.next()) {
                    rs.getLong(1)
                }
            }
        }
        return connection
    }

    private fun awaitLockWaits(table: String, expected: Int) {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            if (mysql.countLockWaitsOn(table) >= expected) return
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
        throw AssertionError("Timed out waiting for $expected lock wait(s) on $table")
    }

    private fun raceCancelVsApprove(
        cancelFirst: Boolean,
        s: Scene,
    ): Pair<ResponseEntity<String>, ResponseEntity<String>> {
        val executor = Executors.newFixedThreadPool(2)
        val holder = holdRowLock(TABLE_APPLICATION, s.pendingId)
        try {
            val first = executor.submit<ResponseEntity<String>> { if (cancelFirst) cancel(s) else approve(s) }
            awaitLockWaits(TABLE_APPLICATION, 1)
            val second = executor.submit<ResponseEntity<String>> { if (cancelFirst) approve(s) else cancel(s) }
            awaitLockWaits(TABLE_POST, 1)
            holder.rollback()
            val firstResponse = first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val secondResponse = second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            return if (cancelFirst) firstResponse to secondResponse else secondResponse to firstResponse
        } finally {
            holder.close()
            executor.shutdownNow()
        }
    }

    private fun raceCancelWinsOverReject(s: Scene): Pair<ResponseEntity<String>, ResponseEntity<String>> {
        val executor = Executors.newFixedThreadPool(2)
        val holder = holdRowLock(TABLE_APPLICATION, s.pendingId)
        try {
            val cancelFuture = executor.submit<ResponseEntity<String>> { cancel(s) }
            awaitLockWaits(TABLE_APPLICATION, 1)
            val rejectFuture = executor.submit<ResponseEntity<String>> { reject(s) }
            awaitLockWaits(TABLE_APPLICATION, 2)
            holder.rollback()
            return cancelFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to
                rejectFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } finally {
            holder.close()
            executor.shutdownNow()
        }
    }

    private fun raceRejectWinsOverCancel(s: Scene): Pair<ResponseEntity<String>, ResponseEntity<String>> {
        val executor = Executors.newFixedThreadPool(2)
        val holder = holdRejectGapLock(s.post.id)
        try {
            val rejectFuture = executor.submit<ResponseEntity<String>> { reject(s) }
            awaitLockWaits(TABLE_APPLICATION, 1)
            val cancelFuture = executor.submit<ResponseEntity<String>> { cancel(s) }
            awaitLockWaits(TABLE_POST, 1)
            holder.rollback()
            val rejectResponse = rejectFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val cancelResponse = cancelFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            return cancelResponse to rejectResponse
        } finally {
            holder.close()
            executor.shutdownNow()
        }
    }

    init {
        extensions(SpringExtension())

        given("AC16: concurrent cancel and approve on real MySQL") {
            `when`("cancel wins the application lock") {
                then("cancel returns 204, approve returns 404, no membership is created, and status is CANCELLED") {
                    val s = seed(priorRejection = false)

                    val (cancelResponse, approveResponse) = raceCancelVsApprove(cancelFirst = true, s = s)

                    cancelResponse.statusCode shouldBe HttpStatus.NO_CONTENT
                    approveResponse.statusCode shouldBe HttpStatus.NOT_FOUND
                    errorCode(approveResponse) shouldBe CODE_REQUEST_NOT_FOUND
                    statusOf(s.pendingId) shouldBe STATUS_CANCELLED
                    memberStatus(s) shouldBe null
                    joinedCount(s) shouldBe INITIAL_JOINED
                }
            }

            `when`("approve wins the application lock") {
                then("approve returns 204, cancel returns 409, membership is JOINED, and status is ACCEPTED") {
                    val s = seed(priorRejection = false)

                    val (cancelResponse, approveResponse) = raceCancelVsApprove(cancelFirst = false, s = s)

                    approveResponse.statusCode shouldBe HttpStatus.NO_CONTENT
                    cancelResponse.statusCode shouldBe HttpStatus.CONFLICT
                    errorCode(cancelResponse) shouldBe CODE_CANCEL_NOT_ALLOWED
                    statusOf(s.pendingId) shouldBe STATUS_ACCEPTED
                    memberStatus(s) shouldBe STATUS_JOINED
                    joinedCount(s) shouldBe INITIAL_JOINED + 1
                }
            }
        }

        given("AC21: concurrent cancel and reject on a first application on real MySQL") {
            `when`("cancel wins") {
                then("cancel returns 204, reject returns 404, rejected count and alerts stay 0") {
                    val s = seed(priorRejection = false)

                    val (cancelResponse, rejectResponse) = raceCancelWinsOverReject(s)

                    cancelResponse.statusCode shouldBe HttpStatus.NO_CONTENT
                    rejectResponse.statusCode shouldBe HttpStatus.NOT_FOUND
                    errorCode(rejectResponse) shouldBe CODE_REQUEST_NOT_FOUND
                    statusOf(s.pendingId) shouldBe STATUS_CANCELLED
                    rejectedCount(s) shouldBe 0
                    rejectedOutboxCount(s) shouldBe 0
                }
            }

            `when`("reject wins") {
                then("reject returns 204, cancel returns 409, rejected count and alerts become 1") {
                    val s = seed(priorRejection = false)

                    val (cancelResponse, rejectResponse) = raceRejectWinsOverCancel(s)

                    rejectResponse.statusCode shouldBe HttpStatus.NO_CONTENT
                    cancelResponse.statusCode shouldBe HttpStatus.CONFLICT
                    errorCode(cancelResponse) shouldBe CODE_CANCEL_NOT_ALLOWED
                    statusOf(s.pendingId) shouldBe STATUS_REJECTED
                    rejectedCount(s) shouldBe 1
                    rejectedOutboxCount(s) shouldBe 1
                }
            }
        }

        given("AC21: concurrent cancel and reject on a re-application after one prior rejection on real MySQL") {
            `when`("cancel wins") {
                then("cancel returns 204, reject returns 404, rejected count and alerts stay 1") {
                    val s = seed(priorRejection = true)

                    val (cancelResponse, rejectResponse) = raceCancelWinsOverReject(s)

                    cancelResponse.statusCode shouldBe HttpStatus.NO_CONTENT
                    rejectResponse.statusCode shouldBe HttpStatus.NOT_FOUND
                    errorCode(rejectResponse) shouldBe CODE_REQUEST_NOT_FOUND
                    statusOf(s.pendingId) shouldBe STATUS_CANCELLED
                    rejectedCount(s) shouldBe 1
                    rejectedOutboxCount(s) shouldBe 1
                }
            }

            `when`("reject wins") {
                then("reject returns 204, cancel returns 409, rejected count and alerts become 2") {
                    val s = seed(priorRejection = true)

                    val (cancelResponse, rejectResponse) = raceRejectWinsOverCancel(s)

                    rejectResponse.statusCode shouldBe HttpStatus.NO_CONTENT
                    cancelResponse.statusCode shouldBe HttpStatus.CONFLICT
                    errorCode(cancelResponse) shouldBe CODE_CANCEL_NOT_ALLOWED
                    statusOf(s.pendingId) shouldBe STATUS_REJECTED
                    rejectedCount(s) shouldBe 2
                    rejectedOutboxCount(s) shouldBe 2
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.datasource.hikari.minimum-idle") { MIN_IDLE }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.flyway.enabled") { "false" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.security.user.name") { "test" }
            registry.add("spring.security.user.password") { "test" }
            registry.add("server.address") { "127.0.0.1" }
            registry.add("management.server.address") { "127.0.0.1" }
            registry.add("dns.url") { "http://localhost" }
            registry.add("oracle.oci.bucket-name") { "test-bucket" }
            registry.add("oracle.oci.namespace") { "test-namespace" }
            registry.add("oracle.oci.par-expiration-minutes") { "60" }
            registry.add("oracle.oci.region") { "ap-seoul-1" }
            registry.add("oracle.oci.auth.mode") { "FILE" }
            registry.add("oracle.oci.auth.config-file-path") { "/tmp/fake-oci-config" }
            registry.add("oracle.oci.auth.profile") { "DEFAULT" }
            registry.add("jwt.issuer") { "test-issuer" }
            registry.add("jwt.access-expiration") { "1800000" }
            registry.add("jwt.refresh-expiration") { "2592000000000" }
            registry.add("jwt.secret-key") { "dGVzdC1qd3Qtc2VjcmV0LWtleS1mb3ItaW50ZWdyYXRpb24tdGVzdCE=" }
            registry.add("jwt.rotation-overlap-seconds") { "30" }
            registry.add("auth.kakao.issuer") { "https://kauth.kakao.com" }
            registry.add("auth.kakao.jwks-uri") { "https://kauth.kakao.com/oauth/keys" }
            registry.add("auth.kakao.access-token-info-uri") { "https://kauth.kakao.com/v1/user/access_token_info" }
            registry.add("auth.kakao.user-info-uri") { "https://kapi.kakao.com/v2/user/me" }
            registry.add("auth.kakao.client-id") { "test-client-id" }
            registry.add("auth.kakao.app-id") { "12345678" }
            registry.add("auth.kakao.clock-skew-seconds") { "60" }
            registry.add("auth.kakao.jwk-cache-ttl-minutes") { "60" }
            registry.add("auth.google.issuer") { "https://accounts.google.com" }
            registry.add("auth.google.clients.android") { "test-android-client" }
            registry.add("auth.google.clients.web") { "test-web-client" }
            registry.add("auth.google.clients.ios") { "test-ios-client" }
            registry.add("auth.apple.issuer") { "https://appleid.apple.com" }
            registry.add("auth.apple.jwks-uri") { "https://appleid.apple.com/auth/keys" }
            registry.add("auth.apple.client-id") { "test-apple-client" }
            registry.add("auth.apple.clock-skew-seconds") { "60" }
            registry.add("auth.apple.jwk-cache-ttl-minutes") { "60" }
            registry.add("WEBSOCKET_ALLOWED_ORIGIN_PATTERN") { "*" }
        }

        private const val POOL_SIZE = 5
        private const val MIN_IDLE = 2
        private const val TAG_LENGTH = 10
        private const val DEFAULT_CAPACITY = 4
        private const val INITIAL_JOINED = 1
        private const val TRIP_START_DAYS = 1L
        private const val TRIP_FINISH_DAYS = 3L
        private const val DESTINATION = "Busan"
        private const val PARTY_TITLE = "Trip"
        private const val POST_CONTENT = "Join us"

        private const val TABLE_APPLICATION = "companion_application"
        private const val TABLE_POST = "post"
        private const val INDEX_POST_STATUS = "idx_companion_application_post_status"
        private const val STATUS_ACCEPTED = "ACCEPTED"
        private const val STATUS_REJECTED = "REJECTED"
        private const val STATUS_CANCELLED = "CANCELLED"
        private const val STATUS_JOINED = "JOINED"
        private const val TYPE_REJECTED = "PARTY_JOIN_REJECTED"
        private const val CODE_REQUEST_NOT_FOUND = "PARTY_JOIN_REQUEST_NOT_FOUND"
        private const val CODE_CANCEL_NOT_ALLOWED = "PARTY_JOIN_CANCEL_NOT_ALLOWED"

        private val LOCK_REJECTED_GAP_SQL = """
            SELECT id FROM $TABLE_APPLICATION
            FORCE INDEX ($INDEX_POST_STATUS)
            WHERE post_id = ? AND status = ?
            FOR UPDATE
        """.trimIndent()

        private const val TIMEOUT_SECONDS = 30L
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 10_000L
        private const val POLL_INTERVAL_MILLIS = 50L
        private val REJECT_WAIT_LONG: Duration = Duration.ofDays(3).plusHours(1)
    }
}
