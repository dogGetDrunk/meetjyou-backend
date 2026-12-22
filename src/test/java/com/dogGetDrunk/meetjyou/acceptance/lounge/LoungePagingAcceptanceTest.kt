package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Shelf
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles

/** Keyword, filters, sort and page together (AC3); empty results and equal sort values over pages (AC16). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class LoungePagingAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }
    private val api get() = lounge.api

    /** Which conditions a post meets, or which conditions a request sends. */
    private data class Marks(val keyword: Boolean, val gender: Boolean, val instant: Boolean) {
        fun meets(asked: Marks): Boolean =
            (keyword || !asked.keyword) && (gender || !asked.gender) && (instant || !asked.instant)
    }

    init {
        extensions(SpringExtension())

        given("AC3 검색어, 필터, 정렬, 페이지를 함께 보냄") {
            then("AC3 보낸 조건에 모두 맞는 글만 나오고 전체 개수도 걸러진 수다(모든 조합)") { everyCombination() }
            SORTED.forEach { (sort, order) ->
                then("AC3 정렬 $sort: 걸러진 글이 그 순서로 쪽이 나뉜다") { sortedPages(sort, order) }
            }
        }
        given("AC16 맞는 글이 없음") {
            then("AC16 빈 페이지 200이다") { nothingFound() }
            then("AC16 마지막 쪽 다음은 빈 페이지 200이고 전체 개수는 그대로다") { pastTheEnd() }
        }
        given("AC16 정렬 값이 같은 글이 여러 쪽에 걸침") {
            TIE_ORDERS.forEach { (sort, newestFirst) ->
                then("AC16 정렬 '$sort': 글 번호로 순서가 정해지고 겹치거나 빠지지 않는다") { ties(sort, newestFirst) }
            }
            then("AC16 모집 완료된 글끼리도 마감 임박 순에서 겹치거나 빠지지 않는다") { closedTies() }
            then("AC16 조건 없는 목록도 같은 작성 시각에서 글 번호로 순서가 정해진다") { tiesWithoutConditions() }
            WALKED_SORTS.forEach { sort ->
                then("AC16 정렬 '$sort': 전체 목록을 끝까지 넘기면 모든 글이 한 번씩 나온다") { wholeWalk(sort) }
            }
        }
    }

    private fun everyMarks(): List<Marks> {
        val both = listOf(true, false)
        return both.flatMap { keyword -> both.flatMap { gender -> both.map { Marks(keyword, gender, it) } } }
    }

    private fun everyCombination() {
        val tag = lounge.tag()
        val drafts = everyMarks().map { post ->
            val gender = if (post.gender) "F" else "M"
            val content = if (post.keyword) "글 $tag" else "글"
            "$post" to Draft(content = content, isInstant = post.instant, wants = mapOf("gender" to listOf(gender)))
        }
        val shelf = lounge.shelf(*drafts.toTypedArray())

        everyMarks().forEach { asked ->
            val params = listOfNotNull(
                ("keyword" to tag).takeIf { asked.keyword }, ("gender" to "F").takeIf { asked.gender },
                ("isInstant" to "true").takeIf { asked.instant },
            )
            val expected = everyMarks().filter { it.meets(asked) }.map { "$it" }
            withClue("$asked") {
                shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder expected
                // Only the keyword keeps other tests' posts out of the total.
                if (asked.keyword) api.total(lounge.page(params, 0, 1)) shouldBe expected.size.toLong()
            }
        }
    }

    /** Five matching posts whose creation, start and view orders all differ, and two that miss one condition. */
    private fun sortedShelf(tag: String): Shelf {
        val woman = mapOf("gender" to listOf("F"))
        val startDays = listOf(3L, 1L, 5L, 2L, 4L)
        val matching = startDays.mapIndexed { index, days ->
            "${index + 1}" to Draft(content = tag, wants = woman, start = api.startOf(days))
        }
        val shelf = lounge.shelf(
            *matching.toTypedArray(),
            "성별이 다름" to Draft(content = tag, wants = mapOf("gender" to listOf("M"))),
            "검색어가 없음" to Draft(wants = woman),
        )
        repeat(matching.size) { lounge.setCreatedAt(shelf["${it + 1}"], "2026-01-04 00:00:0$it") }
        lounge.view(shelf["3"], 2)
        lounge.view(shelf["1"], 1)
        return shelf
    }

    private fun sortedPages(sort: String, order: List<String>) {
        val tag = lounge.tag()
        val shelf = sortedShelf(tag)
        val params = listOf("keyword" to tag, "gender" to "F", "sort" to sort)

        val pages = List(3) { lounge.page(params, it, 2) }

        pages.map { shelf.named(lounge.uuids(it)) } shouldBe order.chunked(2)
        pages.map { api.total(it) } shouldBe listOf(5L, 5L, 5L)
    }

    private fun nothingFound() {
        val tag = lounge.tag()
        lounge.shelf("남성" to Draft(content = tag, wants = mapOf("gender" to listOf("M"))))

        listOf(listOf("keyword" to lounge.tag()), listOf("keyword" to tag, "gender" to "F")).forEach { conditions ->
            listOf("createdAt,desc", "views", "deadline").forEach { sort ->
                val page = lounge.page(conditions + ("sort" to sort), 0, 10)
                withClue("$conditions $sort") {
                    page.path("content").isArray shouldBe true
                    lounge.uuids(page) shouldBe emptyList()
                    api.total(page) shouldBe 0L
                }
            }
        }
    }

    private fun pastTheEnd() {
        val tag = lounge.tag()
        lounge.shelf("하나" to Draft(content = tag), "둘" to Draft(content = tag))

        listOf("createdAt,desc", "views", "deadline").forEach { sort ->
            val page = lounge.page(listOf("keyword" to tag, "sort" to sort), 1, 2)
            withClue(sort) {
                lounge.uuids(page) shouldBe emptyList()
                api.total(page) shouldBe 2L
            }
        }
    }

    /** Five posts equal in creation time, start, members and views, labelled in the order written. */
    private fun tiedShelf(tag: String, createdAt: String): Shelf {
        val start = api.startOf(Lounge.DEFAULT_DAYS_AHEAD)
        val shelf = lounge.shelf(*WRITTEN.map { it to Draft(content = tag, start = start) }.toTypedArray())
        WRITTEN.forEach { lounge.setCreatedAt(shelf[it], createdAt) }
        return shelf
    }

    private fun ties(sort: String, newestFirst: Boolean) {
        val tag = lounge.tag()
        val shelf = tiedShelf(tag, "2026-01-02 00:00:00")
        val params = listOf("keyword" to tag) + listOf("sort" to sort).filter { sort != NO_SORT }

        shelf.named(lounge.walk(params, 2)) shouldBe if (newestFirst) WRITTEN.reversed() else WRITTEN
    }

    private fun closedTies() {
        val tag = lounge.tag()
        val shelf = tiedShelf(tag, "2026-01-02 00:00:00")
        WRITTEN.forEach { lounge.setStatus(shelf[it], COMPLETED) }

        shelf.named(lounge.walk(listOf("keyword" to tag, "sort" to "deadline"), 2)) shouldBe WRITTEN.reversed()
    }

    private fun tiesWithoutConditions() {
        // Years no other test uses, so these posts open the newest and the oldest list.
        val newest = tiedShelf(lounge.tag(), "2037-01-01 00:00:00")
        val oldest = tiedShelf(lounge.tag(), "1999-01-01 00:00:00")

        firstFive(newest, emptyList()) shouldBe WRITTEN.reversed()
        firstFive(newest, listOf("sort" to "createdAt,desc")) shouldBe WRITTEN.reversed()
        firstFive(oldest, listOf("sort" to "createdAt,asc")) shouldBe WRITTEN
    }

    private fun firstFive(shelf: Shelf, params: List<Pair<String, String>>): List<String> =
        shelf.named((0..2).flatMap { lounge.uuids(lounge.page(params, it, 2)) }.take(WRITTEN.size))

    private fun wholeWalk(sort: String) {
        tiedShelf(lounge.tag(), "2026-01-02 00:00:00")
        val params = listOf("sort" to sort)

        val walked = lounge.walk(params, WALK_SIZE)

        walked.toSet().size shouldBe walked.size
        walked.size.toLong() shouldBe api.total(lounge.page(params, 0, 1))
    }

    companion object {
        private const val NO_SORT = "없음"
        private const val WALK_SIZE = 7
        private val WRITTEN = listOf("1", "2", "3", "4", "5")
        private val SORTED = mapOf(
            "createdAt,desc" to listOf("5", "4", "3", "2", "1"),
            "createdAt,asc" to listOf("1", "2", "3", "4", "5"),
            "views" to listOf("3", "1", "5", "4", "2"),
            "deadline" to listOf("2", "4", "1", "5", "3"),
        )

        /** Sort to whether equal posts come newest id first. */
        private val TIE_ORDERS = mapOf(
            NO_SORT to true, "createdAt,desc" to true, "createdAt,asc" to false, "joined,desc" to true,
            "joined,asc" to false, "views" to true, "views,asc" to true, "deadline" to true, "deadline,asc" to true,
        )
        private val WALKED_SORTS = listOf("createdAt,desc", "createdAt,asc", "joined,desc", "views", "deadline")
    }
}
