Waiting for the research subagent to report existing acceptance test and workflow test conventions.
## Technique tables

### Equivalence partitioning

| Dimension | Valid partitions (leads to skip / allowed) | Invalid partitions (must force full check / reject) | Cases |
|---|---|---|---|
| CLI arguments | Exactly 1 arg resolving to a commit | 0 args; >= 2 args; nonexistent ref; non-commit git object (e.g. tree SHA) | AC1, AC9 |
| Commit parent count | Exactly 2 parents (P1, P2) | 0 parents (root commit); 1 parent (regular commit); >= 3 parents (octopus merge) | AC1, AC9 |
| Ancestor check (`P1` -> `P2`) | `P1` is an ancestor of `P2` | `main` advanced after PR branch (`P1` not ancestor of `P2`); another PR queued ahead (`P1` is prior queue commit); shallow clone missing history; non-git directory / git lookup error | AC1, AC2, AC3, AC9 |
| Tree equality (`<commit>^{tree}` vs `P2^{tree}`) | Equal tree SHA | Different tree SHA despite 2 parents and `P1` ancestor of `P2` | AC1, AC9 |
| Changed paths (`P1..P2`) | Only paths outside `.github/` and not `scripts/ci-queue-skip.py` | Any modified/added/deleted/renamed path directly under `.github/`, nested under `.github/`, or `scripts/ci-queue-skip.py`, alone or mixed with code changes | AC1, AC8 |
| Environment variables | All 5 (`GITHUB_API_URL`, `GITHUB_REPOSITORY`, `GITHUB_TOKEN`, `GITHUB_RUN_ID`, `GITHUB_RUN_ATTEMPT`) non-empty and `GITHUB_RUN_ATTEMPT == "1"` | Any required env var missing or empty; `GITHUB_RUN_ATTEMPT` != `"1"` (e.g. `"2"`, `"0"`, non-numeric) | AC1, AC5, AC14 |
| PR runs for `P2` (`event=pull_request`) | >= 1 run; latest by `(run_started_at, id)` is `completed` + `success` (attempt 1 or re-run attempt >= 2, single or paginated) | 0 runs; only wrong `head_sha` or wrong `event`; latest run `failure`, `cancelled`, `in_progress` (`conclusion: null`), or any run with `run_started_at: null` | AC1, AC4, AC6 |
| Jobs of latest PR run (`filter=latest`) | Job `build-and-test` contains step `Build & Test + preference seed consistency test` with `conclusion == "success"` (other jobs ignored, single or paginated) | Step `conclusion` is `skipped`, `failure`, `cancelled`, or `null`; step absent from `build-and-test`; job `build-and-test` absent (even if another job has that step name) | AC1, AC7 |
| Queue runs (`event=merge_group`) union | Current run (`id == GITHUB_RUN_ID`, `in_progress`, `conclusion: null`); unrelated runs (`in_progress` or failed); same-tree prior run `completed` + `success` + `run_attempt == 1` | Same-tree other run in `status=failure`, `timed_out`, `cancelled`, or `startup_failure` (any page); same-tree other run in newest 100 that is `in_progress` (`conclusion: null`) or `completed`+`success` with `run_attempt > 1` | AC1, AC14 |
| API transport & JSON payload | HTTP 200 valid JSON with all endpoint-required fields of expected types and complete pagination (except newest-100 unfiltered `merge_group`) | HTTP 4xx/5xx; connection refused; timeout (> 10s, no retry); empty body; invalid JSON; missing required field; wrong field type; fewer items than `total_count` on full-pagination endpoints; `total_count > 1000` on full-pagination endpoints | AC5 |
| Workflow triggers, permissions & checkout (`ci.yml`) | `on.pull_request.branches == [main]`; `on.merge_group` active; `build-and-test` permissions `contents: read` & `actions: read` only; `fetch-depth` = 0 on `merge_group`, 2 on `pull_request`/`push` | Extra or missing permissions; `fetch-depth` evaluating to 2 on `merge_group` (e.g. falsy `0` bug); non-`main` PR base branches | AC10, AC15 |
| Workflow `queue-skip` step & Gradle gates | `merge_group` + `queue-skip` `outcome=success` + `already_checked=true` skips JDK/Gradle/Upload while Python/Policy run; `HEAD^1` script copy executes | `queue-skip` fails/cancels/skips or outputs non-`true` first word -> full check; `pull_request` (code) & `push` never run `queue-skip` and run full check; `HEAD` tampered script ignored | AC10, AC11 |

