package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.NOT_SMOKE
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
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

/**
 * Lounge filter rules for the seven designer preference values: single new personality filter (AC3),
 * NOT_DRINK filter with DONT_CARE and empty posts (AC4), and four or more personalities in the filter (AC6).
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
class DesignerLoungeFilterAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }

    init {
        extensions(SpringExtension())

        given("AC3 새 성격 값 하나 필터") {
            NEW_PERSONALITIES.forEach { value ->
                then("AC3 $value: 같은 값과 비운 글만 한 번씩 나온다") { singleNewPersonality(value) }
            }
        }
        given("AC4 NOT_DRINK 필터") {
            then("AC4 NOT_DRINK: 음주 안 함, 무관, 비움만 한 번씩 나온다") { notDrinkFilter() }
            then("AC4 DRINK: 음주 안 함 전용 글은 안 나오고 음주 포함, 무관, 비움은 나온다") { drinkFilter() }
            then("AC4 NOT_SMOKE: 음주 안 함 전용 글은 안 나오고 무관과 비움은 나온다") { notSmokeFilter() }
            then("AC4 DONT_CARE: 음주 안 함 글도 포함해 필터를 안 건 것과 같다") { dontCareFilter() }
        }
        given("AC6 새 값을 섞은 성격 4개 이상 필터") {
            then("AC6 쉼표로 보낸 4개는 200이고 넷 중 하나라도 맞거나 비운 글이 한 번씩 나온다") {
                fourPersonalitiesComma()
            }
            then("AC6 반복해 보낸 4개는 200이고 넷 중 하나라도 맞거나 비운 글이 한 번씩 나온다") {
                fourPersonalitiesRepeated()
            }
            then("AC6 새 성격 6개 모두 보내도 200이고 하나라도 맞거나 비운 글이 한 번씩 나온다") {
                allSixNewPersonalities()
            }
            then("AC6 성격 4개와 NOT_DRINK를 함께 보내도 200이고 두 항목 규칙이 모두 적용된다") {
                fourPersonalitiesWithNotDrink()
            }
        }
    }

    private fun wants(name: String, vararg values: String) = Draft(wants = mapOf(name to values.toList()))

    private fun singleNewPersonality(value: String) {
        val otherNew = NEW_PERSONALITIES.first { it != value }
        val shelf = lounge.shelf(
            "같은 값" to wants("personalities", value),
            "같은 값 포함" to wants("personalities", value, "SOCIAL"),
            "다른 새 값" to wants("personalities", otherNew),
            "옛 값 묶음" to wants("personalities", "SOCIAL", "FREE"),
            "조건 없음" to Draft(),
            "빈 조건" to Draft(wants = emptyMap()),
            "다른 항목만" to wants("gender", "F"),
        )

        shelf.shown("personalities" to value) shouldContainExactlyInAnyOrder
            listOf("같은 값", "같은 값 포함", "조건 없음", "빈 조건", "다른 항목만")
    }

    private fun etcShelf() = lounge.shelf(
        "음주 안 함" to wants("etc", NOT_DRINK),
        "음주" to wants("etc", DRINK),
        "음주 안 함과 음주" to wants("etc", NOT_DRINK, DRINK),
        "비흡연만" to wants("etc", NOT_SMOKE),
        "무관" to wants("etc", DONT_CARE),
        "무관과 음주" to wants("etc", DONT_CARE, DRINK),
        "비움" to Draft(),
    )

    private fun notDrinkFilter() {
        etcShelf().shown("etc" to NOT_DRINK) shouldContainExactlyInAnyOrder
            listOf("음주 안 함", "음주 안 함과 음주", "무관", "무관과 음주", "비움")
    }

    private fun drinkFilter() {
        etcShelf().shown("etc" to DRINK) shouldContainExactlyInAnyOrder
            listOf("음주", "음주 안 함과 음주", "무관", "무관과 음주", "비움")
    }

    private fun notSmokeFilter() {
        etcShelf().shown("etc" to NOT_SMOKE) shouldContainExactlyInAnyOrder
            listOf("비흡연만", "무관", "무관과 음주", "비움")
    }

    private fun dontCareFilter() {
        val shelf = etcShelf()
        shelf.shown("etc" to DONT_CARE) shouldContainExactlyInAnyOrder shelf.shown()
    }

    private fun fourPersonalitiesComma() {
        val asked = listOf("ACTIVE", "HUMOROUS", "SERIOUS", "SOCIAL")
        val shelf = lounge.shelf(
            "활동적" to wants("personalities", "ACTIVE"),
            "둘 맞음" to wants("personalities", "HUMOROUS", "SOCIAL"),
            "진지함" to wants("personalities", "SERIOUS"),
            "계획적" to wants("personalities", "ORGANIZED"),
            "비움" to Draft(),
        )
        val params = listOf("personalities" to asked.joinToString(","))

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("활동적", "둘 맞음", "진지함", "비움")
    }

    private fun fourPersonalitiesRepeated() {
        val asked = listOf("INDEPENDENT", "ORGANIZED", "SPONTANEOUS", "FREE")
        val shelf = lounge.shelf(
            "독립적" to wants("personalities", "INDEPENDENT"),
            "둘 맞음" to wants("personalities", "ORGANIZED", "SPONTANEOUS"),
            "자유로움" to wants("personalities", "FREE"),
            "다른 새 값" to wants("personalities", "ACTIVE"),
            "신중함" to wants("personalities", "CAREFUL"),
            "비움" to Draft(),
        )
        val params = asked.map { "personalities" to it }

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("독립적", "둘 맞음", "자유로움", "비움")
    }

    private fun allSixNewPersonalities() {
        val shelf = lounge.shelf(
            "새 값" to wants("personalities", "SPONTANEOUS"),
            "새 값 둘" to wants("personalities", "ACTIVE", "ORGANIZED"),
            "옛 값" to wants("personalities", "BOLD"),
            "비움" to Draft(),
        )
        val params = listOf("personalities" to NEW_PERSONALITIES.joinToString(","))

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("새 값", "새 값 둘", "비움")
    }

    private fun fourPersonalitiesWithNotDrink() {
        val shelf = lounge.shelf(
            "음주 안 함 맞음" to Draft(
                wants = mapOf("personalities" to listOf("ACTIVE"), "etc" to listOf(NOT_DRINK)),
            ),
            "무관 맞음" to Draft(
                wants = mapOf("personalities" to listOf("HUMOROUS", "SOCIAL"), "etc" to listOf(DONT_CARE)),
            ),
            "둘 다 비움" to Draft(),
            "성격만 비움" to wants("etc", NOT_DRINK),
            "기타만 비움" to wants("personalities", "SERIOUS"),
            "성격 불일치" to Draft(
                wants = mapOf("personalities" to listOf("ORGANIZED"), "etc" to listOf(NOT_DRINK)),
            ),
            "기타 불일치" to Draft(
                wants = mapOf("personalities" to listOf("ACTIVE"), "etc" to listOf(DRINK)),
            ),
        )
        val params = listOf("personalities" to "ACTIVE,HUMOROUS,SERIOUS,SOCIAL", "etc" to NOT_DRINK)

        lounge.list(params).status shouldBe HttpStatus.OK.value()
        shelf.shown(*params.toTypedArray()) shouldContainExactlyInAnyOrder
            listOf("음주 안 함 맞음", "무관 맞음", "둘 다 비움", "성격만 비움", "기타만 비움")
    }

    companion object {
        private const val NOT_DRINK = "NOT_DRINK"
        private const val DRINK = "DRINK"
        private const val DONT_CARE = "DONT_CARE"
        private val NEW_PERSONALITIES = listOf(
            "ACTIVE", "HUMOROUS", "SERIOUS", "INDEPENDENT", "ORGANIZED", "SPONTANEOUS",
        )
    }
}
