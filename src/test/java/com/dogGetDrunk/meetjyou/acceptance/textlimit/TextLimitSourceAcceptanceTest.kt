package com.dogGetDrunk.meetjyou.acceptance.textlimit

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.io.File

private const val SOURCE_ROOT = "src/main/java/com/dogGetDrunk/meetjyou"

private const val PLAN_TITLE = "PlanFields.TITLE_MAX_LENGTH"
private const val DESTINATION = "TravelDestination.NAME_MAX_LENGTH"
private const val PLAN_MEMO = "Plan.MEMO_MAX_LENGTH"
private const val MARKER_PLACE = "MarkerFields.PLACE_MAX_LENGTH"
private const val MARKER_MEMO = "Marker.MEMO_MAX_LENGTH"
private const val POST_TITLE_INPUT = "Post.TITLE_MAX_LENGTH"
private const val POST_TITLE_COLUMN = "Post.TITLE_COLUMN_LENGTH"
private const val POST_CONTENT = "Post.CONTENT_MAX_LENGTH"
private const val NOTE = "CompanionApplication.NOTE_MAX_LENGTH"

private val BLOCK_COMMENT = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
private val LINE_COMMENT = Regex("""//[^\n]*""")
private val DECLARATION = Regex("""\bva[lr]\s+\w+""")
private val SIZE_MAX = Regex("""\bSize\s*\([^()]*\bmax\s*=\s*([\w.]+)""")
private val COLUMN_LENGTH = Regex("""\bColumn\s*\([^()]*\blength\s*=\s*([\w.]+)""")

/** One limited field: where it is declared and the constant its annotation has to name. */
private data class LimitedField(val path: String, val property: String, val constant: String)

private val REQUEST_FIELDS = listOf(
    LimitedField("plan/dto/CreatePlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("companion/plan/UpdatePartyPlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("plan/dto/CreatePlanRequest.kt", "location", DESTINATION),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "location", DESTINATION),
    LimitedField("companion/plan/UpdatePartyPlanRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/CreatePartyRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/UpdatePartyInfoRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/CompanionInfoRequest.kt", "location", DESTINATION),
    LimitedField("plan/dto/CreatePlanRequest.kt", "memo", PLAN_MEMO),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "memo", PLAN_MEMO),
    LimitedField("plan/dto/CreateMarkerRequest.kt", "place", MARKER_PLACE),
    LimitedField("plan/dto/CreateMarkerRequest.kt", "memo", MARKER_MEMO),
    LimitedField("post/dto/CreatePostRequest.kt", "title", POST_TITLE_INPUT),
    LimitedField("post/dto/UpdatePostRequest.kt", "title", POST_TITLE_INPUT),
    LimitedField("companion/dto/CreatePartyRequest.kt", "name", POST_TITLE_INPUT),
    LimitedField("companion/dto/UpdatePartyNameRequest.kt", "name", POST_TITLE_INPUT),
    LimitedField("post/dto/CreatePostRequest.kt", "content", POST_CONTENT),
    LimitedField("post/dto/UpdatePostRequest.kt", "content", POST_CONTENT),
    LimitedField("companion/dto/JoinPartyRequest.kt", "applicationNote", NOTE),
)

private val ENTITY_FIELDS = listOf(
    LimitedField("plan/PlanFields.kt", "title", PLAN_TITLE),
    LimitedField("plan/PlanFields.kt", "destination", DESTINATION),
    LimitedField("plan/Plan.kt", "memo", PLAN_MEMO),
    LimitedField("plan/MarkerFields.kt", "place", MARKER_PLACE),
    LimitedField("plan/Marker.kt", "memo", MARKER_MEMO),
    LimitedField("post/Post.kt", "title", POST_TITLE_COLUMN),
    LimitedField("post/Post.kt", "content", POST_CONTENT),
    LimitedField("post/Post.kt", "destination", DESTINATION),
    LimitedField("companion/application/CompanionApplication.kt", "note", NOTE),
)

/** The annotations of [property]: the text between the declaration before it and its own. */
private fun annotationsOf(source: String, property: String): String {
    val own = Regex("""\bva[lr]\s+$property\s*:""").find(source) ?: return ""
    val before = source.substring(0, own.range.first)
    val previousEnd = DECLARATION.findAll(before).lastOrNull()?.range?.last ?: -1
    return before.substring(previousEnd + 1)
}

/** `Owner.NAME`, however the file writes it: qualified, through an import, or bare inside the owner. */
private fun qualified(written: String, source: String, file: File): String {
    val parts = written.split('.').filter { it != "Companion" }
    if (parts.size > 1) return parts.takeLast(2).joinToString(".")
    val imported = Regex("""import\s+([\w.]+)\.${parts.single()}\b""").find(source)?.groupValues?.get(1)
    val owner = imported?.split('.')?.last { it != "Companion" } ?: file.nameWithoutExtension
    return "$owner.${parts.single()}"
}

private fun declaredLimit(field: LimitedField, limit: Regex): String? {
    val file = File("$SOURCE_ROOT/${field.path}")
    val source = file.readText().replace(BLOCK_COMMENT, " ").replace(LINE_COMMENT, " ")
    val written = limit.find(annotationsOf(source, field.property))?.groupValues?.get(1)
    return written?.let { qualified(it, source, file) }
}

/**
 * AC18: each limited text has one constant, named by its request DTOs and its entity. A constant becomes a
 * number when it is compiled, so only the source text can show it. The post title is the one exception:
 * its input limit is shorter than its column.
 */
class TextLimitSourceAcceptanceTest : BehaviorSpec({
    given("AC18 글자 수 제한이 있는 요청 DTO의 필드") {
        REQUEST_FIELDS.forEach { field ->
            then("AC18 ${field.path} 의 ${field.property} 는 @Size에 ${field.constant} 를 쓴다") {
                withClue("@Size(max) of ${field.property} in ${field.path}") {
                    declaredLimit(field, SIZE_MAX) shouldBe field.constant
                }
            }
        }
    }
    given("AC18 글자 수 제한이 있는 엔티티의 필드") {
        ENTITY_FIELDS.forEach { field ->
            then("AC18 ${field.path} 의 ${field.property} 는 @Column에 ${field.constant} 를 쓴다") {
                withClue("@Column(length) of ${field.property} in ${field.path}") {
                    declaredLimit(field, COLUMN_LENGTH) shouldBe field.constant
                }
            }
        }
    }
})
