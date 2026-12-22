package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitProbe
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder.Companion.PARTY_FINISH
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder.Companion.PARTY_START
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder.Companion.kst
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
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
 * A host leaving an in-progress party hands HOST to the member accepted first, and the party's own
 * plan stays as it is; a solo host's party is deleted with its pending applicants told; a completed
 * party is leave-only.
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
class CompanionExitIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var context: ConfigurableApplicationContext
    @Autowired private lateinit var inbox: ApplicationInboxRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val seeder by lazy { CompanionExitSeeder(context) }
    private val probe by lazy { CompanionExitProbe(rest, jwt, jdbc, context) }
    private val tx by lazy { TransactionTemplate(transactionManager) }

    /** host + two members (the later-created one accepted first) + one pending applicant, chat room for all members. */
    private inner class Delegation(planOwner: ((Delegation) -> User)? = null) {
        val host = seeder.user()
        val acceptedLater = seeder.user()
        val successor = seeder.user()
        val applicant = seeder.user()
        val party = seeder.party(joinedCount = 3)
        val plan: Plan?
        val companionPlanUuid: String?
        val post: Post
        val roomId: Long

        init {
            seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED, ACCEPTED)
            seeder.member(party, acceptedLater, CompanionRole.MEMBER, MemberStatus.JOINED, ACCEPTED.plusSeconds(1))
            seeder.member(party, successor, CompanionRole.MEMBER, MemberStatus.JOINED, ACCEPTED.plusMillis(1))
            seeder.application(party, applicant)
            roomId = seeder.room(party, listOf(host, acceptedLater, successor)).id
            plan = planOwner?.let { owner -> seeder.plan(owner(this), PLAN_START, PLAN_FINISH, MARKERS) }
            companionPlanUuid = plan?.let { seeder.linkPlan(party, it).uuid.toString() }
            post = seeder.post(party, host, isPlanPublic = plan?.let { true })
        }
    }

    private val json = ObjectMapper()

    /** Day numbers of the markers of a plan read over HTTP. */
    private fun planDays(response: ResponseEntity<String>): List<Int> {
        probe.ok(response)
        return json.readTree(response.body).get("markers").map { it.get("dayNum").asInt() }
    }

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
                        inbox.findAllPendingForHost(d.successor.uuid).map { it.post.id to it.applicant.id }
                    }
                    received shouldBe listOf(d.party.id to d.applicant.id)
                    tx.execute { inbox.countUnreadPendingForHost(d.successor.uuid) } shouldBe 1L
                    probe.outbox(HOST_DELEGATED, d.party.legacyPartyUuid).map { it.userId } shouldContainExactly
                        listOf(d.successor.id)
                }
            }
        }

        given("계획서가 연결된 진행 중 파티의 파티장이 탈퇴하면") {
            `when`("파티장이 위임되면 (SC5)") {
                then("파티 계획서와 그 공지는 그대로 남고 사본을 새로 만들지 않으며 새 파티장이 바로 고칠 수 있다") {
                    val d = Delegation(planOwner = { it.host })
                    val companionPlanUuid = d.companionPlanUuid ?: error("party plan expected")
                    val noticePath = "/parties/${d.party.legacyPartyUuid}/plan/notice"
                    probe.ok(probe.call(HttpMethod.PUT, noticePath, d.host, mapOf("content" to "위임 전 공지")))
                    val before = probe.companionPlanCount()
                    val daysBefore =
                        planDays(probe.call(HttpMethod.GET, "/parties/${d.party.legacyPartyUuid}/plan", d.successor))

                    probe.ok(probe.leave(d.party, d.host))

                    probe.companionPlanUuid(d.party) shouldBe companionPlanUuid
                    probe.companionPlanCount() shouldBe before
                    probe.plansOwnedBy(d.host) shouldBe 1
                    probe.plansOwnedBy(d.successor) shouldBe 0
                    probe.postPlanPublic(d.post.id) shouldBe true
                    planDays(
                        probe.call(HttpMethod.GET, "/parties/${d.party.legacyPartyUuid}/plan", d.acceptedLater),
                    ) shouldBe
                        daysBefore
                    val edit = mapOf("title" to "새 제목", "location" to "제주", "centerLat" to 33.4, "centerLng" to 126.5)
                    probe.call(
                        HttpMethod.PUT, "/parties/${d.party.legacyPartyUuid}/plan", d.host, edit,
                    ).statusCode shouldBe
                        HttpStatus.FORBIDDEN
                    probe.ok(probe.call(HttpMethod.PUT, "/parties/${d.party.legacyPartyUuid}/plan", d.successor, edit))
                    val notice = probe.call(HttpMethod.GET, noticePath, d.successor)
                    probe.ok(notice)
                    json.readTree(notice.body).get("content").asText() shouldBe "위임 전 공지"
                    probe.ok(probe.call(HttpMethod.PUT, noticePath, d.successor, mapOf("content" to "새 파티장 공지")))
                }
                then("계획서가 없는 파티: 위임 뒤에도 계획서가 없다") {
                    val d = Delegation()

                    probe.ok(probe.leave(d.party, d.host))

                    probe.companionPlanUuid(d.party) shouldBe null
                    probe.plansOwnedBy(d.successor) shouldBe 0
                }
            }
        }

        given("파티장이 탈퇴해 위임이 일어난 모집글 (AT-003)") {
            `when`("전 파티장과 새 파티장이 모집글을 고치면") {
                then("전 파티장은 403, 새 파티장은 수정과 모집 상태 변경이 2xx이고 삭제는 남은 멤버가 나간 뒤 2xx") {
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
                    probe.call(HttpMethod.DELETE, path, d.successor).statusCode shouldBe HttpStatus.CONFLICT
                    probe.ok(probe.leave(d.party, d.acceptedLater))
                    probe.ok(probe.call(HttpMethod.DELETE, path, d.successor))
                }
            }
        }

        given("진행 중 파티에 파티장 혼자 남고 대기 신청이 2건이면") {
            `when`("파티장이 탈퇴하면 (AT-004)") {
                then("파티와 그 하위 행, 파티 계획서가 모두 지워지고 원본 계획서는 남으며 신청자마다 삭제 알림, 파티장에게 접속 해제 1건") {
                    val host = seeder.user()
                    val applicants = listOf(seeder.user(), seeder.user())
                    val party = seeder.party(joinedCount = 1)
                    seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
                    applicants.forEach { seeder.application(party, it) }
                    // A rejected application is also a row on the party: a missing delete fails on the FK.
                    seeder.application(party, seeder.user(), ApplicationStatus.REJECTED)
                    val room = seeder.room(party, listOf(host), messageFrom = host)
                    val plan = seeder.plan(host, PLAN_START, PLAN_FINISH, MARKERS)
                    val companionPlan = seeder.linkPlan(party, plan)
                    val post = seeder.post(party, host)

                    probe.ok(probe.leave(party, host))

                    probe.count("SELECT COUNT(*) FROM post WHERE id = ?", party.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM companion_member WHERE post_id = ?", party.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM companion_application WHERE post_id = ?", party.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM chat_room WHERE room_id = ?", room.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", room.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM chat_participant WHERE room_id = ?", room.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM post WHERE id = ?", post.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM comp_preference WHERE post_id = ?", post.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM post_view_counts WHERE post_id = ?", post.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM post_view_logs WHERE post_id = ?", post.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM companion_plan WHERE id = ?", companionPlan.id) shouldBe 0
                    val markerSql = "SELECT COUNT(*) FROM companion_plan_marker WHERE companion_plan_id = ?"
                    probe.count(markerSql, companionPlan.id) shouldBe 0
                    probe.count("SELECT COUNT(*) FROM plan WHERE id = ?", plan.id) shouldBe 1

                    val rows = probe.outbox(PARTY_DELETED, party.legacyPartyUuid)
                    rows.map { it.userId } shouldContainExactlyInAnyOrder applicants.map { it.id }
                    rows.map { it.title }.toSet() shouldBe setOf("[동행 삭제]")
                    rows.map { it.body }.toSet() shouldBe setOf("'${post.title}' 동행이 삭제되어 신청이 취소되었어요.")
                    probe.revokedFor(host).map { it.roomUuid to it.reason } shouldBe
                        listOf(room.uuid to ChatAccessRevocationReason.MEMBER_LEFT)
                }
            }
        }

        given("종료된 파티의 파티원과 파티장 (AT-005)") {
            `when`("파티원이, 이어서 혼자 남은 파티장이 탈퇴하면") {
                then("둘 다 LEFT, 역할 그대로, joined가 하나씩 줄고 파티 계획서가 남는다") {
                    val host = seeder.user()
                    val member = seeder.user()
                    val party = seeder.party(joinedCount = 2, CompanionExitSeeder.PartyArgs(completed = true))
                    seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
                    seeder.member(party, member, CompanionRole.MEMBER, MemberStatus.JOINED)
                    val roomId = seeder.room(party, listOf(host, member)).id
                    val plan = seeder.plan(host, PLAN_START, PLAN_FINISH, MARKERS)
                    val companionPlanUuid = seeder.linkPlan(party, plan).uuid.toString()

                    probe.ok(probe.leave(party, member))
                    probe.membership(party, member)?.let { it.role to it.status } shouldBe ("MEMBER" to "LEFT")
                    probe.joined(party) shouldBe 1
                    probe.isParticipant(member, roomId) shouldBe false

                    probe.ok(probe.leave(party, host))
                    probe.membership(party, host)?.let { it.role to it.status } shouldBe ("HOST" to "LEFT")
                    probe.joined(party) shouldBe 0
                    probe.isParticipant(host, roomId) shouldBe false
                    probe.companionPlanUuid(party) shouldBe companionPlanUuid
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
                    probe.outbox(HOST_DELEGATED, d.party.legacyPartyUuid) shouldBe emptyList()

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
