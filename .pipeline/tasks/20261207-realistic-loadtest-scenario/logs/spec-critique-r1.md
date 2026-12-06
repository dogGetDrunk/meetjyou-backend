### C-r1-01 Session length is unspecified, so warmup 60 s may not reach steady load, and the account pool cannot be sized

**Defect.** REQ-002 injects `constantUsersPerSec(rate)` for `warmup + hold`. One virtual user is one app session: app open, then a sequence of flows with think times, chat connections kept open, and so on. Concurrency under constant arrivals equals rate × session duration. It only levels off once one full session duration has passed. The spec never states the expected or maximum session duration, and it does not tie `WARMUP_SEC` (60) to it. It also does not say what happens to sessions still running after the hold ends: no `maxDuration`, no cut-off.

Two more places depend on the same missing number:
- REQ-002 says "Pool size must be ≥ expected concurrent sessions", but nothing lets anyone compute that figure.
- The account file is the only interface with `20261207-loadtest-accounts`, so that task cannot know how many accounts to issue.

**Impact.**
- If sessions last longer than 60 s, the hold window measures load that is still rising, not a steady load. "measured flows/s" and the stage limit then depend on session length, not only on the arrival rate.
- An undersized pool produces `accountStarved > 0`, which makes the stage INVALID.
- Stage wall time has no upper bound, so the runbook cannot give a duration.

**Suggested fix.**
- Fix a session duration bound in the model doc. Either a capped number of flows, or a hard session cap via Gatling `maxDuration`, or sessions stopping at hold end.
- Require `WARMUP_SEC ≥` that bound, or derive it from the bound.
- Give the pool-size formula (rate × max session duration × margin) in the protocol doc, so the accounts task can size the file.

### C-r1-02 The local verification plan will most likely end INVALID at its first stage, and the acceptance criteria don't say which verdict is expected

**Defect.** REQ-005 marks a stage INVALID when "the PAR budget ran out, or fewer than 3 APIs were judged". The runner "stops after the first non-PASS stage". REQ-007 runs at 0.2 and then 0.5 sessions/s with `PAR_BUDGET` ≤ 300 and allows a shortened hold.

The PAR budget runs out at 0.2 sessions/s:
- That rate over warmup + hold (60 + 180 s) is about 48 sessions.
- Per F2 and F3, each app open sends a thumbnail batch of up to 10 post uuids. The server makes one OCI PAR call per uuid. The profile thumbnail batch adds up to 10 more.
- Detail views add original-image PARs on top.
- That is several hundred to about 900 OCI calls, which exceeds 300 unless the app's PAR caches carry over across sessions.

The spec names those caches ("disk/image caches", "uncached post uuids") but never decides whether the simulation keeps them per session, per account, or not at all.

Few judged APIs: with a shortened hold, many request names fall below `MIN_SAMPLES` (50).

**Impact.** The 0.2 stage is likely INVALID, so the 0.5 stage never runs. REQ-007's acceptance ("each request name has samples, result JSON and summary rows exist") might still pass on one stage. But SC7 ("모든 흐름이 실패 없이 끝나고 결과 표가 나옴") would rest on a run that stopped early, with PAR calls skipped partway through. That partial run is not the end-to-end check the plan describes.

**Suggested fix.**
- Decide and document how the app's PAR caches map to virtual sessions.
- Give an estimate of PAR calls per session.
- Set local rates, hold, `ACCOUNT_COUNT` and `PAR_BUDGET` so that the estimate fits.
- State the expected local verdict per stage (for example "PASS or INVALID only for too few judged APIs"). Alternatively, let the local run continue past INVALID.

### C-r1-03 Production PAR policy is undecided, and with the stated budget every production stage is INVALID (design choice for the main designer)

**Defect.**
- F3: each post uuid in a thumbnail batch costs one OCI call.
- REQ-006: the remaining monthly room is about 49,000 calls.
- REQ-002: `PAR_BUDGET` defaults to 300 per run.
- REQ-005: running out of budget makes the stage INVALID.

At production-limit rates (earlier runs reached about 320 rps), 300 calls last seconds. Even the whole monthly room covers only a few thousand sessions. The epic needs a baseline plus 3 improvement rounds, ≥ 3 repetitions each, several stages each. REQ-006 says the protocol fixes "PAR budget per run and the monthly tally" but gives no production value.

