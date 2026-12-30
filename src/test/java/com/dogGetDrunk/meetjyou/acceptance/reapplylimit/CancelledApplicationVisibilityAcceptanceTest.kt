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
