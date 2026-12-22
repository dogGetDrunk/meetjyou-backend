package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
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
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * A party's plan is the party's own copy of the host's personal plan, taken when it is linked: only the
 * markers on the party's days, no memo, no owner. After that the two never affect each other, the copy is
 * reachable only through the party, and only the current host edits it. Switching or clearing the link
 * deletes the old copy. A shorter itinerary hides markers without deleting them; a marker replace stores
 * exactly the request, so the hidden ones are gone after it.
 */
// Same context settings as CompletedPartyWriteIntegrationTest on purpose: one cached context.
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
class PartyOwnedPlanIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var companionPlans: CompanionPlanRepository
    @Autowired private lateinit var jdbc: JdbcTemplate

    // A party (11/15 ~ 11/17) made from the host's November plan, with one JOINED member.
    private class Linked(
        val host: User,
        val member: User,
        val source: String,
        val party: String,
        val companionPlan: String,
    )

    // A future year: parties must start after now.
    private fun kst(date: String, hour: Int = 0): Instant =
        LocalDate.parse("2027-$date").atTime(hour, 0).atZone(PlanPartyWindow.ZONE).toInstant()

    private fun user(role: Role = Role.USER): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, role))
    }

    private fun call(method: HttpMethod, path: String, user: User, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun ok(response: ResponseEntity<String>): JsonNode {
        withClue(response.body) { response.statusCode.is2xxSuccessful shouldBe true }
        return mapper.readTree(response.body.orEmpty().ifEmpty { "{}" })
    }

    private fun status(response: ResponseEntity<String>): HttpStatus = HttpStatus.valueOf(response.statusCode.value())

    private fun marker(name: String, day: Int, memo: String? = null): Map<String, Any?> = mapOf(
        "lat" to 33.0, "lng" to 126.0, "date" to kst("11-%02d".format(day), 10), "dayNum" to day, "idx" to 0,
        "place" to name, "memo" to memo,
    )

    private fun planBody(markers: List<Map<String, Any?>>) = mapOf(
        "title" to "11월", "itinStart" to kst("11-01"), "itinFinish" to kst("11-30"), "location" to "제주",
        "centerLat" to 33.0, "centerLng" to 126.0, "memo" to "내 메모", "markers" to markers,
    )

    // Markers on 11/2, 11/16 and 11/20: only 11/16 is a day of the party.
    private fun createSource(owner: User, prefix: String = "src"): String {
        val markers = listOf(marker("$prefix-2", 2, "장소 메모"), marker("$prefix-16", 16), marker("$prefix-20", 20))
        return ok(call(HttpMethod.POST, "/plans", owner, planBody(markers))).get("uuid").asText()
    }

    private fun partyInfo(start: String, finish: String, planUuid: String?) = mapOf(
        "capacity" to CAPACITY, "itinStart" to kst(start), "itinFinish" to kst(finish, LAST_HOUR), "location" to "제주",
        "planUuid" to planUuid,
    )

    private fun linked(): Linked {
        val host = user()
        val member = user()
        val source = createSource(host)
        val body = mapOf(
            "name" to "동행", "itinStart" to kst("11-15"), "itinFinish" to kst("11-17"), "location" to "제주",
            "capacity" to CAPACITY, "planUuid" to source,
        )
        val created = ok(call(HttpMethod.POST, "/parties", host, body))
        val party = created.get("uuid").asText()
        ok(call(HttpMethod.POST, "/parties/$party/join-requests", member, emptyMap<String, Any>()))
        ok(call(HttpMethod.POST, "/parties/$party/join-requests/${member.uuid}/approve", host))
        return Linked(host, member, source, party, created.get("planUuid").asText())
    }

    private fun companionPlan(f: Linked, viewer: User = f.member): JsonNode =
        ok(call(HttpMethod.GET, "/parties/${f.party}/plan", viewer))

    private fun places(plan: JsonNode): List<String> = plan.get("markers").map { it.get("place").asText() }

    private fun replacePartyMarkers(f: Linked, markers: List<Map<String, Any?>>) =
        ok(call(HttpMethod.PUT, "/parties/${f.party}/plan/markers", f.host, mapOf("markers" to markers)))

    private fun updatePartyInfo(f: Linked, start: String, finish: String, planUuid: String?) =
        ok(call(HttpMethod.PUT, "/parties/${f.party}", f.host, partyInfo(start, finish, planUuid)))

    private fun saveNotice(f: Linked, content: String) =
        ok(call(HttpMethod.PUT, "/parties/${f.party}/plan/notice", f.host, mapOf("content" to content)))

    private fun readNotice(f: Linked): ResponseEntity<String> =
        call(HttpMethod.GET, "/parties/${f.party}/plan/notice", f.member)

    private fun notice(f: Linked): String? =
        ok(readNotice(f)).get("content")?.takeUnless { it.isNull }?.asText()

    init {
        extensions(SpringExtension())

        given("엔티티로 만든 H2 스키마") {
            then("파티 계획서와 그 장소에 마이그레이션과 같은 장소 출처 하나 규칙(CHECK)이 있다") {
                val checks = jdbc.queryForList(
                    "SELECT CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE CONSTRAINT_TYPE = 'CHECK'",
                    String::class.java,
                ).map { it.lowercase() }
                checks shouldContainAll listOf(
                    "chk_companion_plan_single_place", "chk_companion_plan_marker_single_place",
                )
            }
            then("공지 칸은 파티 계획서에만 있고 파티에는 없다") {
                val noticeTables = jdbc.queryForList(
                    "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE COLUMN_NAME = 'NOTICE'",
                    String::class.java,
                ).map { it.lowercase() }
                noticeTables shouldContain "companion_plan"
                noticeTables shouldNotContain "post"
            }
        }

        given("본인 계획서로 파티를 만들면") {
            then("파티 일정의 장소만 담고 메모와 주인이 없는 새 사본이 연결된다") {
                val f = linked()

                f.companionPlan shouldNotBe f.source
                val detail = ok(call(HttpMethod.GET, "/parties/${f.party}", user(Role.ADMIN)))
                detail.get("planUuid").asText() shouldBe f.companionPlan
                val plan = companionPlan(f, f.host)
                plan.get("uuid").asText() shouldBe f.companionPlan
                places(plan) shouldContainExactly listOf("src-16")
                plan.get("memo").isNull shouldBe true
                plan.get("userUuid").isNull shouldBe true
                plan.get("markers").single().get("memo").isNull shouldBe true
            }
            then("사본은 /plans 경로 다섯 곳 모두에서 연결한 사람에게도 404다") {
                val f = linked()
                val routes = mapOf(
                    "GET /plans/{uuid}" to call(HttpMethod.GET, "/plans/${f.companionPlan}", f.host),
                    "PUT /plans/{uuid}" to call(
                        HttpMethod.PUT, "/plans/${f.companionPlan}", f.host,
                        planBody(emptyList()) + ("favorite" to false),
                    ),
                    "GET /plans/{uuid}/markers" to call(HttpMethod.GET, "/plans/${f.companionPlan}/markers", f.host),
                    "PUT /plans/{uuid}/markers" to call(
                        HttpMethod.PUT, "/plans/${f.companionPlan}/markers", f.host,
                        mapOf("markers" to emptyList<Any>()),
                    ),
                    "DELETE /plans/{uuid}" to call(HttpMethod.DELETE, "/plans/${f.companionPlan}", f.host),
                )
                routes.forEach { (route, response) ->
                    withClue(route) { status(response) shouldBe HttpStatus.NOT_FOUND }
                }
                companionPlans.findByUuid(UUID.fromString(f.companionPlan)) shouldNotBe null
            }
            then("내 계획서 목록에는 원본만 있고 사본은 없다") {
                val f = linked()
                val mine = ok(call(HttpMethod.GET, "/users/me/plans?size=50", f.host)).get("content")
                mine.map { it.get("uuid").asText() } shouldContainExactly listOf(f.source)
            }
            then("모집글 응답과 내 파티 목록의 planUuid도 사본 uuid다") {
                val f = linked()
                val postBody = mapOf(
                    "partyUuid" to f.party, "title" to "모집", "content" to "같이 가요", "isInstant" to false,
                    "isPlanPublic" to true,
                )
                ok(call(HttpMethod.POST, "/posts", f.host, postBody)).get("planUuid").asText() shouldBe f.companionPlan
                val myParties = ok(call(HttpMethod.GET, "/users/me/parties?size=50", f.member)).get("content")
                val mine = myParties.single { it.get("partyUuid").asText() == f.party }
                mine.get("planUuid").asText() shouldBe f.companionPlan
            }
            then("관리자 계획서별 파티 조회는 사본 uuid로 파티를 찾고 원본 uuid로는 찾지 않는다") {
                val f = linked()
                val admin = user(Role.ADMIN)
                val byCopy = ok(call(HttpMethod.GET, "/parties/plan/${f.companionPlan}", admin)).get("content")
                byCopy.map { it.get("uuid").asText() } shouldContainExactly listOf(f.party)
                byCopy.single().get("planUuid").asText() shouldBe f.companionPlan
                ok(call(HttpMethod.GET, "/parties/plan/${f.source}", admin)).get("content").size() shouldBe 0
            }
        }

        given("원본과 사본") {
            then("원본을 고치거나 지워도 파티 계획서는 그대로다") {
                val f = linked()
                val sourceMarkers = mapOf("markers" to listOf(marker("new-16", 16)))
                ok(call(HttpMethod.PUT, "/plans/${f.source}/markers", f.host, sourceMarkers))
                places(companionPlan(f)) shouldContainExactly listOf("src-16")

                ok(call(HttpMethod.DELETE, "/plans/${f.source}", f.host))
                places(companionPlan(f)) shouldContainExactly listOf("src-16")
            }
            then("파티 계획서를 고쳐도 원본은 그대로다") {
                val f = linked()
                replacePartyMarkers(f, listOf(marker("party-15", 15)))
                ok(call(HttpMethod.GET, "/plans/${f.source}", f.host)).let { source ->
                    places(source) shouldContainExactly listOf("src-2", "src-16", "src-20")
                    source.get("memo").asText() shouldBe "내 메모"
                }
            }
        }

        given("파티 정보 수정의 planUuid") {
            then("다른 본인 계획서로 바꾸면 새 사본이 연결되고 옛 사본은 남지 않는다") {
                val f = linked()
                val other = createSource(f.host, "other")
                saveNotice(f, "옛 계획서 공지")

                val switched = updatePartyInfo(f, "11-15", "11-17", other).get("planUuid").asText()

                switched shouldNotBe f.companionPlan
                switched shouldNotBe other
                companionPlans.findByUuid(UUID.fromString(f.companionPlan)) shouldBe null
                places(companionPlan(f)) shouldContainExactly listOf("other-16")
                notice(f).shouldBeNull()
            }
            then("사본 uuid를 그대로 보내면 같은 사본과 공지가 유지된다") {
                val f = linked()
                saveNotice(f, "유지되는 공지")
                updatePartyInfo(f, "11-15", "11-17", f.companionPlan).get("planUuid").asText() shouldBe f.companionPlan
                notice(f) shouldBe "유지되는 공지"
            }
            then("null을 보내면 사본이 지워지고 파티 계획서와 공지 조회는 404다") {
                val f = linked()
                saveNotice(f, "사라질 공지")

                updatePartyInfo(f, "11-15", "11-17", null).get("planUuid").isNull shouldBe true

                companionPlans.findByUuid(UUID.fromString(f.companionPlan)) shouldBe null
                status(call(HttpMethod.GET, "/parties/${f.party}/plan", f.member)) shouldBe HttpStatus.NOT_FOUND
                status(readNotice(f)) shouldBe HttpStatus.NOT_FOUND
            }
        }

        given("파티 계획서 쓰기") {
            then("파티원은 403이고 파티장이 고친 내용을 파티원이 보며, 계획서 수정과 장소 교체는 공지를 바꾸지 않는다") {
                val f = linked()
                val edit = mapOf("title" to "바뀐 계획", "location" to "서귀포", "centerLat" to 33.2, "centerLng" to 126.5)
                saveNotice(f, "그대로인 공지")

                status(call(HttpMethod.PUT, "/parties/${f.party}/plan", f.member, edit)) shouldBe HttpStatus.FORBIDDEN
                ok(call(HttpMethod.PUT, "/parties/${f.party}/plan", f.host, edit))
                replacePartyMarkers(f, listOf(marker("party-15", 15)))

                companionPlan(f).get("title").asText() shouldBe "바뀐 계획"
                notice(f) shouldBe "그대로인 공지"
            }
        }

        given("파티 일정을 줄였다가 늘리면") {
            then("줄일 때 가려진 장소가 늘린 뒤 다시 보이고, 줄인 채 장소를 교체하면 가려졌던 장소는 사라진다") {
                val f = linked()
                replacePartyMarkers(f, listOf(marker("d15", 15), marker("d16", 16), marker("d17", 17)))

                updatePartyInfo(f, "11-16", "11-16", f.companionPlan)
                places(companionPlan(f)) shouldContainExactly listOf("d16")
                updatePartyInfo(f, "11-15", "11-17", f.companionPlan)
                places(companionPlan(f)) shouldContainExactly listOf("d15", "d16", "d17")

                updatePartyInfo(f, "11-16", "11-16", f.companionPlan)
                replacePartyMarkers(f, listOf(marker("kept-16", 16)))
                updatePartyInfo(f, "11-15", "11-17", f.companionPlan)
                places(companionPlan(f)) shouldContainExactly listOf("kept-16")
            }
        }
    }

    private companion object {
        const val TAG_LENGTH = 10
        const val LAST_HOUR = 23
        const val CAPACITY = 4
    }
}