### Boundary value analysis

| Parameter | Below minimum | Minimum (valid) | Maximum (valid) | Above maximum | Cases |
|---|---|---|---|---|---|
| CLI argument count | `0` (`false`) | `1` (`true` when valid) | `1` | `2` (`false`) | AC1, AC9 |
| Commit parent count | `0`, `1` (`false`) | `2` (`true` when valid) | `2` | `3` (`false`) | AC1, AC9 |
| Checkout `fetch-depth` on `merge_group` | — | `0` (full history, `true`) | `0` | `2` (shallow on 3-commit PR, `false`) | AC9, AC15 |
| Full-pagination result count (`per_page=100`) | `0` (AC4 for PR runs; empty valid for failure filters) | `1` / `100` (1 full page) | `101` (2 pages), `1000` (10 full pages, valid) | `1001` (`false`) | AC1, AC4, AC5, AC14 |
| Unfiltered newest-100 `merge_group` `total_count` | `0` | `1` | `100` | `2500` (incomplete page 1 allowed -> `true`) | AC1, AC14 |
| `GITHUB_RUN_ATTEMPT` | `"0"` (`false`) | `"1"` (`true` when valid) | `"1"` | `"2"` (`false`, 0 API calls) | AC1, AC14 |
| `run_started_at` tie-break | Lower `id` ignored | Equal `run_started_at` -> higher `id` wins | — | — | AC1, AC6 |
| HTTP request timeout | Fast response (< 10s) | 10s timeout ceiling | — | Stalled > 10s -> `false`, 1 request (no retry) | AC5 |

### Decision table testing

#### Script verdict (`scripts/ci-queue-skip.py`)

| Git checks (1-4) pass | `GITHUB_RUN_ATTEMPT == 1` | Env & API valid | Latest PR run `completed`+`success` | `build-and-test` Gradle step `success` | No blocking same-tree `merge_group` run | Verdict (exit code) | Cases |
|---|---|---|---|---|---|---|---|
| No | Any | Any | Any | Any | Any | `false <reason>` (0), 0 HTTP calls | AC2, AC3, AC8, AC9 |
| Yes | No | Any | Any | Any | Any | `false <reason>` (0), 0 HTTP calls | AC14 |
| Yes | Yes | No | Any | Any | Any | `false <reason>` (0) | AC5 |
| Yes | Yes | Yes | No (none / failed / cancelled / in_progress / null `run_started_at`) | Any | Any | `false <reason>` (0) | AC4, AC6 |
| Yes | Yes | Yes | Yes | No (skipped / failed / cancelled / null / missing) | Any | `false <reason>` (0) | AC7 |
| Yes | Yes | Yes | Yes | Yes | No (same-tree failure/timed_out/cancelled/startup_failure/in_progress/attempt>1) | `false <reason>` (0) | AC14 |
| Yes | Yes | Yes | Yes | Yes | Yes | `true <contains PR run id>` (0) | AC1 |

#### Workflow step execution (`.github/workflows/ci.yml`)

