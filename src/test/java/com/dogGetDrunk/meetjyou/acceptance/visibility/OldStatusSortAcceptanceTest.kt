package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.CLOSED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.user.Role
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
import org.springframework.test.context.ActiveProfiles

/**
 * Lists sorted by the old names of the completion and the recruitment status, with recruiting, closed and
 * completed companions mixed (AC23). Every request adds the start date as a second order, which shows that
 * closed and completed companions still count as equal when sorted by recruitment.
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
class OldStatusSortAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val scenes get() = posts.scenes
    private val api get() = posts.api

    /** One list; {user} stands for the host's uuid and {tag} for the title of the shelf's posts. */
    private class Listed(
        val name: String,
        val path: String,
        val key: String,
        val prefix: String,
        val adminOnly: Boolean = false,
    )

    private class Shelf(val host: User, val tag: String, val labels: Map<String, String>)

    init {
        extensions(SpringExtension())

        (POST_LISTS + COMPANION_LISTS).forEach { list ->
            given("AC23 ${list.name}") {
                OLD_ORDERS.forEach { (sort, expected) ->
                    then("AC23 ${list.name} 정렬 '$sort': 지금과 같은 순서다") {
                        sorted(list, "${list.prefix}$sort") shouldBe expected
                    }
                }
            }
        }
        POST_LISTS.forEach { list ->
            given("AC23 ${list.name}의 모집글 칸 이름 정렬") {
                POST_ORDERS.forEach { (sort, expected) ->
                    then("AC23 ${list.name} 정렬 '$sort': 지금과 같은 순서다") { sorted(list, sort) shouldBe expected }
                }
            }
        }
        given("AC24 완료된 모집글이 섞인 마감 임박 순") {
            then("AC24 완료된 글은 모집 마감 글과 함께 뒤에 나온다") { deadline() }
        }
    }

    /** Five companions of one host, made in an order no expected result has. */
    private fun shelf(): Shelf {
        val host = api.user()
        val tag = posts.lounge.tag()
        val made: List<Pair<String, Scene>> = STAGES.map { (label, day, status) ->
            val scene = scenes.publish(scenes.draft(host, daysAhead = day), tag)
            if (status != RECRUITING) posts.bring(scene, status)
            label to scene
        }
        val labels = made.flatMap { (label, scene) ->
            listOf(scene.party.toString() to label, scene.post.toString() to label)
        }
        return Shelf(host, tag, labels.toMap())
    }

    private fun sorted(list: Listed, sort: String): List<String> {
        val shelf = shelf()
        val caller = if (list.adminOnly) api.user(Role.ADMIN) else shelf.host
        val path = list.path.replace("{user}", shelf.host.uuid.toString()).replace("{tag}", shelf.tag)
        val query = "size=$BIG_PAGE&sort=$sort&sort=${list.prefix}itinStart,asc"
        return walk(caller, "$path$query", list.key).mapNotNull { shelf.labels[it] }
    }

    private fun walk(caller: User, path: String, key: String): List<String> {
        val seen = mutableListOf<String>()
        var number = 0
        do {
            val page = api.texts(api.items(api.ok(api.get(caller, "$path&page=$number"))), key)
            seen += page
            number++
        } while (page.size == BIG_PAGE)
        return seen
    }

    private fun deadline() {
        val shelf = shelf()

        val seen = walk(shelf.host, "/posts?keyword=${shelf.tag}&size=$BIG_PAGE&sort=deadline", "uuid")

        seen.map { shelf.labels[it] } shouldBe listOf(OPEN_4, OPEN_5, DONE_6, CLOSED_3, DONE_2)
    }

    private companion object {
        const val DONE_2 = "완료 2일 뒤"
        const val CLOSED_3 = "마감 3일 뒤"
        const val OPEN_4 = "모집 4일 뒤"
        const val OPEN_5 = "모집 5일 뒤"
        const val DONE_6 = "완료 6일 뒤"
        val STAGES = listOf(
            Triple(OPEN_5, 5L, RECRUITING), Triple(DONE_2, 2L, COMPLETED), Triple(CLOSED_3, 3L, CLOSED),
            Triple(DONE_6, 6L, COMPLETED), Triple(OPEN_4, 4L, RECRUITING),
        )
        val COMPLETED_FIRST = listOf(DONE_2, DONE_6, CLOSED_3, OPEN_4, OPEN_5)
        val COMPLETED_LAST = listOf(CLOSED_3, OPEN_4, OPEN_5, DONE_2, DONE_6)
        val CLOSED_FIRST = listOf(DONE_2, CLOSED_3, DONE_6, OPEN_4, OPEN_5)
        val OPEN_FIRST = listOf(OPEN_4, OPEN_5, DONE_2, CLOSED_3, DONE_6)

        // COMPLETED sorts before PLANNING, and CLOSED before OPEN.
        val OLD_ORDERS = mapOf(
            "progressStatus,asc" to COMPLETED_FIRST, "progressStatus,desc" to COMPLETED_LAST,
            "recruitmentStatus,asc" to CLOSED_FIRST, "recruitmentStatus,desc" to OPEN_FIRST,
        )

        // The post's own column holds RECRUITING, which sorts before RECRUITMENT_COMPLETED.
        val POST_ORDERS = mapOf(
            "progressStatus,asc" to COMPLETED_FIRST, "progressStatus,desc" to COMPLETED_LAST,
            "status,asc" to OPEN_FIRST, "status,desc" to CLOSED_FIRST,
        )
        val POST_LISTS = listOf(
            Listed("라운지 목록", "/posts?", "uuid", "party."),
            Listed("라운지 검색", "/posts?keyword={tag}&", "uuid", "party."),
            Listed("작성자별 목록", "/posts/author/{user}?", "uuid", "party."),
            Listed("내 모집글", "/users/me/posts?", "uuid", "party."),
        )
        val COMPANION_LISTS = listOf(
            Listed("내 파티 목록", "/users/me/parties?", "partyUuid", "party."),
            Listed("내 동행 목록", "/users/me/companions?", "postUuid", "party."),
            Listed("사용자별 파티 목록", "/parties/user/{user}?", "uuid", "party.", adminOnly = true),
            Listed("사용자별 동행 목록", "/admin/users/{user}/companions?", "postUuid", "party.", adminOnly = true),
            Listed("관리자 파티 목록", "/parties?", "uuid", "", adminOnly = true),
            Listed("관리자 동행 목록", "/admin/companions?", "postUuid", "", adminOnly = true),
        )
    }
}
