package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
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
import org.springframework.web.bind.annotation.RequestMethod
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * AT-003, AT-004: a completed party is read-only. Every write route on a party or post is classified as
 * blocked (409 PARTY_COMPLETED for whoever can normally call it) or allowed with a reason, so a new
 * write route fails here until someone decides which it is. Join request, cancel and approve answer
 * PARTY_COMPLETED for every failure on a completed party, while retries of a reached state still succeed.
 * The completed party is built over HTTP (create, apply, approve, complete), so the auto-rejection is real.
 */
// Same context settings as PartyNoticeIntegrationTest on purpose: one cached context.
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
class CompletedPartyWriteIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var handlerMapping: RequestMappingHandlerMapping

    private enum class Caller { HOST, APPLICANT }

    private class Blocked(val caller: Caller, val body: (Fixture) -> Any? = { null })

    private class Cast(val host: User, val member: User, val applicant: User, val stranger: User)

    private class Fixture(
        val cast: Cast, val party: String, val post: String, val postKey: String, val postBody: Map<String, Any?>,
    ) {
        val host get() = cast.host
        val member get() = cast.member
        val applicant get() = cast.applicant
        val stranger get() = cast.stranger
    }

    // A future year: parties must start after now.
    private fun kst(date: String): Instant =
        LocalDate.parse("2027-$date").atStartOfDay(PlanPartyWindow.ZONE).toInstant()

    private fun user(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    private fun call(
        method: HttpMethod, path: String, user: User, body: Any? = null, idempotencyKey: String? = null,
    ): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        idempotencyKey?.let { headers.set(IDEMPOTENCY_HEADER, it) }
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun ok(response: ResponseEntity<String>): String {
        withClue(response.body) { response.statusCode.is2xxSuccessful shouldBe true }
        return response.body.orEmpty()
    }

    private fun uuidOf(response: ResponseEntity<String>): String = mapper.readTree(ok(response)).get("uuid").asText()

    private fun errorCode(response: ResponseEntity<String>): String? =
        response.body?.let { mapper.readTree(it).get("errorCode")?.asText() }

    private fun shouldBeCompleted(response: ResponseEntity<String>) {
        withClue(response.body) {
            response.statusCode shouldBe HttpStatus.CONFLICT
            errorCode(response) shouldBe ErrorCode.PARTY_COMPLETED.name
        }
    }

    private fun createParty(host: User): String {
        val plan = uuidOf(
            call(
                HttpMethod.POST, "/plans", host,
                mapOf(
                    "title" to "11월", "itinStart" to kst("11-01"), "itinFinish" to kst("11-30"), "location" to "제주",
                    "centerLat" to 33.0, "centerLng" to 126.0, "markers" to emptyList<Any>(),
                ),
            ),
        )
        val body = mapOf(
            "name" to "동행", "itinStart" to kst("11-15"), "itinFinish" to kst("11-17"), "location" to "제주",
            "capacity" to CAPACITY, "planUuid" to plan,
        )
        return uuidOf(call(HttpMethod.POST, "/parties", host, body))
    }

    private fun postBody(party: String): Map<String, Any?> =
        mapOf("partyUuid" to party, "title" to "모집", "content" to "같이 가요", "isInstant" to false)

    private fun changedCount(user: User): Int {
        val body = ok(call(HttpMethod.GET, "/notification-center/sent-applications", user))
        return mapper.readTree(body).get("changedCount").asInt()
    }

    private fun joinRequest(user: User, party: String) =
        call(HttpMethod.POST, "/parties/$party/join-requests", user, emptyMap<String, Any>())

    private fun apply(user: User, party: String) = ok(joinRequest(user, party))

    private fun approve(f: Fixture, target: User) =
        call(HttpMethod.POST, "/parties/${f.party}/join-requests/${target.uuid}/approve", f.host)

    // Host, a JOINED member, an applicant whose PENDING request the completion auto-rejects, and a stranger.
    private fun fixture(complete: Boolean = true): Fixture {
        val host = user()
        val member = user()
        val applicant = user()
        val party = createParty(host)
        val postKey = UUID.randomUUID().toString()
        val postBody = postBody(party)
        val post = uuidOf(call(HttpMethod.POST, "/posts", host, postBody, postKey))
        apply(member, party)
        ok(call(HttpMethod.POST, "/parties/$party/join-requests/${member.uuid}/approve", host))
        apply(applicant, party)
        if (complete) ok(call(HttpMethod.POST, "/parties/$party/complete", host))
        return Fixture(Cast(host, member, applicant, user()), party, post, postKey, postBody)
    }

    private fun path(template: String, f: Fixture): String = template.removePrefix(API_PREFIX)
        .replace("{partyUuid}", f.party)
        .replace("{postUuid}", f.post)
        .replace("{applicantUuid}", f.applicant.uuid.toString())
        .replace("{targetUserUuid}", f.member.uuid.toString())

    // Every non-GET route that names a party or a post in its path, plus post creation (party in the body).
    private fun partyWriteRoutes(): Set<String> {
        val routes = handlerMapping.handlerMethods.keys.flatMap { info ->
            val methods = info.methodsCondition.methods.filter { it != RequestMethod.GET }
            info.patternValues.flatMap { pattern -> methods.map { "${it.name} $pattern" } }
        }
        return routes.filter { "{partyUuid}" in it || "{postUuid}" in it }.toSet() + CREATE_POST
    }

    private fun callBlocked(route: String, rule: Blocked, f: Fixture): ResponseEntity<String> {
        val (method, template) = route.split(" ", limit = 2)
        val caller = if (rule.caller == Caller.HOST) f.host else f.applicant
        return call(HttpMethod.valueOf(method), path(template, f), caller, rule.body(f))
    }

    init {
        extensions(SpringExtension())

        given("AT-004 파티나 모집글에 쓰는 API 목록") {
            then("모두 막힘이나 허용(사유) 중 정확히 하나로 분류되어 있다") {
                val routes = partyWriteRoutes()

                (BLOCKED.keys intersect ALLOWED.keys).shouldBeEmpty()
                val classified = BLOCKED.keys + ALLOWED.keys
                withClue("분류 없는 API: ${routes - classified}, 사라진 API: ${classified - routes}") {
                    routes shouldBe classified
                }
            }
            then("막힘 API는 원래 부를 수 있는 사람이 종료된 파티에 부르면 409 PARTY_COMPLETED") {
                val f = fixture()

                assertSoftly {
                    BLOCKED.forEach { (route, rule) ->
                        withClue(route) { shouldBeCompleted(callBlocked(route, rule, f)) }
                    }
                }
            }
        }

        given("AT-003 종료된 파티의 가입 신청") {
            then("신청 이력이 없는 사용자와 자동 거절된 신청자 모두 409 PARTY_COMPLETED") {
                val f = fixture()

                shouldBeCompleted(joinRequest(f.stranger, f.party))
                shouldBeCompleted(joinRequest(f.applicant, f.party))
            }
        }

        given("AT-003 종료된 파티의 신청 취소") {
            then("자동 거절된 신청자, JOINED 멤버, 신청 없는 사용자 모두 409 PARTY_COMPLETED") {
                val f = fixture()

                listOf(f.applicant, f.member, f.stranger).forEach { user ->
                    shouldBeCompleted(call(HttpMethod.DELETE, "/parties/${f.party}/join-requests/me", user))
                }
            }
        }

        given("AT-003 종료된 파티의 수락") {
            then("자동 거절된 신청자와 신청 없는 사용자는 409 PARTY_COMPLETED, JOINED 멤버 재시도는 204") {
                val f = fixture()
                shouldBeCompleted(approve(f, f.applicant))
                shouldBeCompleted(approve(f, f.stranger))
                approve(f, f.member).statusCode shouldBe HttpStatus.NO_CONTENT
            }
            then("수락된 뒤 종료된 파티를 나간 멤버의 수락은 409 PARTY_COMPLETED") {
                val f = fixture()
                ok(call(HttpMethod.POST, "/parties/${f.party}/leave", f.member))

                shouldBeCompleted(approve(f, f.member))
            }
            then("파티장이 아닌 사용자의 수락은 403") {
                val f = fixture()

                call(HttpMethod.POST, "/parties/${f.party}/join-requests/${f.applicant.uuid}/approve", f.member)
                    .statusCode shouldBe HttpStatus.FORBIDDEN
            }
        }

        given("AT-003 종료된 파티에서 이미 이뤄진 상태의 재시도") {
            then("거절 재시도와 완료 재호출은 204") {
                val f = fixture()

                call(HttpMethod.POST, "/parties/${f.party}/join-requests/${f.applicant.uuid}/reject", f.host)
                    .statusCode shouldBe HttpStatus.NO_CONTENT
                call(HttpMethod.POST, "/parties/${f.party}/complete", f.host).statusCode shouldBe HttpStatus.NO_CONTENT
            }
            then("같은 Idempotency-Key와 본문의 모집글 작성 재시도는 처음 만든 모집글을 돌려준다") {
                val f = fixture()

                uuidOf(call(HttpMethod.POST, "/posts", f.host, f.postBody, f.postKey)) shouldBe f.post
            }
        }

        given("종료로 자동 거절된 신청의 1건 읽음") {
            then("204이고 그 신청이 읽음이 된다") {
                val f = fixture()
                changedCount(f.applicant) shouldBe 1

                call(HttpMethod.POST, "/notification-center/sent-applications/${f.post}/read", f.applicant)
                    .statusCode shouldBe HttpStatus.NO_CONTENT

                changedCount(f.applicant) shouldBe 0
            }
        }

        given("AT-003 종료되지 않은 경우") {
            then("진행 중이고 모집이 마감된 파티의 가입 신청은 지금처럼 409 PARTY_RECRUITMENT_CLOSED") {
                val f = fixture(complete = false)
                ok(call(HttpMethod.PATCH, "/posts/${f.post}/status", f.host, mapOf("status" to CLOSED_STATUS)))

                val response = joinRequest(f.stranger, f.party)

                response.statusCode shouldBe HttpStatus.CONFLICT
                errorCode(response) shouldBe ErrorCode.PARTY_RECRUITMENT_CLOSED.name
            }
            then("없는 파티의 신청 취소는 지금처럼 404 PARTY_JOIN_REQUEST_NOT_FOUND") {
                val response = call(HttpMethod.DELETE, "/parties/${UUID.randomUUID()}/join-requests/me", user())

                response.statusCode shouldBe HttpStatus.NOT_FOUND
                errorCode(response) shouldBe ErrorCode.PARTY_JOIN_REQUEST_NOT_FOUND.name
            }
        }
    }

    private companion object {
        const val TAG_LENGTH = 10
        const val CAPACITY = 4
        const val IDEMPOTENCY_HEADER = "Idempotency-Key"
        const val API_PREFIX = "/api/v1"
        const val CREATE_POST = "POST /api/v1/posts"
        const val CLOSED_STATUS = "RECRUITMENT_COMPLETED"

        val BLOCKED: Map<String, Blocked> = mapOf(
            "PATCH /api/v1/parties/{partyUuid}" to Blocked(Caller.HOST) { mapOf("name" to "새 이름") },
            "PUT /api/v1/parties/{partyUuid}" to Blocked(Caller.HOST) {
                mapOf(
                    "capacity" to CAPACITY, "itinStart" to "2027-11-14T15:00:00Z",
                    "itinFinish" to "2027-11-16T15:00:00Z", "location" to "제주",
                )
            },
            "PUT /api/v1/parties/{partyUuid}/plan/notice" to Blocked(Caller.HOST) { mapOf("content" to "공지") },
            "PUT /api/v1/parties/{partyUuid}/plan" to Blocked(Caller.HOST) {
                mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)
            },
            "PUT /api/v1/parties/{partyUuid}/plan/markers" to Blocked(Caller.HOST) {
                mapOf("markers" to emptyList<Any>())
            },
            "PUT /api/v1/parties/{partyUuid}/img/confirm" to Blocked(Caller.HOST),
            "POST /api/v1/parties/{partyUuid}/img/par/upload" to Blocked(Caller.HOST),
            "DELETE /api/v1/parties/{partyUuid}/img" to Blocked(Caller.HOST),
            "POST /api/v1/parties/{partyUuid}/members/{targetUserUuid}/ban" to Blocked(Caller.HOST),
            "POST /api/v1/parties/{partyUuid}/join-requests/{applicantUuid}/approve" to Blocked(Caller.HOST),
            "POST /api/v1/parties/{partyUuid}/join-requests" to Blocked(Caller.APPLICANT) { emptyMap<String, Any>() },
            "DELETE /api/v1/parties/{partyUuid}/join-requests/me" to Blocked(Caller.APPLICANT),
            CREATE_POST to Blocked(Caller.HOST) {
                mapOf("partyUuid" to it.party, "title" to "새 모집", "content" to "내용", "isInstant" to false)
            },
            "PUT /api/v1/posts/{postUuid}" to Blocked(Caller.HOST) {
                mapOf("title" to "수정", "content" to "수정 내용", "isInstant" to false)
            },
            "PATCH /api/v1/posts/{postUuid}/status" to Blocked(Caller.HOST) { mapOf("status" to "RECRUITING") },
            "DELETE /api/v1/posts/{postUuid}" to Blocked(Caller.HOST),
            "POST /api/v1/posts/{postUuid}/img/par/upload" to Blocked(Caller.HOST),
            "DELETE /api/v1/posts/{postUuid}/img" to Blocked(Caller.HOST),
            "PUT /api/v1/posts/{postUuid}/plan/notice" to Blocked(Caller.HOST) { mapOf("content" to "공지") },
            "PUT /api/v1/posts/{postUuid}/plan" to Blocked(Caller.HOST) {
                mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)
            },
            "PUT /api/v1/posts/{postUuid}/plan/markers" to Blocked(Caller.HOST) {
                mapOf("markers" to emptyList<Any>())
            },
            "POST /api/v1/posts/{postUuid}/members/{targetUserUuid}/ban" to Blocked(Caller.HOST),
            "POST /api/v1/posts/{postUuid}/join-requests/{applicantUuid}/approve" to Blocked(Caller.HOST),
            "POST /api/v1/posts/{postUuid}/join-requests" to Blocked(Caller.APPLICANT) { emptyMap<String, Any>() },
            "DELETE /api/v1/posts/{postUuid}/join-requests/me" to Blocked(Caller.APPLICANT),
        )

        // Why each is still allowed on a completed party; ApiErrorDocs lists the same exceptions for the client.
        val ALLOWED: Map<String, String> = mapOf(
            "POST /api/v1/parties/{partyUuid}/leave" to "members can still leave a finished party",
            "POST /api/v1/parties/{partyUuid}/complete" to "completing again is a retry of a reached state",
            "POST /api/v1/parties/{partyUuid}/join-requests/{applicantUuid}/reject" to
                "completion already rejected every pending request; a reject retry succeeds",
            "POST /api/v1/parties/{partyUuid}/img/original/par/download" to "a read that only issues a download URL",
            "POST /api/v1/posts/{postUuid}/leave" to "members can still leave a finished companion",
            "POST /api/v1/posts/{postUuid}/complete" to "completing again is a retry of a reached state",
            "POST /api/v1/posts/{postUuid}/join-requests/{applicantUuid}/reject" to
                "completion already rejected every pending request; a reject retry succeeds",
            "POST /api/v1/posts/{postUuid}/img/original/par/download" to "a read that only issues a download URL",
            "POST /api/v1/notification-center/sent-applications/{postUuid}/read" to "the caller's own read state",
        )
    }
}
