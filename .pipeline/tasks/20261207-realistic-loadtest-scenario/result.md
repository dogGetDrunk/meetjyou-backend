# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 실제 앱(iOS main `772aa14`) 화면 흐름을 그대로 재현하는 Gatling 부하 시나리오와 단계별 실행, 판정 도구, 행동 모델, 공유 측정 규약, 운영 측정 절차 문서를 만듦. 서버 코드 변경 없음
- 가상 사용자 하나 = 앱 세션 하나, 세션 도착률로 주입. 읽기(라운지, 상세, 프로필, 알림), 쓰기(파티와 모집글 작성, 신청, 수락), STOMP 채팅(연결, 구독, 전송 후 자기 방송 수신)을 모두 포함
- 판정은 시뮬레이션이 요청마다 직접 남긴 기록으로 API별 p95 1초와 실패율 1%를 계산하고, Gatling 콘솔 KO 수와 다르면 단계를 무효로 표시(사람 결정)
- 로컬 서버와 MySQL에서 낮은 단계 실행 확인: 모든 흐름 실패 0, 0.2 세션/초 PASS. 계정 파일 모드, 운영 묶음 발급 경로, 멈춤 경로(계정 부족 INVALID), 실패 수집(닫힌 포트 FAIL, KO 일치)까지 확인

## 변경 내용

- 시나리오(`src/gatling/java/com/dogGetDrunk/meetjyou/loadtest/realistic/`):
  - `RealisticUsageSimulation`: 단계 하나 실행, 사용자 유형 비율(둘러보기 55, 신청자 15, 파티장 10, 채팅 20), 세션 상한 120초(넘으면 계정 반납 후 세션 종료)
  - `Flows`, `Api`, `Par`, `Stomp`, `Targets`, `Catalog`, `BehaviorModel`: 화면 흐름별 호출 묶음, 요청마다 상태 코드와 errorCode와 응답 시간 수집, PAR 예산, STOMP
  - `FixturePreparer` (`./gradlew loadtestFixture`), `SetupClient`: 측정 밖 준비(로컬 dev 가입과 필수 프로필, 계정마다 파티와 글, 옆 계정 파티 신청과 수락, 서버 조회로 확인)
  - `judge/`: `MeasurementClock`, `Recorder`, `StageJudge`, `SummaryRenderer`, `GatlingConsoleParser`, `StageReport` (`./gradlew loadtestReport`)
  - `model/`: 계정 파일, 계정 풀, 픽스처 목록, 가짜 데이터 경계(`FakeDataGuard`, 경로 uuid는 `FakeTarget` 만 받음), PAR 예산
- 스크립트: `scripts/loadtest/run-stages.sh` (단계마다 별도 Gatling 실행, 판정, FAIL과 INVALID에서 멈춤, 요약표), `scripts/loadtest/to-account-file.py` (운영 묶음 발급 응답 → 계정 파일)
- 빌드: `gatlingTest` 소스 세트를 `check` 에 연결(`./gradlew build` 가 Gatling 소스 컴파일과 도구 단위 테스트를 함께 돌림), `loadtestReport`, `loadtestFixture` 작업
- 문서: `docs/loadtest/user-behavior-model.md`, `docs/loadtest/measurement-protocol.md`, `docs/ops/loadtest-production-runbook.md`
- 테스트 수(base와 비교, 없으면 0): 추가 45, 고침 0, 합침 0, 삭제 0 (`gatlingTest` 9개 클래스: StageJudgeTest 11, RecorderTest 8, AccountFileTest 5, FakeDataGuardTest 7, GatlingConsoleParserTest 4, MeasurementClockTest 2, SummaryRendererTest 2, FixtureManifestTest 3, ParBudgetTest 3)

## 로컬 실행 기록 (REQ-007)

> 2026-12-07, 로컬 서버(`dev,db,secrets`, `localhost:3306` MySQL 확인), PAR 요청은 실제 OCI로 감.

| 단계 | 명령 요지 | 결과 |
|---|---|---|
| 1 픽스처(dev) | `./gradlew loadtestFixture -PTOKEN_MODE=dev -PACCOUNT_COUNT=30 ...` | 30개 계정, 서버 조회로 파티장 1개와 참여 1개 확인 |
| 2 반복 L1 | `run-stages.sh accounts.csv fixture.json L1 0.1 0.2` (예열 120, 유지 180, 상한 120, `PAR_SESSIONS=10`) | 0.1 INSUFFICIENT(표본 50 넘는 API 없음), 0.2 PASS(4개 API 판정), 모든 API 실패 0% |
| 3 계정 파일 모드 | 새 dev 계정 파일 → `loadtestFixture -PTOKEN_MODE=file` → `run-stages.sh ... F1 0.3` (`TOKEN_MODE=file`, 예열 60, 유지 120) | PASS, 실패 0 |
| 3b 운영 발급 경로 | `POST /api/v1/internal/load-test-tokens` 40개 → `to-account-file.py` → 파일 모드 픽스처 → `B1 0.3` | PASS, 실패 0 |
| 4 멈춤 경로 | 계정 5개로 자른 파일, `T1 0.3 0.5` | 0.3 INVALID("18 sessions found no free account"), 0.5 실행 안 함 |
| 5 실패 수집 | `BASE_URL=http://localhost:9`, `X1 0.3 0.5` | 0.3 FAIL(`GET /posts` 기준 초과), 우리 실패 348 = Gatling KO 348, 0.5 실행 안 함 |

