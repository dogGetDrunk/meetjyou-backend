package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.MeetjyouApplication
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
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
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.core.env.Environment
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.URI
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The lounge search on a Flyway-migrated MySQL: collation and escape characters (AC2, AC9), the two named
 * sorts (AC11, AC12) with their ties over pages (AC16), filters with a keyword (AC3, AC5) and the seeded
 * rows behind the new values (AC7). H2 compares text differently and has no seed, so it cannot show these.
 */
@SpringBootTest(
    classes = [MeetjyouApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@MockBean(FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class)
class LoungeSearchAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var environment: Environment

    private data class Draft(
        val title: String = "동행 구함",
        val content: String = "같이 가실 분",
        val location: String = "바다",
        val regionCode: String? = null,
        val wants: Map<String, List<String>>? = null,
    )

    private data class Listing(val uuid: String, val host: User)

    private val start: Instant by lazy { startOf(2) }

    init {
        extensions(SpringExtension())

        given("AC2 MySQL에서 검색") {
            then("AC2 제목, 내용, 여행지 이름, 지역 이름 중 하나에 든 글만 나온다") { fourPlaces() }
            then("AC2 영문은 대소문자를 가리지 않는다") { letterCase() }
        }
        given("AC9 MySQL에서 특수 문자 검색") {
            SYMBOLS.forEach { symbol -> then("AC9 '$symbol' 글자를 그대로 찾는다") { literal(symbol) } }
        }
        given("AC11 MySQL의 조회순") {
            then("AC11 조회수 많은 글부터, 집계 행이 없거나 0인 글은 뒤에 나온다") { mostViewedFirst() }
        }
        given("AC12 MySQL의 마감 임박 순") {
            then("AC12 오늘부터 가까운 순서, 그 뒤에 출발했거나 모집 완료된 글이 나온다") { onOneKstDay { deadlineOrder() } }
        }
        given("AC16 MySQL에서 정렬 값이 같은 글") {
            listOf("views", "deadline", "createdAt,desc").forEach { sort ->
                then("AC16 정렬 $sort: 쪽을 넘겨도 겹치거나 빠지지 않는다") { ties(sort) }
            }
        }
        given("AC5 MySQL에서 필터와 검색어") {
            then("AC3 AC5 '비흡연자' 필터와 검색어가 함께 적용되고 전체 개수도 걸러진 수다") { filterWithKeyword() }
        }
        given("AC7 MySQL에 새 값 저장") {
            then("AC7 프로필 수정과 모집글 조건에 저장되고 그대로 읽힌다") { savesNewValues() }
        }
    }

    private fun fourPlaces() {
        val shelf = shelf(
            "제목" to Draft(title = "가자 부산 여행"), "내용" to Draft(content = "이번에 부산에서 놀아요"),
            "여행지" to Draft(location = "부산역"), "지역" to Draft(location = "해운대", regionCode = "26350"),
            "없음" to Draft(location = "강릉"),
        )

        shown(shelf, "keyword" to "부산") shouldContainExactlyInAnyOrder listOf("제목", "내용", "여행지", "지역")
    }

    private fun letterCase() {
        val tag = tag()
        val shelf = shelf(
            "대문자 제목" to Draft(title = tag.uppercase()), "소문자 내용" to Draft(content = tag),
            "대문자 여행지" to Draft(location = tag.uppercase()), "없음" to Draft(),
        )

        listOf(tag, tag.uppercase()).forEach { keyword ->
            withClue(keyword) {
                shown(shelf, "keyword" to keyword) shouldContainExactlyInAnyOrder
                    listOf("대문자 제목", "소문자 내용", "대문자 여행지")
            }
        }
    }

    private fun literal(symbol: String) {
        val tag = tag()
        val exact = "$tag${symbol}끝"
        val shelf = shelf(
            "제목" to Draft(title = exact), "내용" to Draft(content = exact), "여행지" to Draft(location = exact),
            "다른 글자" to Draft(title = "$tag-끝", content = "${tag}가나끝", location = "${tag}x끝"),
            "글자 없음" to Draft(title = "${tag}끝", content = "${tag}끝", location = "${tag}끝"),
        )

        listOf(exact, "$tag$symbol", "${symbol}끝", symbol).forEach { keyword ->
            withClue(keyword) {
                shown(shelf, "keyword" to keyword) shouldContainExactlyInAnyOrder listOf("제목", "내용", "여행지")
            }
        }
    }

    private fun mostViewedFirst() {
        val shelf = shelf("한 번" to Draft(), "행 없음" to Draft(), "세 번" to Draft(), "0인 행" to Draft())
        mapOf("한 번" to 1, "세 번" to 3, "0인 행" to 0).forEach { (label, views) ->
            jdbc.update(
                "INSERT INTO post_view_counts (post_id, views) SELECT id, ? FROM post WHERE uuid = ?",
                views, shelf.getValue(label).uuid,
            )
        }

        shown(shelf, "sort" to "views") shouldBe listOf("세 번", "한 번", "0인 행", "행 없음")
    }

    private fun deadlineOrder() {
        val midnight = LocalDate.now(KST).atStartOfDay(KST).toInstant()
        val starts = listOf(
            "모레" to startOf(2), "어제 끝" to midnight.minusSeconds(1), "내일 모집 완료" to startOf(1),
            "그제" to startOf(-2), "내일" to startOf(1), "오늘 0시" to midnight, "오늘" to startOf(0),
        )
        val shelf = shelf(*starts.map { (label, _) -> label to Draft() }.toTypedArray())
        starts.forEach { (label, moved) -> moveStart(shelf.getValue(label), moved) }
        val closed = shelf.getValue("내일 모집 완료")
        val status = mapOf("status" to "RECRUITMENT_COMPLETED")
        call(closed.host, HttpMethod.PATCH, "/posts/${closed.uuid}/status", status)

        shown(shelf, "sort" to "deadline") shouldBe
            listOf("오늘 0시", "오늘", "내일", "모레", "내일 모집 완료", "어제 끝", "그제")
    }

    private fun ties(sort: String) {
        val tag = tag()
        val written = listOf("1", "2", "3", "4", "5")
        val shelf = shelf(*written.map { it to Draft(content = tag) }.toTypedArray())
        shelf.values.forEach {
            jdbc.update("UPDATE post SET created_at = '2026-01-02 00:00:00' WHERE uuid = ?", it.uuid)
        }
        val labels = shelf.entries.associate { (label, listing) -> listing.uuid to label }

        val pages = List(3) { list("keyword" to tag, "sort" to sort, "page" to "$it", "size" to "2") }

        pages.flatMap { uuids(it) }.map { labels[it] } shouldBe written.reversed()
        pages.map { total(it) } shouldBe listOf(5L, 5L, 5L)
    }

    private fun filterWithKeyword() {
        val tag = tag()
        val shelf = shelf(
            "비흡연자" to Draft(content = tag, wants = mapOf("etc" to listOf(NOT_SMOKE))),
            "흡연" to Draft(content = tag, wants = mapOf("etc" to listOf("SMOKE"))),
            "무관" to Draft(content = tag, wants = mapOf("etc" to listOf("DONT_CARE"))),
            "비움" to Draft(content = tag),
            "검색어 없음" to Draft(wants = mapOf("etc" to listOf(NOT_SMOKE))),
        )

        shown(shelf, "keyword" to tag, "etc" to NOT_SMOKE) shouldContainExactlyInAnyOrder listOf("비흡연자", "무관", "비움")
        total(list("keyword" to tag, "etc" to NOT_SMOKE, "size" to "1")) shouldBe 3L
    }

    private fun savesNewValues() {
        val user = user()
        val body = mapOf(
            "nickname" to tag(), "bio" to null, "gender" to "F", "age" to "TWENTY",
            "personalities" to listOf("SOCIAL"), "travelStyles" to emptyList<String>(),
            "diet" to listOf(OTHER_DIET), "etc" to listOf(NOT_SMOKE),
        )
        call(user, HttpMethod.PUT, "/users/me", body)
        val post = write(Draft(wants = mapOf("diet" to listOf(OTHER_DIET), "etc" to listOf(NOT_SMOKE))))

        val profile = call(user, HttpMethod.GET, "/users/me/profile")
        val spec = call(post.host, HttpMethod.GET, "/posts/${post.uuid}").path("companionSpec")

        listOf(profile, spec).forEach { saved ->
            saved.path("diet").map { it.asText() } shouldBe listOf(OTHER_DIET)
            saved.path("etc").map { it.asText() } shouldBe listOf(NOT_SMOKE)
        }
    }

    private fun tag(): String = List(TAG_LENGTH) { ('a'..'z').random() }.joinToString("")

    private fun user(): User {
        val tag = tag()
        return users.save(User(null, tag, AuthProvider.KAKAO, tag))
    }

    /** 10:00 KST [daysAhead] days from today. */
    private fun startOf(daysAhead: Long): Instant =
        LocalDate.now(KST).plusDays(daysAhead).atTime(START_HOUR, 0).atZone(KST).toInstant()

    private fun shelf(vararg drafts: Pair<String, Draft>): Map<String, Listing> =
        drafts.toMap().mapValues { write(it.value) }

    private fun write(draft: Draft): Listing {
        val host = user()
        val companion = mapOf(
            "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(TRIP_LENGTH).toString(),
            "location" to draft.location, "regionCode" to draft.regionCode,
        )
        val body = mapOf(
            "title" to draft.title, "content" to draft.content, "isInstant" to false,
            "companionSpec" to draft.wants, "companion" to companion,
        )
        return Listing(call(host, HttpMethod.POST, "/posts", body).path("uuid").asText(), host)
    }

    /** No route accepts a start in the past, so the stored one is shifted in SQL. */
    private fun moveStart(listing: Listing, to: Instant) {
        val seconds = Duration.between(start, to).seconds
        jdbc.update(
            "UPDATE post SET itin_start = TIMESTAMPADD(SECOND, ?, itin_start), " +
                "itin_finish = TIMESTAMPADD(SECOND, ?, itin_finish) WHERE uuid = ?",
            seconds, seconds, listing.uuid,
        )
    }

    private fun shown(shelf: Map<String, Listing>, vararg params: Pair<String, String>): List<String> {
        val labels = shelf.entries.associate { (label, listing) -> listing.uuid to label }
        return uuids(list(*params, "size" to "$BIG_PAGE")).mapNotNull { labels[it] }
    }

    private fun list(vararg params: Pair<String, String>): JsonNode {
        val query = params.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }
        return call(user(), HttpMethod.GET, "/posts?$query")
    }

    private fun uuids(page: JsonNode): List<String> = page.path("content").map { it.path("uuid").asText() }

    private fun total(page: JsonNode): Long =
        (page.get("totalElements") ?: page.path("page").path("totalElements")).asLong()

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null): JsonNode {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        // A ready URI: a string would go through template expansion and encode `%` a second time.
        val uri = URI.create("http://localhost:${environment.getRequiredProperty("local.server.port")}/api/v1$path")
        val response = rest.exchange(uri, method, HttpEntity(body, headers), String::class.java)
        withClue("$method $path: ${response.statusCode} ${response.body}") {
            response.statusCode.is2xxSuccessful shouldBe true
        }
        return mapper.readTree(response.body.orEmpty())
    }

    /** Runs a story that depends on today's date once more if midnight in Korea passed during it. */
    private fun onOneKstDay(story: () -> Unit) {
        val day = LocalDate.now(KST)
        val failure = runCatching(story).exceptionOrNull() ?: return
        if (day == LocalDate.now(KST)) throw failure
        story()
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val OTHER_DIET = "OTHER"
        private const val NOT_SMOKE = "NOT_SMOKE"
        private const val CAPACITY = 4
        private const val TAG_LENGTH = 8
        private const val START_HOUR = 10
        private const val BIG_PAGE = 500
        private val TRIP_LENGTH: Duration = Duration.ofDays(2)
        private val KST: ZoneId = ZoneId.of("Asia/Seoul")
        private val SYMBOLS = listOf("%", "_", "\\", "!", "|", "'")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
        }
    }
}
