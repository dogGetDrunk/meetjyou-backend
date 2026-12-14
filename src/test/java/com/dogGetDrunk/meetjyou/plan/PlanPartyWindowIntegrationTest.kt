package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.party.PartyProgressStatus
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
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
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * AT-006: the G7 example end to end over HTTP — plan reads are owner-only, the post and party paths
 * cut the plan to each party's itinerary (day 1 = the party's first day), list SQL does not grow with
 * posts, and a snapshot stored in the pre-change shape is cut through the app's ObjectMapper. Non-owners
 * never get the plan memo (the stored snapshot row keeps it); the owner and the admin plan list do.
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
class PlanPartyWindowIntegrationTest : BehaviorSpec() {
    private companion object {
        const val MEMO = "private memo"
    }

    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PartyRepository
    @Autowired private lateinit var userParties: UserPartyRepository
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory

    // A future year: posts must start after now.
    private fun kst(date: String, hour: Int = 0): Instant =
        LocalDate.parse("2027-$date").atTime(hour, 0).atZone(PlanPartyWindow.ZONE).toInstant()

    private fun user(role: Role = Role.USER): User {
        val tag = UUID.randomUUID().toString().take(10)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, role))
    }

    private fun call(method: HttpMethod, path: String, user: User, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun ok(response: ResponseEntity<String>): JsonNode {
        response.statusCode.is2xxSuccessful shouldBe true
        return mapper.readTree(response.body)
    }

    // Plan 11/1 ~ 11/30 with markers on 11/1, 11/3, 11/4, 11/15, 11/16 and 11/20 (dayNum = day of month).
    private fun createPlan(owner: User): String {
        val markers = listOf(1, 3, 4, 15, 16, 20).map { day ->
            mapOf(
                "lat" to 33.0, "lng" to 126.0, "date" to kst("11-%02d".format(day), 10), "dayNum" to day,
                "idx" to 0, "place" to "day-$day", "memo" to null,
            )
        }
        val body = mapOf(
            "title" to "11월", "itinStart" to kst("11-01"), "itinFinish" to kst("11-30"), "location" to "제주",
            "centerLat" to 33.0, "centerLng" to 126.0, "memo" to MEMO, "markers" to markers,
        )
        return ok(call(HttpMethod.POST, "/plans", owner, body)).get("uuid").asText()
    }

    private fun createPost(author: User, planUuid: String, start: Instant, finish: Instant): JsonNode {
        // Party first (it picks the plan and holds the itinerary), then its post makes the plan public.
        val partyBody = mapOf(
            "name" to "동행", "itinStart" to start, "itinFinish" to finish, "location" to "제주", "capacity" to 4,
            "planUuid" to planUuid,
        )
        val party = ok(call(HttpMethod.POST, "/parties", author, partyBody))
        val body = mapOf(
            "partyUuid" to party.get("uuid").asText(), "title" to "동행", "content" to "내용", "isInstant" to false,
            "companionSpec" to null, "isPlanPublic" to true,
        )
        val created = ok(call(HttpMethod.POST, "/posts", author, body))
        // The create response has no partyUuid; the detail read (by the author: whole plan) does.
        return ok(call(HttpMethod.GET, "/posts/${created.get("uuid").asText()}", author))
    }

    private fun join(member: User, partyUuid: String) {
        val party = parties.findByUuid(UUID.fromString(partyUuid)) ?: error("party $partyUuid missing")
        userParties.save(UserParty(party, member, PartyRole.MEMBER))
    }

    private fun places(plan: JsonNode): List<String> = plan.get("markers").map { it.get("place").asText() }
    private fun dayNums(plan: JsonNode): List<Int> = plan.get("markers").map { it.get("dayNum").asInt() }
    private fun memo(plan: JsonNode): String? = plan.get("memo")?.takeUnless { it.isNull }?.asText()
    private fun instant(node: JsonNode, field: String): Instant = Instant.parse(node.get(field).asText())

    // Post lists carry the cut plan without markers (human decision 2026-12-14): the plan screen
    // reads markers through the party.
    private fun listedPlanIsCut(plan: JsonNode) {
        instant(plan, "itinStart") shouldBe kst("11-15")
        instant(plan, "itinFinish") shouldBe kst("11-17")
        plan.get("markers").size() shouldBe 0
    }

    // Statistics are global: NotificationDispatcher's 2 s outbox poll (scheduler thread) is counted
    // when it lands in the window. Noise only adds and a per-row query repeats every run, so the
    // smaller of two runs is the request's own count. The block must be safe to run twice.
    private fun statementCount(block: () -> Unit): Long = minOf(countStatements(block), countStatements(block))

    private fun countStatements(block: () -> Unit): Long {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val before = statistics.prepareStatementCount
        block()
        return statistics.prepareStatementCount - before
    }

    init {
        extensions(SpringExtension())

        given("계획서 11/1~11/30을 파티 a(10/25~11/3)와 파티 b(11/15~11/17) 모집글에 공개로 붙이면") {
            then("소유자가 아닌 사람은 파티마다 그 파티 일정 기간(파티 첫날 = 1일차)만, 계획서 UUID로는 아무것도 못 읽는다") {
                val owner = user()
                val other = user()
                val planUuid = createPlan(owner)
                val postA = createPost(owner, planUuid, kst("10-25"), kst("11-03"))
                val postB = createPost(owner, planUuid, kst("11-15"), kst("11-17"))
                join(other, postB.get("partyUuid").asText())

                // Party a starts a week before the plan: day 1 is 10/25, so 11/1 is day 8 on both paths.
                val viaPostA = ok(call(HttpMethod.GET, "/posts/${postA.get("uuid").asText()}", other)).get("plan")
                val viaPartyA = ok(call(HttpMethod.GET, "/parties/${postA.get("partyUuid").asText()}/plan", other))
                listOf(viaPostA, viaPartyA).forEach {
                    instant(it, "itinStart") shouldBe kst("10-25")
                    instant(it, "itinFinish") shouldBe kst("11-03")
                    places(it) shouldContainExactly listOf("day-1", "day-3")
                    dayNums(it) shouldContainExactly listOf(8, 10)
                    memo(it).shouldBeNull()
                }

                val viaPartyB = ok(call(HttpMethod.GET, "/parties/${postB.get("partyUuid").asText()}/plan", other))
                instant(viaPartyB, "itinStart") shouldBe kst("11-15")
                instant(viaPartyB, "itinFinish") shouldBe kst("11-17")
                places(viaPartyB) shouldContainExactly listOf("day-15", "day-16")
                dayNums(viaPartyB) shouldContainExactly listOf(1, 2)
                memo(viaPartyB).shouldBeNull()

                call(HttpMethod.GET, "/plans/$planUuid", other).statusCode shouldBe HttpStatus.FORBIDDEN
                call(HttpMethod.GET, "/plans/$planUuid/markers", other).statusCode shouldBe HttpStatus.FORBIDDEN

                val own = ok(call(HttpMethod.GET, "/plans/$planUuid", owner))
                places(own).size shouldBe 6
                memo(own) shouldBe MEMO

                // Human decision: the service admin's plan list keeps the memo.
                val adminList = ok(call(HttpMethod.GET, "/plans/user/${owner.uuid}", user(Role.ADMIN))).get("content")
                memo(adminList.single { it.get("uuid").asText() == planUuid }) shouldBe MEMO
            }
        }

        // Both list queries that embed plans (findAllWithAuthorByIdIn, findAllByHost) must keep
        // fetch-joining party: the cut reads post.party for every row.
        given("계획 공개 모집글 목록") {
            then("다른 사용자가 2건이든 6건이든 조회해도 SQL 문 수가 같다") {
                val few = user()
                val many = user()
                val reader = user()
                val fewPlan = createPlan(few)
                val manyPlan = createPlan(many)
                repeat(2) { createPost(few, fewPlan, kst("11-15"), kst("11-17")) }
                repeat(6) { createPost(many, manyPlan, kst("11-15"), kst("11-17")) }
                // Warm-up: loads the region catalog and the reader's auth cache entry once.
                call(HttpMethod.GET, "/posts/author/${few.uuid}?size=20", reader)

                val fewCount = statementCount { call(HttpMethod.GET, "/posts/author/${few.uuid}?size=20", reader) }
                val manyCount = statementCount {
                    val content = ok(call(HttpMethod.GET, "/posts/author/${many.uuid}?size=20", reader)).get("content")
                    content.size() shouldBe 6
                    content.forEach { listedPlanIsCut(it.get("plan")) }
                }
                manyCount shouldBe fewCount

                // GET /posts is newest first: the 6 posts just created fill both pages.
                val allCount = { size: Int ->
                    statementCount {
                        val content = ok(call(HttpMethod.GET, "/posts?size=$size", reader)).get("content")
                        content.size() shouldBe size
                        content.forEach { listedPlanIsCut(it.get("plan")) }
                    }
                }
                allCount(6) shouldBe allCount(2)
            }
        }

        given("이 변경 전 형태로 저장된 완료 스냅샷") {
            then("파티원은 앱 ObjectMapper로 읽혀 파티 기간으로 잘린 스냅샷을 받는다") {
                val owner = user()
                val member = user()
                val post = createPost(owner, createPlan(owner), kst("11-15"), kst("11-17"))
                val partyUuid = post.get("partyUuid").asText()
                join(member, partyUuid)
                val party = parties.findByUuid(UUID.fromString(partyUuid)) ?: error("party $partyUuid missing")
                party.progressStatus = PartyProgressStatus.COMPLETED
                // No region / place / tourContentId: the shape stored before travel destinations existed.
                party.planSnapshot = """
                    {"uuid":"${UUID.randomUUID()}","title":"11월","itinStart":"${kst("11-01")}",
                     "itinFinish":"${kst("11-30")}","destination":"제주","centerLat":33.0,"centerLng":126.0,
                     "memo":"$MEMO","favorite":false,"userUuid":"${owner.uuid}","markers":[
                       {"uuid":"${UUID.randomUUID()}","lat":33.0,"lng":126.0,"date":"${kst("11-16", 9)}",
                        "dayNum":16,"idx":0,"place":"snap-16","memo":null,"planUuid":"${UUID.randomUUID()}"},
                       {"uuid":"${UUID.randomUUID()}","lat":33.0,"lng":126.0,"date":"${kst("11-25", 9)}",
                        "dayNum":25,"idx":0,"place":"snap-25","memo":null,"planUuid":"${UUID.randomUUID()}"}]}
                """.trimIndent()
                parties.save(party)

                val plan = ok(call(HttpMethod.GET, "/parties/$partyUuid/plan", member))

                places(plan) shouldContainExactly listOf("snap-16")
                dayNums(plan) shouldContainExactly listOf(2)
                // Markers stored before they referenced places read back without one.
                plan.get("markers").single().get("placeDetail").isNull shouldBe true
                plan.get("markers").single().get("tourContentId").isNull shouldBe true
                instant(plan, "itinStart") shouldBe kst("11-15")
                memo(plan).shouldBeNull()
                val stored = parties.findByUuid(UUID.fromString(partyUuid))?.planSnapshot ?: error("snapshot missing")
                stored shouldBe party.planSnapshot
                memo(mapper.readTree(stored)) shouldBe MEMO
            }
        }
    }
}
