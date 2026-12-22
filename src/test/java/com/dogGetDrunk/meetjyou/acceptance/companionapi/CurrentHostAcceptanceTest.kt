package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.WithdrawnUserPurgeService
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
import org.springframework.test.context.ActiveProfiles
import java.time.Duration
import java.time.Instant

/**
 * What follows the membership stays as it is (AC25): withdrawal and purge, the post lists of the
 * current host, and chat access for JOINED members only.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CurrentHostAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var purgeService: WithdrawnUserPurgeService

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC25 회원 탈퇴와 정리") {
            then("AC25 한 번에 만든 동행의 혼자인 호스트가 탈퇴하면 동행이 지워지고 대기 신청자가 알림을 받는다") {
                loneHostWithdraws()
            }
            then("AC25 정리하면 거절된 신청과 나간 멤버십이 지워지고 남의 동행은 남는다") { purge() }
        }
        given("AC25 호스트 기준 모집글 목록") {
            then("AC25 호스트가 새 경로로 나가면 모집글이 새 호스트의 목록으로 옮겨 간다") { listsFollowHost() }
            then("AC25 호스트가 나간 완료 동행은 대표자가 null이고 누구의 목록에도 없다") { noHostLeft() }
        }
        given("AC25 채팅 접속") {
            then("AC25 JOINED 멤버만 들어가고 나간 사람, 강퇴된 사람, 신청자, 외부인은 거절된다") { chatAccess() }
        }
    }

    private fun loneHostWithdraws() {
        val host = api.user()
        val scene = scenes.created(host, planUuid = api.personalPlan(host))
        val applicant = scenes.applicant(scene)

        api.ok(api.delete(host, "/users/me"))

        api.postRow(scene.party) shouldBe null
        scenes.childRows(scene.postId).filterValues { it != 0L } shouldBe emptyMap()
        scenes.pushes(applicant, "PARTY_DELETED").size shouldBe 1
    }

    private fun purge() {
        val rejecting = scenes.listed()
        val left = scenes.listed()
        val user = scenes.applicant(rejecting)
        api.ok(scenes.decide(NEW, rejecting, user, REJECT))
        api.join(left.host, left.party, user)
        api.ok(scenes.leave(NEW, left, user))
        api.ok(api.delete(user, "/users/me"))
        activity(user) shouldBe listOf(2L, 1L)

        purgeService.purge(listOf(user.id), Instant.now().plus(PAST_GRACE)) shouldBe 1

        activity(user) shouldBe listOf(0L, 0L)
        listOf(rejecting, left).forEach { api.ok(api.get(it.host, "/posts/${it.post}")) }
    }

    /** Remaining application and membership rows of [user]. */
    private fun activity(user: User): List<Long> = listOf(
        api.count("SELECT COUNT(*) FROM companion_application WHERE applicant_id = ?", user.id),
        api.count("SELECT COUNT(*) FROM companion_member WHERE user_id = ?", user.id),
    )

    /** Post counts of /posts/author, /users/me/posts and the profile's advanced info. */
    private fun postCounts(user: User): List<Long> = listOf(
        api.total(api.ok(api.get(user, "/posts/author/${user.uuid}"))),
        api.total(api.ok(api.get(user, "/users/me/posts"))),
        api.total(api.ok(api.get(user, "/users/${user.uuid}/advanced-info")).path("posts")),
    )

    private fun listsFollowHost() {
        val host = api.profiledUser()
        val successor = api.profiledUser()
        val scene = scenes.listed(host)
        api.join(host, scene.party, successor)
        listOf(host, successor).map { postCounts(it) } shouldBe listOf(listOf(1L, 1L, 1L), listOf(0L, 0L, 0L))

        api.ok(scenes.leave(NEW, scene, host))

        listOf(host, successor).map { postCounts(it) } shouldBe listOf(listOf(0L, 0L, 0L), listOf(1L, 1L, 1L))
        val author = api.ok(api.get(host, "/posts/${scene.post}")).path("authorUuid").asText()
        author shouldBe successor.uuid.toString()
    }

    private fun noHostLeft() {
        val host = api.profiledUser()
        val scene = scenes.listed(host)
        val member = scenes.member(scene)
        api.ok(scenes.complete(NEW, scene))

        api.ok(scenes.leave(NEW, scene, host))

        val post = api.ok(api.get(member, "/posts/${scene.post}"))
        post.path("authorUuid").isNull shouldBe true
        post.path("author").isNull shouldBe true
        postCounts(host) shouldBe listOf(0L, 0L, 0L)
    }

    private fun canEnter(scene: Scene, user: User): Boolean =
        RoomSocket.connect(scenes.port, scenes.room(scene), api.token(user)).use { it.isAccepted() }

    private fun chatAccess() {
        val scene = scenes.listed()
        val member = scenes.member(scene)
        val leaver = scenes.member(scene)
        val banned = scenes.member(scene)
        api.ok(scenes.leave(NEW, scene, leaver))
        api.ok(scenes.ban(NEW, scene, banned))
        val outside = listOf(leaver, banned, scenes.applicant(scene), api.user())

        listOf(scene.host, member).map { canEnter(scene, it) } shouldBe listOf(true, true)
        outside.map { canEnter(scene, it) } shouldBe List(4) { false }
    }

    private companion object {
        val PAST_GRACE: Duration = Duration.ofDays(31)
    }
}