L1 요약표:

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| L1-0.1 | 0.1 | 0.33 | 1.24 | INSUFFICIENT | only 0 APIs reached 50 samples | - | 153/0 |
| L1-0.2 | 0.2 | 0.75 | 2.66 | PASS | all judged APIs within limits | - | 222/0 |

L1-0.2 API별(유지 구간): `GET /posts` 97건 p95 166ms, `GET /posts/{uuid}` 58건 26ms, `GET /users/me/parties` 89건 13ms, `GET /users/{uuid}/basic-info` 51건 12ms가 판정 대상(전부 PASS). 나머지 19개는 표본 부족, 실패 0%. `STOMP SEND echo` 19건 p95 30ms. 흐름 구성: app-open 36, post-detail 34, lounge-scroll 24, alerts 12, chat 8, profile 8, my-page 5, apply 4, host-alerts-approve 3, create-party-post 1(모두 시작 = 완료).

- 표본이 없던 요청: `POST /users/img/profile/thumbnail/par/download` (가짜 계정은 프로필 이미지가 없어 정상), 수락은 L1에서 0건이었고 F1과 B1에서 실행됨(행동 모델 문서의 수락 빈도 설명)
- PAR 사용: 스모크 58 + L1 375 + F1 139 + B1 82 = **654회** (실행당 300 이하, 전체 2,000 이하)
- 로컬에서 찾아 고친 결함: dev 가입 계정의 필수 성향 누락(프로필 조회 404 → 픽스처에서 채움), Gatling이 KO 0을 `-` 로 찍어 무실패 단계가 INVALID 되던 판정(파서 수정, 테스트 추가)

## 비평 결정

- 1라운드 11항목(C-r1-01~11) 전부 수용: 세션 상한과 예열 120초, 판정 상태 4종, 운영 PAR 단계당 30세션(사람 결정), STOMP 기록, 응답 없음 수집, KO 교차 확인(사람 결정), 결과 표, FakeTarget 타입 강제, 커밋 분리, 로컬 확인 단계 추가

## 구현 후 검증

- 1라운드(`cfeda91`): 2항목 수용
  - V-r1-01: 세션 상한을 넘어도 흐름 사이 쉬는 시간 동안 계정을 쥐고 있었음 → 흐름 시작과 흐름 사이 쉬는 시간 앞에서 계정 반납 후 종료. 로컬 30초 상한 재현: 상한 초과 22/45세션(최장 51.9초) → 14/45세션(최장 38.9초, 남은 초과는 상한 직전에 시작한 흐름 하나)
  - V-r1-02: 행동 모델 문서 흐름 표의 줄임말을 요청 이름으로 교체
- 2라운드: 두 항목 종결, No defects found.
- 3라운드(base 병합과 계정 발급 태스크 정렬 뒤): No defects found. Follow-ups 2건은 아래 남은 후속 작업으로
- 실행 실패와 재시도: 없음(모든 라운드 첫 실행에 성공)

## gate 근거

- 최종 gate: run `20261206T193142Z-24142a8b`, 2026-12-06T19:31:42Z~19:31:47Z(UTC), 커밋 `29478a9`, exit 0. 테스트 재사용 아님(코드가 직전 실행과 다름), Gradle 작업 캐시로 5초
- 테스트를 실제로 다시 돌린 실행: `20261206T190910Z-d2511261` (19:09:10Z~19:11:06Z, `./gradlew test build`, 서버 테스트 630개와 도구 테스트 45개 통과)
- 샌드박스 안 gate는 Mockito 에이전트 자기 연결이 막혀 서버 테스트 339개가 컨텍스트 로드에 실패(`20261206T190712Z-922888fb`), 샌드박스 밖에서 Gradle 데몬을 새로 띄워 통과. 코드 문제 아님

## 핵심 결정과 기각한 대안

