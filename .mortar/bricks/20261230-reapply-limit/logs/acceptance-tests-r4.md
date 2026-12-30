## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid partition | Invalid / blocked partition | Expected result |
|---|---|---|---|---|
| AC1, AC2 | Elapsed time since cancellation | `>= 30m` | `< 30m` | `< 30m`: 409 `PARTY_JOIN_CANCELLED_COOLDOWN`, no new row/notification; `>= 30m`: 201 new `PENDING` row + host notification |
| AC3 | Number of prior cancellations (each waited `>= 30m`) | 0, 1, 2, 3+ | — | Always allowed; new `PENDING` row every time |
| AC4, AC5 | Elapsed time since first rejection (count = 1) | `>= 3d` | `< 3d` | `< 3d`: 409 `PARTY_JOIN_REJECTED_COOLDOWN`, no new row/notification; `>= 3d`: 201 new `PENDING` row + host notification |
| AC6 | Total rejection count on the companion | 0, 1 | `>= 2` | `>= 2`: 409 `PARTY_JOIN_REAPPLY_EXHAUSTED` regardless of elapsed time |
| AC7 | Cancelled re-application after 1 rejection | Counts as 0 rejections | — | `< 30m` after cancel: 409 `PARTY_JOIN_CANCELLED_COOLDOWN`; `>= 30m`: 201 new row; second rejection exhausts further applies |
| AC8 | `(user, companion)` pair scope | Different companion or different user | Same blocked pair | Unblocked pairs succeed (201) |
| AC9 | Readers after first application cancelled | Host pending list, received/sent inbox & counts, my applications, post `myApplicationStatus`, sent single read | — | Absent from lists/counts, `myApplicationStatus` is null, single read is 404 `SENT_APPLICATION_NOT_FOUND` |
| AC10 | Readers after re-application cancelled with 1 prior rejection | Sent applications, my applications, post `myApplicationStatus` | — | Prior `REJECTED` row shown again |
| AC11 | Actions after cancel with 0 prior rejections | — | Repeat cancel, approve, reject, leave | 404, 404, 404, 403 |
| AC12 | Completion with a `CANCELLED` row present | Completion proceeds | — | `CANCELLED` stays `CANCELLED`, no auto-rejection notification |
| AC13 | Stored row immediately after cancel | Status `CANCELLED`, note/appliedAt/read flags preserved, `status_changed_at` updated | — | Row remains intact with updated `status_changed_at` |
| AC14 | Duplicate request while `PENDING` exists | Open companion with capacity | — | Existing `PENDING` row returned (201), no new row or notification |
| AC15 | Precedence against companion/membership gates | — | Completed, closed, full, already member, left, banned | Existing gate error returned before re-application limits |
| AC17 | Cleanup of `CANCELLED` rows | Lone-host post delete, withdrawn user purge | — | Succeeds, `CANCELLED` row deleted, no `PARTY_DELETED` notification |
| AC18 | Route family | `/parties/{partyUuid}` and `/posts/{postUuid}` | — | Identical 409 status and error code on both families |
| AC20 | Actions after cancel with 1 prior rejection | — | Repeat cancel, approve, reject, leave | Prior `REJECTED` governs: 409, 404, 204 no-op, 409 |

### Boundary value analysis

| Case | Boundary | Below boundary | Above boundary | Expected result |
|---|---|---|---|---|
| AC1, AC2 | Cancellation cooldown = 30m | `30m - 10s` | `30m + 1s` | `29m50s` -> 409 `PARTY_JOIN_CANCELLED_COOLDOWN`; `30m01s` -> 201 `PENDING` |
| AC4, AC5 | Rejection cooldown = 3d | `3d - 10s` | `3d + 1s` | `2d23h59m50s` -> 409 `PARTY_JOIN_REJECTED_COOLDOWN`; `3d01s` -> 201 `PENDING` |
| AC6 | Rejection exhaustion = 2 | 1 rejection (after 3d) | 2 rejections (0s and `3d + 1h` after 2nd) | Both 2-rejection inputs -> 409 `PARTY_JOIN_REAPPLY_EXHAUSTED` |
| AC7 | Post-rejection retry cancellation cooldown = 30m | `29m` | `31m` | `29m` -> 409 `PARTY_JOIN_CANCELLED_COOLDOWN`; `31m` -> 201 `PENDING` |
| AC22 | Overlapping rejection cooldown (3d) and cancel cooldown (30m) | Rejection `25h` old, cancel `30m + 1s` / `10m` old | — | Both -> 409 `PARTY_JOIN_REJECTED_COOLDOWN` |

