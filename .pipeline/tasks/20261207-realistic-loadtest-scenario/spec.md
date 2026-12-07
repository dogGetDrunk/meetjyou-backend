# Spec

> Agent document. Requirement IDs map to the intent's success criteria (SC1-SC8). Evidence for the app behavior: iOS `dogGetDrunk/Meetjyou_iOS` main `772aa14` (2026-11-02), Figma file `4IzKGO3RWXsXXpDL2F6lEo` page "★★★ UI 완성 ver.★★★" (screen inventory), Notion 기능 정의서 > Home(라운지), Notion task 258 (party-first, 12/2), server code at the task base. Human decisions in `decisions.md` (evidence interpretation for SC1, PAR budget).

## Findings that shape the design (checked 2026-12-07)

- F1 iOS main predates the server's party-first change: post creation now needs `POST /parties` then `POST /posts` with `partyUuid` (`CreatePostRequest`, Notion 258). Flows that write follow the current server API and are marked "server-aligned" in the model doc (human decision).
- F2 Screen call bundles from iOS main:
  - App open: `SplashScreen.prewarmConnectionIfNeeded` → `GET /posts?page=0&size=1`; `MainScreen.onAppear` → `ChatBadgeStore.refresh` → `GET /users/me/parties`; `LoungeView.onAppear` → `loadNearestParty` → `GET /users/me/parties`; `PostsViewModel(autoLoadOnInit)` → page 0 via `hedgedGetPosts` (second identical GET if no answer in 2.5 s), size 10, then `loadCardBacks` → `POST /posts/img/thumbnail/par/download` (uncached post uuids) and `POST /users/img/profile/thumbnail/par/download` (uncached authors with `hasProfileImage && !isWithdrawn`), in parallel.
  - Scroll: `loadMore` → `GET /posts?page=N&size=10` + the two PAR batches for new cards.
  - Post detail (`PostDetailView.onAppear`): `GET /posts/{uuid}` ∥ `GET /posts/{uuid}/img/original/par/download` (fallback single thumbnail PAR on 204/failure) ∥ author: `GET /users/{uuid}/basic-info` then profile thumbnail PAR (single uuid) when not cached and `hasProfileImage`.
  - Apply (`PostDetailView.apply` → `PartyViewModel.applyToParty`): `POST /parties/{uuid}/join-requests`.
  - Alert screen (`AlertScreen.onAppear` → `AlertVM.loadAll`): `GET /notification-center/notices` ∥ `received-applications` ∥ `sent-applications`, then `AlertVM.loadSentPosts` → one `GET /posts/{uuid}` per distinct sent-application post (fan-out), row images `AlertPostThumbnail`/`AlertProfileAvatar` → single-uuid PAR per uncached row. Tab read marks: `POST .../read`.
  - Recruitment manage approve: `POST /parties/{uuid}/join-requests/{applicant}/approve`.
  - Chat tab (`ChatView.onAppear`): `GET /users/me/parties`; tab switch also `ChatBadgeStore.refresh` → `GET /users/me/parties`. Room (`ChatRoomView.onAppear`): `GET /chat/rooms/{room}/messages` → STOMP CONNECT `/ws-chat` (native header `roomUuid`, heart-beat `0,0`), SUBSCRIBE `/user/queue/errors` and `/sub/chat/room/{room}` → `POST /chat/rooms/{room}/read`; SEND `/pub/chat/message` `{roomUuid,message,clientMessageId}`; leaving the room disconnects and the list reloads (`GET /users/me/parties`).
  - My page (`MyPageView.onAppear`): `GET /users/{me}/basic-info` (+ profile PAR only when no local selfie).
  - Not modeled (no server call or out of scope): search screen (iOS calls only the tourism photo API directly), travel tab (local favorites), filters/sort (Figma only, not in iOS main), registration/login/token refresh (accounts are pre-issued), OCI direct GET/PUT.
