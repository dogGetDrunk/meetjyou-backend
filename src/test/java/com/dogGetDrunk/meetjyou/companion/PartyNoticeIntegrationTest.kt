package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.post.PostRepository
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
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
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
 * The party plan's notice over HTTP (brick 20261218-notice-requires-plan AT-003, AT-006, AT-010): the host
 * writes, members read, each party's plan copy has its own notice, the length limit is a 400, a completed
 * party is read-only, a party without a plan has no notice, a plan-public post shows neither the notice
 * nor access to it, and the old party-level route is gone.
 */
// Same context settings as PlanPartyWindowIntegrationTest on purpose: one cached context.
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
class PartyNoticeIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var companionMembers: CompanionMemberRepository
    @Autowired private lateinit var mapper: ObjectMapper

    // A future year: parties must start after now.
    private fun kst(date: String): Instant =
        LocalDate.parse("2027-$date").atStartOfDay(PlanPartyWindow.ZONE).toInstant()

    private fun user(): User {
        val tag = UUID.randomUUID().toString().take(10)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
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

    private fun createPlan(owner: User): String {
        val body = mapOf(
            "title" to "11월", "itinStart" to kst("11-01"), "itinFinish" to kst("11-30"), "location" to "제주",
            "centerLat" to 33.0, "centerLng" to 126.0, "memo" to "private memo", "markers" to emptyList<Any>(),
        )
        return ok(call(HttpMethod.POST, "/plans", owner, body)).get("uuid").asText()
    }

    // The creator becomes the party's host.
    private fun createParty(host: User, planUuid: String?): String {
        val body = mapOf(
            "name" to "동행", "itinStart" to kst("11-15"), "itinFinish" to kst("11-17"), "location" to "제주",
            "capacity" to 4, "planUuid" to planUuid,
        )
        return ok(call(HttpMethod.POST, "/parties", host, body)).get("uuid").asText()
    }

    private fun join(member: User, partyUuid: String) {
        val party = parties.findByLegacyPartyUuid(UUID.fromString(partyUuid)) ?: error("party $partyUuid missing")
        companionMembers.save(CompanionMember(party, member, CompanionRole.MEMBER))
    }

    private fun put(partyUuid: String, user: User, content: String?) =
        call(HttpMethod.PUT, "/parties/$partyUuid/plan/notice", user, mapOf("content" to content))

    private fun content(partyUuid: String, user: User): String? =
        ok(call(HttpMethod.GET, "/parties/$partyUuid/plan/notice", user)).get("content")
            ?.takeUnless { it.isNull }?.asText()

    // Every field name in the JSON tree, nested objects and arrays included.
    private fun fieldNames(node: JsonNode): List<String> =
        node.properties().flatMap { (name, child) -> listOf(name) + fieldNames(child) } +
            if (node.isArray) node.flatMap { fieldNames(it) } else emptyList()

    init {
        extensions(SpringExtension())

        given("계획서 하나를 붙인 파티 두 개") {
            then("파티장이 쓴 공지는 그 파티 파티원만 보고, 다른 파티 공지와 따로다") {
                val host = user()
                val member = user()
                val outsider = user()
                val plan = createPlan(host)
                val partyA = createParty(host, plan)
                val partyB = createParty(host, plan)
                join(member, partyA)

                ok(put(partyA, host, "준비물: 우산")).get("content").asText() shouldBe "준비물: 우산"
                ok(put(partyB, host, "B 공지"))

                content(partyA, member) shouldBe "준비물: 우산"
                content(partyA, host) shouldBe "준비물: 우산"
                content(partyB, host) shouldBe "B 공지"

                ok(put(partyA, host, "덮어씀"))
                content(partyA, member) shouldBe "덮어씀"
                content(partyB, host) shouldBe "B 공지"

                call(HttpMethod.GET, "/parties/$partyA/plan/notice", outsider).statusCode shouldBe HttpStatus.FORBIDDEN
                call(HttpMethod.GET, "/parties/$partyB/plan/notice", member).statusCode shouldBe HttpStatus.FORBIDDEN
                put(partyA, member, "파티원이 바꿈").statusCode shouldBe HttpStatus.FORBIDDEN
                content(partyA, member) shouldBe "덮어씀"
            }
        }

        given("공지 길이와 빈 값") {
            then("1000자는 저장, 1001자는 400, 빈 값은 공지를 비운다") {
                val host = user()
                val party = createParty(host, createPlan(host))
                val max = "가".repeat(CompanionPlan.NOTICE_MAX_LENGTH)

                ok(put(party, host, max))
                content(party, host) shouldBe max

                put(party, host, "가".repeat(CompanionPlan.NOTICE_MAX_LENGTH + 1)).statusCode shouldBe
                    HttpStatus.BAD_REQUEST
                content(party, host) shouldBe max

                ok(put(party, host, "  ")).get("content").isNull shouldBe true
                content(party, host).shouldBeNull()
            }
        }

        given("완료된 파티") {
            then("파티장의 공지 저장은 409 PARTY_COMPLETED이고 파티원은 그대로 조회한다") {
                val host = user()
                val member = user()
                val partyUuid = createParty(host, createPlan(host))
                join(member, partyUuid)
                ok(put(partyUuid, host, "여행 전 공지"))
                call(HttpMethod.POST, "/parties/$partyUuid/complete", host).statusCode shouldBe HttpStatus.NO_CONTENT

                val rejected = put(partyUuid, host, "종료 뒤 공지")
                rejected.statusCode shouldBe HttpStatus.CONFLICT
                mapper.readTree(rejected.body).get("errorCode").asText() shouldBe ErrorCode.PARTY_COMPLETED.name
                content(partyUuid, member) shouldBe "여행 전 공지"
            }
        }

        given("계획서가 없는 파티") {
            then("공지 저장과 조회가 모두 404 PLAN_NOT_FOUND다") {
                val host = user()
                val member = user()
                val partyUuid = createParty(host, null)
                join(member, partyUuid)

                val rejected = put(partyUuid, host, "계획서 없는 공지")
                rejected.statusCode shouldBe HttpStatus.NOT_FOUND
                mapper.readTree(rejected.body).get("errorCode").asText() shouldBe ErrorCode.PLAN_NOT_FOUND.name
                call(HttpMethod.GET, "/parties/$partyUuid/plan/notice", member).statusCode shouldBe HttpStatus.NOT_FOUND
            }
        }

        given("계획을 공개한 모집글의 파티") {
            then("파티원이 아닌 열람자도 공지를 전용 주소에서 보고, 계획서와 모집글 응답에는 공지가 없다") {
                val host = user()
                val viewer = user()
                val partyUuid = createParty(host, createPlan(host))
                ok(put(partyUuid, host, "모두 보는 공지"))
                val postBody = mapOf(
                    "partyUuid" to partyUuid, "title" to "모집", "content" to "같이 가요", "isInstant" to false,
                    "isPlanPublic" to true,
                )
                val postUuid = ok(call(HttpMethod.POST, "/posts", host, postBody)).get("uuid").asText()

                val plan = ok(call(HttpMethod.GET, "/parties/$partyUuid/plan", viewer))
                val notice = ok(call(HttpMethod.GET, "/parties/$partyUuid/plan/notice", viewer))
                val post = ok(call(HttpMethod.GET, "/posts/$postUuid", viewer))

                notice.get("content").asText() shouldBe "모두 보는 공지"
                post.get("plan").isNull shouldBe false
                fieldNames(plan) shouldNotContain "notice"
                fieldNames(post) shouldNotContain "notice"
            }
        }

        given("옛 파티 공지 경로") {
            then("저장과 조회 모두 404다") {
                val host = user()
                val partyUuid = createParty(host, createPlan(host))

                call(HttpMethod.PUT, "/parties/$partyUuid/notice", host, mapOf("content" to "옛 경로"))
                    .statusCode shouldBe HttpStatus.NOT_FOUND
                call(HttpMethod.GET, "/parties/$partyUuid/notice", host).statusCode shouldBe HttpStatus.NOT_FOUND
            }
        }
    }
}
