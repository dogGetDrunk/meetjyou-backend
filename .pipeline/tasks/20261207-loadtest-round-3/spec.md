# Spec

## Background facts (checked 2026-12-08)

- Spring Boot 3.4.1 `WebSocketMessagingAutoConfiguration.WebSocketMessageConverterConfiguration` takes `Map<String, AsyncTaskExecutor>`; if the map has exactly one entry it uses that executor, otherwise the bean named `applicationTaskExecutor` (or null). When non-null it calls `ChannelRegistration.executor(...)` for both the client inbound and client outbound channel (bytecode of `determineAsyncTaskExecutor`, `configureClientInboundChannel`, `configureClientOutboundChannel`).
- Spring Messaging 6.2.1 `ChannelRegistration.getExecutor`: an executor set with `executor(Executor)` wins over `taskExecutor()` registration. So sizing via `registration.taskExecutor()` alone is overridden by Boot whenever Boot picked an executor.
- Today the only `AsyncTaskExecutor` bean is `ScheduleConfig.scheduledTaskScheduler` (pool 2, `scheduled-`). Boot therefore wires it into both chat channels. Local thread dump: `ChatService.handleChatMessage` runs on `scheduled-1` via `ExecutorSubscribableChannel$SendTask` (`measurement/local/apc2-8.scheduled-1.stack.txt`).
- Interceptor `preSend` (`ChatStompInterceptor`: CONNECT/SUBSCRIBE/SEND checks with DB reads) runs on the caller thread (Tomcat `http-nio-*`), not on the channel executor. The channel executor runs the `@MessageMapping` handler (inbound) and frame delivery to sessions (outbound), plus broker routing of CONNECT/SUBSCRIBE (the CONNECTED frame goes out through the outbound channel).
- Hikari pool: 50 connections (`application.yml`). Tomcat: default 200 threads.
- Other executor consumers (checked for C-r1-04): `src/main` has no `@Async`/`@EnableAsync` and no by-type injection of `Executor`, `TaskExecutor` or `AsyncTaskExecutor`. The two non-bean executors (`DeletedImageCleanupListener`, `PlaceImportService`) are fields. No `applicationTaskExecutor` exists today (the scheduler bean already switched it off), so Boot consumers that look it up by name (MVC async support) are unaffected by adding the two chat beans. The only consumer whose choice changes is the Boot WebSocket configurer above, which is the intended change.

## Requirements

### REQ-001 Dedicated chat channel executors

- Requirement: the client inbound and client outbound STOMP channels each run on a dedicated `ThreadPoolTaskExecutor` declared as a bean in `WebSocketConfig`, never on `scheduledTaskScheduler`.
  - `chatInboundChannelExecutor`: core = max = 8, thread name prefix `chat-inbound-`, queue unbounded (Spring default for channel executors)
  - `chatOutboundChannelExecutor`: core = max = 4, thread name prefix `chat-outbound-`, queue unbounded
  - `WebSocketConfig.configureClientInboundChannel` keeps the interceptor and sets `registration.executor(chatInboundChannelExecutor)`; `configureClientOutboundChannel` sets `registration.executor(chatOutboundChannelExecutor)`
  - Declaring the two executors as beans makes the `AsyncTaskExecutor` map size 3 with no `applicationTaskExecutor`, so Boot's configurer resolves null and does not call `executor(...)`; our call is then the only one. Both mechanisms are kept: the bean declaration removes Boot's choice, the explicit `executor(...)` states the wiring. The acceptance test pins the resulting wiring, so a later executor bean named `applicationTaskExecutor` that would make Boot override ours fails the test.
  - Sizes as constants in `WebSocketConfig` companion with the rationale below in a comment (no magic numbers)
