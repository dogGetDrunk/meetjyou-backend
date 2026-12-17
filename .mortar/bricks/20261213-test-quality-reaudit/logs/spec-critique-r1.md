### C-r1-01 Sharing one MySQL server across PIT minions breaks the lock-wait polls in dockerTests

- **Defect:** REQ-004 (spec.md:65) has all measurement minions share one MySQL server. Up to 4 run at once (spec.md:97). Several dockerTests detect "the other transaction is now blocked" by polling the server-wide `performance_schema.data_lock_waits`. Grounds: CLAUDE.md Testing rule, and user.md for `UserUniqueRaceDockerTest`. With one shared server, that view also shows lock waits from other minions' tests in other schemas. The spec never checks or requires that these polls filter by `OBJECT_SCHEMA` or by the spec's own thread ids.
- **Impact:** A poll can succeed on someone else's wait, so a race test proceeds before its own interleaving exists. The test then passes or fails depending on what another JVM is doing. That is the cross-test state contamination the brick exists to remove. It happens only under parallel measurement, so the normal `./gradlew dockerTest` gate never shows it. The VOID_METHOD_CALLS control rehearsal catches it only by chance.
- **Suggested fix:** Add a step to REQ-004 or REQ-005: list every dockerTest that reads `performance_schema` or other server-global state, and confirm each is scoped to its own schema or connection. If one is not, the main designer chooses how to handle it (scope the poll in support code, or give such specs a dedicated server). Add that list to the SC6 "support code changed for measurement" section.

### C-r1-02 dockerTest DB lifecycle contradicts itself for companion-held DBs and migration specs

- **Defect 1:** REQ-004 (spec.md:67) and REQ-005 (spec.md:80) drop "the DB that class created" when a test class ends. REQ-005 (spec.md:79) says `ChatPushOutboxDockerTest`'s companion DB is "reused on repeated runs" and gets fixed by resetting it at class start. PIT re-runs the same class many times in one minion JVM, and the companion object survives between runs. After the first run drops the DB, the second run holds a reference to a dropped database. The reset has nothing to reset, and the test fails with an unknown-database error.
- **Defect 2:** For specs that start from an empty DB (`PlaceDb(target)`, migration-validation specs), the reset "empties every table" (spec.md:79). Emptied tables are not an empty DB: the schema and `flyway_schema_history` stay. On the next run, Flyway-to-target finds an already-migrated history, or the CREATE statements collide. The run then differs from the first. `PartyApplicationMigrationDockerTest` exercises a migration rerun after partial failure (party.md) and is exactly the case that breaks.
- **Defect 3:** The spec never says how the listener knows which DBs a class created or uses. `SharedMySql` hands out DBs from companion objects, not per class.
- **Impact:** These are new repeated-run failures in the measurement path only. They show up as killed controls or timeouts and trigger the redefine-and-rerun loop that SC13 forbids.
- **Suggested fix:** Define who owns a DB (class or companion lifetime), when it is dropped, and how class-to-DB tracking works. For empty-start specs, reset means dropping and recreating the schema, not truncating. Add a rehearsal check that runs each such spec twice in one JVM.

### C-r1-03 Template DB creation is not crash-safe, and PIT kills minions mid-run

- **Defect:** REQ-004 (spec.md:62) builds the template under its final content-hash name, serialized only by `GET_LOCK`. Later callers reuse it if it exists. PIT kills minion JVMs on timeout, and a full Flyway run took 3.5 to 10.6 s (intent P2). If the minion building the template dies mid-migration, its connection closes and the lock is released. The next JVM then finds a half-migrated template under the right name and clones it for every later spec on the shared server.
- **Impact:** Every dockerTest after that point runs on a wrong schema. Results are silently corrupted, or the whole dockerTest measurement fails and must be redone, which is the intent's "must not happen" case.
- **Suggested fix:** Build under a temporary name and rename or mark it complete only after Flyway succeeds. Alternatively, have reuse check a completion marker or the last `flyway_schema_history` row against the expected version, and rebuild otherwise. Add a test case to `SharedMySqlTemplateDockerTest`.

### C-r1-04 Runs designed to exceed thresholds collide with the abort and allowlist rules, and the "reset off" switch is undefined

