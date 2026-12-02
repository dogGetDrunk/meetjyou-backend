package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.dogGetDrunk.meetjyou.userparty.UserPartyRowLockImpl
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
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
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
    @Autowired private lateinit var parties: PartyRepository
    @Autowired private lateinit var userParties: UserPartyRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

    private class OutboxRow(val userId: Long, val type: String, val title: String?, val body: String?)

    private class Seed(
        val party: Party,
        val host: User,
        val member: User,
        val applicants: List<User>,
        val rejected: User,
    )

    private fun user(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    private fun membership(party: Party, user: User, role: PartyRole, status: MemberStatus): UserParty {
        val membership = UserParty(party, user, role)
        when (status) {
            MemberStatus.PENDING -> membership.pending()
            MemberStatus.REJECTED -> membership.reject()
            else -> Unit
        }
        return userParties.save(membership)
    }

    private fun seed(pendingCount: Int): Seed {
        val now = Instant.now()
        val party = parties.save(
            Party(
                itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                destination = "제주", joined = 2, capacity = CAPACITY, name = PARTY_NAME,
            )
        )
        val host = user()
        val member = user()
        val rejected = user()
        membership(party, host, PartyRole.HOST, MemberStatus.JOINED)
        membership(party, member, PartyRole.MEMBER, MemberStatus.JOINED)
        membership(party, rejected, PartyRole.MEMBER, MemberStatus.REJECTED)
        val applicants = List(pendingCount) { user() }
        applicants.forEach { membership(party, it, PartyRole.MEMBER, MemberStatus.PENDING) }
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

    private fun complete(party: Party, host: User) = ok(call(HttpMethod.POST, "/parties/${party.uuid}/complete", host))

    private fun apply(party: Party, applicant: User) =
        ok(call(HttpMethod.POST, "/parties/${party.uuid}/join-requests", applicant, mapOf("applicationNote" to "hi")))

    private fun reject(party: Party, host: User, applicant: User) =
        ok(call(HttpMethod.POST, "/parties/${party.uuid}/join-requests/${applicant.uuid}/reject", host))

    private fun status(party: Party, user: User): MemberStatus? =
        userParties.findByParty_UuidAndUser_Uuid(party.uuid, user.uuid)?.memberStatus

    private fun outbox(users: Collection<User>, type: String): List<OutboxRow> =
        jdbc.query(
            "SELECT user_id, type, title, body FROM notification_outbox WHERE type = ? AND dedup_key LIKE ?",
            { rs, _ ->
                OutboxRow(rs.getLong("user_id"), rs.getString("type"), rs.getString("title"), rs.getString("body"))
            },
            type, "join_rejected:%",
        ).filter { row -> users.any { it.id == row.userId } }

    private fun dedupKeys(user: User): List<String> =
        jdbc.queryForList(
            "SELECT dedup_key FROM notification_outbox WHERE user_id = ? AND dedup_key LIKE ?",
            String::class.java, user.id, "join_rejected:%",
        )

    /** Moves the stored rejection time past the 24h re-apply cooldown. */
    private fun backdateRejection(party: Party, applicant: User) {
        tx.executeWithoutResult {
            val membership = userParties.findByParty_UuidAndUser_Uuid(party.uuid, applicant.uuid)
                ?: error("membership missing")
            membership.statusChangedAt = Instant.now().minus(COOLDOWN_PASSED_HOURS, ChronoUnit.HOURS)
        }
    }

    /**
     * The test skips the real 24h between two rejections, and reject() stamps the wall clock, so
     * both could land in one second and share a dedup key. Wait the first key's second out.
     */
    private fun waitPastSecondOf(dedupKey: String) {
        val second = dedupKey.substringAfterLast(':').toLong()
        while (Instant.now().epochSecond <= second) {
            Thread.sleep(POLL_MILLIS)
        }
    }

    private class Counts(val lockQueries: Long, val entityFetches: Long)

    private fun countDuring(block: () -> Unit): Counts {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val lockStats = statistics.getQueryStatistics(UserPartyRowLockImpl.LOCK_ALL_BY_STATUS_QUERY)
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

                    seed.applicants.map { status(seed.party, it) } shouldBe
                        listOf(MemberStatus.REJECTED, MemberStatus.REJECTED)
                    status(seed.party, seed.host) shouldBe MemberStatus.JOINED
                    status(seed.party, seed.member) shouldBe MemberStatus.JOINED
                    status(seed.party, seed.rejected) shouldBe MemberStatus.REJECTED

                    val everyone = seed.applicants + listOf(seed.host, seed.member, seed.rejected)
                    val rows = outbox(everyone, AUTO_REJECTED)
                    rows.map { it.userId } shouldContainExactlyInAnyOrder seed.applicants.map { it.id }
                    rows.map { it.title }.toSet() shouldBe setOf("[파티 참여 신청 마감]")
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
                    val firstKey = dedupKeys(applicant).single()
                    backdateRejection(seed.party, applicant)
                    waitPastSecondOf(firstKey)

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
                    val firstKey = dedupKeys(applicant).single()
                    backdateRejection(seed.party, applicant)
                    waitPastSecondOf(firstKey)
                    apply(seed.party, applicant)

                    complete(seed.party, seed.host)

                    outbox(listOf(applicant), AUTO_REJECTED).size shouldBe 1
                    status(seed.party, applicant) shouldBe MemberStatus.REJECTED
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
        const val POLL_MILLIS = 50L
        const val AUTO_REJECTED = "PARTY_JOIN_AUTO_REJECTED"
        const val REJECTED = "PARTY_JOIN_REJECTED"
    }
}
