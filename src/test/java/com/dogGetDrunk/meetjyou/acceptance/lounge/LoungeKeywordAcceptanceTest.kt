package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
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
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/** The lounge keyword: where it looks (AC2), special characters (AC9), blank and too long input (AC17). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class LoungeKeywordAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }

    init {
        extensions(SpringExtension())

        given("AC2 검색어가 든 곳") {
            then("AC2 제목, 내용, 여행지 이름, 지역 이름 중 하나에 든 글만 나온다") { fourPlaces() }
            then("AC2 지역 이름은 그 지역과 그 아래 지역의 글을 찾고 미지정은 찾지 않는다") { regions() }
            then("AC2 영문은 대소문자를 가리지 않는다") { letterCase() }
        }
        given("AC9 검색어의 특수 문자") {
            SYMBOLS.forEach { symbol ->
                then("AC9 '$symbol' 글자를 그대로 찾는다") { literal(symbol) }
            }
        }
        given("AC17 검색어의 길이") {
            BLANKS.forEach { (name, blank) ->
                then("AC17 $name: 검색하지 않은 것과 같다") { blankIsNoSearch(blank) }
            }
            then("AC17 1글자와 50글자는 찾고, 앞뒤 공백은 길이에 넣지 않는다") { withinTheLimit() }
            then("AC17 51글자는 400이다") { overTheLimit() }
        }
    }

    private fun fourPlaces() {
        val shelf = lounge.shelf(
            "제목" to Draft(title = "가자 부산 여행"),
            "내용" to Draft(content = "이번에 부산에서 놀아요"),
            "여행지" to Draft(location = "부산역"),
            "지역" to Draft(location = "해운대", regionCode = HAEUNDAE),
            "없음" to Draft(title = "강릉 여행", content = "강릉에서 놀아요", location = "강릉역"),
        )

        shelf.shown("keyword" to "부산") shouldContainExactlyInAnyOrder listOf("제목", "내용", "여행지", "지역")
    }

    private fun regions() {
        val shelf = lounge.shelf(
            "부산" to Draft(regionCode = BUSAN), "해운대구" to Draft(regionCode = HAEUNDAE),
            "수원시" to Draft(regionCode = SUWON), "장안구" to Draft(regionCode = JANGAN), "미지정" to Draft(),
        )

        REGION_KEYWORDS.forEach { (keyword, expected) ->
            withClue(keyword) { shelf.shown("keyword" to keyword) shouldContainExactlyInAnyOrder expected }
        }
    }

    private fun letterCase() {
        val tag = lounge.tag()
        val shelf = lounge.shelf(
            "대문자 제목" to Draft(title = tag.uppercase()),
            "소문자 내용" to Draft(content = "go $tag now"),
            "섞인 여행지" to Draft(location = tag.replaceFirstChar { it.uppercase() }),
            "없음" to Draft(),
        )

        listOf(tag, tag.uppercase(), tag.replaceFirstChar { it.uppercase() }).forEach { keyword ->
            withClue(keyword) {
                shelf.shown("keyword" to keyword) shouldContainExactlyInAnyOrder
                    listOf("대문자 제목", "소문자 내용", "섞인 여행지")
            }
        }
    }

    private fun literal(symbol: String) {
        val tag = lounge.tag()
        val exact = "$tag${symbol}끝"
        val shelf = lounge.shelf(
            "제목" to Draft(title = exact), "내용" to Draft(content = exact), "여행지" to Draft(location = exact),
            "다른 글자" to Draft(title = "$tag-끝", content = "${tag}가나끝", location = "${tag}x끝"),
            "글자 없음" to Draft(title = "${tag}끝", content = "${tag}끝", location = "${tag}끝"),
        )

        listOf(exact, "$tag$symbol", "${symbol}끝", symbol).forEach { keyword ->
            withClue(keyword) {
                shelf.shown("keyword" to keyword) shouldContainExactlyInAnyOrder listOf("제목", "내용", "여행지")
            }
        }
    }

    private fun blankIsNoSearch(blank: String) {
        lounge.shelf("글 하나" to Draft(), "글 둘" to Draft(isInstant = true))

        lounge.walk(listOf("keyword" to blank)) shouldBe lounge.walk(emptyList())
    }

    private fun withinTheLimit() {
        val longest = lounge.tag().padEnd(LIMIT, '가')
        val shelf = lounge.shelf("긴 여행지" to Draft(location = longest), "없음" to Draft())

        shelf.shown("keyword" to longest) shouldBe listOf("긴 여행지")
        shelf.shown("keyword" to "  $longest  ") shouldBe listOf("긴 여행지")
        shelf.shown("keyword" to longest.take(1)).contains("긴 여행지") shouldBe true
    }

    private fun overTheLimit() {
        listOf("가".repeat(LIMIT + 1), " ${"a".repeat(LIMIT + 1)} ").forEach { keyword ->
            lounge.list(listOf("keyword" to keyword)).status shouldBe HttpStatus.BAD_REQUEST.value()
        }
    }

    companion object {
        private const val LIMIT = 50
        private const val BUSAN = "26"
        private const val HAEUNDAE = "26350"
        private const val SUWON = "41110"
        private const val JANGAN = "41111"
        private val SYMBOLS = listOf("%", "_", "\\", "!", "|", "'")
        private val BLANKS = mapOf("빈 글자" to "", "빈칸 하나" to " ", "빈칸과 탭" to " \t ", "빈칸 51개" to " ".repeat(LIMIT + 1))
        private val REGION_KEYWORDS = mapOf(
            "부산" to listOf("부산", "해운대구"),
            "광역시" to listOf("부산", "해운대구"),
            "해운대구" to listOf("해운대구"),
            "경기" to listOf("수원시", "장안구"),
            "경기도 수원" to listOf("수원시", "장안구"),
            "경기도수원" to listOf("수원시", "장안구"),
            "장안" to listOf("장안구"),
            "미지정" to emptyList(),
        )
    }
}
