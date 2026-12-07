# Spec

Load-test data tool: seeds synthetic data into MySQL and removes every row in the synthetic ownership closure, proving real rows untouched. Standalone Kotlin + JDBC program in its own Gradle source set; SQL lives in resource files. Verified against Testcontainers MySQL in `dockerTest`.

## Definitions

- Synthetic user (fake user): `user` row with a `user_social_account` row `provider = 'KAKAO' AND external_id LIKE 'loadtest-%'` (epic shared promise; includes the fixed `loadtest-synthetic` account and this tool's `loadtest-seed-<n>` accounts).
- Ownership closure (fake rows), computed from the fake user id set U:
  - fake parties P = parties with a `user_party` row `role = 'HOST'` whose user is in U, plus parties whose post author is in U
  - fake posts = `author_id IN U OR party_id IN P`; fake plans L = `owner_id IN U`
  - `chat_room` room_id in P; `chat_message` room in P or sender in U; `chat_participant` room in P or user in U
  - `user_party`, `party_application`: party in P or user/applicant in U
  - `marker`: plan in L; `comp_preference`, `post_view_counts`: post fake; `post_view_logs`: post fake or user in U
  - user-level: `user_social_account`, `user_preference`, `user_terms`, `user_notification_preference`, `refresh_token`, `push_token`, `notification`, `notification_outbox`, `idempotency_key` with `user_id IN U`; `user` rows in U
- Real row: any row outside the closure. "Real-user row inside the closure": a closure row whose own user column (sender, applicant, member, participant, viewer) is not in U — deleted with its fake parent, reported separately.
- Cleanup tables: the tables listed above (`user` included). Reference tables the closure only points at (`region`, `place`, `preference`, `terms`, `app_version`) are never written by cleanup and need no classification.
- Declared FK edges: every foreign key whose referenced table is a cleanup table, as a `(table, column, referenced table)` triple, is declared in code as one of
  - followed: the closure removes the referencing row together with (or before) the referenced fake row (e.g. `chat_message.room_id → chat_room`, `post.party_id → party`)
  - blocker: a real row may reference a fake row through it and cleanup refuses instead (`party.plan_id → plan`, `post.plan_id → plan` from a real party or post)
  - Columns that point at cleanup rows without an FK (`user_party.last_read_message_id`, `notification.reference_id`, `idempotency_key.resource_uuid`, `notification_outbox.data_json`) are not edges; their leftovers on real rows are documented residue.

## Requirements

### REQ-001 Seed

- Requirement: `seed --users N [--messages-per-party M] [--groups-per-tx G] --confirm <database>` inserts N synthetic owner accounts and their domain data, using the fixed shape below. N must be a positive multiple of 4 (usage error otherwise). Groups are inserted in order, G whole groups per transaction, so every reference points at the same or an earlier, already committed group.
- Refusals before any write: a `loadtest-seed-` social account already exists (clean up first); no free nickname prefix (below).
- Nickname: `<prefix><7-digit index>` (10 chars, fits `VARCHAR(10)`). The run picks the first prefix from a fixed candidate list (`lts`, `ltt`, `ltu`, … 3 lowercase chars starting `lt`) with no existing nickname in `<prefix>0000001`..`<prefix><N>`, and refuses only when every candidate collides.
- Shape (constants in code, documented): each user = `user` (status NORMAL), social account KAKAO `loadtest-seed-<index>`, preferences GENDER, AGE, PERSONALITY + 2 TRAVEL_STYLE, 1 plan with 5 markers. Users grouped by 4 (group g = users 4g+1..4g+4): the first hosts a party (region = a top-level code other than `00` read from `region`, image state NONE, OPEN, PLANNING, capacity 6, joined 4) with post (author = host, plan = host plan, 3 comp_preference rows, `post_view_counts`), `chat_room`, the 4 users as `user_party` (HOST + 3 MEMBER JOINED) and `chat_participant`, one ACCEPTED `party_application` per MEMBER (`status_changed_at` = that member's `joined_at`, `applied_at` earlier), M chat messages (default 200, senders rotate, created_at spread over the past 30 days). Group g ≥ 1 also gets 1 PENDING `party_application` from the second user of group g-1 (group 0 gets none). Each user writes `post_view_logs` (and the matching `post_view_counts` increments) for the posts of up to 10 previous groups (fewer for the first groups).
- Acceptance: on a MySQL whose `innodb_buffer_pool_size` is set small, the seeded tables' data+index size (read after `ANALYZE TABLE`) exceeds the buffer pool; every seeded row is in the closure (real-row id sets per table unchanged by the seed); throughput (rows/s, MB/s) printed on completion. The two refusals leave the DB unchanged; a taken nickname in the first candidate range makes the run use the next prefix.
- Acceptance test ID: AT-001
- Tests: new `LoadtestSeedDockerTest` (own MySQL container with a small buffer pool for the size case; shared MySQL for the refusal and prefix cases). No existing test touches this tool. Throughput at a size above the default 128MB buffer pool is measured by a manual CLI run, recorded in `result.md`.

### REQ-002 Cleanup to zero

- Requirement: `cleanup --confirm <database>` deletes the whole closure, user rows included. Order: per chunk of fake parties in one transaction (messages, participants, applications, post children, posts, memberships, chat room, party); then per chunk of fake users in one transaction (remaining `user_party`, `party_application`, `chat_message`, `chat_participant` and `post_view_logs` rows of the user in real parties, rooms or posts, markers, plans, user-level tables, user). The delete order follows the declared FK edges (a referencing table before the table it references). Any interruption leaves either whole parties or whole users, so a rerun recomputes the closure and continues. Chunk sizes are options with defaults.
- Acceptance: with a fake row in every cleanup table (seed data + a direct fixture row per table, `notification`, `notification_outbox`, `idempotency_key`, `refresh_token`, `push_token`, `user_terms`, `user_notification_preference` included, and fake rows in real parents: a fake participant and sender in a real room, a fake applicant on a real party, a fake viewer of a real post), after cleanup the fake count of every cleanup table is 0. The fixture asserts it covered every cleanup table before cleanup. Runs with chunk size 1 to exercise the loops.
- Acceptance test ID: AT-002
- Tests: new `LoadtestCleanupDockerTest`.

### REQ-003 Real rows untouched

- Requirement: cleanup snapshots the primary keys of the real rows of every cleanup table before deleting. After deleting it reports per table: fake count (must be 0), snapshot real rows still present, snapshot real rows missing (listed by key), real rows created during the run (count, informational). Exits non-zero when a fake count is not 0 or a snapshot real row is missing. Comparing keys of rows that existed at the snapshot, not counts, keeps live traffic from hiding or faking damage: a real insert is reported as new, and a real row deleted by a user during the run shows as missing for the human to judge (documented in REQ-007).
- Acceptance: with real users owning rows in every cleanup table (posts, parties, plans, chats, applications, tokens, …) plus real-user rows inside the closure (a real applicant on a fake party, a real member and sender in a fake room, a real viewer of a fake post), after cleanup every real row still exists (key sets per table equal, not only counts), and the real-user rows inside the closure are gone. A report built from a snapshot followed by one real insert and one real delete shows the insert as new and the delete as missing (exit 1).
- Acceptance test ID: AT-003
- Tests: new, in `LoadtestCleanupDockerTest`.

### REQ-004 Plan (dry run)

- Requirement: `plan` (also the default when no command is given) prints per table: rows to delete, of which real-user rows inside the closure, and real rows. Writes nothing.
- Acceptance: table checksums identical before and after `plan`; the printed numbers equal the fixture's known counts.
- Acceptance test ID: AT-004
- Tests: new, in `LoadtestCleanupDockerTest`.

### REQ-005 Schema guard

- Requirement: the guard reads every foreign key from `information_schema.KEY_COLUMN_USAGE` whose referenced table is a cleanup table (all cleanup tables are roots, not only `user`) and fails when such an edge is not declared (followed or blocker), or a declared edge no longer exists. `cleanup` refuses before deleting when the guard fails; `plan` prints the undeclared edges and exits 1 (it still writes nothing). The same check is exposed for tests.
- Acceptance: on the migrated schema the guard passes; each of these fails naming the edge, and cleanup deletes nothing (red check): a new table with an FK to `user`; a new table with an FK to `party` (also tried for `chat_room`); a new FK column on an existing cleanup table (e.g. `notification` → `party`).
- Acceptance test ID: AT-005
- Tests: new `LoadtestSchemaGuardDockerTest`.

### REQ-006 Safety

- Requirement: `seed` and `cleanup` run only with `--confirm` equal to the connected `DATABASE()`; otherwise exit code 1, nothing written. Connection from env only: `LOADTEST_DB_URL`, `LOADTEST_DB_USER`, `LOADTEST_DB_PASSWORD`; missing → exit 2 with usage. Cleanup also refuses (nothing deleted, offending rows listed) when a fake user is a JOINED member of a real party (deleting would break that party's `joined`) or a real party or post links a fake plan (FK would block).
- Acceptance: missing and wrong `--confirm` → exit 1 and DB unchanged; each blocker → refusal, DB unchanged.
- Acceptance test ID: AT-006
- Tests: new, CLI-level in `LoadtestCleanupDockerTest` (entry point returns an exit code instead of calling `exitProcess`).

### REQ-007 Operating document

- Requirement: `docs/ops/loadtest-data.md`: what the tool does and the fake definition; run order (backup check, team notice, last token expiry wait — tokens 5 min plus the auth user cache TTL, `plan`, `seed` or `cleanup`, read the report); env vars and Gradle command; buffer-pool size and hit-ratio queries (`@@innodb_buffer_pool_size`, `Innodb_buffer_pool_read_requests`/`Innodb_buffer_pool_reads`, table sizes from `information_schema.TABLES` after `ANALYZE TABLE` or `SET SESSION information_schema_stats_expiry = 0`, since MySQL 8 caches those statistics for a day); how to read the cleanup report (a snapshot real row missing may be a real user's own delete during the run); accepted residue list (epic list + real post view counts raised by fake viewers + real members' `last_read_message_id` pointing at deleted fake messages + notifications sent to real users about fake actions); known limits (columns referencing users without an FK are not seen by the guard).
- Acceptance: document contains each item above.
- Acceptance test ID: AT-007
- Tests: none (document review in verification).

### REQ-008 Build integration and conventions

- Requirement: source set `loadtestData` (`src/loadtestData/kotlin`, `src/loadtestData/resources`), only Kotlin stdlib + `mysql-connector-j`, no Spring, no main/test classes; compiled by `./gradlew build`; detekt covers it; `dockerTest` sees its classes; Gradle task `loadtestData` (JavaExec, `--args`). The `ConventionTest` user bulk-write rule keeps covering `src/main`: if Konsist's production scope includes the new source set, exclude it there with a comment stating why (the tool runs outside the app, so the auth user cache the rule protects is not involved, and its cleanup is documented to run after tokens and cache expire); if Konsist already excludes it, add that reason as a comment next to the rule.
- Acceptance: `agent-pipeline gate` passes; `./gradlew dockerTest` passes.
- Acceptance test ID: AT-008
- Tests: existing `ConventionTest` as it is (or changed only by the exclusion above), existing gate.

## Fixed interfaces

### CLI

```
./gradlew loadtestData --args="plan"
./gradlew loadtestData --args="seed --users 10000 [--messages-per-party 200] [--groups-per-tx 25] --confirm meetjyou"
./gradlew loadtestData --args="cleanup [--parties-per-tx 50] [--users-per-tx 200] --confirm meetjyou"
```

- env: `LOADTEST_DB_URL`, `LOADTEST_DB_USER`, `LOADTEST_DB_PASSWORD`
- exit: 0 success, 1 refused or check failed, 2 usage/config error

### Code (package `com.dogGetDrunk.meetjyou.loadtestdata`)

- `LoadtestDataCli.run(args: List<String>, env: Map<String, String>, out: PrintStream): Int`; `main` calls it and exits
- `FakeClosure` (computes id sets), `Seeder`, `Cleaner`, `SchemaGuard`, `TableReport` (per-table fake/real counts); SQL in `src/loadtestData/resources/loadtestdata/*.sql`

### DB schema

- No change.

## Milestones

1. Source set, Gradle task, detekt, Konsist check
2. Closure + plan + schema guard (+ tests)
3. Cleanup + real-row invariant + safety (+ tests)
4. Seed (+ small-buffer-pool test) and manual throughput run above 128MB
5. Ops document
