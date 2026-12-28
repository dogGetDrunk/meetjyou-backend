package com.dogGetDrunk.meetjyou.acceptance

import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpServer
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotBeBlank
import io.kotest.matchers.string.shouldStartWith
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class QueueSkipGitAcceptanceTest : BehaviorSpec({
    val tempRoot = Files.createTempDirectory("queue-skip-git-acceptance")

    afterSpec {
        tempRoot.toFile().deleteRecursively()
    }

    Given("AC1: queue commit has two parents, P1 is an ancestor of P2, trees match, and PR Gradle step passed") {
        When("PR run succeeded on attempt 1 with live-shaped merge_group runs and unrelated jobs") {
            Then("returns true with the PR run id, exits 0, and leaves the repository untouched") {
                val repo = initBaseRepo(tempRoot, "ac1-happy")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                val p2 = writeAndCommit(repo, "src/Feature.kt", "val feature = 1\n", "pr change")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = p2, queueTree = queueTree, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    val result = runVerdict(repo, listOf(queueCommit), server.baseUrl)
                    assertTrueVerdict(result, PR_RUN_ID_PRIMARY)
                    runGit(repo, "status", "--porcelain") shouldBe ""
                } finally {
                    server.stop()
                }
            }
        }

        When("PR run succeeded on a re-run (run_attempt = 2)") {
            Then("returns true with that PR run id") {
                val repo = initBaseRepo(tempRoot, "ac1-pr-rerun")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                val p2 = writeAndCommit(repo, "src/Feature.kt", "val v = 2\n", "pr change")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(
                        prHead = p2,
                        queueTree = queueTree,
                        prRunId = PR_RUN_ID_PRIMARY,
                        prRunAttempt = SECOND_ATTEMPT,
                    ),
                )
                try {
                    assertTrueVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl), PR_RUN_ID_PRIMARY)
                } finally {
                    server.stop()
                }
            }
        }

        When("an earlier PR run failed but a newer PR run succeeded") {
            Then("selects the newer run by run_started_at and outputs its id") {
                val repo = initBaseRepo(tempRoot, "ac1-newer-pr-success")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                val p2 = writeAndCommit(repo, "src/Feature.kt", "val v = 3\n", "pr change")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(
                        prHead = p2,
                        queueTree = queueTree,
                        prRunId = PR_RUN_ID_SECONDARY,
                        extraEarlierFailedRunId = PR_RUN_ID_PRIMARY,
                    ),
                )
                try {
                    assertTrueVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl), PR_RUN_ID_SECONDARY)
                } finally {
                    server.stop()
                }
            }
        }

        When("two PR runs share the same run_started_at and the higher id succeeded") {
            Then("breaks the tie by id and outputs the higher PR run id") {
                val repo = initBaseRepo(tempRoot, "ac1-tie-id")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                val p2 = writeAndCommit(repo, "src/Feature.kt", "val v = 4\n", "pr change")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(
                        prHead = p2,
                        queueTree = queueTree,
                        prRunId = PR_RUN_ID_SECONDARY,
                        extraEarlierFailedRunId = PR_RUN_ID_PRIMARY,
                        sameStartTimeTie = true,
                    ),
                )
                try {
                    assertTrueVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl), PR_RUN_ID_SECONDARY)
                } finally {
                    server.stop()
                }
            }
        }

        When("the build-and-test job appears on page 2 of paginated jobs") {
            Then("reads all job pages and returns true with the PR run id") {
                val repo = initBaseRepo(tempRoot, "ac1-paginated-jobs")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                val p2 = writeAndCommit(repo, "src/Feature.kt", "val v = 5\n", "pr change")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(
                        prHead = p2,
                        queueTree = queueTree,
                        prRunId = PR_RUN_ID_PRIMARY,
                        paginatedJobs = true,
                    ),
                )
                try {
                    assertTrueVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl), PR_RUN_ID_PRIMARY)
                } finally {
                    server.stop()
                }
            }
        }
    }

    Given("AC2: main moved forward after the PR branch so P1 is not an ancestor of P2") {
        When("main has an additional file commit") {
            Then("returns false without calling the GitHub API") {
                val repo = initBaseRepo(tempRoot, "ac2-main-moved")
                val base = runGit(repo, "rev-parse", "HEAD")
                runGit(repo, "checkout", "-b", "pr-branch", base)
                val p2 = writeAndCommit(repo, "src/Pr.kt", "val pr = 1\n", "pr commit")
                runGit(repo, "checkout", "main")
                val p1 = writeAndCommit(repo, "src/Main.kt", "val m = 1\n", "main advance")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = p2, queueTree = queueTree, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertFalseVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl))
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }

        When("main has an empty commit so queue tree still equals P2 tree") {
            Then("returns false because P1 is still not an ancestor of P2") {
                val repo = initBaseRepo(tempRoot, "ac2-main-empty")
                val base = runGit(repo, "rev-parse", "HEAD")
                runGit(repo, "checkout", "-b", "pr-branch", base)
                val p2 = writeAndCommit(repo, "src/Pr.kt", "val pr = 1\n", "pr commit")
                runGit(repo, "checkout", "main")
                runGit(repo, "commit", "--allow-empty", "-m", "empty main commit")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = p2, queueTree = queueTree, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertFalseVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl))
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }
    }

    Given("AC3: another PR is ahead in the merge queue") {
        When("P1 is the earlier PR's queue merge commit and P2 is based on main") {
            Then("returns false without calling the GitHub API") {
                val repo = initBaseRepo(tempRoot, "ac3-queued-ahead")
                val mainBase = runGit(repo, "rev-parse", "HEAD")
                runGit(repo, "checkout", "-b", "pr1", mainBase)
                val pr1Head = writeAndCommit(repo, "src/Pr1.kt", "val pr1 = 1\n", "pr1")
                runGit(repo, "checkout", "-b", "pr2", mainBase)
                val pr2Head = writeAndCommit(repo, "src/Pr2.kt", "val pr2 = 2\n", "pr2")
                val queue1 = createQueueMerge(repo, mainBase, pr1Head)
                val queue2 = createQueueMerge(repo, queue1, pr2Head)
                val queue2Tree = runGit(repo, "rev-parse", "$queue2^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = pr2Head, queueTree = queue2Tree, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertFalseVerdict(runVerdict(repo, listOf(queue2), server.baseUrl))
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }
    }

    Given("AC8: PR modifies CI workflow, files under .github/, or the verdict script itself") {
        listOf(
            "workflow-edit" to ".github/workflows/ci.yml",
            "github-direct-file" to ".github/CODEOWNERS",
            "github-nested-file" to ".github/scripts/helper.sh",
            "verdict-script-edit" to "scripts/ci-queue-skip.py",
        ).forEach { (caseName, path) ->
            When("PR touches $path alongside normal code") {
                Then("returns false without calling the GitHub API") {
                    val repo = initBaseRepo(tempRoot, "ac8-$caseName")
                    val p1 = runGit(repo, "rev-parse", "HEAD")
                    writeAndCommit(repo, "src/Code.kt", "val ok = true\n", "code")
                    val p2 = writeAndCommit(repo, path, "# changed\n", "restricted change")
                    val queueCommit = createQueueMerge(repo, p1, p2)
                    val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                    val server = startPassingApiServer(
                        PassingApiConfig(prHead = p2, queueTree = queueTree, prRunId = PR_RUN_ID_PRIMARY),
                    )
                    try {
                        assertFalseVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl))
                        server.requests.get() shouldBe 0
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        listOf(
            "rename-workflow" to (".github/workflows/ci.yml" to "docs/ci.yml"),
            "rename-verdict-script" to ("scripts/ci-queue-skip.py" to "scripts/moved.py"),
        ).forEach { (caseName, move) ->
            When("PR renames ${move.first} to ${move.second}") {
                Then("returns false because --no-renames still reports the restricted source path") {
                    val repo = initBaseRepo(tempRoot, "ac8-$caseName")
                    val p1 = runGit(repo, "rev-parse", "HEAD")
                    val dest = File(repo, move.second)
                    dest.parentFile.mkdirs()
                    runGit(repo, "mv", move.first, move.second)
                    runGit(repo, "commit", "-m", "rename restricted file")
                    val p2 = runGit(repo, "rev-parse", "HEAD")
                    val queueCommit = createQueueMerge(repo, p1, p2)
                    val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                    val server = startPassingApiServer(
                        PassingApiConfig(prHead = p2, queueTree = queueTree, prRunId = PR_RUN_ID_PRIMARY),
                    )
                    try {
                        assertFalseVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl))
                        server.requests.get() shouldBe 0
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        When("PR deletes scripts/ci-queue-skip.py") {
            Then("returns false without calling the GitHub API") {
                val repo = initBaseRepo(tempRoot, "ac8-delete-script")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                runGit(repo, "rm", "scripts/ci-queue-skip.py")
                runGit(repo, "commit", "-m", "delete verdict script")
                val p2 = runGit(repo, "rev-parse", "HEAD")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val queueTree = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = p2, queueTree = queueTree, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertFalseVerdict(runVerdict(repo, listOf(queueCommit), server.baseUrl))
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }
    }

    Given("AC9: invalid arguments, wrong parent count, tree mismatch, shallow history, or git failure") {
        When("called with no arguments, extra arguments, nonexistent ref, or a tree object") {
            Then("returns false with exit code 0 in every case") {
                val repo = initBaseRepo(tempRoot, "ac9-bad-args")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                val p2 = writeAndCommit(repo, "src/A.kt", "val a = 1\n", "pr")
                val queueCommit = createQueueMerge(repo, p1, p2)
                val treeSha = runGit(repo, "rev-parse", "$queueCommit^{tree}")
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = p2, queueTree = treeSha, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertFalseVerdict(runVerdict(repo, emptyList(), server.baseUrl))
                    assertFalseVerdict(runVerdict(repo, listOf(queueCommit, p2), server.baseUrl))
                    assertFalseVerdict(runVerdict(repo, listOf("refs/heads/does-not-exist"), server.baseUrl))
                    assertFalseVerdict(runVerdict(repo, listOf(treeSha), server.baseUrl))
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }

        When("commit has 0 parents (root), 1 parent (ordinary), or 3 parents (octopus merge)") {
            Then("returns false with exit code 0 and makes no API calls") {
                val repo = initBaseRepo(tempRoot, "ac9-parent-counts")
                val rootCommit = runGit(repo, "rev-parse", "HEAD")
                val oneParent = writeAndCommit(repo, "src/One.kt", "val one = 1\n", "one parent")
                val branch2 = writeAndCommit(repo, "src/Two.kt", "val two = 2\n", "branch2")
                val treeSha = runGit(repo, "rev-parse", "$branch2^{tree}")
                val octopus = runGit(
                    repo,
                    "commit-tree",
                    treeSha,
                    "-p",
                    rootCommit,
                    "-p",
                    oneParent,
                    "-p",
                    branch2,
                    "-m",
                    "octopus",
                )
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = branch2, queueTree = treeSha, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertFalseVerdict(runVerdict(repo, listOf(rootCommit), server.baseUrl))
                    assertFalseVerdict(runVerdict(repo, listOf(oneParent), server.baseUrl))
                    assertFalseVerdict(runVerdict(repo, listOf(octopus), server.baseUrl))
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }

        When("queue commit has two parents and P1 is an ancestor of P2, but queue tree differs from P2 tree") {
            Then("returns false without calling the GitHub API") {
                val repo = initBaseRepo(tempRoot, "ac9-tree-mismatch")
                val p1 = runGit(repo, "rev-parse", "HEAD")
                val p2 = writeAndCommit(repo, "src/Pr.kt", "val pr = 1\n", "pr commit")
                val tampered = writeAndCommit(repo, "src/Extra.kt", "val extra = 1\n", "extra change")
                val tamperedTree = runGit(repo, "rev-parse", "$tampered^{tree}")
                val evilMerge = runGit(
                    repo,
                    "commit-tree",
                    tamperedTree,
                    "-p",
                    p1,
                    "-p",
                    p2,
                    "-m",
                    "evil merge",
                )
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = p2, queueTree = tamperedTree, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertFalseVerdict(runVerdict(repo, listOf(evilMerge), server.baseUrl))
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }

        When("repository is a shallow clone with depth 2 on a 3-commit PR") {
            Then("full history returns true while shallow clone returns false with exit code 0") {
                val origin = initBaseRepo(tempRoot, "ac9-shallow-origin")
                val p1 = runGit(origin, "rev-parse", "HEAD")
                writeAndCommit(origin, "src/C1.kt", "val c1 = 1\n", "c1")
                writeAndCommit(origin, "src/C2.kt", "val c2 = 2\n", "c2")
                val p2 = writeAndCommit(origin, "src/C3.kt", "val c3 = 3\n", "c3")
                val queueCommit = createQueueMerge(origin, p1, p2)
                runGit(origin, "checkout", "-B", "queue-tip", queueCommit)
                val queueTree = runGit(origin, "rev-parse", "$queueCommit^{tree}")
                val shallowDir = tempRoot.resolve("ac9-shallow-clone").toFile()
                // File.toURI() gives "file:/path", which git reads as an SSH host named "file".
                runGit(
                    tempRoot.toFile(),
                    "clone",
                    "--no-local",
                    "--depth",
                    SHALLOW_DEPTH,
                    "--branch",
                    "queue-tip",
                    "file://${origin.absolutePath}",
                    shallowDir.absolutePath,
                )
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = p2, queueTree = queueTree, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertTrueVerdict(runVerdict(origin, listOf(queueCommit), server.baseUrl), PR_RUN_ID_PRIMARY)
                    assertFalseVerdict(runVerdict(shallowDir, listOf("HEAD"), server.baseUrl))
                } finally {
                    server.stop()
                }
            }
        }

        When("working directory is not a git repository") {
            Then("returns false with exit code 0") {
                val nonGitDir = Files.createDirectory(tempRoot.resolve("ac9-non-git")).toFile()
                val server = startPassingApiServer(
                    PassingApiConfig(prHead = DUMMY_SHA, queueTree = DUMMY_SHA, prRunId = PR_RUN_ID_PRIMARY),
                )
                try {
                    assertFalseVerdict(runVerdict(nonGitDir, listOf("HEAD"), server.baseUrl))
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }
    }
})

private const val SCRIPT_REL_PATH = "scripts/ci-queue-skip.py"
private const val GIT_USER_NAME = "Acceptance Tester"
private const val GIT_USER_EMAIL = "tester@example.invalid"
private const val TEST_REPO = "dogGetDrunk/meetjyou-backend"
private const val TEST_TOKEN = "test-github-token"
private const val WORKFLOW_RUNS_PATH = "/repos/$TEST_REPO/actions/workflows/ci.yml/runs"
private const val CURRENT_RUN_ID = 90_001L
private const val UNRELATED_QUEUE_RUN_ID = 90_002L
private const val UNRELATED_FAILED_QUEUE_ID = 90_003L
private const val SAME_TREE_PASSED_QUEUE_ID = 90_004L
private const val PR_RUN_ID_PRIMARY = 50_001L
private const val PR_RUN_ID_SECONDARY = 50_002L
private const val SECOND_ATTEMPT = 2
private const val PAGE_SIZE = 100
private const val HTTP_OK = 200
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_NOT_FOUND = 404
private const val COMMAND_TIMEOUT_SECONDS = 20L
private const val SHALLOW_DEPTH = "2"
private const val DUMMY_SHA = "0000000000000000000000000000000000000000"
private const val UNRELATED_TREE_SHA = "1111111111111111111111111111111111111111"
private const val EARLIER_TIME = "2026-12-27T09:00:00Z"
private const val LATER_TIME = "2026-12-27T10:00:00Z"
private const val JOB_NAME = "build-and-test"
private const val GRADLE_STEP_NAME = "Build & Test + preference seed consistency test"

private val MAPPER = ObjectMapper()
private val SCRIPT_FILE = File(SCRIPT_REL_PATH).absoluteFile

private data class GitScriptOutput(val exitCode: Int, val stdout: String, val stderr: String)

private data class GitMockServer(val baseUrl: String, val requests: AtomicInteger, val stop: () -> Unit)

private data class PassingApiRequest(val path: String, val query: Map<String, String>, val authorized: Boolean) {
    val page: Int get() = query["page"]?.toIntOrNull() ?: 1
}

private data class PassingApiConfig(
    val prHead: String,
    val queueTree: String,
    val prRunId: Long,
    val prRunAttempt: Int = 1,
    val extraEarlierFailedRunId: Long? = null,
    val sameStartTimeTie: Boolean = false,
    val paginatedJobs: Boolean = false,
)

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

private fun initBaseRepo(root: Path, name: String): File {
    val repo = root.resolve(name).toFile().apply { mkdirs() }
    runGit(repo, "init")
    runGit(repo, "checkout", "-B", "main")
    runGit(repo, "config", "commit.gpgsign", "false")
    listOf(
        "src/App.kt" to "fun main() = Unit\n",
        ".github/workflows/ci.yml" to "name: CI\n",
        SCRIPT_REL_PATH to "# placeholder\n",
    ).forEach { (rel, content) ->
        File(repo, rel).apply { parentFile.mkdirs() }.writeText(content)
    }
    runGit(repo, "add", ".")
    runGit(repo, "commit", "-m", "base")
    return repo
}

private fun writeAndCommit(repo: File, relPath: String, content: String, msg: String): String {
    File(repo, relPath).apply { parentFile.mkdirs() }.writeText(content)
    runGit(repo, "add", relPath)
    runGit(repo, "commit", "-m", msg)
    return runGit(repo, "rev-parse", "HEAD")
}

private fun createQueueMerge(repo: File, firstParent: String, secondParent: String): String {
    runGit(repo, "checkout", "--detach", firstParent)
    runGit(repo, "merge", "--no-ff", "-m", "queue merge", secondParent)
    return runGit(repo, "rev-parse", "HEAD")
}

private fun runVerdict(workDir: File, args: List<String>, apiUrl: String): GitScriptOutput {
    val process = ProcessBuilder(listOf("python3", SCRIPT_FILE.absolutePath) + args)
        .directory(workDir)
        .apply {
            environment()["GITHUB_API_URL"] = apiUrl
            environment()["GITHUB_REPOSITORY"] = TEST_REPO
            environment()["GITHUB_TOKEN"] = TEST_TOKEN
            environment()["GITHUB_RUN_ID"] = CURRENT_RUN_ID.toString()
            environment()["GITHUB_RUN_ATTEMPT"] = "1"
        }
        .start()
    val stdout = process.inputStream.bufferedReader().readText()
    val stderr = process.errorStream.bufferedReader().readText()
    val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    check(finished) { "verdict script timed out; stderr=$stderr" }
    return GitScriptOutput(process.exitValue(), stdout, stderr)
}

private fun startPassingApiServer(config: PassingApiConfig): GitMockServer {
    val requests = AtomicInteger(0)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { ex ->
        requests.incrementAndGet()
        val authorized = ex.requestHeaders.getFirst("Authorization") == "Bearer $TEST_TOKEN"
        val query = (ex.requestURI.rawQuery ?: "").split("&").filter { it.isNotEmpty() }
            .associate { part -> part.substringBefore("=") to part.substringAfter("=", "") }
        val (status, body) = passingApiReply(config, PassingApiRequest(ex.requestURI.path, query, authorized))
        val bytes = MAPPER.writeValueAsBytes(body)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }
    server.start()
    return GitMockServer("http://127.0.0.1:${server.address.port}", requests) { server.stop(0) }
}

private fun passingApiReply(config: PassingApiConfig, req: PassingApiRequest): Pair<Int, Map<String, Any?>> {
    val isRunsPath = req.path == WORKFLOW_RUNS_PATH
    val isJobsPath = req.path == "/repos/$TEST_REPO/actions/runs/${config.prRunId}/jobs"
    val event = req.query["event"]
    return when {
        !req.authorized -> HTTP_UNAUTHORIZED to mapOf("message" to "bad token")
        isRunsPath && event == "pull_request" && req.query["head_sha"] == config.prHead ->
            HTTP_OK to runsPayload(passingPrRuns(config), req.page)
        isJobsPath && req.query["filter"] == "latest" -> HTTP_OK to jobsPayload(config, req.page)
        isRunsPath && event == "merge_group" ->
            HTTP_OK to runsPayload(passingQueueRuns(config, req.query["status"]), req.page)
        else -> HTTP_NOT_FOUND to mapOf("message" to "not found")
    }
}

private fun runsPayload(runs: List<Map<String, Any?>>, page: Int): Map<String, Any?> {
    val items = if (page == 1) runs else emptyList()
    return mapOf("total_count" to runs.size, "workflow_runs" to items)
}

private fun passingPrRuns(config: PassingApiConfig): List<Map<String, Any?>> {
    val passed = prRunItem(config.prHead, config.prRunId, "success", config.prRunAttempt, LATER_TIME)
    val failedStart = if (config.sameStartTimeTie) LATER_TIME else EARLIER_TIME
    val failed = config.extraEarlierFailedRunId?.let { failedId ->
        prRunItem(config.prHead, failedId, "failure", 1, failedStart)
    }
    return listOfNotNull(passed, failed)
}

private fun prRunItem(
    headSha: String,
    id: Long,
    conclusion: String,
    attempt: Int,
    startedAt: String,
): Map<String, Any?> = mapOf(
    "id" to id,
    "event" to "pull_request",
    "head_sha" to headSha,
    "status" to "completed",
    "conclusion" to conclusion,
    "run_attempt" to attempt,
    "run_started_at" to startedAt,
)

private fun jobsPayload(config: PassingApiConfig, page: Int): Map<String, Any?> {
    val targetJob = jobItem(JOB_NAME, GRADLE_STEP_NAME, "success")
    val otherJob = jobItem("unrelated-job", "noop", "skipped")
    val pages = if (config.paginatedJobs) {
        listOf(List(PAGE_SIZE) { otherJob }, listOf(targetJob))
    } else {
        listOf(listOf(otherJob, targetJob))
    }
    val items = pages.getOrElse(page - 1) { emptyList() }
    return mapOf("total_count" to pages.flatten().size, "jobs" to items)
}

private fun jobItem(name: String, stepName: String, stepConclusion: String): Map<String, Any?> = mapOf(
    "name" to name,
    "steps" to listOf(mapOf("name" to stepName, "conclusion" to stepConclusion)),
)

private fun passingQueueRuns(config: PassingApiConfig, status: String?): List<Map<String, Any?>> = when (status) {
    "failure" -> listOf(
        queueRunItem(UNRELATED_FAILED_QUEUE_ID, UNRELATED_TREE_SHA, "completed", "failure"),
    )
    null -> listOf(
        queueRunItem(CURRENT_RUN_ID, config.queueTree, "in_progress", null),
        queueRunItem(UNRELATED_QUEUE_RUN_ID, UNRELATED_TREE_SHA, "in_progress", null),
        queueRunItem(SAME_TREE_PASSED_QUEUE_ID, config.queueTree, "completed", "success"),
    )
    else -> emptyList()
}

private fun queueRunItem(id: Long, treeId: String, status: String, conclusion: String?): Map<String, Any?> = mapOf(
    "id" to id,
    "event" to "merge_group",
    "status" to status,
    "conclusion" to conclusion,
    "run_attempt" to 1,
    "head_commit" to mapOf("tree_id" to treeId),
)

private fun assertTrueVerdict(output: GitScriptOutput, expectedRunId: Long) {
    output.exitCode shouldBe 0
    val lines = output.stdout.trimEnd('\r', '\n').lines()
    lines.size shouldBe 1
    val line = lines.single()
    line shouldStartWith "true "
    line.substringAfter(" ") shouldContain expectedRunId.toString()
}

private fun assertFalseVerdict(output: GitScriptOutput) {
    output.exitCode shouldBe 0
    val lines = output.stdout.trimEnd('\r', '\n').lines()
    lines.size shouldBe 1
    val line = lines.single()
    line shouldStartWith "false "
    line.substringAfter(" ").shouldNotBeBlank()
}
