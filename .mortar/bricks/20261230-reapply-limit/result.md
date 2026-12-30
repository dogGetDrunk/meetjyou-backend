# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 동행 신청을 직접 취소하면 30분 뒤부터 횟수 제한 없이 다시 신청 가능, 거절되면 3일 뒤부터 한 번만 더 가능, 두 번 거절되면 불가
- 막힌 이유 세 가지가 서로 다른 409 코드로 나감: `PARTY_JOIN_CANCELLED_COOLDOWN`, `PARTY_JOIN_REJECTED_COOLDOWN`, `PARTY_JOIN_REAPPLY_EXHAUSTED`
- 취소한 신청은 지우지 않고 `CANCELLED` 로 남기되 재신청 판단에서만 읽음. 목록, 개수, 상태, 승인, 거절에서는 없는 신청과 같음

## 변경 내용

- 판단 규칙: `ReapplicationRule.blockOf` 가 한 사람의 같은 동행 신청 이력 전체를 보고 거절 두 번, 거절 뒤 3일, 취소 뒤 30분 순서로 판단. 옛 `/parties` 와 새 `/posts` 신청 경로가 같은 서비스 메서드를 씀
- 취소: 행 삭제 대신 `CompanionApplication.cancel()`. 읽기 쿼리는 취소한 신청을 건너뜀(`findLatestNotCancelled`, `SHOWN_SENT` 등)
- 동시 요청: 취소에 진 승인과 거절은 404
- 문서: `docs/spec/feature-gap.md`, API 설명, 오류 문구, `.claude/rules/party.md`
- DB migration 없음(`status` 는 `VARCHAR(10)`, 값 제약 없음)
- 테스트 수(base와 비교, 없으면 0): 추가 51(수용 34, 구현자 17), 고침 약 13(이름만 바꾼 MySQL 테스트 3 포함), 합침 0, 삭제 0
- 잠긴 수용 테스트: 새 파일 3개에 34개, 기존 파일 2개에서 각 1개를 옛 24시간 규칙에서 3일 규칙으로 고침
- 구현 시작 뒤 바뀐 수용 테스트: 새 파일 3개(3차, 120자를 넘는 줄 나누기), `ReapplicationLimitAcceptanceTest` 와 `CancelledApplicationVisibilityAcceptanceTest`(4차, 전용 H2 사용), `CancelApplicationRaceDockerAcceptanceTest`(5차, 빠진 실행 설정. 6차, 거절이 먼저인 순서를 만드는 방법). 이전 판과 비교해 확인 내용이 바뀌지 않음을 확인
- 고친 기존 테스트와 이유
  - `ErrorCodeStatusTest`: 새 코드 두 개의 상태를 표에 더함
  - `CancelJoinRequestTest`: 행 삭제 대신 취소 상태를 확인
  - `RequestJoinPartyTest`, `CompletionAutoRejectIntegrationTest`, `ReapplicationTimeIntegrationTest`, `JoinRequestRouteAcceptanceTest`, `SentApplicationReadAcceptanceTest`: 24시간을 3일로
  - `ApproveJoinRequestTest`, `RejectJoinRequestTest`, `CompanionMemberLostUpdateIntegrationTest`, `PostPartySyncIntegrationTest`, `CompletionJoinRaceDockerTest`, `WithdrawalApproveRaceDockerTest`, `WithdrawalCompanionExitFreshReadDockerTest`: 저장소 메서드 이름과 이력 조회 변경에 맞춤
  - `CompanionApplicationTest`, `PostApplicationStatusTest`, `CompanionExitSeeder`: 취소 상태 추가

## 비평 결정

- 1회, 지적 2건 모두 수용(둘 다 문서와 계획 보완): MySQL 테스트를 CI에서 확인하는 단계 추가, 새 오류 문구와 경로별 API 설명을 계획에 적음

## 구현 후 검증

- 1회차(`e612b191`): `No defects found.`
- 2회차(`1af07369`): `No defects found.` 1회차 뒤 MySQL 테스트의 설정과 순서, 코드 주석, 규칙 문서가 바뀌어 다시 받음
- 두 번 모두 실행 실패 없음
- 수용 테스트 작성자 실행은 3차에서 6번 실패(보고서 형식 5번, 테스트를 바꾸지 않음 1번). 원인은 damiannlee/mortar#278

