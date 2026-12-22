### X-1 test-defect

- `samePlan` and `writesNotice` assert that the new route's notice answer has exactly the keys `postUuid` and `content`.
- AC1 and the goal (mission criterion G9) require the modification time in that same answer. The spec's settled interface is `CompanionNoticeResponse(postUuid, content, noticeUpdatedAt)`, with the key always present. No implementation can meet both.
- Only those two key sets are wrong. They are rewritten under `## Earlier tests`; every other check in the file stays as it was.
- `OldContractAcceptanceTest` stays as it is: AC8 keeps the old route's keys at `partyUuid` and `content`.

## Technique tables

### Equivalence partitions

| Value | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Notice content sent | new text; same text as stored; different text; blank (`null`, empty string, spaces) | longer than 1000 characters | AC1, AC3, AC4, AC5 |
| Route used to write | new `/posts`, old `/parties` | none | AC1, AC7, AC8 |
| Writer | current host | member, stranger | AC1, AC4 |
| Reader of the notice time | host, member | stranger (message history) | AC1, AC2 |
| Companion state | in progress, hidden draft (old route and chat only) | completed (write refused, read allowed) | AC1, AC2, AC4, AC8 |
| Plan copy | present, kept by an edit, replaced, unlinked, never linked | none | AC4, AC6 |
| Room history | no message, latest page, earlier page | none | AC2 |
| Other plan edits | title and destination, markers, post edit keeping the copy | none | AC4 |
| Database | H2 (behavior), MySQL (stored precision) | none | AC9 |

### Boundary values

| Ordered value | Minimum | Maximum | Just outside |
|---|---|---|---|
| Content length | 1 character: time recorded | 1000 characters: time recorded | 0 characters: cleared; 1001 characters: 400, notice and time unchanged |
| Recorded time | not before the request started (cut to microseconds) | not after the answer arrived | covered by the same check |
| Fraction of a second | microsecond digits kept on MySQL | no digit below a microsecond | covered by the same check |

### Decision table: stored notice and the content sent

| Stored notice | `null`, empty or spaces | Same text A | Other text B |
|---|---|---|---|
| None (never written) | stays null, time null | not applicable | text stored, time recorded |
| A with time t | null, time null | A, time t | B, time later than t |
| None (cleared after A) | stays null, time null | A, time later than t | same rule as A |

This table is finite and is tested by representatives, so no case needs a property-based testing tool.

### State transitions

| From | Event | To |
|---|---|---|
| No plan | read message history | 200, time null |
| Plan, no notice | write text | notice with time |
| Plan, no notice | edit title or markers | no notice, time null |
| Notice with time t | edit title or markers, or edit the post keeping the copy | same notice, time t |
| Notice with time t | replace or unlink the plan | no notice, time null |
| Notice with time t | publish the hidden draft | same notice, time t |
| Notice with time t | complete the companion | same notice, time t, still readable |
| Notice with time t | refused write (403, 400, 409) | must not change: same notice, time t |
| Any | save, change or clear the notice | must not happen: `NotificationEvent` or outbox row |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/noticetime/support/NoticeBoard.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.noticetime.support

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.springframework.context.ApplicationContext
import java.time.Instant
import java.util.UUID

/** What a notice answer of the new route says. */
data class NoticeView(val content: String?, val updatedAt: Instant?)

/** Writes a companion's notice and reads its modification time from the notice and the message history. */
class NoticeBoard(context: ApplicationContext) {
    val scenes = CompanionScenes(context)
    val api: LegacyApi get() = scenes.api

