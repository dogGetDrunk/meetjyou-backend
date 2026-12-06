### C-r1-01 Violations outside `docs/spec/feature-gap.md` are never counted, so "passes repo-wide after the fix" has no plan behind it

- **Defect:** The scan covers every tracked and untracked text file except three excluded paths (spec REQ-001 "검사 대상 목록", "제외 경路"). The only fix the spec plans is `docs/spec/feature-gap.md` (REQ-002). Yet AT-001 requires "수정 후 전체 레포에서 통과", and the intent's success criterion expects the scan to fail on exactly 17 lines before the fix. Neither document states how many lines the four rules flag in the rest of the repo.
- **Grounds:** Dated plan documents sit outside the excluded paths. For example, the auth rules cite `docs/superpowers/plans/2026-11-01-kakao-jwks.md`. A plan like that is the same kind of point-in-time record as a task folder, and plans like it often carry `File.kt:NN` references. Other files under `docs/agent-process/` are also in scope; only `gap-log.md` is excluded.
- **Impact:** If any such hit exists, the gate fails after milestone 2, and the pre-fix run will not show "17". Each way out goes beyond the intent:
  - fixing those files is not in "포함 범위"
  - adding exclusions changes the approved exclusion list
- **Suggested fix:** Run the four regexes over the full `git ls-files` list and record the measured count per file in the spec. Total outside feature-gap.md is 0: say so explicitly. It is not 0: take the choice (edit those files or extend the exclusions) to the human gate before implementing.

### C-r1-02 A bare port in a code span (`` `:8080` ``) is unresolved: one intent rule catches it, another exempts it

- **Defect:** `BARE_LINE_IN_CODE_SPAN` is `` `:\d+ ``, so it flags any code span that starts with a colon and digits. That includes a port written alone, like `` `:8080` `` or `` `:8081/actuator` ``. The intent lists ports as shapes not to catch ("포트와 도메인 포트"), but its examples are only `host:port` forms. The spec doesn't say which rule wins for a bare port, and AT-003 has no such case.
- **Impact:**
  - Flagging it is a false positive on a shape the intent calls a port. That fails the build, and there is no per-line opt-out (by design).
  - Exempting it needs a regex change that could also miss real bare line references like `` `:76` ``.
- **Suggested fix:** The main designer decides the boundary, using the 2026-12-06 measurement if it covered this shape. Then add the case to AT-002 or AT-003 to match.

### C-r1-03 Hard failure when git is missing is unchecked against where `./gradlew build` actually runs

- **Defect:** REQ-001 makes any git failure or non-zero exit fail the test, with no silent pass on an empty list. That is correct for CI. But the spec never establishes that every place running the test task has a git checkout. Examples: a Docker image build with `.git` in `.dockerignore`, a source archive, a CI job with a non-default checkout.
- **Impact:** If any such path runs `build` or `test`, this task breaks it. The gate (`./gradlew test build` in the worktree) won't reveal that, because the worktree has git.
- **Suggested fix:** State which environments run the test task, checked against the build scripts or Dockerfile and the CI workflow. If any lacks `.git`, decide the behavior there explicitly. That is a design choice for the main designer, not a silent skip.

### C-r1-04 After the rebase, only reference existence is re-checked; the descriptions and the KDoc are not

- **Defect:** The intent's success criterion requires that changes merged into `origin/main` before the PR leave no wrong reference **or description** ("틀려진 참조나 서술이 없음"). Spec milestone 4 and AT-005 only re-check that the referenced file and symbol still exist. Nothing checks whether newly merged changes falsify:
  - the rewritten descriptions (withdrawal, chat list, party completion, chat send block, recommended destinations)
  - the new `WithdrawnUserPurgeService` KDoc
- **Grounds:** The intent names parallel tasks that may change the same file: #344 (separating applications from membership) and #181 (per-session token revocation). Either could change what `purge` deletes, which would make the new KDoc's delete/keep list wrong.
- **Impact:** A described behavior can go stale between authoring and PR with every symbol still present, and AT-005 passes anyway. The header's "기준 코드 커밋" also stays on the pre-rebase hash, and the spec doesn't say whether it is updated after the rebase.
- **Suggested fix:** Add a milestone-4 step:
  - list the commits in `<authoring base>..origin/main` that touch files cited by the doc or `user/WithdrawnUserPurgeService.kt`
  - review the affected descriptions and the KDoc against them, and record the result in `result.md`
  - state whether the header hash moves to the post-rebase commit

### C-r1-05 AT-005 resolves every reference under `src/main/java/com/dogGetDrunk/meetjyou/` only

- **Defect:** AT-005 says every backticked path in the doc must exist under `src/main/java/com/dogGetDrunk/meetjyou/`. The intent's criterion is broader: every replaced reference must point at a file and symbol that exist at PR-time `origin/main`. The spec doesn't say how references outside that root are resolved, such as migrations under `src/main/resources/db/migration/`, test classes, or `docs/` files.
- **Impact:** Any such reference is either reported missing (false failure) or skipped (unverified). The second leaves part of the intent's success criterion unchecked.
- **Suggested fix:** Define the resolution rule for paths outside that root, or state that the rewritten references only use paths under it.