- F3 The server creates one OCI PAR per post uuid in the thumbnail batch without checking the object exists (`PostImgService.createPostThumbnailImgDownloadPars`), sequentially. Each PAR is one Object Storage API call; Always Free allows 50,000/month (OCI docs; whether PAR creation counts is unverified), ~1,000 used this month (human). Load tests must budget PAR calls.
- F4 Gatling 3.15 report has no machine-readable per-request stats (`simulation.log` binary, stats only in HTML tables). The simulation records its own samples.
- F5 PAR endpoints hit the real OCI bucket even under the dev profile (`FullApiScenarioSimulation` header comment).
- F6 `./gradlew build` does not compile `src/gatling` today (dry run shows no gatling task).
- F7 Post detail increments the view count once per user per 10 minutes (Notion Home 조회수 정책) → detail reads only fake posts.

## Requirements

### REQ-001 User behavior model document (SC1)

- Requirement: `docs/loadtest/user-behavior-model.md` holds, per screen flow used in the simulation, the call bundle in order with evidence (iOS file + function, or "server-aligned" + server controller/Notion page), and the app behaviors that change load (hedged GET, retry 0.5/1/1.5 s with 3 attempts, disk/image caches, PAR batching, per-row fan-out, 5-min feed cache). It defines user types and mix, session composition (flow sequence with probabilities), think-time distributions, and the read-data distribution (which list pages and which posts are read), each marked `확인` (from code/Figma/Notion) or `가정` (assumption) with the reason for the assumed value. It also states the session cap (120 s), the cache model (app caches live within one session only; fake posts and fake accounts have no images, so their thumbnails never enter the app image cache and every session requests them again), the OCI calls per PAR session estimate (list batch = one call per post uuid, detail original = 1, alert row = 1 each), and a table of guarded targets (every path uuid and which `FakeDataGuard` rule admits it) plus the list-endpoint exceptions.
- Acceptance criteria:
  - Every flow chain in `Flows` has a row in the model doc with matching request names (names identical to the Gatling request names).
  - Every number the simulation uses for mix, think time and page distribution is in the doc and comes from `LoadTestConfig`/model constants with the same value.
  - The guarded-target table covers every path template in the simulation that carries a uuid, and the exception list names every list endpoint the simulation calls.
- Test ID: AT-001 (review-checked: doc ↔ code cross-reference, done in self-review and verification; no automated doc test, since a string-match test would only pin wording).

### REQ-002 Session-arrival simulation with read, write and STOMP chat flows (SC2)

