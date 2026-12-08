### C-r1-01 AC-3 "asserted through the constants" contradicts the plan that AT-001 compiles and fails on base

- **Grounds:** REQ-001 AC-3 says the sizes and prefixes are "asserted through the constants", and REQ-001 says those constants live in the `WebSocketConfig` companion. REQ-001 AC-4 and the Test line say the new test runs "against base in a temporary checkout" and that "Executor beans [are] looked up by name so the file compiles on the base commit".
- **Impact:** On base, `WebSocketConfig` has no such companion constants. If the test references them, it does not compile on base. AC-4 and intent success criterion 2 ("이 테스트는 지금 코드(고치기 전)에서 실패함") then can't be shown as an assertion failure. Milestone 1 can only record a compile error.
- **Suggested fix:** Pick one and write it into AC-3/AC-4:
  - assert literal expected values (8 / 4, `chat-inbound-` / `chat-outbound-`) in the test, with the production constants checked to equal them; or
  - state that the base run uses a variant without the constant references, and say how that variant relates to the committed test.

### C-r1-02 On base, AT-001 fails for "bean missing", not for "channel executor is the scheduler"

- **Grounds:** AC-4 says on base "the test fails (channel executor is the scheduler)". AC-1 compares each channel's executor `===` to the `chatInboundChannelExecutor` / `chatOutboundChannelExecutor` beans, looked up by name. On base those beans don't exist, so the by-name lookup throws `NoSuchBeanDefinitionException` before any executor comparison runs. Milestone 1 says only "(record)", with no location or content.
- **Impact:** The red run on base wouldn't show the defect the intent names (chat runs on `scheduledTaskScheduler`). A test that fails only because a bean name is missing would also "fail on base" even if its executor assertions were wrong. That makes the red check in intent success criterion 2 vacuous.
- **Suggested fix:**
  - Make the AC-2 check (channel executor `!==` `scheduledTaskScheduler`, compared to the scheduler bean, which exists on base) a separate `then` that runs without the new beans.
  - Require the base-run record to show that assertion failing, with the failure message saved, and say where it is saved (e.g. a file under the task folder or `result.md`).

### C-r1-03 REQ-005 has no acceptance criteria, and the intent's local hypothesis records have no requirement

- **Grounds:** REQ-005 has a Requirement and a Test line ("document review (verifier)") but no AC list. Intent success criterion 1 and the scope list name concrete items:
  - per-repetition limit stage, flows/s and rps, FAIL stage and its shape, p95 margin at the limit stage
  - per-stage DB steal and resources, buffer-pool hit
  - jitter, first-failing API, cleanup result (0 fake rows, real rows unchanged)
  - PAR counts (simulation and server), server log counts, measurement commit, stop-rule verdict, production `EXPLAIN`
  
  The intent scope also includes "로컬 재현 기록: 가설 검증 실험 두 가지(CPU 수, 예약 작업 스레드 수), 스레드 덤프". REQ-003 covers only the after-fix run plus the `pool2-d30` before results.
- **Impact:** The verifier has no checklist. A `result.md` missing several G3 fields, or missing the CPU-count experiment the intent uses to reject the alternative hypothesis, can't be flagged against the spec.
- **Suggested fix:**
  - Give REQ-005 an AC list mirroring intent success criterion 1 and the scope bullet item by item, with raw data under `measurement/`.
  - Add an AC (in REQ-003 or REQ-005) that both hypothesis experiments and the thread dump are recorded in `measurement/local/` and summarized in `result.md`.

### C-r1-04 Side effects of two new `Executor` beans on other by-type executor consumers are not analyzed or tested

- **Grounds:**
  - REQ-001 relies on the bean count changing Boot's choice: "makes the `AsyncTaskExecutor` map size 3 with no `applicationTaskExecutor`".
  - Background facts say `scheduledTaskScheduler` is today the only `AsyncTaskExecutor` bean, so it is also the only `TaskExecutor`/`Executor` bean.
  - Other Spring consumers resolve a unique executor by type. For example, `@EnableAsync`'s default executor falls back to a `SimpleAsyncTaskExecutor` when the `TaskExecutor` bean is no longer unique. Any by-type injection of `Executor`/`TaskExecutor` also changes.
  - The project already records this kind of hazard: place rules say "registering any `Executor` bean switches off Boot's `applicationTaskExecutor`".
  - The spec lists no check of these consumers, and no AC or test covers them.
- **Impact:** If any `@Async` method or by-type executor injection exists, its executor silently changes. Today it lands on the scheduler; after the change it could get an unbounded thread-per-task executor, or a startup failure for an ambiguous injection. A silent switch is not caught by the gate. This is the same failure mode the intent names (criterion ②, a new executor bean silently rewiring something).
- **Suggested fix:** Add a background fact stating the result of checking for `@Async`/`@EnableAsync` and by-type `Executor`/`TaskExecutor`/`AsyncTaskExecutor` injection points. If any exist, add an AC pinning which executor they use after the change. If none exist, say so explicitly.

### C-r1-05 Where the "chat channels own their executors" invariant is documented is left open, and the conditional target would not load

- **Grounds:** Files to change lists "`.claude/rules/` chat rule file if one exists for chat config (check; add one line on the channel executors if so)". `.claude/rules/chat.md` exists, but its `paths:` is `**/chat/**` only. `WebSocketConfig.kt` is under `config/`, so a line there is not loaded when someone edits `WebSocketConfig` or adds an executor bean elsewhere. The intent's criterion ② says a later executor bean must not silently re-bind chat.
- **Impact:** As written, the implementer decides whether and where to document a non-obvious, cross-module invariant. The likely choice (`chat.md`) won't reach the person adding the next executor bean. AT-001 catches a break only after the fact.
- **Suggested fix (main designer's decision):** Choose the location explicitly, or state explicitly that no rule line is added and AT-001 is the only guard. Options include `chat.md` with `config/WebSocketConfig.kt` added to its `paths:`, or the project `CLAUDE.md` cross-cutting rules.

### C-r1-06 REQ-003 doesn't define how many local runs are made or which result is the verdict

- **Grounds:** REQ-003 says "stages 6 and 8 via `run-stages.sh`" and AC-1 "fixed build stage 8 verdict PASS" without a repetition count or aggregation rule. The epic protocol v2 uses 5 repetitions and median comparison for production. The intent's before-results quote ranges (p95 4.6–4.8 s, failure 25–33%), which suggests more than one run.
- **Impact:** If repeated runs disagree (one stage-8 FAIL among passes), the spec doesn't say whether AT-003 passes. A single lucky run would also satisfy AC-1, so the verifier can't judge intent success criterion 4 consistently.
- **Suggested fix (main designer's decision):** Fix the run count and verdict rule in REQ-003. Examples: every run must pass, or the median over N runs, with the same rule applied to the before results it is compared against.