### Decision table testing

| Case | Condition combination | Expected result |
|---|---|---|
| AC15 | Exhausted + completed companion | 409 `PARTY_COMPLETED` |
| AC15 | Exhausted + recruitment closed | 409 `PARTY_RECRUITMENT_CLOSED` |
| AC15 | Exhausted + full companion | 409 `PARTY_FULL` |
| AC15 | Exhausted + `JOINED` member | 409 `PARTY_JOIN_ALREADY_MEMBER` |
| AC15 | Exhausted + `LEFT` member | 409 `PARTY_JOIN_NOT_ALLOWED` |
| AC15 | Exhausted + `BANNED` member | 409 `PARTY_JOIN_BANNED` |
| AC22 | Rejection `25h` old + newer cancel `30m01s` old | 409 `PARTY_JOIN_REJECTED_COOLDOWN` |
| AC22 | Rejection `25h` old + newer cancel `10m` old | 409 `PARTY_JOIN_REJECTED_COOLDOWN` |
| AC22 | Two old rejections + newer cancel just made | 409 `PARTY_JOIN_REAPPLY_EXHAUSTED` |

### State transition testing

| Case | Current state | Event | Next state / Outcome |
|---|---|---|---|
| AC13 | `PENDING` | Applicant cancels | `CANCELLED` (same row kept, `status_changed_at` updated, metadata unchanged) |
| AC2 | `CANCELLED` (`>= 30m`) | Applicant re-applies | New `PENDING` row added |
| AC1 | `CANCELLED` (`< 30m`) | Applicant re-applies | Stay `CANCELLED` (409 `PARTY_JOIN_CANCELLED_COOLDOWN`) |
| AC11 | `CANCELLED` (no prior `REJECTED`) | Cancel / approve / reject / leave | Unchanged (404 / 404 / 404 / 403) |
| AC20 | `REJECTED` then `CANCELLED` | Cancel / approve / reject / leave | Unchanged (409 / 404 / 204 no-op / 409) |
| AC12 | `CANCELLED` and `PENDING` | Host completes companion | `CANCELLED` unchanged (no alert); `PENDING` -> `REJECTED` (auto-rejected alert) |
| AC7 | `REJECTED` -> `CANCELLED` -> `PENDING` | Host rejects | 2nd `REJECTED` -> permanently blocked (`PARTY_JOIN_REAPPLY_EXHAUSTED`) |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/reapplylimit/CancelledApplicationVisibilityAcceptanceTest.kt`
Cases: AC9, AC10, AC11, AC12, AC13, AC17, AC20
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.reapplylimit

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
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
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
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
        call(
            HttpMethod.POST,
            "/parties/${s.post.legacyPartyUuid}/join-requests",
            s.applicant,
            mapOf("applicationNote" to note),
        )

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

                    val legacyPending = json(
                        call(HttpMethod.GET, "/parties/${s.post.legacyPartyUuid}/join-requests", s.host),
                    )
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

                    val singleRead = call(
                        HttpMethod.POST,
                        "/notification-center/sent-applications/${s.post.uuid}/read",
                        s.applicant,
                    )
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
                    call(
                        HttpMethod.POST,
                        "/parties/${s.post.legacyPartyUuid}/join-requests",
                        pendingUser,
                        mapOf("applicationNote" to "wait"),
                    ).statusCode shouldBe HttpStatus.CREATED

                    call(
                        HttpMethod.POST,
                        "/parties/${s.post.legacyPartyUuid}/complete",
                        s.host,
                    ).statusCode shouldBe HttpStatus.NO_CONTENT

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
                then(
                    "the row stays with CANCELLED status, preserved note/appliedAt/read flags, " +
                        "and updated status_changed_at",
                ) {
                    val s = scene()
                    apply(s, "saved note").statusCode shouldBe HttpStatus.CREATED
                    val original = rows(s).single()
                    val earlier = Instant.now().minus(PRE_CANCEL_AGE).truncatedTo(ChronoUnit.SECONDS)
                    backdate(original.id, earlier)
                    jdbc.update(
                        "UPDATE companion_application SET host_read = true, applicant_read = false WHERE id = ?",
                        original.id,
                    )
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
                then(
                    "deletion succeeds, the cancelled row is gone, " +
                        "and no PARTY_DELETED alert goes to the cancelled user",
                ) {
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
                    count(
                        "SELECT COUNT(*) FROM companion_application WHERE applicant_id = ?",
                        s.applicant.id,
                    ) shouldBe 0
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

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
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
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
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
        call(
            HttpMethod.POST,
            "/parties/${s.post.legacyPartyUuid}/join-requests",
            s.applicant,
            mapOf("applicationNote" to note),
        )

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

    private fun insertApplication(
        s: Scene,
        status: String,
        appliedAt: Instant,
        statusChangedAt: Instant,
        note: String = DEFAULT_NOTE,
    ) {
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
        insertApplication(
            s,
            STATUS_REJECTED,
            now.minus(secondAge).minusSeconds(APPLY_LEAD_SECONDS),
            now.minus(secondAge),
        )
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
                            insertApplication(
                                s,
                                STATUS_CANCELLED,
                                Instant.now().minus(Duration.ofMinutes(1)),
                                Instant.now(),
                            )
                        },
                        CODE_REJECTED_COOLDOWN to { s ->
                            insertApplication(
                                s,
                                STATUS_REJECTED,
                                Instant.now().minus(Duration.ofHours(1)),
                                Instant.now(),
                            )
                        },
                        CODE_EXHAUSTED to { s -> seedTwoRejections(s, secondAge = Duration.ZERO) },
                    )
                    blocks.forEach { (code, block) ->
                        val first = scene()
                        block(first)
                        assertConflict(applyParty(first), code)

                        val secondCompanion = createCompanion(first.host)
                        val otherUser = createUser()
                        applyParty(
                            Scene(secondCompanion, first.host, first.applicant),
                        ).statusCode shouldBe HttpStatus.CREATED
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
                    call(
                        HttpMethod.POST,
                        "/parties/${s.post.legacyPartyUuid}/complete",
                        s.host,
                    ).statusCode shouldBe HttpStatus.NO_CONTENT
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
                    insertApplication(
                        cancelled,
                        STATUS_CANCELLED,
                        Instant.now().minus(CANCEL_WAIT_SAFE),
                        Instant.now().minus(CANCEL_JUST_INSIDE),
                    )
                    assertSameConflictOnBothRoutes(cancelled, CODE_CANCELLED_COOLDOWN)

                    val rejected = scene()
                    insertApplication(
                        rejected,
                        STATUS_REJECTED,
                        Instant.now().minus(REJECT_WAIT_LONG),
                        Instant.now().minus(REJECT_JUST_INSIDE),
                    )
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
                    insertApplication(
                        s,
                        STATUS_CANCELLED,
                        now.minus(LEGACY_RETRY_APPLY_AGE),
                        now.minus(CANCEL_JUST_OUTSIDE),
                    )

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
                    insertApplication(
                        s,
                        STATUS_PENDING,
                        Instant.now().minus(TEN_MINUTES),
                        Instant.now().minus(TEN_MINUTES),
                    )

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

## Questions

None.
