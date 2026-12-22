package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.Collections

/**
 * Post routes both apps share and this brick leaves alone: who sees the plan in the detail (AC26), the
 * image gates (AC27) and the recruitment status, now also seen by the new lists (AC28).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class SharedPostRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api
    private val touched: MutableList<String> = Collections.synchronizedList(mutableListOf())

    init {
        extensions(SpringExtension())

        beforeEach {
            touched.clear()
            stubStorage()
        }

        given("AC26 모집글 상세의 계획서") {
            then("AC26 공개면 비멤버와 멤버 모두 마커까지 본다") { publicPlan { host, plan -> twoSteps(host, plan, true) } }
            then("AC26 한 번에 만든 공개 동행도 같다") {
                publicPlan { host, plan -> scenes.created(host, planUuid = plan, isPlanPublic = true) }
            }
            then("AC26 비공개면 상세에는 비멤버에게도 멤버에게도 계획서가 없다") { privatePlan() }
        }
        given("AC27 모집글 이미지") {
            then("AC27 진행 중 동행의 호스트는 업로드 주소를 받고 지울 수 있다") { hostImages() }
            then("AC27 호스트가 아니면 업로드 주소와 삭제가 403이고 저장소를 부르지 않는다") { nonHostImages() }
            then("AC27 완료된 동행의 호스트는 409 PARTY_COMPLETED이고 저장소를 부르지 않는다") { completedImages() }
        }
        given("AC28 PATCH /posts/{uuid}/status") {
            then("AC28 진행 중이면 새 동행 목록과 옛 파티 응답의 모집 상태가 함께 바뀌고 되돌아온다") { statusFollows() }
            then("AC28 완료된 동행이면 409 PARTY_COMPLETED이고 마감인 채다") { completedStatus() }
            then("AC28 호스트가 아니면 403이고 모집 중인 채다") { nonHostStatus() }
        }
    }

    private fun stubStorage() {
        Mockito.doAnswer { invocation ->
            val request = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            touched += request.createPreauthenticatedRequestDetails.objectName
            val par = PreauthenticatedRequest.builder().accessUri("/p/upload").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
        Mockito.doAnswer { invocation ->
            touched += invocation.getArgument<DeleteObjectRequest>(0).objectName
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    private fun twoSteps(host: User, plan: java.util.UUID, isPlanPublic: Boolean): Scene =
        scenes.listed(host, planUuid = plan, isPlanPublic = isPlanPublic)

    private fun publicPlan(make: (User, java.util.UUID) -> Scene) {
        val host = api.user()
        val scene = make(host, api.personalPlan(host))

        listOf(api.user(), scenes.member(scene)).forEach { viewer ->
            val plan = api.ok(api.get(viewer, "/posts/${scene.post}")).path("plan")
            plan.path("uuid").asText() shouldBe scenes.planSeen(scene)?.path("uuid")?.asText()
            scenes.places(plan) shouldBe listOf("장소")
        }
    }

    private fun privatePlan() {
        val host = api.user()
        val scene = twoSteps(host, api.personalPlan(host), isPlanPublic = false)

        listOf(api.user(), scenes.member(scene)).forEach { viewer ->
            api.ok(api.get(viewer, "/posts/${scene.post}")).path("plan").isNull shouldBe true
        }
    }

    private fun imageWrites(scene: Scene, user: User): List<Reply> = listOf(
        api.post(user, "/posts/${scene.post}/img/par/upload"),
        api.delete(user, "/posts/${scene.post}/img"),
    )

    private fun touchedFor(scene: Scene): List<String> = touched.toList().filter { scene.post.toString() in it }

    private fun hostImages() {
        val scene = scenes.listed()

        imageWrites(scene, scene.host).forEach { api.ok(it) }

        val images = listOf("original", "thumbnail").map { "image/post/${scene.post}-$it.jpg" }
        touchedFor(scene).toSet() shouldBe images.toSet()
    }

    private fun nonHostImages() {
        val scene = scenes.listed()
        listOf(scenes.member(scene), api.user()).forEach { caller ->
            imageWrites(scene, caller).map { it.status } shouldBe List(2) { HttpStatus.FORBIDDEN.value() }
        }
        touchedFor(scene).shouldBeEmpty()
    }

    private fun completedImages() {
        val scene = scenes.listed()
        api.ok(scenes.complete(NEW, scene))

        imageWrites(scene, scene.host).map { scenes.answer(it) } shouldBe List(2) { COMPLETED }

        touchedFor(scene).shouldBeEmpty()
    }

    private fun setStatus(scene: Scene, status: String, by: User = scene.host): Reply =
        api.patch(by, "/posts/${scene.post}/status", mapOf("status" to status))

    /** The recruitment status in the new lists and in the old party responses. */
    private fun recruitment(scene: Scene): Set<String> {
        val admin = api.user(Role.ADMIN)
        val news = listOf(
            scene.host to "/users/me/companions",
            admin to "/admin/users/${scene.host.uuid}/companions",
            admin to "/admin/companions?size=$BIG_PAGE",
        ).map { (user, path) ->
            api.items(api.ok(api.get(user, path))).single { it.path("postUuid").asText() == scene.post.toString() }
        }
        val olds = listOf(
            api.ok(api.get(admin, "/parties/${scene.party}")),
            api.items(api.ok(api.get(scene.host, "/users/me/parties"))).single(),
        )
        return api.texts(news + olds, "recruitmentStatus").toSet()
    }

    private fun statusFollows() {
        val scene = scenes.listed()
        recruitment(scene) shouldBe setOf("OPEN")

        api.ok(setStatus(scene, CLOSED))
        recruitment(scene) shouldBe setOf("CLOSED")
        scenes.shown(scene).path("postStatus").asText() shouldBe CLOSED

        api.ok(setStatus(scene, RECRUITING))
        recruitment(scene) shouldBe setOf("OPEN")
    }

    private fun completedStatus() {
        val scene = scenes.listed()
        api.ok(scenes.complete(NEW, scene))

        scenes.answer(setStatus(scene, RECRUITING)) shouldBe COMPLETED

        recruitment(scene) shouldBe setOf("CLOSED")
    }

    private fun nonHostStatus() {
        val scene = scenes.listed()
        listOf(scenes.member(scene), api.user()).forEach {
            setStatus(scene, CLOSED, it).status shouldBe HttpStatus.FORBIDDEN.value()
        }
        scenes.shown(scene).path("postStatus").asText() shouldBe RECRUITING
    }

    private companion object {
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val RECRUITING = "RECRUITING"
        val COMPLETED = Answer(HttpStatus.CONFLICT.value(), "PARTY_COMPLETED")
    }
}
