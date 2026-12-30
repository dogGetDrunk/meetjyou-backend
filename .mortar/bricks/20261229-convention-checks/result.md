# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 정리 대상이던 컨벤션 위반을 고치고, 같은 위반이 다시 들어오면 빌드가 실패하는 검사 네 가지를 더함: 칼럼 길이, 유니크 제약 이름, 한국어 주석, 반복문 안 리포지토리 호출
- 새 규칙에는 막는 검사 이름을 적고, 없으면 자동 검사 없음이라고 적는 규칙을 `CLAUDE.md` 에 더함

## 변경 내용

- 엔티티 8칸의 길이와 유니크 제약 4개의 이름을 MySQL과 맞춤. H2 테스트도 운영과 같은 길이와 중복을 거절함
- 가입, 프로필 수정, 모집글의 동행 조건은 선호를 한 번에 읽고 한 번에 지움. 없는 선호가 섞이면 저장하거나 지우기 전에 지금과 같은 오류로 실패함
- 가입, 소셜 로그인, 개발용 로그인 로그에서 이메일과 토큰 조각을 뺌
- 널 검사 3곳을 프로젝트 형식으로 바꿈(오류 코드는 그대로)
- 한국어 주석을 영어로 바꾸고, 사실과 다른 주석 2곳을 지금 동작에 맞춤
- 모집글 목록용 변환 함수에 단건용과 다른 이름을 붙임. 검사가 이름으로 함수를 따라가기 때문
- 테스트 수(base와 비교, `Then` 하나를 한 개로 셈): 추가 113(잠긴 수용 테스트 89, 직접 쓴 테스트 24), 고침 62(파일이 함께 쓰는 준비 코드나 데이터가 바뀐 테스트를 모두 셈), 합침 5, 삭제 0
- 합친 5개는 `UserServiceTest` 의 종류별 선호 저장 테스트. 한 번에 저장하는 테스트 2개가 정상 저장, 없는 선호일 때 저장하지 않음, 기존 값을 지우지 않음을 이어서 확인함
- 구현 뒤 바뀐 수용 테스트: 3라운드에 `AuthPrivacyLogAcceptanceTest`, `PreferenceBatchAcceptanceTest`. 구현 확인에서 테스트 쪽 문제로 판정돼(AC6, AC7, AC12) 테스트 작성 세션이 고침

## 비평 결정

- 9건 모두 수용(결함 4, 보완 5). 이유는 `decisions.md`

## 구현 후 검증

- 1라운드(924d0428): 1건 수용. `CLAUDE.md` 가 유니크 제약 검사의 범위를 좁게 적은 것을 고침
- 2라운드(1d02b090): 닫힘. No defects found.
- 실행 실패와 재시도: 테스트 작성 실행이 보고서 형식 오류로 3번 실패해 작성 모델을 바꿈(사람 승인). 검증 실행 실패는 없음

## gate 근거

- 마지막 gate: 20261230T060306Z-47e11fc7, 2026-12-30 06:03 UTC, 12.4초, 커밋 449e7230, 통과. 같은 코드의 결과를 Gradle 캐시에서 가져와 짧음
- 앞선 gate: 20261230T055729Z-c71b0774, 05:57 UTC, 20.9초, 커밋 924d0428, 테스트 통과(검증 전이라 종료 코드 2)
- `mortar gate --acceptance`: 수용 테스트를 넣은 전체 테스트 통과
- MySQL 테스트(`dockerTest`) 전체: 이 세션에서 돌릴 수 없어, 같은 코드로 확인용 PR #428의 CI에서 실행해 통과

### 고친 위반을 되돌려 본 결과 (AC14)

| 되돌린 것 | 실패한 검사 | 출력 |
|---|---|---|
| 모집글 동행 조건을 종류별로 조회 | `ConventionTest` 반복문 검사 | `expected:<[]> but was:<["src/main/java/com/dogGetDrunk/meetjyou/post/PostService.kt:435"]>` |
| 한국어 주석 한 줄 | `ConventionTest` 주석 검사 | `was:<["src/main/java/com/dogGetDrunk/meetjyou/user/AccountExitService.kt:15"]>` |
| 앱 버전 유니크 제약의 이름 | `ConventionTest` 제약 이름 검사 2개 | `was:<["AppVersion"]>`, `was:<["uk_version_platform"]>` |
| 앱 버전 칼럼의 길이 | `EntityColumnWidthDockerTest` | `길이가 정해진 문자열 칼럼의 폭이 MySQL과 같다 FAILED`, `AssertionFailedError at EntityColumnWidthDockerTest.kt:65` |