| `event_name` | `docs-only` (`outcome`, `docs_only`) | `queue-skip` (`outcome`, `already_checked`) | `jobSuccess` | `fetch-depth` | `docs-only` runs | `queue-skip` runs | Python & Policy run | JDK & Gradle run | Upload report runs | Cases |
|---|---|---|---|---|---|---|---|---|---|---|
| `pull_request` | `(success, "")` | n/a | true | `2` | Yes | No | Yes | Yes | Yes | AC10, AC15 |
| `pull_request` | `(success, "")` | n/a | false | `2` | No | No | No | No | Yes (`always()`) | AC10 |
| `pull_request` | `(success, "true")` | n/a | true / false | `2` | Yes / No | No | Yes / No | No | No | AC10 |
| `pull_request` | `(success, "")` | `(success, "true")` | true | `2` | Yes | No | Yes | Yes | Yes | AC10 |
| `push` | n/a | n/a | true | `2` | No | No | Yes | Yes | Yes | AC10, AC15 |
| `push` | n/a | n/a | false | `2` | No | No | No | No | Yes (`always()`) | AC10 |
| `push` | n/a | `(success, "true")` | true | `2` | No | No | Yes | Yes | Yes | AC10 |
| `merge_group` | n/a | `(success, "true")` | true | `0` | No | Yes | Yes | No | No | AC11, AC15 |
| `merge_group` | n/a | `(success, "true")` | false | `0` | No | No | No | No | No | AC11 |
| `merge_group` | n/a | `(success, "")` | true / false | `0` | No | Yes / No | Yes / No | Yes / No | Yes | AC11 |
| `merge_group` | n/a | `(failure, "")` | true / false | `0` | No | Yes / No | Yes / No | Yes / No | Yes | AC11 |
| `merge_group` | n/a | `(failure, "true")` | true | `0` | No | Yes | Yes | Yes | Yes | AC11 |
| `merge_group` | n/a | `(cancelled, "true")` / `(skipped, "true")` | true | `0` | No | Yes | Yes | Yes | Yes | AC11 |

### State transition testing

| Subject | Initial state | Event / transition | Expected verdict | Cases |
|---|---|---|---|---|
| PR runs for `P2` | No run | Queue check runs | `false` | AC4 |
| PR runs for `P2` | Earlier run `completed/failure` | Newer run (or re-run, later `run_started_at`) `completed/success` with Gradle step `success` | `true` (reports newer run id) | AC1 |
| PR runs for `P2` | Earlier run `completed/success` | Newer run `in_progress`, `queued`, `completed/failure`, or `completed/cancelled` | `false` | AC6 |
| Queue runs for tree `T` | No prior queue run (only current run `in_progress`, attempt 1) | Queue check runs | `true` | AC1 |
| Queue runs for tree `T` | Prior queue run `completed/success` (`run_attempt=1`) | New queue run for same tree `T` (`attempt=1`) | `true` | AC1 |
| Queue runs for tree `T` | Prior queue run `failure` / `timed_out` / `cancelled` / `startup_failure` | Re-queued with same tree `T` | `false` | AC14 |
| Queue runs for tree `T` | Other queue run (`id != GITHUB_RUN_ID`) `in_progress` for tree `T` | Queue check runs | `false` | AC14 |
| Queue runs for tree `T` | Other queue run failed attempt 1, succeeded on re-run (`run_attempt=2`) in newest 100 | New queue run for same tree `T` | `false` | AC14 |
| Current queue run | Attempt 1 failed -> re-run attempt 2 (`GITHUB_RUN_ATTEMPT=2`, same `GITHUB_RUN_ID`) | Queue check runs | `false` before first API call | AC14 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/QueueSkipGitAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC8, AC9

