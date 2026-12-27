package com.dogGetDrunk.meetjyou.acceptance.roomlist

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant

/**
 * The chat room list gives the app what it needs to split current and past trips: the post's title, its
 * stored status and its period (AC1, AC4), next to the old fields and order (AC2, AC5), for a fixed number
 * of SQL statements (AC3).
 */
// Same context settings as TravelDestinationApiIntegrationTest on purpose: one cached context, and it
// already counts SQL statements.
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
class ChatRoomListAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** The added fields of one room; a missing one is null, so it fails as a difference. */
    private data class Trip(val title: String?, val status: String?, val start: Instant?, val finish: Instant?)

    private data class OldFields(
        val roomUuid: String?,
        val partyUuid: String?,
        val postUuid: String?,
        val partyName: String?,
        val lastMessage: String?,
        val unreadCount: Long,
    )

    init {
        extensions(SpringExtension())

        given("AC1 모집 중, 모집 마감, 완료 상태의 채팅방에 참여한 사용자") {
            then("AC1 방마다 그 모집글의 제목, 상태, 여행 시작과 끝이 나온다") { showsEachTrip() }
            then("AC1 상태를 바꾸면 목록의 상태도 저장된 값 그대로 따라간다") { followsStatus() }
            then("AC1 모집글의 제목과 기간을 고치면 목록에도 고친 값이 나온다") { followsEdit() }
        }
        given("AC2 참여한 채팅방이 없는 사용자") {
            then("AC2 200과 빈 목록이다") { emptyList() }
        }
        given("AC3 메시지가 있는 방 1개와 4개") {
            then("AC3 목록 조회의 SQL 문 수가 같다") { fixedStatements() }
        }
        given("AC4 모집글을 아직 쓰지 않은 옛 방식 동행의 채팅방") {
            then("AC4 postUuid는 null이고 제목은 partyName과 같으며 상태와 기간이 나온다") { draftRoom() }
            then("AC4 모집글을 쓰면 제목과 partyName이 모집글 제목이 된다") { publishedDraft() }
        }
        given("AC5 메시지가 있는 방과 없는 방에 참여한 사용자") {
            then("AC5 옛 필드의 이름과 값이 그대로다") { keepsOldFields() }
            then("AC5 마지막 메시지가 늦은 방부터이고 메시지 없는 방이 뒤에 온다") { keepsOrder() }
        }
    }

    private fun listed(title: String, daysAhead: Long): Scene =
        scenes.publish(scenes.draft(daysAhead = daysAhead), title)

    private fun joined(member: User, title: String, daysAhead: Long): Scene {
        val scene = listed(title, daysAhead)
        api.join(scene.host, scene.party, member)
        return scene
    }

    private fun setStatus(scene: Scene, status: String) {
        api.ok(api.patch(scene.host, "/posts/${scene.post}/status", mapOf("status" to status)))
    }

    private fun rooms(user: User): List<JsonNode> = api.ok(api.get(user, "/chat/rooms")).path("rooms").toList()

    private fun roomOf(user: User, scene: Scene): JsonNode =
        rooms(user).single { it.path("partyUuid").asText() == scene.party.toString() }

    private fun instantOf(room: JsonNode, field: String): Instant? = room.path(field).textValue()?.let(Instant::parse)

    private fun tripOf(room: JsonNode): Trip = Trip(
        room.path("title").textValue(), room.path("status").textValue(),
        instantOf(room, "itinStart"), instantOf(room, "itinFinish"),
    )

    private fun trip(title: String, status: String, daysAhead: Long): Trip {
        val start = api.startOf(daysAhead)
        return Trip(title, status, start, start.plus(TRIP_LENGTH))
    }

    private fun oldFieldsOf(room: JsonNode): OldFields = OldFields(
        room.path("roomUuid").textValue(), room.path("partyUuid").textValue(), room.path("postUuid").textValue(),
        room.path("partyName").textValue(), room.path("lastMessage").textValue(), room.path("unreadCount").asLong(-1),
    )

    /** The host sends [texts] one after another, each stored before the next. */
    private fun say(scene: Scene, vararg texts: String) {
        val room = scenes.room(scene)
        RoomSocket.connect(scenes.port, room, api.token(scene.host)).use { socket ->
            socket.isAccepted() shouldBe true
            socket.subscribe("/sub/chat/room/$room")
            texts.forEach { text ->
                socket.say(room, text)
                socket.awaitBody { it.path("body").asText() == text }
            }
        }
    }

    private fun showsEachTrip() {
        val member = api.user()
        val open = joined(member, "모집 중 여행", 2)
        val closed = joined(member, "마감된 여행", 3)
        val done = joined(member, "끝난 여행", 4)
        setStatus(closed, CLOSED)
        api.complete(done.host, done.party)

        val shown = rooms(member).associate { it.path("partyUuid").asText() to tripOf(it) }

        shown shouldBe mapOf(
            open.party.toString() to trip("모집 중 여행", RECRUITING, 2),
            closed.party.toString() to trip("마감된 여행", CLOSED, 3),
            done.party.toString() to trip("끝난 여행", COMPLETED, 4),
        )
        tripOf(roomOf(done.host, done)) shouldBe trip("끝난 여행", COMPLETED, 4)
    }

    private fun followsStatus() {
        val scene = listed("상태 여행", 2)

        val seen = listOf(CLOSED, RECRUITING, COMPLETED).map { status ->
            setStatus(scene, status)
            roomOf(scene.host, scene).path("status").textValue()
        }

        seen shouldBe listOf(CLOSED, RECRUITING, COMPLETED)
    }

    private fun followsEdit() {
        val member = api.user()
        val scene = joined(member, "처음 제목", 2)
        val changes = mapOf("title" to "고친 제목", "companion" to scenes.companionPart(daysAhead = 6))

        api.ok(api.put(scene.host, "/posts/${scene.post}", api.editBody() + changes))

        val room = roomOf(member, scene)
        tripOf(room) shouldBe trip("고친 제목", RECRUITING, 6)
        room.path("partyName").textValue() shouldBe "고친 제목"
    }

    private fun emptyList() {
        val reply = api.get(api.user(), "/chat/rooms")

        reply.status shouldBe HttpStatus.OK.value()
        reply.json.path("rooms").isArray shouldBe true
        reply.json.path("rooms").size() shouldBe 0
    }

    private fun memberOf(count: Int): User {
        val member = api.user()
        repeat(count) { index -> say(joined(member, "여행 $index", 2), "안녕하세요") }
        return member
    }

    // The counter covers the whole context, so a scheduled job can add to one run but not to every run.
    private fun statements(user: User, size: Int): Long {
        val factory = context.getBean(EntityManagerFactory::class.java)
        val statistics = factory.unwrap(SessionFactory::class.java).statistics
        return (1..RUNS).minOf {
            val before = statistics.prepareStatementCount
            val shown = rooms(user)
            val used = statistics.prepareStatementCount - before
            shown.map { it.path("title").textValue() }.toSet() shouldBe List(size) { "여행 $it" }.toSet()
            used
        }
    }

    private fun fixedStatements() {
        val one = memberOf(1)
        val many = memberOf(MANY)

        statements(many, MANY) shouldBe statements(one, 1)
    }

    private fun draftRoom() {
        val draft = scenes.draft(daysAhead = 3)
        val member = scenes.member(draft)

        listOf(draft.host, member).map { roomOf(it, draft) }.forEach { room ->
            room.has("postUuid") shouldBe true
            room.path("postUuid").textValue() shouldBe null
            room.path("partyName").textValue() shouldBe LegacyApi.PARTY_NAME
            tripOf(room) shouldBe trip(LegacyApi.PARTY_NAME, RECRUITING, 3)
        }
    }

    private fun publishedDraft() {
        val scene = scenes.publish(scenes.draft(daysAhead = 3), "새 모집글")

        val room = roomOf(scene.host, scene)

        room.path("postUuid").textValue() shouldBe scene.post.toString()
        room.path("partyName").textValue() shouldBe "새 모집글"
        tripOf(room) shouldBe trip("새 모집글", RECRUITING, 3)
    }

    private fun keepsOldFields() {
        val member = api.user()
        val busy = joined(member, "말 많은 방", 2)
        val quiet = joined(member, "조용한 방", 3)
        say(busy, "하나", "둘")

        val busyRoom = roomOf(member, busy)
        val quietRoom = roomOf(member, quiet)

        listOf(busyRoom, quietRoom).forEach { scenes.keys(it) shouldContainAll OLD_KEYS }
        oldFieldsOf(busyRoom) shouldBe OldFields(
            scenes.room(busy), busy.party.toString(), busy.post.toString(), "말 많은 방", "둘", 2,
        )
        oldFieldsOf(quietRoom) shouldBe OldFields(
            scenes.room(quiet), quiet.party.toString(), quiet.post.toString(), "조용한 방", null, 0,
        )
        (instantOf(busyRoom, "lastMessageAt") != null) shouldBe true
        instantOf(quietRoom, "lastMessageAt") shouldBe null
    }

    private fun keepsOrder() {
        val member = api.user()
        val quiet = listOf(joined(member, "조용한 방 1", 2), joined(member, "조용한 방 2", 3))
        val earlier = joined(member, "먼저 말한 방", 4)
        val later = joined(member, "나중에 말한 방", 5)
        say(earlier, "먼저")
        say(later, "나중")
        // A past trip keeps its place: the server gives the status and leaves the split to the app.
        api.complete(later.host, later.party)

        val order = api.texts(rooms(member), "roomUuid")

        val silent = quiet.map { scenes.room(it) }.sortedDescending()
        order shouldBe listOf(scenes.room(later), scenes.room(earlier)) + silent
    }

    private companion object {
        const val RECRUITING = "RECRUITING"
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val COMPLETED = "COMPLETED"
        const val MANY = 4
        const val RUNS = 3
        val TRIP_LENGTH: Duration = Duration.ofDays(2)
        val OLD_KEYS = listOf(
            "roomUuid", "partyUuid", "postUuid", "partyName", "lastMessage", "lastMessageAt", "unreadCount",
        )
    }
}