- **판정 = 시뮬레이션 직접 기록 + Gatling KO 교차 확인**(사람 결정). 기각: Gatling 보고서 통계 그대로(3.15 보고서에 기계가 읽는 API별 통계가 없고 예열과 정상 409를 뺄 수 없음), 단계 전체를 한 실행에 넣고 구간을 자름(단계마다 판정과 멈춤이 안 됨)
- **가상 사용자 하나 = 앱 세션 하나, 세션 도착률 주입**(사람 결정). 결과 단위는 초당 화면 흐름 수(실패 없이 끝난 흐름 ÷ 유지 시간)
- **운영 PAR은 단계마다 유지 구간 처음 30세션만**(사람 결정). 기각: 전체 세션(OCI 무료 한도 월 50,000회를 한 회차에 넘김), PAR 제외(이미지 경로 부하가 빠짐)
- **가짜 데이터 경계를 타입으로 강제**: 경로 uuid는 `FakeDataGuard` 가 만든 `FakeTarget` 만 받음. 기각: 문자열 uuid와 규칙 문서만(실수로 실제 글 조회수를 올릴 수 있음)
- **픽스처 준비를 Gatling 밖 Java main으로**: 준비 요청이 측정 통계와 KO 집계에 섞이지 않음
- **단계 높이 1, 2, 3, 5, 8, 10, 13**: 계정 발급 상한 2,000개 안(13단계 풀 1,872개). 로컬 실측 초당 세션 1당 약 13 rps

## 에픽 기준 결과

- 에픽 `20261207-loadtest-improvement-loop` v1
- G1 (이 태스크 몫: 실사용 패턴 시나리오, 공유 측정 규약 문서, 운영 측정 절차 문서, 로컬 동작 확인): **확인됨**. 근거: 로컬 실행 기록 표(L1, F1, B1, T1, X1), 도구 단위 테스트 45개, 문서 3개. 운영 측정은 회차 태스크 몫이라 이 태스크에서 하지 않음

## 남은 후속 작업

- 사람과 회차 태스크:
  - 운영 측정 전 앱 호스트 `.env` 에 토큰 발급 켜기와 수명(예: 2시간) 설정 후 재시작, 끝나면 끔(운영 절차 문서 1-3, 6-2)
  - 회차 전마다 OCI 콘솔에서 이번 달 Object Storage 남은 양 확인(규약의 PAR 계산: 회차당 최대 약 25,000회)
  - 13단계도 PASS면 계정 상한(2,000) 상향은 서버 상수 변경이라 사람 결정
  - 운영 버퍼 풀 128 MiB는 설정에서 추정한 값. 첫 회차가 `SELECT @@innodb_buffer_pool_size` 로 확인
- 적재와 정리 태스크(`20261207-loadtest-seed-cleanup`)에 전달: 가짜 작성자 파일 형식(한 줄에 uuid 하나, `#` 주석), 반복 사이 정리 대상 = 그 반복 계정이 소유한 행
- 검증 후속(1라운드 Follow-ups):
  - 결과 JSON의 `aborted` 는 항상 false로 씀. 실행이 중간에 끊겨도 `after()` 까지 오면 INVALID로 잡히지 않음(결과 JSON이 아예 없을 때만 INVALID)
  - 기록 단계를 거치지 않는 Gatling KO(기록하지 않는 `WS close`, `maxDuration` 에 잘린 진행 중 요청)는 교차 확인에서 불일치로 나타날 수 있음. 로컬에서는 관측 안 됨
- 검증 후속(3라운드 Follow-ups):
  - `decisions.md` 의 C-r1-03 근거가 가장 높은 단계 16 기준 PAR 추정을 씀. 단계 높이를 13으로 낮춰도 단계당 30세션, 반복당 7단계라 계산은 그대로이고 문구만 낡음
  - 운영 절차 1-3은 토큰 발급 스위치와 수명을 앱 호스트 `.env` 에서 직접 바꿈. `deploy.yml` 은 배포 때 `.env` 를 GitHub secret으로 다시 쓰고 수명 항목이 없어, 측정 중 배포가 나면 수명과 스위치가 되돌아감. 지금은 측정 중 main 머지 중지만이 막음. 절차 문서 1-3에도 이 경고를 넣거나 `deploy.yml` 에 수명 항목을 추가할지 회차 태스크에서 판단
- 검증 후속(2라운드 Follow-ups): 세션 상한 초과를 "흐름 하나까지"로 스펙에 명시한 것은 C-r1-01의 "흐름 사이 확인"을 그대로 따른 결과이고, C-r1-01 본문의 벽시계 상한 "예열 + 유지 + 120초"는 흐름 하나만큼 늘어남(Gatling `maxDuration` 여유 60초 안)
- iOS 미머지 브랜치의 같은 GET 합치기(`InFlightRequestSharer`)가 머지되면 앱 열기의 `GET /users/me/parties` 2회가 1회가 될 수 있어 행동 모델과 `Flows.appOpen` 재확인