## gate 근거

- `20261230T111736Z-4513f277`(`1af07369`): 2026-12-30 20:17~20:26(504초), 테스트 2,765개를 새로 실행, 실패 0, 건너뜀 0. 남은 이유는 구현 검증뿐(종료 코드 2)
- `20261230T113630Z-703ca5ad`(`5fa1f8a7`): 2초, 통과(종료 코드 0). 코드가 같아 엔진이 위 실행의 통과를 재사용
- CI: `./gradlew build dockerTest` 통과(실행 52738560918, 17분 29초, 확인용 PR #433). 취소와 승인, 취소와 거절의 동시 요청 6개 상황이 실제 MySQL에서 돌았음. 통과한 테스트 이름은 로그에 없어, 직전 실행에서 같은 파일이 실행돼 실패한 것과 건너뛴 테스트가 있으면 빌드가 실패하는 설정으로 확인. 그 실행과 `1af07369` 의 차이는 `.claude/rules/party.md` 뿐
- 앞선 CI 실패 두 번: 실행 52729255858(MySQL 테스트의 실행 설정 누락), 52731698282(거절이 먼저인 순서를 만들 수 없는 방법). 둘 다 테스트 쪽 문제

## 요청

- 사람에게 넘어간 요청 0건
- 규칙 문서 요청 2건, 모두 `.claude/rules/party.md`, 결과 `done`
  - 재신청 판단 순서와 취소 처리(`rule-change`): 코드와 같고 승인된 범위가 이 문서를 지목함
  - 거절이 모집글 행의 공유 잠금을 요구함: MySQL 실험(CI 실행 52735702380)으로 확인한 사실로 바로잡음

## 핵심 결정과 기각한 대안

- 취소 시각을 남기려고 행을 `CANCELLED` 로 유지. 기각: 행을 지우고 취소 시각만 따로 저장(이력이 두 곳으로 갈림)
- 읽기 쿼리마다 취소를 건너뛰는 이름으로 바꿈. 기각: 옛 이름 유지(취소한 신청까지 읽는 호출이 다시 생김)
- 에이전트 결정: 취소와 동시에 들어온 승인이나 거절이 지면 404로 답함(앞서 거절된 신청이 있어도 같음) 지금 취소로 행이 지워졌을 때의 응답과 같고, 취소가 끝난 뒤 새로 들어온 요청만 AC20을 따름
- 에이전트 결정: 가장 최근 신청을 찾는 저장소 메서드를 취소 제외 이름(`findLatestNotCancelled`)으로 바꿈 옛 이름을 남기면 취소한 신청까지 읽는 호출이 다시 생길 수 있음
- 에이전트 결정: acceptance-tests-r1 Q1 `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/JoinRequestRouteAcceptanceTest.kt` (the case that re-applies 25 hours after a rejection, and its title) and `src/test/java/com/dogGetDrunk/meetjyou/acceptance/sentread/SentApplicationReadAcceptanceTest.kt` (the `DATEADD(HOUR, -25, status_changed_at)` update before a second application); move both past 3 days, for example 73 hours, and keep every other check; 두 파일의 존재와 옛 값의 위치를 체크아웃에서 확인함
- 에이전트 결정: 빈 뼈대 필요 없음 수용 테스트가 새 상태와 오류 코드를 문자열로만 써서 이름 없이도 컴파일되고, enum 값을 미리 넣으면 구현 일부가 끝난 셈이 됨
- 에이전트 결정: acceptance-tests-r3 repair (done, no longer applies): the only known problem is the line length. detekt (`MaxLineLength`, 120) fails the build before any test runs. Wrap every line longer than 120 characters and change nothing else, no check, value or case: `CancelApplicationRaceDockerAcceptanceTest.kt` lines 83, 177, 204; `CancelledApplicationVisibilityAcceptanceTest.kt` lines 115, 196, 219, 282, 285, 298, 304, 323, 350; `ReapplicationLimitAcceptanceTest.kt` lines 98, 143, 163, 340, 343, 354, 387, 446, 450, 466, 487. The whole report has exactly three `##` sections, in this order, checked against the engine's rules: (1) `## Technique tables` with at least one table; (2) `## Tests` with these three files, each as a path heading in backticks, its `Cases:` line and the whole file in one fenced block; `Cases:` lines: ReapplicationLimit `AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC14, AC15, AC18, AC22`, CancelledApplicationVisibility `AC9, AC10, AC11, AC12, AC13, AC17, AC20`, CancelApplicationRaceDocker `AC16, AC21`; (3) `## Questions` with `None.` alone. Leave out `## Earlier tests`: the two earlier files are right and the engine keeps them. Leave out Verdicts, Removed, Dependency proposal and every other `##` heading
- 사람 결정: 테스터를 고친 지침으로 한 번 더 돌리고, 그래도 실패하면 숨긴 수용 테스트를 열어 원인을 확인함 damiannlee, "그래"
- 에이전트 결정: 이의 X-1부터 X-8까지를 거둠 숨긴 테스트를 열어 보니 판정할 내용이 아니라 줄 길이 문제였고, 테스트가 맞는지에는 이견이 없음. 이의 표가 비면 보고서에 판정 섹션이 필요 없어 형식 오류도 줄어듦
- 에이전트 결정: 숨긴 수용 테스트를 2026-12-30에 읽기 전용으로 엶(사람 승인은 위 줄) 제품 코드는 연 뒤에 바꾸지 않았고, 이후 제품 코드를 바꾸면 `result.md` 에 그 이유를 적음
- 에이전트 결정: acceptance-tests-r4 repair (done, no longer applies): every H2 scenario passed; the only known problem is that `ReapplicationLimitAcceptanceTest.kt` and `CancelledApplicationVisibilityAcceptanceTest.kt` use the shared H2 database and leave rows that break the clean-up of later specs. In both files add `properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"]` to `@SpringBootTest` and `import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL`, exactly as `JoinRequestRouteAcceptanceTest.kt` does with the same profile and mock beans. Change nothing else, no check, value or case, and keep every line within 120 characters. The whole report has exactly three `##` sections, in this order: (1) `## Technique tables` with at least one table; (2) `## Tests` with these two files only, each as a path heading in backticks, its `Cases:` line and the whole file in one fenced block; `Cases:` lines: ReapplicationLimit `AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC14, AC15, AC18, AC22`, CancelledApplicationVisibility `AC9, AC10, AC11, AC12, AC13, AC17, AC20`; (3) `## Questions` with `None.` alone. Leave out every other `##` heading; the engine keeps the files the report does not write
- 에이전트 결정: 진단용 통합 테스트 `ReapplicationFlowIntegrationTest` 를 지움 수용 테스트가 실행되지 않던 동안 제품을 확인하려고 만든 것이고, 같은 상황을 이제 수용 테스트가 모두 확인함
- 에이전트 결정: acceptance-tests-r5 repair for X-9 (done, no longer applies): in `CancelApplicationRaceDockerAcceptanceTest.kt` make the class annotations the same as in `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionRouteRaceAcceptanceDockerTest.kt`: `@SpringBootTest(classes = [MeetjyouApplication::class], webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["spring.config.additional-location=file:./src/test/resources/", "spring.main.allow-bean-definition-overriding=true"])` over several lines, then `@ActiveProfiles("test")`, with the imports `com.dogGetDrunk.meetjyou.MeetjyouApplication` and `org.springframework.test.context.ActiveProfiles`. Change nothing else, no check, value, case or dynamic property, and keep every line within 120 characters. The whole report has exactly four `##` sections, in this order: (1) `## Verdicts` with the one heading `### X-9 test-defect` (or another verdict if you judge so) and the reason below it; (2) `## Technique tables` with at least one table; (3) `## Tests` with this one file only: its path heading in backticks, `Cases: AC16, AC21` and the whole file in one fenced block; (4) `## Questions` with `None.` alone. Leave out every other `##` heading; the engine keeps the files the report does not write
- 에이전트 결정: acceptance-tests-r6 repair for X-10 (done, no longer applies): change only `raceRejectWinsOverCancel` (and a small private helper or constant it needs); keep every assertion, value, case and the other races as they are. Let the reject own the post's shared lock before the cancel starts: (1) a holder connection from `mysql.rootConnection()` with autoCommit off (REPEATABLE READ) takes the gap where the new index entry goes: `SELECT id FROM companion_application FORCE INDEX (idx_companion_application_post_status) WHERE post_id = ? AND status = 'REJECTED' FOR UPDATE`, which may return no row; (2) submit the reject; its UPDATE passes the foreign key check (shared lock on the post row) and then waits for the gap: `awaitLockWaits(TABLE_APPLICATION, 1)`; (3) submit the cancel; it waits for the post row: `awaitLockWaits(TABLE_POST, 1)`; (4) roll the holder back; the reject commits with 204, then the cancel sees REJECTED and answers 409. Use a pool of two threads, close the holder and shut the pool down in `finally` as the other races do. Keep every line within 120 characters and use constants for repeated strings. The whole report has exactly four `##` sections, in this order: (1) `## Verdicts` with the one heading `### X-10 test-defect` (or another verdict if you judge so) and the reason below it; (2) `## Technique tables` with at least one table; (3) `## Tests` with this one file only: its path heading in backticks, `Cases: AC16, AC21` and the whole file in one fenced block; (4) `## Questions` with `None.` alone. Leave out every other `##` heading; the engine keeps the files the report does not write
- 에이전트 결정: 거절과 취소가 겹쳐 서로 기다리면 MySQL이 한쪽을 되돌리고 409 `CONCURRENT_REQUEST_CONFLICT` 로 답하는 것은 그대로 둠 상태 변경이 모집글 행의 공유 잠금을 요구해 생기며 이번 변경 전부터 같은 인덱스와 순서였음. 한쪽만 적용되므로 AC21을 만족하고, 드문 겹침은 잠금 순서를 바꾸지 않는다는 프로젝트 규칙(`CLAUDE.md` 의 Concurrency bugs)을 따름
- 에이전트 결정: 거절이 모집글과 잠금 순환을 만들지 않는다는 주석과 `party.md` 설명을 바로잡음 MySQL 실험에서 상태 변경이 모집글 행의 잠금을 기다렸음. 동작은 바꾸지 않음

## 미션 기준 결과

- 미션 20261230-reapply-limit-mission v1
- G1 (전체): 확인됨. 취소 뒤 29분 50초 거절, 30분 1초 허용, 세 번 되풀이를 수용 테스트로 실행
- G2 (전체): 확인됨. 거절 뒤 3일 직전 거절, 3일 1초 허용을 수용 테스트로 실행
- G3 (전체): 확인됨. 두 번 거절되면 거절, 취소는 기회로 세지 않음을 수용 테스트로 실행. 취소와 거절이 겹쳐도 한쪽만 적용됨을 MySQL에서 실행
- G4 (전체): 확인됨. 세 코드를 두 신청 경로에서 실행
- G5 (전체): 확인됨. 목록, 개수, 상태, 승인, 거절, 완료, 삭제에서 취소한 신청이 없는 것과 같음을 실행
- G6 (전체): 확인 대기. 문서와 문구는 바뀌었고 사람이 읽고 판단할 차례
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16, AC17, AC18, AC20, AC21, AC22
- 확인되지 않은 사례: AC19 (문서와 오류 문구를 사람이 읽고 확인하는 기준, 답을 기다림)

## 남은 후속 작업

- 되돌릴 때: 옛 코드는 `CANCELLED` 를 읽지 못하므로 먼저 `delete from companion_application where status = 'CANCELLED'` 실행
- 거절과 취소(또는 승인)가 거의 동시에 들어오면 MySQL이 한쪽을 되돌리고 409 `CONCURRENT_REQUEST_CONFLICT` 로 답할 수 있음. 이번 변경 전부터 같았고, 운영 알림에서 자주 보이면 거절도 모집글을 먼저 잠그게 바꿈
- `JoinRequestRouteAcceptanceTest` 의 제목 하나가 "24시간 안 재신청은 409"로 남음. 3일 규칙에서도 참이라 그대로 둠
- 게이트 경고: `the tests took 502.0s, 3.7 times the reference of 136.4s`. 같은 시각에 다른 테스트가 함께 돌았는지는 확인하지 않음
- 게이트 경고: `existing tests changed outside the acceptance folder`(위 "고친 기존 테스트" 목록), `acceptance tests changed after the implementation started`(3차부터 6차까지)
- 구현 전 빨간불 검사는 종료 코드로만 판정돼, 그때 테스트가 실제로 실행됐는지는 알 수 없음(damiannlee/mortar#278)
