package com.dogGetDrunk.meetjyou.acceptance.companion.support

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

// Own in-memory database for the companion acceptance specs: list totals are compared before and
// after a request, so no other spec's rows may land in between. Same annotations in every spec,
// so Spring caches one context for all of them.
const val COMPANION_ACCEPTANCE_H2_URL =
    "jdbc:h2:mem:companion_acceptance;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

data class Reply(val status: Int, val body: String?, val json: JsonNode) {
    val errorCode: String? get() = json.path("errorCode").textValue()
}

data class PostRow(val id: Long, val uuid: UUID, val hidden: Boolean, val content: String, val authorId: Long)

data class OutboxRow(val type: String, val data: JsonNode, val dedupKey: String?)

/**
 * HTTP and SQL access shared by the companion acceptance specs. Requests go through the routes the
 * old app calls; SQL reads only the tables and columns the brick spec settles (post, companion_*,
 * chat_room, comp_preference, post_view_*, notification_outbox).
 */
class LegacyApi(context: ApplicationContext) {
    private val rest = context.getBean(TestRestTemplate::class.java)
    private val jwt = context.getBean(JwtProvider::class.java)
    private val users = context.getBean(UserRepository::class.java)
    private val preferences = context.getBean(PreferenceRepository::class.java)
    private val userPreferences = context.getBean(UserPreferenceRepository::class.java)
    private val mapper = context.getBean(ObjectMapper::class.java)
    val jdbc: JdbcTemplate = context.getBean(JdbcTemplate::class.java)

