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
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class QueueSkipApiAcceptanceTest : BehaviorSpec({
    val tempRoot = Files.createTempDirectory("queue-skip-api-acceptance")
    val fixture = buildStandardQueueRepo(tempRoot)

    afterSpec {
        tempRoot.toFile().deleteRecursively()
    }

    Given("AC4: no valid pull_request workflow run exists for P2") {
        When("the PR runs endpoint returns zero runs") {
            Then("returns false with exit code 0") {
                val overrides = ApiOverrides(
                    prRuns = { jsonResponse(mapOf("total_count" to 0, "workflow_runs" to emptyList<Any>())) },
                )
                val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                try {
                    assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                } finally {
                    server.stop()
                }
            }
        }

        When("the PR runs endpoint returns only a run with a different head_sha or wrong event") {
            Then("returns false with exit code 0") {
                listOf(
                    mapOf("head_sha" to OTHER_SHA, "event" to "pull_request"),
                    mapOf("head_sha" to fixture.prHeadSha, "event" to "push"),
                ).forEach { badFields ->
                    val run = buildPrRun(PR_RUN_ID, "completed", "success", LATER_TIME, badFields)
                    val overrides = ApiOverrides(
                        prRuns = { page ->
                            val items = if (page == 1) listOf(run) else emptyList()
                            jsonResponse(mapOf("total_count" to 1, "workflow_runs" to items))
                        },
                    )
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
                }
            }
        }
    }

    Given("AC6: the latest pull_request run for P2 is failed, cancelled, in progress, or has null start time") {
        listOf(
            "failure" to ("completed" to "failure"),
            "cancelled" to ("completed" to "cancelled"),
            "in_progress" to ("in_progress" to null),
        ).forEach { (label, state) ->
            When("an earlier PR run passed but the newer run is $label") {
                Then("returns false with exit code 0") {
                    val earlier = buildPrRun(
                        PR_RUN_ID,
                        "completed",
                        "success",
                        EARLIER_TIME,
                        mapOf("head_sha" to fixture.prHeadSha),
                    )
                    val newer = buildPrRun(
                        PR_RUN_ID_NEWER,
                        state.first,
                        state.second,
                        LATER_TIME,
                        mapOf("head_sha" to fixture.prHeadSha),
                    )
                    val overrides = ApiOverrides(
                        prRuns = { page ->
                            val items = if (page == 1) listOf(earlier, newer) else emptyList()
                            jsonResponse(mapOf("total_count" to 2, "workflow_runs" to items))
                        },
                    )
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        When("a queued PR run has null run_started_at alongside an earlier passing run") {
            Then("returns false because the latest run cannot be determined") {
                val passed = buildPrRun(
                    PR_RUN_ID,
                    "completed",
                    "success",
                    EARLIER_TIME,
                    mapOf("head_sha" to fixture.prHeadSha),
                )
                val queued = buildPrRun(
                    PR_RUN_ID_NEWER,
                    "queued",
                    null,
                    null,
                    mapOf("head_sha" to fixture.prHeadSha),
                )
                val overrides = ApiOverrides(
                    prRuns = { page ->
                        val items = if (page == 1) listOf(passed, queued) else emptyList()
                        jsonResponse(mapOf("total_count" to 2, "workflow_runs" to items))
                    },
                )
                val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                try {
                    assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                } finally {
                    server.stop()
                }
            }
        }

        When("two PR runs tie on run_started_at and the higher id failed") {
            Then("returns false with exit code 0") {
                val lowerPassed = buildPrRun(
                    PR_RUN_ID,
                    "completed",
                    "success",
                    LATER_TIME,
                    mapOf("head_sha" to fixture.prHeadSha),
                )
                val higherFailed = buildPrRun(
                    PR_RUN_ID_NEWER,
                    "completed",
                    "failure",
                    LATER_TIME,
                    mapOf("head_sha" to fixture.prHeadSha),
                )
                val overrides = ApiOverrides(
                    prRuns = { page ->
                        val items = if (page == 1) listOf(lowerPassed, higherFailed) else emptyList()
                        jsonResponse(mapOf("total_count" to 2, "workflow_runs" to items))
                    },
                )
                val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                try {
                    assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                } finally {
                    server.stop()
                }
            }
        }

        When("a newer failing PR run appears on page 2 of paginated PR runs") {
            Then("reads all pages and returns false") {
                val olderPassing = List(PAGE_SIZE) { index ->
                    buildPrRun(
                        PR_RUN_ID + index,
                        "completed",
                        "success",
                        EARLIER_TIME,
                        mapOf("head_sha" to fixture.prHeadSha),
                    )
                }
                val page2Failure = listOf(
                    buildPrRun(
                        PR_RUN_ID_NEWER,
                        "completed",
                        "failure",
                        LATER_TIME,
                        mapOf("head_sha" to fixture.prHeadSha),
                    ),
                )
                val overrides = ApiOverrides(
                    prRuns = { page ->
                        val items = when (page) {
                            1 -> olderPassing
                            2 -> page2Failure
                            else -> emptyList()
                        }
                        jsonResponse(mapOf("total_count" to TWO_PAGE_TOTAL, "workflow_runs" to items))
                    },
                )
                val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                try {
                    assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                } finally {
                    server.stop()
                }
            }
        }
    }

    Given("AC7: PR run succeeded overall but Gradle step did not succeed in build-and-test") {
        listOf("skipped", "failure", "cancelled", null).forEach { stepConclusion ->
            When("Gradle step conclusion is $stepConclusion") {
                Then("returns false with exit code 0") {
                    val job = mapOf(
                        "name" to JOB_NAME,
                        "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to stepConclusion)),
                    )
                    val overrides = ApiOverrides(
                        jobs = { _, page ->
                            val items = if (page == 1) listOf(job) else emptyList()
                            jsonResponse(mapOf("total_count" to 1, "jobs" to items))
                        },
                    )
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        When("build-and-test lacks the Gradle step or only another job contains that step name") {
            Then("returns false in both cases") {
                val missingStepJob = mapOf(
                    "name" to JOB_NAME,
                    "steps" to listOf(mapOf("name" to "Verify pipeline policy", "conclusion" to "success")),
                )
                val wrongJobName = mapOf(
                    "name" to "other-job",
                    "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
                )
                listOf(missingStepJob, wrongJobName).forEach { job ->
                    val overrides = ApiOverrides(
                        jobs = { _, page ->
                            val items = if (page == 1) listOf(job) else emptyList()
                            jsonResponse(mapOf("total_count" to 1, "jobs" to items))
                        },
                    )
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
                }
            }
        }
    }

    Given("AC14: merge_group history blocks skip for failed, non-passing, or re-run queue runs") {
        listOf("failure", "timed_out", "cancelled", "startup_failure").forEach { failureStatus ->
            When("an older merge_group run with the same tree appears under status=$failureStatus") {
                Then("returns false even though newest-100 does not contain it") {
                    val failedRun = buildQueueRun(
                        PRIOR_QUEUE_RUN_ID,
                        fixture.queueTree,
                        "completed",
                        failureStatus,
                        1,
                    )
                    val overrides = ApiOverrides(
                        mergeGroupByStatus = mapOf(
                            failureStatus to { page ->
                                val items = if (page == 1) listOf(failedRun) else emptyList()
                                jsonResponse(mapOf("total_count" to 1, "workflow_runs" to items))
                            },
                        ),
                    )
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        When("a same-tree failure appears on page 2 of status=failure") {
            Then("paginates status=failure and returns false") {
                val page1Unrelated = List(PAGE_SIZE) { index ->
                    buildQueueRun(PRIOR_QUEUE_RUN_ID + index, OTHER_TREE_SHA, "completed", "failure", 1)
                }
                val page2Match = listOf(
                    buildQueueRun(PRIOR_QUEUE_RUN_ID_ALT, fixture.queueTree, "completed", "failure", 1),
                )
                val overrides = ApiOverrides(
                    mergeGroupByStatus = mapOf(
                        "failure" to { page ->
                            val items = when (page) {
                                1 -> page1Unrelated
                                2 -> page2Match
                                else -> emptyList()
                            }
                            jsonResponse(mapOf("total_count" to TWO_PAGE_TOTAL, "workflow_runs" to items))
                        },
                    ),
                )
                val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                try {
                    assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                } finally {
                    server.stop()
                }
            }
        }

        When("newest-100 contains another in-progress queue run or a re-run success for the same tree") {
            Then("returns false in both cases") {
                val blockingRuns = listOf(
                    buildQueueRun(PRIOR_QUEUE_RUN_ID, fixture.queueTree, "in_progress", null, 1),
                    buildQueueRun(PRIOR_QUEUE_RUN_ID, fixture.queueTree, "completed", "success", SECOND_ATTEMPT),
                )
                blockingRuns.forEach { blocking ->
                    val currentRun = buildQueueRun(CURRENT_RUN_ID, fixture.queueTree, "in_progress", null, 1)
                    val overrides = ApiOverrides(
                        mergeGroupLatest = {
                            jsonResponse(mapOf("total_count" to 2, "workflow_runs" to listOf(currentRun, blocking)))
                        },
                    )
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        When("the current queue run itself is a re-run (GITHUB_RUN_ATTEMPT=2)") {
            Then("returns false before making any HTTP request") {
                val server = startMockServer { req -> defaultApiResponse(fixture, req, ApiOverrides()) }
                try {
                    val result = runVerdict(
                        fixture,
                        server.baseUrl,
                        mapOf("GITHUB_RUN_ATTEMPT" to SECOND_ATTEMPT.toString()),
                    )
                    assertFalseVerdict(result)
                    server.requests.get() shouldBe 0
                } finally {
                    server.stop()
                }
            }
        }

        When("unfiltered merge_group has total_count > 1000 and status=failure has exactly 1000 unrelated") {
            Then("allows incomplete newest-100 page and 1000-item boundary, returning true") {
                val currentRun = buildQueueRun(CURRENT_RUN_ID, fixture.queueTree, "in_progress", null, 1)
                val newestPage = listOf(currentRun) + List(PAGE_SIZE - 1) { index ->
                    buildQueueRun(UNRELATED_RUN_BASE + index, OTHER_TREE_SHA, "completed", "success", 1)
                }
                val overrides = ApiOverrides(
                    mergeGroupByStatus = mapOf(
                        "failure" to { page ->
                            val items = if (page in 1..MAX_FULL_PAGES) {
                                List(PAGE_SIZE) { index ->
                                    val id = PRIOR_QUEUE_RUN_ID + page * PAGE_SIZE + index
                                    buildQueueRun(id, OTHER_TREE_SHA, "completed", "failure", 1)
                                }
                            } else {
                                emptyList()
                            }
                            jsonResponse(mapOf("total_count" to MAX_FULL_RESULTS, "workflow_runs" to items))
                        },
                    ),
                    mergeGroupLatest = { page ->
                        if (page == 1) {
                            jsonResponse(mapOf("total_count" to LARGE_QUEUE_HISTORY, "workflow_runs" to newestPage))
                        } else {
                            MockResponse(HTTP_SERVER_ERROR, """{"message":"should not paginate unfiltered"}""")
                        }
                    },
                )
                val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                try {
                    assertTrueVerdict(runVerdict(fixture, server.baseUrl), PR_RUN_ID)
                } finally {
                    server.stop()
                }
            }
        }
    }

    Given("AC5: missing environment, HTTP errors, timeout, malformed payloads, and pagination limits") {
        listOf(
            "GITHUB_API_URL",
            "GITHUB_REPOSITORY",
            "GITHUB_TOKEN",
            "GITHUB_RUN_ID",
            "GITHUB_RUN_ATTEMPT",
        ).forEach { envName ->
            When("$envName is missing or empty") {
                Then("returns false with exit code 0") {
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, ApiOverrides()) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl, mapOf(envName to null)))
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl, mapOf(envName to "")))
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        When("any API endpoint returns an HTTP error status") {
            Then("returns false with exit code 0") {
                val cases = listOf(
                    ApiOverrides(prRuns = { MockResponse(HTTP_SERVER_ERROR, """{"message":"err"}""") }),
                    ApiOverrides(jobs = { _, _ -> MockResponse(HTTP_FORBIDDEN, """{"message":"forbidden"}""") }),
                    ApiOverrides(
                        mergeGroupByStatus = mapOf(
                            "cancelled" to { MockResponse(HTTP_SERVER_ERROR, """{"message":"err"}""") },
                        ),
                    ),
                    ApiOverrides(mergeGroupLatest = { MockResponse(HTTP_SERVER_ERROR, """{"message":"err"}""") }),
                )
                cases.forEach { overrides ->
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        When("GITHUB_API_URL refuses connections") {
            Then("returns false with exit code 0") {
                val closedPort = ServerSocket(0).use { it.localPort }
                assertFalseVerdict(runVerdict(fixture, "http://127.0.0.1:$closedPort"))
            }
        }

        When("an API request exceeds the 10-second timeout") {
            Then("returns false with exit code 0 without retrying") {
                val release = CountDownLatch(1)
                val server = startMockServer {
                    release.await(TIMEOUT_RELEASE_SECONDS, TimeUnit.SECONDS)
                    jsonResponse(mapOf("total_count" to 0, "workflow_runs" to emptyList<Any>()))
                }
                try {
                    val result = runVerdict(fixture, server.baseUrl)
                    assertFalseVerdict(result)
                    server.requests.get() shouldBe 1
                } finally {
                    release.countDown()
                    server.stop()
                }
            }
        }

        When("an API endpoint returns empty body, invalid JSON, missing required fields, or wrong field types") {
            Then("returns false with exit code 0 for every malformed response") {
                val badJob = mapOf("name" to JOB_NAME)
                val badQueueRun = mapOf(
                    "id" to PRIOR_QUEUE_RUN_ID,
                    "event" to "merge_group",
                    "status" to "completed",
                    "conclusion" to "success",
                    "run_attempt" to 1,
                )
                val badQueueType = mapOf(
                    "id" to PRIOR_QUEUE_RUN_ID,
                    "event" to "merge_group",
                    "status" to "completed",
                    "conclusion" to "success",
                    "run_attempt" to "1",
                    "head_commit" to mapOf("tree_id" to OTHER_TREE_SHA),
                )
                val malformedCases = listOf(
                    ApiOverrides(prRuns = { MockResponse(HTTP_OK, "") }),
                    ApiOverrides(prRuns = { MockResponse(HTTP_OK, "{not-valid-json") }),
                    ApiOverrides(prRuns = { jsonResponse(mapOf("workflow_runs" to emptyList<Any>())) }),
                    ApiOverrides(prRuns = { runsResponse("1", emptyList<Any>()) }),
                    ApiOverrides(prRuns = { runsResponse(1, emptyMap<String, Any>()) }),
                    ApiOverrides(jobs = { _, _ -> jsonResponse(mapOf("total_count" to 1, "jobs" to listOf(badJob))) }),
                    ApiOverrides(mergeGroupLatest = { runsResponse(1, listOf(badQueueRun)) }),
                    ApiOverrides(mergeGroupLatest = { runsResponse(1, listOf(badQueueType)) }),
                )
                malformedCases.forEach { overrides ->
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
                }
            }
        }

        When("a full-pagination endpoint returns fewer items than total_count or exceeds 1000 results") {
            Then("returns false with exit code 0") {
                val prRun = buildPrRun(
                    PR_RUN_ID,
                    "completed",
                    "success",
                    LATER_TIME,
                    mapOf("head_sha" to fixture.prHeadSha),
                )
                val job = mapOf(
                    "name" to JOB_NAME,
                    "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
                )
                val failureRun = buildQueueRun(PRIOR_QUEUE_RUN_ID, OTHER_TREE_SHA, "completed", "failure", 1)
                val cases = listOf(
                    ApiOverrides(
                        prRuns = { page ->
                            val items = if (page == 1) listOf(prRun) else emptyList()
                            jsonResponse(mapOf("total_count" to TRUNCATED_TOTAL, "workflow_runs" to items))
                        },
                    ),
                    ApiOverrides(
                        jobs = { _, page ->
                            val items = if (page == 1) listOf(job) else emptyList()
                            jsonResponse(mapOf("total_count" to TRUNCATED_TOTAL, "jobs" to items))
                        },
                    ),
                    ApiOverrides(
                        mergeGroupByStatus = mapOf(
                            "failure" to { page ->
                                val items = if (page == 1) listOf(failureRun) else emptyList()
                                jsonResponse(mapOf("total_count" to TRUNCATED_TOTAL, "workflow_runs" to items))
                            },
                        ),
                    ),
                    ApiOverrides(
                        mergeGroupByStatus = mapOf(
                            "failure" to { runsResponse(OVER_LIMIT_RESULTS, listOf(failureRun)) },
                        ),
                    ),
                )
                cases.forEach { overrides ->
                    val server = startMockServer { req -> defaultApiResponse(fixture, req, overrides) }
                    try {
                        assertFalseVerdict(runVerdict(fixture, server.baseUrl))
                    } finally {
                        server.stop()
                    }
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
private const val JOBS_PATH_PREFIX = "/repos/$TEST_REPO/actions/runs/"
private const val JOBS_PATH_SUFFIX = "/jobs"
private const val CURRENT_RUN_ID = 80_001L
private const val UNRELATED_RUN_BASE = 81_000L
private const val PR_RUN_ID = 60_001L
private const val PR_RUN_ID_NEWER = 60_999L
private const val PRIOR_QUEUE_RUN_ID = 70_001L
private const val PRIOR_QUEUE_RUN_ID_ALT = 70_999L
private const val SECOND_ATTEMPT = 2
private const val PAGE_SIZE = 100
private const val TWO_PAGE_TOTAL = 101
private const val TRUNCATED_TOTAL = 5
private const val MAX_FULL_PAGES = 10
private const val MAX_FULL_RESULTS = 1000
private const val OVER_LIMIT_RESULTS = 1001
private const val LARGE_QUEUE_HISTORY = 2500
private const val HTTP_OK = 200
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_FORBIDDEN = 403
private const val HTTP_NOT_FOUND = 404
private const val HTTP_SERVER_ERROR = 500
private const val NO_BODY_LENGTH = -1L
private const val COMMAND_TIMEOUT_SECONDS = 18L
private const val TIMEOUT_RELEASE_SECONDS = 25L
private const val OTHER_SHA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
private const val OTHER_TREE_SHA = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
private const val EARLIER_TIME = "2026-12-27T09:00:00Z"
private const val LATER_TIME = "2026-12-27T10:00:00Z"
private const val JOB_NAME = "build-and-test"
private const val GRADLE_STEP_NAME = "Build & Test + preference seed consistency test"

private val MAPPER = ObjectMapper()
private val SCRIPT_FILE = File(SCRIPT_REL_PATH).absoluteFile

private data class QueueFixture(
    val repoDir: File,
    val queueSha: String,
    val prHeadSha: String,
    val queueTree: String,
)

private data class ApiScriptOutput(val exitCode: Int, val stdout: String, val stderr: String)

private data class MockRequest(val path: String, val query: Map<String, String>, val authHeader: String?) {
    val page: Int get() = query["page"]?.toIntOrNull() ?: 1
}

private data class MockResponse(val status: Int, val body: String)

private data class ApiMockServer(val baseUrl: String, val requests: AtomicInteger, val stop: () -> Unit)

private data class ApiOverrides(
    val prRuns: ((Int) -> MockResponse)? = null,
    val jobs: ((Long, Int) -> MockResponse)? = null,
    val mergeGroupByStatus: Map<String, (Int) -> MockResponse> = emptyMap(),
    val mergeGroupLatest: ((Int) -> MockResponse)? = null,
)

private fun jsonResponse(payload: Any): MockResponse = MockResponse(HTTP_OK, MAPPER.writeValueAsString(payload))

// Both values are Any so that a test can also send a wrongly typed field.
private fun runsResponse(totalCount: Any, runs: Any): MockResponse =
    jsonResponse(mapOf("total_count" to totalCount, "workflow_runs" to runs))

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

private fun buildStandardQueueRepo(root: Path): QueueFixture {
    val repo = root.resolve("standard-repo").toFile().apply { mkdirs() }
    runGit(repo, "init")
    runGit(repo, "checkout", "-B", "main")
    runGit(repo, "config", "commit.gpgsign", "false")
    File(repo, "src/App.kt").apply { parentFile.mkdirs() }.writeText("fun main() = Unit\n")
    runGit(repo, "add", ".")
    runGit(repo, "commit", "-m", "base")
    val p1 = runGit(repo, "rev-parse", "HEAD")
    File(repo, "src/Feature.kt").apply { parentFile.mkdirs() }.writeText("val feature = 1\n")
    runGit(repo, "add", ".")
    runGit(repo, "commit", "-m", "pr feature")
    val p2 = runGit(repo, "rev-parse", "HEAD")
    runGit(repo, "checkout", "--detach", p1)
    runGit(repo, "merge", "--no-ff", "-m", "queue merge", p2)
    val queueSha = runGit(repo, "rev-parse", "HEAD")
    val queueTree = runGit(repo, "rev-parse", "$queueSha^{tree}")
    return QueueFixture(repo, queueSha, p2, queueTree)
}

private fun runVerdict(
    fixture: QueueFixture,
    apiUrl: String,
    envOverrides: Map<String, String?> = emptyMap(),
): ApiScriptOutput {
    val baseEnv = mutableMapOf<String, String?>(
        "GITHUB_API_URL" to apiUrl,
        "GITHUB_REPOSITORY" to TEST_REPO,
        "GITHUB_TOKEN" to TEST_TOKEN,
        "GITHUB_RUN_ID" to CURRENT_RUN_ID.toString(),
        "GITHUB_RUN_ATTEMPT" to "1",
    )
    baseEnv.putAll(envOverrides)
    val process = ProcessBuilder("python3", SCRIPT_FILE.absolutePath, fixture.queueSha)
        .directory(fixture.repoDir)
        .apply {
            baseEnv.forEach { (key, value) ->
                if (value == null) environment().remove(key) else environment()[key] = value
            }
        }
        .start()
    val stdout = process.inputStream.bufferedReader().readText()
    val stderr = process.errorStream.bufferedReader().readText()
    val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    check(finished) { "verdict script timed out; stderr=$stderr" }
    return ApiScriptOutput(process.exitValue(), stdout, stderr)
}

private fun startMockServer(handler: (MockRequest) -> MockResponse): ApiMockServer {
    val requests = AtomicInteger(0)
    val executor = Executors.newCachedThreadPool()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.executor = executor
    server.createContext("/") { ex ->
        requests.incrementAndGet()
        val query = (ex.requestURI.rawQuery ?: "").split("&").filter { it.isNotEmpty() }
            .associate { part -> part.substringBefore("=") to part.substringAfter("=", "") }
        val response = handler(MockRequest(ex.requestURI.path, query, ex.requestHeaders.getFirst("Authorization")))
        val bytes = response.body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json")
        if (bytes.isEmpty()) {
            ex.sendResponseHeaders(response.status, NO_BODY_LENGTH)
            ex.close()
        } else {
            ex.sendResponseHeaders(response.status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
    }
    server.start()
    return ApiMockServer("http://127.0.0.1:${server.address.port}", requests) {
        server.stop(0)
        executor.shutdownNow()
    }
}

private fun defaultApiResponse(fixture: QueueFixture, req: MockRequest, overrides: ApiOverrides): MockResponse {
    val isRunsPath = req.path == WORKFLOW_RUNS_PATH
    val event = req.query["event"]
    return when {
        req.authHeader != "Bearer $TEST_TOKEN" -> MockResponse(HTTP_UNAUTHORIZED, """{"message":"unauthorized"}""")
        isRunsPath && event == "pull_request" && req.query["head_sha"] == fixture.prHeadSha ->
            prRunsResponse(fixture, req, overrides)
        isLatestJobsRequest(req) -> jobsResponse(req, overrides)
        isRunsPath && event == "merge_group" -> queueRunsResponse(fixture, req, overrides)
        else -> MockResponse(HTTP_NOT_FOUND, """{"message":"not found"}""")
    }
}

private fun isLatestJobsRequest(req: MockRequest): Boolean =
    req.path.startsWith(JOBS_PATH_PREFIX) && req.path.endsWith(JOBS_PATH_SUFFIX) && req.query["filter"] == "latest"

private fun prRunsResponse(fixture: QueueFixture, req: MockRequest, overrides: ApiOverrides): MockResponse {
    val defaultRun = buildPrRun(
        PR_RUN_ID,
        "completed",
        "success",
        LATER_TIME,
        mapOf("head_sha" to fixture.prHeadSha),
    )
    val items = if (req.page == 1) listOf(defaultRun) else emptyList()
    return overrides.prRuns?.invoke(req.page) ?: runsResponse(1, items)
}

private fun jobsResponse(req: MockRequest, overrides: ApiOverrides): MockResponse {
    val runId = req.path.removePrefix(JOBS_PATH_PREFIX).removeSuffix(JOBS_PATH_SUFFIX).toLong()
    val defaultJob = mapOf(
        "name" to JOB_NAME,
        "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
    )
    val items = if (req.page == 1) listOf(defaultJob) else emptyList()
    return overrides.jobs?.invoke(runId, req.page)
        ?: jsonResponse(mapOf("total_count" to 1, "jobs" to items))
}

private fun queueRunsResponse(fixture: QueueFixture, req: MockRequest, overrides: ApiOverrides): MockResponse {
    val status = req.query["status"]
    if (status != null) {
        return overrides.mergeGroupByStatus[status]?.invoke(req.page) ?: runsResponse(0, emptyList<Any>())
    }
    val current = buildQueueRun(CURRENT_RUN_ID, fixture.queueTree, "in_progress", null, 1)
    val unrelated = buildQueueRun(UNRELATED_RUN_BASE, OTHER_TREE_SHA, "in_progress", null, 1)
    return overrides.mergeGroupLatest?.invoke(req.page) ?: runsResponse(2, listOf(current, unrelated))
}

private fun buildPrRun(
    id: Long,
    status: String,
    conclusion: String?,
    startedAt: String?,
    extras: Map<String, Any?>,
): Map<String, Any?> = mapOf(
    "id" to id,
    "event" to (extras["event"] ?: "pull_request"),
    "head_sha" to extras["head_sha"],
    "status" to status,
    "conclusion" to conclusion,
    "run_attempt" to (extras["run_attempt"] ?: 1),
    "run_started_at" to startedAt,
)

private fun buildQueueRun(
    id: Long,
    treeId: String,
    status: String,
    conclusion: String?,
    attempt: Int,
): Map<String, Any?> = mapOf(
    "id" to id,
    "event" to "merge_group",
    "status" to status,
    "conclusion" to conclusion,
    "run_attempt" to attempt,
    "head_commit" to mapOf("tree_id" to treeId),
)

private fun assertTrueVerdict(output: ApiScriptOutput, expectedRunId: Long) {
    output.exitCode shouldBe 0
    val lines = output.stdout.trimEnd('\r', '\n').lines()
    lines.size shouldBe 1
    val line = lines.single()
    line shouldStartWith "true "
    line.substringAfter(" ") shouldContain expectedRunId.toString()
}

private fun assertFalseVerdict(output: ApiScriptOutput) {
    output.exitCode shouldBe 0
    val lines = output.stdout.trimEnd('\r', '\n').lines()
    lines.size shouldBe 1
    val line = lines.single()
    line shouldStartWith "false "
    line.substringAfter(" ").shouldNotBeBlank()
}
