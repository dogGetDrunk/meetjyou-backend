package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.FIRST_PLACE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.LAST_PLACE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * POST /posts with a `companion` object makes the whole companion in one request (AC1), refuses what
 * POST /parties refuses and leaves nothing behind (AC2), and replays by Idempotency-Key (AC3).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class OneRequestCreateAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private class Bad(
        val name: String,
        val status: HttpStatus,
        val change: (CompanionScenes) -> Map<String, Any?>,
    )

    init {
        extensions(SpringExtension())

        given("AC1 partyUuid 없이 동행 정보와 글을 담은 POST /posts") {
            then("AC1 공개된 모집글 하나가 라운지 목록과 상세에 보이고 알림은 없다") { listsPost() }
            then("AC1 요청자 혼자 HOST로 가입해 있고 채팅방이 하나다") { hostAndRoom() }
            then("AC1 계획서 사본은 일정 첫날 0시부터 끝날 자정 전까지의 장소만 담는다") { planIsCut() }
            then("AC1 응답 칸이 옛 두 단계 생성의 응답과 같고 옛 키가 남아 있다") { sameResponseShape() }
            then("AC1 계획서 없이도 만들어지고 계획서는 404다") { withoutPlan() }
            then("AC1 정원 최솟값 1로 만들어진다") { accepts("capacity", 1) }
            then("AC1 정원 최댓값 10으로 만들어진다") { accepts("capacity", 10) }
            then("AC1 지금 시작하는 일정으로 만들어진다") { accepts("itinStart", Instant.now().toString()) }
        }
        given("AC2 옛 POST /parties가 거절하는 동행 정보") {
            INVALID.forEach { bad ->
                then("AC2 ${bad.name}: 옛 경로와 같은 ${bad.status.value()} 오류이고 아무 행도 없다") { refused(bad) }
            }
            REQUIRED_FIELDS.forEach { field ->
                then("AC2 companion에 $field 칸이 없으면 400이고 아무 행도 없다") { missingField(field) }
            }
            then("AC2 거절된 요청은 멱등 키도 남기지 않아 같은 키로 고쳐 보내면 만들어진다") { refusalKeepsKeyFree() }
        }
        given("AC2 partyUuid와 companion의 짝") {
            then("AC2 둘 다 없으면 400 INVALID_INPUT_VALUE이고 아무 행도 없다") { neitherSource() }
            then("AC2 둘 다 있으면 400이고 초안은 숨은 채로 남는다") { bothSources() }
        }
        given("AC3 Idempotency-Key를 붙인 한 번 생성") {
            then("AC3 같은 키와 같은 본문을 두 번 보내면 같은 모집글이고 동행은 하나다") { replays() }
            then("AC3 같은 키에 제목이 다르면 409이고 동행은 하나다") { conflicts(title = "다른 제목") }
            then("AC3 같은 키에 companion 안의 정원이 다르면 409이고 동행은 하나다") { conflicts(capacity = 5) }
            then("AC3 키가 없으면 두 번 보낸 만큼 만들어진다") { withoutKey() }
            then("AC3 키 255자는 받고 256자는 400이다") { keyLength() }
        }
    }

    private fun postsOf(host: User): Long = api.count("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id)

    private fun nothingMade(host: User) {
        postsOf(host) shouldBe 0L
        api.count("SELECT COUNT(*) FROM companion_member WHERE user_id = ?", host.id) shouldBe 0L
        api.ok(api.get(host, "/chat/rooms")).path("rooms").toList().shouldBeEmpty()
    }

    private fun listsPost() {
        val host = api.user()
        val reply = scenes.create(host, scenes.companionPart())

        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
        val post = reply.json.path("uuid").asText()
        val lounge = api.items(api.ok(api.get(api.user(), "/posts?size=${LegacyApi.BIG_PAGE}")))
        api.texts(lounge, "uuid") shouldContain post
        val shown = api.ok(api.get(api.user(), "/posts/$post"))
        shown.path("title").asText() shouldBe TITLE
        shown.path("joined").asInt() shouldBe 1
        shown.path("capacity").asInt() shouldBe LegacyApi.CAPACITY
        shown.path("location").asText() shouldBe LegacyApi.LOCATION
        shown.path("postStatus").asText() shouldBe "RECRUITING"
        shown.path("authorUuid").asText() shouldBe host.uuid.toString()
        api.instant(shown, "itinStart") shouldBe api.startOf(LegacyApi.DEFAULT_DAYS_AHEAD)
        postsOf(host) shouldBe 1L
        scenes.pushes(host).shouldBeEmpty()
    }

    private fun hostAndRoom() {
        val scene = scenes.created()

        val members = api.ok(api.get(scene.host, "/parties/${scene.party}/members")).toList()
        api.texts(members, "userUuid") shouldBe listOf(scene.host.uuid.toString())
        api.texts(members, "role") shouldBe listOf("HOST")
        val rooms = api.ok(api.get(scene.host, "/chat/rooms")).path("rooms").toList()
        api.texts(rooms, "partyUuid") shouldBe listOf(scene.party.toString())
    }

    private fun planIsCut() {
        val host = api.user()
        val source = scenes.widePlan(host)

        val scene = scenes.created(host, planUuid = source, isPlanPublic = true)

        val copy = scenes.planSeen(scene) ?: error("the companion has no plan")
        copy.path("uuid").asText() shouldNotBe source.toString()
        scenes.places(copy) shouldBe listOf(FIRST_PLACE, LAST_PLACE)
        copy.path("markers").map { it.path("dayNum").asInt() } shouldBe listOf(1, 3)
        scenes.places(api.ok(api.get(host, "/plans/$source"))).size shouldBe 4
        val seen = api.ok(api.get(api.user(), "/posts/${scene.post}"))
        seen.path("planUuid").asText() shouldBe copy.path("uuid").asText()
        seen.path("isPlanPublic").asBoolean() shouldBe true
    }

    private fun sameResponseShape() {
        val host = api.user()
        val plan = api.personalPlan(host)
        val body = scenes.createBody(scenes.companionPart(plan), isPlanPublic = true)

        val one = api.ok(api.post(host, "/posts", body))
        val two = api.ok(api.publish(host, api.newCompanion(host, planUuid = plan), TITLE, isPlanPublic = true))

        scenes.keys(one) shouldBe scenes.keys(two)
        scenes.keysIn(one) shouldBe scenes.keysIn(two)
        one.path("partyName").asText() shouldBe TITLE
        val party = api.uuidOf(one.path("chatRoom"), "partyUuid")
        api.postRow(party)?.uuid.toString() shouldBe one.path("uuid").asText()
        party.toString() shouldNotBe one.path("uuid").asText()
    }

    private fun withoutPlan() {
        val scene = scenes.created()

        scenes.shown(scene).path("planUuid").isNull shouldBe true
        api.get(scene.host, "/parties/${scene.party}/plan").status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun accepts(field: String, value: Any) {
        val reply = scenes.create(api.user(), scenes.companionPart() + (field to value))
        withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
    }

    private fun refused(bad: Bad) {
        val host = api.user()
        val change = bad.change(scenes)

        val old = api.post(host, "/parties", api.partyBody() + change)
        val new = scenes.create(host, scenes.companionPart() + change)

        withClue("old ${old.body}") { old.status shouldBe bad.status.value() }
        withClue("new ${new.body}") { scenes.answer(new) shouldBe scenes.answer(old) }
        nothingMade(host)
    }

    private fun missingField(field: String) {
        val host = api.user()
        val reply = scenes.create(host, scenes.companionPart() - field)
        withClue(reply.body) { reply.status shouldBe HttpStatus.BAD_REQUEST.value() }
        nothingMade(host)
    }

    private fun refusalKeepsKeyFree() {
        val host = api.user()
        val key = UUID.randomUUID().toString()
        val othersPlan = api.personalPlan(api.user())

        api.shouldFail(scenes.create(host, scenes.companionPart(othersPlan), key), HttpStatus.FORBIDDEN)
        api.ok(scenes.create(host, scenes.companionPart(), key))

        postsOf(host) shouldBe 1L
    }

    private fun neitherSource() {
        val host = api.user()
        val body = scenes.createBody(scenes.companionPart())

        listOf(body - "companion", body + ("companion" to null)).forEach {
            api.shouldFail(api.post(host, "/posts", it), HttpStatus.BAD_REQUEST, INVALID_INPUT)
        }
        nothingMade(host)
    }

    private fun bothSources() {
        val draft = scenes.draft()
        val body = scenes.createBody(scenes.companionPart()) + ("partyUuid" to draft.party.toString())

        api.shouldFail(api.post(draft.host, "/posts", body), HttpStatus.BAD_REQUEST, INVALID_INPUT)

        api.postRow(draft.party)?.hidden shouldBe true
        postsOf(draft.host) shouldBe 1L
    }

    private fun replays() {
        val host = api.user()
        val key = UUID.randomUUID().toString()
        val part = scenes.companionPart()

        val first = api.ok(scenes.create(host, part, key)).path("uuid").asText()
        val second = api.ok(scenes.create(host, part, key)).path("uuid").asText()

        second shouldBe first
        postsOf(host) shouldBe 1L
        api.ok(api.get(host, "/chat/rooms")).path("rooms").size() shouldBe 1
    }

    private fun conflicts(title: String = TITLE, capacity: Int = LegacyApi.CAPACITY) {
        val host = api.user()
        val key = UUID.randomUUID().toString()
        val part = scenes.companionPart()
        api.ok(scenes.create(host, part, key))

        val other = scenes.createBody(part + ("capacity" to capacity), title)
        api.shouldFail(api.post(host, "/posts", other, key), HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED")

        postsOf(host) shouldBe 1L
    }

    private fun withoutKey() {
        val host = api.user()
        val uuids = List(2) { api.ok(scenes.create(host, scenes.companionPart())).path("uuid").asText() }
        uuids.toSet().size shouldBe 2
        postsOf(host) shouldBe 2L
    }

    private fun keyLength() {
        val host = api.user()
        val tooLong = scenes.create(host, scenes.companionPart(), "k".repeat(KEY_MAX + 1))
        api.shouldFail(tooLong, HttpStatus.BAD_REQUEST, INVALID_INPUT)
        nothingMade(host)

        api.ok(scenes.create(host, scenes.companionPart(), "k".repeat(KEY_MAX)))
    }

    private companion object {
        const val INVALID_INPUT = "INVALID_INPUT_VALUE"
        const val KEY_MAX = 255
        val REQUIRED_FIELDS = listOf("capacity", "itinStart", "itinFinish", "location")

        fun ago(duration: Duration): String = Instant.now().minus(duration).toString()

        val INVALID = listOf(
            Bad("정원 11", HttpStatus.BAD_REQUEST) { mapOf("capacity" to 11) },
            Bad("정원 0", HttpStatus.BAD_REQUEST) { mapOf("capacity" to 0) },
            Bad("하루 전 시작", HttpStatus.BAD_REQUEST) { mapOf("itinStart" to ago(Duration.ofDays(1))) },
            Bad("10분 전 시작", HttpStatus.BAD_REQUEST) { mapOf("itinStart" to ago(Duration.ofMinutes(10))) },
            Bad("시작보다 앞선 끝", HttpStatus.BAD_REQUEST) { mapOf("itinFinish" to it.api.startOf(1).toString()) },
            Bad("시작과 같은 끝", HttpStatus.BAD_REQUEST) { mapOf("itinFinish" to it.api.startOf(2).toString()) },
            Bad("빈 여행지", HttpStatus.BAD_REQUEST) { mapOf("location" to " ") },
            Bad("남의 계획서", HttpStatus.FORBIDDEN) {
                mapOf("planUuid" to it.api.personalPlan(it.api.user()).toString())
            },
            Bad("없는 계획서", HttpStatus.NOT_FOUND) { mapOf("planUuid" to UUID.randomUUID().toString()) },
        )
    }
}
