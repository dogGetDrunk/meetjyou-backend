package com.dogGetDrunk.meetjyou.acceptance.lounge.support

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Diet
import com.dogGetDrunk.meetjyou.preference.Etc
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.TravelStyle
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import java.net.URI
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// Own in-memory database: totals and whole-list walks must not see the posts of other specs. The same
// annotations on every lounge spec let Spring cache one context for all of them.
const val LOUNGE_ACCEPTANCE_H2_URL =
    "jdbc:h2:mem:lounge_acceptance;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

/** What a post is written with. [wants] is the companion spec by field name; null leaves the spec out. */
data class Draft(
    val title: String = "동행 구함",
    val content: String = "같이 가실 분",
    val location: String = "바다",
    val regionCode: String? = null,
    val isInstant: Boolean = false,
    val wants: Map<String, List<String>>? = null,
    val start: Instant? = null,
)

data class Listing(val uuid: String, val host: User, val start: Instant)

/** The posts of one test by label, so an answer reads as labels and other tests' posts drop out. */
class Shelf(private val lounge: Lounge, private val listings: Map<String, Listing>) {
    private val labels = listings.entries.associate { (label, listing) -> listing.uuid to label }

    operator fun get(label: String): Listing = listings.getValue(label)

    /** The labels of this shelf's posts in the order `GET /posts` lists them. */
    fun shown(vararg params: Pair<String, String>): List<String> =
        lounge.walk(params.toList()).mapNotNull { labels[it] }

    fun named(uuids: List<String>): List<String> = uuids.map { labels[it] ?: OTHER }

    companion object {
        const val OTHER = "다른 테스트의 글"
    }
}

/**
 * The lounge list over HTTP. Preference values are plain strings, so these specs compile before the new
 * values exist. SQL only sets what no route can: a creation time and a start date in the past.
 */
class Lounge(context: ApplicationContext) {
    val api = LegacyApi(context)
    private val rest = context.getBean(TestRestTemplate::class.java)
    private val mapper = context.getBean(ObjectMapper::class.java)
    private val preferences = context.getBean(PreferenceRepository::class.java)
    private val port = context.environment.getRequiredProperty("local.server.port").toInt()
    private val reader: User by lazy { api.user() }

    init {
        // The H2 schema comes from the entities, so the rows Flyway seeds are missing.
        PREFERENCES.forEach { (type, names) ->
            val stored = preferences.findAllByTypeAndNameIn(type, names).map { it.name }
            preferences.saveAll((names - stored.toSet()).map { Preference(type, it) })
        }
    }

    /** Eight random letters: a keyword only the posts of one test hold. */
    fun tag(): String = List(TAG_LENGTH) { LETTERS.random() }.joinToString("")

    fun shelf(vararg drafts: Pair<String, Draft>): Shelf = Shelf(this, drafts.toMap().mapValues { write(it.value) })

    fun write(draft: Draft = Draft(), host: User = api.user()): Listing {
        val start = draft.start ?: api.startOf(DEFAULT_DAYS_AHEAD)
        val made = api.ok(api.post(host, "/posts", createBody(draft, start)))
        return Listing(made.path("uuid").asText(), host, start)
    }

    private fun createBody(draft: Draft, start: Instant): Map<String, Any?> = mapOf(
        "title" to draft.title, "content" to draft.content, "isInstant" to draft.isInstant,
        "companionSpec" to draft.wants,
        "companion" to mapOf(
            "capacity" to CAPACITY, "itinStart" to start.toString(),
            "itinFinish" to start.plus(TRIP_LENGTH).toString(),
            "location" to draft.location, "regionCode" to draft.regionCode,
        ),
    )

    fun send(
        method: HttpMethod,
        path: String,
        token: String?,
        body: Any? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        if (token != null) headers.setBearerAuth(token)
        extraHeaders.forEach { (name, value) -> headers.set(name, value) }
        // A ready URI: a string would go through template expansion and encode `%` a second time.
        val uri = URI.create("http://localhost:$port/api/v1$path")
        return rest.exchange(uri, method, HttpEntity(body, headers), String::class.java)
    }

    fun reply(response: ResponseEntity<String>): Reply {
        val text = response.body
        val json = text?.takeIf { it.isNotBlank() }?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        return Reply(response.statusCode.value(), text, json ?: mapper.createObjectNode())
    }

