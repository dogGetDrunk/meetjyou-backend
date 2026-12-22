package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.FIRST
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.NO_NOTICE
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.SECOND
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeBoard.Companion.UPDATED_AT
import com.dogGetDrunk.meetjyou.acceptance.noticetime.support.NoticeView
import com.dogGetDrunk.meetjyou.user.User
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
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

/** The notice inside a plan is read by whoever may read the plan (AC19) and by nobody else (AC20). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class PublicPlanNoticeAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val board by lazy { NoticeBoard(context) }
    private val scenes: CompanionScenes get() = board.scenes
    private val api get() = board.api

    init {
        extensions(SpringExtension())

        listOf(false, true).forEach { completed ->
            given("AC19 계획서를 공개한 모집글의 공지 (완료 $completed)") {
                then("AC19 완료 $completed: 비멤버와 신청자가 내용과 수정 시각을 보고 옛 주소로는 내용만 본다") {
                    outsidersRead(completed)
                }
                then("AC19 완료 $completed: 공지가 없으면 내용과 수정 시각이 모두 null이다") { outsidersReadNothing(completed) }
            }
        }
        given("AC20 계획서가 비공개인 모집글의 공지") {
            then("AC20 비멤버의 조회는 두 주소 모두 403이다") { privatePlan() }
            then("AC20 아직 모집글이 없는 초안의 공지도 비멤버에게 403이다") { draftPlan() }
        }
        given("AC20 계획서가 없는 모집글의 공지") {
            then("AC20 비멤버와 호스트의 조회가 두 주소 모두 404다") { withoutPlan() }
        }
        given("AC20 비멤버의 공지 수정") {
            then("AC20 계획서가 공개여도 두 주소 모두 403이고 공지와 시각이 그대로다") { outsidersCannotWrite() }
        }
    }

    private fun planned(isPlanPublic: Boolean): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host), isPlanPublic = isPlanPublic)
    }

    private fun statuses(scene: Scene, user: User): List<Int> =
        RouteFamily.entries.map { api.get(user, "${it.of(scene)}/plan/notice").status }

    /** The new route shows [expected]; the old one the same text and no time. */
    private fun shouldRead(scene: Scene, user: User, expected: NoticeView) {
        board.seen(scene, user) shouldBe expected
        val old = board.read(OLD, scene, user)
        scenes.keys(old) shouldBe setOf("partyUuid", "content")
        old.path("content").textValue() shouldBe expected.content
        old.has(UPDATED_AT) shouldBe false
    }

    private fun outsidersRead(completed: Boolean) {
        val scene = planned(isPlanPublic = true)
        val applicant = scenes.applicant(scene)
        val time = board.written(scene, FIRST)
        if (completed) api.complete(scene.host, scene.party)

        listOf(api.user(), applicant).forEach { shouldRead(scene, it, NoticeView(FIRST, time)) }
    }

    private fun outsidersReadNothing(completed: Boolean) {
        val neverWritten = planned(isPlanPublic = true)
        val cleared = planned(isPlanPublic = true)
        board.written(cleared, FIRST)
        api.ok(board.write(cleared, null))

        listOf(neverWritten, cleared).forEach { scene ->
            if (completed) api.complete(scene.host, scene.party)
            shouldRead(scene, api.user(), NO_NOTICE)
        }
    }

    private fun privatePlan() {
        val scene = planned(isPlanPublic = false)
        val member = scenes.member(scene)
        val time = board.written(scene, FIRST)

        statuses(scene, api.user()) shouldBe List(2) { FORBIDDEN }
        shouldRead(scene, member, NoticeView(FIRST, time))
        api.complete(scene.host, scene.party)
        statuses(scene, api.user()) shouldBe List(2) { FORBIDDEN }
    }

    private fun draftPlan() {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))

        api.get(api.user(), "/parties/${draft.party}/plan/notice").status shouldBe FORBIDDEN
    }

    private fun withoutPlan() {
        val scene = scenes.listed()

        listOf(api.user(), scene.host).forEach {
            statuses(scene, it) shouldBe List(2) { HttpStatus.NOT_FOUND.value() }
        }
    }

    private fun outsidersCannotWrite() {
        val scene = planned(isPlanPublic = true)
        val time = board.written(scene, FIRST)

        listOf(NEW, OLD).forEach { family ->
            board.write(scene, SECOND, family, by = api.user()).status shouldBe FORBIDDEN
        }

        board.seen(scene) shouldBe NoticeView(FIRST, time)
    }

    private companion object {
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
    }
}
