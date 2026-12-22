package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Shelf
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * The lounge filters: a post passes a category it left empty or shares a value with (AC4, AC6, AC21), the
 * "무관" rule of the etc category (AC5, AC15, AC22), the instant filter (AC14) and unknown values (AC8).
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
class LoungeFilterAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }

    /** One kind of post: at most one value per category. */
    private data class Kind(val gender: String?, val diet: String?, val etc: String?) {
        val wants: Map<String, List<String>>
            get() = mapOf("gender" to listOfNotNull(gender), "diet" to listOfNotNull(diet), "etc" to listOfNotNull(etc))
    }

    /** One request, with the rule of the intent written out as the expected answer. */
    private data class Asked(val gender: Set<String>, val diet: Set<String>, val etc: Set<String>) {
        val params: List<Pair<String, String>>
            get() = listOf("gender" to gender, "diet" to diet, "etc" to etc)
                .filter { it.second.isNotEmpty() }
                .map { (name, values) -> name to values.joinToString(",") }

        fun accepts(kind: Kind): Boolean = fits(kind.gender, gender) && fits(kind.diet, diet) &&
            (kind.etc == DONT_CARE || fits(kind.etc, etc - DONT_CARE))

        private fun fits(held: String?, asked: Set<String>) = asked.isEmpty() || held == null || held in asked
    }

    init {
        extensions(SpringExtension())

        given("AC4 성별 필터") {
            then("AC4 '여성'이면 여성 조건과 비운 글만 나온다") { genderFilter() }
            then("AC4 글쓴이의 성별이 아니라 글의 동행자 조건과 맞춘다") { postNotAuthor() }
        }
        given("AC6 나머지 항목의 필터") {
            CATEGORIES.forEach { (name, values) ->
                then("AC6 $name: 같은 값과 비운 글만 나온다") { categoryFilter(name, values.first, values.second) }
            }
        }
        given("AC5 기타 필터") { etcCases() }
        given("AC15 기타 필터로 '무관'") {
            then("AC15 '무관'만 보내면 기타 필터를 안 건 것과 같다") { dontCareIsNoFilter() }
            then("AC15 '무관'만 보내도 다른 항목의 필터는 그대로 적용된다") { dontCareKeepsOthers() }
        }
        given("AC6 여러 값과 여러 항목") {
            then("AC6 항목 안은 하나 이상, 항목끼리는 모두 맞는 글만 나온다(모든 조합)") { everyCombination() }
            then("AC6 값이 여러 개인 글은 그중 하나만 맞아도 나온다") { severalHeld() }
            then("AC6 값을 쉼표로 보내든 반복해서 보내든 결과가 같다") { bothListForms() }
        }
        given("AC21 식사습관 필터") {
            then("AC21 '비건'이면 '모든 음식을 잘 먹어요' 글은 안 나온다") { anythingIsAValue() }
        }
        given("AC22 '흡연'과 '비흡연자'를 함께 적은 글") {
            then("AC22 저장되고 두 필터에 모두 나온다") { smokeAndNotSmoke() }
        }
        given("AC14 글 유형 필터") {
            then("AC14 true면 번개만, false면 번개가 아닌 글만, 안 보내면 둘 다 나온다") { instantFilter() }
        }
        given("AC8 없는 필터 값") {
            UNKNOWN_VALUES.forEach { (name, value) ->
                then("AC8 $name=$value: 400이다") {
                    lounge.list(listOf(name to value)).status shouldBe HttpStatus.BAD_REQUEST.value()
                }
            }
        }
    }

    private fun wants(name: String, vararg values: String) = Draft(wants = mapOf(name to values.toList()))

    private fun genderFilter() {
        val shelf = lounge.shelf(
            "여성" to wants("gender", "F"), "남성" to wants("gender", "M"), "기타 성별" to wants("gender", "O"),
            "조건 없음" to Draft(), "빈 조건" to Draft(wants = emptyMap()), "나이만" to wants("age", "TWENTY"),
        )

        shelf.shown("gender" to "F") shouldContainExactlyInAnyOrder listOf("여성", "조건 없음", "빈 조건", "나이만")
    }

    private fun postNotAuthor() {
        val man = lounge.api.profiledUser()
        val wantsWoman = lounge.write(wants("gender", "F"), man).uuid
        val wantsAnyone = lounge.write(Draft(), man).uuid

        val forMen = lounge.walk(listOf("gender" to "M"))
        val forWomen = lounge.walk(listOf("gender" to "F"))

        forMen shouldNotContain wantsWoman
        forMen shouldContain wantsAnyone
        forWomen shouldContain wantsWoman
        forWomen shouldContain wantsAnyone
    }

    private fun categoryFilter(name: String, asked: String, other: String) {
        val shelf = lounge.shelf(
            "같은 값" to wants(name, asked), "다른 값" to wants(name, other),
            "조건 없음" to Draft(), "다른 항목만" to wants("gender", "F"),
        )

        shelf.shown(name to asked) shouldContainExactlyInAnyOrder listOf("같은 값", "조건 없음", "다른 항목만")
    }

    private fun etcShelf(): Shelf = lounge.shelf(
        "비흡연자" to wants("etc", NOT_SMOKE), "흡연" to wants("etc", "SMOKE"), "음주만" to wants("etc", "DRINK"),
        "무관" to wants("etc", DONT_CARE), "무관과 흡연" to wants("etc", DONT_CARE, "SMOKE"), "비움" to Draft(),
    )

    private suspend fun io.kotest.core.spec.style.scopes.BehaviorSpecGivenContainerScope.etcCases() {
        then("AC5 '비흡연자': 비흡연자, 무관, 비움만 나온다") {
            etcShelf().shown("etc" to NOT_SMOKE) shouldContainExactlyInAnyOrder
                listOf("비흡연자", "무관", "무관과 흡연", "비움")
        }
        then("AC5 '흡연': 무관 글도 나온다") {
            etcShelf().shown("etc" to "SMOKE") shouldContainExactlyInAnyOrder
                listOf("흡연", "무관", "무관과 흡연", "비움")
        }
        then("AC5 '음주': 무관 글도 나온다") {
            etcShelf().shown("etc" to "DRINK") shouldContainExactlyInAnyOrder
                listOf("음주만", "무관", "무관과 흡연", "비움")
        }
    }

    private fun dontCareIsNoFilter() {
        val shelf = etcShelf()

        shelf.shown("etc" to DONT_CARE) shouldBe shelf.shown()
        shelf.shown("etc" to DONT_CARE).size shouldBe 6
    }

    private fun dontCareKeepsOthers() {
        val shelf = lounge.shelf(
            "여성과 흡연" to Draft(wants = mapOf("gender" to listOf("F"), "etc" to listOf("SMOKE"))),
            "남성과 무관" to Draft(wants = mapOf("gender" to listOf("M"), "etc" to listOf(DONT_CARE))),
        )

        shelf.shown("gender" to "F", "etc" to DONT_CARE) shouldBe listOf("여성과 흡연")
    }

    private fun everyCombination() {
        val kinds = listOf("F", "M", null).flatMap { gender ->
            listOf("VEGAN", "ANYTHING", null).flatMap { diet ->
                listOf("SMOKE", NOT_SMOKE, DONT_CARE, null).map { etc -> Kind(gender, diet, etc) }
            }
        }
        val shelf = lounge.shelf(*kinds.map { "$it" to Draft(wants = it.wants) }.toTypedArray())

        everyRequest().forEach { asked ->
            withClue("$asked") {
                shelf.shown(*asked.params.toTypedArray()) shouldContainExactlyInAnyOrder
                    kinds.filter { asked.accepts(it) }.map { "$it" }
            }
        }
    }

    private fun everyRequest(): List<Asked> {
        val genders = listOf(emptySet(), setOf("F"), setOf("M"), setOf("F", "M"))
        val diets = listOf(emptySet(), setOf("VEGAN"), setOf("ANYTHING"), setOf("VEGAN", "ANYTHING"))
        val etcs = listOf(
            emptySet(), setOf("SMOKE"), setOf(NOT_SMOKE), setOf("SMOKE", NOT_SMOKE), setOf(DONT_CARE),
            setOf(DONT_CARE, "SMOKE"),
        )
        return genders.flatMap { gender -> diets.flatMap { diet -> etcs.map { Asked(gender, diet, it) } } }
    }

    private fun severalHeld() {
        val shelf = lounge.shelf(
            "사교적이고 자유로움" to wants("personalities", "SOCIAL", "FREE"),
            "신중함" to wants("personalities", "CAREFUL"),
        )

        shelf.shown("personalities" to "FREE") shouldBe listOf("사교적이고 자유로움")
        shelf.shown("personalities" to "FREE,BOLD") shouldBe listOf("사교적이고 자유로움")
        shelf.shown("personalities" to "SOCIAL,FREE") shouldBe listOf("사교적이고 자유로움")
    }

    private fun bothListForms() {
        val shelf = lounge.shelf(
            "이십대" to wants("age", "TWENTY"), "삼십대" to wants("age", "THIRTY"), "십대" to wants("age", "TEEN"),
        )

        shelf.shown("age" to "TWENTY,THIRTY") shouldContainExactlyInAnyOrder listOf("이십대", "삼십대")
        shelf.shown("age" to "TWENTY", "age" to "THIRTY") shouldContainExactlyInAnyOrder listOf("이십대", "삼십대")
    }

    private fun anythingIsAValue() {
        val shelf = lounge.shelf(
            "비건" to wants("diet", "VEGAN"), "모든 음식" to wants("diet", "ANYTHING"), "비움" to Draft(),
        )

        shelf.shown("diet" to "VEGAN") shouldContainExactlyInAnyOrder listOf("비건", "비움")
        shelf.shown("diet" to "ANYTHING") shouldContainExactlyInAnyOrder listOf("모든 음식", "비움")
    }

    private fun smokeAndNotSmoke() {
        val shelf = lounge.shelf("둘 다" to wants("etc", "SMOKE", NOT_SMOKE), "음주만" to wants("etc", "DRINK"))

        val saved = lounge.detail(shelf["둘 다"]).path("companionSpec").path("etc").map { it.asText() }

        saved shouldContainExactlyInAnyOrder listOf("SMOKE", NOT_SMOKE)
        shelf.shown("etc" to "SMOKE") shouldBe listOf("둘 다")
        shelf.shown("etc" to NOT_SMOKE) shouldBe listOf("둘 다")
        shelf.shown("etc" to "DRINK") shouldBe listOf("음주만")
    }

    private fun instantFilter() {
        val shelf = lounge.shelf("번개" to Draft(isInstant = true), "일반" to Draft(isInstant = false))

        shelf.shown("isInstant" to "true") shouldBe listOf("번개")
        shelf.shown("isInstant" to "false") shouldBe listOf("일반")
        shelf.shown() shouldContainExactlyInAnyOrder listOf("번개", "일반")
    }

    companion object {
        private const val DONT_CARE = "DONT_CARE"
        private const val NOT_SMOKE = Lounge.NOT_SMOKE

        /** Category to the requested value and another one. */
        private val CATEGORIES = mapOf(
            "age" to ("TWENTY" to "THIRTY"),
            "personalities" to ("SOCIAL" to "BOLD"),
            "travelStyles" to ("FOOD" to "SHOP"),
            "diet" to (Lounge.OTHER_DIET to "VEGETARIAN"),
        )
        private val UNKNOWN_VALUES = listOf(
            "gender" to "X", "gender" to "여성", "gender" to "F,X", "age" to "FIFTY", "personalities" to "NICE",
            "travelStyles" to "CAMPING", "diet" to "DONT_CARE", "etc" to "NOT_DRINK", "isInstant" to "maybe",
        )
    }
}
