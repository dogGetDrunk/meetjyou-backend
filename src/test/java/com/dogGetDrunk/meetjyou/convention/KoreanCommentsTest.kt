package com.dogGetDrunk.meetjyou.convention

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

private const val SAMPLE_PATH = "a/Sample.kt"

class KoreanCommentsTest : BehaviorSpec({

    fun isFlagged(comment: String, exceptions: Set<String> = emptySet()): Boolean =
        KoreanComments.find(listOf(SourceText(SAMPLE_PATH, "$comment\nval a = 1")), exceptions).isNotEmpty()

    given("한국어 낱말이 이어진 주석") {
        listOf(
            "// 이미 인증됨",
            "/** English first, then 두 낱말 here. */",
            "// don't touch 이 값 since it isn't ours",
        ).forEach { then("$it 는 찾는다") { isFlagged(it) shouldBe true } }
        then("여러 줄 주석은 그 줄 번호로 알려 준다") {
            val source = SourceText(SAMPLE_PATH, "/**\n * English\n * 한국어 문장\n */\nval a = 1")
            KoreanComments.find(listOf(source)) shouldBe listOf("$SAMPLE_PATH:3")
        }
    }

    given("영어 주석") {
        listOf(
            "// A 관광공사 place, never stored",
            "// a common word like '강남 카페' matches",
            "// shown as \"출처 표시\" in the app",
        ).forEach { then("$it 는 찾지 않는다") { isFlagged(it) shouldBe false } }
        then("코드 속 문자열은 주석이 아니다") { isFlagged("val b = \"이미 // 인증 있음\"") shouldBe false }
    }

    given("예외로 적은 명칭") {
        then("그 명칭만 가리고 같은 줄의 다른 한국어는 찾는다") {
            isFlagged("// 무도 유흥 주점", setOf("무도 유흥 주점")) shouldBe false
            isFlagged("// 무도 유흥 주점 여기는 제외함", setOf("무도 유흥 주점")) shouldBe true
        }
    }
})
