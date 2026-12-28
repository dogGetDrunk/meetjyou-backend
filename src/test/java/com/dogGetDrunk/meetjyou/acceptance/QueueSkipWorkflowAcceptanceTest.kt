package com.dogGetDrunk.meetjyou.acceptance

import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpServer
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.yaml.snakeyaml.Yaml
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

@Suppress("UNCHECKED_CAST")
class QueueSkipWorkflowAcceptanceTest : BehaviorSpec({
    val tempRoot = Files.createTempDirectory("queue-skip-workflow-acceptance")
    val workflow = Yaml().load<Map<Any, Any>>(File(CI_WORKFLOW_PATH).readText())
    val onSection = (workflow["on"] ?: workflow[true]) as Map<String, Any?>
    val jobs = workflow["jobs"] as Map<String, Any?>
    val buildJob = jobs[JOB_NAME] as Map<String, Any?>
    val steps = buildJob["steps"] as List<Map<String, Any?>>
    val stepIndex = steps.withIndex().associate { (idx, step) -> step["name"] as String to idx }
    val stepByName = steps.associateBy { it["name"] as String }

    afterSpec {
        tempRoot.toFile().deleteRecursively()
    }

    Given("AC15: ci.yml merge_group checkout depth, permissions, and trigger preconditions") {
        When("inspecting workflow triggers and build-and-test permissions") {
            Then("PRs target only main, merge_group is enabled, and only contents and actions are readable") {
                val pullRequest = onSection["pull_request"] as Map<String, Any?>
                pullRequest["branches"] shouldBe listOf("main")

                val mergeGroup = onSection["merge_group"] as Map<String, Any?>
                val types = mergeGroup["types"] as List<String>
                types shouldContain "checks_requested"

                val permissions = buildJob["permissions"] as Map<String, Any?>
                permissions shouldBe mapOf("contents" to "read", "actions" to "read")
            }
        }

        When("evaluating checkout fetch-depth with GitHub Actions expression semantics where 0 is falsy") {
            Then("evaluates to 0 on merge_group and 2 on pull_request and push") {
                val checkout = stepByName[STEP_CHECKOUT].shouldNotBeNull()
                val withBlock = checkout["with"] as Map<String, Any?>
                val fetchDepthRaw = withBlock["fetch-depth"].shouldNotBeNull()

                evalGhaValue(fetchDepthRaw, ghaContext(eventName = "merge_group")).toString() shouldBe "0"
                evalGhaValue(fetchDepthRaw, ghaContext(eventName = "pull_request")).toString() shouldBe "2"
                evalGhaValue(fetchDepthRaw, ghaContext(eventName = "push")).toString() shouldBe "2"
            }
        }

        When("inspecting the queue-skip step metadata and placement") {
            Then("has its id, continue-on-error, timeout and token, and sits between docs-only and JDK") {
                val step = stepByName[STEP_QUEUE_SKIP].shouldNotBeNull()
                step["id"] shouldBe "queue-skip"
                step["continue-on-error"] shouldBe true
                (step["timeout-minutes"] as Number).toInt() shouldBe QUEUE_SKIP_TIMEOUT_MINUTES
                val env = step["env"] as Map<String, Any?>
                val tokenExpr = env["GITHUB_TOKEN"] as String
                (tokenExpr == "\${{ github.token }}" || tokenExpr == "\${{ secrets.GITHUB_TOKEN }}") shouldBe true

                val docsIdx = stepIndex[STEP_DOCS_ONLY].shouldNotBeNull()
                val queueSkipIdx = stepIndex[STEP_QUEUE_SKIP].shouldNotBeNull()
                val jdkIdx = stepIndex[STEP_JDK].shouldNotBeNull()
                queueSkipIdx shouldBeGreaterThan docsIdx
                queueSkipIdx shouldBeLessThan jdkIdx
            }
        }
    }

    Given("AC10: pull_request and push runs do not execute queue-skip and keep their existing steps") {
        When("event is pull_request for a code PR (docs_only unset)") {
            Then("runs docs-only, Python, Policy, JDK, Gradle, and Upload, and skips queue-skip") {
                val ctx = ghaContext(eventName = "pull_request", docsOutcome = "success", docsOnly = "")
                evalStepIf(stepByName[STEP_DOCS_ONLY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_QUEUE_SKIP].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_PYTHON].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_POLICY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe true

                val failedCtx = ctx + mapOf("success()" to false)
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), failedCtx) shouldBe true
            }
        }

        When("event is pull_request for a docs-only PR (docs_only = true)") {
            Then("skips queue-skip, JDK, Gradle, and Upload while running Python and Policy") {
                val ctx = ghaContext(eventName = "pull_request", docsOutcome = "success", docsOnly = "true")
                val failedCtx = ctx + mapOf("success()" to false)
                evalStepIf(stepByName[STEP_QUEUE_SKIP].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_PYTHON].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_POLICY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), failedCtx) shouldBe false
            }
        }

        When("event is push to main") {
            Then("skips docs-only and queue-skip and runs Python, Policy, JDK, Gradle, and Upload") {
                val ctx = ghaContext(eventName = "push")
                val failedCtx = ctx + mapOf("success()" to false)
                evalStepIf(stepByName[STEP_DOCS_ONLY].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_QUEUE_SKIP].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_PYTHON].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_POLICY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), failedCtx) shouldBe true
            }
        }

        When("event is pull_request or push even if queue-skip output were somehow true") {
            Then("JDK, Gradle, and Upload still run because queue skip is scoped to merge_group") {
                listOf("pull_request", "push").forEach { event ->
                    val ctx = ghaContext(
                        eventName = event,
                        queueOutcome = "success",
                        alreadyChecked = "true",
                    )
                    evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe true
                    evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe true
                    evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe true
                }
            }
        }
    }

    Given("AC11: merge_group step gating and queue-skip shell execution") {
        When("merge_group has queue-skip outcome=success and already_checked=true") {
            Then("skips only JDK, Gradle, and Upload while running queue-skip, Python, and Policy") {
                val ctx = ghaContext(
                    eventName = "merge_group",
                    queueOutcome = "success",
                    alreadyChecked = "true",
                )
                val failedCtx = ctx + mapOf("success()" to false)
                evalStepIf(stepByName[STEP_DOCS_ONLY].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_QUEUE_SKIP].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_PYTHON].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_POLICY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), failedCtx) shouldBe false
            }
        }

        When("merge_group has queue-skip outcome=success with unset output, or outcome=failure/cancelled/skipped") {
            Then("runs JDK, Gradle, and Upload (including Upload on failure via always)") {
                val fullCheckContexts = listOf(
                    ghaContext(eventName = "merge_group", queueOutcome = "success", alreadyChecked = ""),
                    ghaContext(eventName = "merge_group", queueOutcome = "failure", alreadyChecked = ""),
                    ghaContext(eventName = "merge_group", queueOutcome = "failure", alreadyChecked = "true"),
                    ghaContext(eventName = "merge_group", queueOutcome = "cancelled", alreadyChecked = "true"),
                    ghaContext(eventName = "merge_group", queueOutcome = "skipped", alreadyChecked = "true"),
                )
                fullCheckContexts.forEach { ctx ->
                    val failedCtx = ctx + mapOf("success()" to false)
                    evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe true
                    evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe true
                    evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe true
                    evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), failedCtx) shouldBe true
                }
            }
        }

        When("executing the queue-skip step run block on a valid merge commit with the real script at HEAD^1") {
            Then("prints the verdict with PR run id and writes already_checked=true to GITHUB_OUTPUT") {
                val runScript = stepByName[STEP_QUEUE_SKIP].shouldNotBeNull()["run"] as String
                val realScript = File(SCRIPT_REL_PATH).readText()
                val repo = createStepRepo(tempRoot, "ac11-valid", baseScript = realScript, headScript = null)
                val api = startMinimalApiServer(repo)
                try {
                    val result = runStepScript(repo, runScript, api.baseUrl)
                    result.exitCode shouldBe 0
                    result.stdout shouldContain PR_RUN_ID.toString()
                    result.outputLines shouldContain "already_checked=true"
                } finally {
                    api.stop()
                }
            }
        }

        When("executing the queue-skip step run block when PR tampers with scripts/ci-queue-skip.py in HEAD") {
            Then("runs the HEAD^1 copy instead of HEAD and does not set already_checked=true") {
                val runScript = stepByName[STEP_QUEUE_SKIP].shouldNotBeNull()["run"] as String
                val realScript = File(SCRIPT_REL_PATH).readText()
                val tampered = "print('true $PR_RUN_ID')\n"
                val repo = createStepRepo(tempRoot, "ac11-tampered", baseScript = realScript, headScript = tampered)
                val api = startMinimalApiServer(repo)
                try {
                    val result = runStepScript(repo, runScript, api.baseUrl)
                    result.outputLines shouldNotContain "already_checked=true"
                } finally {
                    api.stop()
                }
            }
        }

        When("executing the queue-skip step run block when HEAD^1 lacks the script or prints non-exact first word") {
            Then("does not write already_checked=true to GITHUB_OUTPUT") {
                val runScript = stepByName[STEP_QUEUE_SKIP].shouldNotBeNull()["run"] as String
                val missingBaseRepo = createStepRepo(
                    tempRoot,
                    "ac11-missing-base",
                    baseScript = null,
                    headScript = "print('true $PR_RUN_ID')\n",
                )
                val badWordRepo = createStepRepo(
                    tempRoot,
                    "ac11-bad-first-word",
                    baseScript = "print('trueish $PR_RUN_ID')\n",
                    headScript = null,
                )
                val falseThenTrueRepo = createStepRepo(
                    tempRoot,
                    "ac11-false-with-true-text",
                    baseScript = "print('false true $PR_RUN_ID')\n",
                    headScript = null,
                )
                listOf(missingBaseRepo, badWordRepo, falseThenTrueRepo).forEach { repo ->
                    val api = startMinimalApiServer(repo)
                    try {
                        val result = runStepScript(repo, runScript, api.baseUrl)
                        result.outputLines shouldNotContain "already_checked=true"
                    } finally {
                        api.stop()
                    }
                }
            }
        }
    }
})

