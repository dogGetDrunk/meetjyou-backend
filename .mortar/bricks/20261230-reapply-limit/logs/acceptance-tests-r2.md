## Technique tables

### Equivalence partitioning

| Dimension | Partition | Valid / Invalid | Expected outcome | Cases |
|---|---|---|---|---|
| Elapsed time since `CANCELLED` (`now - status_changed_at`) | `< 30 minutes` | Invalid (blocked) | 409 `PARTY_JOIN_CANCELLED_COOLDOWN`, no new row, no host alert | AC1, AC7, AC18 |
| Elapsed time since `CANCELLED` (`now - status_changed_at`) | `>= 30 minutes` | Valid (allowed) | 201, new `PENDING` row, new host alert | AC2, AC3, AC7 |
| Elapsed time since latest `REJECTED` (`now - status_changed_at`) | `< 3 days` | Invalid (blocked) | 409 `PARTY_JOIN_REJECTED_COOLDOWN`, no new row, no host alert | AC4, AC18, AC22 |
| Elapsed time since latest `REJECTED` (`now - status_changed_at`) | `>= 3 days` (with `< 2` rejections) | Valid (allowed) | 201, new `PENDING` row, new host alert | AC5, AC7 |
| Count of `REJECTED` rows for `(user, companion)` | `0` or `1` (cooldown elapsed) | Valid (allowed) | May submit new `PENDING` application | AC2, AC3, AC5, AC7 |
| Count of `REJECTED` rows for `(user, companion)` | `>= 2` (regardless of elapsed time) | Invalid (permanently blocked) | 409 `PARTY_JOIN_REAPPLY_EXHAUSTED`, no new row, no host alert | AC6, AC7, AC18, AC22 |
| Number of prior `CANCELLED` rows (each `>= 30m` ago) | `0`, `1`, `many` (3+ cycles) | Valid (no cap) | Every re-application creates a new `PENDING` row | AC3 |
| Scope `(user, companion)` | Same user + same companion | Blocked when limit applies | Enforces cooldown / exhaustion | AC1, AC4, AC6 |
| Scope `(user, companion)` | Same user + different companion | Valid (isolated) | 201, allowed | AC8 |
| Scope `(user, companion)` | Different user + same companion | Valid (isolated) | 201, allowed | AC8 |
| Existing `PENDING` application on open companion with capacity | Present | Valid (idempotent retry) | 201 returning existing `PENDING` row, no new row or alert | AC14 |
| Pre-check companion / membership state | `COMPLETED`, `RECRUITMENT_COMPLETED`, full, `JOINED`, `LEFT`, `BANNED` | Invalid (higher precedence) | Existing error code takes precedence over re-application limits | AC15 |
| Visibility of `CANCELLED` row outside re-application rule | No prior non-cancelled application | Valid (invisible) | Absent from lists/counts, `myApplicationStatus` null, single read 404, cancel/approve/reject 404, leave 403 | AC9, AC11 |
| Visibility of `CANCELLED` row outside re-application rule | Prior `REJECTED` application exists | Valid (masked by prior row) | Lists/status show `REJECTED`, cancel 409, approve 404, reject 204 no-op, leave 409 | AC10, AC20 |
| Route family | `/parties/{partyUuid}` (legacy) vs `/posts/{postUuid}` (new) | Valid (parity) | Identical HTTP status and `errorCode` | AC18 |
| Lifecycle cleanup | Companion completion, post deletion, account purge | Valid | Completion leaves `CANCELLED` untouched with no alert; delete and purge remove `CANCELLED` rows without error | AC12, AC17 |

### Boundary value analysis

| Limit | Below limit (blocked) | Above limit (allowed) | Cases |
|---|---|---|---|
| Cancel cooldown (`30 min`) | `29m 50s` (`409 PARTY_JOIN_CANCELLED_COOLDOWN`); also `29m` in multi-step flow | `30m 01s` (`201 PENDING`); also `31m` in repeated cycles | AC1, AC2, AC3, AC7, AC18, AC22 |
| Reject cooldown (`3 days = 72h`) | `2d 23h 59m 50s` (`409 PARTY_JOIN_REJECTED_COOLDOWN`); also `25h` in overlap and earlier tests | `3d 00h 01s` (`201 PENDING`); also `73h` in updated earlier tests | AC4, AC5, AC18, AC22, earlier tests |
| Rejection count cap (`2`) | `1` rejection (after 3d: allowed) | `2` rejections (immediate and `3d 1h` later: `409 PARTY_JOIN_REAPPLY_EXHAUSTED`) | AC5, AC6, AC7, AC22 |
| Cancel count cap | No upper bound (`3` full cycles followed by `4th` apply still succeeds) | N/A | AC3 |

### Decision table testing

| Condition | Outcome | Cases |
|---|---|---|
| Blocked by limit + companion `COMPLETED` | 409 `PARTY_COMPLETED` | AC15 |
| Blocked by limit + recruitment `RECRUITMENT_COMPLETED` | 409 `PARTY_RECRUITMENT_CLOSED` | AC15 |
| Blocked by limit + companion full (`joined >= capacity`) | 409 `PARTY_FULL` | AC15 |
| Blocked by limit + caller `JOINED` | 409 `PARTY_JOIN_ALREADY_MEMBER` | AC15 |
| Blocked by limit + caller `LEFT` | 409 `PARTY_JOIN_NOT_ALLOWED` | AC15 |
| Blocked by limit + caller `BANNED` | 409 `PARTY_JOIN_BANNED` | AC15 |
| Open + capacity + existing `PENDING` | 201 existing `PENDING` row, no new row/alert | AC14 |
| Open + capacity + no `PENDING` + `REJECTED >= 2` + recent `CANCELLED` | 409 `PARTY_JOIN_REAPPLY_EXHAUSTED` (exhausted > cancel) | AC6, AC22 |
| Open + capacity + no `PENDING` + `REJECTED == 1` (`< 3d`) + `CANCELLED` (`> 30m`) | 409 `PARTY_JOIN_REJECTED_COOLDOWN` | AC22 |
| Open + capacity + no `PENDING` + `REJECTED == 1` (`< 3d`) + `CANCELLED` (`< 30m`) | 409 `PARTY_JOIN_REJECTED_COOLDOWN` (rejected > cancel) | AC22 |
| Open + capacity + no `PENDING` + `REJECTED <= 1` (`>= 3d` if 1) + `CANCELLED` (`< 30m`) | 409 `PARTY_JOIN_CANCELLED_COOLDOWN` | AC1, AC7 |
| Open + capacity + no `PENDING` + `REJECTED <= 1` (`>= 3d` if 1) + `CANCELLED` (`>= 30m`) | 201 new `PENDING` row + host alert | AC2, AC3, AC5, AC7 |
| Cancel wins race vs approve (MySQL) | Cancel 204 (`CANCELLED`), approve 404 `PARTY_JOIN_REQUEST_NOT_FOUND`, no member | AC16 |
| Approve wins race vs cancel (MySQL) | Approve 204 (`ACCEPTED`, `JOINED`, `joined + 1`), cancel 409 `PARTY_JOIN_CANCEL_NOT_ALLOWED` | AC16 |
| Cancel wins race vs reject (MySQL, 0 or 1 prior rejection) | Cancel 204 (`CANCELLED`), reject 404 `PARTY_JOIN_REQUEST_NOT_FOUND`, rejection count and alert count unchanged | AC21 |
| Reject wins race vs cancel (MySQL, 0 or 1 prior rejection) | Reject 204 (`REJECTED`), cancel 409 `PARTY_JOIN_CANCEL_NOT_ALLOWED`, rejection count and alert count +1 | AC21 |

### State transition testing

| Current state / history | Event | Next state / result | Disallowed / invariant | Cases |
|---|---|---|---|---|
| No application | Apply | `PENDING` (new row, alert sent) | — | AC2, AC5, AC8 |
| `PENDING` | Apply | `PENDING` (same row, no new alert) | Must not duplicate row or alert | AC14 |
| `PENDING` | Cancel | `CANCELLED` (same row kept; note, `applied_at`, read flags preserved; `status_changed_at` updated) | Row must not be deleted | AC13 |
| `PENDING` | Host complete | `REJECTED` (auto-reject alert) | `CANCELLED` rows untouched, no alert | AC12 |
| `CANCELLED` (no prior `REJECTED`) | Cancel / Approve / Reject / Leave | 404 / 404 / 404 / 403 | Must behave as never applied | AC11 |
| `CANCELLED` (no prior `REJECTED`, `< 30m`) | Apply | Rejected 409 `PARTY_JOIN_CANCELLED_COOLDOWN` | No new row | AC1 |
| `CANCELLED` (no prior `REJECTED`, `>= 30m`) | Apply | New `PENDING` row | Repeatable without limit | AC2, AC3 |
| `REJECTED` (1st, `< 3d`) | Apply | Rejected 409 `PARTY_JOIN_REJECTED_COOLDOWN` | No new row | AC4 |
| `REJECTED` (1st, `>= 3d`) | Apply | New `PENDING` row | Prior `REJECTED` row preserved | AC5, AC7 |
| `REJECTED` (1st) + `CANCELLED` | Cancel / Approve / Reject / Leave | 409 / 404 / 204 no-op / 409 | Prior `REJECTED` row unchanged, no new alert | AC20 |
| `REJECTED` (1st) + `CANCELLED` (`< 30m`) | Apply | Rejected 409 `PARTY_JOIN_CANCELLED_COOLDOWN` | Cancellation did not spend the retry | AC7 |
| `REJECTED` (1st) + `CANCELLED` (`>= 30m`) | Apply | New `PENDING` row | Cancellation did not spend the retry | AC7 |
| `REJECTED` (1st) + `CANCELLED` + `PENDING` | Reject | 2nd `REJECTED` row; subsequent applies always 409 `PARTY_JOIN_REAPPLY_EXHAUSTED` | No further `PENDING` rows allowed | AC6, AC7 |
| Post with `CANCELLED` row | Post delete | Post and `CANCELLED` row deleted, no `PARTY_DELETED` alert | Must succeed cleanly | AC17 |
| Withdrawn user with `CANCELLED` row | Purge after grace period | User `PURGED`, `CANCELLED` row deleted | Must succeed cleanly | AC17 |

