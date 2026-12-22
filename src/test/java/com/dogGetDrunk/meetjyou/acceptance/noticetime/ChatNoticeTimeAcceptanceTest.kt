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
