package com.dogGetDrunk.meetjyou.acceptance.companionapi.support

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.springframework.context.ApplicationContext
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** The two route families of one companion: the old app's party routes and the new post routes. */
enum class RouteFamily {
    OLD,
    NEW,
    ;

    fun of(scene: Scene): String = if (this == OLD) "/parties/${scene.party}" else "/posts/${scene.post}"
}

/** One companion as both apps name it: [party] is the old party uuid, [post] the post uuid. */
data class Scene(val host: User, val party: UUID, val post: UUID, val postId: Long)

/** What a caller learns from an answer besides its body. */
data class Answer(val status: Int, val errorCode: String?)

data class Push(val type: String, val title: String, val body: String, val data: JsonNode, val dedupKey: String)

/**
 * Companions built for the post-based API specs. They are set up through the old routes, so a broken
 * new route fails its own case and not the setup of every other one.
 */
class CompanionScenes(private val context: ApplicationContext) {
    val api = LegacyApi(context)
    private val mapper = context.getBean(ObjectMapper::class.java)

    val port: Int get() = context.environment.getRequiredProperty("local.server.port").toInt()

    fun draft(
        host: User = api.user(),
        planUuid: UUID? = null,
        capacity: Int = LegacyApi.CAPACITY,
        daysAhead: Long = LegacyApi.DEFAULT_DAYS_AHEAD,
    ): Scene {
        val body = api.partyBody(daysAhead = daysAhead, planUuid = planUuid) + ("capacity" to capacity)
        return sceneOf(host, api.uuidOf(api.ok(api.post(host, "/parties", body)), "uuid"))
    }

    fun publish(draft: Scene, title: String = TITLE, isPlanPublic: Boolean? = null): Scene {
        api.ok(api.publish(draft.host, draft.party, title, isPlanPublic))
        return sceneOf(draft.host, draft.party)
    }

    fun listed(
        host: User = api.user(),
        planUuid: UUID? = null,
        isPlanPublic: Boolean? = null,
        capacity: Int = LegacyApi.CAPACITY,
    ): Scene = publish(draft(host, planUuid, capacity), isPlanPublic = isPlanPublic)

    /** A companion made by the one-request create. */
    fun created(host: User = api.user(), planUuid: UUID? = null, isPlanPublic: Boolean? = null): Scene {
        val body = createBody(companionPart(planUuid), isPlanPublic = isPlanPublic)
        val made = api.ok(api.post(host, "/posts", body))
        return sceneOf(host, api.uuidOf(made.path("chatRoom"), "partyUuid"))
    }

    fun sceneOf(host: User, party: UUID): Scene {
        val row = api.postRow(party) ?: error("no post row for $party")
        return Scene(host, party, row.uuid, row.id)
    }

    fun companionPart(planUuid: UUID? = null, daysAhead: Long = LegacyApi.DEFAULT_DAYS_AHEAD): Map<String, Any?> =
        api.partyBody(daysAhead = daysAhead, planUuid = planUuid) - "name"

    fun createBody(
        companion: Map<String, Any?>,
        title: String = TITLE,
        isPlanPublic: Boolean? = null,
    ): Map<String, Any?> =
        (api.postBody(UUID.randomUUID(), title, isPlanPublic) - "partyUuid") + ("companion" to companion)

    fun create(host: User, companion: Map<String, Any?>, key: String? = null): Reply =
        api.post(host, "/posts", createBody(companion), key)

    fun member(scene: Scene): User {
        val user = api.user()
        api.join(scene.host, scene.party, user)
        return user
    }

    fun applicant(scene: Scene): User {
        val user = api.user()
        api.ok(api.requestJoin(user, scene.party))
        return user
    }

    fun marker(place: String, date: Instant, dayNum: Int): Map<String, Any?> = mapOf(
        "lat" to LAT, "lng" to LNG, "date" to date.toString(), "dayNum" to dayNum, "idx" to 0,
        "place" to place, "memo" to null,
    )

    /**
     * A personal plan one day longer than the default trip on both sides, with markers on the last
     * second before the trip, its first and last second, and the first second after it (KST days).
     */
    fun widePlan(owner: User): UUID {
        val firstMidnight = api.startOf(LegacyApi.DEFAULT_DAYS_AHEAD).minus(START_OF_DAY)
        val afterLastDay = firstMidnight.plus(TRIP_DAYS)
        val markers = listOf(
            marker("전날 자정 전", firstMidnight.minusSeconds(1), 1), marker(FIRST_PLACE, firstMidnight, 2),
            marker(LAST_PLACE, afterLastDay.minusSeconds(1), 4), marker("다음날 0시", afterLastDay, 5),
        )
        val body = mapOf(
            "title" to WIDE_PLAN_TITLE, "itinStart" to api.startOf(1).toString(),
            "itinFinish" to api.startOf(5).toString(), "location" to LegacyApi.LOCATION,
            "centerLat" to LAT, "centerLng" to LNG, "memo" to null, "markers" to markers,
        )
        return api.uuidOf(api.ok(api.post(owner, "/plans", body)), "uuid")
    }

    fun request(family: RouteFamily, scene: Scene, user: User): Reply =
        api.post(user, "${family.of(scene)}/join-requests", mapOf("applicationNote" to NOTE))

    fun cancel(family: RouteFamily, scene: Scene, user: User): Reply =
        api.delete(user, "${family.of(scene)}/join-requests/me")

    fun decide(
        family: RouteFamily, scene: Scene, applicant: User, verdict: String, by: User = scene.host,
    ): Reply = api.post(by, "${family.of(scene)}/join-requests/${applicant.uuid}/$verdict")

