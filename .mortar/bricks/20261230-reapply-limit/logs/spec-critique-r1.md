### C-r1-01 Verification milestones and gate never run `dockerTest` for AC16 and AC21

- **Grounds:**
  - `spec.md` (`REQ-003`, `테스트`): `"New acceptance tests on H2 for the reads, on MySQL (dockerTest) for AC16 and AC21: no existing test races a cancel on MySQL."`
  - `spec.md` (`## 마일스톤`): `"1. Acceptance tests written and locked (red)"`, `"2. REQ-001 to REQ-004 with their unit and integration tests"`, `"3. REQ-005, gate, verification"`. Neither Milestone 1 nor Milestone 3 mentions `./gradlew dockerTest`.
  - Project context defines `gate` as `[["./gradlew", "test", "build"]]`.
  - `CLAUDE.md` (`## Commands`): `./gradlew dockerTest` is a separate task (`src/dockerTest (Testcontainers MySQL); needs a running Docker daemon`); `./gradlew test` and `./gradlew build` do not execute `src/dockerTest`.
- **Impact:** The gate passes even if the new MySQL concurrency tests for `AC16` and `AC21` are never executed in either the red step (Milestone 1) or the green verification step (Milestone 3), leaving both MySQL-only acceptance criteria unverified.
- **Suggested fix:** Add `./gradlew dockerTest` (targeting the new concurrency tests or the full task, noting the Docker daemon requirement and the `SharedMySql` / `performance_schema.data_lock_waits` rules in `CLAUDE.md`) explicitly to Milestone 1 (confirming `AC16`/`AC21` fail before implementation) and Milestone 3 (confirming they pass alongside the gate). State how to handle an environment without Docker (treat as blocked rather than skipped or assumed passing).

### C-r1-02 REQ-004 and REQ-005 under-specify new error messages and API description updates required by AC19

- **Grounds:**
  - `intent.md` (`AC19`): ``"`docs/spec/feature-gap.md` 1-1과 부록 A, 신청과 거절 API 설명, 오류 응답의 문구, `.claude/rules/party.md` 를 읽음 | 30분, 3일, 한 번 더를 말하고 7일과 24시간 재신청 규칙이 없음."``
  - `spec.md` (`REQ-004`): ``"`PARTY_JOIN_CANCELLED_COOLDOWN` and `PARTY_JOIN_REAPPLY_EXHAUSTED` are new, both 409. `PARTY_JOIN_REJECTED_COOLDOWN` keeps its name and status; its message says 3 days."`` — specifies message wording only for `PARTY_JOIN_REJECTED_COOLDOWN`, omitting what the two new codes' messages must say.
  - `spec.md` (`REQ-005`): `"descriptions of join, cancel and reject on both route families"` — does not specify that those descriptions must state the 30-minute, 3-day, and one-more-attempt rules, remove the old 24-hour/7-day re-application rule wording, or document the two new 409 error codes (including in `ApiErrorDocs`, which `.claude/rules/party.md` references as where client-facing error info is listed).
- **Impact:** An implementation following `REQ-004` and `REQ-005` literally can pass automated tests while leaving the new error messages vague (missing the 30-minute / exhausted meaning), omitting the new 409 codes from API descriptions/`ApiErrorDocs`, or retaining stale 24-hour wording in API descriptions, failing `AC19`.
- **Suggested fix:** In `REQ-004`, specify the required content of the messages for `PARTY_JOIN_CANCELLED_COOLDOWN` (30-minute cooldown after cancellation) and `PARTY_JOIN_REAPPLY_EXHAUSTED` (no further re-applications after two rejections). In `REQ-005`, explicitly state that join, cancel, and reject API descriptions on both route families (and `ApiErrorDocs` if join error responses are listed there) must describe the 30-minute, 3-day, and one-more-attempt rules along with all three 409 codes, and remove any old 24-hour or 7-day re-application rule wording.
