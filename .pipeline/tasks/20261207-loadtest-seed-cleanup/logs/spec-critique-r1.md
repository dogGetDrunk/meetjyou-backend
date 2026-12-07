### C-r1-01 Schema guard checks whole tables only, so a new FK column on an already-classified table passes the guard and still breaks cleanup

- **Defect**: REQ-005 checks only whether each table is classified: "`cleanup` refuses before deleting when a reachable table is not classified". The closure in Definitions follows a fixed set of columns for each table. Nothing checks that every FK edge into a cleanup table is one the closure follows. Some FK edges would pass the guard and still block a delete:
  - a new FK column on a table that is already classified, for example a `notification` column pointing at `party`;
  - an FK from a real row to a deleted fake row that the closure does not follow. The spec only assumes `user_party.last_read_message_id` has no FK, because REQ-007 lists it as residue ("real members' `last_read_message_id` pointing at deleted fake messages").
- **Impact**: cleanup fails with an FK error in the middle of a production run, which is the failure the intent names ("정리를 잘못하면 외래키 오류로 중간에 멈추거나"). The intent's root cause covers this same class of change: "새 표가 생기면 정리 목록이 조용히 낡음". AT-005 only tests a new table with an FK to `user` or `post`, so it cannot catch this case.
- **Related ambiguity in the traversal**: the guard walks "from `user` by following foreign keys backwards". Walked that way, it never reaches the listed exclusions (`region`, `place`, `preference`, `terms`, `app_version`), because closure tables point at them, not the reverse. So the "의도적 제외" category the intent requires is effectively empty. Also, `party` and `chat_room` are reached only through a side path (`party.plan_id → plan → user`), not because they are cleanup roots.
- **Suggested fix**:
  - Make the guard edge-level: every FK whose referenced table is a cleanup table must be either an edge the closure follows or explicitly declared (e.g. `ON DELETE SET NULL`, or a documented residue).
  - Root the traversal at every cleanup table, not only `user`, and state the traversal direction.
  - Extend AT-005 with two cases: a new FK column added to an existing classified table, and a new table with an FK to `party` or `chat_room`.
  - Decide whether `plan` also runs the guard. Without it, the preview silently leaves out an unclassified table. This decision belongs to the main designer.

### C-r1-02 The seed shape points at rows a later transaction has not inserted yet

- **Defect**: REQ-001 inserts "in transactions of a fixed number of users" (`--users-per-tx 100`). Two parts of the shape reference rows from later groups:
  - "1 PENDING `party_application` from a user of the next group";
  - "Each user writes `post_view_logs` for the posts of the next 10 groups".
- **Impact**: at each transaction boundary, the last groups reference users and posts that do not exist yet. That is an FK violation. Otherwise the implementer has to invent ordering the spec never states. The spec also does not say what the last group does when there is no next group, or what happens when N or `--users-per-tx` is not a multiple of 4.
- **Suggested fix**: pick one approach and pin it in the spec. Options: reference previous groups (with a stated rule for the first groups), or run two passes (all users, parties and posts first, then applications and view logs). Also state how a remainder group (N mod 4) and the wrap-around are handled.

### C-r1-03 On a live database, the "real count unchanged" check mixes up user traffic with tool damage

- **Defect**: REQ-003 says cleanup "exits non-zero when ... a real count changed". The tool exists to run on the production DB (intent 배경; REQ-007's run order includes a "team notice" step, not downtime). Real users can create or delete rows between the snapshot and the final count.
- **Impact**: a normal real insert makes a correct cleanup exit 1. Worse, a real insert and a wrongful deletion in the same table cancel out, so the check passes. Either way the numbers no longer prove the intent's claim "실제 행은 하나도 건드리지 않았음을 표별 수치로 보여 주는". AT-003 runs on an idle container, so it cannot expose this.
- **Suggested fix**: the main designer chooses one. Options:
  - compare only real rows that existed at snapshot time (id set, or ids ≤ the snapshot max id), and report new and removed ids separately;
  - require a write-quiet window in the run order, and state that the check is only valid under it.

### C-r1-04 The user-phase delete order leaves out `chat_participant`

- **Defect**: the closure defines `chat_participant` as "room in P or user in U". The REQ-002 user-chunk order lists only "remaining membership/application/message/view rows, markers, plans, user-level tables, user". A fake user's participant row in a real room is not on that list.
- **Impact**: if a fake user's participant row in a real room remains, the `user` delete hits an FK error. Every fake user in that chunk then fails on every rerun.
- **Suggested fix**: add `chat_participant (user in U)` to the user-chunk order, before `user`. In AT-002, add a fixture row: a fake participant in a real room.

### C-r1-05 Table sizes read from `information_schema.TABLES` can be stale on MySQL 8

- **Defect**: AT-001 asserts "the seeded tables' data+index size exceeds the buffer pool". REQ-007 tells operators to read "table sizes from `information_schema.TABLES`". On MySQL 8 those statistics are cached for `information_schema_stats_expiry` (default 86400 s) unless `ANALYZE TABLE` has run.
- **Impact**: the test can read pre-seed sizes and fail at random. In production, the operator can misjudge how the data size compares to the buffer pool, and that comparison is what decides the run's target size.
- **Suggested fix**: in both the test and the document query, run `ANALYZE TABLE` on the seeded tables, or `SET SESSION information_schema_stats_expiry = 0`, before reading sizes. Mention it in REQ-007.

### C-r1-06 Seeded members can never exist in the app: they have no ACCEPTED application

- **Defect**: REQ-001 seeds "the 4 users as `user_party` (HOST + 3 MEMBER JOINED)". The only application rows it seeds are PENDING ones. The party rules say "A membership is created only by approve (`UserParty.acceptedMember`...) or party creation (HOST)". They also say the members list and my-parties list "still show the accepted application's `appliedAt`".
- **Impact**: the seeded parties are in a state the app never produces. Read paths that join the accepted application may misbehave on that data, which distorts the measurement the data exists for. REQ-001 has no acceptance criterion that the app's read paths handle seeded rows correctly.
- **Suggested fix**: seed an ACCEPTED `party_application` for each MEMBER, with `statusChangedAt` = `joinedAt`. If the main designer accepts the gap instead, state it explicitly with the affected endpoints.

### C-r1-07 The nickname rule and seed refusals don't meet the intent, and the refusals have no test

- **Defect 1, nickname selection**: the intent says "닉네임은 실행 시 기존 행과 겹치지 않게 고르고, 겹치면 넣기 전에 멈춤". REQ-001 fixes the scheme as `lts` + 7-digit index and refuses outright when any of those nicknames is taken. Nothing is chosen at run time. One real user named, say, `lts0000123` blocks seeding until the code is changed. Any runtime choice also has to fit within `nickname VARCHAR(10)`, as the user rules require.
- **Defect 2, missing tests**: REQ-001 requires two refusal paths: an existing `loadtest-seed-` account, and a taken nickname. Neither AT-001 nor AT-006 tests either one. AT-006 covers only `--confirm` and the cleanup blockers.
- **Suggested fix**: let the run pick a nickname prefix or offset that avoids existing rows (within 10 characters), refusing only if no free choice exists. Add both seed refusal cases to the tests, each asserting the DB is unchanged.
