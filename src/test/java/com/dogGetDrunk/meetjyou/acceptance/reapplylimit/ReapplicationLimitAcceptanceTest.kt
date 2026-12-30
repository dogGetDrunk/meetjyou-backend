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
