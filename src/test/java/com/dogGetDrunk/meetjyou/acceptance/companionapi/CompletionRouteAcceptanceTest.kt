package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/** POST /posts/{uuid}/complete ends a companion as the old route does (AC7). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompletionRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private data class Ending(
        val answers: List<Answer>,
        val postStatus: String,
        val progress: String,
        val applications: List<String?>,
        val closingPushes: List<Int>,
    )

    init {
        extensions(SpringExtension())

        given("AC7 대기 신청 2건이 있는 진행 중 동행") {
            then("AC7 완료와 재시도가 204이고 모집 마감, 신청 거절, 알림 한 번씩이 옛 완료와 같다") { ends() }
            then("AC7 자동 거절 알림의 중복 방지 키가 옛 형식이다") { dedupKeys() }
            then("AC7 호스트가 아니면 403이고 아무것도 안 바뀐다") { nonHosts() }
        }
        given("AC7 대기 신청이 없는 진행 중 동행") {
            then("AC7 완료되고 아무에게도 자동 거절 알림이 없다") { endsWithoutApplicants() }
        }
    }

    private fun story(family: RouteFamily): Ending {
        val scene = scenes.listed()
        scenes.member(scene)
        val applicants = List(2) { scenes.applicant(scene) }

        val answers = List(2) { scenes.answer(scenes.complete(family, scene)) }

        return Ending(
            answers,
            scenes.shown(scene).path("postStatus").asText(),
            scenes.progress(scene),
            applicants.map { scenes.applicationStatus(it, scene) },
            applicants.map { scenes.pushes(it, AUTO_REJECTED).size },
        )
    }

    private fun ends() {
        val noContent = Answer(HttpStatus.NO_CONTENT.value(), null)
        scenes.onBoth(::story) shouldBe Ending(
            answers = listOf(noContent, noContent),
            postStatus = "RECRUITMENT_COMPLETED",
            progress = "COMPLETED",
            applications = listOf("REJECTED", "REJECTED"),
            closingPushes = listOf(1, 1),
        )
    }

    private fun dedupKeys() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)

        api.ok(scenes.complete(NEW, scene))

        val push = scenes.pushes(applicant, AUTO_REJECTED).single()
        push.dedupKey shouldStartWith "join_rejected:${scene.party}:${applicant.uuid}:"
    }

    private fun nonHosts() {
        val scene = scenes.listed()
        val callers = listOf(scenes.member(scene), scenes.applicant(scene), api.user())
        val before = scenes.snapshot(scene) to scenes.progress(scene)

        callers.map { scenes.complete(NEW, scene, it).status } shouldBe List(3) { HttpStatus.FORBIDDEN.value() }

        (scenes.snapshot(scene) to scenes.progress(scene)) shouldBe before
        scenes.applicationStatus(callers[1], scene) shouldBe "PENDING"
    }

    private fun endsWithoutApplicants() {
        val scene = scenes.listed()
        val member = scenes.member(scene)

        scenes.complete(NEW, scene).status shouldBe HttpStatus.NO_CONTENT.value()

        scenes.progress(scene) shouldBe "COMPLETED"
        listOf(scene.host, member).flatMap { scenes.pushes(it, AUTO_REJECTED) }.shouldBeEmpty()
    }

    private companion object {
        const val AUTO_REJECTED = "PARTY_JOIN_AUTO_REJECTED"
    }
}
