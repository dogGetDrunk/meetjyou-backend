package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder.Companion.kst
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.time.Instant

/**
 * AT-001, AT-002, AT-003: the purge deletes every remaining membership row of the purged user and
 * the plans no party or post links to (with their markers), keeps linked plans and other users'
 * data, and runs the same number of queries for one and two rows and plans of each kind.
 */
// Same context settings as WithdrawalCompanionExitIntegrationTest on purpose: one cached context.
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
class WithdrawnUserPurgeIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var context: ConfigurableApplicationContext
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var plans: PlanRepository
    @Autowired private lateinit var companionPlans: CompanionPlanRepository
    @Autowired private lateinit var purgeService: WithdrawnUserPurgeService
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory

    private val seeder by lazy { CompanionExitSeeder(context) }

    /** What withdrawal leaves behind: [copies] parties and plans of each kind, all owned by [user]. */
    private inner class Leftovers(val user: User, copies: Int) {
        val otherHost = seeder.user()
        val otherParties = List(copies * REMAINING_KINDS) { seeder.party(joinedCount = 1) }
        val completed = List(copies) { seeder.party(joinedCount = 1, CompanionExitSeeder.PartyArgs(completed = true)) }
        val copiedPlans = List(copies) { plan(user) }
        val unlinkedPlans = List(copies) { plan(user) }
        val companionPlanIds = mutableListOf<Long>()

        init {
            otherParties.forEachIndexed { idx, party ->
                seeder.member(party, otherHost, CompanionRole.HOST, MemberStatus.JOINED)
                when (idx % REMAINING_KINDS) {
                    0 -> seeder.application(party, user, ApplicationStatus.REJECTED)
                    1 -> seeder.member(party, user, CompanionRole.MEMBER, MemberStatus.LEFT)
                    else -> seeder.member(party, user, CompanionRole.MEMBER, MemberStatus.BANNED)
                }
                // An accepted application stays behind a LEFT or BANNED membership.
                if (idx % REMAINING_KINDS != 0) seeder.application(party, user, ApplicationStatus.ACCEPTED)
            }
            completed.zip(copiedPlans).forEach { (party, plan) ->
                seeder.member(party, user, CompanionRole.HOST, MemberStatus.LEFT)
                seeder.member(party, otherHost, CompanionRole.MEMBER, MemberStatus.JOINED)
                companionPlanIds += seeder.linkPlan(party, plan).id
                seeder.post(party, user, isPlanPublic = true)
            }
        }
    }

    private fun plan(owner: User): Plan =
        seeder.plan(owner, kst(10, 30), kst(11, 5), listOf(kst(11, 1) to "메모", kst(11, 4) to null))

    private fun withdrawnUser(at: Instant): User {
        val user = seeder.user()
        user.withdraw(at)
        return users.save(user)
    }

    private fun count(sql: String, id: Long): Int =
        jdbc.queryForObject(sql, Int::class.javaObjectType, id) ?: 0

    private fun membershipCount(user: User): Int = count("select count(*) from user_party where user_id = ?", user.id)

    private fun applicationCount(user: User): Int =
        count("select count(*) from party_application where applicant_id = ?", user.id)

    private fun markerCount(plan: Plan): Int = count("select count(*) from marker where plan_id = ?", plan.id)

    private fun companionPlanMarkerCount(companionPlanId: Long): Int =
        count("select count(*) from party_plan_marker where party_plan_id = ?", companionPlanId)

    private fun postPlanPublic(party: Party): Boolean? = jdbc.queryForList(
        "select is_plan_public from post where party_id = ?", Boolean::class.javaObjectType, party.id,
    ).firstOrNull()

    private fun purge(user: User) = purgeService.purge(listOf(user.id), Instant.now())

    init {
        extensions(SpringExtension())

        given("거절, 탈퇴, 강퇴 기록과 계획서, 종료된 파티에 사본을 연결했던 계획서가 남은 탈퇴 회원 (AT-001, AT-002)") {
            `when`("유예 기간이 끝나 정리하면") {
                then("멤버십 행 전부와 회원의 계획서 전부를 지우고 파티 소유 계획서와 다른 회원 데이터는 남긴다") {
                    val target = Leftovers(withdrawnUser(Instant.now().minus(EXPIRED)), copies = 1)
                    val inGrace = Leftovers(withdrawnUser(Instant.now()), copies = 1)

                    purge(target.user) shouldBe 1

                    membershipCount(target.user) shouldBe 0
                    applicationCount(target.user) shouldBe 0
                    (target.unlinkedPlans + target.copiedPlans).forEach {
                        plans.existsById(it.id) shouldBe false
                        markerCount(it) shouldBe 0
                    }
                    target.completed.zip(target.companionPlanIds).forEach { (party, companionPlanId) ->
                        companionPlans.existsById(companionPlanId) shouldBe true
                        companionPlanMarkerCount(companionPlanId) shouldBe PARTY_PLAN_MARKERS
                        postPlanPublic(party) shouldBe true
                    }
                    membershipCount(target.otherHost) shouldBe target.otherParties.size + target.completed.size
                    membershipCount(inGrace.user) shouldBe inGrace.otherParties.size * 2 / REMAINING_KINDS +
                        inGrace.completed.size
                    applicationCount(inGrace.user) shouldBe inGrace.otherParties.size
                    (inGrace.unlinkedPlans + inGrace.copiedPlans).forEach {
                        plans.existsById(it.id) shouldBe true
                        markerCount(it) shouldBe MARKERS_PER_PLAN
                    }
                }
            }
        }

        given("각 종류를 하나씩 가진 회원과 둘씩 가진 회원 (AT-003)") {
            `when`("각자 정리하면") {
                then("JDBC 문장, 엔티티 지연 로딩, 컬렉션 로딩 수가 같다") {
                    // Prepared statements, not queryExecutionCount: the bulk deletes run as executeUpdate,
                    // which that counter skips. Statistics are context-wide and the outbox dispatcher polls
                    // every 2s, so a tick can land inside one measurement. Noise only adds; a loop query
                    // differs on every attempt.
                    val measure = { purgeCounts(copies = 1) to purgeCounts(copies = 2) }
                    var measured = measure()
                    var attempt = 1
                    while (measured.first != measured.second && attempt < MEASURE_ATTEMPTS) {
                        measured = measure()
                        attempt++
                    }
                    measured.second shouldBe measured.first
                }
            }
        }
    }

    private data class Counts(val statements: Long, val entities: Long, val collections: Long)

    private fun purgeCounts(copies: Int): Counts {
        val leftovers = Leftovers(withdrawnUser(Instant.now().minus(EXPIRED)), copies)
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val before = Counts(
            statistics.prepareStatementCount, statistics.entityFetchCount, statistics.collectionFetchCount,
        )
        purge(leftovers.user) shouldBe 1
        return Counts(
            statistics.prepareStatementCount - before.statements,
            statistics.entityFetchCount - before.entities,
            statistics.collectionFetchCount - before.collections,
        )
    }

    private companion object {
        // A rejected application, a LEFT membership and a BANNED membership.
        const val REMAINING_KINDS = 3
        val EXPIRED = User.WITHDRAWAL_GRACE_PERIOD.plusDays(1)
        const val MARKERS_PER_PLAN = 2

        // The copy keeps only the 11/1 marker: 11/4 falls after the party's last day (11/3).
        const val PARTY_PLAN_MARKERS = 1
        const val MEASURE_ATTEMPTS = 3
    }
}
