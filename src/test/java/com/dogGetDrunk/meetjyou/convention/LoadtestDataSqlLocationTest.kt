package com.dogGetDrunk.meetjyou.convention

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import java.io.File

private const val TOOL_SOURCES = "src/loadtestData/kotlin"

// A string literal that starts a SQL statement. Fragments such as "(:list)" or a bare table name
// do not match; only statement keywords at the start of a literal or right after an interpolation.
private val STATEMENT_IN_LITERAL = Regex(
    """"\s*(?:SELECT|INSERT|UPDATE|DELETE|ANALYZE|CREATE|DROP|SET|TRUNCATE|ALTER)\s""",
    RegexOption.IGNORE_CASE,
)

/**
 * The load-test data tool runs against the production database after a human reads the SQL it will
 * send. That review only works if every statement lives in the tool's SQL resource files
 * (src/loadtestData/resources/loadtestdata), so none may be written inside its Kotlin code.
 */
class LoadtestDataSqlLocationTest : BehaviorSpec({
    Given("부하 테스트 데이터 도구의 Kotlin 코드") {
        val sources = File(TOOL_SOURCES).walkTopDown().filter { it.extension == "kt" }.toList()

        Then("SQL 문장을 코드 안에서 만들지 않는다 (SQL은 리소스 파일에만)") {
            sources.shouldNotBeEmpty()
            val offenders = sources.flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> STATEMENT_IN_LITERAL.containsMatchIn(line) }
                    .map { (index, line) -> "${file.path} line ${index + 1}: ${line.trim()}" }
            }
            withClue(offenders.joinToString("\n")) { offenders.shouldBeEmpty() }
        }
    }
})