```kotlin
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
                runGit(
                    tempRoot.toFile(),
                    "clone",
                    "--no-local",
                    "--depth",
                    SHALLOW_DEPTH,
                    "--branch",
                    "queue-tip",
                    origin.toURI().toString(),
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
private const val CURRENT_RUN_ID = 90_001L
private const val UNRELATED_QUEUE_RUN_ID = 90_002L
private const val UNRELATED_FAILED_QUEUE_ID = 90_003L
private const val SAME_TREE_PASSED_QUEUE_ID = 90_004L
private const val PR_RUN_ID_PRIMARY = 50_001L
private const val PR_RUN_ID_SECONDARY = 50_002L
private const val SECOND_ATTEMPT = 2
private const val PAGE_SIZE = 100
private const val PAGINATED_JOB_TOTAL = 101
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

private data class ScriptOutput(val exitCode: Int, val stdout: String, val stderr: String)

private data class MockServer(val baseUrl: String, val requests: AtomicInteger, val stop: () -> Unit)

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

private fun runVerdict(workDir: File, args: List<String>, apiUrl: String): ScriptOutput {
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
    return ScriptOutput(process.exitValue(), stdout, stderr)
}

private fun startPassingApiServer(config: PassingApiConfig): MockServer {
    val requests = AtomicInteger(0)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { ex ->
        requests.incrementAndGet()
        val authOk = ex.requestHeaders.getFirst("Authorization") == "Bearer $TEST_TOKEN"
        val query = (ex.requestURI.rawQuery ?: "").split("&").filter { it.isNotEmpty() }
            .associate { part -> part.substringBefore("=") to part.substringAfter("=", "") }
        val page = query["page"]?.toIntOrNull() ?: 1
        val (status, body) = when {
            !authOk -> HTTP_UNAUTHORIZED to mapOf("message" to "bad token")
            ex.requestURI.path == "/repos/$TEST_REPO/actions/workflows/ci.yml/runs" &&
                query["event"] == "pull_request" && query["head_sha"] == config.prHead -> {
                val runs = mutableListOf(
                    mapOf(
                        "id" to config.prRunId,
                        "event" to "pull_request",
                        "head_sha" to config.prHead,
                        "status" to "completed",
                        "conclusion" to "success",
                        "run_attempt" to config.prRunAttempt,
                        "run_started_at" to LATER_TIME,
                    ),
                )
                config.extraEarlierFailedRunId?.let { failedId ->
                    runs.add(
                        mapOf(
                            "id" to failedId,
                            "event" to "pull_request",
                            "head_sha" to config.prHead,
                            "status" to "completed",
                            "conclusion" to "failure",
                            "run_attempt" to 1,
                            "run_started_at" to if (config.sameStartTimeTie) LATER_TIME else EARLIER_TIME,
                        ),
                    )
                }
                HTTP_OK to mapOf("total_count" to runs.size, "workflow_runs" to if (page == 1) runs else emptyList())
            }
            ex.requestURI.path == "/repos/$TEST_REPO/actions/runs/${config.prRunId}/jobs" &&
                query["filter"] == "latest" -> {
                val targetJob = mapOf(
                    "name" to JOB_NAME,
                    "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
                )
                val otherJob = mapOf(
                    "name" to "unrelated-job",
                    "steps" to listOf(mapOf("name" to "noop", "conclusion" to "skipped")),
                )
                val payload = if (config.paginatedJobs) {
                    val items = if (page == 1) List(PAGE_SIZE) { otherJob } else if (page == 2) listOf(targetJob) else emptyList()
                    mapOf("total_count" to PAGINATED_JOB_TOTAL, "jobs" to items)
                } else {
                    mapOf("total_count" to 2, "jobs" to if (page == 1) listOf(otherJob, targetJob) else emptyList())
                }
                HTTP_OK to payload
            }
            ex.requestURI.path == "/repos/$TEST_REPO/actions/workflows/ci.yml/runs" &&
                query["event"] == "merge_group" -> {
                val runs = when (query["status"]) {
                    "failure" -> listOf(
                        mapOf(
                            "id" to UNRELATED_FAILED_QUEUE_ID,
                            "event" to "merge_group",
                            "status" to "completed",
                            "conclusion" to "failure",
                            "run_attempt" to 1,
                            "head_commit" to mapOf("tree_id" to UNRELATED_TREE_SHA),
                        ),
                    )
                    null -> listOf(
                        mapOf(
                            "id" to CURRENT_RUN_ID,
                            "event" to "merge_group",
                            "status" to "in_progress",
                            "conclusion" to null,
                            "run_attempt" to 1,
                            "head_commit" to mapOf("tree_id" to config.queueTree),
                        ),
                        mapOf(
                            "id" to UNRELATED_QUEUE_RUN_ID,
                            "event" to "merge_group",
                            "status" to "in_progress",
                            "conclusion" to null,
                            "run_attempt" to 1,
                            "head_commit" to mapOf("tree_id" to UNRELATED_TREE_SHA),
                        ),
                        mapOf(
                            "id" to SAME_TREE_PASSED_QUEUE_ID,
                            "event" to "merge_group",
                            "status" to "completed",
                            "conclusion" to "success",
                            "run_attempt" to 1,
                            "head_commit" to mapOf("tree_id" to config.queueTree),
                        ),
                    )
                    else -> emptyList()
                }
                HTTP_OK to mapOf("total_count" to runs.size, "workflow_runs" to if (page == 1) runs else emptyList())
            }
            else -> HTTP_NOT_FOUND to mapOf("message" to "not found")
        }
        val bytes = MAPPER.writeValueAsBytes(body)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }
    server.start()
    return MockServer("http://127.0.0.1:${server.address.port}", requests) { server.stop(0) }
}

private fun assertTrueVerdict(output: ScriptOutput, expectedRunId: Long) {
    output.exitCode shouldBe 0
    val lines = output.stdout.trimEnd('\r', '\n').lines()
    lines.size shouldBe 1
    val line = lines.single()
    line shouldStartWith "true "
    line.substringAfter(" ") shouldContain expectedRunId.toString()
}

private fun assertFalseVerdict(output: ScriptOutput) {
    output.exitCode shouldBe 0
    val lines = output.stdout.trimEnd('\r', '\n').lines()
    lines.size shouldBe 1
    val line = lines.single()
    line shouldStartWith "false "
    line.substringAfter(" ").shouldNotBeBlank()
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/QueueSkipApiAcceptanceTest.kt`
Cases: AC4, AC5, AC6, AC7, AC14