- 앞의 셋은 별도 복사본에서 실행. 칼럼 길이는 MySQL이 필요해 머지하지 않는 확인용 PR #428의 CI에서 실행

## 미션 기준 결과

- 미션 20261229-security-perf-convention-mission v2
- G13 (convention-checks): 확인됨. 수용 테스트와 MySQL 테스트 통과, 검사마다 고친 위반을 되돌리면 실패함(위 표)
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14
- 확인되지 않은 사례: 없음

## 핵심 결정과 기각한 대안

- 에이전트 결정: 제약 이름을 읽는 `violatedConstraintName()` 이 H2 모양도 알아보게 함. AC3이 H2에서 지금 오류 코드로 바뀌는 것을 요구하고, 이 이름이 있어야 경합 처리를 H2 테스트로 재현할 수 있음. MySQL에서 읽는 이름은 그대로임
- 사람 결정: acceptance-tests-r2 작성자를 `--designer agy` 표기로 claude-opus-5-6 에 맡김 (agy/gemini-helium 실행 3회가 보고서 형식 위반으로 실패) 사용자, "테스트 작성 모델을 claude-opus-5-6으로 바꿔 다시 돌리고, 통과하면 머지까지 이어 가"
- 에이전트 결정: 반복문 검사 예외에 `NotificationDispatcher.dispatchBatch` 추가. 장애가 시작될 때 알림 한 번을 위해서만 대기 건수를 세고(`.claude/rules/notification.md` 의 "Push service outage and validity"), 그때 남은 줄을 비워 반복도 끝남
- 에이전트 결정: 숨긴 테스트를 고치는 실행(AC6, AC7, AC12)도 `--designer agy` 표기로 claude-opus-5-6 에 맡김. 사용자가 이미 승인한 작성 모델 변경을 그대로 따름

## 남은 후속 작업

- 사람에게 넘긴 요청: 0건
- mortar 결함: 이의로 바뀌는 공용 도우미 때문에 구현 전 확인이 막힘. https://github.com/damiannlee/mortar/issues/272
- 반복문 검사는 다른 파일을 거친 호출과 메서드 참조를 못 잡음(`CLAUDE.md` 에 적음)
- `EntityColumnWidthDockerTest` 의 길이 없는 타입 목록에 `tinytext` 가 없음. 지금 마이그레이션에는 `tinytext` 칼럼이 없고, 쓰게 되면 분류를 정해야 함
- `UserServiceTest` 의 한 번에 저장하는 정상 경로 테스트가 `runCatching` 으로 감싸져 있어 저장 뒤의 예외를 숨길 수 있음. 실제 경로는 `PreferenceBatchAcceptanceTest` 가 확인함
- gate 경고:
  - warning: acceptance tests changed after the implementation started (acceptance-tests-r3.md, a new round): src/test/java/com/dogGetDrunk/meetjyou/acceptance/AuthPrivacyLogAcceptanceTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/PreferenceBatchAcceptanceTest.kt
  - warning: existing tests changed outside the acceptance folder: `src/dockerTest/java/com/dogGetDrunk/meetjyou/common/UniqueConstraintConflictsDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/schema/EntityColumnWidthDockerTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatParticipantEntryIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatPushRecipientIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatStompQueryCountIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/exception/SortParameterIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/companion/CompanionMemberLostUpdateIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/companion/PartyPostLostUpdateIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/companion/ReapplicationTimeIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/companion/UpdatePartyNameIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/convention/ConventionTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/place/PlaceSearchServicePathTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/PostIdempotencyIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/PostPartySyncIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/UpdatePostCompPreferenceIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/LoadTestTokenServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/UserServiceTest.kt` (modified); name each in result.md and tell the human why it changed
