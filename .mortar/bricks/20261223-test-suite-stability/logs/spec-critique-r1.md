### C-r1-01 The cap test (AT-004) has contradictory rules for measurement runs and fails when a cap is passed
- **Defect:** REQ-002 says that in a measurement JVM the test does "이 값을 단언하지 않음", then in the same sentence says "기대값을 32로 바꿈". The first means no assertion, the second means asserting 32. REQ-003 also allows `-PtestContextCacheMax` to set any cap in a measurement run.
- **Grounds:** `spec.md:15` (both statements), `spec.md:22` ("`-PtestContextCacheMax` 가 있으면 그 값, 없으면(0) Spring 기본값 32"), `spec.md:50` (the only signal the test gets is `meetjyou.measurement`).
- **Impact:** With the "expect 32" reading, a measurement run such as `-PtestContextCacheMax=16` fails AT-004 although the build is correct. In PIT that breaks the mutation-free baseline AC12 needs. The tester locks this test before implementation, so a wrong choice becomes a test dispute.
- **Fix:** Pick one rule. For example, in a measurement JVM compare `retrieveMaxCacheSize()` with the cap Gradle passed explicitly, and assert 8 only when `meetjyou.measurement` is absent. Remove the other statement.

### C-r1-02 The ownership check does not say what happens to a context that fails to start
- **Defect:** REQ-005 records the DB name in an `ApplicationContextInitializer`, which runs before refresh. The only cleanup rule is "닫힌 컨텍스트의 기록은 버림". It defines neither "살아 있는" nor the handling of a context that was recorded but never became active. The rejected second context in AC13 is one such case.
- **Grounds:** `spec.md:38`, `spec.md:40`; AC13 at `intent.md:95`. In Spring, a context that fails before or during refresh does not publish `ContextClosedEvent`, and `isActive()` is false between the initializer and refresh.
- **Impact:** If records are removed on `ContextClosedEvent`, a failed startup keeps its DB name for the life of the JVM. Later valid contexts are then rejected. If the second context is recorded before the check, AC13's last step ("첫 번째가 닫힌 뒤에는 뜸") can fail for the same reason. The guard would itself become a source of order-dependent failures.
- **Fix:** State that the check runs before recording, that a rejected context is never recorded, and that a context whose startup fails later releases its name. Add a case to AT-013: a named-DB context fails to start for another reason, then a new context with the same name starts.

### C-r1-03 The documented way to start two contexts does not set ports, so they can collide
- **Defect:** The test surface is "`SpringApplicationBuilder(<앱 클래스>)` + `test` 프로필 + 외부 서비스 가짜 빈". It names no `server.port=0`, no `management.server.port=0` and no non-web mode. `@SpringBootTest(RANDOM_PORT)` sets random ports, but a plain `SpringApplicationBuilder` does not.
- **Grounds:** `spec.md:48`. AC1 and AC2 need two live contexts at once (`intent.md:83-84`). The supplied `.claude/rules/auth.md` puts the management server on port 8081. No input document says `application-test.yml` overrides either port.
- **Impact:** Unless the test profile already sets random ports, the second context in AT-001 and AT-002 fails with `PortInUseException`. A local app on the same port would also fail them, which is the class of failure this brick removes. The tester would see red for the wrong reason.
- **Fix:** Add the port settings to the test surface: both ports 0 for AT-001, AT-002, AT-003 and AT-013, or a non-web context where no server is needed. For AT-008, fix only the port under test and keep the other at 0.

### C-r1-04 The measurement reset may touch databases of evicted contexts, and no check would show it
- **Defect:** REQ-003 replaces the single reset URL with "`h2DataSources()` 가 주는 DB만 비움". It does not say that DataSources of closed contexts are excluded.
- **Grounds:** `spec.md:22` sets the measurement cap to 32 and `spec.md:24` changes the reset source. `intent.md:47` records 33 contexts, so a full measurement run evicts at least one and closes its connection pool. The old reset used one shared DB that did not depend on any single context's pool. I did not read `MeasurementContextRegistry` (outside the input documents), so whether it already drops closed contexts is unconfirmed.
- **Impact:** If closed contexts stay in the registry, a full Kover run gets a connection error on each later reset and prints `MEASUREMENT_H2_RESET_FAILED`. The planned checks use only two or more classes (AC10) and one small PIT target (AC12), so they never reach eviction and would pass.
- **Fix:** Require that `h2DataSources()` returns only DataSources of open contexts. Verify it with a measurement run that evicts, for example a small `-PtestContextCacheMax` with more configurations than the cap.

