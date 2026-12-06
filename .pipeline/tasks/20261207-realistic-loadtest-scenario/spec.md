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

- Requirement: `docs/loadtest/user-behavior-model.md` holds, per screen flow used in the simulation, the call bundle in order with evidence (iOS file + function, or "server-aligned" + server controller/Notion page), and the app behaviors that change load (hedged GET, retry 0.5/1/1.5 s with 3 attempts, disk/image caches, PAR batching, per-row fan-out, 5-min feed cache). It defines user types and mix, session composition (flow sequence with probabilities), think-time distributions, and the read-data distribution (which list pages and which posts are read), each marked `확인` (from code/Figma/Notion) or `가정` (assumption) with the reason for the assumed value.
- Acceptance criteria:
  - Every flow chain in `Flows` has a row in the model doc with matching request names (names identical to the Gatling request names).
  - Every number the simulation uses for mix, think time and page distribution is in the doc and comes from `LoadTestConfig`/model constants with the same value.
- Test ID: AT-001 (review-checked: doc ↔ code cross-reference, done in self-review and verification; no automated doc test, since a string-match test would only pin wording).

### REQ-002 Session-arrival simulation with read, write and STOMP chat flows (SC2)

- Requirement: `RealisticUsageSimulation` runs one load stage: `constantUsersPerSec(rate)` session arrivals for `warmup + hold`, one virtual user = one app session. A session takes an account from the pool, runs "app open", then a user-type-specific sequence of flows with think times, and returns the account. Flows: lounge browse (list pages + PAR batches with hedge model), post detail, profile view, apply, alert screen (with fan-out), host (create party + post, approve a pending applicant), chat (enter room, STOMP connect/subscribe, send messages with echo await, read mark, leave), my page.
- Interfaces:
  - System properties (all optional except where noted): `BASE_URL` (default `http://localhost:8080`), `ACCOUNT_FILE` (required), `FIXTURE_FILE` (required), `FAKE_AUTHORS_FILE` (optional), `RATE` (sessions/s, required), `WARMUP_SEC` (60), `HOLD_SEC` (180), `PAR_ENABLED` (`true`), `PAR_BUDGET` (OCI PAR calls per run, default 300), `STAGE_LABEL`, `RESULT_DIR` (default `build/loadtest-results`), `TOKEN_MODE` (`file` | `dev`).
  - Account file (shared interface with `20261207-loadtest-accounts`): UTF-8 CSV, header `userUuid,accessToken,expiresAt`, `expiresAt` ISO-8601 instant. Pool size must be ≥ expected concurrent sessions; a session that finds the pool empty is skipped and counted (`accountStarved`), and a stage with `accountStarved > 0` is marked invalid. `before()` aborts if any token expires before `now + warmup + hold + 600 s`.
  - `TOKEN_MODE=dev` (local only): `before()` refreshes every account's token through `POST /api/v1/dev/auth/token?uuid=`.
  - Fake-author file (shared interface with `20261207-loadtest-seed-cleanup`, optional): one user UUID per line; fake authors = account file UUIDs ∪ this file.
- Acceptance criteria: a local stage run issues every flow at least once (each request name has samples), chat sends get their own broadcast echo, and changing only `ACCOUNT_FILE`/`TOKEN_MODE` switches between locally registered accounts and an externally produced account file.
- Test ID: AT-002 (local run, REQ-007) + AT-003 `AccountFileTest` (parse/validation: header, missing column, bad instant, expiry guard boundary).

### REQ-003 Fake data only (SC3)

- Requirement: detail views, applies, approvals, chat and profile views target only (a) fixture data from `FIXTURE_FILE`, (b) data created by the simulation's own accounts, or (c) list items whose `author.uuid` is in the fake-author set. List endpoints (`GET /posts`, `/users/me/*`, notification center) cannot choose their rows and are the documented exception. The rule is enforced in one place (`FakeDataGuard`), which every flow uses to pick a target; a list item outside the set is never opened.
- Acceptance criteria: no request in the simulation builds a path with a uuid that did not pass `FakeDataGuard`, except the session's own user uuid.
- Test ID: AT-004 `FakeDataGuardTest` (real author filtered out, fake author kept, own data kept, empty set → nothing picked, null author → filtered out).

