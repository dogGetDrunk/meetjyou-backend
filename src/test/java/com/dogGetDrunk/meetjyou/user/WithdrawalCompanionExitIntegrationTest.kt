package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEvent
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventType
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitProbe
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder.Companion.kst
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.post.Post
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ApplicationEvent
import org.springframework.context.ApplicationListener
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.PayloadApplicationEvent
import org.springframework.context.annotation.Import
import org.springframework.http.HttpMethod
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * AT-006, AT-007: account withdrawal leaves every joined party in the same transaction with the
 * leave API's per-kind results, deletes the user's own pending requests, publishes no per-room
 * revocation, rolls everything back when its last step fails, keeps the result after a restore,
 * and runs the same number of queries for one and two parties of each kind.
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
class WithdrawalCompanionExitIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var context: ConfigurableApplicationContext
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var inbox: ApplicationInboxRepository
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val seeder by lazy { CompanionExitSeeder(context) }
    private val probe by lazy { CompanionExitProbe(rest, jwt, jdbc, context) }
    private val tx by lazy { TransactionTemplate(transactionManager) }

    /** Users whose MEMBER_LEFT room broadcast throws: the withdrawal's last step fails after every write. */
    private val failBroadcastFor: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    /** One party of each kind the leaver can be in, plus a pending request to someone else's party. */
    private inner class Mix(val leaver: User, soloApplicantCount: Int = 1) {
        val successor = seeder.user()
        val delegated = seeder.party(joinedCount = 2)
        val plan = seeder.plan(leaver, kst(10, 30), kst(11, 5), listOf(kst(11, 1) to "메모", kst(11, 4) to null))
        val solo = seeder.party(joinedCount = 1)
        val soloApplicants = List(soloApplicantCount) { seeder.user() }
        val soloApplicant = soloApplicants.first()
        val joinedAsMember = seeder.party(joinedCount = 2)
        val completed = seeder.party(joinedCount = 2, CompanionExitSeeder.PartyArgs(completed = true))
        val applied = seeder.party(joinedCount = 1)
        val memberRoomId: Long
        val companionPlanUuid: String

        init {
            seeder.member(delegated, leaver, CompanionRole.HOST, MemberStatus.JOINED, ACCEPTED)
            seeder.member(delegated, successor, CompanionRole.MEMBER, MemberStatus.JOINED, ACCEPTED.plusSeconds(1))
            seeder.application(delegated, seeder.user())
            seeder.room(delegated, listOf(leaver, successor))
            companionPlanUuid = seeder.linkPlan(delegated, plan).uuid.toString()
            seeder.post(delegated, leaver, isPlanPublic = true)

            seeder.member(solo, leaver, CompanionRole.HOST, MemberStatus.JOINED)
            soloApplicants.forEach { seeder.application(solo, it) }
            // A rejected application also sits on the deleted party (FK); its applicant gets no PARTY_DELETED.
            seeder.application(solo, seeder.user(), ApplicationStatus.REJECTED)
            seeder.room(solo, listOf(leaver), messageFrom = leaver)
            seeder.post(solo, leaver)

            val otherHost = seeder.user()
            seeder.member(joinedAsMember, otherHost, CompanionRole.HOST, MemberStatus.JOINED)
            seeder.member(joinedAsMember, leaver, CompanionRole.MEMBER, MemberStatus.JOINED)
            seeder.application(joinedAsMember, leaver, ApplicationStatus.REJECTED)
            seeder.application(joinedAsMember, leaver, ApplicationStatus.ACCEPTED)
            memberRoomId = seeder.room(joinedAsMember, listOf(otherHost, leaver)).id

            seeder.member(completed, leaver, CompanionRole.HOST, MemberStatus.JOINED)
            seeder.member(completed, seeder.user(), CompanionRole.MEMBER, MemberStatus.JOINED)
            seeder.room(completed, listOf(leaver))

            seeder.member(applied, seeder.user(), CompanionRole.HOST, MemberStatus.JOINED)
            seeder.application(applied, leaver)
        }
    }

    private fun withdraw(user: User): ResponseEntity<String> = probe.call(HttpMethod.DELETE, "/users/me", user)

    private fun statusOf(user: User): UserStatus = users.findById(user.id).orElseThrow().status

    private fun exists(party: Post): Boolean = probe.count("SELECT COUNT(*) FROM post WHERE id = ?", party.id) == 1

    private fun roleAndStatus(party: Post, user: User) = probe.membership(party, user)?.let { it.role to it.status }

    private class Counts(val queries: Long, val entities: Long, val collections: Long) {
        override fun equals(other: Any?) =
            other is Counts && queries == other.queries && entities == other.entities &&
                collections == other.collections

        override fun hashCode() = listOf(queries, entities, collections).hashCode()

        override fun toString() = "queries=$queries entities=$entities collections=$collections"
    }

    private fun countDuring(block: () -> Unit): Counts {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val queries = statistics.queryExecutionCount
        val entities = statistics.entityFetchCount
        val collections = statistics.collectionFetchCount
        block()
        return Counts(
            statistics.queryExecutionCount - queries,
            statistics.entityFetchCount - entities,
            statistics.collectionFetchCount - collections,
        )
    }

    private fun withdrawalCounts(copies: Int, soloApplicants: Int): Counts {
        val leaver = seeder.user()
        repeat(copies) { Mix(leaver, soloApplicants) }
        return countDuring { probe.ok(withdraw(leaver)) }
    }

    init {
        extensions(SpringExtension())

        beforeSpec {
            context.addApplicationListener(
                ApplicationListener<ApplicationEvent> { event ->
                    val room = (event as? PayloadApplicationEvent<*>)?.payload as? ChatRoomEvent
                    if (room?.type == ChatRoomEventType.MEMBER_LEFT && room.actorUserUuid in failBroadcastFor) {
                        error("injected broadcaster failure")
                    }
                },
            )
        }

        given("위임, 혼자 삭제, 파티원, 종료 파티와 다른 파티 대기 신청 1건을 가진 회원 (AT-006)") {
            `when`("회원 탈퇴하면") {
                then("파티마다 탈퇴 API와 같은 결과가 나고 대기 신청은 지워지며 방별 접속 해제 이벤트는 없다") {
                    val m = Mix(seeder.user())
                    probe.ok(probe.markReceivedApplicationsRead(m.leaver))

                    probe.ok(withdraw(m.leaver))

                    statusOf(m.leaver) shouldBe UserStatus.DELETED
                    roleAndStatus(m.delegated, m.leaver) shouldBe ("MEMBER" to "LEFT")
                    roleAndStatus(m.delegated, m.successor) shouldBe ("HOST" to "JOINED")
                    probe.joined(m.delegated) shouldBe 1
                    probe.companionPlanUuid(m.delegated) shouldBe m.companionPlanUuid
                    probe.plansOwnedBy(m.successor) shouldBe 0
                    probe.outbox("host_delegated", m.delegated.legacyPartyUuid).map { it.userId } shouldContainExactly
                        listOf(m.successor.id)
                    tx.execute { inbox.countUnreadPendingForHost(m.successor.uuid) } shouldBe 1L

                    exists(m.solo) shouldBe false
                    probe.outbox("party_deleted", m.solo.legacyPartyUuid).map { it.userId } shouldContainExactly
                        listOf(m.soloApplicant.id)

                    roleAndStatus(m.joinedAsMember, m.leaver) shouldBe ("MEMBER" to "LEFT")
                    // Only pending applications go at withdrawal; decided ones wait for the purge.
                    probe.applications(m.joinedAsMember, m.leaver) shouldBe listOf("REJECTED", "ACCEPTED")
                    probe.joined(m.joinedAsMember) shouldBe 1
                    probe.isParticipant(m.leaver, m.memberRoomId) shouldBe false

                    roleAndStatus(m.completed, m.leaver) shouldBe ("HOST" to "LEFT")
                    exists(m.completed) shouldBe true

                    probe.applications(m.applied, m.leaver).shouldBeEmpty()
                    probe.revokedFor(m.leaver).shouldBeEmpty()
                }
            }
        }

        given("파티 멤버십이 없는 회원과 대기 신청만 있는 회원 (AT-006 빈 입력 경계)") {
            `when`("회원 탈퇴하면") {
                then("둘 다 성공하고 대기 신청은 지워진다") {
                    val nobody = seeder.user()
                    val applicantOnly = seeder.user()
                    val party = seeder.party(joinedCount = 1)
                    seeder.member(party, seeder.user(), CompanionRole.HOST, MemberStatus.JOINED)
                    seeder.application(party, applicantOnly)

                    probe.ok(withdraw(nobody))
                    probe.ok(withdraw(applicantOnly))

                    statusOf(nobody) shouldBe UserStatus.DELETED
                    statusOf(applicantOnly) shouldBe UserStatus.DELETED
                    probe.applications(party, applicantOnly).shouldBeEmpty()
                }
            }
        }

        given("자기 계획서를 붙인 파티의 파티장") {
            `when`("회원 탈퇴하면") {
                then("파티 계획서와 그 장소, 모집글 공개 여부가 그대로이고 떠난 사람의 원본은 정리 때까지 남는다") {
                    val leaver = seeder.user()
                    val successor = seeder.user()
                    val party = seeder.party(joinedCount = 2)
                    val plan = seeder.plan(leaver, kst(10, 30), kst(11, 5), listOf(kst(11, 1) to null))
                    seeder.member(party, leaver, CompanionRole.HOST, MemberStatus.JOINED, ACCEPTED)
                    seeder.member(party, successor, CompanionRole.MEMBER, MemberStatus.JOINED, ACCEPTED.plusSeconds(1))
                    seeder.room(party, listOf(leaver, successor))
                    val companionPlan = seeder.linkPlan(party, plan)
                    val post = seeder.post(party, leaver, isPlanPublic = true)
                    val markersSql = "SELECT COUNT(*) FROM companion_plan_marker WHERE companion_plan_id = ?"
                    val markers = probe.count(markersSql, companionPlan.id)

                    probe.ok(withdraw(leaver))

                    probe.companionPlanUuid(party) shouldBe companionPlan.uuid.toString()
                    probe.count(markersSql, companionPlan.id) shouldBe markers
                    probe.postPlanPublic(post.id) shouldBe true
                    probe.plansOwnedBy(leaver) shouldBe 1
                    probe.plansOwnedBy(successor) shouldBe 0
                }
            }
        }

        given("모든 쓰기가 끝난 뒤 마지막 단계(채팅 방 브로드캐스트)가 실패하는 회원 탈퇴 (AT-006 롤백)") {
            `when`("회원 탈퇴하면") {
                then("요청은 실패하고 계정, 대기 신청, 파티 계획서, 삭제될 파티, 멤버십이 모두 그대로다") {
                    val m = Mix(seeder.user())
                    failBroadcastFor += m.leaver.uuid

                    withdraw(m.leaver).statusCode.is2xxSuccessful shouldBe false

                    statusOf(m.leaver) shouldBe UserStatus.NORMAL
                    probe.applications(m.applied, m.leaver) shouldBe listOf("PENDING")
                    probe.plansOwnedBy(m.successor) shouldBe 0
                    probe.companionPlanUuid(m.delegated) shouldBe m.companionPlanUuid
                    exists(m.solo) shouldBe true
                    roleAndStatus(m.delegated, m.leaver) shouldBe ("HOST" to "JOINED")
                    roleAndStatus(m.joinedAsMember, m.leaver) shouldBe ("MEMBER" to "JOINED")
                    probe.joined(m.delegated) shouldBe 2
                    probe.outbox("party_deleted", m.solo.legacyPartyUuid).shouldBeEmpty()
                }
            }
        }

        given("회원 탈퇴 후 유예 기간에 복구된 회원 (AT-006 복구)") {
            `when`("계정이 NORMAL로 돌아오면") {
                then("파티 탈퇴, 위임, 신청 삭제, 파티 삭제는 되돌아오지 않는다") {
                    val m = Mix(seeder.user())
                    probe.ok(withdraw(m.leaver))

                    // restoreIfWithdrawn is private to the login flow; this is the same entity change.
                    tx.executeWithoutResult { users.findById(m.leaver.id).orElseThrow().restore() }

                    statusOf(m.leaver) shouldBe UserStatus.NORMAL
                    roleAndStatus(m.delegated, m.leaver) shouldBe ("MEMBER" to "LEFT")
                    roleAndStatus(m.delegated, m.successor) shouldBe ("HOST" to "JOINED")
                    probe.membership(m.applied, m.leaver) shouldBe null
                    exists(m.solo) shouldBe false
                }
            }
        }

        given("네 종류 파티를 하나씩 가진 회원과 둘씩 가진 회원 (AT-007)") {
            `when`("각자 회원 탈퇴하면") {
                then("쿼리 실행, 엔티티 지연 로딩, 컬렉션 로딩 수가 같다") {
                    // The after-commit outbox writer runs a fixed few queries per notification (shared by every
                    // notification path), so both sides send the same 4: 1 hand-over + 3 applicants of one
                    // deleted party vs 2 hand-overs + 1 applicant on each of two deleted parties.
                    // Statistics are context-wide and the outbox dispatcher polls every 2s, so a tick can
                    // land inside one measurement. Noise only adds; an N+1 differs on every attempt.
                    val measure = { withdrawalCounts(copies = 1, soloApplicants = 3) to withdrawalCounts(2, 1) }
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

    private companion object {
        const val MEASURE_ATTEMPTS = 3
        val ACCEPTED: Instant = Instant.parse("2027-01-01T00:00:00Z")
    }
}
