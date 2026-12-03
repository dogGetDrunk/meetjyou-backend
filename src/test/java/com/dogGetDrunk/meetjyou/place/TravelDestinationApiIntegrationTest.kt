package com.dogGetDrunk.meetjyou.place

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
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
import java.time.temporal.ChronoUnit
import java.util.UUID

// Shared with TourContentRefApiIntegrationTest so both classes reuse one cached Spring context.
internal const val TRAVEL_DESTINATION_H2_URL =
    "jdbc:h2:mem:travel_destination_api;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

/** AT-011 (post/party/plan destinations) and AT-009 (search parameter validation). */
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
class TravelDestinationApiIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var places: PlaceRepository
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory

    private fun user(role: Role = Role.USER): User {
        val tag = UUID.randomUUID().toString().take(10)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, role))
    }

    // Party lookup by uuid is an admin endpoint.
    private val admin by lazy { user(Role.ADMIN) }

    private fun place(regionCode: String, active: Boolean = true, name: String = "카페"): Place =
        places.save(
            Place(
                source = PlaceSource.SBIZ, sourceKey = UUID.randomUUID().toString().take(20), name = name,
                branchName = null, searchName = name, categoryCode = "I21201", categoryName = "카페",
                regionCode = regionCode, roadAddress = "도로명 1", lat = 37.0, lng = 127.0, active = active,
            ),
        )

    private fun call(method: HttpMethod, path: String, user: User, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun json(response: ResponseEntity<String>): JsonNode = mapper.readTree(response.body)

    // The party carries the destination; its post only shows it. Create and info update share the body
    // (the update ignores "name").
    private fun partyBody(regionCode: String?, placeId: Long?, tourContentId: String? = null): Map<String, Any?> {
        val start = Instant.now().plus(3, ChronoUnit.DAYS)
        return mapOf(
            "name" to "파티", "itinStart" to start, "itinFinish" to start.plus(1, ChronoUnit.DAYS),
            "location" to "자유 입력", "capacity" to 4, "regionCode" to regionCode, "placeId" to placeId,
            "tourContentId" to tourContentId,
        )
    }

    private fun planBody(regionCode: String?, placeId: Long?): Map<String, Any?> {
        val start = Instant.now().plus(3, ChronoUnit.DAYS)
        return mapOf(
            "title" to "계획", "itinStart" to start, "itinFinish" to start.plus(1, ChronoUnit.DAYS),
            "location" to "자유 입력", "centerLat" to 37.0, "centerLng" to 127.0, "memo" to null, "favorite" to false,
            "regionCode" to regionCode, "placeId" to placeId,
        )
    }

    private fun createPost(author: User, regionCode: String?, placeId: Long?, tourContentId: String? = null): JsonNode {
        val party = call(HttpMethod.POST, "/parties", author, partyBody(regionCode, placeId, tourContentId))
        party.statusCode shouldBe HttpStatus.CREATED
        val body = mapOf(
            "partyUuid" to json(party).get("uuid").asText(), "title" to "제목", "content" to "내용", "isInstant" to false,
        )
        val response = call(HttpMethod.POST, "/posts", author, body)
        response.statusCode.is2xxSuccessful shouldBe true
        return json(response)
    }

    private fun party(user: User, post: JsonNode): JsonNode {
        val detail = json(call(HttpMethod.GET, "/posts/${post.get("uuid").asText()}", user))
        return json(call(HttpMethod.GET, "/parties/${detail.get("partyUuid").asText()}", admin))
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

    private data class PartyValues(
        val capacity: Int,
        val itinStart: Instant,
        val itinFinish: Instant,
        val location: String,
        val regionCode: String,
    )

    private fun partyValuesOf(post: JsonNode) = PartyValues(
        post.get("capacity").asInt(), Instant.parse(post.get("itinStart").asText()),
        Instant.parse(post.get("itinFinish").asText()), post.get("location").asText(),
        post.get("region").get("code").asText(),
    )

    private fun postIn(page: JsonNode, postUuid: String): JsonNode =
        page.get("content").firstOrNull { it.get("uuid").asText() == postUuid } ?: error("post $postUuid not listed")

    private fun assertInvalidInput(response: ResponseEntity<String>) {
        response.statusCode shouldBe HttpStatus.BAD_REQUEST
        json(response).get("errorCode").asText() shouldBe INVALID_INPUT_VALUE
    }

    private fun centeredPlanBody(lat: Double, lng: Double): Map<String, Any?> =
        planBody(null, null) + mapOf("centerLat" to lat, "centerLng" to lng)

    private companion object {
        const val TOUR_CONTENT_ID = "126508"
        const val UPDATED_CAPACITY = 7
        const val INVALID_INPUT_VALUE = "INVALID_INPUT_VALUE"
        const val MAX_LAT = 90.0
        const val MAX_LNG = 180.0
        const val COORDINATE_OVERSHOOT = 0.000001
    }

    init {
        extensions(SpringExtension())

        given("모집글 생성") {
            then("장소만 주면 장소의 일반구가 지역이 되고, 상위 시·시·도가 응답에 실린다") {
                val author = user()
                val cafe = place("41111")
                val post = createPost(author, null, cafe.id)
                val region = post.get("region")
                region.get("code").asText() shouldBe "41111"
                region.get("name").asText() shouldBe "수원시 장안구"
                region.get("fullName").asText() shouldBe "경기도 수원시 장안구"
                region.get("level").asText() shouldBe "SIGUNGU"
                region.get("sidoCode").asText() shouldBe "41"
                region.get("sidoName").asText() shouldBe "경기도"
                region.get("cityCode").asText() shouldBe "41110"
                region.get("cityName").asText() shouldBe "수원시"
                post.get("place").get("id").asLong() shouldBe cafe.id
                post.get("place").get("active").asBoolean() shouldBe true
                party(author, post).get("region").get("code").asText() shouldBe "41111"
                party(author, post).get("place").get("id").asLong() shouldBe cafe.id
            }
            then("시·도와 그 안의 장소를 함께 주면 요청한 시·도가 지역이 된다") {
                val author = user()
                val post = createPost(author, "41", place("41111").id)
                val region = post.get("region")
                region.get("code").asText() shouldBe "41"
                region.get("level").asText() shouldBe "SIDO"
                region.get("sidoCode").asText() shouldBe "41"
                region.get("cityCode").isNull shouldBe true
            }
            then("참조 없이 기존 필드만 보내면 미지정으로 저장된다") {
                val author = user()
                val post = createPost(author, null, null)
                post.get("location").asText() shouldBe "자유 입력"
                post.get("region").get("code").asText() shouldBe "00"
                post.get("region").get("name").asText() shouldBe "미지정"
                post.get("region").get("sidoCode").asText() shouldBe "00"
                post.get("place").isNull shouldBe true
                party(author, post).get("region").get("code").asText() shouldBe "00"
            }
            then("지역 불일치·없는 지역·미지정 지정·없는 장소는 400") {
                val author = user()
                val janganCafe = place("41111")
                val invalid = listOf("11680" to janganCafe.id, "99999" to null, "00" to null, null to Long.MAX_VALUE)
                invalid.forEach { (regionCode, placeId) ->
                    val response = call(HttpMethod.POST, "/parties", author, partyBody(regionCode, placeId))
                    response.statusCode shouldBe HttpStatus.BAD_REQUEST
                }
            }
            then("비활성 장소를 참조한 글은 place.active=false로 조회된다") {
                val author = user()
                val closed = place("11680", active = false)
                val post = createPost(author, null, closed.id)
                val read = json(call(HttpMethod.GET, "/posts/${post.get("uuid").asText()}", author))
                read.get("place").get("active").asBoolean() shouldBe false
            }
        }

        given("파티 정보 수정") {
            then("지역을 바꾸면 파티가 바뀌고 모집글은 파티를 보여 주며, 참조를 빼면 미지정이 된다") {
                val author = user()
                val post = createPost(author, null, place("41111").id)
                val postPath = "/posts/${post.get("uuid").asText()}"
                val partyUuid = json(call(HttpMethod.GET, postPath, author)).get("partyUuid").asText()

                val moved = call(HttpMethod.PUT, "/parties/$partyUuid", author, partyBody("11680", null))
                moved.statusCode.is2xxSuccessful shouldBe true
                json(moved).get("region").get("code").asText() shouldBe "11680"
                party(author, post).get("region").get("code").asText() shouldBe "11680"
                json(call(HttpMethod.GET, postPath, author)).get("region").get("code").asText() shouldBe "11680"
                json(call(HttpMethod.GET, postPath, author)).get("place").isNull shouldBe true

                call(HttpMethod.PUT, "/parties/$partyUuid", author, partyBody(null, null))
                party(author, post).get("region").get("code").asText() shouldBe "00"
                json(call(HttpMethod.GET, postPath, author)).get("region").get("code").asText() shouldBe "00"
            }
        }

        given("AT-003-1 AT-003-3 파티 정보를 바꾼 뒤 모집글 응답") {
            then("상세, 목록, 사용자별 목록, 수정 응답의 정원, 일정, 지역이 모두 파티의 새 값이다") {
                val host = user()
                val post = createPost(host, null, null)
                val postUuid = post.get("uuid").asText()
                val partyUuid = json(call(HttpMethod.GET, "/posts/$postUuid", host)).get("partyUuid").asText()
                val start = Instant.now().plus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
                val expected = PartyValues(UPDATED_CAPACITY, start, start.plus(2, ChronoUnit.DAYS), "부산 여행", "11680")
                val update = mapOf(
                    "capacity" to expected.capacity, "itinStart" to expected.itinStart,
                    "itinFinish" to expected.itinFinish, "location" to expected.location,
                    "regionCode" to expected.regionCode,
                )
                call(HttpMethod.PUT, "/parties/$partyUuid", host, update).statusCode.is2xxSuccessful shouldBe true

                partyValuesOf(json(call(HttpMethod.GET, "/posts/$postUuid", host))) shouldBe expected
                partyValuesOf(postIn(json(call(HttpMethod.GET, "/posts?size=50", host)), postUuid)) shouldBe expected
                val hostList = json(call(HttpMethod.GET, "/posts/author/${host.uuid}", host))
                partyValuesOf(postIn(hostList, postUuid)) shouldBe expected
                val edit = mapOf("title" to "수정", "content" to "내용", "isInstant" to false)
                val edited = call(HttpMethod.PUT, "/posts/$postUuid", host, edit)
                edited.statusCode.is2xxSuccessful shouldBe true
                partyValuesOf(json(edited)) shouldBe expected
            }
        }

        given("여행계획서 생성·수정·조회") {
            then("지역·장소가 저장되고 조회 응답에 실린다") {
                val owner = user()
                val cafe = place("11680")
                val created = call(HttpMethod.POST, "/plans", owner, planBody("11", cafe.id))
                created.statusCode.is2xxSuccessful shouldBe true
                json(created).get("region").get("code").asText() shouldBe "11"
                val uuid = json(created).get("uuid").asText()

                val updated = call(HttpMethod.PUT, "/plans/$uuid", owner, planBody(null, cafe.id))
                json(updated).get("region").get("code").asText() shouldBe "11680"
                val read = json(call(HttpMethod.GET, "/plans/$uuid", owner))
                read.get("region").get("code").asText() shouldBe "11680"
                read.get("place").get("id").asLong() shouldBe cafe.id

                val mismatch = call(HttpMethod.PUT, "/plans/$uuid", owner, planBody("41", cafe.id))
                mismatch.statusCode shouldBe HttpStatus.BAD_REQUEST
            }
        }

        given("작성자별 모집글 목록") {
            then("서로 다른 지역·장소를 가진 글이 2건이든 10건이든 SQL 문 수가 같다") {
                val districts = listOf(
                    "11680", "41111", "41113", "26110", "27110", "28177", "12210", "30110", "31110", "50110",
                )
                val few = user()
                val many = user()
                districts.take(2).forEach { createPost(few, null, place(it).id) }
                districts.forEach { createPost(many, null, place(it).id) }
                val reader = user()
                // Warm-up: loads the region catalog and the reader's auth cache entry once.
                call(HttpMethod.GET, "/posts/author/${few.uuid}?size=20", reader)

                val fewCount = statementCount { call(HttpMethod.GET, "/posts/author/${few.uuid}?size=20", reader) }
                val manyCount = statementCount {
                    val response = call(HttpMethod.GET, "/posts/author/${many.uuid}?size=20", reader)
                    json(response).get("content").size() shouldBe districts.size
                }
                manyCount shouldBe fewCount
            }

            // AT-005-3 of task 20261202-party-first-creation: the post shows its party's destination and
            // host, so both lists must fetch party, place and host in batches.
            then("AT-005-3 전체 목록과 사용자별 목록 모두 1건이든 여러 건이든 SQL 문 수가 같다 (관광공사 장소 포함)") {
                val districts = listOf("11680", "41111", "41113", "26110", "27110")
                val host = user()
                createPost(host, "11110", null, TOUR_CONTENT_ID)
                val reader = user()
                call(HttpMethod.GET, "/posts?size=50", reader)
                val singleAll = statementCount { call(HttpMethod.GET, "/posts?size=50", reader) }
                val singleMine = statementCount { call(HttpMethod.GET, "/posts/author/${host.uuid}?size=20", reader) }

                districts.forEach { createPost(host, null, place(it).id) }
                val manyAll = statementCount { call(HttpMethod.GET, "/posts?size=50", reader) }
                val manyMine = statementCount {
                    val response = call(HttpMethod.GET, "/posts/author/${host.uuid}?size=20", reader)
                    json(response).get("content").size() shouldBe districts.size + 1
                }
                manyAll shouldBe singleAll
                manyMine shouldBe singleMine
            }
        }

        // The destination column is VARCHAR(50); a longer value used to pass validation and fail the
        // insert with a 500.
        given("AT-001 여행지 길이") {
            val longest = "가".repeat(TravelDestination.NAME_MAX_LENGTH)
            val longestEdited = "나".repeat(TravelDestination.NAME_MAX_LENGTH)
            val tooLong = "가".repeat(TravelDestination.NAME_MAX_LENGTH + 1)

            then("파티 생성과 정보 수정 모두 50자는 저장되고 51자는 400") {
                val host = user()
                fun body(location: String) = partyBody(null, null) + ("location" to location)
                val created = call(HttpMethod.POST, "/parties", host, body(longest))
                created.statusCode shouldBe HttpStatus.CREATED
                json(created).get("destination").asText() shouldBe longest
                val partyPath = "/parties/${json(created).get("uuid").asText()}"

                assertInvalidInput(call(HttpMethod.POST, "/parties", host, body(tooLong)))
                assertInvalidInput(call(HttpMethod.PUT, partyPath, host, body(tooLong)))
                val edited = call(HttpMethod.PUT, partyPath, host, body(longestEdited))
                edited.statusCode.is2xxSuccessful shouldBe true
                json(call(HttpMethod.GET, partyPath, admin)).get("destination").asText() shouldBe longestEdited
            }

            then("계획서 생성과 수정 모두 50자는 저장되고 51자는 400") {
                val owner = user()
                fun body(location: String) = planBody(null, null) + ("location" to location)
                val created = call(HttpMethod.POST, "/plans", owner, body(longest))
                created.statusCode.is2xxSuccessful shouldBe true
                val planPath = "/plans/${json(created).get("uuid").asText()}"
                json(call(HttpMethod.GET, planPath, owner)).get("destination").asText() shouldBe longest

                assertInvalidInput(call(HttpMethod.POST, "/plans", owner, body(tooLong)))
                assertInvalidInput(call(HttpMethod.PUT, planPath, owner, body(tooLong)))
                val edited = call(HttpMethod.PUT, planPath, owner, body(longestEdited))
                edited.statusCode.is2xxSuccessful shouldBe true
                json(call(HttpMethod.GET, planPath, owner)).get("destination").asText() shouldBe longestEdited
            }
        }

        // center_lat DECIMAL(10,8) and center_lng DECIMAL(11,8) overflowed into a 500 before the range check.
        given("AT-002 계획서 중심 좌표 범위") {
            then("생성과 수정 모두 위도 ±90, 경도 ±180은 저장되고 그 밖은 400") {
                val owner = user()
                val boundaries = listOf(MAX_LAT to MAX_LNG, -MAX_LAT to -MAX_LNG)
                val outside = listOf(
                    MAX_LAT + COORDINATE_OVERSHOOT to 0.0, -MAX_LAT - COORDINATE_OVERSHOOT to 0.0,
                    0.0 to MAX_LNG + COORDINATE_OVERSHOOT, 0.0 to -MAX_LNG - COORDINATE_OVERSHOOT,
                )
                val created = call(HttpMethod.POST, "/plans", owner, centeredPlanBody(MAX_LAT, MAX_LNG))
                created.statusCode.is2xxSuccessful shouldBe true
                val planPath = "/plans/${json(created).get("uuid").asText()}"

                boundaries.forEach { (lat, lng) ->
                    withClue("boundary $lat, $lng") {
                        call(HttpMethod.POST, "/plans", owner, centeredPlanBody(lat, lng))
                            .statusCode.is2xxSuccessful shouldBe true
                        call(HttpMethod.PUT, planPath, owner, centeredPlanBody(lat, lng))
                            .statusCode.is2xxSuccessful shouldBe true
                        val stored = json(call(HttpMethod.GET, planPath, owner))
                        stored.get("centerLat").asDouble() shouldBe lat
                        stored.get("centerLng").asDouble() shouldBe lng
                    }
                }
                outside.forEach { (lat, lng) ->
                    withClue("outside $lat, $lng") {
                        assertInvalidInput(call(HttpMethod.POST, "/plans", owner, centeredPlanBody(lat, lng)))
                        assertInvalidInput(call(HttpMethod.PUT, planPath, owner, centeredPlanBody(lat, lng)))
                    }
                }
            }
        }

        given("여행지 검색 파라미터가 잘못되면") {
            then("400") {
                val member = user()
                listOf(
                    "q=a",
                    "q=${"가".repeat(51)}",
                    "q=카페&size=0",
                    "q=카페&size=51",
                    "q=카페&region=99999",
                    "q=카페&region=00",
                ).forEach { query ->
                    call(HttpMethod.GET, "/places/search?$query", member).statusCode shouldBe HttpStatus.BAD_REQUEST
                }
            }
        }
    }
}