## Tests

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/reapplylimit/CancelApplicationRaceDockerAcceptanceTest.kt`
Cases: AC16, AC21
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.reapplylimit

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
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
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
        call(HttpMethod.POST, "/parties/${post.legacyPartyUuid}/join-requests", applicant, mapOf("applicationNote" to "hi"))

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

    private fun awaitLockWaits(table: String, expected: Int) {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            if (mysql.countLockWaitsOn(table) >= expected) return
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
        throw AssertionError("Timed out waiting for $expected lock wait(s) on $table")
    }

    private fun raceCancelVsApprove(cancelFirst: Boolean, s: Scene): Pair<ResponseEntity<String>, ResponseEntity<String>> {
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
            return cancelFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to rejectFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } finally {
            holder.close()
            executor.shutdownNow()
        }
    }

    private fun raceRejectWinsOverCancel(s: Scene): Pair<ResponseEntity<String>, ResponseEntity<String>> {
        val executor = Executors.newSingleThreadExecutor()
        val holder = holdRowLock(TABLE_POST, s.post.id)
        try {
            val cancelFuture = executor.submit<ResponseEntity<String>> { cancel(s) }
            awaitLockWaits(TABLE_POST, 1)
            val rejectResponse = reject(s)
            holder.rollback()
            return cancelFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to rejectResponse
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
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.datasource.hikari.minimum-idle") { MIN_IDLE }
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
        private const val STATUS_ACCEPTED = "ACCEPTED"
        private const val STATUS_REJECTED = "REJECTED"
        private const val STATUS_CANCELLED = "CANCELLED"
        private const val STATUS_JOINED = "JOINED"
        private const val TYPE_REJECTED = "PARTY_JOIN_REJECTED"
        private const val CODE_REQUEST_NOT_FOUND = "PARTY_JOIN_REQUEST_NOT_FOUND"
        private const val CODE_CANCEL_NOT_ALLOWED = "PARTY_JOIN_CANCEL_NOT_ALLOWED"

        private const val TIMEOUT_SECONDS = 30L
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 10_000L
        private const val POLL_INTERVAL_MILLIS = 50L
        private val REJECT_WAIT_LONG: Duration = Duration.ofDays(3).plusHours(1)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/reapplylimit/CancelledApplicationVisibilityAcceptanceTest.kt`
