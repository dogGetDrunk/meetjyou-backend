# CI 이력 (2026-11-07 ~ 2026-12-14, `ci.yml` 최근 200회, 2026-12-17 수집)

- 수집: `gh api repos/dogGetDrunk/meetjyou-backend/actions/workflows/ci.yml/runs?per_page=100&page=1|2`, 실패 로그는 `gh run view <id> --log-failed`(재실행 성공은 `--attempt 1`)
- 소요 시간(성공 실행, `run_started_at` ~ `updated_at`): PR 105회 중앙값 8.6분, p90 10.3분 / merge queue 35회 중앙값 9.1분, p90 12.7분 / main push 48회 중앙값 7.9분, p90 9.6분
- 결과: 성공 188, 실패 12, 재실행(attempt 2) 뒤 성공 3. 이전 브릭 수집(12-09까지) 이후 실패는 아래 49227775540 하나

## 실패와 재실행 분류

| 실행 | 이벤트 | 날짜 | 실패 위치 | 분류 | 근거 |
|---|---|---|---|---|---|
| 42367967382 (1차) | PR | 11-07 | BroadcastConcurrencyDockerTest 동시 재발송 | 불안정(확정) | 같은 커밋 재실행 성공. 이번 수집의 최근 200회 창 밖이라 집계에서 빠짐 |
| 42649167679 | PR | 11-09 | PlaceImportApiIntegrationTest 적재 중 재시작 409 | 미확인 | PR 실패, 같은 코드의 재실행 기록 없음 |
| 42812719208 | main push | 11-10 | ChatAccessRevocationIntegrationTest MEMBER_BANNED/LEFT 닫힘 코드 | 불안정(확정) | merge queue에서 통과한 같은 코드가 main push에서 실패 |
| 46869848496 | PR | 12-02 | compileDockerTestKotlin | 실제 결함 | 컴파일 오류 |
| 46881916277 | PR | 12-02 | ChatAccessRevocationIntegrationTest MEMBER_LEFT, 롤백 시 세션 유지 | 불안정 의심 | 11-10 main에서 불안정이 확정된 같은 테스트 |
| 46903366186 (1차) | PR | 12-02 | ChatStompFrameGuardIntegrationTest AT-005-2 | 불안정(확정) | 같은 커밋 재실행 성공 |
| 47004768007 | main push | 12-03 | ChatStompFrameGuardIntegrationTest AT-005-2 | 불안정(확정) | merge queue 통과 코드가 main push에서 실패 |
| 47478877245 | PR | 12-05 | SharedMySqlDockerTest, PreferenceSeedDockerTest 등 dockerTest 다수 | 미확인 | 공유 MySQL 컨테이너 도입 PR 자체의 실패 |
| 47479806350 | merge queue | 12-05 | dockerTest: Flyway 연결 끊김(SQLNonTransientConnectionException), 동시성 DockerTest 컨텍스트 실패 | 불안정(확정) | PR 검사를 통과한 코드가 queue에서 실패 |
| 47545052249 (1차) | PR | 12-05 | ChatStompFrameGuardIntegrationTest AT-004-1 | 불안정(확정) | 같은 커밋 재실행 성공 |
| 47592285212 | PR | 12-06 | EntityColumnWidthDockerTest | 실제 결함 추정 | 그 PR이 추가한 검사(H2 칼럼 폭 맞춤) |
| 47623081839 | merge queue | 12-06 | ChatStompFrameGuardIntegrationTest AT-005-3 | 불안정(확정) | PR 검사를 통과한 코드가 queue에서 실패 |
| 47624864170 | merge queue | 12-06 | ChatStompFrameGuardIntegrationTest AT-005-3 | 불안정(확정) | 같은 날 두 번째 queue 실패 |
| 47692064968 (1차) | PR | 12-06 | ChatStompFrameGuardIntegrationTest AT-005-3 | 불안정(확정) | 같은 커밋 재실행 성공 |
| 47834084016 | PR | 12-07 | compileDockerTestKotlin | 실제 결함 | 컴파일 오류 |
| 49227775540 | PR | 12-14 | RefreshTokenRotationConcurrencyDockerTest 등 dockerTest: Flyway 연결 실패(SQLNonTransientConnectionException) | 실제 결함(테스트 환경) | 다음 커밋 `24ddd45` 가 그 PR이 추가한 `PlanSnapshotSizeDockerTest` 의 커넥션 풀을 2로 줄인 뒤 통과: 새 테스트가 공유 MySQL 연결을 다 써서 다른 스펙이 연결을 못 얻음 |

- 불안정 확정 8회(200회 중 4.0%): ChatStompFrameGuardIntegrationTest 6회(AT-005-2 2, AT-005-3 3, AT-004-1 1), ChatAccessRevocationIntegrationTest 1회(+의심 1), dockerTest MySQL 연결 1회
- 불안정 테스트로 실패한 실행 모두 같은 단계(`./gradlew build dockerTest`)에서 재시도 없이 전체 실패. 재시도, 격리(quarantine), 불안정 테스트 표시 장치 없음(`ci.yml`, `build.gradle.kts`)
- 로그 잡음: 테스트 컨텍스트 종료 뒤 `NotificationDispatcher` 스케줄 작업이 사라진 H2 DB를 조회해 `Table "NOTIFICATION_OUTBOX" not found` ERROR가 반복 출력됨(12-06 실패 로그 2건에서 확인)
