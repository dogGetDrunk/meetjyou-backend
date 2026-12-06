### V-r1-01 Reaching the session cap skips the remaining flows, but the session keeps pausing and keeps its account

- **Kind:** an accepted critique item not implemented (C-r1-01), and the REQ-002 session-cap behavior differs from the code.
- **Grounds:**
  - The only cap check is in `Flows.flow` (`src/gatling/java/com/dogGetDrunk/meetjyou/loadtest/realistic/Flows.java:39`, `doIf(withinCap(...))`). That check only skips the body of a flow.
  - The think-time pauses between flows are outside `flow(...)`. They still run after the cap: `RealisticUsageSimulation.java:88,90,91,92` (browser), `:97,99` (applicant), `:104,106` (host) and `:111,113` (chatter).
  - The account goes back to the pool only at the end of the scenario chain, in `endSession` (`RealisticUsageSimulation.java:80`). Nothing ends the session when the cap is reached, such as an exit or a jump to `endSession`.
  - Example: a browser session that hits the cap still waits through up to 3 × (3–8 s + 3–8 s) in the detail loop, then 3–8 s each for alerts and my page. That is roughly 64 s of idle pausing past 120 s while it holds its account.
- **Decision broken:**
  - C-r1-01 (decisions.md): "흐름 사이에 경과 시간을 보고 상한을 넘으면 세션 종료, 열린 STOMP는 닫고 계정 반납 … 단계 벽시계 시간 상한 = 예열 + 유지 + 120초".
  - REQ-002: "between flows it checks the elapsed time and ends (closing any STOMP connection and returning the account) once the cap is reached, so a stage's wall time is at most warmup + hold + 120 s".
- **Impact:**
  - The pool formula `ceil(rate × 120 × 1.2)` in the protocol doc and runbook assumes an account comes back once the cap is reached. Sessions that hold accounts past the cap use up the 20 % margin, which can show up as `accountStarved` and make a stage INVALID even though the pool was sized correctly.
  - The stage wall-time bound no longer comes from the session logic. Only Gatling's `maxDuration` (injection + cap + 60 s, `RealisticUsageSimulation.java:57`) cuts off the leftover idle sessions.

### V-r1-02 Some request names in the behavior model's flow table don't match the Gatling request names

- **Kind:** an acceptance criterion not met (REQ-001 / AT-001).
- **Grounds:** In `docs/loadtest/user-behavior-model.md`, several rows of the "흐름별 호출 묶음" table use shorthand or prose where the spec asks for the exact `Catalog` names:
  - `lounge-scroll` (line 51), `post-detail` (line 52) and `profile` (line 53) say "썸네일 PAR 묶음" / "프로필 PAR". The names are `POST /posts/img/thumbnail/par/download` and `POST /users/img/profile/thumbnail/par/download`.
  - `alerts` (line 55) says `received-applications`, `sent-applications`, `POST .../notices/read` and `POST .../sent-applications/read`. The names are `GET /notification-center/received-applications` and so on.
  - The `host-alerts-approve` row says `POST .../received-applications/read`.
  - `my-page` (line 59) says `GET /users/{me}/basic-info` and `GET /posts/author/{me}`. The names are `GET /users/{uuid}/basic-info` and `GET /posts/author/{uuid}` (`Catalog.java`).
- **Decision broken:** REQ-001 acceptance criterion: "Every flow chain in `Flows` has a row in the model doc with matching request names (names identical to the Gatling request names)."
- **Impact:** The doc-to-code cross-check that AT-001 relies on can't be done by name for these rows. Someone reading a summary table, which prints the full `Catalog` names, can't look the row up in the model doc directly.

## Follow-ups

- `result.md` is still the empty template. REQ-007 / SC7 asks for the local-run commands, summary tables, PAR usage and failures to be recorded there. The runs exist under `build/loadtest-results`: L1 (0.1 INSUFFICIENT, 0.2 PASS), F1 (file mode, PASS), T1 (INVALID, account starved), X1 (closed port, FAIL). They still need to be written in before the PR.
- `LoadTestContext.writeResult` always writes `aborted=false` (`RealisticUsageSimulation.after()`). The "run aborted → INVALID" rule therefore only works when no JSON gets written at all. A run cut short mid-way that still reaches `after()` would not be flagged.
- The KO cross-check could miss Gatling KOs that never go through a capture step. Examples are the unrecorded `WS close` action, or requests still in flight when `maxDuration` stops the run. This was not observed in the local runs.