- Requirement: `RealisticUsageSimulation` runs one load stage: `constantUsersPerSec(rate)` session arrivals for `warmup + hold`, one virtual user = one app session. A session is capped at `SESSION_CAP_SEC` (120): before each flow and before each pause between flows it checks the elapsed time and, once the cap is reached, returns the account and ends the session (no STOMP connection is open between flows); a flow that already started runs to its end, so a session overruns the cap by at most one flow and a stage's wall time is at most warmup + hold + 120 s + one flow (Gatling `maxDuration` adds 60 s). The stage log prints how many sessions held their account past the cap and the longest hold. A session takes an account from the pool, runs "app open", then a user-type-specific sequence of flows with think times, and returns the account. Flows: lounge browse (list pages + PAR batches with hedge model), post detail, profile view, apply, alert screen (with fan-out), host (create party + post, approve a pending applicant), chat (enter room, STOMP connect/subscribe, send messages with echo await, read mark, leave), my page.
- Interfaces:
  - System properties (all optional except where noted): `BASE_URL` (default `http://localhost:8080`), `ACCOUNT_FILE` (required), `FIXTURE_FILE` (required), `FAKE_AUTHORS_FILE` (optional), `RATE` (sessions/s, required), `WARMUP_SEC` (120, must be ≥ `SESSION_CAP_SEC`, `before()` aborts otherwise), `HOLD_SEC` (180), `SESSION_CAP_SEC` (120), `PAR_SESSIONS` (sessions per stage that send PAR requests: the first N sessions that start in the hold window; warmup sessions skip PAR; `-1` = every session; default 30), `PAR_BUDGET` (OCI PAR calls per run, default 600; once reached, later PAR requests are skipped and counted, the stage stays valid), `STAGE_LABEL`, `RESULT_DIR` (default `build/loadtest-results`), `TOKEN_MODE` (`file` | `dev`), `SERVER_COMMIT`, `TOOL_COMMIT`.
  - Every HTTP request goes through one request builder that always sets `Authorization: Bearer <session token>` (the local dev bypass filter only acts on requests without that header, so a missing header would silently run as the dev admin).
  - Account file (shared interface with `20261207-loadtest-accounts`): UTF-8 CSV, header `userUuid,accessToken,expiresAt`, `expiresAt` ISO-8601 instant. Pool size must be ≥ `ceil(rate × SESSION_CAP_SEC × 1.2)` for the highest stage (formula in the protocol doc); a session that finds the pool empty is skipped and counted (`accountStarved`), and a stage with `accountStarved > 0` is marked INVALID. `before()` aborts if any token expires before `now + warmup + hold + SESSION_CAP_SEC + 300 s`.
  - `TOKEN_MODE=dev` (local only): `before()` refreshes every account's token through `POST /api/v1/dev/auth/token?uuid=`.
  - Fake-author file (shared interface with `20261207-loadtest-seed-cleanup`, optional): one user UUID per line; fake authors = account file UUIDs ∪ this file.
- Acceptance criteria: a local stage run issues every flow at least once (each request name has samples, except `POST /users/img/profile/thumbnail/par/download`, which only runs for authors with a profile image and fake accounts have none, and the approve call, which runs only when a host finds a pending fake applicant), chat sends get their own broadcast echo, and changing only `ACCOUNT_FILE`/`TOKEN_MODE` switches between locally registered accounts and an externally produced account file.
- Test ID: AT-002 (local run, REQ-007) + AT-003 `AccountFileTest` (parse/validation: header, missing column, bad instant, expiry guard boundary).

### REQ-003 Fake data only (SC3)

