# Intent

> 메인 설계 에이전트가 사람과 대화로 작성. 승인 기록은 `approval.json`(`mortar approve-intent`), 승인 후 이 파일 수정 금지.
> 공개 레포에 남는 문서라 고친 뒤의 동작만 적음. 상세 근거는 푸시하지 않는 로컬 감사 폴더에 있음.

## 해결할 문제

- 배경: 서버는 Spring Boot 3.4.1을 쓰고, 이 버전 하나가 Tomcat 10.1.34, Spring Security 6.4.2 같은 라이브러리 수십 개의 버전을 정함
- 상황: Spring Boot 3.4의 무료 지원은 2025-12-31에 끝났고, Tomcat은 10.1.34 뒤로 보안 수정이 계속 나왔지만 서버에는 들어오지 않음
- 피해: 확인된 피해 없음(출시 전, 실사용자 없음). 공개된 취약점이 이 서버에서 실제로 악용되는지는 시험하지 않음
- 구체적 사례: 버전만 올리면 채팅이 달라짐. 이미 로그인한 채팅 연결이 다시 로그인하면 지금은 "잘못된 입력" 코드를 받는데, 새 버전에서는 "서버 내부 오류" 코드를 받음

## 근본 원인과 구조적 선택지

- 근본 원인 1: 라이브러리 버전을 올리는 절차가 없어 Spring Boot를 처음 고른 버전에 두었음. 이 브릭은 버전만 올리고 절차는 만들지 않으므로 이 원인은 남음(제외 범위)
- 근본 원인 2: 새 Spring(6.2.19)은 채팅 연결의 로그인 상태를 스스로 기억하고, 로그인 전에 온 명령과 두 번째 로그인을 우리 채팅 입구 검사보다 먼저 거절함. 이 거절에는 우리 오류 코드가 없어 "서버 내부 오류"로 바뀜
- 선택지 A(고른 방향): Spring이 먼저 거절한 경우도 입구 검사와 같은 규칙으로 해석해 지금과 같은 결과를 냄. 입구 검사는 그대로 둠
- 선택지 B: 우리 입구 검사를 Spring의 검사보다 앞으로 옮김. 메시지 해석을 두 번 하거나 Spring 내부 클래스를 더 많이 바꿔야 해서 다음 버전에서 또 깨지기 쉬움
- 선택지 C: Spring의 오류 문구를 비교해 실패한 테스트만 맞춤. 문구가 바뀌면 조용히 깨지고 테스트가 없는 경우를 놓침
- 고른 사람과 이유: 에이전트가 A를 고름. 앱이 받는 응답을 지키면서 바꾸는 곳이 가장 적음

## 목표

### 목표 문장

미션 `20261229-security-perf-convention-mission` v2의 일부로, 서버를 Spring Boot 3.5.16과 Tomcat 10.1.63으로 올리되 앱이 받는 응답은 지금과 같게 유지한다. (요청에서 읽음)

### 성공 장면

- 새 버전에서 전체 테스트와 dockerTest가 기대값을 바꾸지 않고 통과함 (요청에서 읽음)
- 채팅에서 두 번째 로그인, 로그인 전에 온 명령, 로그인 전 생존 신호와 종료 신호가 지금과 같은 결과를 냄 (요청에서 읽음)

### 위험과 처리 방식

- 테스트가 없는 곳에서 응답이 달라짐: 새 버전이 먼저 거절하는 채팅 경우를 모두 찾아 경우마다 테스트로 고정함. 채팅 밖은 기존 테스트와 AC14로 확인하고, 테스트가 없는 응답이 달라질 가능성은 남음 (요청에서 읽음)
- 머지하면 운영에 자동 배포되고, DB 변경 도구 Flyway도 10에서 11로 올라감: 새 마이그레이션은 넣지 않고 실제 MySQL로 도는 dockerTest와 옛 버전의 적용 기록 위에서 시작하는 확인(AC13)이 통과한 뒤에만 머지함. 문제가 생기면 이 PR을 되돌림 (요청에서 읽음)
- Tomcat만 Spring Boot가 정한 버전(10.1.55)보다 높게 고정해, 나중에 Boot를 올릴 때 옛 버전에 묶일 수 있음: 고정한 이유와 지울 조건을 그 줄의 주석에 적음 (요청에서 읽음)
- Spring Boot 3.5도 무료 지원이 2026-06-30에 끝났고 3.5.16이 마지막 무료 버전임: 이번에는 3.5.16까지만 올리고 4.x 이동은 새 이슈로 등록함 (사람 답)