    fun user(role: Role = Role.USER): User {
        val tag = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, role))
    }

    /** A user holding the preferences sign-up requires, so the public profile route can read it. */
    fun profiledUser(): User {
        val user = user()
        val rows = REQUIRED_PREFERENCES.map { (type, name) -> preference(type, name) }
        userPreferences.saveAll(rows.map { UserPreference(user, it) })
        return user
    }

    fun token(user: User): String = jwt.generateAccessToken(user.uuid, user.role)

    fun call(user: User, method: HttpMethod, path: String, body: Any? = null, key: String? = null): Reply {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(token(user))
        if (key != null) headers.set(IDEMPOTENCY_HEADER, key)
        val response = rest.exchange("$API_PREFIX$path", method, HttpEntity(body, headers), String::class.java)
        val text = response.body
        val json = text?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        return Reply(response.statusCode.value(), text, json ?: mapper.createObjectNode())
    }

    fun get(user: User, path: String): Reply = call(user, HttpMethod.GET, path)

    fun post(user: User, path: String, body: Any? = null, key: String? = null): Reply =
        call(user, HttpMethod.POST, path, body, key)

    fun put(user: User, path: String, body: Any? = null): Reply = call(user, HttpMethod.PUT, path, body)

    fun patch(user: User, path: String, body: Any? = null): Reply = call(user, HttpMethod.PATCH, path, body)

    fun delete(user: User, path: String): Reply = call(user, HttpMethod.DELETE, path)

    fun ok(reply: Reply): JsonNode {
        withClue("HTTP ${reply.status} ${reply.body}") { reply.status / STATUS_CLASS shouldBe SUCCESS_CLASS }
        return reply.json
    }

    fun shouldFail(reply: Reply, status: HttpStatus, errorCode: String? = null) {
        withClue("HTTP ${reply.status} ${reply.body}") {
            reply.status shouldBe status.value()
            if (errorCode != null) reply.errorCode shouldBe errorCode
        }
    }

    /** 10:00 KST [daysAhead] days from today: a party and a plan made for the same day share it exactly. */
    fun startOf(daysAhead: Long): Instant =
        LocalDate.now(KST).plusDays(daysAhead).atTime(START_HOUR, 0).atZone(KST).toInstant()

    fun partyBody(
        name: String = PARTY_NAME,
        daysAhead: Long = DEFAULT_DAYS_AHEAD,
        planUuid: UUID? = null,
    ): Map<String, Any?> {
        val start = startOf(daysAhead)
        return mapOf(
            "name" to name, "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(TRIP_LENGTH).toString(), "location" to LOCATION,
            "planUuid" to planUuid?.toString(),
        )
    }

    fun createParty(
        host: User,
        name: String = PARTY_NAME,
        daysAhead: Long = DEFAULT_DAYS_AHEAD,
        planUuid: UUID? = null,
    ): JsonNode = ok(post(host, "/parties", partyBody(name, daysAhead, planUuid)))

    fun newCompanion(
        host: User,
        name: String = PARTY_NAME,
        daysAhead: Long = DEFAULT_DAYS_AHEAD,
        planUuid: UUID? = null,
    ): UUID = uuidOf(createParty(host, name, daysAhead, planUuid), "uuid")

    /** A personal plan with one marker on its first day, ready to be copied into a companion. */
    fun personalPlan(owner: User, daysAhead: Long = DEFAULT_DAYS_AHEAD): UUID {
        val start = startOf(daysAhead)
        val marker = mapOf(
            "lat" to LAT, "lng" to LNG, "date" to start.toString(), "dayNum" to 1, "idx" to 0,
            "place" to "장소", "memo" to null,
        )
        val body = mapOf(
            "title" to "계획", "itinStart" to start.toString(), "itinFinish" to start.plus(TRIP_LENGTH).toString(),
            "location" to LOCATION, "centerLat" to LAT, "centerLng" to LNG, "memo" to null,
            "markers" to listOf(marker),
        )
        return uuidOf(ok(post(owner, "/plans", body)), "uuid")
    }

    fun postBody(partyUuid: UUID, title: String = POST_TITLE, isPlanPublic: Boolean? = null): Map<String, Any?> {
        preference(PreferenceType.GENDER, Gender.M.name)
        return mapOf(
            "partyUuid" to partyUuid.toString(), "title" to title, "content" to POST_CONTENT, "isInstant" to false,
            "companionSpec" to mapOf("gender" to listOf(Gender.M.name)), "isPlanPublic" to isPlanPublic,
        )
    }

    fun publish(
        host: User,
        partyUuid: UUID,
        title: String = POST_TITLE,
        isPlanPublic: Boolean? = null,
        key: String? = null,
    ): Reply = post(host, "/posts", postBody(partyUuid, title, isPlanPublic), key)

    fun editBody(): Map<String, Any?> = mapOf(
        "title" to "수정", "content" to "수정 내용", "isInstant" to false, "companionSpec" to null, "isPlanPublic" to null,
    )

    fun requestJoin(applicant: User, partyUuid: UUID): Reply =
        post(applicant, "/parties/$partyUuid/join-requests", mapOf("applicationNote" to "같이 가요"))

    fun approve(host: User, partyUuid: UUID, applicant: User): Reply =
        post(host, "/parties/$partyUuid/join-requests/${applicant.uuid}/approve")

    fun join(host: User, partyUuid: UUID, member: User) {
        ok(requestJoin(member, partyUuid))
        ok(approve(host, partyUuid, member))
    }

    fun complete(host: User, partyUuid: UUID) {
        ok(post(host, "/parties/$partyUuid/complete"))
    }

    fun uuidOf(node: JsonNode, field: String): UUID = UUID.fromString(node.path(field).asText())

    fun items(page: JsonNode): List<JsonNode> = page.path("content").toList()

    fun total(page: JsonNode): Long =
        (page.get("totalElements") ?: page.path("page").path("totalElements")).asLong()

    fun texts(nodes: List<JsonNode>, field: String): List<String> = nodes.map { it.path(field).asText() }

    fun instant(node: JsonNode, field: String): Instant = Instant.parse(node.path(field).asText())

    fun postRow(partyUuid: UUID): PostRow? = jdbc.query(
        "SELECT id, uuid, hidden, content, author_id FROM post WHERE legacy_party_uuid = ?",
        { rs, _ ->
            PostRow(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getBoolean(3), rs.getString(4), rs.getLong(5))
        },
        partyUuid.toString(),
    ).singleOrNull()

    fun count(sql: String, arg: Any): Long = jdbc.queryForObject(sql, Long::class.java, arg) ?: 0L

    /** Seconds since the epoch of a stored timestamp, read in SQL so the JVM time zone plays no part. */
    fun epochOf(sql: String, arg: Any): BigDecimal =
        jdbc.queryForObject(sql, BigDecimal::class.java, arg) ?: error("no value for $arg")

    fun epochOf(instant: Instant): BigDecimal =
        BigDecimal.valueOf(instant.epochSecond).add(BigDecimal.valueOf(instant.nano.toLong(), NANO_SCALE))

    fun sameInstant(stored: BigDecimal, shown: Instant): Boolean = (stored - epochOf(shown)).abs() < MAX_DRIFT

    fun outbox(user: User): List<OutboxRow> = jdbc.query(
        """SELECT o.type, o.data_json, o.dedup_key FROM notification_outbox o
           JOIN user u ON u.id = o.user_id WHERE u.uuid = ? ORDER BY o.id""",
        { rs, _ -> OutboxRow(rs.getString(1), mapper.readTree(rs.getString(2)), rs.getString(3)) },
        user.uuid.toString(),
    )

    private fun preference(type: PreferenceType, name: String): Preference =
        preferences.findAllByTypeAndNameIn(type, listOf(name)).firstOrNull()
            ?: preferences.save(Preference(type, name))

    companion object {
        const val PARTY_NAME = "파티"
        const val POST_TITLE = "모집글"
        const val POST_CONTENT = "같이 여행해요"
        const val LOCATION = "Seoul"
        const val CAPACITY = 4
        const val DEFAULT_DAYS_AHEAD = 2L
        const val BIG_PAGE = 500
        private const val API_PREFIX = "/api/v1"
        private const val IDEMPOTENCY_HEADER = "Idempotency-Key"
        private const val NICKNAME_LENGTH = 10
        private const val START_HOUR = 10
        private const val LAT = 37.5
        private const val LNG = 127.0
        private const val STATUS_CLASS = 100
        private const val SUCCESS_CLASS = 2
        private const val NANO_SCALE = 9
        private val TRIP_LENGTH: Duration = Duration.ofDays(2)
        private val MAX_DRIFT: BigDecimal = BigDecimal("0.001")
        private val KST: ZoneId = ZoneId.of("Asia/Seoul")
        private val REQUIRED_PREFERENCES = listOf(
            PreferenceType.GENDER to Gender.M.name,
            PreferenceType.AGE to Age.TWENTY.name,
            PreferenceType.PERSONALITY to Personality.INTROVERTED.name,
        )
    }
}
