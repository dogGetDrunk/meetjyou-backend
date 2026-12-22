package com.dogGetDrunk.meetjyou.acceptance.convention

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Paths

private const val RULES_DIR = ".claude/rules"
private const val FENCE = "---"
private const val PATHS_KEY = "paths:"

// Build output and hidden folders hold no source; the rule globs point at the code.
private val SKIPPED_DIRS = setOf("build", "out", "node_modules")

private fun frontMatter(lines: List<String>): List<String> {
    if (lines.firstOrNull()?.trim() != FENCE) return emptyList()
    val end = lines.drop(1).indexOfFirst { it.trim() == FENCE }
    return if (end < 0) emptyList() else lines.subList(1, end + 1)
}

private fun globsOf(file: File): List<String> =
    frontMatter(file.readLines())
        .dropWhile { it.trim() != PATHS_KEY }
        .drop(1)
        .takeWhile { it.trimStart().startsWith("-") }
        .map { it.trim().removePrefix("-").trim().removeSurrounding("\"").removeSurrounding("'") }

private fun projectFiles(root: File): List<String> =
    root.walkTopDown()
        .onEnter { dir -> dir == root || (!dir.name.startsWith(".") && dir.name !in SKIPPED_DIRS) }
        .filter { it.isFile }
        .map { it.relativeTo(root).invariantSeparatorsPath }
        .toList()

private fun matchesAny(glob: String, files: List<String>): Boolean {
    val matcher = FileSystems.getDefault().getPathMatcher("glob:$glob")
    return files.any { matcher.matches(Paths.get(it)) }
}

/** AC5: every `paths:` glob of the module rule files still loads its rules, i.e. matches a real file. */
class RulePathsAcceptanceTest : BehaviorSpec({
    Given("AC5 .claude/rules 규칙 파일의 paths:") {
        Then("AC5 모든 패턴이 실제 파일 하나 이상과 맞는다") {
            val root = File(".").canonicalFile
            val rules = File(root, RULES_DIR).listFiles()?.filter { it.extension == "md" }.orEmpty()
            val globs = rules.associate { it.name to globsOf(it) }.filterValues { it.isNotEmpty() }
            // An empty scan (wrong working directory) would pass vacuously.
            withClue("no rule file with paths: under ${root.path}") { globs.isNotEmpty() shouldBe true }
            val files = projectFiles(root)

            val unmatched = globs.flatMap { (rule, patterns) ->
                patterns.filterNot { matchesAny(it, files) }.map { "$rule: $it" }
            }

            unmatched shouldBe emptyList()
        }
    }
})