```kotlin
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

        When("newest-100 unfiltered merge_group has total_count > 1000 and status=failure has exactly 1000 unrelated") {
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
                    ApiOverrides(prRuns = { jsonResponse(mapOf("total_count" to "1", "workflow_runs" to emptyList<Any>())) }),
                    ApiOverrides(prRuns = { jsonResponse(mapOf("total_count" to 1, "workflow_runs" to emptyMap<String, Any>())) }),
                    ApiOverrides(jobs = { _, _ -> jsonResponse(mapOf("total_count" to 1, "jobs" to listOf(badJob))) }),
                    ApiOverrides(
                        mergeGroupLatest = { jsonResponse(mapOf("total_count" to 1, "workflow_runs" to listOf(badQueueRun))) },
                    ),
                    ApiOverrides(
                        mergeGroupLatest = { jsonResponse(mapOf("total_count" to 1, "workflow_runs" to listOf(badQueueType))) },
                    ),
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
                            "failure" to {
                                jsonResponse(mapOf("total_count" to OVER_LIMIT_RESULTS, "workflow_runs" to listOf(failureRun)))
                            },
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

private data class ScriptOutput(val exitCode: Int, val stdout: String, val stderr: String)

private data class MockRequest(val path: String, val query: Map<String, String>, val authHeader: String?)

private data class MockResponse(val status: Int, val body: String)

private data class MockServer(val baseUrl: String, val requests: AtomicInteger, val stop: () -> Unit)

private data class ApiOverrides(
    val prRuns: ((Int) -> MockResponse)? = null,
    val jobs: ((Long, Int) -> MockResponse)? = null,
    val mergeGroupByStatus: Map<String, (Int) -> MockResponse> = emptyMap(),
    val mergeGroupLatest: ((Int) -> MockResponse)? = null,
)

private fun jsonResponse(payload: Any): MockResponse = MockResponse(HTTP_OK, MAPPER.writeValueAsString(payload))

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
): ScriptOutput {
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
    return ScriptOutput(process.exitValue(), stdout, stderr)
}

private fun startMockServer(handler: (MockRequest) -> MockResponse): MockServer {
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
    return MockServer("http://127.0.0.1:${server.address.port}", requests) {
        server.stop(0)
        executor.shutdownNow()
    }
}

private fun defaultApiResponse(fixture: QueueFixture, req: MockRequest, overrides: ApiOverrides): MockResponse {
    if (req.authHeader != "Bearer $TEST_TOKEN") {
        return MockResponse(HTTP_UNAUTHORIZED, """{"message":"unauthorized"}""")
    }
    val page = req.query["page"]?.toIntOrNull() ?: 1
    val runsPath = "/repos/$TEST_REPO/actions/workflows/ci.yml/runs"
    val jobsPrefix = "/repos/$TEST_REPO/actions/runs/"
    return when {
        req.path == runsPath && req.query["event"] == "pull_request" && req.query["head_sha"] == fixture.prHeadSha -> {
            val defaultRun = buildPrRun(
                PR_RUN_ID,
                "completed",
                "success",
                LATER_TIME,
                mapOf("head_sha" to fixture.prHeadSha),
            )
            overrides.prRuns?.invoke(page)
                ?: jsonResponse(mapOf("total_count" to 1, "workflow_runs" to if (page == 1) listOf(defaultRun) else emptyList()))
        }
        req.path.startsWith(jobsPrefix) && req.path.endsWith("/jobs") && req.query["filter"] == "latest" -> {
            val runId = req.path.removePrefix(jobsPrefix).removeSuffix("/jobs").toLong()
            val defaultJob = mapOf(
                "name" to JOB_NAME,
                "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
            )
            overrides.jobs?.invoke(runId, page)
                ?: jsonResponse(mapOf("total_count" to 1, "jobs" to if (page == 1) listOf(defaultJob) else emptyList()))
        }
        req.path == runsPath && req.query["event"] == "merge_group" -> {
            val status = req.query["status"]
            if (status != null) {
                overrides.mergeGroupByStatus[status]?.invoke(page)
                    ?: jsonResponse(mapOf("total_count" to 0, "workflow_runs" to emptyList<Any>()))
            } else {
                val current = buildQueueRun(CURRENT_RUN_ID, fixture.queueTree, "in_progress", null, 1)
                val unrelated = buildQueueRun(UNRELATED_RUN_BASE, OTHER_TREE_SHA, "in_progress", null, 1)
                overrides.mergeGroupLatest?.invoke(page)
                    ?: jsonResponse(mapOf("total_count" to 2, "workflow_runs" to listOf(current, unrelated)))
            }
        }
        else -> MockResponse(HTTP_NOT_FOUND, """{"message":"not found"}""")
    }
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

private fun assertTrueVerdict(output: ScriptOutput, expectedRunId: Long) {
    output.exitCode shouldBe 0
    val lines = output.stdout.trimEnd('\r', '\n').lines()
    lines.size shouldBe 1
    val line = lines.single()
    line shouldStartWith "true "
    line.substringAfter(" ") shouldContain expectedRunId.toString()
}

private fun assertFalseVerdict(output: ScriptOutput) {
    output.exitCode shouldBe 0
    val lines = output.stdout.trimEnd('\r', '\n').lines()
    lines.size shouldBe 1
    val line = lines.single()
    line shouldStartWith "false "
    line.substringAfter(" ").shouldNotBeBlank()
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/QueueSkipWorkflowAcceptanceTest.kt`
Cases: AC10, AC11, AC15

