# 결과

## 결과 요약

- 전체 테스트가 메모리 부족과 로컬 포트 충돌로 멈추거나 실패하지 않게 됨
- 전체 GC 뒤 남는 메모리: 630MB에서 최대 352MB(기준 512MB). 동시에 살아 있는 Spring 테스트 환경: 최대 32개에서 8개
- 다른 프로그램이 포트를 쥐고 있던 상황을 직접 만들어 재현했고(Apple 로그인 테스트 7개 중 7개 실패), 수정 뒤에는 그 포트를 잡는 것 자체가 거절됨
- 대가: 전체 테스트 14분 23초에서 17분 8초(각각 단독으로 1회). 컨텍스트를 10개 더 만드는 비용과 새 테스트 23개 포함
- 운영 코드와 운영 설정은 바뀌지 않음

## 변경 내용

- `src/test/resources/application-test.yml`: 컨텍스트마다 난수 이름의 H2 DB, 앱 서버와 관리 서버를 `127.0.0.1` 에만 열기
- `build.gradle.kts`: `test` 의 컨텍스트 캐시 상한 8. PIT와 Kover는 Spring 기본 상한 32를 명시. 공유 DB 때문에 있던 우회 설정(`-PtestContextCacheDdl` 등) 제거
- `src/test/java/com/dogGetDrunk/meetjyou/support/H2DatabaseOwnership.kt`: 이름을 직접 정한 H2 DB를 살아 있는 두 컨텍스트가 함께 쓰면 기동 실패
- `CLAUDE.md`: H2 테스트 규칙 한 줄
- 고친 기존 테스트 코드 2개(검사 내용은 그대로)
  - `MeasurementH2ResetListener.kt`: 공유 DB가 없어져, 살아 있는 컨텍스트의 DB만 비우도록 바꿈
  - `AppVersionCacheCommitTest.kt`: 공유 DB를 이유로 들던 주석 한 줄만 고침
- 테스트 수(base와 비교): 추가 23, 고침 0, 합침 0, 삭제 0
- 잠긴 수용 테스트 23개. 구현 시작 뒤 바뀐 수용 테스트: 없음

## 비평 결정

- 비평 9건 모두 수용: 측정 실행의 상한 기준, DB 이름 충돌 검사의 순서와 해제 규칙, 최종 측정 조건 등을 계획에 반영
- 수용 테스트 이의 1건(X-1, `test-defect`): 보조 클래스의 detekt 위반을 테스터가 고침, 단언은 그대로

## 구현 후 검증

- 1라운드(커밋 63cfdbd): 3건, 모두 수용. 한 실행에서 모든 기준을 만족한 기록이 없음(V-r1-01), Kover와 PIT 기록 없음(V-r1-02), 공유 DB를 말하는 주석 2곳(V-r1-03)
- 2라운드(커밋 80f55d4): 3건 모두 closed, `No defects found.`
- 비평, 테스터, 검증, 구현이 모두 같은 모델(Opus 5.6)이라 서로 다른 회사 모델의 교차 확인은 아님

## gate 근거

- 최종 gate: exit 0, 커밋 80f55d4, 실행 20261223T104738Z-3e2ab1d2 (2026-12-23 19:47 KST, 36.6초)의 통과를 재사용
- 그 실행의 `test` 는 Gradle 빌드 캐시(`FROM-CACHE`)에서 나옴. 실제로 테스트를 돌린 gate는 20261223T073030Z-63f4057b (2026-12-23 16:30 KST, 1801.4초, 커밋 dc22ec0), 그 뒤 코드 변경은 주석뿐
- 주석 수정까지 포함한 커밋 71fc0d8 의 전체 `test` 를 캐시 없이 새로 돌림: 2020개 통과, 실패 0
- 구현 전 gate(20261223T072440Z-2d7e4ee8, 커밋 63dc530): 새 테스트 중 12개가 예상한 이유로 실패
- 메모리, Kover, PIT 수치: `analysis/results.md`

## 핵심 결정과 기각한 대안

- 컨텍스트마다 DB 분리와 상한 8 선택. 테스트 설정을 합쳐 컨텍스트 수를 줄이는 안은 새 설정이 늘면 같은 문제가 돌아와 기각, 힙만 올리는 안은 상한을 넘는 순간 남의 테이블이 지워지는 문제를 못 막아 기각
- 상한 16도 재 봤으나 전체 GC 뒤 568MB로 기준을 넘어 8로 정함
- 사람 결정: #375는 포트를 뺏긴 상황의 재현과 차단으로 닫고 12-10 실패의 원인은 추정으로 남김, 채팅 테스트의 간헐 실패는 #402로 분리("둘 다 추천대로 진행해")
- 에이전트 결정 기록: `decisions.md` 에 별도 줄 없음

## 남은 후속 작업

- #402: `ChatStompFrameGuardIntegrationTest` 가 5초 안에 ERROR 프레임을 못 받는 간헐 실패
- `CompanionDeleteAcceptanceTest` AC12: 채팅 수신 직후 알림 행 수를 세지만 알림은 커밋 뒤 다른 처리기가 저장해, 컴퓨터가 과부하일 때 1회 실패함(기대 [3, 1, 0], 실제 [3, 2, 0]). 이번 변경과 무관해 보이는 기존 경합이며 이슈 없음
- `docs/testing/test-quality-audit.md` 가 H2 초기화 대상으로 아직 "공유 DB"를 적음
- `build.gradle.kts` 의 주석 하나가 `RANDOM_PORT` 컨텍스트가 와일드카드 주소에 열린다고 적음. `test` 프로필은 이제 loopback
- gate 경고 원문(실행 20261223T073030Z-63f4057b, 부하 평균 117에서 206인 과부하 중): `warning: the tests took 1801.4s, 12.7 times the reference of 142.3s (the median of the first 5 passing runs of these gate commands); make them faster (for example, run them in parallel), or accept the new time by adding this to .mortar/project.yaml: gate_reference: seconds: 1801.4 gate: - [./gradlew, test, build]`. 과부하 중 값이라 기준으로 올리지 않음
- gate 경고 원문: `warning: existing tests changed outside the acceptance folder: src/test/java/com/dogGetDrunk/meetjyou/support/MeasurementH2ResetListener.kt (modified), src/test/java/com/dogGetDrunk/meetjyou/version/AppVersionCacheCommitTest.kt (modified); name each in result.md and tell the human why it changed` (이유는 "변경 내용")
