## Technique tables

### Equivalence partitioning

| Case | Dimension | Valid / Skip partition | Invalid / Full-check partition |
|---|---|---|---|
| AC1, AC9 | CLI arguments | Exactly 1 arg resolving to a 2-parent merge commit | 0 args, >1 args, nonexistent ref, non-commit object (tree), non-git working directory |
| AC1, AC9 | Commit parent count | 2 parents (`P1`, `P2`) | 0 parents (root), 1 parent (ordinary), 3+ parents (octopus merge) |
| AC1, AC2, AC3, AC9 | Ancestry (`P1` vs `P2`) | `P1` is an ancestor of `P2` | `main` advanced with file or empty commit; another PR queued ahead (`P1` is prior queue merge); shallow history where `merge-base` fails |
| AC1, AC9 | Tree equality | `<commit>^{tree} == P2^{tree}` | `<commit>^{tree} != P2^{tree}` (evil merge) |
| AC8 | Changed paths (`P1..P2`) | Only regular code/docs outside `.github/` and `scripts/ci-queue-skip.py` | Modified/added/deleted/renamed `.github/workflows/ci.yml`, `.github/*`, `.github/**/*`, or `scripts/ci-queue-skip.py` |
| AC4, AC6 | PR runs for `P2` | At least one matching `pull_request` run for `P2`; latest by `(run_started_at, id)` is `completed` + `success` (attempt 1 or re-run) | 0 runs, wrong `head_sha`, wrong `event`, latest run `failure` / `cancelled` / `in_progress`, or any run with null `run_started_at` |
| AC7 | PR run jobs (`filter=latest`) | Job `build-and-test` contains step `Build & Test + preference seed consistency test` with `conclusion == "success"` | Step `skipped` / `failure` / `cancelled` / `null`, step missing from `build-and-test`, or step only present in another job |
| AC14 | Queue run history (`merge_group`) | Current run `GITHUB_RUN_ATTEMPT == 1`; no other same-tree run in failure-status queries or newest-100 outside `(completed, success, run_attempt == 1)` | Current run `GITHUB_RUN_ATTEMPT != 1`; same-tree run in `failure`/`timed_out`/`cancelled`/`startup_failure`; same-tree in-progress or re-run (`run_attempt > 1`) in newest-100 |
| AC5 | Environment & API transport/payload | All 5 env vars non-empty; valid JSON with required fields & types; full pagination matches `total_count <= 1000` | Any env var missing/empty; HTTP 4xx/5xx; connection refused; >10s timeout; empty body; invalid JSON; missing required field or wrong type; truncated full pagination or `total_count > 1000` |
| AC10, AC11, AC15 | Workflow event & step gating | `merge_group` with `queue-skip` `outcome=success` & `already_checked=true` skips JDK/Gradle/Upload only | `pull_request` (code or docs-only), `push`, or `merge_group` with unset output or non-success `queue-skip` outcome runs full check (or existing docs-only behavior) |

### Boundary value analysis

| Case | Ordered dimension | Below / Outside | Boundary (valid) | Above / Outside |
|---|---|---|---|---|
| AC9 | CLI argument count | 0 args -> `false` | 1 arg -> proceeds | 2 args -> `false` |
| AC9 | Commit parent count | 0, 1 parents -> `false` | 2 parents -> proceeds | 3 parents -> `false` |
| AC9 | Shallow clone depth | Depth 2 on 3-commit PR -> `false` | Full history -> `true` | — |
| AC1, AC6, AC14 | Pagination page boundary | 1 page (`<= 100` items) | Exact page boundary (`101` items across 2 pages; `1000` items across 10 pages for full-pagination endpoints) | `1001` items (`total_count > 1000`) on full-pagination endpoint -> `false`; `total_count > 1000` on newest-100 unfiltered `merge_group` -> allowed |
| AC1, AC6 | Latest PR run tie-breaker | Earlier `run_started_at` | Equal `run_started_at` -> higher `id` wins | Newer `run_started_at` |
| AC14 | `GITHUB_RUN_ATTEMPT` | Empty / missing -> `false` | `1` -> proceeds | `2` -> `false` before any HTTP request |
| AC5 | HTTP request timeout | Fast response -> proceeds | 10s limit | >10s stall -> `false` with no retry (1 request) |
| AC15 | Checkout `fetch-depth` | — | `0` on `merge_group`, `2` on `pull_request` and `push` | — |

### Decision table testing

