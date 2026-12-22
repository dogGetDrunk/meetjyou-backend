package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.CLOSED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.JsonNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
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
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * The app in use today: after its completion request the old values stay and only the new keys tell the
 * completion (AC18), and each of its requests gets the same status code and keys, with new keys added (AC24).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class CurrentAppAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    init {
        extensions(SpringExtension())

        RouteFamily.entries.forEach { family ->
            given("AC18 완료 요청으로 완료한 모집글 ($family)") {
                then("AC18 $family: 모집글 상세와 목록의 새 칸은 완료, 지금 칸은 모집 마감이다") { postsAfterCompletion(family) }
                then("AC18 $family: 내 동행 목록의 새 칸은 완료이고 지금 칸은 그대로다") { companionsAfterCompletion(family) }
                then("AC18 $family: 옛 파티 응답의 값과 키가 그대로다") { partiesAfterCompletion(family) }
            }
        }
        given("AC24 지금 앱의 작성") {
            then("AC24 옛 2단계 작성은 201과 200이고 지금 칸에 새 칸만 더해진다") { twoStepCreate() }
            then("AC24 한 번에 작성은 200이고 지금 칸에 새 칸만 더해진다") { oneRequestCreate() }
        }
        given("AC24 지금 앱의 수정과 상태 변경") {
            then("AC24 수정은 200이고 지금 칸에 새 칸만 더해진다") { edit() }
            then("AC24 상태 변경은 200이고 응답 칸이 그대로다") { status() }
        }
        given("AC24 지금 앱의 조회") {
            then("AC24 상세와 목록은 200이고 지금 칸의 값이 그대로이며 새 칸만 더해진다") { reads() }
        }
        given("AC24 지금 앱의 신청, 완료, 공지") {
            then("AC24 신청 201, 승인과 완료 204, 완료 뒤 신청 409다") { joinAndComplete() }
            then("AC24 멤버의 공지 조회는 200, 계획서가 비공개면 비멤버는 403이다") { notice() }
        }
    }

    private fun completed(family: RouteFamily): Scene {
        val scene = scenes.listed()
        scenes.complete(family, scene).status shouldBe HttpStatus.NO_CONTENT.value()
        return scene
    }

    private fun postsAfterCompletion(family: RouteFamily) {
        val tag = posts.lounge.tag()
        val scene = scenes.publish(scenes.draft(), tag)
        scenes.complete(family, scene).status shouldBe HttpStatus.NO_CONTENT.value()

        val shown = listOf(
            posts.detail(scene),
            posts.detail(scene, api.user()),
            api.items(posts.lounge.page(listOf("keyword" to tag), 0, BIG_PAGE)).single(),
            api.items(api.ok(api.get(api.user(), "/posts/author/${scene.host.uuid}"))).single(),
            api.items(api.ok(api.get(scene.host, "/users/me/posts"))).single(),
        )

        api.texts(shown, "status") shouldBe List(shown.size) { COMPLETED }
        api.texts(shown, "postStatus") shouldBe List(shown.size) { CLOSED }
    }

    private fun companionsAfterCompletion(family: RouteFamily) {
        val scene = completed(family)

        val mine = api.items(api.ok(api.get(scene.host, "/users/me/companions"))).single()

        mine.path("status").asText() shouldBe COMPLETED
        mine.path("progressStatus").asText() shouldBe "COMPLETED"
        mine.path("recruitmentStatus").asText() shouldBe "CLOSED"
    }

    private fun partiesAfterCompletion(family: RouteFamily) {
        val scene = completed(family)
        val admin = api.user(Role.ADMIN)

        val mine = api.items(api.ok(api.get(scene.host, "/users/me/parties"))).single()
        val single = api.ok(api.get(admin, "/parties/${scene.party}"))
        val ofUser = api.items(api.ok(api.get(admin, "/parties/user/${scene.host.uuid}"))).single()

        scenes.keys(mine) shouldBe MY_PARTY_KEYS
        listOf(single, ofUser).forEach { scenes.keys(it) shouldBe PARTY_KEYS }
        listOf(mine, single, ofUser).forEach {
            it.path("progressStatus").asText() shouldBe "COMPLETED"
            it.path("recruitmentStatus").asText() shouldBe "CLOSED"
        }
    }

    private fun shouldAnswer(reply: Reply, status: HttpStatus): JsonNode {
        withClue(reply.body) { reply.status shouldBe status.value() }
        return reply.json
    }

    private fun twoStepCreate() {
        val host = api.user()
        val party = shouldAnswer(api.post(host, "/parties", api.partyBody()), HttpStatus.CREATED)
        party.path("progressStatus").asText() shouldBe "PLANNING"
        party.path("recruitmentStatus").asText() shouldBe "OPEN"

        val created = shouldAnswer(api.publish(host, api.uuidOf(party, "uuid")), HttpStatus.OK)

        scenes.keys(created) shouldBe CREATE_KEYS + NEW_KEYS
        created.path("postStatus").asText() shouldBe RECRUITING
        created.path("title").asText() shouldBe LegacyApi.POST_TITLE
    }

    private fun oneRequestCreate() {
        val created = shouldAnswer(scenes.create(api.user(), scenes.companionPart()), HttpStatus.OK)

        scenes.keys(created) shouldBe CREATE_KEYS + NEW_KEYS
        created.path("postStatus").asText() shouldBe RECRUITING
        created.path("capacity").asInt() shouldBe LegacyApi.CAPACITY
    }

    private fun edit() {
        val scene = scenes.listed()

        val edited = shouldAnswer(api.put(scene.host, "/posts/${scene.post}", api.editBody()), HttpStatus.OK)

        scenes.keys(edited) shouldBe EDIT_KEYS + NEW_KEYS
        edited.path("title").asText() shouldBe "수정"
        edited.path("content").asText() shouldBe "수정 내용"
        edited.path("postStatus").asText() shouldBe RECRUITING
    }

    private fun status() {
        val scene = scenes.listed()

        listOf(CLOSED, RECRUITING).forEach { status ->
            val changed = shouldAnswer(posts.setStatus(scene, status), HttpStatus.OK)

            scenes.keys(changed) shouldBe setOf("uuid", "status")
            changed.path("status").asText() shouldBe status
            posts.detail(scene).path("postStatus").asText() shouldBe status
        }
    }

    private fun reads() {
        val tag = posts.lounge.tag()
        val scene = scenes.publish(scenes.draft(), tag)

        val detail = shouldAnswer(api.get(api.user(), "/posts/${scene.post}"), HttpStatus.OK)
        val listed = api.items(posts.lounge.page(listOf("keyword" to tag), 0, BIG_PAGE)).single()

        listOf(detail, listed).forEach { post ->
            scenes.keys(post) shouldBe GET_KEYS + NEW_KEYS
            post.path("title").asText() shouldBe tag
            post.path("content").asText() shouldBe LegacyApi.POST_CONTENT
            post.path("postStatus").asText() shouldBe RECRUITING
            post.path("partyUuid").asText() shouldBe scene.party.toString()
            post.path("authorUuid").asText() shouldBe scene.host.uuid.toString()
            post.path("joined").asInt() shouldBe 1
            post.path("isPlanPublic").isNull shouldBe true
        }
    }

    private fun joinAndComplete() {
        RouteFamily.entries.forEach { family ->
            val scene = scenes.listed()
            val applicant = api.user()

            shouldAnswer(scenes.request(family, scene, applicant), HttpStatus.CREATED)
            shouldAnswer(scenes.decide(family, scene, applicant, "approve"), HttpStatus.NO_CONTENT)
            shouldAnswer(scenes.complete(family, scene), HttpStatus.NO_CONTENT)
            api.shouldFail(scenes.request(family, scene, api.user()), HttpStatus.CONFLICT, "PARTY_COMPLETED")
        }
    }

    private fun notice() {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host), isPlanPublic = false)
        val member = scenes.member(scene)
        val content = mapOf("content" to "집합은 10시")
        val keys = mapOf(
            OLD to setOf("partyUuid", "content"), NEW to setOf("postUuid", "content", "noticeUpdatedAt"),
        )

        keys.forEach { (family, expected) ->
            val path = "${family.of(scene)}/plan/notice"
            scenes.keys(shouldAnswer(api.put(host, path, content), HttpStatus.OK)) shouldBe expected
            scenes.keys(shouldAnswer(api.get(member, path), HttpStatus.OK)) shouldBe expected
            shouldAnswer(api.get(api.user(), path), HttpStatus.FORBIDDEN)
        }
    }

    private companion object {
        val NEW_KEYS = setOf("isPublic", "status")
        val EDIT_KEYS = setOf(
            "uuid", "title", "content", "createdAt", "lastEditedAt", "postStatus", "authorUuid", "isInstant",
            "itinStart", "itinFinish", "location", "region", "place", "tourContentId", "capacity", "joined",
            "companionSpec", "partyName", "planUuid", "isPlanPublic",
        )
        val CREATE_KEYS = EDIT_KEYS + "chatRoom"
        val GET_KEYS = EDIT_KEYS + setOf("views", "author", "partyUuid", "plan", "myApplicationStatus")
        val PARTY_KEYS = setOf(
            "uuid", "itinStart", "itinFinish", "destination", "region", "place", "tourContentId", "joined",
            "capacity", "name", "createdAt", "lastEditedAt", "progressStatus", "recruitmentStatus", "planUuid",
            "imageState",
        )
        val MY_PARTY_KEYS = setOf(
            "partyUuid", "roomUuid", "name", "destination", "region", "place", "tourContentId", "itinStart",
            "itinFinish", "joined", "capacity", "progressStatus", "recruitmentStatus", "role", "appliedAt",
            "joinedAt", "createdAt", "lastEditedAt", "planUuid",
        )
    }
}