- Sizing rationale
  - Inbound 8: each inbound task (chat SEND handler) holds one DB connection for 6–8 round trips under the room row lock. 8 threads cap chat at 8 of the 50 pooled connections (16%), leaving the rest for HTTP. Local causal test: 8 threads (shared by inbound, outbound and scheduled work) passed stage 8 at 30 ms DB delay with chat p95 361–417 ms; dedicated 8 inbound + 4 outbound is at least that capacity. Stage 13 (the protocol's top) is 1.6× stage 8 arrivals; at the measured ~0.25 s per SEND that is still under 8 busy threads on average.
  - Outbound 4: outbound tasks only write frames to sessions (no DB). 4 equals Spring's own default for this channel on the 2-vCPU production host (2 × CPU).
  - Unbounded queue: a bounded queue would reject (drop) chat frames under bursts; Spring's channel default is unbounded. A backlog shows up as latency, which the load test measures.
- Acceptance criteria
  - AC-1: in the application context, `clientInboundChannel` (an `ExecutorSubscribableChannel`) has executor `===` the `chatInboundChannelExecutor` bean; `clientOutboundChannel` executor `===` `chatOutboundChannelExecutor`
  - AC-2: neither channel executor is the `scheduledTaskScheduler` bean
  - AC-3: inbound executor core = max = 8, prefix `chat-inbound-`; outbound core = max = 4, prefix `chat-outbound-`. The test asserts these as literal expected values (not through the production constants), so the file compiles on base
  - AC-4: the AC-2 check is its own `then`, comparing the channel executors (the `clientInboundChannel`/`clientOutboundChannel` beans exist on base) with the `scheduledTaskScheduler` bean. On the base code that `then` fails on the executor comparison (not on a missing bean). Recorded by running the committed test file against the base main code in a temporary worktree; the failure output is saved to `measurement/local/at001-base-red.txt` and summarized in `result.md`. The AC-1/AC-3 `then`s may fail on base for the missing beans; only the AC-2 failure counts as the red proof
- Acceptance test ID: AT-001
- Test (method): new `src/test/java/com/dogGetDrunk/meetjyou/config/ChatChannelExecutorIntegrationTest.kt`, three `then`s: (1) not the scheduler (AC-2), (2) each channel uses its named chat bean (AC-1), (3) sizes and prefixes (AC-3), (Kotest `BehaviorSpec`, `@SpringBootTest`, `@ActiveProfiles("test")`, `@MockBean(FirebaseApp, AuthenticationDetailsProvider, ObjectStorageClient, WorkRequestClient)` — the same set as other context tests so the cached context is shared). Reason for a new test: no existing test inspects the STOMP channel executors; `ScheduledTaskAlertIntegrationTest` checks only the `@Scheduled` registrar. Executor beans looked up by name so the file compiles on the base commit (same technique as `ScheduledTaskAlertIntegrationTest`).

### REQ-002 Scheduled tasks stay on their own 2 threads

- Requirement: `@Scheduled` tasks keep running on `scheduledTaskScheduler` (pool 2, prefix `scheduled-`), unchanged
- Acceptance criteria
  - AC-1: the registrar's scheduler `===` `scheduledTaskScheduler` and `!==` `messageBrokerTaskScheduler` (already asserted)
  - AC-2: `scheduledTaskScheduler` pool size is 2 and prefix `scheduled-`
- Acceptance test ID: AT-002
- Test (method): existing `ScheduledTaskAlertIntegrationTest` "AT-003-2 step 1", changed: add the pool size and prefix assertions to the same `then` (it already asserts which scheduler runs `@Scheduled`; size and prefix are the same fact about that scheduler). The configured size is read from `getScheduledThreadPoolExecutor().corePoolSize` (`getPoolSize()` returns live threads, not the setting); the prefix via `threadNamePrefix`.

### REQ-003 Local reproduction of the fix

- Requirement: under the round's local reproduction conditions the fixed build passes stage 8
- Conditions: local MySQL 8.0.41 container with 30 ms netem delay, app jar with `-XX:ActiveProcessorCount=2 -Xmx1g`, dev token mode, 1,200 accounts and fixture, stages 6 and 8 via `run-stages.sh`, same scenario and protocol thresholds
- Runs: the fixed build runs stages 6 and 8 three times (fresh app start each run, same data). Verdict rule: every one of the three stage-8 runs must PASS (no median: a single FAIL fails AT-003). The before build (`pool2-d30`) was run once; it failed stage 6 and 8 with chat p95 4.6–4.8 s and 25–33% failures, far from the threshold, so one before run is recorded as is and the count difference is stated in `result.md`
- Acceptance criteria
  - AC-1: each of the three fixed-build runs: stage 8 verdict PASS; STOMP CONNECT and SEND echo p95 ≤ 1,000 ms, failure < 1%
  - AC-2: recorded next to the before results (`pool2-d30`: stage 6 and 8 FAIL) in `measurement/local/`
  - AC-3: the two hypothesis experiments are recorded in `measurement/local/` and summarized in `result.md`: CPU count (`apc2` vs `apc8`, 5 ms delay, both stages PASS: rejects "Spring default inbound threads = 2 × CPU") and scheduler thread count (`pool2-d30` vs `pool8-d30`), plus the thread dump excerpt (`apc2-8.scheduled-1.stack.txt`)
- Acceptance test ID: AT-003
- Test (method): manual measurement (not an automated test; a load run cannot be a unit test). Scripts `measurement/local/exp.sh`, `start-app.sh`

### REQ-004 Runbook follow-ups from round 2

- Requirement: `docs/ops/loadtest-production-runbook.md`
  - 6-2: before recreating the app container to turn token issuance off, save the measurement window's app log (`docker logs --since --until spring_boot`) and count PAR creations, pool timeouts, unexpected exceptions; raw log stays out of git
  - Section 2: the measurement account `lt_data` has no `PROCESS` privilege, so the stability check uses `Threads_running` ≤ 2 only (the processlist count needs root); keep the root variant as optional
  - 4/5: per-repetition log save replaces the "count from container log after the fact" wording
- Acceptance criteria: AC-1 the three points are in the document, no secrets, no line-number references
- Acceptance test ID: AT-004
- Test (method): existing `LineReferenceConventionTest` as is (guards line references); content reviewed in the PR

### REQ-005 Measurement record (G3)

- Requirement: `result.md` records the improvement-2 effect in the G3 format and the epic criteria result
- Acceptance criteria (each item in `result.md`, raw data under `measurement/`)
  - AC-1: per repetition: limit stage, flows/s and rps at the limit, FAIL stage and its shape (failing APIs with p95 and failure %)
  - AC-2: p95 margin at the limit stage for the key APIs (vs 1,000 ms)
  - AC-3: per-stage DB steal, idle, us+sy, app us+sy, buffer-pool miss (5-repetition ranges for the limit and FAIL stages at least)
  - AC-4: median limit, before/after (round 2 → round 3) with change %, jitter with its formula, first-failing API by the 3-of-5 rule
  - AC-5: cleanup result (every pre-repetition and final cleanup `cleanup verified`, fake rows 0, real rows unchanged)
  - AC-6: PAR counts (simulation side and server `Creating OCI PAR.`), server log counts (pool timeout, unexpected exception, OCI errors)
  - AC-7: measurement server commit (`889574b`, checked before and after each repetition), tool commit, stop-rule verdict, production `EXPLAIN` of old and new list queries
  - AC-8: epic criteria section for G3 with this task's part and result
- Acceptance test ID: AT-005
- Test (method): document review (verifier)

## Fixed interfaces

### API signatures / DTO

- No API or DTO change

### Beans

- `chatInboundChannelExecutor: ThreadPoolTaskExecutor`, `chatOutboundChannelExecutor: ThreadPoolTaskExecutor` in `WebSocketConfig`
- `scheduledTaskScheduler` unchanged

### DB schema

- None

## Files to change

- `src/main/java/com/dogGetDrunk/meetjyou/config/WebSocketConfig.kt`
- `src/test/java/com/dogGetDrunk/meetjyou/config/ChatChannelExecutorIntegrationTest.kt` (new)
- `src/test/java/com/dogGetDrunk/meetjyou/config/ScheduledTaskAlertIntegrationTest.kt` (assertions added)
- `docs/ops/loadtest-production-runbook.md`
- `.claude/rules/chat.md`: add `**/config/WebSocketConfig.kt` and `**/config/ScheduleConfig.kt` to `paths:` and one line: chat channels run on their own executor beans; Boot wires the only `AsyncTaskExecutor` bean (or `applicationTaskExecutor`) into the chat channels, so adding or removing an executor bean or naming one `applicationTaskExecutor` can rebind chat, guarded by `ChatChannelExecutorIntegrationTest`. Chosen over the project `CLAUDE.md` (kept to cross-cutting rules; executor beans so far live in `config/`)
- Task folder: `measurement/`, `result.md`

## Milestones

1. AT-001 written, run against base code → fails (record)
2. `WebSocketConfig` change → AT-001, AT-002 pass
3. Local reproduction AT-003
4. Runbook, result, gate