private const val CI_WORKFLOW_PATH = ".github/workflows/ci.yml"
private const val SCRIPT_REL_PATH = "scripts/ci-queue-skip.py"
private const val JOB_NAME = "build-and-test"
private const val GRADLE_STEP_NAME = "Build & Test + preference seed consistency test"
private const val STEP_CHECKOUT = "Checkout repository"
private const val STEP_DOCS_ONLY = "Detect docs-only change"
private const val STEP_QUEUE_SKIP = "Detect content already checked in the PR"
private const val STEP_PYTHON = "Set up Python"
private const val STEP_POLICY = "Verify pipeline policy"
private const val STEP_JDK = "Set up Amazon Corretto JDK 21"
private const val STEP_GRADLE = GRADLE_STEP_NAME
private const val STEP_UPLOAD = "Upload test report"
private const val QUEUE_SKIP_TIMEOUT_MINUTES = 3
private const val GIT_USER_NAME = "Acceptance Tester"
private const val GIT_USER_EMAIL = "tester@example.invalid"
private const val TEST_REPO = "dogGetDrunk/meetjyou-backend"
private const val TEST_TOKEN = "test-github-token"
private const val WORKFLOW_RUNS_PATH = "/repos/$TEST_REPO/actions/workflows/ci.yml/runs"
private const val CURRENT_RUN_ID = 91_001L
private const val PR_RUN_ID = 55_555L
private const val PR_RUN_JOBS_PATH = "/repos/$TEST_REPO/actions/runs/$PR_RUN_ID/jobs"
private const val HTTP_OK = 200
private const val HTTP_NOT_FOUND = 404
private const val COMMAND_TIMEOUT_SECONDS = 20L