The intent's runbook scope also expects collecting "이미지 PAR 요청의 OCI 호출 수와 오류", which assumes PAR is on in production.

**Impact.** As written, the production procedure can produce no PASS stage with PAR enabled. Turning PAR off changes the API mix and drops server-side endpoints the intent keeps in scope ("PAR 발급 요청은 서버 호출이라 포함"). Whichever way this goes, it changes what the round tasks measure.

**Suggested fix.** Name this as an open decision. It likely needs a human, since the PAR budget was a human decision. Options:
- PAR off in production, with PAR endpoints listed as unmeasured.
- A per-stage PAR sampling ratio, with the mix effect documented.
- Budget exhaustion means "skip, not INVALID", with the skipped count reported.

Write the chosen production values and the monthly arithmetic into the protocol doc.

### C-r1-04 SC2's account-file run is not in the local verification plan

**Defect.** SC2 requires "로컬에서 만든 계정 파일로도 실행이 확인됨". REQ-007 runs `RealisticFixtureSimulation` "in dev mode, then `run-stages.sh`". It never runs with `TOKEN_MODE=file` against a prepared account file. REQ-002's acceptance ("changing only `ACCOUNT_FILE`/`TOKEN_MODE` switches...") is mapped to AT-002, which is that same dev-mode local run.

**Impact.** The production path (`TOKEN_MODE=file`, file tokens with no refresh, the expiry guard) is never exercised end to end before the round tasks depend on it. It is also the only interface shared with the accounts task.

**Suggested fix.** Add a REQ-007 step: one stage with `TOKEN_MODE=file` using an account file written beforehand (for example the dev-mode output, without the refresh), plus fixture preparation in file mode. Record it in `result.md`.

### C-r1-05 STOMP CONNECT/SUBSCRIBE failures and flows that never ran are invisible to the verdict

**Defect.** REQ-005 records "every HTTP request and every STOMP send/echo pair". It does not record the STOMP CONNECT, the SUBSCRIBE, or the ERROR frame a rejected CONNECT gets. The verdict is computed only over request names that have samples. A name with zero samples is never judged and is not flagged, unless fewer than 3 APIs are judged overall.

**Impact.** Under load, if CONNECT fails (rejected, timed out, or the socket closes), no SEND happens and no echo is recorded. The chat path then simply disappears from judgment, and the stage can PASS. The same applies to any flow whose earlier step fails and ends the flow, such as apply or approve.

**Suggested fix.**
- Record CONNECT (until CONNECTED, or until the ERROR frame or close) and SUBSCRIBE as request names with outcomes.
- Have `StageJudge` take the expected request-name set and report names with zero samples. Treat that as INVALID, or at least show it.
- Add a `StageJudgeTest` case for a missing request name and a `RecorderTest` case for a failed CONNECT.

### C-r1-06 How connection errors and timeouts get into `Recorder` is unspecified and never verified

**Defect.** REQ-005 says "Connection errors and timeouts are failures without latency". AT-007 tests only how `Recorder` classifies outcomes. In Gatling, a request that fails at the connection level or times out does not run its checks. So a recorder fed from checks or response hooks would never see those requests. The spec does not say where they get captured. The local run (REQ-007) will not produce any such failures.

**Impact.** Under overload, timeouts and refused connections are the main failure mode. If they are missing, failure rates are understated and stages PASS that should FAIL. This goes to the core of SC4.

**Suggested fix.**
- Specify the capture point, for example a step after each request that checks `session.isFailed()`, or a wrapper that records when no response arrived.
- Add one verification: a run against a closed port, or with a tiny request timeout, that shows the failures counted in the result JSON.

### C-r1-07 The local run doesn't require the dev JWT bypass to be off

**Defect.** The project auth rules say: "`dev` profile + `dev.bypass.enabled=true`: `DevBypassAuthFilter` injects a fixed user". REQ-007 runs the local server with `dev,db,secrets` and does not state the bypass setting. The design needs each request to act as its own account:
- the ring of applies and approvals
- "own data" targeting
- chat room membership
- the session's own uuid

**Impact.** If the bypass is on locally, every HTTP request could run as one fixed user. Then the ring approvals, membership checks and "own data" guard would not test what they claim. Local results would not represent the multi-account behavior. Whether the bypass overrides a supplied Bearer token is not stated in the input documents (unverified).