    /** A published companion with a plan copy and no notice yet. */
    fun planned(): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host))
    }

    fun write(
        scene: Scene,
        content: String?,
        family: RouteFamily = RouteFamily.NEW,
        by: User = scene.host,
    ): Reply = api.put(by, path(family, scene), mapOf("content" to content))

    /** Writes [content] and returns the time the new route shows for it afterwards. */
    fun written(scene: Scene, content: String, family: RouteFamily = RouteFamily.NEW): Instant {
        api.ok(write(scene, content, family))
        return seen(scene).updatedAt ?: error("no modification time for a written notice")
    }

    fun read(family: RouteFamily, scene: Scene, by: User = scene.host): JsonNode =
        api.ok(api.get(by, path(family, scene)))

    fun seen(scene: Scene, by: User = scene.host): NoticeView = view(read(RouteFamily.NEW, scene, by))

    fun view(answer: JsonNode): NoticeView = NoticeView(answer.path("content").textValue(), timeOf(answer))

    /** The modification time in an answer; the key must be there even when there is no notice. */
    fun timeOf(answer: JsonNode): Instant? {
        withClue("$UPDATED_AT in $answer") { answer.has(UPDATED_AT) shouldBe true }
        val time = answer.path(UPDATED_AT)
        return if (time.isNull) null else Instant.parse(time.asText())
    }

    fun history(scene: Scene, by: User = scene.host, query: String = ""): Reply =
        api.get(by, "/chat/rooms/${scenes.room(scene)}/messages$query")

    fun messages(scene: Scene, by: User = scene.host, query: String = ""): JsonNode =
        api.ok(history(scene, by, query))

    /** Edits the post together with its companion, whose plan becomes [planUuid]. */
    fun relink(scene: Scene, planUuid: UUID?): Reply {
        val body = api.editBody() + ("companion" to scenes.companionPart(planUuid))
        return api.put(scene.host, "/posts/${scene.post}", body)
    }

    fun copyOf(scene: Scene): UUID = api.uuidOf(scenes.planSeen(scene) ?: error("no plan"), "uuid")

    private fun path(family: RouteFamily, scene: Scene): String = "${family.of(scene)}/plan/notice"

    companion object {
        const val UPDATED_AT = "noticeUpdatedAt"
        const val FIRST = "집합은 10시"
        const val SECOND = "집합은 11시"
        val NO_NOTICE = NoticeView(null, null)
        val BLANKS = mapOf("null" to null, "빈 문자열" to "", "공백" to "  ")
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/noticetime/NoticeTimeAcceptanceTest.kt`
Cases: AC1, AC3, AC4, AC5, AC8

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.noticetime

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.BLANKS
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.FIRST
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.NO_NOTICE
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.SECOND
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.UPDATED_AT
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeView
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * The modification time of a companion's notice: recorded when the stored text changes (AC1, AC3), kept
 * when it does not (AC4), gone with the notice (AC5), and recorded for the old route too (AC8).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class NoticeTimeAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val board by lazy { NoticeBoard(context) }
    private val scenes get() = board.scenes
    private val api get() = board.api

    private class Edit(val name: String, val act: (NoticeBoard, Scene) -> Reply)

    private class Refusal(val name: String, val status: HttpStatus, val act: (NoticeBoard, Scene) -> Reply)

    init {
        extensions(SpringExtension())

        given("AC1 호스트가 새 경로로 공지를 저장하면") {
            then("AC1 저장 응답과 멤버, 호스트의 조회에 같은 저장 시각이 있다") { recordsTime() }
            then("AC1 동행을 완료해도 멤버가 같은 시각을 본다") { readableAfterCompletion() }
            LENGTHS.forEach { length ->
                then("AC1 ${length}자 공지에도 시각이 있다") { recordsTimeFor("가".repeat(length)) }
            }
        }
        given("AC3 공지가 있는 동행") {
            then("AC3 다른 내용을 저장하면 시각이 뒤로 바뀐다") { movesForward() }
            then("AC3 전에 썼던 내용으로 되돌려도 시각이 뒤로 바뀐다") { movesForwardWhenReverted() }
        }
        given("AC4 공지 내용이 바뀌지 않는 요청") {
            RouteFamily.entries.forEach { family ->
                then("AC4 $family 경로로 같은 내용을 다시 저장하면 시각이 그대로다") { keepsTimeOnSameText(family) }
            }
            EDITS.forEach { edit ->
                then("AC4 ${edit.name}: 공지와 시각이 그대로다") { keepsTimeOn(edit) }
                then("AC4 ${edit.name}: 공지가 없으면 시각도 계속 없다") { staysWithoutNoticeOn(edit) }
            }
            REFUSALS.forEach { refusal ->
                then("AC4 ${refusal.name}: ${refusal.status.value()}이고 공지와 시각이 그대로다") {
                    keepsTimeWhenRefused(refusal)
                }
            }
        }
        BLANKS.forEach { (name, blank) ->
            given("AC5 공지 자리에 $name 저장") {
                then("AC5 $name: 있던 공지의 내용과 시각이 모두 null이 된다") { clears(blank) }
                then("AC5 $name: 공지가 없던 동행은 내용과 시각이 모두 null로 남는다") { staysEmpty(blank) }
            }
        }
        given("AC5 비운 공지") {
            then("AC5 비우기 전과 같은 내용을 다시 써도 새 시각이 생긴다") { recordsTimeAfterClearing() }
        }
        given("AC8 옛 경로의 공지") {
            then("AC8 저장과 조회 응답의 키가 그대로다") { oldKeys() }
            then("AC8 옛 경로로 저장해도 새 경로에 저장 시각이 보인다") { oldRouteRecordsTime() }
            then("AC8 옛 경로로 내용을 바꾸면 시각이 뒤로 바뀐다") { oldRouteMovesForward() }
            then("AC8 옛 경로로 비우면 내용과 시각이 모두 null이 된다") { oldRouteClears() }
        }
    }

    private fun recordsTime() {
        val scene = board.planned()
        val member = scenes.member(scene)

        val before = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val saved = api.ok(board.write(scene, FIRST))
        val after = Instant.now()

        scenes.keys(saved) shouldBe NOTICE_KEYS
        val view = board.view(saved)
        view.content shouldBe FIRST
        val time = view.updatedAt ?: error("no modification time in $saved")
        time shouldBeGreaterThanOrEqualTo before
        time shouldBeLessThanOrEqualTo after
        listOf(member, scene.host).forEach { reader ->
            scenes.keys(board.read(NEW, scene, reader)) shouldBe NOTICE_KEYS
            board.seen(scene, reader) shouldBe view
        }
    }

    private fun readableAfterCompletion() {
        val scene = board.planned()
        val member = scenes.member(scene)
        val time = board.written(scene, FIRST)

        api.complete(scene.host, scene.party)

        board.seen(scene, member) shouldBe NoticeView(FIRST, time)
    }

    private fun recordsTimeFor(content: String) {
        val scene = board.planned()

        val time = board.written(scene, content)

        board.seen(scene) shouldBe NoticeView(content, time)
    }

    private fun movesForward() {
        val scene = board.planned()
        val first = board.written(scene, FIRST)

        val changed = board.view(api.ok(board.write(scene, SECOND)))

        changed.content shouldBe SECOND
        (changed.updatedAt ?: error("no modification time")) shouldBeGreaterThan first
        board.seen(scene) shouldBe changed
    }

    private fun movesForwardWhenReverted() {
        val scene = board.planned()
        board.written(scene, FIRST)
        val second = board.written(scene, SECOND)

        board.written(scene, FIRST) shouldBeGreaterThan second
    }

    private fun keepsTimeOnSameText(family: RouteFamily) {
        val scene = board.planned()
        val time = board.written(scene, FIRST)

        val again = api.ok(board.write(scene, FIRST, family))

        if (family == NEW) board.timeOf(again) shouldBe time
        board.seen(scene) shouldBe NoticeView(FIRST, time)
    }

    private fun keepsTimeOn(edit: Edit) {
        val scene = board.planned()
        val time = board.written(scene, FIRST)

        api.ok(edit.act(board, scene))

        board.seen(scene) shouldBe NoticeView(FIRST, time)
    }

    private fun staysWithoutNoticeOn(edit: Edit) {
        val scene = board.planned()

        api.ok(edit.act(board, scene))

        board.seen(scene) shouldBe NO_NOTICE
    }

    private fun keepsTimeWhenRefused(refusal: Refusal) {
        val scene = board.planned()
        val time = board.written(scene, FIRST)

        api.shouldFail(refusal.act(board, scene), refusal.status)

        board.seen(scene) shouldBe NoticeView(FIRST, time)
    }

    private fun clears(blank: String?) {
        val scene = board.planned()
        val member = scenes.member(scene)
        board.written(scene, FIRST)

        val cleared = api.ok(board.write(scene, blank))

        scenes.keys(cleared) shouldBe NOTICE_KEYS
        board.view(cleared) shouldBe NO_NOTICE
        board.seen(scene, member) shouldBe NO_NOTICE
    }

    private fun staysEmpty(blank: String?) {
        val scene = board.planned()

        board.view(api.ok(board.write(scene, blank))) shouldBe NO_NOTICE

        board.seen(scene) shouldBe NO_NOTICE
    }

    private fun recordsTimeAfterClearing() {
        val scene = board.planned()
        val first = board.written(scene, FIRST)
        api.ok(board.write(scene, null))

        board.written(scene, FIRST) shouldBeGreaterThan first
    }

    private fun oldKeys() {
        val scene = board.planned()

        val saved = api.ok(board.write(scene, FIRST, OLD))
        val read = board.read(OLD, scene)

        listOf(saved, read).forEach { answer ->
            scenes.keys(answer) shouldBe setOf("partyUuid", "content")
            answer.path("partyUuid").asText() shouldBe scene.party.toString()
            answer.path("content").asText() shouldBe FIRST
        }
    }

    private fun oldRouteRecordsTime() {
        val scene = board.planned()

        val time = board.written(scene, FIRST, OLD)

        board.seen(scene) shouldBe NoticeView(FIRST, time)
    }

    private fun oldRouteMovesForward() {
        val scene = board.planned()
        val first = board.written(scene, FIRST)

        board.written(scene, SECOND, OLD) shouldBeGreaterThan first
    }

    private fun oldRouteClears() {
        val scene = board.planned()
        board.written(scene, FIRST)

        api.ok(board.write(scene, "", OLD))

        board.seen(scene) shouldBe NO_NOTICE
    }

    private companion object {
        const val MAX_LENGTH = 1_000
        val LENGTHS = listOf(1, MAX_LENGTH)
        val NOTICE_KEYS = setOf("postUuid", "content", UPDATED_AT)
        val PLAN_BODY = mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)

        val EDITS = RouteFamily.entries.flatMap { family ->
            listOf(
                Edit("$family 경로로 계획서 제목 변경") { board, scene ->
                    board.api.put(scene.host, "${family.of(scene)}/plan", PLAN_BODY)
                },
                Edit("$family 경로로 마커 교체") { board, scene ->
                    val marker = board.scenes.marker("성산", board.api.startOf(2), 1)
                    board.api.put(scene.host, "${family.of(scene)}/plan/markers", mapOf("markers" to listOf(marker)))
                },
            )
        } + Edit("계획서를 그대로 둔 모집글 수정") { board, scene -> board.relink(scene, board.copyOf(scene)) }

        val REFUSALS = listOf(
            Refusal("멤버의 저장", HttpStatus.FORBIDDEN) { board, scene ->
                board.write(scene, SECOND, by = board.scenes.member(scene))
            },
            Refusal("비멤버의 저장", HttpStatus.FORBIDDEN) { board, scene ->
                board.write(scene, SECOND, by = board.api.user())
            },
            Refusal("최대 길이를 넘는 저장", HttpStatus.BAD_REQUEST) { board, scene ->
                board.write(scene, "가".repeat(MAX_LENGTH + 1))
            },
            Refusal("완료된 동행의 저장", HttpStatus.CONFLICT) { board, scene ->
                board.api.complete(scene.host, scene.party)
                board.write(scene, SECOND)
            },
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/noticetime/ChatNoticeTimeAcceptanceTest.kt`
Cases: AC2, AC5, AC6, AC8

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.noticetime

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.FIRST
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.NO_NOTICE
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.SECOND
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.UPDATED_AT
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * The notice's modification time in the message history, which the app loads each time a chat room opens:
 * the same time as the notice read (AC2), null once cleared (AC5) or when there is no notice (AC6).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class ChatNoticeTimeAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val board by lazy { NoticeBoard(context) }
    private val scenes get() = board.scenes
    private val api get() = board.api

    init {
        extensions(SpringExtension())

        given("AC2 공지가 있는 동행의 메시지 내역") {
            then("AC2 메시지가 없는 방에서도 멤버와 호스트가 공지 조회와 같은 시각을 받는다") { emptyRoom() }
            then("AC2 최근 페이지와 이전 페이지에 모두 같은 시각이 있다") { everyPage() }
            then("AC2 공지를 바꾼 뒤 다시 조회하면 바뀐 시각을 받는다") { followsChange() }
            then("AC2 비멤버는 거절되고 시각을 받지 못한다") { strangerRefused() }
            then("AC2 채팅방 목록, 계획서, 모집글 응답에는 시각이 없다") { nowhereElse() }
        }
        given("AC5 공지를 비운 동행의 메시지 내역") {
            then("AC5 시각이 null이다") { cleared() }
        }
        given("AC6 공지가 없는 동행의 메시지 내역") {
            then("AC6 계획서가 없으면 정상 응답하고 시각은 null이다") { withoutTime(scenes.listed()) }
            then("AC6 공지를 쓴 적이 없으면 정상 응답하고 시각은 null이다") { withoutTime(board.planned()) }
            then("AC6 계획서를 교체하면 공지와 함께 시각이 null이 된다") { replacedPlan() }
            then("AC6 교체한 계획서에 공지를 쓰면 그 시각을 받는다") { noticeOnReplacedPlan() }
            then("AC6 계획서를 떼면 시각이 null이 된다") { unlinkedPlan() }
        }
        given("AC8 옛 경로로 쓴 공지") {
            then("AC8 숨은 초안의 메시지 내역에도 시각이 있고 공개한 뒤에도 그대로다") { draftNotice() }
        }
    }

    private fun emptyRoom() {
        val scene = board.planned()
        val member = scenes.member(scene)
        val time = board.written(scene, FIRST)

        listOf(member, scene.host).forEach { reader ->
            val history = board.messages(scene, reader)
            scenes.keys(history) shouldBe HISTORY_KEYS
            history.path("messages").size() shouldBe 0
            board.timeOf(history) shouldBe time
        }
    }

    private fun everyPage() {
        val scene = board.planned()
        val member = scenes.member(scene)
        val time = board.written(scene, FIRST)
        talk(scene, "첫 메시지", "둘째 메시지")

        val latest = board.messages(scene, member, "?size=1")
        val cursor = latest.path("nextCursor").asText()
        val earlier = board.messages(scene, member, "?size=1&beforeMessageUuid=$cursor")

        listOf(latest, earlier).forEach { page ->
            page.path("messages").size() shouldBe 1
            board.timeOf(page) shouldBe time
        }
        earlier.path("messages").toString() shouldNotBe latest.path("messages").toString()
    }

    private fun followsChange() {
        val scene = board.planned()
        val member = scenes.member(scene)
        val first = board.written(scene, FIRST)
        board.timeOf(board.messages(scene, member)) shouldBe first

        val second = board.written(scene, SECOND)

        second shouldNotBe first
        board.timeOf(board.messages(scene, member)) shouldBe second
    }

    private fun strangerRefused() {
        val scene = board.planned()
        board.written(scene, FIRST)

        val refused = board.history(scene, api.user())

        HttpStatus.valueOf(refused.status).is4xxClientError shouldBe true
        refused.body.orEmpty() shouldNotContain UPDATED_AT
    }

    private fun nowhereElse() {
        val scene = board.planned()
        board.written(scene, FIRST)

        val paths = listOf(
            "/chat/rooms", "/posts/${scene.post}", "/posts/${scene.post}/plan", "/parties/${scene.party}/plan",
        )

        paths.forEach { path ->
            scenes.keysIn(api.ok(api.get(scene.host, path))) shouldNotContain UPDATED_AT
        }
    }

    private fun cleared() {
        val scene = board.planned()
        val member = scenes.member(scene)
        board.written(scene, FIRST)

        api.ok(board.write(scene, null))

        board.timeOf(board.messages(scene, member)) shouldBe null
    }

    private fun withoutTime(scene: Scene) {
        val member = scenes.member(scene)

        val history = board.messages(scene, member)

        scenes.keys(history) shouldBe HISTORY_KEYS
        board.timeOf(history) shouldBe null
    }

    private fun replacedPlan() {
        val scene = board.planned()
        board.written(scene, FIRST)

        api.ok(board.relink(scene, api.personalPlan(scene.host)))

        board.timeOf(board.messages(scene)) shouldBe null
        board.seen(scene) shouldBe NO_NOTICE
    }

    private fun noticeOnReplacedPlan() {
        val scene = board.planned()
        board.written(scene, FIRST)
        api.ok(board.relink(scene, api.personalPlan(scene.host)))

        val time = board.written(scene, SECOND)

        board.timeOf(board.messages(scene)) shouldBe time
    }

    private fun unlinkedPlan() {
        val scene = board.planned()
        board.written(scene, FIRST)

        api.ok(board.relink(scene, null))

        board.timeOf(board.messages(scene)) shouldBe null
    }

    private fun draftNotice() {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))
        api.ok(board.write(draft, FIRST, OLD))

        val time = board.timeOf(board.messages(draft))
        time shouldNotBe null
        val scene = scenes.publish(draft)

        board.timeOf(board.messages(scene)) shouldBe time
        board.seen(scene).updatedAt shouldBe time
    }

    /** The host says each text in the room and waits until the room has received it. */
    private fun talk(scene: Scene, vararg texts: String) {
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

    private companion object {
        val HISTORY_KEYS = setOf("messages", "nextCursor", UPDATED_AT)
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/noticetime/NoticeSilenceAcceptanceTest.kt`
Cases: AC7

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.noticetime

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.FIRST
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.SECOND
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationEvent
import org.springframework.context.ApplicationListener
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.PayloadApplicationEvent
import org.springframework.test.context.ActiveProfiles
import java.util.concurrent.ConcurrentLinkedQueue

/** A notice change tells nobody by push: no NotificationEvent and no outbox row (AC7). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class NoticeSilenceAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ConfigurableApplicationContext

    private val board by lazy { NoticeBoard(context) }
    private val api get() = board.api

    private class Change(val name: String, val stored: String?, val sent: String?)

    init {
        extensions(SpringExtension())

        RouteFamily.entries.forEach { family ->
            given("AC7 $family 경로의 공지 쓰기") {
                CHANGES.forEach { change ->
                    then("AC7 $family ${change.name}: 푸시와 NotificationEvent가 없다") { silent(change, family) }
                }
            }
        }
    }

    private fun silent(change: Change, family: RouteFamily) {
        val scene = board.planned()
        val member = api.user()
        val people = listOf(scene.host, member)
        // Joining does notify, so an empty list below means silence and not a deaf listener.
        heardBy(people) { api.join(scene.host, scene.party, member) }.shouldNotBeEmpty()
        if (change.stored != null) board.written(scene, change.stored)
        val before = people.map { api.outbox(it) }

        val heard = heardBy(people) { api.ok(board.write(scene, change.sent, family)) }

        heard.shouldBeEmpty()
        people.map { api.outbox(it) } shouldBe before
    }

    /** The notification events for [people] that are published while [act] runs. */
    private fun heardBy(people: List<User>, act: () -> Unit): List<NotificationEvent> {
        val heard = ConcurrentLinkedQueue<NotificationEvent>()
        // Added on the context, not as a bean, so the specs keep sharing one cached context.
        val listener = ApplicationListener<ApplicationEvent> { event ->
            ((event as? PayloadApplicationEvent<*>)?.payload as? NotificationEvent)?.let { heard.add(it) }
        }
        context.addApplicationListener(listener)
        try {
            act()
        } finally {
            context.removeApplicationListener(listener)
        }
        val uuids = people.map { it.uuid }
        return heard.filter { it.userUuid in uuids }
    }

    private companion object {
        val CHANGES = listOf(
            Change("첫 저장", stored = null, sent = FIRST),
            Change("내용 변경", stored = FIRST, sent = SECOND),
            Change("비움", stored = FIRST, sent = null),
        )
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/noticetime/NoticeTimePrecisionAcceptanceDockerTest.kt`
Cases: AC9

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.noticetime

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
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The notice's modification time on a Flyway-migrated MySQL (AC9). The app compares the time it got from
 * saving with the one it reads later, so both must match to the last digit; H2 builds its columns from the
 * entities and cannot show what the migrated column keeps.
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
class NoticeTimePrecisionAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var mapper: ObjectMapper

    private data class Scene(val host: User, val post: String, val room: String)

    init {
        extensions(SpringExtension())

        given("AC9 MySQL에 저장한 공지") {
            then("AC9 저장 응답, 공지 조회, 메시지 내역의 시각이 소수 초까지 같다") { sameToTheLastDigit() }
            then("AC9 시각에 마이크로초보다 작은 자리가 없다") { noDigitBelowMicros() }
            then("AC9 같은 내용을 다시 저장한 응답도 처음 시각과 소수 초까지 같다") { sameAfterSavingAgain() }
        }
    }

    private fun sameToTheLastDigit() {
        val scene = scene()
        // Several saves: a column that drops digits could match once by chance.
        repeat(ROUNDS) { round ->
            val saved = save(scene, "공지 $round")

            withClue("round $round") {
                timeIn(call(scene.host, HttpMethod.GET, noticePath(scene))) shouldBe saved
                timeIn(call(scene.host, HttpMethod.GET, "/chat/rooms/${scene.room}/messages")) shouldBe saved
            }
        }
    }

    private fun noDigitBelowMicros() {
        val scene = scene()
        repeat(ROUNDS) { round ->
            val saved = Instant.parse(save(scene, "공지 $round"))

            saved shouldBe saved.truncatedTo(ChronoUnit.MICROS)
        }
    }

    private fun sameAfterSavingAgain() {
        val scene = scene()
        val saved = save(scene, "집합은 10시")

        save(scene, "집합은 10시") shouldBe saved

        timeIn(call(scene.host, HttpMethod.GET, noticePath(scene))) shouldBe saved
    }

    private fun noticePath(scene: Scene): String = "/posts/${scene.post}/plan/notice"

    private fun save(scene: Scene, content: String): String =
        timeIn(call(scene.host, HttpMethod.PUT, noticePath(scene), mapOf("content" to content)))

    /** The time exactly as the app receives it. */
    private fun timeIn(answer: JsonNode): String =
        answer.path("noticeUpdatedAt").textValue() ?: error("no modification time in $answer")

    private fun scene(): Scene {
        val tag = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)
        val host = users.save(User(null, tag, AuthProvider.KAKAO, tag))
        val start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val trip = mapOf(
            "itinStart" to start.toString(), "itinFinish" to start.plus(2, ChronoUnit.DAYS).toString(),
            "location" to "Seoul",
        )
        val planBody = trip + PLAN_FIELDS
        val plan = call(host, HttpMethod.POST, "/plans", planBody).path("uuid").asText()
        val partyBody = trip + mapOf("name" to "초안", "capacity" to CAPACITY, "planUuid" to plan)
        val party = call(host, HttpMethod.POST, "/parties", partyBody).path("uuid").asText()
        val post = call(host, HttpMethod.POST, "/posts", POST_FIELDS + ("partyUuid" to party)).path("uuid").asText()
        val room = call(host, HttpMethod.GET, "/chat/rooms").path("rooms").single().path("roomUuid").asText()
        return Scene(host, post, room)
    }

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null): JsonNode {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        val response = rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
        withClue("$method $path: ${response.statusCode} ${response.body}") {
            response.statusCode.is2xxSuccessful shouldBe true
        }
        return mapper.readTree(response.body.orEmpty())
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val ROUNDS = 5
        private const val CAPACITY = 4
        private const val NICKNAME_LENGTH = 10
        private val PLAN_FIELDS = mapOf(
            "title" to "계획", "centerLat" to 37.5, "centerLng" to 127.0, "memo" to null,
            "markers" to emptyList<Any>(),
        )
        private val POST_FIELDS = mapOf<String, Any>("title" to "제주 한 바퀴", "content" to "본문", "isInstant" to false)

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
```

## Earlier tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/PlanRouteAcceptanceTest.kt`
Contradicts: AC1, goal

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/** The companion's plan, its markers and its notice under /posts/{uuid}/plan (AC11). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class PlanRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC11 계획서가 없는 동행") {
            then("AC11 계획서와 공지의 조회와 쓰기가 옛 경로와 같은 404다") {
                scenes.onBoth(::withoutPlan).map { it.status } shouldBe List(5) { NOT_FOUND }
            }
        }
        given("AC11 계획서와 공지의 조회 권한") {
            then("AC11 계획을 공개하면 비멤버도 계획서를 보지만 공지는 403이다") {
                reads(isPlanPublic = true) shouldBe listOf(OK, OK, OK, FORBIDDEN)
            }
            then("AC11 계획을 공개하지 않으면 비멤버는 계획서와 공지 모두 403이다") {
                reads(isPlanPublic = false) shouldBe listOf(OK, OK, FORBIDDEN, FORBIDDEN)
            }
            then("AC11 계획서 조회 응답이 옛 경로와 같고 옛 키가 없다") { samePlan() }
        }
        given("AC11 호스트의 쓰기") {
            then("AC11 계획서 제목과 여행지를 고치면 옛 경로로도 보인다") { editsPlan() }
            then("AC11 마커를 교체하면 보낸 목록 그대로이고 빈 목록이면 비워진다") { replacesMarkers() }
            then("AC11 공지를 저장하면 멤버가 보고 빈 값이면 비워진다") { writesNotice() }
            then("AC11 멤버와 비멤버의 쓰기는 403이고 아무것도 안 바뀐다") { onlyHostWrites() }
        }
        given("AC11 완료된 동행") {
            then("AC11 호스트의 쓰기는 409 PARTY_COMPLETED, 멤버의 쓰기는 403, 멤버의 조회는 된다") { completed() }
        }
    }

    private fun planned(isPlanPublic: Boolean? = null): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host), isPlanPublic = isPlanPublic)
    }

    private fun markers(vararg places: String): Map<String, Any> = mapOf(
        "markers" to places.mapIndexed { idx, place ->
            scenes.marker(place, api.startOf(2), 1) + ("idx" to idx)
        },
    )

    private fun writes(family: RouteFamily, scene: Scene, user: User): List<Reply> = listOf(
        api.put(user, "${family.of(scene)}/plan", PLAN_BODY),
        api.put(user, "${family.of(scene)}/plan/markers", markers("성산")),
        api.put(user, "${family.of(scene)}/plan/notice", mapOf("content" to NOTICE)),
    )

    private fun views(family: RouteFamily, scene: Scene, user: User): List<Reply> =
        listOf("plan", "plan/notice").map { api.get(user, "${family.of(scene)}/$it") }

    private fun withoutPlan(family: RouteFamily): List<Answer> {
        val scene = scenes.listed()
        return (views(family, scene, scene.host) + writes(family, scene, scene.host)).map { scenes.answer(it) }
    }

    /** Statuses of member plan, member notice, stranger plan, stranger notice. */
    private fun reads(isPlanPublic: Boolean): List<Int> {
        val scene = planned(isPlanPublic)
        val viewers = listOf(scenes.member(scene), api.user())
        val new = viewers.flatMap { views(NEW, scene, it) }.map { scenes.answer(it) }
        new shouldBe viewers.flatMap { views(OLD, scene, it) }.map { scenes.answer(it) }
        return new.map { it.status }
    }

    private fun samePlan() {
        val scene = planned()
        val (plan, notice) = views(NEW, scene, scenes.member(scene))

        api.ok(plan).toString() shouldBe scenes.planSeen(scene).toString()
        scenes.places(plan.json).size shouldBe 1
        scenes.keys(api.ok(notice)) shouldBe NOTICE_KEYS
        notice.json.path("postUuid").asText() shouldBe scene.post.toString()
        notice.json.path("content").isNull shouldBe true
        listOf(plan, notice).forEach { scenes.shouldSpeakPost(it, scene) }
    }

    private fun editsPlan() {
        val scene = planned()

        val reply = api.put(scene.host, "/posts/${scene.post}/plan", PLAN_BODY)

        listOf(api.ok(reply), scenes.planSeen(scene)).forEach {
            it?.path("title")?.asText() shouldBe "새 계획"
            it?.path("destination")?.asText() shouldBe "제주"
        }
        scenes.shouldSpeakPost(reply, scene)
    }

    private fun replacesMarkers() {
        val scene = planned()
        val path = "/posts/${scene.post}/plan/markers"

        val reply = api.put(scene.host, path, markers("성산", "우도"))

        api.texts(api.ok(reply).toList(), "place") shouldBe listOf("성산", "우도")
        scenes.places(scenes.planSeen(scene)) shouldBe listOf("성산", "우도")
        scenes.shouldSpeakPost(reply, scene)
        api.ok(api.put(scene.host, path, markers()))
        scenes.places(scenes.planSeen(scene)) shouldBe emptyList()
    }

    private fun writesNotice() {
        val scene = planned()
        val member = scenes.member(scene)
        val path = "/posts/${scene.post}/plan/notice"

        val saved = api.put(scene.host, path, mapOf("content" to NOTICE))

        scenes.keys(api.ok(saved)) shouldBe NOTICE_KEYS
        saved.json.path("postUuid").asText() shouldBe scene.post.toString()
        listOf(NEW, OLD).forEach {
            views(it, scene, member).last().json.path("content").asText() shouldBe NOTICE
        }
        scenes.shouldSpeakPost(saved, scene)
        api.ok(api.put(scene.host, path, mapOf("content" to "  ")))
        api.ok(api.get(member, path)).path("content").isNull shouldBe true
    }

    private fun onlyHostWrites() {
        val scene = planned(isPlanPublic = true)
        val member = scenes.member(scene)
        val before = scenes.snapshot(scene)

        listOf(member, api.user()).forEach { caller ->
            writes(NEW, scene, caller).map { it.status } shouldBe List(3) { FORBIDDEN }
        }

        scenes.snapshot(scene) shouldBe before
        views(NEW, scene, member).last().json.path("content").isNull shouldBe true
    }

    private fun completed() {
        val scene = planned()
        val member = scenes.member(scene)
        api.complete(scene.host, scene.party)
        val before = scenes.snapshot(scene)

        val refused = Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED")
        writes(NEW, scene, scene.host).map { scenes.answer(it) } shouldBe List(3) { refused }
        writes(NEW, scene, member).map { it.status } shouldBe List(3) { FORBIDDEN }

        views(NEW, scene, member).map { it.status } shouldBe listOf(OK, OK)
        scenes.snapshot(scene) shouldBe before
    }

    private companion object {
        const val NOTICE = "집합은 10시"
        val OK = HttpStatus.OK.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val NOT_FOUND = HttpStatus.NOT_FOUND.value()
        val NOTICE_KEYS = setOf("postUuid", "content", "noticeUpdatedAt")
        val PLAN_BODY = mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)
    }
}
```

## Questions

- Q1: What modification time should a notice written before the V63 migration show, and does saving the same text again give it one? The spec says a notice with content always has a `noticeUpdatedAt`, but V63 adds a nullable column and names no backfill, so such a notice would have content and a null time. The rule "same text keeps the time" would then keep it null. No test covers this.