```kotlin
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
            Then("pull_request targets only main, merge_group is enabled, and permissions are contents+actions read only") {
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
            Then("has id queue-skip, continue-on-error, timeout 3, GITHUB_TOKEN env, and sits between docs-only and JDK") {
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
                evalStepIf(stepByName[STEP_QUEUE_SKIP].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_PYTHON].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_POLICY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx + mapOf("success()" to false)) shouldBe false
            }
        }

        When("event is push to main") {
            Then("skips docs-only and queue-skip and runs Python, Policy, JDK, Gradle, and Upload") {
                val ctx = ghaContext(eventName = "push")
                evalStepIf(stepByName[STEP_DOCS_ONLY].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_QUEUE_SKIP].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_PYTHON].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_POLICY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx + mapOf("success()" to false)) shouldBe true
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
                evalStepIf(stepByName[STEP_DOCS_ONLY].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_QUEUE_SKIP].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_PYTHON].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_POLICY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx + mapOf("success()" to false)) shouldBe false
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
                    evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe true
                    evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe true
                    evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe true
                    evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx + mapOf("success()" to false)) shouldBe true
                }
            }
        }

        When("executing the queue-skip step run block on a valid merge commit with the real script at HEAD^1") {
            Then("prints the verdict with PR run id and writes already_checked=true to GITHUB_OUTPUT") {
                val runScript = stepByName[STEP_QUEUE_SKIP].shouldNotBeNull()["run"] as String
                val realScript = File(SCRIPT_REL_PATH).readText()
                val repo = createStepRepo(tempRoot, "ac11-valid", baseScript = realScript, headScript = null)
                val api = startMinimalApiServer(repo.prHeadSha, repo.queueTree, PR_RUN_ID)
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
                val api = startMinimalApiServer(repo.prHeadSha, repo.queueTree, PR_RUN_ID)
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
                    val api = startMinimalApiServer(repo.prHeadSha, repo.queueTree, PR_RUN_ID)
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
private const val CURRENT_RUN_ID = 91_001L
private const val PR_RUN_ID = 55_555L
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

private val ghaContext = {
    eventName: String,
    docsOutcome: String,
    docsOnly: String,
    queueOutcome: String,
    alreadyChecked: String ->
    mapOf<String, Any?>(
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
}

private fun ghaContext(
    eventName: String,
    docsOutcome: String = "skipped",
    docsOnly: String = "",
    queueOutcome: String = "skipped",
    alreadyChecked: String = "",
): Map<String, Any?> = ghaContext.invoke(eventName, docsOutcome, docsOnly, queueOutcome, alreadyChecked)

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

private fun evalGhaValue(raw: Any, ctx: Map<String, Any?>): Any? {
    if (raw is Number || raw is Boolean) return raw
    val text = raw.toString().trim()
    val unwrapped = if (text.startsWith("\${{") && text.endsWith("}}")) {
        text.removePrefix("\${{").removeSuffix("}}").trim()
    } else {
        return text
    }
    val tokens = GHA_TOKEN_REGEX.findAll(unwrapped).map { it.value }.toList()
    check(tokens.joinToString("") == unwrapped.replace(Regex("""\s+"""), "")) {
        "Unsupported GitHub Actions expression syntax: $unwrapped"
    }
    return GhaParser(tokens, ctx).parseOr()
}

private fun evalStepIf(step: Map<String, Any?>, ctx: Map<String, Any?>): Boolean {
    val rawIf = step["if"]?.toString()?.trim()
    if (rawIf == null) return isTruthy(ctx["success()"])
    val unwrapped = rawIf.removePrefix("\${{").removeSuffix("}}").trim()
    val tokens = GHA_TOKEN_REGEX.findAll(unwrapped).map { it.value }.toList()
    check(tokens.joinToString("") == unwrapped.replace(Regex("""\s+"""), "")) {
        "Unsupported GitHub Actions if-expression: $unwrapped"
    }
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

private fun startMinimalApiServer(prHead: String, queueTree: String, prRunId: Long): MinimalApi {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { ex ->
        val query = (ex.requestURI.rawQuery ?: "").split("&").filter { it.isNotEmpty() }
            .associate { part -> part.substringBefore("=") to part.substringAfter("=", "") }
        val (status, payload) = when {
            ex.requestURI.path == "/repos/$TEST_REPO/actions/workflows/ci.yml/runs" &&
                query["event"] == "pull_request" && query["head_sha"] == prHead -> {
                val run = mapOf(
                    "id" to prRunId,
                    "event" to "pull_request",
                    "head_sha" to prHead,
                    "status" to "completed",
                    "conclusion" to "success",
                    "run_attempt" to 1,
                    "run_started_at" to "2026-12-27T10:00:00Z",
                )
                HTTP_OK to mapOf("total_count" to 1, "workflow_runs" to listOf(run))
            }
            ex.requestURI.path == "/repos/$TEST_REPO/actions/runs/$prRunId/jobs" -> {
                val job = mapOf(
                    "name" to JOB_NAME,
                    "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
                )
                HTTP_OK to mapOf("total_count" to 1, "jobs" to listOf(job))
            }
            ex.requestURI.path == "/repos/$TEST_REPO/actions/workflows/ci.yml/runs" &&
                query["event"] == "merge_group" -> {
                val runs = if (query["status"] == null) {
                    listOf(
                        mapOf(
                            "id" to CURRENT_RUN_ID,
                            "event" to "merge_group",
                            "status" to "in_progress",
                            "conclusion" to null,
                            "run_attempt" to 1,
                            "head_commit" to mapOf("tree_id" to queueTree),
                        ),
                    )
                } else {
                    emptyList()
                }
                HTTP_OK to mapOf("total_count" to runs.size, "workflow_runs" to runs)
            }
            else -> HTTP_NOT_FOUND to mapOf("message" to "not found")
        }
        val bytes = MAPPER.writeValueAsBytes(payload)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }
    server.start()
    return MinimalApi("http://127.0.0.1:${server.address.port}") { server.stop(0) }
}
```

## Questions

None.