**Suggested fix.** Require `dev.bypass.enabled=false` for REQ-004 and REQ-007, or state why the bypass doesn't affect requests that carry a token. Add a check that the fixture run produced distinct hosts and members per account (this is already REQ-004's acceptance, so make it verify against the server, not only the manifest).

### C-r1-08 `run-stages.sh` interface and stop logic are incomplete and untested

**Defect.**
- The script signature is `<account-file> <fixture-file> <rate>...`, but it "passes ... a stage label `<repetition>-<rate>`". No repetition input is defined.
- "stops after the first non-PASS stage" does not say how the script learns the verdict (Gatling exit code, or parsing `<STAGE_LABEL>.json` with which tool). The spec defines no Gatling assertions, so the exit code alone cannot carry it.
- Behavior is undefined when a run aborts with no JSON, for example when `before()` trips the token-expiry guard.
- No test or verification covers the stop behavior. SC4 requires "처음 실패한 단계에서 멈추고".

**Impact.**
- Stage labels collide across repetitions in `summary.md` and `RESULT_DIR`.
- An aborted stage could be skipped over or misread.
- In production, account-file tokens cannot be refreshed. If their lifetime is shorter than a full ladder, a mid-ladder abort is likely, and the runbook has no re-issue step. The token lifetime is not in the input documents (unverified).

**Suggested fix.**
- Add a repetition argument or environment variable.
- Define how the verdict is read, and treat a missing JSON as a stop with a clear message.
- Add a runbook step to re-issue the account file per repetition, or whenever the guard trips.
- Verify the stop path once, for example via an INVALID stage in the local run.

### C-r1-09 The printed result table doesn't specify per-API p95, failure rate and actual mix

**Defect.** SC4 and the intent require the output table to include "단계별 실측 화면 흐름 수와 rps, 실제 구성비, API별 p95와 실패율". REQ-005 writes those into the per-stage JSON. What gets printed is only `summary.md`, described as "one markdown row" per stage, with no columns defined. One row per stage cannot carry per-API p95 and failure rates for some 25 request names, or per-flow mix, in readable form.

**Impact.** The printed result can satisfy the plan's wording and still miss SC4's required contents.

**Suggested fix.** Define what `summary.md` contains. For example, a stage row plus a per-stage API table (samples, p95, failure rate, excluded flag) and a mix table. Or define a print step that renders those from the JSON files.

### C-r1-10 REQ-003's acceptance criterion has no verification method, and the documented exception has no defined place

**Defect.** The acceptance criterion is "no request in the simulation builds a path with a uuid that did not pass `FakeDataGuard`, except the session's own user uuid". Its only test is AT-004, which checks the guard's filtering in isolation. Nothing checks that every flow actually routes its targets through the guard. That includes the approve path's applicant uuid, the alert fan-out post uuids, and the profile-view uuid. SC3 also asks to show this "코드와 문서로", but REQ-003 doesn't say which document lists the list-endpoint exception and the guarded targets. REQ-001 and REQ-006's acceptance criteria don't include it either.

**Impact.** One flow that opens a raw list item, for example a real post from `GET /posts`, would increase a real post's view count or apply to a real party. No test or review step would catch it. That is exactly what SC3 forbids.

**Suggested fix.**
- Name the verification, for example "review-checked: every path-building call site listed against `FakeDataGuard`", or make the path-building helpers accept only a guard-issued target type.
- Add to REQ-001's or REQ-006's acceptance that the document lists the exception endpoints and the guarded targets.

### C-r1-11 "Measured commit" is the runner's checkout, not the server under test

**Defect.** REQ-005 records "git commit from `GIT_COMMIT` property", and `run-stages.sh` "passes `GIT_COMMIT`", presumably from the local checkout. REQ-006's runbook has "recording the measured commit". In production, the code under test is the deployed server image. The load generator's checkout can differ from it, for example a branch carrying the tool versus a main deploy.

**Impact.** Baseline and improvement rounds are compared by commit. A wrong commit makes those comparisons untraceable.

**Suggested fix.** Define the recorded commit as the deployed server commit. Say how the runbook obtains it (deploy tag or image label). Record the tool commit as a separate field.