### C-r1-05 REQ-003 drops two pass conditions of AC10 and AC12
- **Defect:** AC10 requires "상한은 32", and AC12 requires "변이 없는 기준 실행의 실패 0". REQ-003's acceptance criteria list only the three `MEASUREMENT_H2_RESET_*` results.
- **Grounds:** `spec.md:26` against `intent.md:92` and `intent.md:94`. `spec.md:27` says there is no automated test and that run records are the evidence.
- **Impact:** The measurement run could inherit the new cap of 8 from the `test` task, or PIT could have a failing baseline, and REQ-003 would still read as met. Overriding the 8 is the main new behaviour in REQ-003, so it needs evidence.
- **Fix:** Add both conditions to REQ-003 and name the evidence for each: where the effective cap of 32 appears in the Kover run, and the PIT baseline result line.

### C-r1-06 The AC5 and AC6 run does not say it must use the committed settings
- **Defect:** REQ-002 verifies AC5 and AC6 with "`analysis/measure.sh` 전체 실행" and nothing more. The earlier measurements gave the same run its own H2 names and cap from outside.
- **Grounds:** `spec.md:16`; `intent.md:48` ("같은 실행에 컨텍스트별 H2 이름과 상한을 줌"). I did not read the script, so its default overrides are unconfirmed.
- **Impact:** If the final run still passes a DB URL or cap, it proves the experiment again and not the changes in `application-test.yml` and `build.gradle.kts`. A mistake in either file could go unnoticed while AC5 and AC6 are recorded as passed.
- **Fix:** State that the final run passes no URL or cap override. Record the effective cap and at least two different real DB names from that run, next to AC5's cache size of 8 or less and AC6's limits (at least one full GC, 512MB or less after it, no out-of-memory error).

### C-r1-07 No step delivers the issue closing, the "추정" note or the measured run time
- **Defect:** The approved success scenes require #376 to be closed, and #375 to be closed with a note that the 12-10 cause is an inference. The risk section also requires the actual run time in the result. No requirement or milestone covers any of these.
- **Grounds:** `intent.md:31-32` (the #375 handling is marked "사람 답"), `intent.md:36` ("결과에 실제 시간을 적음"); milestones at `spec.md:59-62`.
- **Impact:** The brick can finish every milestone and still miss a human-decided outcome. The likely error is closing #375 as a confirmed port collision, which the human explicitly did not accept.
- **Fix:** Extend milestone 4, or add one after it: record the full-run time in `result.md`, close both issues through the PR, and leave the note on #375 that the original cause is inferred.

### C-r1-08 With `${random.uuid}`, reading the URL property does not give the name of the DB in use
- **Defect:** REQ-005 records the DB name by reading `spring.datasource.url`. REQ-001 puts `${random.uuid}` in that property. Spring resolves the random placeholder again on every lookup, so the initializer sees a different UUID from the one the DataSource was built with. The spec does not mention this.
- **Grounds:** `spec.md:7`, `spec.md:38`. The test surface at `spec.md:46-51` does not say how a test should find a context's DB name.
- **Impact:** For default contexts the recorded name belongs to no real DB. The guard still works for fixed names, so AC13 is not blocked. However, a test that compares the property between contexts always sees "different", and any code that opens its own connection from the property reaches an empty DB.
- **Fix:** Note this in REQ-001 and the test surface: take the DB name from the live DataSource (connection metadata), never from the property. In REQ-005, either skip URLs with a random name or resolve the name once per context and reuse it.

### C-r1-09 The name comparison rule can reject contexts that do not share a DB
- **Defect:** REQ-005 compares names "`;` 앞까지, 대소문자 무시(H2 기본 동작)". It has no exception for the unnamed URL `jdbc:h2:mem:`, which H2 treats as a private DB per connection. The stated reason for ignoring case also looks wrong: to my knowledge H2 folds SQL identifiers to upper case by default, but looks up in-memory database names case-sensitively. I did not verify this against the H2 version in use.
- **Grounds:** `spec.md:39`; AC13 covers only "이름을 직접 정한 H2 DB" (`intent.md:95`).
- **Impact:** Two contexts with unnamed URLs, or with names that differ only in case, would fail to start although they share nothing. The effect is small today because the intent counts zero shared named DBs, but the rule rests on an unchecked premise.
- **Fix:** Exclude the empty name. Then either confirm the case behaviour with a two-connection check, or keep ignoring case and describe it as a deliberately stricter rule, not as H2's behaviour.
