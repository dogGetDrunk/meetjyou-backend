# Spec

## Background facts (checked 2027-01-01)

- F1: `org.gradle.caching=true`, so Gradle writes task results to `~/.gradle/caches/build-cache-1`. `actions/setup-java` caches `~/.gradle/caches` under a key of the build files, and skips the save on an exact key hit, so a PR run normally saves nothing.
- F2: A cache saved by a `pull_request` run is visible only to runs of the same PR. Trial PR #443: first run 19m29s, second run (record only) 50s with `:test FROM-CACHE` and `:dockerTest FROM-CACHE`. The trial had no whole-repository input declaration.
- F3: While Kotlin compiles, `.kotlin/sessions/kotlin-compiler-<random>.salive` exists in the repository root. Git does not ignore it today. Reproduced in a throwaway clone: with a whole-repository input it enters the `test` input, so the saved result of any run that compiled could never be reused.
- F4: A truncated or empty entry in the local build cache FAILS the Gradle build (`Failed to load cache entry ... Unexpected end of ZLIB input stream`, Gradle 8.11.1, reproduced). Gradle does not fall back to running the task.
- F5: `actions/cache/restore@v4` turns a failed download or extraction into a warning: the step ends as a success and the output `cache-matched-key` stays unset. A partly extracted folder can remain. `continue-on-error` alone therefore does not satisfy AC6.
- F6: In the first trial run only 7 small tasks of 31 came from main's cache (load-test data, Gatling sources). Dropping those costs well under a minute of 19.
- F7: A merge queue run's `head_branch` is `gh-readonly-queue/main/pr-<number>-<40 hex>`, also after the branch is deleted (six latest runs read). In the run itself the same name is in `GITHUB_REF` after `refs/heads/`.
- F8: `__pycache__/` is already ignored under `scripts/` and `tools/agent-pipeline/`. The repository tracks no symbolic link.

## 요구사항

### REQ-001 Test tasks take the whole repository except the record folders as input

- 요구사항: In `build.gradle.kts`, `tasks.withType<Test>` declares one input property `repositoryContent`: a SHA-256 over path, executable bit and bytes of every existing file that `git ls-files -z --cached --others --exclude-standard` lists in the root directory, without paths under `.mortar/bricks/` and `.pipeline/tasks/`. It replaces the two narrower declarations `deployFiles` and `queueCheckFiles`, which it covers. Framing: paths are deduplicated and sorted, and each file adds its path, a NUL, the executable bit, its length, a NUL and its bytes, so neither staging a file nor moving bytes between files can go unnoticed or matter by itself. It is evaluated only when a test task is about to run, so a build without tests needs no git; a git failure fails the build. `.gitignore` gains `.kotlin/` (F3).
- Why a digest and not `inputs.files(...)`: with `PathSensitivity.RELATIVE` a single file counts by its name only, so a move between folders is not seen; a `fileTree` silently drops Ant default excludes such as `.gitignore`; `ABSOLUTE` stops reuse between checkouts.
- 수용 기준: AC2, AC3, AC4.
- 수용 테스트 ID: AC2, AC3, AC4
- 테스트: new acceptance tests. No existing test observes Gradle's up-to-date or cache decision. Method that was tried and works: copy the repository's tracked files into a temporary git repository, run its `./gradlew test dockerTest --offline --console=plain` with `--init-script` that replaces the actions of `Test` tasks with a single no-op (`actions = []` followed by `doLast { }`; without the no-op Gradle skips the task as `UP-TO-DATE` and never looks at its inputs), delete the copy's `build` folder between runs to see `FROM-CACHE`, and read the task outcomes (`FROM-CACHE`, `UP-TO-DATE`, or executed). A real compile of the copy takes about 1m45s and comes from the build cache afterwards; keep the number of Gradle runs small. No Docker is needed because the actions are empty. For AC2 and AC3 only, to judge inputs without compiling, the init script may point `testClassesDirs` and `classpath` at a small folder with a class file. AC4 must compile for real and assert that both `compileKotlin` and the test tasks run again after a change of `src/main` together with a record.

### REQ-002 PR runs restore and save Gradle results

- 요구사항: In `ci.yml`, job `build-and-test`, in this order around the existing Gradle step:
  0. `Clear main's Gradle results`: `rm -rf ~/.gradle/caches/build-cache-1`, after the JDK step, which restores main's cache into that folder. Same condition as step 1. Without it every later push would save main's results again with its own.
  1. `Restore Gradle results of this PR` (`id: gradle-results`), after the JDK step: `actions/cache/restore@v4`, path `~/.gradle/caches/build-cache-1`, key `gradle-results-${{ github.run_id }}-${{ github.run_attempt }}`, restore-keys `gradle-results-`, `continue-on-error: true`, `timeout-minutes: 3`. Runs only on `pull_request` when the docs-only skip does not apply.
  2. `Drop unconfirmed Gradle results`: `rm -rf ~/.gradle/caches/build-cache-1`. Runs under the same condition when `steps.gradle-results.outcome != 'success'` or `steps.gradle-results.outputs.cache-matched-key == ''` (F4, F5). Together with step 0, main's results are not used on PR runs (F6).
  3. The existing Gradle step, name and command unchanged, gains `id: gradle`.
  4. `Save Gradle results of this PR`: `actions/cache/save@v4`, same path and key, `continue-on-error: true`, `timeout-minutes: 3`. Runs only on `pull_request` when `steps.gradle.outcome == 'success'`.
