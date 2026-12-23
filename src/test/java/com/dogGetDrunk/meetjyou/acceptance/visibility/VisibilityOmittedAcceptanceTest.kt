package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.IS_PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PRIVATE
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.PUBLIC
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.UNSET
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.security.MessageDigest
import java.util.UUID

/**
 * Requests of an app that does not know the visibility: a create is public (AC11), an edit keeps the stored
 * value (AC12), and a create repeated with its idempotency key still finds its post (AC13).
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
class VisibilityOmittedAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    /** The two bodies the current app creates a post with, without the visibility. */
    private enum class Shape { ONE_REQUEST, TWO_STEPS }

    init {
        extensions(SpringExtension())

        Shape.entries.forEach { shape ->
            given("AC11 공개 여부가 없는 작성 요청 ($shape)") {
                then("AC11 $shape: 공개로 저장되고 라운지에 나온다") { storedAsPublic(shape) }
            }
            given("AC13 같은 멱등 키의 재시도 ($shape)") {
                then("AC13 $shape: 공개 여부가 없는 같은 본문이면 처음 만든 모집글이고 하나뿐이다") { replays(shape) }
                then("AC13 $shape: 공개 여부가 없는 본문의 해시는 이 칸이 생기기 전과 같다") { keepsHash(shape) }
                then("AC13 $shape: 공개 여부만 더한 본문이면 409이고 공개인 채다") { conflicts(shape, UNSET, PRIVATE) }
                then("AC13 $shape: 공개 여부만 바꾼 본문이면 409이고 비공개인 채다") { conflicts(shape, PRIVATE, PUBLIC) }
            }
        }
        given("AC12 비공개 모집글에 공개 여부 없이 보낸 수정") {
            then("AC12 다른 칸만 바뀌고 비공개로 남는다") { staysPrivate() }
            then("AC12 일정과 정원을 함께 고쳐도 비공개로 남는다") { staysPrivateWithCompanion() }
            then("AC12 옛 이름 변경에도 비공개로 남는다") { staysPrivateOnRename() }
        }
    }

    private fun body(shape: Shape, host: User): Map<String, Any?> = when (shape) {
        Shape.ONE_REQUEST -> scenes.createBody(scenes.companionPart())
        Shape.TWO_STEPS -> api.postBody(scenes.draft(host).party)
    }

    private fun send(host: User, body: Map<String, Any?>, key: String? = null): Reply =
        api.post(host, "/posts", body, key)

    private fun storedAsPublic(shape: Shape) {
        val host = api.user()

        val created = api.ok(send(host, body(shape, host)))

        posts.isPublic(created) shouldBe true
        val post = created.path("uuid").asText()
        posts.isPublic(api.ok(api.get(api.user(), "/posts/$post"))) shouldBe true
        posts.lounge.walk(emptyList()) shouldContain post
    }

    private fun postsOf(host: User): Long = api.count("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id)

    private fun replays(shape: Shape) {
        val host = api.user()
        val body = body(shape, host)
        val key = UUID.randomUUID().toString()

        val answers = List(2) { api.ok(send(host, body, key)) }

        answers.map { it.path("uuid").asText() }.toSet().size shouldBe 1
        postsOf(host) shouldBe 1L
    }

    private fun keepsHash(shape: Shape) {
        val host = api.user()
        val body = body(shape, host)
        val key = UUID.randomUUID().toString()

        api.ok(send(host, body, key))

        val stored = api.jdbc.queryForObject(
            "SELECT request_hash FROM idempotency_key WHERE idempotency_key = ?", String::class.java, key,
        )
        stored shouldBe hashWithoutVisibility(body)
    }

    /** The hash a server without the new field records: SHA-256 of the serialized request. */
    private fun hashWithoutVisibility(body: Map<String, Any?>): String {
        val mapper = context.getBean(ObjectMapper::class.java)
        val request = mapper.readValue(mapper.writeValueAsString(body), CreatePostRequest::class.java)
        val serialized = mapper.readTree(mapper.writeValueAsString(request)) as ObjectNode
        serialized.remove(IS_PUBLIC)
        val digest = MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(serialized))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun conflicts(shape: Shape, first: Map<String, Any?>, second: Map<String, Any?>) {
        val host = api.user()
        val body = body(shape, host)
        val key = UUID.randomUUID().toString()
        val post = api.ok(send(host, body + first, key)).path("uuid").asText()

        api.shouldFail(send(host, body + second, key), HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED")

        postsOf(host) shouldBe 1L
        posts.isPublic(api.ok(api.get(host, "/posts/$post"))) shouldBe (first != PRIVATE)
    }

    private fun shouldBePrivate(scene: Scene) {
        posts.isPublic(posts.detail(scene)) shouldBe false
        posts.lounge.walk(emptyList()) shouldNotContain scene.post.toString()
    }

    private fun staysPrivate() {
        val scene = posts.made(flags = PRIVATE)

        val edited = api.ok(posts.edit(scene, mapOf("title" to "바뀐 제목")))

        posts.isPublic(edited) shouldBe false
        posts.detail(scene).path("title").asText() shouldBe "바뀐 제목"
        shouldBePrivate(scene)
    }

    private fun staysPrivateWithCompanion() {
        val scene = posts.made(flags = PRIVATE)
        val companion = scenes.companionPart(daysAhead = 5) + ("capacity" to 7)

        api.ok(posts.edit(scene, mapOf("companion" to companion)))

        posts.detail(scene).path("capacity").asInt() shouldBe 7
        shouldBePrivate(scene)
    }

    private fun staysPrivateOnRename() {
        val scene = posts.made(flags = PRIVATE)

        api.ok(api.patch(scene.host, "/parties/${scene.party}", mapOf("name" to "새이름")))

        posts.detail(scene).path("title").asText() shouldBe "새이름"
        shouldBePrivate(scene)
    }
}
