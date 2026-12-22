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