- main pushes and merge queue runs execute none of steps 0, 1, 2 and 4.
- A failed, cancelled or unfinished run saves nothing, because step 4 is the only save and needs the Gradle step's success.
- Storage: each save is about 58 MB and can grow with the pushes of one PR; GitHub evicts the least recently used cache first and a missing one only means the full check. No pruning is added before a problem is observed.
- 수용 기준: AC5, AC6, AC9 by test; AC1, AC10 by observation.
- 수용 테스트 ID: AC5, AC6, AC9
- 테스트: new cases that evaluate the `if` conditions of `ci.yml` as `QueueSkipWorkflowAcceptanceTest` does (its expression evaluator can be reused), that `continue-on-error: true` is on steps 1 and 4, that their `path` and `key` are equal and step 1 has the `gradle-results-` restore key, that the Gradle step's condition still holds when step 1's outcome is `failure`, plus running the shell of steps 0 and 2 with a temporary `HOME`. The existing test has no case for these steps.

### REQ-003 Records-only PRs skip the Gradle steps

- 요구사항: `scripts/ci-docs-only.sh` also allows `.mortar/bricks/*` (at any depth). Nothing else under `.mortar/` is allowed.
- 수용 기준: AC7, AC8.
- 수용 테스트 ID: AC7, AC8
- 테스트: change `scripts/ci-docs-only.test.sh`: add a brick record to the allowed case, and cases for bricks only, `.mortar/project.yaml`, record plus code, and code moved into `.mortar/bricks/`.

### REQ-004 The queue never skips a PR that went wrong in the queue

- 요구사항: `scripts/ci-queue-skip.py` refuses the skip when another queue run of the same content OR of the same PR is anything but a first-attempt success. The PR of a run is the number in its branch name, matched in full by `gh-readonly-queue/<base>/pr-<number>-<40 hex>`. `<base>` may contain slashes, `<number>` has no leading zero and is not 0, and the hex digits are lowercase. The current PR comes from `GITHUB_REF` (`refs/heads/` + that name), other runs from `head_branch`. A missing or unreadable name, of the current run or of any listed run, is a doubt: `false`. All other conditions stay. The run listing stays as it is: no filter by commit; every page of each unsuccessful status (`failure`, `timed_out`, `cancelled`, `startup_failure`), with more than 1000 results being a doubt; and the newest 100 runs, which show runs in progress and re-runs that ended as a success.
- 수용 기준: AC12; AC10 by observation.
- 수용 테스트 ID: AC12
- 테스트: change `scripts/ci-queue-skip.test.py`: fixtures gain `head_branch` and `GITHUB_REF`; add same PR with other content for failure, timed_out, cancelled, in progress and re-run, a clean first-attempt success of the same PR with other content (still skipped), another PR's failure that does not matter (numbers where one is a prefix of the other, 44 and 444), and unreadable names.
- Existing acceptance tests: `QueueSkipApiAcceptanceTest`, `QueueSkipGitAcceptanceTest` and `QueueSkipWorkflowAcceptanceTest` send neither `head_branch` nor `GITHUB_REF`, so their "true" cases contradict this requirement until the tester adds both to the fixtures (`buildQueueRun` maps and the process environment). Treating a missing name as harmless instead would let the unsafe case through silently.

### REQ-005 Descriptions match

- 요구사항: The comments in `ci.yml` and the CI bullet of `CLAUDE.md` say when results are reused, why only the two record folders are exempt (every other file may be read by a test), and that anything unconfirmed runs the checks. The comment on the queue step names the same-PR condition; the docstrings of both scripts stay true.
- 수용 기준: AC11 (human check).

## 확정 인터페이스

### Names

- `build.gradle.kts`: input property `repositoryContent` on every `Test` task
- `ci.yml`: step names and ids of REQ-002 as written there; `gradle-results-` key prefix; existing step names unchanged
- `scripts/ci-queue-skip.py`: same command line and one-line answer; additionally reads `GITHUB_REF`
- `scripts/ci-docs-only.sh`: same command line and answer

### API 시그니처·DTO

없음

### DB 스키마

없음

## 마일스톤

1. Acceptance tests and the three old fixtures (tester)
2. REQ-001 to REQ-004 with the script tests
3. REQ-005
4. AC1 is checked on this brick's own PR by pushing only a record after a pass; AC10 after the merge, on the first PR that qualifies