    fun list(params: List<Pair<String, String>>, token: String? = api.token(reader)): Reply {
        val query = params.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }
        return reply(send(HttpMethod.GET, if (query.isEmpty()) "/posts" else "/posts?$query", token))
    }

    fun page(params: List<Pair<String, String>>, number: Int, size: Int): JsonNode =
        api.ok(list(params + listOf("page" to "$number", "size" to "$size")))

    fun uuids(page: JsonNode): List<String> = api.texts(api.items(page), "uuid")

    /** The uuids of every page, one after another. */
    fun walk(params: List<Pair<String, String>>, size: Int = LegacyApi.BIG_PAGE): List<String> {
        val seen = mutableListOf<String>()
        var number = 0
        do {
            check(number < MAX_PAGES) { "the list does not end: $params" }
            val uuids = uuids(page(params, number, size))
            seen += uuids
            number++
        } while (uuids.size == size)
        return seen
    }

    fun detail(listing: Listing): JsonNode = api.ok(api.get(listing.host, "/posts/${listing.uuid}"))

    /** Opens the post as [times] different users, since one user counts once per ten minutes. */
    fun view(listing: Listing, times: Int) {
        repeat(times) { api.ok(api.get(api.user(), "/posts/${listing.uuid}")) }
    }

    fun join(listing: Listing): User {
        val member = api.user()
        val requests = "/posts/${listing.uuid}/join-requests"
        api.ok(api.post(member, requests, mapOf("applicationNote" to "같이 가요")))
        api.ok(api.post(listing.host, "$requests/${member.uuid}/approve"))
        return member
    }

    fun leave(listing: Listing, member: User) {
        api.ok(api.post(member, "/posts/${listing.uuid}/leave"))
    }

    fun setStatus(listing: Listing, status: String) {
        api.ok(api.patch(listing.host, "/posts/${listing.uuid}/status", mapOf("status" to status)))
    }

    /** Moves the trip from the start it was written with; call it once per post. */
    fun moveStart(listing: Listing, start: Instant) {
        val seconds = Duration.between(listing.start, start).seconds
        api.jdbc.update(
            "UPDATE post SET itin_start = DATEADD(SECOND, $seconds, itin_start), " +
                "itin_finish = DATEADD(SECOND, $seconds, itin_finish) WHERE uuid = ?",
            listing.uuid,
        )
    }

    fun setCreatedAt(listing: Listing, time: String) {
        api.jdbc.update("UPDATE post SET created_at = ? WHERE uuid = ?", time, listing.uuid)
    }

    fun kstMidnight(daysAhead: Long): Instant = today().plusDays(daysAhead).atStartOfDay(KST).toInstant()

    /** Runs a story that depends on today's date once more if midnight in Korea passed during it. */
    fun onOneKstDay(story: () -> Unit) {
        val day = today()
        val failure = runCatching(story).exceptionOrNull() ?: return
        if (day == today()) throw failure
        story()
    }

    private fun today(): LocalDate = LocalDate.now(KST)

    companion object {
        const val OTHER_DIET = "OTHER"
        const val NOT_SMOKE = "NOT_SMOKE"
        const val COMPLETED = "RECRUITMENT_COMPLETED"
        const val RECRUITING = "RECRUITING"
        const val DEFAULT_DAYS_AHEAD = 2L
        private const val CAPACITY = 4
        private const val TAG_LENGTH = 8
        private const val MAX_PAGES = 1000
        private val LETTERS = 'a'..'z'
        private val TRIP_LENGTH: Duration = Duration.ofDays(2)
        private val KST: ZoneId = ZoneId.of("Asia/Seoul")
        private val PREFERENCES: Map<PreferenceType, Set<String>> = mapOf(
            PreferenceType.GENDER to Gender.entries.map { it.name }.toSet(),
            PreferenceType.AGE to Age.entries.map { it.name }.toSet(),
            PreferenceType.PERSONALITY to Personality.entries.map { it.name }.toSet(),
            PreferenceType.TRAVEL_STYLE to TravelStyle.entries.map { it.name }.toSet(),
            PreferenceType.DIET to Diet.entries.map { it.name }.toSet() + OTHER_DIET,
            PreferenceType.ETC to Etc.entries.map { it.name }.toSet() + NOT_SMOKE,
        )
    }
}