Cases: AC9, AC10, AC11, AC12, AC13, AC17, AC20
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.reapplylimit

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserStatus
import com.dogGetDrunk.meetjyou.user.WithdrawnUserPurgeService
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.comparables.shouldBeGreaterThan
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
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Acceptance tests ensuring cancelled join applications remain stored with intact history
 * while staying invisible across lists, counts, actions, completion, deletion, and purge.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class CancelledApplicationVisibilityAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var members: CompanionMemberRepository
    @Autowired private lateinit var chatRooms: ChatRoomRepository
    @Autowired private lateinit var purgeService: WithdrawnUserPurgeService
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var objectMapper: ObjectMapper

    private data class Scene(val post: Post, val host: User, val applicant: User)

    private data class AppRow(
        val id: Long,
        val status: String,
        val note: String?,
        val appliedAt: Instant,
        val statusChangedAt: Instant,
        val hostRead: Boolean,
        val applicantRead: Boolean,
    )

    private fun createUser(): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(TAG_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    private fun scene(): Scene {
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
        return Scene(saved, host, applicant)
    }

    private fun call(method: HttpMethod, path: String, user: User, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun json(response: ResponseEntity<String>): JsonNode = objectMapper.readTree(response.body)

    private fun apply(s: Scene, note: String = DEFAULT_NOTE): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/join-requests", s.applicant, mapOf("applicationNote" to note))

    private fun cancel(s: Scene): ResponseEntity<String> =
        call(HttpMethod.DELETE, "/parties/${s.post.legacyPartyUuid}/join-requests/me", s.applicant)

    private fun approve(s: Scene): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/join-requests/${s.applicant.uuid}/approve", s.host)

    private fun reject(s: Scene): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/join-requests/${s.applicant.uuid}/reject", s.host)

    private fun leave(s: Scene): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/leave", s.applicant)

    private fun rows(s: Scene, applicant: User = s.applicant): List<AppRow> =
        jdbc.query(
            """
            SELECT id, status, note, applied_at, status_changed_at, host_read, applicant_read
            FROM companion_application
            WHERE post_id = ? AND applicant_id = ?
            ORDER BY id
            """.trimIndent(),
            { rs, _ ->
                AppRow(
                    id = rs.getLong("id"),
                    status = rs.getString("status"),
                    note = rs.getString("note"),
                    appliedAt = rs.getTimestamp("applied_at").toInstant(),
                    statusChangedAt = rs.getTimestamp("status_changed_at").toInstant(),
                    hostRead = rs.getBoolean("host_read"),
                    applicantRead = rs.getBoolean("applicant_read"),
                )
            },
            s.post.id, applicant.id,
        )

    private fun backdate(id: Long, at: Instant) {
        jdbc.update(
            "UPDATE companion_application SET applied_at = ?, status_changed_at = ? WHERE id = ?",
            Timestamp.from(at), Timestamp.from(at), id,
        )
    }

    private fun count(sql: String, vararg args: Any): Int =
        jdbc.queryForObject(sql, Int::class.java, *args) ?: 0

    private fun outboxCount(type: String, prefix: String, s: Scene, applicant: User = s.applicant): Int =
        count(
            "SELECT COUNT(*) FROM notification_outbox WHERE type = ? AND dedup_key LIKE ?",
            type, "$prefix:${s.post.legacyPartyUuid}:${applicant.uuid}:%",
        )

    private fun memberCount(s: Scene, user: User = s.applicant): Int =
        count("SELECT COUNT(*) FROM companion_member WHERE post_id = ? AND user_id = ?", s.post.id, user.id)

    private fun joinedCount(s: Scene): Int =
        count("SELECT joined FROM post WHERE id = ?", s.post.id)

    private fun assertRejectedAndCancelled(s: Scene): Pair<AppRow, AppRow> {
        val rejectedAt = Instant.now().minus(REJECT_WAIT_LONG).truncatedTo(ChronoUnit.SECONDS)
        apply(s, "first").statusCode shouldBe HttpStatus.CREATED
        reject(s).statusCode shouldBe HttpStatus.NO_CONTENT
        backdate(rows(s).single().id, rejectedAt)

        apply(s, "retry").statusCode shouldBe HttpStatus.CREATED
        cancel(s).statusCode shouldBe HttpStatus.NO_CONTENT
        val all = rows(s)
        all.map { it.status } shouldBe listOf(STATUS_REJECTED, STATUS_CANCELLED)
        return all[0] to all[1]
    }

    init {
        extensions(SpringExtension())

        given("AC9: a first join request has been cancelled directly") {
            `when`("querying host lists, inbox counts, applicant lists, post status, and single read") {
                then("the cancelled application is absent everywhere and single read returns 404") {
                    val s = scene()
                    apply(s).statusCode shouldBe HttpStatus.CREATED
                    cancel(s).statusCode shouldBe HttpStatus.NO_CONTENT

                    val legacyPending = json(call(HttpMethod.GET, "/parties/${s.post.legacyPartyUuid}/join-requests", s.host))
                    legacyPending.path("requests").toList().shouldBeEmpty()
                    val postPending = json(call(HttpMethod.GET, "/posts/${s.post.uuid}/join-requests", s.host))
                    postPending.path("requests").toList().shouldBeEmpty()

                    val received = json(call(HttpMethod.GET, "/notification-center/received-applications", s.host))
                    received.path("unreadCount").asInt() shouldBe 0
                    received.path("totalCount").asLong() shouldBe 0L
                    received.path("applications").toList().shouldBeEmpty()

                    val sent = json(call(HttpMethod.GET, "/notification-center/sent-applications", s.applicant))
                    sent.path("pendingCount").asInt() shouldBe 0
                    sent.path("changedCount").asInt() shouldBe 0
                    sent.path("totalCount").asLong() shouldBe 0L
                    sent.path("applications").toList().shouldBeEmpty()

                    val mine = json(call(HttpMethod.GET, "/users/me/applications", s.applicant))
                    mine.path("totalElements").asLong() shouldBe 0L
                    mine.path("content").toList().shouldBeEmpty()

                    val postDetail = json(call(HttpMethod.GET, "/posts/${s.post.uuid}", s.applicant))
                    postDetail.path("myApplicationStatus").isNull shouldBe true

                    val singleRead = call(HttpMethod.POST, "/notification-center/sent-applications/${s.post.uuid}/read", s.applicant)
                    singleRead.statusCode shouldBe HttpStatus.NOT_FOUND
                    json(singleRead).path("errorCode").asText() shouldBe CODE_SENT_NOT_FOUND
                }
            }
        }

        given("AC10: an applicant rejected once re-applied after 3 days and cancelled") {
            `when`("querying sent applications, my applications, and post detail") {
                then("the earlier REJECTED application is shown again") {
                    val s = scene()
                    assertRejectedAndCancelled(s)

                    val sent = json(call(HttpMethod.GET, "/notification-center/sent-applications", s.applicant))
                    sent.path("totalCount").asLong() shouldBe 1L
                    sent.path("applications").single().path("status").asText() shouldBe STATUS_REJECTED

                    val mine = json(call(HttpMethod.GET, "/users/me/applications", s.applicant))
                    mine.path("totalElements").asLong() shouldBe 1L
                    mine.path("content").single().path("status").asText() shouldBe STATUS_REJECTED

                    val postDetail = json(call(HttpMethod.GET, "/posts/${s.post.uuid}", s.applicant))
                    postDetail.path("myApplicationStatus").asText() shouldBe STATUS_REJECTED
                }
            }
        }

        given("AC11: an applicant with no prior rejection cancelled their application") {
            `when`("cancelling again, approving, rejecting, or leaving") {
                then("it behaves as if they never applied: 404, 404, 404, 403") {
                    val s = scene()
                    apply(s).statusCode shouldBe HttpStatus.CREATED
                    cancel(s).statusCode shouldBe HttpStatus.NO_CONTENT

                    val repeatCancel = cancel(s)
                    repeatCancel.statusCode shouldBe HttpStatus.NOT_FOUND
                    json(repeatCancel).path("errorCode").asText() shouldBe CODE_REQUEST_NOT_FOUND

                    val approveResponse = approve(s)
                    approveResponse.statusCode shouldBe HttpStatus.NOT_FOUND
                    json(approveResponse).path("errorCode").asText() shouldBe CODE_REQUEST_NOT_FOUND

                    val rejectResponse = reject(s)
                    rejectResponse.statusCode shouldBe HttpStatus.NOT_FOUND
                    json(rejectResponse).path("errorCode").asText() shouldBe CODE_REQUEST_NOT_FOUND

                    leave(s).statusCode shouldBe HttpStatus.FORBIDDEN

                    rows(s).map { it.status } shouldBe listOf(STATUS_CANCELLED)
                    memberCount(s) shouldBe 0
                    joinedCount(s) shouldBe INITIAL_JOINED
                    outboxCount(TYPE_REJECTED, PREFIX_REJECTED, s) shouldBe 0
                }
            }
        }

        given("AC12: a companion has both a cancelled application and a pending application") {
            `when`("the host completes the companion") {
                then("the cancelled application stays CANCELLED with no auto-rejection notification") {
                    val s = scene()
                    val pendingUser = createUser()
                    apply(s).statusCode shouldBe HttpStatus.CREATED
                    cancel(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/join-requests", pendingUser, mapOf("applicationNote" to "wait"))
                        .statusCode shouldBe HttpStatus.CREATED

                    call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/complete", s.host).statusCode shouldBe HttpStatus.NO_CONTENT

                    rows(s).single().status shouldBe STATUS_CANCELLED
                    outboxCount(TYPE_AUTO_REJECTED, PREFIX_REJECTED, s) shouldBe 0
                    outboxCount(TYPE_REJECTED, PREFIX_REJECTED, s) shouldBe 0
                    rows(s, pendingUser).single().status shouldBe STATUS_REJECTED
                    outboxCount(TYPE_AUTO_REJECTED, PREFIX_REJECTED, s, pendingUser) shouldBe 1
                }
            }
        }

        given("AC13: an applicant cancels a pending join request") {
            `when`("reading the stored application row immediately afterwards") {
                then("the row stays with CANCELLED status, preserved note/appliedAt/read flags, and updated status_changed_at") {
                    val s = scene()
                    apply(s, "saved note").statusCode shouldBe HttpStatus.CREATED
                    val original = rows(s).single()
                    val earlier = Instant.now().minus(PRE_CANCEL_AGE).truncatedTo(ChronoUnit.SECONDS)
                    backdate(original.id, earlier)
                    jdbc.update("UPDATE companion_application SET host_read = true, applicant_read = false WHERE id = ?", original.id)
                    val before = rows(s).single()

                    cancel(s).statusCode shouldBe HttpStatus.NO_CONTENT

                    val after = rows(s).single()
                    after.id shouldBe before.id
                    after.status shouldBe STATUS_CANCELLED
                    after.note shouldBe "saved note"
                    after.appliedAt shouldBe before.appliedAt
                    after.hostRead shouldBe before.hostRead
                    after.applicantRead shouldBe before.applicantRead
                    after.statusChangedAt shouldBeGreaterThan before.statusChangedAt
                }
            }
        }

        given("AC17: a cancelled application exists on a post or for a withdrawn user") {
            `when`("the lone host deletes the post") {
                then("deletion succeeds, the cancelled row is gone, and no PARTY_DELETED alert goes to the cancelled user") {
                    val s = scene()
                    apply(s).statusCode shouldBe HttpStatus.CREATED
                    cancel(s).statusCode shouldBe HttpStatus.NO_CONTENT

                    call(HttpMethod.DELETE, "/posts/${s.post.uuid}", s.host).statusCode.is2xxSuccessful shouldBe true

                    count("SELECT COUNT(*) FROM post WHERE id = ?", s.post.id) shouldBe 0
                    count("SELECT COUNT(*) FROM companion_application WHERE post_id = ?", s.post.id) shouldBe 0
                    outboxCount(TYPE_PARTY_DELETED, PREFIX_PARTY_DELETED, s) shouldBe 0
                }
            }

            `when`("a withdrawn user with a cancelled application is purged after the grace period") {
                then("purge succeeds, the user is PURGED, and the cancelled row is deleted") {
                    val s = scene()
                    apply(s).statusCode shouldBe HttpStatus.CREATED
                    cancel(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    val now = Instant.now()
                    val withdrawnUser = users.findById(s.applicant.id).orElseThrow()
                    withdrawnUser.withdraw(now.minus(User.WITHDRAWAL_GRACE_PERIOD).minusSeconds(1))
                    users.save(withdrawnUser)

                    val purged = purgeService.purge(listOf(s.applicant.id), now)

                    purged shouldBe 1
                    users.findById(s.applicant.id).orElseThrow().status shouldBe UserStatus.PURGED
                    count("SELECT COUNT(*) FROM companion_application WHERE applicant_id = ?", s.applicant.id) shouldBe 0
                }
            }
        }

        given("AC20: an applicant rejected once re-applied after 3 days and cancelled") {
            `when`("cancelling again, approving, rejecting, or leaving") {
                then("actions reflect the earlier REJECTED row: cancel 409, approve 404, reject 204 no-op, leave 409") {
                    val s = scene()
                    val (rejectedBefore, cancelledBefore) = assertRejectedAndCancelled(s)

                    val repeatCancel = cancel(s)
                    repeatCancel.statusCode shouldBe HttpStatus.CONFLICT
                    json(repeatCancel).path("errorCode").asText() shouldBe CODE_CANCEL_NOT_ALLOWED

                    val approveResponse = approve(s)
                    approveResponse.statusCode shouldBe HttpStatus.NOT_FOUND
                    json(approveResponse).path("errorCode").asText() shouldBe CODE_REQUEST_NOT_FOUND

                    reject(s).statusCode shouldBe HttpStatus.NO_CONTENT

                    val leaveResponse = leave(s)
                    leaveResponse.statusCode shouldBe HttpStatus.CONFLICT
                    json(leaveResponse).path("errorCode").asText() shouldBe CODE_INACTIVE_LEAVE

                    val after = rows(s)
                    after.map { it.status } shouldBe listOf(STATUS_REJECTED, STATUS_CANCELLED)
                    after[0].statusChangedAt shouldBe rejectedBefore.statusChangedAt
                    after[1].statusChangedAt shouldBe cancelledBefore.statusChangedAt
                    memberCount(s) shouldBe 0
                    joinedCount(s) shouldBe INITIAL_JOINED
                    outboxCount(TYPE_REJECTED, PREFIX_REJECTED, s) shouldBe 1
                }
            }
        }
    }

    private companion object {
        const val TAG_LENGTH = 10
        const val DEFAULT_CAPACITY = 4
        const val INITIAL_JOINED = 1
        const val TRIP_START_DAYS = 1L
        const val TRIP_FINISH_DAYS = 3L
        const val DESTINATION = "Busan"
        const val PARTY_TITLE = "Trip"
        const val POST_CONTENT = "Join us"
        const val DEFAULT_NOTE = "hi"

        const val STATUS_REJECTED = "REJECTED"
        const val STATUS_CANCELLED = "CANCELLED"
        const val TYPE_REJECTED = "PARTY_JOIN_REJECTED"
        const val TYPE_AUTO_REJECTED = "PARTY_JOIN_AUTO_REJECTED"
        const val TYPE_PARTY_DELETED = "PARTY_DELETED"
        const val PREFIX_REJECTED = "join_rejected"
        const val PREFIX_PARTY_DELETED = "party_deleted"

        const val CODE_REQUEST_NOT_FOUND = "PARTY_JOIN_REQUEST_NOT_FOUND"
        const val CODE_SENT_NOT_FOUND = "SENT_APPLICATION_NOT_FOUND"
        const val CODE_CANCEL_NOT_ALLOWED = "PARTY_JOIN_CANCEL_NOT_ALLOWED"
        const val CODE_INACTIVE_LEAVE = "PARTY_INACTIVE_MEMBER_LEAVE"

        val PRE_CANCEL_AGE: Duration = Duration.ofMinutes(2)
        val REJECT_WAIT_LONG: Duration = Duration.ofDays(3).plusHours(1)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/reapplylimit/ReapplicationLimitAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC14, AC15, AC18, AC22
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.reapplylimit

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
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
import io.kotest.matchers.shouldNotBe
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
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Acceptance tests for join re-application limits (cancellation cooldown, rejection cooldown,
 * two-rejection exhaustion, pair isolation, precedence, and route parity).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ReapplicationLimitAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var members: CompanionMemberRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var objectMapper: ObjectMapper

    private data class Scene(val post: Post, val host: User, val applicant: User)

    private fun createUser(): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(TAG_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    private fun createCompanion(host: User, capacity: Int = DEFAULT_CAPACITY, joined: Int = INITIAL_JOINED): Post {
        val now = Instant.now()
        val post = Post(
            itinStart = now.plus(TRIP_START_DAYS, ChronoUnit.DAYS),
            itinFinish = now.plus(TRIP_FINISH_DAYS, ChronoUnit.DAYS),
            destination = DESTINATION,
            joined = joined,
            capacity = capacity,
            title = PARTY_TITLE,
        )
        post.publish(host, PARTY_TITLE, POST_CONTENT, isInstant = false)
        val saved = posts.save(post)
        members.save(CompanionMember(saved, host, CompanionRole.HOST))
        return saved
    }

    private fun scene(capacity: Int = DEFAULT_CAPACITY, joined: Int = INITIAL_JOINED): Scene {
        val host = createUser()
        val applicant = createUser()
        return Scene(createCompanion(host, capacity, joined), host, applicant)
    }

    private fun call(method: HttpMethod, path: String, user: User, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun applyParty(s: Scene, note: String = DEFAULT_NOTE): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/join-requests", s.applicant, mapOf("applicationNote" to note))

    private fun applyPost(s: Scene, note: String = DEFAULT_NOTE): ResponseEntity<String> =
        call(HttpMethod.POST, "/posts/${s.post.uuid}/join-requests", s.applicant, mapOf("applicationNote" to note))

    private fun cancelParty(s: Scene): ResponseEntity<String> =
        call(HttpMethod.DELETE, "/parties/${s.post.legacyPartyUuid}/join-requests/me", s.applicant)

    private fun rejectParty(s: Scene): ResponseEntity<String> =
        call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/join-requests/${s.applicant.uuid}/reject", s.host)

    private fun errorCode(response: ResponseEntity<String>): String =
        objectMapper.readTree(response.body).path("errorCode").asText()

    private fun applicationCount(s: Scene): Int =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM companion_application WHERE post_id = ? AND applicant_id = ?",
            Int::class.java, s.post.id, s.applicant.id,
        ) ?: 0

    private fun latestApplicationId(s: Scene): Long =
        jdbc.queryForObject(
            "SELECT MAX(id) FROM companion_application WHERE post_id = ? AND applicant_id = ?",
            Long::class.java, s.post.id, s.applicant.id,
        ) ?: error("application missing")

    private fun applicationStatuses(s: Scene): List<String> =
        jdbc.queryForList(
            "SELECT status FROM companion_application WHERE post_id = ? AND applicant_id = ? ORDER BY id",
            String::class.java, s.post.id, s.applicant.id,
        )

    private fun applicationAppliedAt(id: Long): Instant =
        jdbc.queryForObject(
            "SELECT applied_at FROM companion_application WHERE id = ?",
            { rs, _ -> rs.getTimestamp("applied_at").toInstant() }, id,
        ) ?: error("application missing")

    private fun setStatusChangedAt(id: Long, at: Instant) {
        jdbc.update(
            "UPDATE companion_application SET status_changed_at = ? WHERE id = ?",
            Timestamp.from(at), id,
        )
    }

    private fun insertApplication(s: Scene, status: String, appliedAt: Instant, statusChangedAt: Instant, note: String = DEFAULT_NOTE) {
        jdbc.update(
            """
            INSERT INTO companion_application
            (post_id, applicant_id, note, applied_at, status, status_changed_at, host_read, applicant_read)
            VALUES (?, ?, ?, ?, ?, ?, false, false)
            """.trimIndent(),
            s.post.id, s.applicant.id, note, Timestamp.from(appliedAt), status, Timestamp.from(statusChangedAt),
        )
    }

    private fun joinRequestOutboxCount(s: Scene): Int =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM notification_outbox WHERE type = ? AND dedup_key LIKE ?",
            Int::class.java, TYPE_JOIN_REQUEST, "join_request:${s.post.legacyPartyUuid}:${s.applicant.uuid}:%",
        ) ?: 0

    private fun seedTwoRejections(s: Scene, secondAge: Duration) {
        val now = Instant.now()
        insertApplication(s, STATUS_REJECTED, now.minus(OLD_APPLY_AGE), now.minus(OLD_REJECT_AGE))
        insertApplication(s, STATUS_REJECTED, now.minus(secondAge).minusSeconds(APPLY_LEAD_SECONDS), now.minus(secondAge))
    }

    private fun assertConflict(response: ResponseEntity<String>, expectedCode: String) {
        response.statusCode shouldBe HttpStatus.CONFLICT
        errorCode(response) shouldBe expectedCode
    }

    private fun assertSameConflictOnBothRoutes(s: Scene, expectedCode: String) {
        val countBefore = applicationCount(s)
        val outboxBefore = joinRequestOutboxCount(s)
        assertConflict(applyParty(s), expectedCode)
        assertConflict(applyPost(s), expectedCode)
        applicationCount(s) shouldBe countBefore
        joinRequestOutboxCount(s) shouldBe outboxBefore
    }

    private fun saveMembership(s: Scene, mutate: (CompanionMember) -> Unit = {}) {
        members.save(CompanionMember(s.post, s.applicant, CompanionRole.MEMBER).also(mutate))
    }

    init {
        extensions(SpringExtension())

        given("AC1 and AC2: a user cancelled a join request") {
            `when`("AC1: re-applying 29 minutes 50 seconds after cancellation") {
                then("it fails with 409 PARTY_JOIN_CANCELLED_COOLDOWN without creating a row or notification") {
                    val s = scene()
                    applyParty(s).statusCode shouldBe HttpStatus.CREATED
                    cancelParty(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    val cancelledId = latestApplicationId(s)
                    setStatusChangedAt(cancelledId, Instant.now().minus(CANCEL_JUST_INSIDE))
                    val outboxBefore = joinRequestOutboxCount(s)

                    assertConflict(applyParty(s), CODE_CANCELLED_COOLDOWN)

                    applicationCount(s) shouldBe 1
                    applicationStatuses(s) shouldBe listOf(STATUS_CANCELLED)
                    joinRequestOutboxCount(s) shouldBe outboxBefore
                }
            }

            `when`("AC2: re-applying 30 minutes 1 second after cancellation") {
                then("a new PENDING application is created and the host receives a new notification") {
                    val s = scene()
                    applyParty(s).statusCode shouldBe HttpStatus.CREATED
                    cancelParty(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    val cancelledId = latestApplicationId(s)
                    setStatusChangedAt(cancelledId, Instant.now().minus(CANCEL_JUST_OUTSIDE))
                    val outboxBefore = joinRequestOutboxCount(s)

                    val response = applyParty(s, "second")

                    response.statusCode shouldBe HttpStatus.CREATED
                    objectMapper.readTree(response.body).path("status").asText() shouldBe STATUS_PENDING
                    applicationStatuses(s) shouldBe listOf(STATUS_CANCELLED, STATUS_PENDING)
                    latestApplicationId(s) shouldNotBe cancelledId
                    joinRequestOutboxCount(s) shouldBe outboxBefore + 1
                }
            }
        }

        given("AC3: a user repeatedly applies, cancels, and waits 31 minutes") {
            `when`("repeating the cycle three times and applying a fourth time") {
                then("each application succeeds as a new row with no cancellation limit") {
                    val s = scene()
                    repeat(REPEAT_CANCEL_CYCLES) { cycle ->
                        applyParty(s, "note-$cycle").statusCode shouldBe HttpStatus.CREATED
                        cancelParty(s).statusCode shouldBe HttpStatus.NO_CONTENT
                        setStatusChangedAt(latestApplicationId(s), Instant.now().minus(CANCEL_WAIT_SAFE))
                    }

                    val fourth = applyParty(s, "final")

                    fourth.statusCode shouldBe HttpStatus.CREATED
                    applicationStatuses(s) shouldBe listOf(
                        STATUS_CANCELLED, STATUS_CANCELLED, STATUS_CANCELLED, STATUS_PENDING,
                    )
                    joinRequestOutboxCount(s) shouldBe REPEAT_CANCEL_CYCLES + 1
                }
            }
        }

        given("AC4 and AC5: a user was rejected once") {
            `when`("AC4: re-applying 2 days 23 hours 59 minutes 50 seconds after rejection") {
                then("it fails with 409 PARTY_JOIN_REJECTED_COOLDOWN without creating a row or notification") {
                    val s = scene()
                    applyParty(s).statusCode shouldBe HttpStatus.CREATED
                    rejectParty(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    setStatusChangedAt(latestApplicationId(s), Instant.now().minus(REJECT_JUST_INSIDE))
                    val outboxBefore = joinRequestOutboxCount(s)

                    assertConflict(applyParty(s), CODE_REJECTED_COOLDOWN)

                    applicationCount(s) shouldBe 1
                    applicationStatuses(s) shouldBe listOf(STATUS_REJECTED)
                    joinRequestOutboxCount(s) shouldBe outboxBefore
                }
            }

            `when`("AC5: re-applying 3 days 1 second after rejection") {
                then("a new PENDING application is created and the host receives a new notification") {
                    val s = scene()
                    applyParty(s).statusCode shouldBe HttpStatus.CREATED
                    rejectParty(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    val rejectedId = latestApplicationId(s)
                    setStatusChangedAt(rejectedId, Instant.now().minus(REJECT_JUST_OUTSIDE))
                    val outboxBefore = joinRequestOutboxCount(s)

                    val response = applyParty(s, "retry")

                    response.statusCode shouldBe HttpStatus.CREATED
                    applicationStatuses(s) shouldBe listOf(STATUS_REJECTED, STATUS_PENDING)
                    latestApplicationId(s) shouldNotBe rejectedId
                    joinRequestOutboxCount(s) shouldBe outboxBefore + 1
                }
            }
        }

        given("AC6: a user has been rejected twice on the same companion") {
            `when`("re-applying immediately after the second rejection") {
                then("it fails with 409 PARTY_JOIN_REAPPLY_EXHAUSTED") {
                    val s = scene()
                    seedTwoRejections(s, secondAge = Duration.ZERO)

                    assertConflict(applyParty(s), CODE_EXHAUSTED)

                    applicationCount(s) shouldBe 2
                    joinRequestOutboxCount(s) shouldBe 0
                }
            }

            `when`("re-applying 3 days 1 hour after the second rejection") {
                then("it still fails with 409 PARTY_JOIN_REAPPLY_EXHAUSTED") {
                    val s = scene()
                    seedTwoRejections(s, secondAge = REJECT_WAIT_LONG)

                    assertConflict(applyParty(s), CODE_EXHAUSTED)

                    applicationCount(s) shouldBe 2
                    joinRequestOutboxCount(s) shouldBe 0
                }
            }
        }

        given("AC7: a user rejected once re-applies after 3 days and then cancels") {
            `when`("trying again at 29 minutes, at 31 minutes, and after that retry is rejected") {
                then("29m hits cancelled cooldown, 31m succeeds, and a second rejection exhausts retries") {
                    val s = scene()
                    applyParty(s).statusCode shouldBe HttpStatus.CREATED
                    rejectParty(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    setStatusChangedAt(latestApplicationId(s), Instant.now().minus(REJECT_WAIT_LONG))

                    applyParty(s, "retry-1").statusCode shouldBe HttpStatus.CREATED
                    cancelParty(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    val cancelledId = latestApplicationId(s)

                    setStatusChangedAt(cancelledId, Instant.now().minus(CANCEL_INSIDE_SHORT))
                    assertConflict(applyParty(s), CODE_CANCELLED_COOLDOWN)

                    setStatusChangedAt(cancelledId, Instant.now().minus(CANCEL_WAIT_SAFE))
                    applyParty(s, "retry-2").statusCode shouldBe HttpStatus.CREATED
                    rejectParty(s).statusCode shouldBe HttpStatus.NO_CONTENT

                    assertConflict(applyParty(s), CODE_EXHAUSTED)
                    setStatusChangedAt(latestApplicationId(s), Instant.now().minus(REJECT_WAIT_LONG))
                    assertConflict(applyParty(s), CODE_EXHAUSTED)
                    applicationStatuses(s) shouldBe listOf(STATUS_REJECTED, STATUS_CANCELLED, STATUS_REJECTED)
                }
            }
        }

        given("AC8: limits are isolated per (user, companion) pair") {
            `when`("a user blocked on companion A applies to companion B, and user B applies to companion A") {
                then("both applications succeed for cancelled, rejected, and exhausted blocks") {
                    val blocks = listOf<Pair<String, (Scene) -> Unit>>(
                        CODE_CANCELLED_COOLDOWN to { s ->
                            insertApplication(s, STATUS_CANCELLED, Instant.now().minus(Duration.ofMinutes(1)), Instant.now())
                        },
                        CODE_REJECTED_COOLDOWN to { s ->
                            insertApplication(s, STATUS_REJECTED, Instant.now().minus(Duration.ofHours(1)), Instant.now())
                        },
                        CODE_EXHAUSTED to { s -> seedTwoRejections(s, secondAge = Duration.ZERO) },
                    )
                    blocks.forEach { (code, block) ->
                        val first = scene()
                        block(first)
                        assertConflict(applyParty(first), code)

                        val secondCompanion = createCompanion(first.host)
                        val otherUser = createUser()
                        applyParty(Scene(secondCompanion, first.host, first.applicant)).statusCode shouldBe HttpStatus.CREATED
                        applyParty(Scene(first.post, first.host, otherUser)).statusCode shouldBe HttpStatus.CREATED
                    }
                }
            }
        }

        given("AC14: an open companion with capacity already has a PENDING application from the user") {
            `when`("the user submits another join request") {
                then("the existing PENDING application is returned without creating a new row or notification") {
                    val s = scene()
                    applyParty(s, "original").statusCode shouldBe HttpStatus.CREATED
                    val firstId = latestApplicationId(s)
                    val firstAppliedAt = applicationAppliedAt(firstId)
                    val outboxBefore = joinRequestOutboxCount(s)

                    val retry = applyParty(s, "duplicate")

                    retry.statusCode shouldBe HttpStatus.CREATED
                    objectMapper.readTree(retry.body).path("status").asText() shouldBe STATUS_PENDING
                    applicationCount(s) shouldBe 1
                    latestApplicationId(s) shouldBe firstId
                    applicationAppliedAt(firstId) shouldBe firstAppliedAt
                    joinRequestOutboxCount(s) shouldBe outboxBefore
                }
            }
        }

        given("AC15: an applicant who is blocked by re-application limits") {
            `when`("the companion is completed") {
                then("PARTY_COMPLETED takes precedence") {
                    val s = scene()
                    seedTwoRejections(s, secondAge = Duration.ZERO)
                    call(HttpMethod.POST, "/parties/${s.post.legacyPartyUuid}/complete", s.host).statusCode shouldBe HttpStatus.NO_CONTENT
                    assertConflict(applyParty(s), CODE_COMPLETED)
                }
            }

            `when`("recruitment is closed") {
                then("PARTY_RECRUITMENT_CLOSED takes precedence") {
                    val s = scene()
                    seedTwoRejections(s, secondAge = Duration.ZERO)
                    call(
                        HttpMethod.PATCH,
                        "/posts/${s.post.uuid}/status",
                        s.host,
                        mapOf("status" to "RECRUITMENT_COMPLETED"),
                    ).statusCode shouldBe HttpStatus.OK
                    assertConflict(applyParty(s), CODE_CLOSED)
                }
            }

            `when`("the companion is full") {
                then("PARTY_FULL takes precedence") {
                    val s = scene(capacity = INITIAL_JOINED, joined = INITIAL_JOINED)
                    seedTwoRejections(s, secondAge = Duration.ZERO)
                    assertConflict(applyParty(s), CODE_FULL)
                }
            }

            `when`("the applicant is already a JOINED member") {
                then("PARTY_JOIN_ALREADY_MEMBER takes precedence") {
                    val s = scene()
                    saveMembership(s)
                    seedTwoRejections(s, secondAge = Duration.ZERO)
                    assertConflict(applyParty(s), CODE_ALREADY_MEMBER)
                }
            }

            `when`("the applicant previously left the companion") {
                then("PARTY_JOIN_NOT_ALLOWED takes precedence") {
                    val s = scene()
                    saveMembership(s) { it.leave() }
                    seedTwoRejections(s, secondAge = Duration.ZERO)
                    assertConflict(applyParty(s), CODE_NOT_ALLOWED)
                }
            }

            `when`("the applicant was banned from the companion") {
                then("PARTY_JOIN_BANNED takes precedence") {
                    val s = scene()
                    saveMembership(s) { it.ban() }
                    seedTwoRejections(s, secondAge = Duration.ZERO)
                    assertConflict(applyParty(s), CODE_BANNED)
                }
            }
        }

        given("AC18: route parity between legacy /parties and new /posts") {
            `when`("hitting AC1, AC4, and AC6 on both route families") {
                then("both families answer with identical 409 status and errorCode") {
                    val cancelled = scene()
                    insertApplication(cancelled, STATUS_CANCELLED, Instant.now().minus(CANCEL_WAIT_SAFE), Instant.now().minus(CANCEL_JUST_INSIDE))
                    assertSameConflictOnBothRoutes(cancelled, CODE_CANCELLED_COOLDOWN)

                    val rejected = scene()
                    insertApplication(rejected, STATUS_REJECTED, Instant.now().minus(REJECT_WAIT_LONG), Instant.now().minus(REJECT_JUST_INSIDE))
                    assertSameConflictOnBothRoutes(rejected, CODE_REJECTED_COOLDOWN)

                    val exhausted = scene()
                    seedTwoRejections(exhausted, secondAge = Duration.ZERO)
                    assertSameConflictOnBothRoutes(exhausted, CODE_EXHAUSTED)
                }
            }
        }

        given("AC22: overlapping limits follow precedence exhausted > rejected cooldown > cancelled cooldown") {
            `when`("a rejection is 25 hours old and a legacy re-application was cancelled 30 minutes 1 second ago") {
                then("it fails with 409 PARTY_JOIN_REJECTED_COOLDOWN") {
                    val s = scene()
                    val now = Instant.now()
                    insertApplication(s, STATUS_REJECTED, now.minus(LEGACY_APPLY_AGE), now.minus(LEGACY_REJECT_AGE))
                    insertApplication(s, STATUS_CANCELLED, now.minus(LEGACY_RETRY_APPLY_AGE), now.minus(CANCEL_JUST_OUTSIDE))

                    assertConflict(applyParty(s), CODE_REJECTED_COOLDOWN)
                }
            }

            `when`("a rejection is 25 hours old and a newer cancellation is only 10 minutes old") {
                then("it fails with 409 PARTY_JOIN_REJECTED_COOLDOWN rather than cancelled cooldown") {
                    val s = scene()
                    val now = Instant.now()
                    insertApplication(s, STATUS_REJECTED, now.minus(LEGACY_APPLY_AGE), now.minus(LEGACY_REJECT_AGE))
                    insertApplication(s, STATUS_CANCELLED, now.minus(LEGACY_RETRY_APPLY_AGE), now.minus(TEN_MINUTES))

                    assertConflict(applyParty(s), CODE_REJECTED_COOLDOWN)
                }
            }

            `when`("a user with two old rejections cancels a pending application and re-applies immediately") {
                then("it fails with 409 PARTY_JOIN_REAPPLY_EXHAUSTED rather than cancelled cooldown") {
                    val s = scene()
                    seedTwoRejections(s, secondAge = REJECT_WAIT_LONG)
                    insertApplication(s, STATUS_PENDING, Instant.now().minus(TEN_MINUTES), Instant.now().minus(TEN_MINUTES))

                    cancelParty(s).statusCode shouldBe HttpStatus.NO_CONTENT
                    assertConflict(applyParty(s), CODE_EXHAUSTED)
                }
            }
        }
    }

    private companion object {
        const val TAG_LENGTH = 10
        const val DEFAULT_CAPACITY = 4
        const val INITIAL_JOINED = 1
        const val TRIP_START_DAYS = 1L
        const val TRIP_FINISH_DAYS = 3L
        const val REPEAT_CANCEL_CYCLES = 3
        const val APPLY_LEAD_SECONDS = 60L
        const val DESTINATION = "Busan"
        const val PARTY_TITLE = "Trip"
        const val POST_CONTENT = "Join us"
        const val DEFAULT_NOTE = "hi"

        const val STATUS_PENDING = "PENDING"
        const val STATUS_REJECTED = "REJECTED"
        const val STATUS_CANCELLED = "CANCELLED"
        const val TYPE_JOIN_REQUEST = "PARTY_JOIN_REQUEST"

        const val CODE_CANCELLED_COOLDOWN = "PARTY_JOIN_CANCELLED_COOLDOWN"
        const val CODE_REJECTED_COOLDOWN = "PARTY_JOIN_REJECTED_COOLDOWN"
        const val CODE_EXHAUSTED = "PARTY_JOIN_REAPPLY_EXHAUSTED"
        const val CODE_COMPLETED = "PARTY_COMPLETED"
        const val CODE_CLOSED = "PARTY_RECRUITMENT_CLOSED"
        const val CODE_FULL = "PARTY_FULL"
        const val CODE_ALREADY_MEMBER = "PARTY_JOIN_ALREADY_MEMBER"
        const val CODE_NOT_ALLOWED = "PARTY_JOIN_NOT_ALLOWED"
        const val CODE_BANNED = "PARTY_JOIN_BANNED"

        val TEN_MINUTES: Duration = Duration.ofMinutes(10)
        val CANCEL_INSIDE_SHORT: Duration = Duration.ofMinutes(29)
        val CANCEL_JUST_INSIDE: Duration = Duration.ofMinutes(30).minusSeconds(10)
        val CANCEL_JUST_OUTSIDE: Duration = Duration.ofMinutes(30).plusSeconds(1)
        val CANCEL_WAIT_SAFE: Duration = Duration.ofMinutes(31)
        val REJECT_JUST_INSIDE: Duration = Duration.ofDays(3).minusSeconds(10)
        val REJECT_JUST_OUTSIDE: Duration = Duration.ofDays(3).plusSeconds(1)
        val REJECT_WAIT_LONG: Duration = Duration.ofDays(3).plusHours(1)
        val OLD_APPLY_AGE: Duration = Duration.ofDays(10)
        val OLD_REJECT_AGE: Duration = Duration.ofDays(9)
        val LEGACY_APPLY_AGE: Duration = Duration.ofHours(48)
        val LEGACY_REJECT_AGE: Duration = Duration.ofHours(25)
        val LEGACY_RETRY_APPLY_AGE: Duration = Duration.ofHours(2)
    }
}
```

## Earlier tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/JoinRequestRouteAcceptanceTest.kt`
Contradicts: AC4, AC5, goal
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.NOTE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * Applying, cancelling, approving, rejecting and the pending list under /posts/{uuid} answer and notify
 * as the old routes do (AC8). Each story runs on two equal companions, one per route family.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class JoinRequestRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC8 진행 중 동행의 신청") {
            then("AC8 신청과 재전송은 201이고 대기 신청과 호스트 알림은 하나다") {
                statuses(scenes.onBoth(::resend)) shouldBe listOf(CREATED, CREATED)
            }
            then("AC8 신청 응답은 모집글 uuid와 PENDING만 담는다") { joinResponse() }
            then("AC8 모집이 마감된 동행의 신청은 409 PARTY_RECRUITMENT_CLOSED") {
                scenes.onBoth(::closed) shouldBe Answer(CONFLICT, "PARTY_RECRUITMENT_CLOSED")
            }
            then("AC8 취소하면 대기 신청이 없어지고, 다시 취소하면 404, 승인된 신청의 취소는 409다") {
                statuses(scenes.onBoth(::cancelled)) shouldBe listOf(NO_CONTENT, NOT_FOUND, CONFLICT)
            }
        }
        given("AC8 호스트의 결정") {
            then("AC8 승인과 재시도는 204이고 신청자와 기존 멤버가 알림을 한 번씩 받는다") {
                statuses(scenes.onBoth(::approved)) shouldBe listOf(NO_CONTENT, NO_CONTENT)
            }
            then("AC8 거절은 204, 재시도도 204, 24시간 안 재신청은 409이고 거절 알림은 한 번이다") {
                scenes.onBoth(::rejected) shouldBe listOf(DONE, DONE, COOLDOWN)
            }
            then("AC8 거절 23시간 뒤 재신청은 409다") { scenes.onBoth { reapply(it, 23) } shouldBe COOLDOWN }
            then("AC8 거절 73시간 뒤 재신청은 새 신청이고 호스트가 다시 알림을 받는다") {
                scenes.onBoth { reapply(it, 73) } shouldBe Answer(CREATED, null)
            }
            then("AC8 정원이 차면 다른 대기 신청의 승인은 409이고 그 신청은 대기로 남는다") {
                statuses(scenes.onBoth(::full)) shouldBe listOf(NO_CONTENT, CONFLICT)
            }
            then("AC8 호스트가 아니면 승인, 거절, 대기 목록이 403이고 신청한 적 없는 사람의 결정은 404다") {
                statuses(scenes.onBoth(::gates)) shouldBe List(6) { FORBIDDEN } + List(2) { NOT_FOUND }
            }
        }
        given("AC8 완료된 동행") {
            then("AC8 신청, 취소, 승인은 409 PARTY_COMPLETED이고 거절 재시도는 204다") {
                val completed = Answer(CONFLICT, "PARTY_COMPLETED")
                scenes.onBoth(::afterCompletion) shouldBe listOf(completed, completed, completed, completed, DONE)
            }
        }
        given("AC8 새 대기 신청 목록") {
            then("AC8 먼저 신청한 순서이고 값이 옛 목록과 같으며 옛 키가 없다") { pendingList() }
        }
    }

    private fun statuses(answers: List<Answer>): List<Int> = answers.map { it.status }

    private fun waiting(family: RouteFamily, scene: com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene) =
        api.texts(api.ok(scenes.pending(family, scene)).path("requests").toList(), "userUuid")

    private fun resend(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = api.user()

        val answers = List(2) { scenes.answer(scenes.request(family, scene, applicant)) }

        waiting(family, scene) shouldBe listOf(applicant.uuid.toString())
        val push = scenes.pushes(scene.host, JOIN_REQUEST).single()
        push.dedupKey shouldStartWith "join_request:${scene.party}:${applicant.uuid}:"
        return answers
    }

    private fun joinResponse() {
        val scene = scenes.listed()

        val reply = scenes.request(NEW, scene, api.user())

        scenes.keys(reply.json) shouldBe setOf("postUuid", "status")
        reply.json.path("postUuid").asText() shouldBe scene.post.toString()
        reply.json.path("status").asText() shouldBe "PENDING"
        scenes.shouldSpeakPost(reply, scene)
        api.post(api.user(), "/posts/${scene.post}/join-requests").status shouldBe CREATED
    }

    private fun closed(family: RouteFamily): Answer {
        val scene = scenes.listed()
        api.ok(api.patch(scene.host, "/posts/${scene.post}/status", mapOf("status" to "RECRUITMENT_COMPLETED")))
        return scenes.answer(scenes.request(family, scene, api.user()))
    }

    private fun cancelled(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val member = scenes.member(scene)

        val first = scenes.answer(scenes.cancel(family, scene, applicant))
        waiting(family, scene).shouldBeEmpty()

        return listOf(first) + listOf(applicant, member).map { scenes.answer(scenes.cancel(family, scene, it)) }
    }

    private fun approved(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val applicant = scenes.applicant(scene)

        val answers = List(2) { scenes.answer(scenes.decide(family, scene, applicant, APPROVE)) }

        scenes.shown(scene).path("joined").asInt() shouldBe 3
        scenes.applicationStatus(applicant, scene) shouldBe "ACCEPTED"
        val accepted = scenes.pushes(applicant, "PARTY_JOIN_ACCEPTED").single()
        accepted.dedupKey shouldBe "join_accepted:${scene.party}:${applicant.uuid}"
        scenes.pushes(member, "PARTY_MEMBER_JOINED").size shouldBe 1
        return answers
    }

    private fun rejected(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        val answers = List(2) { scenes.answer(scenes.decide(family, scene, applicant, REJECT)) }

        scenes.applicationStatus(applicant, scene) shouldBe "REJECTED"
        val push = scenes.pushes(applicant, "PARTY_JOIN_REJECTED").single()
        push.dedupKey shouldStartWith "join_rejected:${scene.party}:${applicant.uuid}:"
        return answers + scenes.answer(scenes.request(family, scene, applicant))
    }

    // The clock cannot be moved over HTTP, so the rejection is moved back instead.
    private fun reapply(family: RouteFamily, hours: Int): Answer {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.decide(family, scene, applicant, REJECT))
        api.jdbc.update(
            "UPDATE companion_application SET status_changed_at = DATEADD(HOUR, -$hours, status_changed_at) " +
                "WHERE post_id = ?",
            scene.postId,
        )

        val answer = scenes.answer(scenes.request(family, scene, applicant))

        val accepted = answer.status == CREATED
        val keys = scenes.pushes(scene.host, JOIN_REQUEST).map { it.dedupKey }
        keys.distinct().size shouldBe if (accepted) 2 else 1
        scenes.applicationStatus(applicant, scene) shouldBe if (accepted) "PENDING" else "REJECTED"
        return answer
    }

    private fun full(family: RouteFamily): List<Answer> {
        val scene = scenes.listed(capacity = 2)
        val applicants = List(2) { scenes.applicant(scene) }

        val answers = applicants.map { scenes.answer(scenes.decide(family, scene, it, APPROVE)) }

        scenes.shown(scene).path("joined").asInt() shouldBe 2
        scenes.applicationStatus(applicants.last(), scene) shouldBe "PENDING"
        scenes.pushes(applicants.last(), "PARTY_JOIN_ACCEPTED").shouldBeEmpty()
        return answers
    }

    private fun gates(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val applicant = scenes.applicant(scene)
        val byOthers = listOf(member, api.user()).flatMap { caller ->
            listOf(
                scenes.decide(family, scene, applicant, APPROVE, by = caller),
                scenes.decide(family, scene, applicant, REJECT, by = caller),
                scenes.pending(family, scene, by = caller),
            )
        }
        val neverApplied = listOf(APPROVE, REJECT).map { scenes.decide(family, scene, api.user(), it) }

        scenes.applicationStatus(applicant, scene) shouldBe "PENDING"
        return (byOthers + neverApplied).map { scenes.answer(it) }
    }

    private fun afterCompletion(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.complete(scene.host, scene.party)

        return listOf(
            scenes.request(family, scene, api.user()),
            scenes.request(family, scene, applicant),
            scenes.cancel(family, scene, applicant),
            scenes.decide(family, scene, applicant, APPROVE),
            scenes.decide(family, scene, applicant, REJECT),
        ).map { scenes.answer(it) }
    }

    private fun pendingList() {
        val scene = scenes.listed()
        val first = scenes.applicant(scene)
        Thread.sleep(PAUSE_MILLIS)
        val second = scenes.applicant(scene)

        val reply = scenes.pending(NEW, scene)

        scenes.keys(api.ok(reply)) shouldBe setOf("postUuid", "requests")
        reply.json.path("postUuid").asText() shouldBe scene.post.toString()
        val items = reply.json.path("requests").toList()
        api.texts(items, "userUuid") shouldBe listOf(first, second).map { it.uuid.toString() }
        api.texts(items, "applicationNote") shouldBe listOf(NOTE, NOTE)
        items.forEach { scenes.keys(it) shouldBe REQUEST_KEYS }
        val old = api.ok(scenes.pending(OLD, scene)).path("requests").toList()
        REQUEST_KEYS.forEach { key -> api.texts(items, key) shouldBe api.texts(old, key) }
        scenes.shouldSpeakPost(reply, scene)
    }

    private companion object {
        const val JOIN_REQUEST = "PARTY_JOIN_REQUEST"
        const val PAUSE_MILLIS = 20L
        val CREATED = HttpStatus.CREATED.value()
        val NO_CONTENT = HttpStatus.NO_CONTENT.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val NOT_FOUND = HttpStatus.NOT_FOUND.value()
        val CONFLICT = HttpStatus.CONFLICT.value()
        val DONE = Answer(NO_CONTENT, null)
        val COOLDOWN = Answer(CONFLICT, "PARTY_JOIN_REJECTED_COOLDOWN")
        val REQUEST_KEYS = setOf(
            "userUuid", "nickname", "hasProfileImage", "isWithdrawn", "applicationNote", "appliedAt",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/sentread/SentApplicationReadAcceptanceTest.kt`
Contradicts: AC4, AC5, goal
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.sentread

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

/**
 * Reading one sent application by its post (AC6 to AC8, AC12, AC20), what the request must refuse without
 * changing anything (AC9 to AC11, AC13, AC21), and the bulk read next to it (AC14).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class SentApplicationReadAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** The whole sent list as its owner sees it; [read] is by party uuid, which a draft has too. */
    private data class Inbox(val pending: Int, val changed: Int, val total: Long, val read: Map<String, Boolean>)

    init {
        extensions(SpringExtension())
        readingOne()
        nothingToRead()
        badRequests()
        hiddenFromList()
        wholeList()
    }

    private fun readingOne() {
        given("AC6 수락된 신청과 거절된 신청이 안 읽음일 때 1건 읽음") {
            listOf(APPROVE, REJECT).forEach { verdict ->
                then("AC6 $verdict 된 신청의 postUuid로 읽으면 그 건만 읽음이고 changedCount는 1이다") { readsOnly(verdict) }
            }
            then("AC6 완료로 자동 거절된 신청도 204이고 읽음이 된다") { readsAfterCompletion() }
        }
        given("AC7 이미 읽은 신청") {
            then("AC7 다시 읽음을 요청하면 204이고 아무것도 바뀌지 않는다") { readsTwice() }
        }
        given("AC8 아직 결정되지 않은 신청에 읽음 요청") {
            listOf(APPROVE, REJECT).forEach { verdict ->
                then("AC8 204이고 나중에 $verdict 되면 안 읽음으로 나타난다") { readsBeforeDecision(verdict) }
            }
        }
        given("AC12 거절된 뒤 다시 신청해 또 거절된 모집글") {
            then("AC12 최근 신청이 읽음이 되고 changedCount에서 빠진다") { readsLatest() }
        }
        given("AC20 같은 모집글에 두 사람의 결과가 안 읽음") {
            listOf(0, 1).forEach { reader ->
                then("AC20 ${reader + 1}번째 신청자가 읽으면 그 사람의 신청만 읽음이다") { readsOwn(reader) }
            }
        }
    }

    private fun nothingToRead() {
        given("AC9 다른 사람만 신청한 모집글") {
            then("AC9 신청하지 않은 사람의 요청은 404이고 신청자의 결과는 안 읽음 그대로다") { othersOnly(byHost = false) }
            then("AC9 호스트의 요청도 404이고 신청자의 결과는 안 읽음 그대로다") { othersOnly(byHost = true) }
        }
        given("AC10 읽을 신청이 없는 모집글") {
            then("AC10 없는 모집글은 404다") { shouldBeMissing(read(api.user(), UUID.randomUUID())) }
            then("AC10 신청한 적 없는 모집글은 404다") { shouldBeMissing(read(api.user(), scenes.listed().post)) }
            then("AC10 신청을 취소한 모집글은 404다") { cancelled() }
            then("AC10 모집글 uuid 대신 옛 파티 uuid를 보내면 404이고 안 읽음 그대로다") { partyUuid() }
        }
    }

    private fun badRequests() {
        given("AC11 잘못된 요청") {
            listOf("not-a-uuid", "12345").forEach { value ->
                then("AC11 postUuid 자리의 $value 는 400이다") {
                    read(api.user(), value).status shouldBe HttpStatus.BAD_REQUEST.value()
                }
            }
            then("AC11 로그인하지 않으면 401이고 안 읽음 그대로다") { anonymous() }
        }
    }

    private fun hiddenFromList() {
        given("AC13 수락된 뒤 보낸 신청 목록에서 사라진 신청") {
            then("AC13 나간 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, member -> scenes.leave(NEW, scene, member) }
            }
            then("AC13 강퇴된 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, member -> scenes.ban(NEW, scene, member) }
            }
            then("AC13 호스트를 넘겨받은 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, _ -> scenes.leave(NEW, scene, scene.host) }
            }
        }
    }

    private fun wholeList() {
        given("AC14 기존 전체 읽음") {
            then("AC14 수락과 거절 결과가 모두 읽음이 된다") { readsAll(afterOne = false) }
            then("AC14 1건을 읽은 뒤에도 나머지까지 모두 읽음이 된다") { readsAll(afterOne = true) }
        }
        given("AC21 모집글을 아직 쓰지 않은 옛 방식 동행에 보낸 신청") {
            then("AC21 숨은 모집글 uuid로는 404이고 전체 읽음으로 읽음이 된다") { draftApplication() }
            then("AC21 모집글을 쓴 뒤에는 그 postUuid로 읽을 수 있다") { publishedLater() }
        }
    }

    private fun read(user: User, post: Any): Reply = api.post(user, "$SENT/$post/read")

    private fun readAll(user: User): Reply = api.post(user, "$SENT/read")

    private fun shouldBeDone(reply: Reply) {
        withClue("HTTP ${reply.status} ${reply.body}") {
            reply.status shouldBe HttpStatus.NO_CONTENT.value()
            reply.body.isNullOrEmpty() shouldBe true
        }
    }

    private fun shouldBeMissing(reply: Reply) = api.shouldFail(reply, HttpStatus.NOT_FOUND, NOT_FOUND_CODE)

    private fun sent(user: User): JsonNode = api.ok(api.get(user, SENT))

    private fun inbox(user: User): Inbox {
        val list = sent(user)
        val read = list.path("applications").associate {
            it.path("partyUuid").asText() to it.path("read").asBoolean()
        }
        return Inbox(
            pending = list.path("pendingCount").asInt(),
            changed = list.path("changedCount").asInt(),
            total = list.path("totalCount").asLong(),
            read = read,
        )
    }

    private fun isRead(user: User, scene: Scene): Boolean? = inbox(user).read[scene.party.toString()]

    private fun decided(user: User, verdict: String, scene: Scene = scenes.listed()): Scene {
        api.ok(scenes.request(NEW, scene, user))
        api.ok(scenes.decide(NEW, scene, user, verdict))
        return scene
    }

    /** Unread results of a post, also those the sent list no longer shows. */
    private fun unreadRows(scene: Scene): Long = api.count(
        "SELECT COUNT(*) FROM companion_application WHERE post_id = ? AND applicant_read = FALSE",
        scene.postId,
    )

    private fun readsOnly(verdict: String) {
        val user = api.user()
        val results = mapOf(APPROVE to decided(user, APPROVE), REJECT to decided(user, REJECT))
        val target = results.getValue(verdict)
        api.ok(scenes.request(NEW, scenes.listed(), user))
        val before = inbox(user)
        before.changed shouldBe 2
        results.values.map { before.read[it.party.toString()] } shouldBe listOf(false, false)

        shouldBeDone(read(user, target.post))

        val expected = before.read + (target.party.toString() to true)
        inbox(user) shouldBe before.copy(changed = 1, read = expected)
    }

    private fun readsAfterCompletion() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.complete(NEW, scene))
        inbox(applicant).changed shouldBe 1

        shouldBeDone(read(applicant, scene.post))

        isRead(applicant, scene) shouldBe true
        inbox(applicant).changed shouldBe 0
    }

    private fun readsTwice() {
        val user = api.user()
        val scene = decided(user, REJECT)
        decided(user, APPROVE)
        shouldBeDone(read(user, scene.post))
        val before = sent(user)
        isRead(user, scene) shouldBe true

        shouldBeDone(read(user, scene.post))

        sent(user) shouldBe before
    }

    private fun readsBeforeDecision(verdict: String) {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val before = sent(applicant)

        shouldBeDone(read(applicant, scene.post))

        sent(applicant) shouldBe before
        api.ok(scenes.decide(NEW, scene, applicant, verdict))
        isRead(applicant, scene) shouldBe false
        inbox(applicant).changed shouldBe 1
    }

    // The clock cannot be moved over HTTP, so the rejection is moved back past the 3 day wait instead.
    private fun readsLatest() {
        val user = api.user()
        val scene = decided(user, REJECT)
        api.jdbc.update(
            """UPDATE companion_application SET status_changed_at = DATEADD(HOUR, -73, status_changed_at)
               WHERE post_id = ?""",
            scene.postId,
        )
        decided(user, REJECT, scene)
        inbox(user).total shouldBe 1L
        isRead(user, scene) shouldBe false

        shouldBeDone(read(user, scene.post))

        isRead(user, scene) shouldBe true
        inbox(user).changed shouldBe 0
    }

    private fun readsOwn(reader: Int) {
        val scene = scenes.listed()
        val applicants = List(2) { api.user() }
        applicants.forEach { decided(it, REJECT, scene) }
        val other = applicants[1 - reader]
        val before = inbox(other)

        shouldBeDone(read(applicants[reader], scene.post))

        isRead(applicants[reader], scene) shouldBe true
        inbox(other) shouldBe before
        isRead(other, scene) shouldBe false
    }

    private fun othersOnly(byHost: Boolean) {
        val applicant = api.user()
        val scene = decided(applicant, REJECT)

        shouldBeMissing(read(if (byHost) scene.host else api.user(), scene.post))

        isRead(applicant, scene) shouldBe false
        inbox(applicant).changed shouldBe 1
    }

    private fun cancelled() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.cancel(NEW, scene, applicant))

        shouldBeMissing(read(applicant, scene.post))
    }

    private fun partyUuid() {
        val user = api.user()
        val scene = decided(user, REJECT)

        shouldBeMissing(read(user, scene.party))

        isRead(user, scene) shouldBe false
    }

    private fun anonymous() {
        val user = api.user()
        val scene = decided(user, REJECT)
        val uri = URI.create("http://localhost:${scenes.port}/api/v1$SENT/${scene.post}/read")
        val request = HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.noBody()).build()

        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())

        response.statusCode() shouldBe HttpStatus.UNAUTHORIZED.value()
        isRead(user, scene) shouldBe false
    }

    private fun hiddenAfter(change: (Scene, User) -> Reply) {
        val member = api.user()
        val scene = decided(member, APPROVE)
        api.ok(change(scene, member))
        isRead(member, scene) shouldBe null

        shouldBeMissing(read(member, scene.post))

        unreadRows(scene) shouldBe 1L
    }

    private fun readsAll(afterOne: Boolean) {
        val user = api.user()
        val results = listOf(decided(user, APPROVE), decided(user, REJECT), decided(user, REJECT))
        if (afterOne) shouldBeDone(read(user, results.first().post))

        shouldBeDone(readAll(user))

        val after = inbox(user)
        after.changed shouldBe 0
        after.read shouldBe results.associate { it.party.toString() to true }
    }

    private fun rejectedOnDraft(user: User): Scene {
        val draft = scenes.draft()
        api.ok(scenes.request(OLD, draft, user))
        api.ok(scenes.decide(OLD, draft, user, REJECT))
        return draft
    }

    private fun draftApplication() {
        val user = api.user()
        val draft = rejectedOnDraft(user)

        shouldBeMissing(read(user, draft.post))

        isRead(user, draft) shouldBe false
        shouldBeDone(readAll(user))
        isRead(user, draft) shouldBe true
        inbox(user).changed shouldBe 0
    }

    private fun publishedLater() {
        val user = api.user()
        val scene = scenes.publish(rejectedOnDraft(user))

        shouldBeDone(read(user, scene.post))

        isRead(user, scene) shouldBe true
    }

    private companion object {
        const val SENT = "/notification-center/sent-applications"
        const val NOT_FOUND_CODE = "SENT_APPLICATION_NOT_FOUND"
    }
}
```

## Questions
None.