| Condition combination | AC1 | AC2/3 | AC8 | AC9 | AC4/6 | AC7 | AC14 | AC5 |
|---|---|---|---|---|---|---|---|---|
| Git structure, ancestry, tree, diff valid | Y | N (ancestry) | N (diff) | N (args/parents/tree/git) | Y | Y | Y | Y |
| `GITHUB_RUN_ATTEMPT == 1` & env present | Y | — | — | — | Y | Y | N or Y | N (env) or Y |
| API reachable, valid JSON, complete pages | Y | — | — | — | Y | Y | Y | N |
| Latest PR run `completed` + `success` | Y | — | — | — | N | Y | Y | — |
| `build-and-test` Gradle step `success` | Y | — | — | — | — | N | Y | — |
| No blocking same-tree `merge_group` run | Y | — | — | — | — | — | N | — |
| Expected verdict & exit code | `true <id>`, exit 0 | `false`, exit 0, 0 HTTP calls | `false`, exit 0, 0 HTTP calls | `false`, exit 0, 0 HTTP calls | `false`, exit 0 | `false`, exit 0 | `false`, exit 0 | `false`, exit 0 |

| Workflow event | `docs_only` | `queue-skip.outcome` | `already_checked` | `queue-skip` runs | Python & Policy run | JDK / Gradle / Upload run |
|---|---|---|---|---|---|---|
| `pull_request` | `""` | `skipped` | `""` | No | Yes | Yes (Upload also on failure) |
| `pull_request` | `true` | `skipped` | `""` | No | Yes | No (Upload skipped even on failure) |
| `push` | `""` | `skipped` | `""` | No | Yes | Yes (Upload also on failure) |
| `pull_request` / `push` | `""` | `success` | `true` | No | Yes | Yes (queue skip scoped to `merge_group`) |
| `merge_group` | `""` | `success` | `true` | Yes | Yes | No (Upload skipped even on failure) |
| `merge_group` | `""` | `success` | `""` | Yes | Yes | Yes (Upload also on failure) |
| `merge_group` | `""` | `failure` / `cancelled` / `skipped` | `""` or `true` | Yes | Yes | Yes (Upload also on failure) |

### State transition testing

| Case | Prior state | Event | Expected verdict / state | Disallowed transition |
|---|---|---|---|---|
| AC1 | Earlier PR run failed for `P2` | Newer PR run for `P2` succeeds (or re-run succeeds) | `true <newer-id>` | Never stays blocked by superseded PR failure |
| AC6 | Earlier PR run succeeded for `P2` | Newer PR run for `P2` fails, cancels, is in progress, or queues with null `run_started_at` | `false` | Never skips based on older passing PR run |
| AC14 | PR run succeeded for `P2` | Prior `merge_group` run for same tree failed, timed out, cancelled, startup-failed, is in progress, or was re-run | `false` | Never skips once same tree had a non-clean queue run |
| AC14 | Current `merge_group` run failed on attempt 1 | Same run re-executed as `GITHUB_RUN_ATTEMPT=2` | `false` (0 API calls) | Never skips on queue re-run |
| AC11 | PR modifies `scripts/ci-queue-skip.py` in `HEAD` | Queue step runs `HEAD^1` copy of script | `already_checked` not set to `true` | Never executes PR's modified script from `HEAD` |

## Tests

### src/test/java/com/dogGetDrunk/meetjyou/acceptance/QueueSkipGitAcceptanceTest.kt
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

private class PassingApiHandler(private val config: PassingApiConfig) {
    fun respond(path: String, query: Map<String, String>): Pair<Int, Any> {
        val page = query["page"]?.toIntOrNull() ?: 1
        val runsPath = "/repos/$TEST_REPO/actions/workflows/ci.yml/runs"
        val jobsPath = "/repos/$TEST_REPO/actions/runs/${config.prRunId}/jobs"
        val isPrRuns = path == runsPath &&
            query["event"] == "pull_request" &&
            query["head_sha"] == config.prHead
        return when {
            isPrRuns -> HTTP_OK to prRunsResponse(page)
            path == jobsPath && query["filter"] == "latest" -> HTTP_OK to jobsResponse(page)
            path == runsPath && query["event"] == "merge_group" ->
                HTTP_OK to mergeGroupResponse(query["status"], page)
            else -> HTTP_NOT_FOUND to mapOf("message" to "not found")
        }
    }

