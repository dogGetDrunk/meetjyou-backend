### C-r1-01 `build-cache-1` is not cleared before restore, so cache hits merge `main`'s cache into PR saves

- **Grounds**: `spec.md` F1 states "`actions/setup-java` caches `~/.gradle/caches` under a key of the build files"; F6 accepts dropping `main`'s cache on a first push; REQ-002 step 1 restores `~/.gradle/caches/build-cache-1` with `actions/cache/restore@v4` after the JDK step, and step 2 runs `rm -rf ~/.gradle/caches/build-cache-1` only "when `steps.gradle-results.outcome != 'success'` or `steps.gradle-results.outputs.cache-matched-key == ''`". `intent.md` (전제 3) notes cache usage is already "18개, 10.39GB(9.7GiB). GitHub 기본 한도는 10GB로 알고 있음".
- **Impact**: On push 2+ (prefix hit on `gradle-results-`), `actions/cache/restore@v4` extracts the PR cache archive over `main`'s existing `build-cache-1` restored by `actions/setup-java`. Step 2 does not run on a hit, so (1) step 4 saves the combined `main` + PR cache directory on every subsequent push instead of only the PR's entries (undoing F6's isolation and increasing cache eviction pressure near the 10 GB limit), and (2) any stale or corrupted entry inherited from `main`'s `build-cache-1` (F4) is never cleared on a hit.
- **Suggested fix**: For the main designer to decide: either add `rm -rf ~/.gradle/caches/build-cache-1` immediately before step 1 under the same `pull_request` + not-docs-only condition (keeping step 2 to clean up failed/unconfirmed restores per F4/F5), or explicitly document and accept the merged `main` + PR save size and residual exposure from `main`'s cache entries.

### C-r1-02 REQ-001's `actions = []` test recipe short-circuits Gradle input evaluation and caching

- **Grounds**: `spec.md` REQ-001 (`테스트`) prescribes: "with `--init-script` that empties the actions of `Test` tasks (`actions = []`), and read the task outcomes (`FROM-CACHE`, `UP-TO-DATE`, or executed)."
- **Impact**: In Gradle, a task whose `actions` list is empty is short-circuited by `SkipTaskWithNoActionsExecuter` as `UP-TO-DATE` without hashing inputs or consulting the build cache (`FROM-CACHE`). If the tester implements `actions = []` literally without adding a no-op action, AC2, AC3, and AC4 tests will report `UP-TO-DATE` regardless of input changes and will neither detect changed inputs nor observe `FROM-CACHE`.
- **Suggested fix**: Update the recipe to replace `Test` task actions with a minimal no-op `doLast {}` action (producing a dummy output if testing `FROM-CACHE` reuse across clean build dirs), so Gradle actually evaluates `repositoryContent` and the build cache.

### C-r1-03 REQ-001's no-compile shortcut does not satisfy AC4

- **Grounds**: `intent.md` AC4 requires: "기록 파일과 함께 `src/main` 코드가 바뀜(통과 뒤 main의 코드가 바뀐 경우 포함)" -> "그 코드에 걸리는 컴파일과 테스트가 다시 돎". `spec.md` REQ-001 (`테스트`) says: "To judge only inputs without compiling, the init script may point `testClassesDirs` and `classpath` at a small folder with a class file."
- **Impact**: If the tester uses that shortcut for AC4, compilation is bypassed and the test never verifies that changing `src/main` alongside a record file triggers recompilation as well as test re-execution.
- **Suggested fix**: Explicitly limit the dummy `testClassesDirs`/`classpath` shortcut to input-only checks (AC2, AC3), and state that AC4 must run real compilation and assert both compilation and test tasks execute after modifying `src/main` and a record file.

### C-r1-04 REQ-001 leaves `repositoryContent` path ordering and digest framing unspecified

- **Grounds**: `spec.md` REQ-001 (`요구사항`) specifies: "a SHA-256 over path, executable bit and bytes of every existing file that `git ls-files -z --cached --others --exclude-standard` lists in the root directory, without paths under `.mortar/bricks/` and `.pipeline/tasks/`."
- **Impact**: `git ls-files --cached --others` outputs cached (index) entries and untracked (`--others`) entries separately rather than as a single globally sorted list, and directory traversal order for untracked files is filesystem-dependent. Staging an untracked file without changing its path, mode, or bytes alters list order and changes the digest. Likewise, without unambiguous framing (e.g. length prefixes or per-file hashes), concatenating path, executable bit, and raw bytes (which can contain `\0`) allows boundary collisions.
- **Suggested fix**: Specify deterministic sorting of the filtered paths before hashing (e.g. UTF-8 byte order) and an unambiguous entry encoding (e.g. length-prefixed path, executable bit, and length-prefixed bytes or per-file SHA-256 hex digest).

### C-r1-05 REQ-002's test plan does not verify AC6's error-isolation configuration

- **Grounds**: `intent.md` AC6 requires: "저장된 결과를 불러오거나 저장하는 단계가 오류로 끝남" -> "Gradle 단계는 그대로 돌고, 이 오류만으로 `build-and-test` 가 실패하지 않음". `spec.md` REQ-002 (`테스트`) covers only: "new cases that evaluate the `if` conditions of `ci.yml` as `QueueSkipWorkflowAcceptanceTest` does (its expression evaluator can be reused), plus running step 2's shell with a temporary `HOME`."
- **Impact**: Checking only `if` conditions and step 2's shell will not catch a missing or accidentally removed `continue-on-error: true` on step 1 (`Restore Gradle results of this PR`) or step 4 (`Save Gradle results of this PR`), nor a misconfigured `path`/`key`/`restore-keys` mismatch or a step 3 `if` condition that gates Gradle on step 1 succeeding.
- **Suggested fix**: Extend REQ-002's test scope to assert `continue-on-error: true` on both steps 1 and 4, verify matching `path`/`key` (and `restore-keys: gradle-results-` on step 1), and verify that step 3's `if` does not block execution when step 1 has `outcome == 'failure'` with `continue-on-error: true`.

### C-r1-06 REQ-004 leaves same-PR queue history query scope and truncation behavior unspecified

- **Grounds**: `intent.md` (`위험과 처리 방식`) requires "큐에서 실패한 적 있는 PR은 생략하지 않음(D2)" (and AC12). `spec.md` REQ-004 (`요구사항`) specifies matching PR numbers from `GITHUB_REF`/`head_branch`, states "A missing or unreadable name, of the current run or of any listed run, is a doubt: `false`. All other conditions stay.", and does not define the listing filter, pagination, or cutoff rule.
- **Impact**: If the workflow-run query filters by `head_sha`, it will not return earlier different-content failures of the same PR; if it reads only a single page or bounded recent window without treating truncation as doubt (`false`), an older failure of the same PR silently falls out of view and AC12 is violated.
- **Suggested fix**: Specify in REQ-004 that the run listing must not filter by `head_sha`, define how pagination/history depth is handled, and state whether hitting a page/count limit fails closed (`false`) — or surface any bounded window as an explicit accepted risk for human approval.

### C-r1-07 REQ-004 test list omits a same-PR prior first-attempt-success case

- **Grounds**: `spec.md` REQ-004 (`요구사항`) says: "refuses the skip when another queue run of the same content OR of the same PR is anything but a first-attempt success." REQ-004 (`테스트`) lists: "add same PR with other content for failure, timed_out, cancelled, in progress and re-run, another PR's failure that does not matter (numbers where one is a prefix of the other, 44 and 444), and unreadable names."
- **Impact**: None of the listed new cases exercises a prior queue run of the **same PR** with different content that succeeded on attempt 1. An implementation that mistakenly refuses to skip whenever *any* prior run of the same PR exists would pass the specified tests while blocking valid queue skips (e.g. a PR re-queued after a clean run was evicted due to another PR failing ahead of it).
- **Suggested fix**: Add a test case where the same PR has a prior queue run with different content whose result is a first-attempt `success`, asserting `true` when all other conditions pass.
