package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRowLockImpl
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * AT-002: completing a party over HTTP rejects its pending requests and leaves one rendered
 * PARTY_JOIN_AUTO_REJECTED outbox row per applicant (G11). Also pins that the pending rows are read
 * by one locked query without per-applicant lazy loads, and that a second rejection of a
 * re-application is not deduped away.
 */
// Same context settings as TravelDestinationApiIntegrationTest on purpose: one cached context.
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=$TRAVEL_DESTINATION_H2_URL", "spring.jpa.properties.hibernate.generate_statistics=true",
    ],
)
@ActiveProfiles("test")
@Import(CountingTourConfig::class)
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompletionAutoRejectIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var companionMembers: CompanionMemberRepository
    @Autowired private lateinit var companionApplications: CompanionApplicationRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory


    private class OutboxRow(val userId: Long, val type: String, val title: String?, val body: String?)

    private class Seed(
        val party: Post,
        val host: User,
        val member: User,
        val applicants: List<User>,
        val rejected: User,
    )

    private fun user(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    private fun membership(party: Post, user: User, role: CompanionRole): CompanionMember =
        companionMembers.save(CompanionMember(party, user, role))

    private fun application(party: Post, user: User, status: ApplicationStatus): CompanionApplication {
        val application = CompanionApplication.submit(party, user, null)
        if (status == ApplicationStatus.REJECTED) application.reject()
        return companionApplications.save(application)
    }

    private fun seed(pendingCount: Int): Seed {
        val now = Instant.now()
        val party = parties.save(
            Post(
                itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                destination = "제주", joined = 2, capacity = CAPACITY, title = PARTY_NAME,
            )
        )
        val host = user()
        val member = user()
        val rejected = user()
        membership(party, host, CompanionRole.HOST)
        membership(party, member, CompanionRole.MEMBER)
        application(party, rejected, ApplicationStatus.REJECTED)
        val applicants = List(pendingCount) { user() }
        applicants.forEach { application(party, it, ApplicationStatus.PENDING) }
        return Seed(party, host, member, applicants, rejected)
    }

    private fun call(method: HttpMethod, path: String, user: User, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun ok(response: ResponseEntity<String>) {
        response.statusCode.is2xxSuccessful shouldBe true
    }

    private fun complete(party: Post, host: User) =
        ok(call(HttpMethod.POST, "/parties/${party.legacyPartyUuid}/complete", host))

    private fun apply(party: Post, applicant: User) =
        ok(
            call(
                HttpMethod.POST,
                "/parties/${party.legacyPartyUuid}/join-requests",
                applicant,
                mapOf("applicationNote" to "hi"),
            ),
        )

    private fun reject(party: Post, host: User, applicant: User) =
        ok(call(HttpMethod.POST, "/parties/${party.legacyPartyUuid}/join-requests/${applicant.uuid}/reject", host))

    private fun memberStatus(party: Post, user: User): MemberStatus? =
        companionMembers.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, user.uuid)?.memberStatus

    private fun applicationStatus(party: Post, user: User): ApplicationStatus? =
        companionApplications
            .findFirstByPostLegacyPartyUuidAndApplicantUuidOrderByIdDesc(party.legacyPartyUuid, user.uuid)?.status

    private fun outbox(users: Collection<User>, type: String): List<OutboxRow> =
        jdbc.query(
            "SELECT user_id, type, title, body FROM notification_outbox WHERE type = ? AND dedup_key LIKE ?",
            { rs, _ ->
                OutboxRow(rs.getLong("user_id"), rs.getString("type"), rs.getString("title"), rs.getString("body"))
            },
            type, "join_rejected:%",
        ).filter { row -> users.any { it.id == row.userId } }

    /** Moves the stored rejection time past the 24h re-apply cooldown. */
    private fun backdateRejection(party: Post, applicant: User) {
        jdbc.update(
            "UPDATE companion_application SET status_changed_at = ? WHERE post_id = ? AND applicant_id = ?",
            Timestamp.from(Instant.now().minus(COOLDOWN_PASSED_HOURS, ChronoUnit.HOURS)), party.id, applicant.id,
        )
    }

    private class Counts(val lockQueries: Long, val entityFetches: Long)

    private fun countDuring(block: () -> Unit): Counts {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val lockStats = statistics.getQueryStatistics(CompanionApplicationRowLockImpl.LOCK_ALL_BY_PARTY_QUERY)
        val lockBefore = lockStats.executionCount
        val fetchBefore = statistics.entityFetchCount
        block()
        return Counts(lockStats.executionCount - lockBefore, statistics.entityFetchCount - fetchBefore)
    }

    init {
        extensions(SpringExtension())

        given("대기 신청 2건, 파티원 1명, 이미 거절된 신청 1건이 있는 파티") {
            `when`("파티장이 완료하면") {
                then("대기 신청만 거절되고 두 신청자에게만 자동 거절 알림이 문구대로 쌓인다") {
                    val seed = seed(pendingCount = 2)

                    complete(seed.party, seed.host)

                    seed.applicants.map { applicationStatus(seed.party, it) } shouldBe
                        listOf(ApplicationStatus.REJECTED, ApplicationStatus.REJECTED)
                    memberStatus(seed.party, seed.host) shouldBe MemberStatus.JOINED
                    memberStatus(seed.party, seed.member) shouldBe MemberStatus.JOINED
                    applicationStatus(seed.party, seed.rejected) shouldBe ApplicationStatus.REJECTED

                    val everyone = seed.applicants + listOf(seed.host, seed.member, seed.rejected)
                    val rows = outbox(everyone, AUTO_REJECTED)
                    rows.map { it.userId } shouldContainExactlyInAnyOrder seed.applicants.map { it.id }
                    rows.map { it.title }.toSet() shouldBe setOf("[동행 참여 신청 마감]")
                    rows.map { it.body }.toSet() shouldBe setOf("$PARTY_NAME 동행이 완료되어 신청이 마감되었어요.")
                }
            }
        }

        given("대기 신청이 1건인 파티와 3건인 파티") {
            `when`("각각 완료하면") {
                then("대기 행 잠금 조회는 한 번씩이고 신청자 수가 늘어도 지연 로딩이 늘지 않는다") {
                    val one = seed(pendingCount = 1)
                    val three = seed(pendingCount = 3)

                    val oneCounts = countDuring { complete(one.party, one.host) }
                    val threeCounts = countDuring { complete(three.party, three.host) }

                    oneCounts.lockQueries shouldBe 1L
                    threeCounts.lockQueries shouldBe 1L
                    threeCounts.entityFetches shouldBe oneCounts.entityFetches
                    outbox(three.applicants, AUTO_REJECTED).size shouldBe three.applicants.size
                }
            }
        }

        given("한 번 거절된 신청자가 재신청 대기를 지나 다시 신청한 파티") {
            `when`("파티장이 다시 거절하면") {
                then("두 번째 거절 알림도 쌓인다") {
                    val seed = seed(pendingCount = 0)
                    val applicant = user()
                    apply(seed.party, applicant)
                    reject(seed.party, seed.host, applicant)
                    backdateRejection(seed.party, applicant)

                    apply(seed.party, applicant)
                    reject(seed.party, seed.host, applicant)

                    outbox(listOf(applicant), REJECTED).size shouldBe 2
                }
            }

            `when`("파티장이 파티를 완료하면") {
                then("자동 거절 알림이 막히지 않고 쌓인다") {
                    val seed = seed(pendingCount = 0)
                    val applicant = user()
                    apply(seed.party, applicant)
                    reject(seed.party, seed.host, applicant)
                    backdateRejection(seed.party, applicant)
                    apply(seed.party, applicant)

                    complete(seed.party, seed.host)

                    outbox(listOf(applicant), AUTO_REJECTED).size shouldBe 1
                    applicationStatus(seed.party, applicant) shouldBe ApplicationStatus.REJECTED
                }
            }
        }

        given("대기 신청이 없는 파티") {
            `when`("완료하면") {
                then("자동 거절 알림이 쌓이지 않는다") {
                    val seed = seed(pendingCount = 0)

                    complete(seed.party, seed.host)

                    outbox(listOf(seed.host, seed.member, seed.rejected), AUTO_REJECTED).shouldBeEmpty()
                }
            }
        }
    }

    private companion object {
        const val TAG_LENGTH = 10
        const val TRIP_DAYS = 3L
        const val CAPACITY = 6
        const val PARTY_NAME = "제주 동행"
        const val COOLDOWN_PASSED_HOURS = 25L
        const val AUTO_REJECTED = "PARTY_JOIN_AUTO_REJECTED"
        const val REJECTED = "PARTY_JOIN_REJECTED"
    }
}