    fun pending(family: RouteFamily, scene: Scene, by: User = scene.host): Reply =
        api.get(by, "${family.of(scene)}/join-requests")

    fun members(family: RouteFamily, scene: Scene, by: User = scene.host): Reply =
        api.get(by, "${family.of(scene)}/members")

    fun ban(family: RouteFamily, scene: Scene, target: User, by: User = scene.host): Reply =
        api.post(by, "${family.of(scene)}/members/${target.uuid}/ban")

    fun leave(family: RouteFamily, scene: Scene, user: User): Reply = api.post(user, "${family.of(scene)}/leave")

    fun complete(family: RouteFamily, scene: Scene, by: User = scene.host): Reply =
        api.post(by, "${family.of(scene)}/complete")

    fun answer(reply: Reply): Answer = Answer(reply.status, reply.errorCode)

    /** Runs one story on two equal companions, through the new and then the old routes. */
    fun <T> onBoth(story: (RouteFamily) -> T): T {
        val seen = story(RouteFamily.NEW)
        val expected = story(RouteFamily.OLD)
        withClue("new routes against the old routes") { seen shouldBe expected }
        return seen
    }

    /** The post as its host sees it, without the view counter that reading it moves. */
    fun shown(scene: Scene): JsonNode {
        val post = api.ok(api.get(scene.host, "/posts/${scene.post}")) as ObjectNode
        post.remove("views")
        return post
    }

    fun planSeen(scene: Scene): JsonNode? =
        api.get(scene.host, "/parties/${scene.party}/plan").takeIf { it.status == OK }?.json

    fun places(plan: JsonNode?): List<String> = api.texts(plan?.path("markers")?.toList().orEmpty(), "place")

    fun childRows(postId: Long): Map<String, Long> =
        CHILD_TABLES.associateWith { api.count("SELECT COUNT(*) FROM $it WHERE post_id = ?", postId) }

    /** Everything a refused request must leave alone. View rows are out: reading the post adds them. */
    fun snapshot(scene: Scene): List<String> {
        val rows = childRows(scene.postId).filterKeys { !it.startsWith("post_view") }
        return listOf(shown(scene).toString(), planSeen(scene).toString(), rows.toString())
    }

    fun room(scene: Scene): String = api.ok(api.get(scene.host, "/chat/rooms")).path("rooms")
        .single { it.path("partyUuid").asText() == scene.party.toString() }.path("roomUuid").asText()

    fun roomId(scene: Scene): Long = api.count("SELECT room_id FROM chat_room WHERE post_id = ?", scene.postId)

    fun progress(scene: Scene): String = api.items(api.ok(api.get(scene.host, "/users/me/parties")))
        .single { it.path("partyUuid").asText() == scene.party.toString() }.path("progressStatus").asText()

    fun applicationStatus(user: User, scene: Scene): String? =
        api.items(api.ok(api.get(user, "/users/me/applications")))
            .firstOrNull { it.path("partyUuid").asText() == scene.party.toString() }?.path("status")?.asText()

    fun pushes(user: User): List<Push> = api.jdbc.query(
        """SELECT o.type, o.title, o.body, o.data_json, o.dedup_key FROM notification_outbox o
           JOIN user u ON u.id = o.user_id WHERE u.uuid = ? ORDER BY o.id""",
        { rs, _ ->
            Push(
                rs.getString(1), rs.getString(2).orEmpty(), rs.getString(3).orEmpty(),
                mapper.readTree(rs.getString(4)), rs.getString(5).orEmpty(),
            )
        },
        user.uuid.toString(),
    )

    fun pushes(user: User, type: String): List<Push> = pushes(user).filter { it.type == type }

    fun keys(node: JsonNode): Set<String> = node.fieldNames().asSequence().toSet()

    /** Every key at any depth, except inside region and place objects, which name themselves. */
    fun keysIn(node: JsonNode): Set<String> {
        if (node.isArray) return node.flatMap { keysIn(it) }.toSet()
        val own = keys(node)
        return own + own.filterNot { it in PLACE_OBJECTS }.flatMap { keysIn(node.path(it)) }
    }

    /** A new route's answer names the companion by its post only. */
    fun shouldSpeakPost(reply: Reply, scene: Scene) {
        withClue(reply.body) {
            (keysIn(reply.json) intersect OLD_KEYS).shouldBeEmpty()
            reply.body.orEmpty() shouldNotContain scene.party.toString()
        }
    }

    companion object {
        const val TITLE = "제주 한 바퀴"
        const val NOTE = "같이 가요"
        const val APPROVE = "approve"
        const val REJECT = "reject"
        const val WIDE_PLAN_TITLE = "넓은 계획"
        const val FIRST_PLACE = "첫날 0시"
        const val LAST_PLACE = "끝날 자정 전"
        const val POLICY_VIOLATION = 1008
        private const val OK = 200
        private const val LAT = 37.5
        private const val LNG = 127.0
        private val START_OF_DAY: Duration = Duration.ofHours(10)
        private val TRIP_DAYS: Duration = Duration.ofDays(3)
        private val PLACE_OBJECTS = setOf("region", "place", "placeDetail")
        private val OLD_KEYS = setOf("partyUuid", "partyName", "name", "imageState")
        private val CHILD_TABLES = listOf(
            "companion_member", "companion_application", "companion_plan", "chat_room", "comp_preference",
            "post_view_logs", "post_view_counts",
        )
    }
}