### REQ-004 Fixture preparation (part of SC2/SC3/SC7)

- Requirement: `RealisticFixtureSimulation` runs once before stages, outside measured load. `TOKEN_MODE=dev`: registers `ACCOUNT_COUNT` accounts through `POST /api/v1/dev/auth/register` (email `loadtest-<n>-<runId>@local.test`, nickname ≤ 8 chars unique) and writes the account file. Both modes: each account creates one party (`POST /parties`, future itinerary) and its post (`POST /posts` with `partyUuid`); accounts form a ring where account i applies to party i+1 and the host approves, so every account hosts one room and is a member of one other room. Writes `FIXTURE_FILE` (JSON: parties with `partyUuid`, `postUuid`, `roomUuid`, `hostUuid`, `memberUuids`).
- Acceptance criteria: after a local run, every account appears as host of one fixture party and member of another, and every room in the file accepts a STOMP CONNECT from its members.
- Test ID: AT-002 (local run) + AT-005 `FixtureManifestTest` (write/read round trip, ring assignment for n = 1, 2, 3 accounts: n = 1 has no member room and chat sessions skip it).

### REQ-005 Stage judgment and stage runner (SC4)

- Requirement:
  - Every HTTP request and every STOMP send/echo pair is recorded by `Recorder` under its request name with latency and outcome, only when the flow started inside the hold window (`MeasurementClock`: warmup → hold → tail by elapsed time since the run's start; label fixed at flow start). Expected non-failure responses (`ExpectedOutcomes`): 409 with errorCode `PARTY_FULL`, `PARTY_RECRUITMENT_CLOSED`, `PARTY_JOIN_NOT_ALLOWED`, `PARTY_JOIN_ALREADY_MEMBER`, `PARTY_POST_ALREADY_EXISTS`, and 404 `PARTY_JOIN_REQUEST_NOT_FOUND` on approve (a race with another session). `CONCURRENT_REQUEST_CONFLICT` counts as failure and is also counted separately. Connection errors and timeouts are failures without latency.
  - `StageJudge` (pure Java): per request name, `samples < MIN_SAMPLES (50)` → `excluded` (shown, not judged); else fail when failure rate > 1.0 % or p95 > 1000 ms (p95 = nearest-rank over successful and expected responses' latencies). Stage verdict = PASS when no judged API fails, FAIL otherwise, INVALID when `accountStarved > 0`, the PAR budget ran out, or fewer than 3 APIs were judged. Breaching APIs are listed by how far they exceed the limit (p95 ratio, failure ratio).
  - The run writes `RESULT_DIR/<STAGE_LABEL>.json` (rate, measured flows/s = flows started in hold / hold seconds, requests/s, per-flow counts as actual mix, per-API samples/p95/failure rate/excluded flag, verdict, accountStarved, PAR calls used/skipped, git commit from `GIT_COMMIT` property) and appends one markdown row to `RESULT_DIR/summary.md`.
  - `scripts/loadtest/run-stages.sh <account-file> <fixture-file> <rate>...` runs one Gatling run per rate in order, stops after the first non-PASS stage, and prints `summary.md`. It passes `GIT_COMMIT`, a stage label `<repetition>-<rate>`, and forwards other `-D` options from the environment variable `LOADTEST_OPTS`.
- Acceptance criteria: boundary behavior pinned by tests (equivalence classes and boundaries): samples 49/50, failure rate exactly 1.0 % (pass) vs above, p95 exactly 1000 ms (pass) vs 1001, expected 409 not counted, unexpected 409 counted, connection error counted, warmup/tail samples ignored, INVALID conditions.
- Test ID: AT-006 `StageJudgeTest`, AT-007 `RecorderTest` (phase filtering, expected-outcome classification), AT-008 `MeasurementClockTest` (boundaries at warmup end and hold end).

### REQ-006 Measurement protocol and production runbook documents (SC5, SC6)

- Requirement:
  - `docs/loadtest/measurement-protocol.md` fixes every item of the epic's shared measurement protocol: scenario and mix (pointer to the model doc), stage heights (rates list), warmup 60 s, hold 180 s, limit = last PASS stage, judgment (REQ-005 numbers), minimum samples, non-failure responses, the rule when repetitions disagree on the first breaking API (the API that breaks in at least 2 of 3 repetitions at the first failing stage; otherwise "불일치" and all are listed), repetitions ≥ 3 per data scale, spread metric = (max − min) / median of limit flows/s across repetitions, data reset between repetitions (cleanup of data owned by the run's accounts by the seed-cleanup tool, then fixture preparation again; full reseed only if scoped cleanup is unavailable), DB stability check before a repetition (no running statements above 1 s and `Threads_running` ≤ 2 for 60 s), record format (result JSON + summary row + server resources: app CPU/memory, DB CPU and steal, buffer pool hit rate, OCI PAR calls and errors from app logs), main merge freeze during measurement, flows/s calculation, PAR budget per run and the monthly tally (Always Free 50,000; ~1,000 used in 2026-12 per human).
  - `docs/ops/loadtest-production-runbook.md`: preparation (team notice, merge freeze, enable the token endpoint per `LoadTestTokenService` procedure, issue the account file with the accounts task tool, seed with the seed-cleanup tool when the large stage, fixture preparation), execution (`run-stages.sh` per repetition), resource capture commands (app host `vmstat`/`docker stats`, DB host `vmstat` steal, `SHOW GLOBAL STATUS` buffer pool reads), PAR tally from logs (`Created OCI PAR` lines), cleanup and verification hand-off to the seed-cleanup tool, recording the measured commit, turning the token endpoint off.
  - Production InnoDB buffer pool size checked once with a read-only query on the DB host and written into the protocol doc with the date.
- Acceptance criteria: the protocol doc has a section for each epic protocol bullet; the runbook has commands for each step; buffer pool value recorded with the query and date.
- Test ID: AT-009 (review-checked against the epic's protocol list in self-review and verification).

### REQ-007 Local verification (SC7)

- Requirement: against a local server (`dev,db,secrets`) and local MySQL: run `RealisticFixtureSimulation` in dev mode, then `run-stages.sh` with low rates (e.g. 0.2 and 0.5 sessions/s, shortened hold allowed via `LOADTEST_OPTS`), PAR enabled with a budget of at most 300 calls per run and at most 2,000 for all local verification. Record commands, result rows, PAR calls used, and any failure in `result.md`.
- Acceptance criteria: every flow ran without unexpected failures, each request name has samples (judged or excluded), result JSON and summary rows exist, PAR usage within budget.
- Test ID: AT-002.

### REQ-008 Build integration (SC8)

- Requirement: a `gatlingTest` source set (`src/gatlingTest/java`) with JUnit 5 on top of the gatling source set output, a `gatlingTest` Test task, and `check` depending on it (so `./gradlew build` compiles the Gatling sources and runs the pure-logic tests). Existing simulations unchanged.
- Acceptance criteria: `./gradlew test build` passes and runs AT-003..AT-008; a compile error in `src/gatling` fails `./gradlew build`.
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

- No existing test covers Gatling sources (no test source set reads `src/gatling`), so AT-003..AT-008 are new; each pins a pure-logic unit whose defect would silently corrupt the judgment or the fake-data boundary.
- AT-001, AT-009: document cross-checks in self-review and verification.
- AT-002, AT-010: local run and gate.

## Milestones

1. Build integration + pure classes with tests (REQ-008, REQ-005 logic, REQ-003 guard, account/fixture files).
2. Flows and simulations (REQ-002, REQ-004).
3. Runner script, local verification (REQ-005 runner, REQ-007).
4. Documents and buffer pool check (REQ-001, REQ-006).
