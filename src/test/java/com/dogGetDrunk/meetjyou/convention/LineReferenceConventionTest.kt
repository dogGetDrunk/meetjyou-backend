package com.dogGetDrunk.meetjyou.convention

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Files that stay with the code (comments, docs, rules, CLAUDE.md) must point at code by path and
 * symbol name, never by line number: a small edit nearby shifts the lines and the reference turns
 * silently wrong. Records fixed to a point in time (task folders, ADRs, the gap log) keep theirs.
 */
class LineReferenceConventionTest : BehaviorSpec({
    Given("레포가 관리하는 상시 파일") {
        Then("줄 번호로 코드를 가리키지 않는다") {
            val files = repositoryFiles()
            // An empty scan (git missing, wrong working directory) would pass vacuously.
            files.shouldNotBeEmpty()
            val violations = files.filterNot { isExcluded(it) }.flatMap { findViolations(it) }
            if (violations.isNotEmpty()) {
                throw AssertionError(buildFailureMessage(violations))
            }
        }
    }

    Given("줄 번호 참조 모양") {
        LINE_REFERENCE_EXAMPLES.forEach { line ->
            Then("위반으로 판정한다: $line") {
                isLineReference(line) shouldBe true
            }
        }
    }

    Given("줄 번호가 아닌 콜론과 숫자") {
        NOT_LINE_REFERENCE_EXAMPLES.forEach { line ->
            Then("통과시킨다: $line") {
                isLineReference(line) shouldBe false
            }
        }
    }

    Given("시점 기록 경로") {
        EXCLUDED_EXAMPLES.forEach { path ->
            Then("검사에서 뺀다: $path") {
                isExcluded(path) shouldBe true
            }
        }
        INCLUDED_EXAMPLES.forEach { path ->
            Then("검사한다: $path") {
                isExcluded(path) shouldBe false
            }
        }
    }
})

private const val SELF_PATH = "src/test/java/com/dogGetDrunk/meetjyou/convention/LineReferenceConventionTest.kt"
// Brick folders (.mortar/bricks/) replaced .pipeline/tasks/ as the task folders; both are point-in-time records.
private val EXCLUDED_PREFIXES = listOf(".pipeline/tasks/", ".mortar/bricks/", "docs/adr/")
private val EXCLUDED_FILES = setOf("docs/agent-process/gap-log.md", SELF_PATH)

// Extensions are listed rather than matched as any word: "db.example:3306" (host and port) has the
// same dot-word-colon-digits shape and must not count.
private val FILE_EXTENSIONS = listOf(
    "kt", "kts", "java", "md", "yml", "yaml", "sql", "py", "sh", "gradle",
    "properties", "xml", "toml", "json", "conf", "html", "js", "ts", "txt",
).joinToString("|")
private val EXTENSIONLESS_FILES = listOf("Dockerfile", "Makefile").joinToString("|")

private val LINE_REFERENCE_PATTERNS = listOf(
    Regex("""(?:\.(?:$FILE_EXTENSIONS)|\b(?:$EXTENSIONLESS_FILES)):\d+"""),
    Regex("""\d+\s*번째\s*줄"""),
    Regex("""#L\d+"""),
)

private const val FAILURE_GUIDE =
    "Point at code by path and symbol name (function, class, constant), not by line number."
private const val NUL_BYTE: Byte = 0
private const val GIT_TIMEOUT_SECONDS = 30L

private val LINE_REFERENCE_EXAMPLES = listOf(
    "CompanionService.kt:243",
    "party/CompanionService.kt:180~",
    "Foo.kt:12-20",
    "README.md:3",
    "application.yml:10",
    "V1__init.sql:5",
    "deploy.sh:7",
    "Dockerfile:12",
    "파일:37번째 줄",
    "https://github.com/o/r/blob/main/a/B.kt#L12",
)

private val NOT_LINE_REFERENCE_EXAMPLES = listOf(
    "04:30",
    "2026-12-06T10:00:00Z",
    "\"+09:00\"",
    "http://localhost:8080",
    "jdbc:mysql://db.example:3306/app",
    "\"80:80\"",
    "mysql:8.0",
    "amazoncorretto:21.0.12",
    "\"io.mockk:mockk:1.13.12\"",
    "{\"lat\":37.5,\"idx\":3}",
    "\${JWT_ROTATION_OVERLAP_SECONDS:30}",
    "1:1",
    "1,000행",
    "놓친 층: L1",
    "argv[1:]",
    "accept-version:1.2",
    // A bare line number without a file name looks the same as a port alone, so neither is caught.
    "포트 `:8080`",
)

private val EXCLUDED_EXAMPLES = listOf(
    ".pipeline/tasks/x/spec.md",
    ".mortar/bricks/x/logs/impl-verify-r1.md",
    "docs/adr/0002-a.md",
    "docs/agent-process/gap-log.md",
)
private val INCLUDED_EXAMPLES = listOf(
    ".pipeline/project.yaml",
    "docs/spec/feature-gap.md",
    "docs/agent-process/README.md",
    "CLAUDE.md",
)

private data class Violation(val path: String, val lineNumber: Int, val text: String)

private fun isLineReference(line: String): Boolean = LINE_REFERENCE_PATTERNS.any { it.containsMatchIn(line) }

private fun isExcluded(path: String): Boolean =
    path in EXCLUDED_FILES || EXCLUDED_PREFIXES.any { path.startsWith(it) }

/** Tracked files plus new ones not yet added, so a local build catches them before the commit. */
private fun repositoryFiles(): List<String> {
    val process = ProcessBuilder("git", "ls-files", "-z", "--cached", "--others", "--exclude-standard")
        .redirectErrorStream(false)
        .start()
    val output = process.inputStream.bufferedReader().readText()
    val finished = process.waitFor(GIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    if (!finished || process.exitValue() != 0) {
        throw AssertionError("git ls-files failed; the line reference check needs a git working tree")
    }
    return output.split('\u0000').filter { it.isNotEmpty() }.distinct()
}

private fun findViolations(path: String): List<Violation> {
    val text = readTextOrNull(File(path)) ?: return emptyList()
    return text.lines()
        .withIndex()
        .filter { (_, line) -> isLineReference(line) }
        .map { (index, line) -> Violation(path, index + 1, line.trim()) }
}

/** Null for a file listed by git but deleted in the working tree, and for a binary file. */
private fun readTextOrNull(file: File): String? {
    if (!file.isFile) return null
    val bytes = file.readBytes()
    return if (bytes.contains(NUL_BYTE)) null else String(bytes, Charsets.UTF_8)
}

private fun buildFailureMessage(violations: List<Violation>): String {
    val excluded = "Excluded records: $EXCLUDED_PREFIXES $EXCLUDED_FILES"
    val lines = violations.joinToString("\n") { "${it.path}:${it.lineNumber}: ${it.text}" }
    return "$FAILURE_GUIDE\n$excluded\n${violations.size} line references:\n$lines"
}
