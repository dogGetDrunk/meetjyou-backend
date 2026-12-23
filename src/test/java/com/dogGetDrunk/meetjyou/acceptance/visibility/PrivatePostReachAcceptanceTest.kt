package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.CLOSED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.user.User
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
 * Who still reaches a private post: anyone with its address (AC4), its host in the per-host lists (AC6) and
 * its members in their companion list (AC7), but nobody else in the per-host lists (AC5).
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
class PrivatePostReachAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    private data class Row(
        val isPublic: Boolean,
        val status: String,
        val progressStatus: String,
        val recruitmentStatus: String,
    )

    init {
        extensions(SpringExtension())

        given("AC4 비공개 모집글의 상세") {
            then("AC4 멤버, 신청자, 주소를 아는 비멤버가 모두 200으로 본다") { detailStaysOpen() }
            then("AC4 비공개로 바꾸기 전에 가입하거나 신청한 사람도 그대로 본다") { detailStaysAfterSwitch() }
            then("AC4 비공개여도 비멤버의 신청은 지금처럼 접수된다") { joinRequestStays() }
        }
        given("AC5 다른 사람이 보는 호스트의 프로필과 작성자별 목록") {
            then("AC5 비멤버와 그 동행의 멤버 모두에게 공개 글만 나오고 건수도 공개 글만이다") { othersSeePublicOnly() }
            then("AC5 비공개 글뿐이면 0건이다") { othersSeeNothing() }
        }
        given("AC6 호스트가 보는 자기 목록") {
            then("AC6 내 모집글, 내 프로필, 내 작성자별 목록에 비공개 글도 나오고 건수에 들어간다") { hostSeesAll() }
        }
        given("AC7 멤버가 보는 내 동행 목록") {
            then("AC7 비공개 동행이 공개 여부와 세 값의 상태와 함께 나오고 지금 있는 칸의 값은 그대로다") { memberList() }
        }
    }

    private fun detailStaysOpen() {
        val scene = posts.made(flags = PRIVATE)

        listOf(scenes.member(scene), scenes.applicant(scene), api.user()).forEach { viewer ->
            val reply = api.get(viewer, "/posts/${scene.post}")
            withClue(reply.body) { reply.status shouldBe HttpStatus.OK.value() }
            reply.json.path("uuid").asText() shouldBe scene.post.toString()
            posts.isPublic(reply.json) shouldBe false
        }
    }

    private fun detailStaysAfterSwitch() {
        val scene = posts.made(flags = PUBLIC)
        val viewers = listOf(scenes.member(scene), scenes.applicant(scene))

        api.ok(posts.edit(scene, PRIVATE))

        viewers.map { api.get(it, "/posts/${scene.post}").status } shouldBe List(2) { HttpStatus.OK.value() }
        scenes.applicationStatus(viewers.last(), scene) shouldBe "PENDING"
    }

    private fun joinRequestStays() {
        val scene = posts.made(flags = PRIVATE)
        val applicant = api.user()

        val reply = scenes.request(NEW, scene, applicant)

        withClue(reply.body) { reply.status shouldBe HttpStatus.CREATED.value() }
        scenes.applicationStatus(applicant, scene) shouldBe "PENDING"
    }

    /** The author list and the profile's posts; a page of one row makes the server count the rest. */
    private fun hostLists(viewer: User, host: User, size: Int): List<JsonNode> = listOf(
        api.ok(api.get(viewer, "/posts/author/${host.uuid}?size=$size")),
        api.ok(api.get(viewer, "/users/${host.uuid}/advanced-info?size=$size")).path("posts"),
    )

    /**
     * The three lists a host has of their own posts. A JsonNode is an Iterable of its children, so the plus
     * operator would add those instead of the response itself.
     */
    private fun ownLists(host: User, size: Int): List<JsonNode> =
        hostLists(host, host, size).plusElement(api.ok(api.get(host, "/users/me/posts?size=$size")))

    private fun uuids(page: JsonNode): Set<String> = api.texts(api.items(page), "uuid").toSet()

    private fun othersSeePublicOnly() {
        val host = api.profiledUser()
        val listed = posts.made(host, PUBLIC)
        val unlisted = posts.made(host, PRIVATE)

        listOf(api.user(), scenes.member(unlisted)).forEach { viewer ->
            hostLists(viewer, host, BIG_PAGE).forEach { page ->
                uuids(page) shouldBe setOf(listed.post.toString())
                api.total(page) shouldBe 1L
            }
            hostLists(viewer, host, 1).map { api.total(it) } shouldBe listOf(1L, 1L)
        }
    }

    private fun othersSeeNothing() {
        val host = api.profiledUser()
        val unlisted = posts.made(host, PRIVATE)

        listOf(api.user(), scenes.member(unlisted)).forEach { viewer ->
            hostLists(viewer, host, BIG_PAGE).forEach { page ->
                uuids(page) shouldBe emptySet()
                api.total(page) shouldBe 0L
            }
        }
    }

    private fun hostSeesAll() {
        val host = api.profiledUser()
        val listed = posts.made(host, PUBLIC)
        val unlisted = posts.made(host, PRIVATE)
        val expected = mapOf(listed.post.toString() to true, unlisted.post.toString() to false)

        val pages = ownLists(host, BIG_PAGE)
        val counted = ownLists(host, 1)

        pages.forEach { page ->
            api.items(page).associate { it.path("uuid").asText() to posts.isPublic(it) } shouldBe expected
        }
        pages.map { api.total(it) } shouldBe List(3) { 2L }
        counted.map { api.total(it) } shouldBe List(3) { 2L }
    }

    private fun memberList() {
        val member = api.user()
        val expected = listOf(
            Row(true, RECRUITING, "PLANNING", "OPEN"),
            Row(false, RECRUITING, "PLANNING", "OPEN"),
            Row(false, CLOSED, "PLANNING", "CLOSED"),
            Row(false, COMPLETED, "COMPLETED", "CLOSED"),
        ).associateBy { row ->
            val scene = posts.made(flags = if (row.isPublic) PUBLIC else PRIVATE)
            api.join(scene.host, scene.party, member)
            if (row.status != RECRUITING) posts.bring(scene, row.status)
            scene.post.toString()
        }

        val items = api.items(api.ok(api.get(member, "/users/me/companions?size=$BIG_PAGE")))

        items.associate { it.path("postUuid").asText() to rowOf(it) } shouldBe expected
    }

    private fun rowOf(item: JsonNode): Row = Row(
        posts.isPublic(item), item.path("status").asText(), item.path("progressStatus").asText(),
        item.path("recruitmentStatus").asText(),
    )
}
