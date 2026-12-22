package com.dogGetDrunk.meetjyou.acceptance.visibility

import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.acceptance.visibility.support.VisiblePosts.Companion.STATUSES
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Paging through a list sorted by the old names of the completion and the recruitment status (AC23). Several
 * companions share both the status and the start date, so the requested order alone does not separate them;
 * each must still be on exactly one page.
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
class StatusSortPagingAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val posts by lazy { VisiblePosts(context) }
    private val api get() = posts.api

    /** The key a list names its rows by, and which uuid of a companion it holds. */
    private enum class Id(val field: String, val of: (Scene) -> UUID) {
        POST("uuid", Scene::post),
        PARTY("uuid", Scene::party),
        NAMED_POST("postUuid", Scene::post),
        NAMED_PARTY("partyUuid", Scene::party),
    }

    /** One list; {user} stands for the host's uuid and {tag} for the title of the shelf's posts. */
    private class Listed(
        val name: String,
        val path: String,
        val id: Id,
        val sorts: List<String>,
        val adminOnly: Boolean = false,
    )

    private class Shelf(val host: User, val tag: String, val scenes: List<Scene>)

    init {
        extensions(SpringExtension())

        LISTS.forEach { list ->
            given("AC23 상태와 시작일이 같은 동행이 여럿인 ${list.name}") {
                then("AC23 ${list.name}: 옛 상태 이름으로 정렬해 쪽을 넘기면 모두 한 번씩만 나온다") { onceEach(list) }
            }
        }
    }

    private fun inStatus(host: User, tag: String, status: String): Scene {
        val scene = posts.made(host, title = tag)
        if (status != RECRUITING) posts.bring(scene, status)
        return scene
    }

    /** Companions of one host with one start date, the same number in each status. */
    private fun shelf(): Shelf {
        val host = api.user()
        val tag = posts.lounge.tag()
        val made = STATUSES.flatMap { status -> List(SAME_STATUS) { inStatus(host, tag, status) } }
        return Shelf(host, tag, made)
    }

    /** Small enough to cut through equal rows, large enough to walk a list that other tests fill too. */
    private fun pageSize(caller: User, path: String): Long =
        maxOf(SMALL_PAGE, api.total(api.ok(api.get(caller, "${path}size=1"))) / PAGES)

    private fun walk(caller: User, path: String, size: Long, key: String): List<String> {
        val seen = mutableListOf<String>()
        var number = 0
        do {
            val page = api.texts(api.items(api.ok(api.get(caller, "$path&size=$size&page=$number"))), key)
            seen += page
            number++
        } while (page.size.toLong() == size)
        return seen
    }

    private fun onceEach(list: Listed) {
        val shelf = shelf()
        val caller = if (list.adminOnly) api.user(Role.ADMIN) else shelf.host
        val path = list.path.replace("{user}", shelf.host.uuid.toString()).replace("{tag}", shelf.tag)
        val expected = shelf.scenes.map { list.id.of(it).toString() }
        val size = pageSize(caller, path)

        list.sorts.forEach { sort ->
            val seen = walk(caller, "$path$sort", size, list.id.field)

            withClue("$sort, size=$size") {
                seen.filter { it in expected } shouldContainExactlyInAnyOrder expected
            }
        }
    }

    private companion object {
        const val SAME_STATUS = 4
        const val SMALL_PAGE = 5L
        const val PAGES = 10L

        /** Each name in both directions, alone and followed by the start date, which is equal as well. */
        fun sorts(names: List<String>, start: String): List<String> = names.flatMap { name ->
            listOf("asc", "desc").flatMap { way -> listOf("sort=$name,$way", "sort=$name,$way&sort=$start,asc") }
        }

        val OF_POSTS = sorts(
            listOf("party.progressStatus", "party.recruitmentStatus", "progressStatus", "status"), "party.itinStart",
        )
        val OF_MEMBERSHIPS = sorts(listOf("party.progressStatus", "party.recruitmentStatus"), "party.itinStart")
        val OF_COMPANIONS = sorts(listOf("progressStatus", "recruitmentStatus"), "itinStart")
        val LISTS = listOf(
            Listed("라운지 목록", "/posts?", Id.POST, OF_POSTS),
            Listed("라운지 검색", "/posts?keyword={tag}&", Id.POST, OF_POSTS),
            Listed("작성자별 목록", "/posts/author/{user}?", Id.POST, OF_POSTS),
            Listed("내 모집글", "/users/me/posts?", Id.POST, OF_POSTS),
            Listed("내 파티 목록", "/users/me/parties?", Id.NAMED_PARTY, OF_MEMBERSHIPS),
            Listed("내 동행 목록", "/users/me/companions?", Id.NAMED_POST, OF_MEMBERSHIPS),
            Listed("사용자별 파티 목록", "/parties/user/{user}?", Id.PARTY, OF_MEMBERSHIPS, adminOnly = true),
            Listed("사용자별 동행 목록", "/admin/users/{user}/companions?", Id.NAMED_POST, OF_MEMBERSHIPS, adminOnly = true),
            Listed("관리자 파티 목록", "/parties?", Id.PARTY, OF_COMPANIONS, adminOnly = true),
            Listed("관리자 동행 목록", "/admin/companions?", Id.NAMED_POST, OF_COMPANIONS, adminOnly = true),
        )
    }
}