- Requirement: detail views, applies, approvals, chat and profile views target only (a) fixture data from `FIXTURE_FILE`, (b) data created by the simulation's own accounts, or (c) list items whose `author.uuid` is in the fake-author set. List endpoints (`GET /posts`, `/users/me/*`, notification center) cannot choose their rows and are the documented exception. The rule is enforced in one place (`FakeDataGuard`), which every flow uses to pick a target; a list item outside the set is never opened.
- Acceptance criteria: no request in the simulation builds a path with a uuid that did not pass `FakeDataGuard`, except the session's own user uuid.
- Enforcement: path builders accept only `FakeTarget` values, which only `FakeDataGuard` creates; no flow puts a raw uuid string into a path (the session's own uuid comes from its account as `FakeTarget.self`). Review check in self-review and verification: every path template with a uuid is listed against the guard rule in the model doc's table.
- Test ID: AT-004 `FakeDataGuardTest` (real author filtered out, fake author kept, own data kept, empty set → nothing picked, null author → filtered out).

### REQ-004 Fixture preparation (part of SC2/SC3/SC7)

- Requirement: `FixturePreparer` (plain Java main, Gradle `JavaExec` task `loadtestFixture`, settings as `-P` properties) runs once before stages, outside measured load. `TOKEN_MODE=dev`: registers `ACCOUNT_COUNT` accounts through `POST /api/v1/dev/auth/register` (email `loadtest-<runId>-<n>@local.test`, nickname ≤ 8 chars unique), completes each profile with `PUT /api/v1/users/me` (the required preferences a real sign-up has; without them every profile read is 404 `PREFERENCE_NOT_FOUND`) and writes the account file. Local dev accounts are not production `loadtest-` Kakao accounts; the namespace rule applies to production accounts only. Both modes: each account creates one party (`POST /parties`, future itinerary) and its post (`POST /posts` with `partyUuid`); accounts form a ring where account i applies to party i+1 and the host approves, so every account hosts one room and is a member of one other room. Writes `FIXTURE_FILE` (JSON: parties with `partyUuid`, `postUuid`, `roomUuid`, `hostUuid`, `memberUuids`).
- Acceptance criteria: after a local run, the server (each account's `GET /users/me/parties`) shows every account as host of one fixture party and member of another, and every room in the file accepts a STOMP CONNECT from its members.
- Test ID: AT-002 (local run) + AT-005 `FixtureManifestTest` (write/read round trip, ring assignment for n = 1, 2, 3 accounts: n = 1 has no member room and chat sessions skip it).

### REQ-005 Stage judgment and stage runner (SC4)

- Requirement:
  - Capture point (human decision: own records, not Gatling report stats): every HTTP request first saves the status code, the errorCode field (when JSON) and the response time into the session, then validates the status against that request's allowed set (2xx plus the statuses of its expected outcomes), so Gatling marks KO exactly the no-response and rejected-status cases. The step right after each request hands the saved values to `Recorder` and clears them; a missing status means no response (connection error, timeout) and is recorded as a failure without latency. A flow whose step failed skips the steps that need its result. STOMP: the WebSocket open, CONNECT (until CONNECTED, or ERROR frame / close / timeout = failure) and each SEND→own-echo pair are request names too. SUBSCRIBE is sent without a receipt (the simple broker sends none), so a failed subscription shows up as the first echo timing out.
  - Phase: `MeasurementClock` labels a flow warmup / hold / tail by its start time since the run's start; only flows started in hold are recorded. Expected non-failure responses (`ExpectedOutcomes`): 409 with errorCode `PARTY_FULL`, `PARTY_RECRUITMENT_CLOSED`, `PARTY_JOIN_NOT_ALLOWED`, `PARTY_JOIN_ALREADY_MEMBER`, `PARTY_POST_ALREADY_EXISTS`, `PARTY_JOIN_REJECTED_COOLDOWN`, and 404 `PARTY_JOIN_REQUEST_NOT_FOUND` on approve (a race with another session). `CONCURRENT_REQUEST_CONFLICT` counts as failure and is also counted separately.
  - Cross-check (human decision): `Recorder` also counts, over all phases, no-response and rejected-status outcomes. Invariant: Gatling's KO total for the run = that count. Unexpected errorCodes inside an allowed status (e.g. a 409 with another code) are our failures only and are not part of the invariant.
  - `StageJudge` (pure Java) takes the records and the expected request-name list. Per name: no samples → `not-run` (shown); `samples < MIN_SAMPLES (50)` → `insufficient` (shown, not judged); else fail when failure rate > 1.0 % or p95 > 1000 ms (p95 = nearest-rank over every response that has a latency, expected ones included). Stage verdict, in this order: INVALID when `accountStarved > 0`, the cross-check invariant fails, or the run aborted; FAIL when any judged API fails; INSUFFICIENT when fewer than 3 APIs were judged; else PASS. Breaching APIs are listed by how far they exceed the limit (p95 ÷ 1000, failure rate ÷ 1 %).
  - The simulation's `after()` writes `RESULT_DIR/<STAGE_LABEL>.json` with the measurements (no verdict): rate, measured flows/s (flows started in hold and finished ÷ hold seconds), requests/s, per-flow counts as actual mix, per-API samples / p95 / failure rate / state, verdict and reason, `accountStarved`, PAR sessions, PAR calls used and skipped, the cross-check count, `SERVER_COMMIT`, `TOOL_COMMIT`. `StageReport` (Java main in the gatling source set, run by a Gradle `JavaExec` task `loadtestReport`) then takes the JSON and Gatling's KO total parsed from the run's console output, runs `StageJudge`, writes the verdict into the JSON, and re-renders `RESULT_DIR/summary-<repetition>.md` from all JSON files of that repetition (`SummaryRenderer`).
  - `scripts/loadtest/run-stages.sh <account-file> <fixture-file> <repetition> <rate>...` runs one Gatling run per rate in order with stage label `<repetition>-<rate>`, forwards extra `-D` options from `LOADTEST_OPTS`, and passes `TOOL_COMMIT` (its checkout) and `SERVER_COMMIT` (environment, required). After each run it saves the console output, calls `loadtestReport`, and reads the verdict from the JSON with python3: PASS and INSUFFICIENT continue, FAIL and INVALID stop; a missing JSON is shown as INVALID ("no result") and stops. At the end it prints the repetition's summary: a stage table (stage, rate, flows/s, rps, verdict, breaching APIs), then per stage an API table (samples, p95, failure rate, state) and a flow-mix table.
- Acceptance criteria: boundary behavior pinned by tests (equivalence classes and boundaries): samples 49/50, failure rate exactly 1.0 % (pass) vs above, p95 exactly 1000 ms (pass) vs 1001, expected 409 not counted as failure, unexpected 409 counted, missing response counted, warmup/tail flows ignored, a missing request name shown as not-run, verdict order (INVALID before FAIL before INSUFFICIENT), KO mismatch → INVALID. Stop path checked once locally (REQ-007).
- Test ID: AT-006 `StageJudgeTest`, AT-007 `RecorderTest` (phase filtering, expected-outcome classification, missing response, failed STOMP CONNECT), AT-008 `MeasurementClockTest` (boundaries at warmup end and hold end), AT-011 `SummaryRendererTest` (tables from two stage results), plus new `GatlingConsoleParserTest` (KO total from both console formats; no existing test covers console parsing) and `ParBudgetTest` (session selection and per-run cap; new class).

### REQ-006 Measurement protocol and production runbook documents (SC5, SC6)

- Requirement:
  - `docs/loadtest/measurement-protocol.md` fixes every item of the epic's shared measurement protocol: scenario and mix (pointer to the model doc), stage heights (rates list), session cap 120 s, warmup 120 s (= session cap), hold 180 s, account pool formula, limit = last PASS stage, judgment (REQ-005 numbers and verdict order), minimum samples, non-failure responses, the rule when repetitions disagree on the first breaking API (the API that breaks in at least 2 of 3 repetitions at the first failing stage; otherwise "불일치" and all are listed), repetitions ≥ 3 per data scale, spread metric = (max − min) / median of limit flows/s across repetitions, data reset between repetitions (cleanup of data owned by the run's accounts by the seed-cleanup tool, then fixture preparation again; full reseed only if scoped cleanup is unavailable), DB stability check before a repetition (no running statements above 1 s and `Threads_running` ≤ 2 for 60 s), record format (result JSON + summary + server resources: app CPU/memory, DB CPU and steal, buffer pool hit rate, OCI PAR calls and errors from app logs), main merge freeze during measurement, flows/s calculation, PAR policy (production: first 30 hold sessions per stage, per-run cap, monthly arithmetic against Always Free 50,000 with ~1,000 used in 2026-12 per human, check the remaining amount before each round), and the production buffer pool size.
  - `docs/ops/loadtest-production-runbook.md`: preparation (team notice, merge freeze, enable the token endpoint per `LoadTestTokenService` procedure, issue the account file with the accounts task tool sized by the pool formula, seed with the seed-cleanup tool for the large stage, fixture preparation in file mode, record `SERVER_COMMIT` of the deployed server), execution (`run-stages.sh` per repetition; re-issue the account file per repetition, and when the expiry guard trips, re-issue and resume from that stage), resource capture commands (app host `vmstat`/`docker stats`, DB host `vmstat` steal, `SHOW GLOBAL STATUS` buffer pool reads), PAR tally from logs, cleanup and verification hand-off to the seed-cleanup tool, turning the token endpoint off.
  - Production InnoDB buffer pool size: checked 2026-12-07 read-only on the DB host (container `mysql:8.0.41`, no `innodb_buffer_pool_size` in the startup arguments or config files → MySQL default 128 MiB; DB VM memory 956 MiB). Written into the protocol doc with the method, noting it is inferred from configuration, not read from the running server.
- Acceptance criteria: the protocol doc has a section for each epic protocol bullet; the runbook has commands for each step; buffer pool value recorded with the method and date.
- Test ID: AT-009 (review-checked against the epic's protocol list in self-review and verification).

### REQ-007 Local verification (SC7, SC2 account-file run)

- Requirement: against a local server (`dev,db,secrets`) and local MySQL, PAR on with `PAR_SESSIONS` small enough that each run stays within `PAR_BUDGET` 300 and all local verification within 2,000 OCI calls:
  1. `loadtestFixture` in dev mode (registers accounts, writes the account and fixture files), then a server check of hosts and members.
  2. `run-stages.sh` repetition `L1` with two low rates (e.g. 0.1 and 0.2 sessions/s; shortened hold allowed). Expected verdict per stage: PASS or INSUFFICIENT.
  3. Account-file mode: fixture preparation and one stage with `TOKEN_MODE=file` reading the file written in step 1.
  4. Stop path: one repetition with an account file trimmed below the pool formula, expected INVALID (account starved) at the first stage and no later stage run.
  5. Failure capture: one short run against a closed port, expected failures recorded for every request and INVALID or FAIL in the JSON, Gatling KO count equal to ours.
  Record commands, summary tables, PAR calls used, and any failure in `result.md`.
- Acceptance criteria: every flow ran without unexpected failures in steps 2 and 3, each expected request name has samples, result JSON and summary exist, steps 4 and 5 show the expected verdicts, PAR usage within budget.
- Test ID: AT-002.

### REQ-008 Build integration (SC8)

- Requirement: a `gatlingTest` source set (`src/gatlingTest/java`) with JUnit 5 on top of the gatling source set output, a `gatlingTest` Test task, and `check` depending on it (so `./gradlew build` compiles the Gatling sources and runs the pure-logic tests). Existing simulations unchanged.
- Acceptance criteria: `./gradlew test build` passes and runs AT-003..AT-008 and AT-011; a compile error in `src/gatling` fails `./gradlew build`.
- Test ID: AT-010 (gate run; compile failure checked once locally by a deliberate break, reverted).

## Fixed interfaces

### Account file (to `20261207-loadtest-accounts`)

```
userUuid,accessToken,expiresAt
3f1c...,eyJhbGciOi...,2026-12-08T10:15:00Z
```

### Fake-author file (to `20261207-loadtest-seed-cleanup`, optional)

One UUID per line, `#` comments allowed.

### Fixture file (internal)

```json
{"runId":"...","parties":[{"partyUuid":"...","postUuid":"...","roomUuid":"...","hostUuid":"...","memberUuids":["..."]}]}
```

### API signatures and DTOs

No server change.

### DB schema

No change.

## Tests (choice per "Test choice")

- No existing test covers Gatling sources (no test source set reads `src/gatling`), so AT-003..AT-008 and AT-011 are new; each pins a pure-logic unit whose defect would silently corrupt the judgment or the fake-data boundary.
- AT-001, AT-009: document cross-checks in self-review and verification.
- AT-002, AT-010: local run and gate.

## Milestones

1. Build integration + pure classes with tests (REQ-008, REQ-005 logic and summary, REQ-003 guard, account/fixture files).
2. Flows and simulations (REQ-002, REQ-004).
3. Runner script, local verification (REQ-005 runner, REQ-007).
4. Documents and buffer pool check (REQ-001, REQ-006).
