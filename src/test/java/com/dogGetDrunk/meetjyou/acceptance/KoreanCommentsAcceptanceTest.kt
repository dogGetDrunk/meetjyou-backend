package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.KoreanComments
import com.dogGetDrunk.meetjyou.convention.SourceText
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder

// The project's line reference check reads this file too, so no literal joins a file name and a line.
private fun at(path: String, line: Int): String = "$path:$line"

class KoreanCommentsAcceptanceTest : BehaviorSpec({

    given("AC9 comments with two or more consecutive Hangul words outside quotes") {
        `when`("line comments separate Hangul words with space, slash, parentheses, or comma") {
            then("AC9 reports the path and line of every offending line") {
                val source = SourceText(
                    "Sample.kt",
                    """
                    package sample
                    // 여행 동행
                    // 지역/장소
                    // 지역(시도)
                    // 지역, 장소
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("Sample.kt", 2),
                    at("Sample.kt", 3),
                    at("Sample.kt", 4),
                    at("Sample.kt", 5),
                )
            }
        }

        `when`("block comments and KDoc contain consecutive Hangul words") {
            then("AC9 reports the exact comment lines") {
                val source = SourceText(
                    "Docs.kt",
                    """
                    package sample
                    /* 여행 동행 설명 */
                    /**
                     * 동행 목록 조회
                     */
                    class Docs
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("Docs.kt", 2),
                    at("Docs.kt", 4),
                )
            }
        }

        `when`("an exception phrase shares a line with other Korean words") {
            then("AC9 blanks only the exception phrase and still flags the line") {
                val source = SourceText(
                    "RegionDoc.kt",
                    """
                    package sample
                    // 수원시 장안구 검색 결과
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source), setOf("수원시 장안구")) shouldContainExactly
                    listOf(at("RegionDoc.kt", 2))
            }
        }

        `when`("a quoted Korean phrase shares a line with unquoted consecutive Hangul words") {
            then("AC9 still reports the line") {
                val source = SourceText(
                    "Mixed.kt",
                    """
                    package sample
                    // "예시" 실제 설명
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactly listOf(at("Mixed.kt", 2))
            }
        }
    }

    given("AC10 allowed comments and code strings") {
        `when`("comments hold English, a single Hangul word, quoted Korean, or English between Hangul words") {
            then("AC10 reports nothing") {
                val source = SourceText(
                    "Allowed.kt",
                    """
                    package sample
                    // English comment only
                    // returns 동행 list
                    // example: "여행 동행 찾기"
                    // label '여행 동행'
                    // field `여행 동행`
                    // 첫째 and 둘째
                    val label = "여행 동행 찾기"
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)).shouldBeEmpty()
            }
        }

        `when`("a comment or KDoc contains only an exact exception phrase") {
            then("AC10 reports nothing") {
                val source = SourceText(
                    "ExceptionOnly.kt",
                    """
                    package sample
                    // 수원시 장안구
                    /**
                     * 수원시 장안구
                     */
                    class ExceptionOnly
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source), setOf("수원시 장안구")).shouldBeEmpty()
            }
        }
    }
})