### 미정

없음

## 맡은 미션 기준

미션 `20261229-security-perf-convention-mission`, v2

- G12: Spring Boot 3.5.16과 Tomcat 10.1.63에서 전체 테스트와 dockerTest가 기대값을 바꾸지 않고 통과함
  - 이 브릭의 몫: 전부

## 확인한 전제

1. 새 버전으로 컴파일되고, 채팅에서 달라지는 응답은 새 Spring의 선검사에서 나옴: 2026-12-30에 사람이 터미널에서 `./gradlew --no-daemon test --tests "com.dogGetDrunk.meetjyou.chat.*" --tests "com.dogGetDrunk.meetjyou.acceptance.ChatFrameGuardAcceptanceTest" -PspringBootVersion=3.5.16 -Ptomcat.version=10.1.63 --continue` 실행. 131건 중 18건 실패
   - 로그인 전의 허용하지 않는 명령 7건, 로그인 전 구독과 전송 등 2건, 로그인 전 종료 신호 1건, 두 번째 로그인 8건. 기대한 결과 대신 `INTERNAL_SERVER_ERROR` 를 받음
   - 18건은 최소치임. 생존 신호만 보내는 경우의 테스트는 이 실행에 들어 있지 않고, 새 Spring 소스(6.2.19)로는 이것도 선검사에 걸려 오류를 받게 됨. AC9에서 확인함