private val MAPPER = ObjectMapper()
private val GHA_TOKEN_REGEX = Regex("""'[^']*'|&&|\|\||==|!=|[!()]|[A-Za-z0-9_.\-]+(?:\(\))?""")
private val STATUS_FUNCTIONS = listOf("always()", "success()", "failure()", "cancelled()")

private data class StepRepo(val dir: File, val prHeadSha: String, val queueTree: String)

private data class StepRunResult(val exitCode: Int, val stdout: String, val outputLines: List<String>)

private data class MinimalApi(val baseUrl: String, val stop: () -> Unit)

private val isTruthy: (Any?) -> Boolean = { value ->
    when (value) {
        null -> false
        is Boolean -> value
        is Number -> value.toLong() != 0L
        is String -> value.isNotEmpty()
        else -> true
    }
}

private fun ghaContext(
    eventName: String,
    docsOutcome: String = "skipped",
    docsOnly: String = "",
    queueOutcome: String = "skipped",
    alreadyChecked: String = "",
): Map<String, Any?> = mapOf(
    "always()" to true,
    "success()" to true,
    "failure()" to false,
    "cancelled()" to false,
    "github.event_name" to eventName,
    "steps.docs-only.outcome" to docsOutcome,
    "steps.docs-only.outputs.docs_only" to docsOnly,
    "steps.queue-skip.outcome" to queueOutcome,
    "steps.queue-skip.outputs.already_checked" to alreadyChecked,
)