    private fun prRunsResponse(page: Int): Map<String, Any> {
        val runs = mutableListOf(prRun(config.prRunId, "success", config.prRunAttempt, LATER_TIME))
        config.extraEarlierFailedRunId?.let { failedId ->
            val startedAt = if (config.sameStartTimeTie) LATER_TIME else EARLIER_TIME
            runs.add(prRun(failedId, "failure", 1, startedAt))
        }
        val pageItems = if (page == 1) runs else emptyList()
        return mapOf("total_count" to runs.size, "workflow_runs" to pageItems)
    }

    private fun jobsResponse(page: Int): Map<String, Any> {
        val targetJob = mapOf(
            "name" to JOB_NAME,
            "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
        )
        val otherJob = mapOf(
            "name" to "unrelated-job",
            "steps" to listOf(mapOf("name" to "noop", "conclusion" to "skipped")),
        )
        return if (config.paginatedJobs) {
            val items = when (page) {
                1 -> List(PAGE_SIZE) { otherJob }
                2 -> listOf(targetJob)
                else -> emptyList()
            }
            mapOf("total_count" to PAGINATED_JOB_TOTAL, "jobs" to items)
        } else {
            val items = if (page == 1) listOf(otherJob, targetJob) else emptyList()
            mapOf("total_count" to 2, "jobs" to items)
        }
    }

    private fun mergeGroupResponse(status: String?, page: Int): Map<String, Any> {
        val runs = when (status) {
            "failure" -> listOf(
                queueRun(UNRELATED_FAILED_QUEUE_ID, UNRELATED_TREE_SHA, "completed", "failure"),
            )
            null -> listOf(
                queueRun(CURRENT_RUN_ID, config.queueTree, "in_progress", null),
                queueRun(UNRELATED_QUEUE_RUN_ID, UNRELATED_TREE_SHA, "in_progress", null),
                queueRun(SAME_TREE_PASSED_QUEUE_ID, config.queueTree, "completed", "success"),
            )
            else -> emptyList()
        }
        val pageItems = if (page == 1) runs else emptyList()
        return mapOf("total_count" to runs.size, "workflow_runs" to pageItems)
    }

    private fun prRun(id: Long, conclusion: String, attempt: Int, startedAt: String): Map<String, Any?> = mapOf(
        "id" to id,
        "event" to "pull_request",
        "head_sha" to config.prHead,
        "status" to "completed",
        "conclusion" to conclusion,
        "run_attempt" to attempt,
        "run_started_at" to startedAt,
    )

