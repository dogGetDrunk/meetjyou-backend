package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.COMPLETED
import com.fasterxml.jackson.databind.JsonNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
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

/**
 * What the new conditions must leave as it was: the plain list (AC1), hidden drafts staying out of every
 * list (AC10) and the sign-in requirement (AC18).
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
class LoungeListAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }
    private val api get() = lounge.api

    init {
        extensions(SpringExtension())

        given("AC1 검색어와 필터 없이 조회") {
            then("AC1 조건이 다른 글이 모두 최신순으로 나온다") { everyKindNewestFirst() }
            then("AC1 아무것도 안 보내면 최신순 10개짜리 첫 쪽과 같다") { defaultPage() }
            then("AC1 글 하나의 내용은 조건을 걸어도 같고 상세 조회와 같은 항목을 가진다") { sameCard() }
        }
        given("AC10 모집글 없는 옛 파티") {
            then("AC10 검색어, 필터, 정렬에 맞아도 나오지 않고 전체 개수에도 없다") { draftStaysOut() }
            then("AC10 모집글로 공개하면 나온다") { publishedDraftAppears() }
        }
        given("AC18 로그인하지 않은 조회") {
            ANONYMOUS_REQUESTS.forEach { (name, params) ->
                then("AC18 $name: 401이다") {
                    lounge.list(params, token = null).status shouldBe HttpStatus.UNAUTHORIZED.value()
                }
            }
        }
    }

    private fun everyKindNewestFirst() {
        val shelf = lounge.shelf(
            "조건 없음" to Draft(),
            "조건 있음" to Draft(wants = mapOf("gender" to listOf("F"), "etc" to listOf("SMOKE"))),
            "번개" to Draft(isInstant = true),
            "모집 완료" to Draft(),
            "이미 출발" to Draft(),
        )
        lounge.setStatus(shelf["모집 완료"], COMPLETED)
        lounge.moveStart(shelf["이미 출발"], lounge.kstMidnight(-3))
        listOf("조건 없음", "조건 있음", "번개", "모집 완료", "이미 출발").forEachIndexed { index, label ->
            lounge.setCreatedAt(shelf[label], "2026-01-05 00:00:0$index")
        }

        shelf.shown() shouldBe listOf("이미 출발", "모집 완료", "번개", "조건 있음", "조건 없음")
    }

    private fun defaultPage() {
        repeat(DEFAULT_SIZE + 1) { lounge.write() }

        val plain = api.ok(lounge.list(emptyList()))

        lounge.uuids(plain).size shouldBe DEFAULT_SIZE
        lounge.uuids(plain) shouldBe lounge.uuids(lounge.page(listOf("sort" to "createdAt,desc"), 0, DEFAULT_SIZE))
        api.total(plain) shouldBe lounge.walk(emptyList()).size.toLong()
    }

    private fun sameCard() {
        val tag = lounge.tag()
        val listing = lounge.write(Draft(content = tag, wants = mapOf("gender" to listOf("F"))))
        val detailKeys = lounge.detail(listing).fieldNames().asSequence().toSet()

        val plain = card(listing.uuid, emptyList())
        val filtered = card(listing.uuid, listOf("keyword" to tag, "gender" to "F", "sort" to "views"))

        filtered shouldBe plain
        plain.fieldNames().asSequence().toSet() shouldBe detailKeys
    }

    private fun card(uuid: String, params: List<Pair<String, String>>): JsonNode =
        api.items(lounge.page(params, 0, BIG_PAGE)).single { it.path("uuid").asText() == uuid }

    private fun draftStaysOut() {
        val tag = lounge.tag()
        val host = api.user()
        val party = api.newCompanion(host, name = tag)
        val draft = (api.postRow(party) ?: error("no row for the draft")).uuid.toString()

        val found = lounge.page(listOf("keyword" to tag), 0, BIG_PAGE)
        api.total(found) shouldBe 0L
        lounge.uuids(found) shouldBe emptyList()
        LISTS.forEach { params -> withClue("$params") { lounge.walk(params) shouldNotContain draft } }
    }

    private fun publishedDraftAppears() {
        val tag = lounge.tag()
        val host = api.user()
        val party = api.newCompanion(host, name = tag)
        api.ok(api.publish(host, party, title = tag))
        val post = (api.postRow(party) ?: error("no row for the post")).uuid.toString()

        lounge.walk(listOf("keyword" to tag)) shouldBe listOf(post)
        lounge.walk(listOf("sort" to "deadline")) shouldContain post
    }

    companion object {
        private const val DEFAULT_SIZE = 10
        private const val BIG_PAGE = 500
        private val LISTS = listOf(
            emptyList(), listOf("gender" to "F"), listOf("etc" to "SMOKE"), listOf("isInstant" to "false"),
            listOf("sort" to "views"), listOf("sort" to "deadline"),
        )
        private val ANONYMOUS_REQUESTS = mapOf(
            "조건 없음" to emptyList(),
            "검색어" to listOf("keyword" to "부산"),
            "필터와 정렬" to listOf("gender" to "F", "isInstant" to "true", "sort" to "views"),
        )
    }
}