2. Spring Boot 3.5.16이 정하는 Tomcat은 10.1.55라 10.1.63은 따로 고정해야 함: 3.5.16의 `spring-boot-dependencies` 파일에서 확인. Tomcat 공식 보안 페이지에 10.1.63보다 높은 10.1 버전이 없음(2026-12-30)
3. 오류 프레임 전달 문제(Spring 이슈 #37328)는 아직 고쳐지지 않음: `gh issue view 37328 --repo spring-projects/spring-framework` 결과 열려 있음(2026-12-30)

확인하지 못한 것: 이 세션은 Docker를 쓸 수 없어 새 버전의 dockerTest 결과를 모름. 채팅 밖의 전체 테스트는 2026-12-29에 새 버전으로 통과했지만 그 뒤 머지된 코드는 포함하지 않음

## 반박 결과

대화를 모르는 읽기 전용 에이전트가 1회 반박해 8건을 지적함.

| 지적 | 처리 |
|---|---|
| 생존 신호 테스트는 확인 실행에 들어 있지 않았는데 "실패하지 않음"으로 적음 | 받아들임. 전제를 고치고 18건이 최소치임을 적음 |
| 운영 DB에는 Flyway 10의 적용 기록이 있는데 빈 DB만 기준에 있음 | 받아들임. AC13을 더함 |
| 채팅 밖의 응답이 같은지는 기존 테스트로만 확인함 | 받아들임. AC14를 더하고, 테스트가 없는 응답의 위험이 남는다고 적음 |
| 기준 두 개의 출처에 기대 결과가 없음 | 받아들임. AC5와 AC11의 출처를 고침 |
| "버전을 올리는 절차가 없음"을 원인으로 적고 고치지 않음 | 받아들임. 이 원인은 남는다고 적음. 자동 갱신 도구는 이 브릭의 맡은 기준이 아니라 제외함 |
| 요청의 미션 판(v1)과 문서의 판(v2)이 다름 | 받아들임. 다른 점에 적음 |
| 거절 뒤에 이어 온 명령의 결과가 정해지지 않음 | 받아들임. AC10에 첫 거절의 오류만 받는다고 적음 |
| 프록시 뒤의 클라이언트 주소 처리가 기준에 없음(달라진다는 증거는 없음) | 기준을 더하지 않음. 이미 있는 `XffTrustBoundaryTest` 가 이 경계를 다루고 AC2로 함께 돎 |

## 포함 범위

- `gradle.properties` 의 Spring Boot 버전을 3.5.16으로 올림
- `build.gradle.kts` 에서 Tomcat을 10.1.63으로 고정하고, 고정한 이유와 지울 조건을 주석에 적음
- `chat/connection` 의 오류 처리: 새 Spring이 우리 검사보다 먼저 거절한 채팅 명령에도 지금과 같은 결과를 냄
- 새 버전에서만 나는 컴파일 오류나 테스트 실패의 원인을 제품 코드나 빌드 설정에서 고침
- `.claude/rules/chat.md` 에 새 Spring의 선검사와 우리 처리 방식을 적음

## 제외 범위

- Spring Boot 4.x 이동: 이슈 #425
- 오류 프레임 전달 방식의 변경: Spring 이슈 #37328이 아직 열려 있어(2026-12-30 확인) `ErrorDeliveringWebSocketSession` 을 그대로 둠
- 기존 테스트의 기대값 변경
- 새 DB 마이그레이션
- Boot가 정하지 않는 라이브러리(Firebase, OCI, Kotest 등)의 버전 올리기. 새 버전과 맞지 않아 깨질 때만 고치고 결정으로 남김
- 의존성 자동 갱신 도구(Dependabot, Renovate) 도입

## 성공 기준

| 케이스 | 상황과 입력 | 기대 결과 | 검사 | 출처 |
|---|---|---|---|---|
| AC1 | 별도 옵션 없이 빌드해 실행용 라이브러리 목록을 봄 | Spring Boot 3.5.16, Tomcat 모듈 전부(core, el, websocket) 10.1.63 | 테스트 | 문서 mission.md G12 |
| AC2 | 새 버전에서 전체 `./gradlew test build` 를 실행 | 모두 통과. 이미 있던 테스트의 기대값은 바뀌지 않고, 삭제하거나 건너뛴 테스트 없음 | 테스트 | 문서 mission.md G12 |
| AC3 | 새 버전에서 실제 MySQL로 도는 dockerTest를 실행(빈 DB에 마이그레이션 전부 적용 포함) | 모두 통과. 기대값은 바뀌지 않음 | 테스트 | 문서 mission.md G12 |
| AC4 | 로그인한 채팅 연결이 다시 로그인함(CONNECT와 STOMP 명령의 네 조합, 같은 방과 다른 방) | `ERROR` ( `INVALID_INPUT_VALUE` )를 받고 닫힘. 다른 방에 묶이지 않음 | 테스트 | 문서 `.mortar/bricks/20261229-chat-frame-guard/intent.md` AC17 |
| AC5 | 서버가 로그인 응답을 보내는 중에 두 번째 로그인이 옴 | AC4와 같은 오류를 받은 뒤 닫힘 | 테스트 | 문서 `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatStompFrameGuardIntegrationTest.kt` |
| AC6 | 로그인 전에 구독, 구독 해제, 전송, 확인 응답(ACK, NACK)을 보냄 | `ERROR` ( `UNAUTHENTICATED` )를 받고 닫힘 | 테스트 | 문서 `.mortar/bricks/20261229-chat-frame-guard/intent.md` AC4 |
| AC7 | 허용하지 않는 STOMP 명령을 로그인 전과 후에 보냄 | 두 경우 모두 `ERROR` ( `CHAT_COMMAND_NOT_ALLOWED` )를 받고 닫힘. 다른 구독자에게 아무것도 가지 않음 | 테스트 | 문서 `.mortar/bricks/20261229-chat-frame-guard/intent.md` AC3 |
| AC8 | 로그인 전에 종료 신호가 옴(앱이 보낸 것, 연결이 끊겨 서버가 만든 것) | 오류로 거절되지 않고 종료 처리됨 | 테스트 | 문서 `.mortar/bricks/20261229-chat-frame-guard/intent.md` AC5 |
| AC9 | 로그인하지 않고 생존 신호만 보냄 / 로그인한 뒤 생존 신호를 보냄 | 제한 시간에 1008로 닫히고 그 전에 오류를 받지 않음 / 연결이 유지됨 | 테스트 | 문서 `.mortar/bricks/20261229-chat-frame-guard/intent.md` AC2, AC6 |
| AC10 | 한 연결이 거절된 로그인 뒤에 로그인이나 다른 명령을 바로 이어 보냄 | 첫 거절의 오류만 받고 연결이 닫힘. 뒤의 명령은 처리되지 않고, 이미 묶인 방이 바뀌지 않음 | 테스트 | 문서 `.claude/rules/chat.md` |
| AC11 | 해석할 수 없는 채팅 명령(로그인 전과 후), 로그인 처리 중 예상하지 못한 서버 오류 | 지금처럼 `INTERNAL_SERVER_ERROR` 를 받고 닫힘(진짜 서버 오류를 앱 잘못으로 바꾸지 않음) | 테스트 | 문서 `src/main/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompErrorHandler.kt` |
| AC12 | 멤버가 로그인, 구독, 전송, 구독 해제, 종료를 차례로 함 | 지금과 같음 | 테스트 | 문서 `.mortar/bricks/20261229-chat-frame-guard/intent.md` AC1 |
| AC13 | 옛 버전(Flyway 10)이 마이그레이션을 모두 적용하고 기록을 남긴 MySQL에서 새 버전으로 시작 | 기록 검증을 통과하고 다시 적용하는 것 없이 시작함 | 테스트 | 문서 `CLAUDE.md` 의 Flyway 규칙 |
| AC14 | HTTP에서 프레임워크가 먼저 거절하는 요청: 없는 경로, 지원하지 않는 메서드, 깨진 JSON 본문, 형식이 틀린 경로 값, 토큰 없는 비공개 경로 | 상태 코드와 오류 본문이 버전을 올리기 전과 같음 | 테스트 | 문서 mission.md G12 |

## 각도 점검

- zero-one-many: AC4, AC6, AC12
- beginning-middle-end: AC5, AC6, AC8, AC12
- worst-case-first: AC2, AC3, AC10, AC13
- new-or-changed-code: AC1, AC4, AC6, AC7, AC8, AC9, AC13, AC14
- never-and-always: AC2, AC3, AC4, AC11
- if-it-can-go-wrong: AC1, AC10, AC11
- assume-misuse: AC4, AC6, AC7, AC10
- interrupt: AC5, AC8
- reverse-and-redo: AC4, AC6, AC10
- equivalence-partitioning: AC6, AC7, AC9, AC11, AC14
- boundary-value-analysis: 해당 없음: 새로 정하거나 바꾸는 숫자 경계가 없음. 채팅 제한 시간과 상한의 경계는 기존 테스트가 AC2로 함께 돎
- decision-table: AC4, AC6, AC7, AC8, AC9
- state-transition: AC4, AC5, AC6, AC8, AC10, AC12

## 요청 원문과 다른 점

- 원래 요청은 전체 점검과 수정이고, 이 브릭은 미션이 나눈 일곱 중 버전 올리기(G12)만 맡음
- 시작 전 합의에는 고칠 테스트가 "연결 중복 요청 4건"뿐이지만, 로그인 전 명령과 신호도 지금과 같게 맞춤. 그 뒤 머지된 채팅 입구 규칙도 새 Spring의 선검사에 가려지기 때문
- 이슈 #417의 "지원이 끝난 버전에서 벗어나기"는 이 브릭만으로 이뤄지지 않음. 3.5도 무료 지원이 끝나 4.x 이동을 #425로 등록함(사람 답)
- 바꿀 곳에 `.claude/rules/chat.md` 를 더함
- 요청에 적힌 미션 판은 v1이지만 지금 판은 v2임. G12의 문장은 두 판이 같음

## 작업 크기

M — 바꾸는 코드는 적지만 라이브러리 수십 개가 함께 바뀌어 전체 회귀 확인이 필요함

## 출처

- 노션 브릭: 없음
- GitHub 이슈: dogGetDrunk/meetjyou-backend#417