private class GhaParser(private val tokens: List<String>, private val ctx: Map<String, Any?>) {
    private var pos = 0

    fun parseOr(): Any? {
        var left = parseAnd()
        while (pos < tokens.size && tokens[pos] == "||") {
            pos++
            val right = parseAnd()
            left = if (isTruthy(left)) left else right
        }
        return left
    }

    private fun parseAnd(): Any? {
        var left = parseEq()
        while (pos < tokens.size && tokens[pos] == "&&") {
            pos++
            val right = parseEq()
            left = if (!isTruthy(left)) left else right
        }
        return left
    }

    private fun parseEq(): Any? {
        var left = parsePrimary()
        while (pos < tokens.size && (tokens[pos] == "==" || tokens[pos] == "!=")) {
            val op = tokens[pos++]
            val right = parsePrimary()
            val equal = if (left is String && right is String) {
                left.equals(right, ignoreCase = true)
            } else {
                left == right
            }
            left = if (op == "==") equal else !equal
        }
        return left
    }

    private fun parsePrimary(): Any? {
        check(pos < tokens.size) { "Unexpected end of GitHub Actions expression" }
        val token = tokens[pos++]
        return when {
            token == "!" -> !isTruthy(parsePrimary())
            token == "(" -> parseOr().also {
                check(pos < tokens.size && tokens[pos++] == ")") { "Missing ')' in expression" }
            }
            token.startsWith("'") && token.endsWith("'") -> token.substring(1, token.length - 1)
            token.all { it.isDigit() } -> token.toLong()
            token == "true" -> true
            token == "false" -> false
            token == "null" -> null
            else -> ctx[token] ?: ""
        }
    }
}

private fun unwrapGhaExpression(text: String): String = text.removePrefix("\${{").removeSuffix("}}").trim()

private fun tokenizeGhaExpression(expression: String): List<String> {
    val tokens = GHA_TOKEN_REGEX.findAll(expression).map { it.value }.toList()
    check(tokens.joinToString("") == expression.replace(Regex("""\s+"""), "")) {
        "Unsupported GitHub Actions expression syntax: $expression"
    }
    return tokens
}

private fun evalGhaValue(raw: Any, ctx: Map<String, Any?>): Any? {
    val text = raw.toString().trim()
    return when {
        raw is Number || raw is Boolean -> raw
        text.startsWith("\${{") && text.endsWith("}}") ->
            GhaParser(tokenizeGhaExpression(unwrapGhaExpression(text)), ctx).parseOr()
        else -> text
    }
}

private fun evalStepIf(step: Map<String, Any?>, ctx: Map<String, Any?>): Boolean {
    val rawIf = step["if"]?.toString()?.trim()
    if (rawIf == null) return isTruthy(ctx["success()"])
    val tokens = tokenizeGhaExpression(unwrapGhaExpression(rawIf))
    val hasStatusFn = STATUS_FUNCTIONS.any { it in tokens }
    val value = isTruthy(GhaParser(tokens, ctx).parseOr())
    return if (hasStatusFn) value else isTruthy(ctx["success()"]) && value
}

private fun runGit(dir: File, vararg args: String): String {
    val process = ProcessBuilder(listOf("git") + args)
        .directory(dir)
        .redirectErrorStream(true)
        .apply {
            environment()["GIT_AUTHOR_NAME"] = GIT_USER_NAME
            environment()["GIT_AUTHOR_EMAIL"] = GIT_USER_EMAIL
            environment()["GIT_COMMITTER_NAME"] = GIT_USER_NAME
            environment()["GIT_COMMITTER_EMAIL"] = GIT_USER_EMAIL
        }
        .start()
    val out = process.inputStream.bufferedReader().readText()
    val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    check(finished) { "git ${args.joinToString(" ")} timed out" }
    check(process.exitValue() == 0) { "git ${args.joinToString(" ")} failed: $out" }
    return out.trim()
}

