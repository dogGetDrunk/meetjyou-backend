package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.STATUSES
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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

/**
 * A private post whose writer left and handed it to a member: it belongs to the current host's lists (AC6),
 * the writer is one of the others now (AC5), and only the current host changes it (AC3, AC17).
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
class HandedOverPostAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    /** [scene] names the new host; [writer] wrote the post and left. */
    private class Handed(val writer: User, val scene: Scene)

    private data class Page(val uuids: List<String>, val total: Long)

    init {
        extensions(SpringExtension())

        given("AC6 작성자가 나가 호스트가 바뀐 비공개 모집글") {
            then("AC6 새 호스트의 내 모집글, 내 작성자별 목록, 내 프로필에 나오고 건수에 들어간다") { newHostSees() }
        }
        given("AC5 작성자가 나가 호스트가 바뀐 비공개 모집글") {
            then("AC5 글을 쓴 옛 호스트가 새 호스트의 목록을 봐도 나오지 않고 건수에도 없다") { writerSeesNothing() }
            then("AC5 옛 호스트 자신의 목록에도 없다") { writerListsNothing() }
        }
        given("AC17 작성자가 나가 호스트가 바뀐 비공개 모집글") {
            then("AC17 옛 호스트의 상태와 공개 여부 변경은 모두 403이고 아무것도 안 바뀐다") { writerIsRefused() }
        }
        given("AC3 작성자가 나가 호스트가 바뀐 비공개 모집글") {
            then("AC3 새 호스트가 공개로 바꾸면 라운지에 나온다") { newHostOpens() }
        }
    }

    private fun handedOver(): Handed {
        val writer = api.profiledUser()
        val successor = api.profiledUser()
        val made = posts.made(writer, PRIVATE)
        api.join(writer, made.party, successor)
        api.ok(scenes.leave(NEW, made, writer))
        return Handed(writer, made.copy(host = successor))
    }

    private fun page(node: JsonNode): Page = Page(api.texts(api.items(node), "uuid"), api.total(node))

    private fun authorList(viewer: User, host: User): Page =
        page(api.ok(api.get(viewer, "/posts/author/${host.uuid}?size=$BIG_PAGE")))

    private fun profile(viewer: User, host: User): Page =
        page(api.ok(api.get(viewer, "/users/${host.uuid}/advanced-info?size=$BIG_PAGE")).path("posts"))

    private fun ownLists(user: User): List<Page> = listOf(
        page(api.ok(api.get(user, "/users/me/posts?size=$BIG_PAGE"))), authorList(user, user), profile(user, user),
    )

    private fun newHostSees() {
        val scene = handedOver().scene

        ownLists(scene.host) shouldBe List(3) { Page(listOf(scene.post.toString()), 1L) }
    }

    private fun writerSeesNothing() {
        val handed = handedOver()
        val host = handed.scene.host

        listOf(authorList(handed.writer, host), profile(handed.writer, host)) shouldBe List(2) { NOTHING }
    }

    private fun writerListsNothing() {
        val handed = handedOver()

        ownLists(handed.writer) shouldBe List(3) { NOTHING }
    }

    private fun writerIsRefused() {
        val handed = handedOver()
        val scene = handed.scene
        val before = scenes.snapshot(scene)

        val statuses = STATUSES.map { posts.setStatus(scene, it, handed.writer).status }
        val edits = listOf(PUBLIC, PRIVATE).map { posts.edit(scene, it, handed.writer).status }

        statuses shouldBe List(statuses.size) { HttpStatus.FORBIDDEN.value() }
        edits shouldBe List(edits.size) { HttpStatus.FORBIDDEN.value() }
        scenes.snapshot(scene) shouldBe before
    }

    private fun newHostOpens() {
        val scene = handedOver().scene
        val tag = posts.lounge.tag()

        val edited = api.ok(posts.edit(scene, PUBLIC + ("title" to tag)))

        posts.isPublic(edited) shouldBe true
        posts.lounge.walk(listOf("keyword" to tag)) shouldBe listOf(scene.post.toString())
    }

    private companion object {
        val NOTHING = Page(emptyList(), 0L)
    }
}