- **Defect 1:** REQ-006 step 3 (spec.md:96) runs `auth` with reset off, expecting more killed controls. The same section (spec.md:99) treats any threshold breach in steps 2 to 5 as "analyze, change the definition, rerun". REQ-007's streaming early stop would also cut the run short, which truncates the very count SC5 compares.
- **Defect 2:** REQ-011 (spec.md:148) runs with `-PtestContextCacheMax=8` to list the tests that break. REQ-005 (spec.md:81-82) and spec.md:153 make any failure outside the allowlist exit the script non-zero.
- **Defect 3:** `ignoreFailures` is defined only for the `-Pkover` test task (spec.md:51). The REQ-011 baseline runs, including the SC5a run *without* measurement settings (spec.md:150), have no defined way to survive a #375 flake. The intent (line 40) requires that for SC5 and SC5a diagnostic runs too.
- **Defect 4:** No property or interface switches the reset off. The "확정 인터페이스" section (spec.md:186) lists none, and the `test` reset is on whenever `h2ResetUrl` is set.
- **Suggested fix:** Mark these as expected-violation diagnostic runs that are excluded from early stop, gate verdicts and the allowlist abort. Their failures are recorded as data. Define the reset-off property and how every diagnostic run tolerates failures. Add those to the interface section and the REQ-009 unittest cases.

### C-r1-05 The fingerprint misses parts of the measurement definition, so the SC13 count can't be checked mechanically

- **Defect:** The fingerprint (spec.md:22-23) covers four things: the "measurement block" of `build.gradle.kts`, `src/test/.../support/Measurement*`, `src/dockerTest/.../support/`, and `measurement.env`. It leaves out:
  - Shared test support code and resources in `src/test` (DB and context setup, `application-test.yml`). The intent's definition includes "테스트 공용 지원 코드" for both source sets.
  - The `META-INF` registration files.
  - dockerTest spec files that REQ-004 edits outside `support/` (spec.md:64, 66).
  - `-P` properties passed on the command line (`pitestMutators`, `pitestUnitSize`, heap) unless they always come from `measurement.env`.
  - `stream_filter.py` and the threshold values that decide early stop.
  - A "block" inside `build.gradle.kts` has no defined boundary to hash.
- **Impact:** A post-gate change to any of these leaves the fingerprint unchanged. REQ-007's guard and the `runs.tsv` count (spec.md:109, 112) then report 0 redefinitions when SC13 is actually broken.
- **Suggested fix:** Hash the whole `build.gradle.kts` plus every file the measurement can load: both support trees, test resources, the edited spec files, `analysis/*.sh`, `stream_filter.py`, `measurement.env` and `gate-thresholds.md`. Also record the effective `-P` and `-D` values from the run itself.

### C-r1-06 Streaming early stop has no defined denominator, and the MEMORY_ERROR threshold has no floor

- **Defect 1:** The early stop "fires the moment a threshold is exceeded" while output streams (spec.md:110). Two of the three thresholds are percentages of a package total: TIMED_OUT ≤ 5% of mutations, MEMORY_ERROR ≤ 1% of mutations (spec.md:90-91). The spec never says where the total comes from mid-run, whether from PIT's unit or mutation count log line, the rehearsal count, or something else. The control threshold has the same gap.
- **Defect 2:** The control threshold has a floor, `max(1, 1%)`, but MEMORY_ERROR does not. In any package under 100 mutations, a single MEMORY_ERROR aborts it. The previous final definition had exactly one MEMORY_ERROR in `image` (intent line 38).
- **Impact:** A false abort means a rerun. Only one same-fingerprint rerun is allowed, and fixing the definition breaks SC13. A never-firing abort means the gate doesn't protect anything.
- **Suggested fix:** Define the denominator source and when it becomes known. The main designer decides whether MEMORY_ERROR also gets a floor. Add the boundary cases to the REQ-009 unittest.

### C-r1-07 The log filter throws away lines that acceptance criteria rely on

- **Defect:** REQ-008 (spec.md:121) keeps only skipped, failure-reason, result and error lines. Three acceptance checks read other lines from that output:
  - REQ-004 (spec.md:68) needs "`Creating container` 0 times in the measurement log".
  - REQ-006 step 4 (spec.md:97) needs a log showing 4 minion JVMs running at once.
  - REQ-011 and SC5 (spec.md:147) count contexts from Spring's test context cache statistics log.
- **Impact:** Once the filter drops them, these criteria can't be verified. Getting the evidence then needs a rerun with full logging, the exact cost this brick is meant to avoid.
- **Suggested fix:** Add these line patterns (Testcontainers container creation, minion start and exit, context cache stats) to the `stream_filter.py` keep-list and to its unittest cases.

### C-r1-08 Timeout calibration skips a known template-incompatible migration spec, and the sample can skip them entirely