private fun createStepRepo(root: Path, name: String, baseScript: String?, headScript: String?): StepRepo {
    val repo = root.resolve(name).toFile().apply { mkdirs() }
    runGit(repo, "init")
    runGit(repo, "checkout", "-B", "main")
    runGit(repo, "config", "commit.gpgsign", "false")
    File(repo, "src/App.kt").apply { parentFile.mkdirs() }.writeText("fun main() = Unit\n")
    if (baseScript != null) {
        File(repo, SCRIPT_REL_PATH).apply { parentFile.mkdirs() }.writeText(baseScript)
    }
    runGit(repo, "add", ".")
    runGit(repo, "commit", "-m", "base")
    val p1 = runGit(repo, "rev-parse", "HEAD")
    File(repo, "src/Feature.kt").apply { parentFile.mkdirs() }.writeText("val f = 1\n")
    if (headScript != null) {
        File(repo, SCRIPT_REL_PATH).apply { parentFile.mkdirs() }.writeText(headScript)
    }
    runGit(repo, "add", ".")
    runGit(repo, "commit", "-m", "pr head")
    val p2 = runGit(repo, "rev-parse", "HEAD")
    runGit(repo, "checkout", "--detach", p1)
    runGit(repo, "merge", "--no-ff", "-m", "queue merge", p2)
    return StepRepo(repo, p2, runGit(repo, "rev-parse", "HEAD^{tree}"))
}

private fun runStepScript(repo: StepRepo, runScript: String, apiUrl: String): StepRunResult {
    val runnerTemp = Files.createTempDirectory(repo.dir.parentFile.toPath(), "runner-temp").toFile()
    val outputFile = File(runnerTemp, "github-output.txt").apply { writeText("") }
    val normalized = runScript.replace("\${{ runner.temp }}", "\$RUNNER_TEMP")
    val process = ProcessBuilder("bash", "--noprofile", "--norc", "-eo", "pipefail", "-c", normalized)
        .directory(repo.dir)
        .apply {
            environment()["RUNNER_TEMP"] = runnerTemp.absolutePath
            environment()["GITHUB_OUTPUT"] = outputFile.absolutePath
            environment()["GITHUB_API_URL"] = apiUrl
            environment()["GITHUB_REPOSITORY"] = TEST_REPO
            environment()["GITHUB_TOKEN"] = TEST_TOKEN
            environment()["GITHUB_RUN_ID"] = CURRENT_RUN_ID.toString()
            environment()["GITHUB_RUN_ATTEMPT"] = "1"
        }
        .start()
    val stdout = process.inputStream.bufferedReader().readText()
    val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    check(finished) { "queue-skip shell step timed out" }
    return StepRunResult(process.exitValue(), stdout, outputFile.readLines())
}

private fun startMinimalApiServer(repo: StepRepo): MinimalApi {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { ex ->
        val query = (ex.requestURI.rawQuery ?: "").split("&").filter { it.isNotEmpty() }
            .associate { part -> part.substringBefore("=") to part.substringAfter("=", "") }
        val (status, payload) = minimalApiReply(repo, ex.requestURI.path, query)
        val bytes = MAPPER.writeValueAsBytes(payload)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }
    server.start()
    return MinimalApi("http://127.0.0.1:${server.address.port}") { server.stop(0) }
}

private fun minimalApiReply(
    repo: StepRepo,
    path: String,
    query: Map<String, String>,
): Pair<Int, Map<String, Any?>> {
    val isRunsPath = path == WORKFLOW_RUNS_PATH
    val event = query["event"]
    return when {
        isRunsPath && event == "pull_request" && query["head_sha"] == repo.prHeadSha ->
            HTTP_OK to mapOf("total_count" to 1, "workflow_runs" to listOf(passedPrRun(repo.prHeadSha)))
        path == PR_RUN_JOBS_PATH ->
            HTTP_OK to mapOf("total_count" to 1, "jobs" to listOf(passedBuildJob()))
        isRunsPath && event == "merge_group" -> {
            val runs = if (query["status"] == null) listOf(currentQueueRun(repo.queueTree)) else emptyList()
            HTTP_OK to mapOf("total_count" to runs.size, "workflow_runs" to runs)
        }
        else -> HTTP_NOT_FOUND to mapOf("message" to "not found")
    }
}

private fun passedPrRun(headSha: String): Map<String, Any?> = mapOf(
    "id" to PR_RUN_ID,
    "event" to "pull_request",
    "head_sha" to headSha,
    "status" to "completed",
    "conclusion" to "success",
    "run_attempt" to 1,
    "run_started_at" to "2026-12-27T10:00:00Z",
)

private fun passedBuildJob(): Map<String, Any?> = mapOf(
    "name" to JOB_NAME,
    "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
)

private fun currentQueueRun(treeId: String): Map<String, Any?> = mapOf(
    "id" to CURRENT_RUN_ID,
    "event" to "merge_group",
    "status" to "in_progress",
    "conclusion" to null,
    "run_attempt" to 1,
    "head_commit" to mapOf("tree_id" to treeId),
)
