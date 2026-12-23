### V-r1-01 AC5 is not met by the recorded final run, and its one failure is outside the allowed exception
- **Kind:** acceptance criterion not met.
- **Grounds:**
  - `analysis/results.md:8` records the final full run (commit `dc22ec0`, committed settings only) as `2019/1`, with a maximum cache size of 8.
  - `analysis/results.md:13` names the failure as `CompanionDeleteAcceptanceTest` AC12 (notification counts expected `[3, 1, 0]`, actual `[3, 2, 0]`). It calls this "이번 변경과 무관한 기존 경합".
  - The gate run at `analysis/results.md:9` passed 2020/0, but its contexts, cache size and GC columns all read "기록 안 함". It cannot replace the final run as AC5 or AC6 evidence.
- **Decision broken:**
  - AC5 (`intent.md:87`): "캐시 크기 8 이하, 실패 0. 실패가 #402의 채팅 테스트뿐이면 1회 재실행하고 결과에 적음". The failing test is not the #402 chat test (`ChatStompFrameGuardIntegrationTest`, `intent.md:74`).
  - REQ-002 (`spec.md:17`) requires the cache size, GC and out-of-memory figures from the final full run.
  - `decisions.md` has no human decision that widens the exception to this test.
- **Impact:** No single recorded run shows zero failures together with a cache size of 8 or less. Accepting this run would extend the approved exception to a second flaky test without a human decision. The "unrelated existing race" explanation is stated without a supporting run or issue link.

### V-r1-02 No run record exists for the Kover and PIT checks of AC10 and AC12
- **Kind:** acceptance criterion not met (no evidence), and accepted critique items C-r1-04 and C-r1-05 not carried out in the record.
- **Grounds:**
  - `spec.md:29` says REQ-003 has no automated test and is confirmed by "실행 기록으로 확인".
  - `analysis/results.md` lists only full `test` runs and one gate run. It has no Kover run, no PIT run and no `-PtestContextCacheMax=2` run.
  - No file in the brick folder holds a `MEASUREMENT_H2_RESET_*` output line, a PIT baseline result or a Kover `maxSize = 32` line. `result.md` is still the empty template.
- **Decision broken:**
  - AC10 (`intent.md:92`): cap 32, real DB names in the reset log, at least one table emptied, no reset failure.
  - AC12 (`intent.md:94`): zero failures in the mutation-free PIT baseline, and the same reset record as AC10.
  - C-r1-04 (`decisions.md:11`): "상한 2인 Kover 실행으로도 확인".
  - C-r1-05 (`decisions.md:12`): "상한 32와 PIT 기준 실행 실패 0을 수용 기준과 증거에 더함".
- **Impact:** The diff rewrites the measurement cap override and what turns the H2 reset on. From reading the code both look as specified, but nothing recorded shows they work in a measurement JVM. A reset that never runs, or a cap of 8 inherited from the `test` task, would go unnoticed.

### V-r1-03 Comments still describe the shared H2 database that this change removed
- **Kind:** requirement partly implemented (REQ-003, comment clean-up).
- **Grounds:**
  - `src/measurement/kotlin/com/dogGetDrunk/meetjyou/measurement/MeasurementContextRegistry.kt:85-86`, the KDoc of `h2DataSources()`: "Test classes that need their own database (`spring.datasource.url`) keep it apart from the shared one, so emptying the shared database alone leaves their rows behind."
  - `src/test/java/com/dogGetDrunk/meetjyou/version/AppVersionCacheCommitTest.kt:106`: "so this context's create-drop schema never touches the shared testdb."
  - The diff touches neither file. `application-test.yml:16` now gives each context a `${random.uuid}` database, so there is no shared database or `testdb`.
- **Decision broken:** REQ-003 (`spec.md:26`): "사라진 전제를 말하는 주석(공유 DB, 상한 없음, 31개)을 고침". The intent scope (`intent.md:68`) also says "측정용 H2 초기화 코드와 주석을 새 DB 이름 방식에 맞춤".
- **Impact:** `h2DataSources()` is now the only source of databases to reset, yet its documentation presents it as an addition to a shared-database reset that no longer exists. The second comment gives a false reason for naming an H2 database, which contradicts the new `CLAUDE.md` rule against doing so. No runtime effect.