- **Defect 1:** The intent (line 88, rebuttal 2) requires calibrating both the slowest package and the packages holding migration specs that can't use the template. The spec picks `place` and `user` (spec.md:97). The project rules name `PartyApplicationMigrationDockerTest` (party.md, the V56 split migration and its rerun) as such a spec, and it lives in `party`.
- **Defect 2:** The calibration runs "some" mutants via target classes (spec.md:97), with no rule for choosing them. PIT runs only the tests that cover the mutated code. Unless the chosen classes are covered by the migration specs, those specs never run during calibration.
- **Suggested fix:** List every package containing a spec that uses `PlaceDb(target)` or empty-DB migration validation, include each in step 4, and require the sampled target classes to be ones those specs cover. Record which specs actually ran.

### C-r1-09 SC9's diff rule versus edits to individual dockerTest spec files needs a human decision

- **Defect:** SC9 (intent line 118) says the only test sources that change are "support code" plus two lines in `LineReferenceConventionTest`. REQ-004 edits individual spec files: the DB-acquisition line, removing Flyway calls (spec.md:64), and moving three specs off their own containers (spec.md:66). The intent allows support-code changes as long as assertions and cases stay. Whether these per-spec edits count as "support code" under SC9 is an interpretation of a success criterion. decisions.md (line 14) says such interpretations go to a human before deciding.
- **Suggested fix:** Ask the human. Record the decision and the exact diff rule the verifier will apply, for example an allowlist of changed spec files and the kinds of lines allowed to change.

### C-r1-10 The template comparison test leaves out parts of the schema the clone must preserve

- **Defect:** `SharedMySqlTemplateDockerTest` (spec.md:72) compares tables, columns (with generated expressions), indexes, foreign keys and row counts. It does not compare:
  - CHECK constraints (`chk_<table>_single_place`, `chk_user_withdrawn_at`; place.md and user.md), which `information_schema.STATISTICS` and `COLUMNS` don't show.
  - The FULLTEXT `WITH PARSER ngram` clause (place.md search rules), which the index listing doesn't show.
  - Table options (charset, collation, engine).
- **Impact:** A clone missing a CHECK or the ngram parser passes this test. place.md says H2 has no CHECK, so only MySQL catches it. A broken clone could still pass the other dockerTests by accident, which is the failure the spec says this test exists to stop.
- **Suggested fix:** Also compare `information_schema.CHECK_CONSTRAINTS` and `TABLE_CONSTRAINTS`, table options, and the normalized `SHOW CREATE TABLE` text with `AUTO_INCREMENT` stripped.

### C-r1-11 Docker cleanup doesn't cover the anonymous volume or abnormal exits

- **Defect:** The measurement MySQL is started with `docker run` and removed by the script (spec.md:65, 123), with Ryuk off. The MySQL image declares a data volume, so a plain `docker rm` leaves an anonymous volume. The spec also never says cleanup runs when the script exits abnormally. REQ-007's early stop and REQ-008's `disk_watch` stop are both designed to kill runs mid-way.
- **Impact:** This breaks SC14 ("no Docker DB or container left after measurement") and adds to the Docker disk growth `disk.tsv` measures.
- **Suggested fix:** Use `--rm` or `docker rm -v`, or a tmpfs data directory, plus an exit/signal trap that removes the container. Add a final check (`docker ps -a`, `docker volume ls`) to REQ-008's acceptance criteria.

### C-r1-12 The gate's timeout threshold equals the hard SC13a cap, so passing the gate doesn't predict passing the main run

- **Defect:** The gate uses TIMED_OUT ≤ 5% (spec.md:90), the same value as the SC13a cap and the main-run abort. Gate evidence comes from a lighter load: the VOID_METHOD_CALLS rehearsal runs about 40% of the mutants (intent P1), and DEFAULTS calibration covers a sample of 2 packages. Any package that passes the gate near 5% can cross 5% under the full DEFAULTS load. After the gate, the only remedies are one same-fingerprint rerun, which will likely cross again, or a definition change, which breaks SC13.
- **Impact:** The gate doesn't do its stated job of preventing experiments that turn void through timeouts (intent line 45).
- **Suggested fix:** Main designer's choice. Either set a gate margin below the SC13a cap, or give a reason why rehearsal timeouts bound main-run timeouts.

### C-r1-13 REQ-005's "same time as normal dockerTest" criterion can't be verified

- **Defect:** REQ-005 (spec.md:82) requires that without the measurement property, normal `dockerTest` gives "the same result *and time*". No measurement, run count or tolerance is defined. dockerTest wall time varies between runs, and REQ-004 changes it on purpose through the template.
- **Suggested fix:** Replace "time" with a checkable no-op condition, such as the listener doing no DB or bean work when the property is absent, covered by a test or log assertion. Or define how timing is compared and the tolerance.
