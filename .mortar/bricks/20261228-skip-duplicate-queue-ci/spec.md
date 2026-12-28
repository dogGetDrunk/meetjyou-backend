# Spec

Root idea: the merge queue run asks one read-only script whether its commit's content already passed the Gradle step in a pull request run. Only an explicit "true" skips; every other outcome runs the full check.

## Requirements

### REQ-001 Verdict script (AC1-AC9, AC14)

`scripts/ci-queue-skip.py <commit>` prints a verdict and always exits 0. All conditions must hold for `true`, checked in this order (git first, so most "no" answers need no network):

1. Exactly one argument, resolving to a commit with exactly two parents. P1 = first parent (main or the queue commit ahead), P2 = second parent (PR head). (AC9)
2. P1 is an ancestor of P2: `git merge-base --is-ancestor` exit 0. Exit 1 is "not contained" (AC2, AC3); any other exit is a failed lookup (AC9).
3. `<commit>^{tree}` equals `P2^{tree}`. (AC1, AC9)
4. `git diff --no-renames --name-only -z P1 P2` lists no path under `.github/` and not `scripts/ci-queue-skip.py`. (AC8)
5. Pull request runs for P2: `GET {api}/repos/{repo}/actions/workflows/ci.yml/runs?event=pull_request&head_sha={P2}&per_page=100&page=N`. The latest run is the one with the greatest `run_started_at` (start of its latest attempt), ties by `id`. It must have `status == "completed"` and `conclusion == "success"`. No run is a "no". (AC4, AC6)
6. Jobs of that run: `GET {api}/repos/{repo}/actions/runs/{id}/jobs?filter=latest&per_page=100&page=N`. The job named `build-and-test` must have the step `Build & Test + preference seed consistency test` with `conclusion == "success"`. (AC7)
7. Queue runs, `GET {api}/repos/{repo}/actions/workflows/ci.yml/runs?event=merge_group` with (AC14):
   - `&status=<value>&per_page=100&page=N`, all pages, for each `<value>` of `failure`, `timed_out`, `cancelled`, `startup_failure`: every unsuccessful run, however old. Only unsuccessful runs count towards the API's limit of 1000 results, so normal growth of the history never reaches it.
   - `&per_page=100&page=1` without `status`: the newest 100 runs, which also shows runs in progress and re-runs. This page need not be complete.

   Leave out the current run (`id == GITHUB_RUN_ID`). In the union, a run whose `head_commit.tree_id` equals the queue commit's tree and that is not `completed`, `success` and `run_attempt == 1` is a "no".
8. `GITHUB_RUN_ATTEMPT` is `1`. A re-run of the queue run keeps its id, so an earlier failed attempt would be invisible in step 7; a re-run always runs the full check. (AC14; checked before the first request)

Why the PR run checked exactly this content: a PR run checks the merge of the PR head and main at that time. Main only moves forward and P2 contains P1, so that older main is already in P2 and the merge has P2's tree. `on.pull_request.branches` in `ci.yml` is exactly `main`, so no run of the workflow merged P2 with another base; the script's test pins this.

Any exception (git failure, HTTP error, timeout, empty body, invalid JSON, missing field, wrong type, fewer items than `total_count` or more than 1000 results where all pages are read) is `false`. (AC5, AC9)

### REQ-002 Workflow (AC10, AC11, AC15)

`.github/workflows/ci.yml`, job `build-and-test`:

- Job `permissions`: `contents: read`, `actions: read`, nothing else. No step writes to the repository with the token.
- Checkout `fetch-depth: ${{ github.event_name != 'merge_group' && 2 || 0 }}`: full history in the queue, 2 elsewhere as today. The reverse form (`== 'merge_group' && 0 || 2`) always gives 2, because 0 is falsy.
- New step after "Detect docs-only change", name `Detect content already checked in the PR`, id `queue-skip`, `if: github.event_name == 'merge_group'`, `continue-on-error: true`, `timeout-minutes: 3`, env `GITHUB_TOKEN: ${{ github.token }}`. It writes the script as of `HEAD^1` to `$RUNNER_TEMP/ci-queue-skip.py` and runs that copy with `HEAD`, so a PR that changes the script is not judged by its own version. It prints the verdict and writes `already_checked=true` to `$GITHUB_OUTPUT` only when the first word is exactly `true`.
- The three Gradle-related steps (JDK setup, Gradle, report upload) keep their docs-only condition and add: not (`github.event_name == 'merge_group'` and `steps.queue-skip.outcome == 'success'` and `steps.queue-skip.outputs.already_checked == 'true'`). The upload keeps `always()`.
- "Set up Python" and "Verify pipeline policy" still run in the queue, so the job ends as a success.

### REQ-003 Documents (AC13)

- Root `CLAUDE.md`, the CI bullet: when the queue skips, and that anything unconfirmed runs the full check.
- `build.gradle.kts`: the test tasks declare `ci.yml` and `scripts/ci-queue-skip.py` as inputs. The acceptance tests read both at run time; undeclared, Gradle restores an old pass from its cache when only those files change.
- `ci.yml` comments: the "merge queue checks never skip" sentence and the push comment that says the queue's run checks the merged code are corrected.

### Tests

- Existing tests cannot prove these: `scripts/ci-docs-only.test.sh` covers another script and has no API side. New `scripts/ci-queue-skip.test.py` (unittest, real temporary git repositories, a local HTTP server as the API) covers AC1-AC9 and AC14, and pins what the script relies on in `ci.yml`: the job name, the step name and `on.pull_request.branches` being only `main`. Its API answers have the live shape: the current run in progress with `conclusion: null`, and an unrelated queue run in progress. It runs in "Verify pipeline policy", beside the other script test.
- AC10, AC11, AC15: acceptance tests over the parsed `ci.yml`.
- AC12, AC13: checked by the human.

## Settled interfaces

### Script

- Command: `python3 scripts/ci-queue-skip.py <commit>`, run with the repository as working directory; Python 3 standard library and `git` only.
- stdout: exactly one line. `true <text>` where the text contains the PR run's id, or `false <reason>`. The first word is the verdict. Exit code 0 in every case, also with a missing or extra argument.
- Environment: `GITHUB_API_URL` (base URL, for example `https://api.github.com`; plain `http://` works, so a test can use a local server), `GITHUB_REPOSITORY` (`owner/name`), `GITHUB_TOKEN` (sent as `Authorization: Bearer`), `GITHUB_RUN_ID` (the current run), `GITHUB_RUN_ATTEMPT` (its attempt, must be `1`). A missing or empty one is `false`.
- Request timeout: 10 seconds each, no retry.
- Response fields read; a required field that is missing, null or of the wrong type is a failed lookup (`false`):
  - Pull request runs (step 5): `total_count`, `workflow_runs[]` with `id`, `event` (`pull_request`), `head_sha` (P2), `status`, `run_started_at`. `conclusion` may be null, which is not a success. A null `run_started_at` leaves the latest run unknown, so it is `false`.
  - Jobs (step 6): `total_count`, `jobs[]` with `name`, `steps[]` (`name`; `conclusion` may be null). Other jobs' content is ignored.
  - Queue runs (step 7): `total_count`, `workflow_runs[]` with `id`, `event` (`merge_group`), `status`, `run_attempt`, `head_commit.tree_id`. `conclusion` may be null: normal for the current run and for unrelated runs in progress, which do not block a skip.

### Workflow

- Step id `queue-skip`, output `already_checked`, value `true` or unset.

### DB schema

None.

## Milestones

1. Script with its test
2. Workflow
3. Documents