    private fun queueRun(id: Long, treeId: String, status: String, conclusion: String?): Map<String, Any?> = mapOf(
        "id" to id,
        "event" to "merge_group",
        "status" to status,
        "conclusion" to conclusion,
        "run_attempt" to 1,
        "head_commit" to mapOf("tree_id" to treeId),
    )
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

private fun parseQuery(rawQuery: String?): Map<String, String> =
    (rawQuery ?: "").split("&").filter { it.isNotEmpty() }
        .associate { part -> part.substringBefore("=") to part.substringAfter("=", "") }

private fun startPassingApiServer(config: PassingApiConfig): MockServer {
    val requests = AtomicInteger(0)
    val handler = PassingApiHandler(config)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { ex ->
        requests.incrementAndGet()
        val authOk = ex.requestHeaders.getFirst("Authorization") == "Bearer $TEST_TOKEN"
        val query = parseQuery(ex.requestURI.rawQuery)
        val (status, body) = if (authOk) {
            handler.respond(ex.requestURI.path, query)
        } else {
            HTTP_UNAUTHORIZED to mapOf("message" to "bad token")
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

### src/test/java/com/dogGetDrunk/meetjyou/acceptance/QueueSkipApiAcceptanceTest.kt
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
                            val runs = listOf(currentRun, blocking)
                            jsonResponse(mapOf("total_count" to 2, "workflow_runs" to runs))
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

        When("newest-100 merge_group has total_count > 1000 and status=failure has 1000 unrelated") {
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
                            val payload = mapOf(
                                "total_count" to LARGE_QUEUE_HISTORY,
                                "workflow_runs" to newestPage,
                            )
                            jsonResponse(payload)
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
                val badTotalCount = mapOf("total_count" to "1", "workflow_runs" to emptyList<Any>())
                val badRunsType = mapOf("total_count" to 1, "workflow_runs" to emptyMap<String, Any>())
                val malformedCases = listOf(
                    ApiOverrides(prRuns = { MockResponse(HTTP_OK, "") }),
                    ApiOverrides(prRuns = { MockResponse(HTTP_OK, "{not-valid-json") }),
                    ApiOverrides(prRuns = { jsonResponse(mapOf("workflow_runs" to emptyList<Any>())) }),
                    ApiOverrides(prRuns = { jsonResponse(badTotalCount) }),
                    ApiOverrides(prRuns = { jsonResponse(badRunsType) }),
                    ApiOverrides(
                        jobs = { _, _ ->
                            jsonResponse(mapOf("total_count" to 1, "jobs" to listOf(badJob)))
                        },
                    ),
                    ApiOverrides(
                        mergeGroupLatest = {
                            jsonResponse(mapOf("total_count" to 1, "workflow_runs" to listOf(badQueueRun)))
                        },
                    ),
                    ApiOverrides(
                        mergeGroupLatest = {
                            jsonResponse(mapOf("total_count" to 1, "workflow_runs" to listOf(badQueueType)))
                        },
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
                val overLimitPayload = mapOf(
                    "total_count" to OVER_LIMIT_RESULTS,
                    "workflow_runs" to listOf(failureRun),
                )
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
                            "failure" to { jsonResponse(overLimitPayload) },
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

private class DefaultApiResponder(
    private val fixture: QueueFixture,
    private val overrides: ApiOverrides,
) {
    fun respond(req: MockRequest): MockResponse {
        if (req.authHeader != "Bearer $TEST_TOKEN") {
            return MockResponse(HTTP_UNAUTHORIZED, """{"message":"unauthorized"}""")
        }
        val page = req.query["page"]?.toIntOrNull() ?: 1
        val runsPath = "/repos/$TEST_REPO/actions/workflows/ci.yml/runs"
        val jobsPrefix = "/repos/$TEST_REPO/actions/runs/"
        return when {
            isPrRunsRequest(req, runsPath) -> respondPrRuns(page)
            isJobsRequest(req, jobsPrefix) -> respondJobs(req.path, jobsPrefix, page)
            req.path == runsPath && req.query["event"] == "merge_group" ->
                respondMergeGroup(req.query["status"], page)
            else -> MockResponse(HTTP_NOT_FOUND, """{"message":"not found"}""")
        }
    }

    private fun isPrRunsRequest(req: MockRequest, runsPath: String): Boolean =
        req.path == runsPath &&
            req.query["event"] == "pull_request" &&
            req.query["head_sha"] == fixture.prHeadSha

    private fun isJobsRequest(req: MockRequest, jobsPrefix: String): Boolean =
        req.path.startsWith(jobsPrefix) &&
            req.path.endsWith("/jobs") &&
            req.query["filter"] == "latest"

    private fun respondPrRuns(page: Int): MockResponse {
        val defaultRun = buildPrRun(
            PR_RUN_ID,
            "completed",
            "success",
            LATER_TIME,
            mapOf("head_sha" to fixture.prHeadSha),
        )
        val items = if (page == 1) listOf(defaultRun) else emptyList()
        return overrides.prRuns?.invoke(page)
            ?: jsonResponse(mapOf("total_count" to 1, "workflow_runs" to items))
    }

    private fun respondJobs(path: String, jobsPrefix: String, page: Int): MockResponse {
        val runId = path.removePrefix(jobsPrefix).removeSuffix("/jobs").toLong()
        val defaultJob = mapOf(
            "name" to JOB_NAME,
            "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
        )
        val items = if (page == 1) listOf(defaultJob) else emptyList()
        return overrides.jobs?.invoke(runId, page)
            ?: jsonResponse(mapOf("total_count" to 1, "jobs" to items))
    }

    private fun respondMergeGroup(status: String?, page: Int): MockResponse {
        if (status != null) {
            return overrides.mergeGroupByStatus[status]?.invoke(page)
                ?: jsonResponse(mapOf("total_count" to 0, "workflow_runs" to emptyList<Any>()))
        }
        val current = buildQueueRun(CURRENT_RUN_ID, fixture.queueTree, "in_progress", null, 1)
        val unrelated = buildQueueRun(UNRELATED_RUN_BASE, OTHER_TREE_SHA, "in_progress", null, 1)
        val runs = listOf(current, unrelated)
        return overrides.mergeGroupLatest?.invoke(page)
            ?: jsonResponse(mapOf("total_count" to 2, "workflow_runs" to runs))
    }
}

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

private fun defaultApiResponse(fixture: QueueFixture, req: MockRequest, overrides: ApiOverrides): MockResponse =
    DefaultApiResponder(fixture, overrides).respond(req)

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

### src/test/java/com/dogGetDrunk/meetjyou/acceptance/QueueSkipWorkflowAcceptanceTest.kt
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
            Then("pull_request targets main only, merge_group is on, and permissions are read-only") {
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
            Then("sets id queue-skip, continue-on-error, timeout 3, GITHUB_TOKEN, between docs-only and JDK") {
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
                val failedCtx = ctx + mapOf("success()" to false)
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), failedCtx) shouldBe false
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
                val failedCtx = ctx + mapOf("success()" to false)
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
                evalStepIf(stepByName[STEP_DOCS_ONLY].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_QUEUE_SKIP].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_PYTHON].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_POLICY].shouldNotBeNull(), ctx) shouldBe true
                evalStepIf(stepByName[STEP_JDK].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_GRADLE].shouldNotBeNull(), ctx) shouldBe false
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), ctx) shouldBe false
                val failedCtx = ctx + mapOf("success()" to false)
                evalStepIf(stepByName[STEP_UPLOAD].shouldNotBeNull(), failedCtx) shouldBe false
            }
        }

        When("merge_group has queue-skip unset output or failure/cancelled/skipped outcome") {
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
private const val RUN_STARTED_AT = "2026-12-27T10:00:00Z"
private const val HTTP_OK = 200
private const val HTTP_UNAUTHORIZED = 401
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

private class MinimalApiHandler(
    private val prHead: String,
    private val queueTree: String,
    private val prRunId: Long,
) {
    fun respond(path: String, query: Map<String, String>): Pair<Int, Any> {
        val page = query["page"]?.toIntOrNull() ?: 1
        val runsPath = "/repos/$TEST_REPO/actions/workflows/ci.yml/runs"
        val jobsPath = "/repos/$TEST_REPO/actions/runs/$prRunId/jobs"
        val isPrRuns = path == runsPath &&
            query["event"] == "pull_request" &&
            query["head_sha"] == prHead
        return when {
            isPrRuns -> HTTP_OK to prRunsPayload(page)
            path == jobsPath && query["filter"] == "latest" -> HTTP_OK to jobsPayload(page)
            path == runsPath && query["event"] == "merge_group" ->
                HTTP_OK to mergeGroupPayload(query["status"], page)
            else -> HTTP_NOT_FOUND to mapOf("message" to "not found")
        }
    }

    private fun prRunsPayload(page: Int): Map<String, Any> {
        val run = mapOf(
            "id" to prRunId,
            "event" to "pull_request",
            "head_sha" to prHead,
            "status" to "completed",
            "conclusion" to "success",
            "run_attempt" to 1,
            "run_started_at" to RUN_STARTED_AT,
        )
        val items = if (page == 1) listOf(run) else emptyList()
        return mapOf("total_count" to 1, "workflow_runs" to items)
    }

    private fun jobsPayload(page: Int): Map<String, Any> {
        val job = mapOf(
            "name" to JOB_NAME,
            "steps" to listOf(mapOf("name" to GRADLE_STEP_NAME, "conclusion" to "success")),
        )
        val items = if (page == 1) listOf(job) else emptyList()
        return mapOf("total_count" to 1, "jobs" to items)
    }

    private fun mergeGroupPayload(status: String?, page: Int): Map<String, Any> {
        val runs = if (status == null && page == 1) {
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
        val total = if (status == null) 1 else 0
        return mapOf("total_count" to total, "workflow_runs" to runs)
    }
}

private fun tokenizeGha(expr: String): List<String> {
    val tokens = GHA_TOKEN_REGEX.findAll(expr).map { it.value }.toList()
    check(tokens.joinToString("") == expr.replace(Regex("""\s+"""), "")) {
        "Unsupported GitHub Actions expression syntax: $expr"
    }
    return tokens
}

private fun evalGhaValue(raw: Any, ctx: Map<String, Any?>): Any? {
    val text = raw.toString().trim()
    return when {
        raw is Number || raw is Boolean -> raw
        !text.startsWith("\${{") || !text.endsWith("}}") -> text
        else -> {
            val unwrapped = text.removePrefix("\${{").removeSuffix("}}").trim()
            GhaParser(tokenizeGha(unwrapped), ctx).parseOr()
        }
    }
}

private fun evalStepIf(step: Map<String, Any?>, ctx: Map<String, Any?>): Boolean {
    val rawIf = step["if"]?.toString()?.trim()
    return if (rawIf == null) {
        isTruthy(ctx["success()"])
    } else {
        val unwrapped = rawIf.removePrefix("\${{").removeSuffix("}}").trim()
        val tokens = tokenizeGha(unwrapped)
        val value = isTruthy(GhaParser(tokens, ctx).parseOr())
        val hasStatusFn = tokens.any { it in STATUS_FUNCTIONS }
        if (hasStatusFn) value else isTruthy(ctx["success()"]) && value
    }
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

private fun writeRepoFile(repo: File, relPath: String, content: String) {
    File(repo, relPath).apply { parentFile.mkdirs() }.writeText(content)
}

private fun createStepRepo(root: Path, name: String, baseScript: String?, headScript: String?): StepRepo {
    val repo = root.resolve(name).toFile().apply { mkdirs() }
    runGit(repo, "init")
    runGit(repo, "checkout", "-B", "main")
    runGit(repo, "config", "commit.gpgsign", "false")
    writeRepoFile(repo, "src/App.kt", "fun main() = Unit\n")
    writeRepoFile(repo, CI_WORKFLOW_PATH, "name: CI\n")
    baseScript?.let { writeRepoFile(repo, SCRIPT_REL_PATH, it) }
    runGit(repo, "add", ".")
    runGit(repo, "commit", "-m", "base")
    val p1 = runGit(repo, "rev-parse", "HEAD")
    writeRepoFile(repo, "src/Feature.kt", "val feature = 1\n")
    headScript?.let { writeRepoFile(repo, SCRIPT_REL_PATH, it) }
    runGit(repo, "add", ".")
    runGit(repo, "commit", "-m", "pr")
    val p2 = runGit(repo, "rev-parse", "HEAD")
    runGit(repo, "checkout", "--detach", p1)
    runGit(repo, "merge", "--no-ff", "-m", "queue merge", p2)
    val queueTree = runGit(repo, "rev-parse", "HEAD^{tree}")
    return StepRepo(repo, p2, queueTree)
}

private fun runStepScript(repo: StepRepo, runScript: String, apiUrl: String): StepRunResult {
    val runnerTemp = File(repo.dir.parentFile, "${repo.dir.name}-runner-temp").apply { mkdirs() }
    val outputFile = File(repo.dir.parentFile, "${repo.dir.name}-github-output").apply { writeText("") }
    val headSha = runGit(repo.dir, "rev-parse", "HEAD")
    val process = ProcessBuilder("bash", "-eo", "pipefail", "-c", runScript)
        .directory(repo.dir)
        .apply {
            environment()["GITHUB_API_URL"] = apiUrl
            environment()["GITHUB_REPOSITORY"] = TEST_REPO
            environment()["GITHUB_TOKEN"] = TEST_TOKEN
            environment()["GITHUB_RUN_ID"] = CURRENT_RUN_ID.toString()
            environment()["GITHUB_RUN_ATTEMPT"] = "1"
            environment()["GITHUB_SHA"] = headSha
            environment()["RUNNER_TEMP"] = runnerTemp.absolutePath
            environment()["GITHUB_OUTPUT"] = outputFile.absolutePath
        }
        .start()
    val stdout = process.inputStream.bufferedReader().readText()
    val stderr = process.errorStream.bufferedReader().readText()
    val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    check(finished) { "step script timed out; stderr=$stderr" }
    val outputLines = outputFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
    return StepRunResult(process.exitValue(), stdout, outputLines)
}

private fun startMinimalApiServer(prHead: String, queueTree: String, prRunId: Long): MinimalApi {
    val handler = MinimalApiHandler(prHead, queueTree, prRunId)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { ex ->
        val authOk = ex.requestHeaders.getFirst("Authorization") == "Bearer $TEST_TOKEN"
        val query = (ex.requestURI.rawQuery ?: "").split("&").filter { it.isNotEmpty() }
            .associate { part -> part.substringBefore("=") to part.substringAfter("=", "") }
        val (status, body) = if (authOk) {
            handler.respond(ex.requestURI.path, query)
        } else {
            HTTP_UNAUTHORIZED to mapOf("message" to "unauthorized")
        }
        val bytes = MAPPER.writeValueAsBytes(body)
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
