package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.partyapplication.ApplicationStatus
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.party.support.PartyExitProbe
import com.dogGetDrunk.meetjyou.party.support.PartyExitSeeder
import com.dogGetDrunk.meetjyou.party.support.PartyExitSeeder.Companion.PARTY_FINISH
import com.dogGetDrunk.meetjyou.party.support.PartyExitSeeder.Companion.PARTY_NAME
import com.dogGetDrunk.meetjyou.party.support.PartyExitSeeder.Companion.PARTY_START
import com.dogGetDrunk.meetjyou.party.support.PartyExitSeeder.Companion.PLAN_MEMO
import com.dogGetDrunk.meetjyou.party.support.PartyExitSeeder.Companion.kst
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

/**
 * AT-001..005, AT-008: the leave API end to end (HTTP, H2, outbox and rows read back over JDBC).
 * A host leaving an in-progress party hands HOST to the member accepted first and swaps the party
 * plan for a memo-free copy of the party's days; a solo host's party is deleted with its pending
 * applicants told; a completed party is leave-only.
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
class PartyExitIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var context: ConfigurableApplicationContext
    @Autowired private lateinit var inbox: ApplicationInboxRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val seeder by lazy { PartyExitSeeder(context) }
    private val probe by lazy { PartyExitProbe(rest, jwt, jdbc, context) }
    private val tx by lazy { TransactionTemplate(transactionManager) }

    /** host + two members (the later-created one accepted first) + one pending applicant, chat room for all members. */
    private inner class Delegation(
        planOwner: ((Delegation) -> User)? = null,
        planDays: Pair<Instant, Instant>? = null,
    ) {
        val host = seeder.user()
        val acceptedLater = seeder.user()
        val successor = seeder.user()
        val applicant = seeder.user()
        val party = seeder.party(joinedCount = 3)
        val plan: Plan?
        val post: Post
        val roomId: Long

        init {
            seeder.member(party, host, PartyRole.HOST, MemberStatus.JOINED, ACCEPTED)
            seeder.member(party, acceptedLater, PartyRole.MEMBER, MemberStatus.JOINED, ACCEPTED.plusSeconds(1))
            seeder.member(party, successor, PartyRole.MEMBER, MemberStatus.JOINED, ACCEPTED.plusMillis(1))
            seeder.application(party, applicant)
            roomId = seeder.room(party, listOf(host, acceptedLater, successor)).id
            plan = planOwner?.let { owner ->
                val (start, finish) = planDays ?: (PLAN_START to PLAN_FINISH)
                seeder.plan(owner(this), start, finish, MARKERS).also { seeder.linkPlan(party, it) }
            }
            post = seeder.post(party, host, isPlanPublic = plan?.let { true })
        }
    }

    private class CopyView(val ownerId: Long, val memo: String?, val markers: List<Pair<Int, String?>>)

    private fun copyOf(planId: Long): CopyView = CopyView(
        ownerId = jdbc.queryForObject("SELECT owner_id FROM plan WHERE id = ?", Long::class.java, planId) ?: 0,
        memo = jdbc.queryForList("SELECT memo FROM plan WHERE id = ?", String::class.java, planId).single(),
        markers = jdbc.query(
            "SELECT day_num, memo FROM marker WHERE plan_id = ? ORDER BY day_num, idx",
            { rs, _ -> rs.getInt("day_num") to rs.getString("memo") },
            planId,
        ),
    )

    private val json = ObjectMapper()

    /** Period and (date, dayNum) of every marker of a plan read over HTTP. */
    private class PlanView(val start: Instant, val finish: Instant, val days: List<Pair<Instant, Int>>)

    private fun planView(response: ResponseEntity<String>): PlanView {
        probe.ok(response)
        val node = json.readTree(response.body)
        return PlanView(
            Instant.parse(node.get("itinStart").asText()),
            Instant.parse(node.get("itinFinish").asText()),
            node.get("markers").map { Instant.parse(it.get("date").asText()) to it.get("dayNum").asInt() },
        )
    }

    private fun planUuid(planId: Long): String =
        jdbc.queryForObject("SELECT uuid FROM plan WHERE id = ?", String::class.java, planId) ?: error("plan $planId")

    init {
        extensions(SpringExtension())

        given("진행 중 파티의 파티장이 다른 파티원 둘과 대기 신청 1건을 두고 탈퇴하면") {
            `when`("탈퇴 API를 부르면 (AT-001)") {
                then("가장 먼저 수락된 파티원이 HOST가 되고 대기 신청은 새 파티장 기준 안 읽음으로 넘어간다") {
                    val d = Delegation()
                    probe.ok(probe.markReceivedApplicationsRead(d.host))
                    tx.execute { inbox.countUnreadPendingForHost(d.host.uuid) } shouldBe 0L

                    probe.ok(probe.leave(d.party, d.host))

                    probe.membership(d.party, d.host)?.let { it.role to it.status } shouldBe ("MEMBER" to "LEFT")
                    probe.membership(d.party, d.successor)?.let { it.role to it.status } shouldBe ("HOST" to "JOINED")
                    probe.membership(d.party, d.acceptedLater)?.role shouldBe "MEMBER"
                    probe.hostRows(d.party) shouldBe 1
                    probe.joined(d.party) shouldBe 2
                    probe.isParticipant(d.host, d.roomId) shouldBe false
                    probe.isParticipant(d.successor, d.roomId) shouldBe true
                    probe.membership(d.party, d.applicant) shouldBe null
                    probe.applications(d.party, d.applicant) shouldBe listOf("PENDING")
                    val received = tx.execute {
                        inbox.findAllPendingForHost(d.successor.uuid).map { it.party.id to it.applicant.id }
                    }
                    received shouldBe listOf(d.party.id to d.applicant.id)
                    tx.execute { inbox.countUnreadPendingForHost(d.successor.uuid) } shouldBe 1L
                    probe.outbox(HOST_DELEGATED, d.party.uuid).map { it.userId } shouldContainExactly
                        listOf(d.successor.id)
                }
            }
        }

        given("떠나는 파티장 소유 계획서가 파티 기간과 일부만 겹치면") {
            `when`("파티장이 탈퇴하면 (AT-002)") {
                then("파티 기간의 날만 담고 메모 없는 새 파티장 소유 사본으로 파티와 모집글 연결이 바뀐다") {
                    val d = Delegation(planOwner = { it.host })
                    val original = d.plan ?: error("plan expected")

                    probe.ok(probe.leave(d.party, d.host))

                    val copyId = probe.partyPlanId(d.party) ?: error("copy expected")
                    copyId shouldNotBe original.id
                    probe.postPlanId(d.post.id) shouldBe copyId
                    probe.postPlanPublic(d.post.id) shouldBe true
                    val copy = copyOf(copyId)
                    copy.ownerId shouldBe d.successor.id
                    copy.memo shouldBe null
                    copy.markers shouldContainExactly listOf(1 to null, 2 to null)
                    val source = copyOf(original.id)
                    source.ownerId shouldBe d.host.id
                    source.memo shouldBe PLAN_MEMO
                    source.markers.size shouldBe MARKERS.size
                    source.markers.map { it.second } shouldContain MARKER_MEMO
                }
                then("사본 기간은 파티 일정이고, 새 파티장의 사본 조회와 파티원의 파티 계획서 조회가 같은 일차를 보인다") {
                    val d = Delegation(planOwner = { it.host })

                    probe.ok(probe.leave(d.party, d.host))

                    val copyId = probe.partyPlanId(d.party) ?: error("copy expected")
                    val ownerView = planView(probe.call(HttpMethod.GET, "/plans/${planUuid(copyId)}", d.successor))
                    val memberView =
                        planView(probe.call(HttpMethod.GET, "/parties/${d.party.uuid}/plan", d.acceptedLater))
                    ownerView.start shouldBe PARTY_START
                    ownerView.finish shouldBe PARTY_FINISH
                    ownerView.days.map { it.second } shouldContainExactly listOf(1, 2)
                    memberView.days shouldContainExactly ownerView.days
                }
            }
        }

        given("떠나는 파티장 소유 계획서가 파티 기간과 겹치지 않으면") {
            `when`("파티장이 탈퇴하면 (AT-002)") {
                then("파티원이 보던 그대로 파티 일정 기간의 장소 없는 새 파티장 사본이 파티와 모집글에 연결된다") {
                    // The fixture's markers fall on the party's days but outside the plan's own period: the
                    // plan and the party share no day, so none is shown or copied.
                    val d = Delegation(planOwner = { it.host }, planDays = kst(12, 1) to kst(12, 3))
                    val original = d.plan ?: error("plan expected")

                    probe.ok(probe.leave(d.party, d.host))

                    val copyId = probe.partyPlanId(d.party) ?: error("copy expected")
                    copyId shouldNotBe original.id
                    probe.postPlanId(d.post.id) shouldBe copyId
                    probe.postPlanPublic(d.post.id) shouldBe true
                    probe.plansOwnedBy(d.host) shouldBe 1
                    probe.plansOwnedBy(d.successor) shouldBe 1
                    val copy = planView(probe.call(HttpMethod.GET, "/plans/${planUuid(copyId)}", d.successor))
                    copy.start shouldBe PARTY_START
                    copy.finish shouldBe PARTY_FINISH
                    copy.days.shouldBeEmpty()
                }
            }
        }

        given("파티에 계획서가 없거나 계획서 주인이 떠나는 파티장이 아니면") {
            `when`("파티장이 탈퇴하면 (AT-002)") {
                then("계획서 없음: 사본도 연결도 없다") {
                    val d = Delegation()

                    probe.ok(probe.leave(d.party, d.host))

                    probe.partyPlanId(d.party) shouldBe null
                    probe.plansOwnedBy(d.successor) shouldBe 0
                }
                then("다른 파티원 소유: 파티와 모집글 연결, 계획서 행 수가 그대로다") {
                    val d = Delegation(planOwner = { it.acceptedLater })
                    val planId = d.plan?.id ?: error("plan expected")

                    probe.ok(probe.leave(d.party, d.host))

                    probe.partyPlanId(d.party) shouldBe planId
                    probe.postPlanId(d.post.id) shouldBe planId
                    probe.plansOwnedBy(d.acceptedLater) shouldBe 1
                    probe.plansOwnedBy(d.successor) shouldBe 0
                }
            }
        }

        given("파티장이 탈퇴해 위임이 일어난 모집글 (AT-003)") {
            `when`("전 파티장과 새 파티장이 모집글을 고치면") {
                then("전 파티장은 403, 새 파티장은 수정, 모집 상태 변경, 삭제가 모두 2xx") {
                    val d = Delegation()
                    probe.ok(probe.leave(d.party, d.host))
                    val path = "/posts/${d.post.uuid}"
                    val update = mapOf("title" to "새 제목", "content" to "새 내용", "isInstant" to false)
                    val status = mapOf("status" to "RECRUITMENT_COMPLETED")

                    probe.call(HttpMethod.PUT, path, d.host, update).statusCode shouldBe HttpStatus.FORBIDDEN
                    probe.call(HttpMethod.PATCH, "$path/status", d.host, status).statusCode shouldBe
                        HttpStatus.FORBIDDEN
                    probe.call(HttpMethod.DELETE, path, d.host).statusCode shouldBe HttpStatus.FORBIDDEN

                    probe.ok(probe.call(HttpMethod.PUT, path, d.successor, update))
                    probe.ok(probe.call(HttpMethod.PATCH, "$path/status", d.successor, status))
                    probe.ok(probe.call(HttpMethod.DELETE, path, d.successor))
                }
            }
        }

        given("진행 중 파티에 파티장 혼자 남고 대기 신청이 2건이면") {
            `when`("파티장이 탈퇴하면 (AT-004)") {
                then("파티와 그 하위 행이 모두 지워지고 계획서는 남으며 신청자마다 삭제 알림, 파티장에게 접속 해제 1건") {
                    val host = seeder.user()
                    val applicants = listOf(seeder.user(), seeder.user())
                    val party = seeder.party(joinedCount = 1)
                    seeder.member(party, host, PartyRole.HOST, MemberStatus.JOINED)
                    applicants.forEach { seeder.application(party, it) }
                    // A rejected application is also a row on the party: a missing delete fails on the FK.
                    seeder.application(party, seeder.user(), ApplicationStatus.REJECTED)
                    val room = seeder.room(party, listOf(host), messageFrom = host)
                    val plan = seeder.plan(host, PLAN_START, PLAN_FINISH, MARKERS).also { seeder.linkPlan(party, it) }
                    val post = seeder.post(party, host)

                    probe.ok(probe.leave(party, host))

                    probe.count("SELECT COUNT(*) FROM party WHERE id = ?", party.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM user_party WHERE party_id = ?", party.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM party_application WHERE party_id = ?", party.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM chat_room WHERE room_id = ?", room.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", room.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM chat_participant WHERE room_id = ?", room.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM post WHERE id = ?", post.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM comp_preference WHERE post_id = ?", post.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM post_view_counts WHERE post_id = ?", post.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM post_view_logs WHERE post_id = ?", post.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM plan WHERE id = ?", plan.id) shouldBe 1

                    val rows = probe.outbox(PARTY_DELETED, party.uuid)
                    rows.map { it.userId } shouldContainExactlyInAnyOrder applicants.map { it.id }
                    rows.map { it.title }.toSet() shouldBe setOf("[파티 삭제]")
                    rows.map { it.body }.toSet() shouldBe setOf("'$PARTY_NAME' 파티가 삭제되어 신청이 취소되었어요.")
                    probe.revokedFor(host).map { it.roomUuid to it.reason } shouldBe
                        listOf(room.uuid to ChatAccessRevocationReason.MEMBER_LEFT)
                }
            }
        }

        given("종료된 파티의 파티원과 파티장 (AT-005)") {
            `when`("파티원이, 이어서 혼자 남은 파티장이 탈퇴하면") {
                then("둘 다 LEFT, 역할 그대로, joined가 하나씩 줄고 파티와 계획서 연결, 완료 스냅샷이 남는다") {
                    val host = seeder.user()
                    val member = seeder.user()
                    val party = seeder.party(joinedCount = 2, PartyExitSeeder.PartyArgs(completed = true))
                    seeder.member(party, host, PartyRole.HOST, MemberStatus.JOINED)
                    seeder.member(party, member, PartyRole.MEMBER, MemberStatus.JOINED)
                    val roomId = seeder.room(party, listOf(host, member)).id
                    val plan = seeder.plan(host, PLAN_START, PLAN_FINISH, MARKERS).also { seeder.linkPlan(party, it) }

                    probe.ok(probe.leave(party, member))
                    probe.membership(party, member)?.let { it.role to it.status } shouldBe ("MEMBER" to "LEFT")
                    probe.joined(party) shouldBe 1
                    probe.isParticipant(member, roomId) shouldBe false

                    probe.ok(probe.leave(party, host))
                    probe.membership(party, host)?.let { it.role to it.status } shouldBe ("HOST" to "LEFT")
                    probe.joined(party) shouldBe 0
                    probe.isParticipant(host, roomId) shouldBe false
                    probe.partyPlanId(party) shouldBe plan.id
                    probe.planSnapshot(party) shouldBe PartyExitSeeder.PLAN_SNAPSHOT
                    probe.plansOwnedBy(host) shouldBe 1
                }
            }
        }

        given("진행 중 파티의 일반 파티원, 이미 나간 사람, 파티원 아닌 사람, 대기 신청자 (AT-001, AT-008)") {
            `when`("각자 탈퇴 API를 부르면") {
                then("파티원은 LEFT와 joined -1, 재시도는 2xx에 joined 그대로, 남은 403, 대기 신청자 409") {
                    val d = Delegation()
                    val stranger = seeder.user()

                    probe.ok(probe.leave(d.party, d.acceptedLater))
                    probe.membership(d.party, d.acceptedLater)?.let { it.role to it.status } shouldBe
                        ("MEMBER" to "LEFT")
                    probe.joined(d.party) shouldBe 2
                    probe.isParticipant(d.acceptedLater, d.roomId) shouldBe false
                    probe.outbox(HOST_DELEGATED, d.party.uuid) shouldBe emptyList()

                    probe.ok(probe.leave(d.party, d.acceptedLater))
                    probe.joined(d.party) shouldBe 2

                    probe.leave(d.party, stranger).statusCode shouldBe HttpStatus.FORBIDDEN
                    probe.leave(d.party, d.applicant).statusCode shouldBe HttpStatus.CONFLICT
                    probe.applications(d.party, d.applicant) shouldBe listOf("PENDING")
                }
            }
        }
    }

    private companion object {
        const val HOST_DELEGATED = "host_delegated"
        const val PARTY_DELETED = "party_deleted"
        const val MARKER_MEMO = "장소 메모"
        val ACCEPTED: Instant = Instant.parse("2027-01-01T00:00:00Z")
        val PLAN_START: Instant = kst(10, 30)
        val PLAN_FINISH: Instant = kst(11, 5)

        /** Two markers fall on the party's days (11-01 with a memo, 11-02); 10-31 and 11-04 fall outside. */
        val MARKERS: List<Pair<Instant, String?>> =
            listOf(kst(10, 31) to null, kst(11, 1) to MARKER_MEMO, kst(11, 2) to null, kst(11, 4) to null)

        init {
            check(PARTY_START < kst(11, 1).plusSeconds(1) && PARTY_FINISH < kst(11, 4))
        }
    }
}
