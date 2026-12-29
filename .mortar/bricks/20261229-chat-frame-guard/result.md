# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 채팅 입구를 허용 목록으로 바꿈: 목록 밖 명령은 `CHAT_COMMAND_NOT_ALLOWED` 로 답하고 연결을 닫음
- 연결마다 상한: 로그인(CONNECT 확인)까지 10초, 전송 초당 10건(순간 20건, 넘친 메시지만 버리고 `RATE_LIMIT_EXCEEDED`), 구독 10개(넘으면 `CHAT_SUBSCRIPTION_LIMIT_EXCEEDED` 로 닫음). 값은 `app.websocket.*` 설정
- 읽을 수 없는 본문은 서버 오류 대신 `INVALID_INPUT_VALUE`
- DB 마이그레이션 없음

## 변경 내용

- 입구 검사를 `ChatStompInterceptor`(분기), `ChatConnectHandler`(연결), `ChatSubscriptionHandler`(구독), `ChatSessionLimits`(연결별 상한), `ChatErrorQueueSender`(오류 큐)로 나눔
- 로그인 시간 제한은 `ChatWebSocketSessionRegistry`, 본문 오류는 `ChatController`, 오류 코드 2개 추가
- `.claude/rules/chat.md` 에 입구 규칙 추가. 이 세션은 `.claude/` 가 잠겨 있어 사람이 `mortar lock-write` 로 적용
- 테스트 수(base와 비교): 추가 67, 고침 7, 합침 0, 삭제 0
- 잠긴 수용 테스트: 67
- 구현 시작 뒤 바뀐 수용 테스트: `ChatFrameGuardAcceptanceTest.kt` (3회차). 종료 신호(AC1, AC5)에 서버가 `Session closed.` 라는 ERROR 프레임으로 답하는 것을 테스트가 거절로 읽어, 수용 검사가 테스트 쪽 결함으로 판정

## 비평 결정

- 1회차 3건 모두 수용
  - `id` 없는 구독은 `INVALID_INPUT_VALUE` 로 거절, `id` 없는 구독 해제는 통과
  - 바꾼 상한의 실제 적용과 0, 음수의 기동 실패를 테스트에 추가
  - 빈 본문의 예외만 잡고 상위 타입은 서버 오류로 남김

## 구현 후 검증

- 1회차(커밋 a6abeeca): 1건, 수용 — 채팅 모듈 규칙 문서 누락
- 2회차(커밋 c6457ccf): No defects found. 1회차 항목 해결
- 실행 실패와 재시도: 없음

## gate 근거

- 최종: `20261229T092152Z-ee594fbb`, 2026-12-29T09:21:52Z, 13.5초, 커밋 0d565255, 통과. 테스트 작업은 Gradle 빌드 캐시에서 옴
- 테스트가 실제로 돈 실행: `20261229T082453Z-1ab27246`, 2026-12-29T08:24:53Z, 367.8초, 커밋 34ceb6c4. 2334개, 실패 0, 건너뜀 0. 이 실행은 테스트 뒤 엔진의 `git update-ref` 오류로 exit 2
- 그 오류의 해결: 구현을 잠시 되돌려 main을 포함한 빈 뼈대에서 수용 테스트 검사를 다시 기록한 뒤 복원(복원한 코드는 되돌리기 전과 차이 없음)

## 핵심 결정과 기각한 대안

- 허용 목록 방식: 내장 브로커가 클라이언트의 `MESSAGE` 프레임도 구독자에게 전달하므로, 새 명령은 목록에 올려야만 통과
- 전송 초과는 그 메시지만 버림: 다시 연결한 앱이 밀린 메시지를 몰아 보낼 때 연결이 끊기지 않게 함
- 상한은 연결 단위. 기각: 사용자당 연결 수 제한(죽은 연결이 잠시 남아 재접속을 막음)
- 오류 코드 2개 추가(승인 요청 때의 지적 반영). 기각: `INVALID_INPUT_VALUE` 재사용
- 에이전트 결정: 로그인 시간 제한의 예약은 WebSocket 브로커의 스케줄러를 씀. `@Scheduled` 작업을 늦추지 않고 실행기 빈을 늘리지 않음
- 에이전트 결정: 본문이 틀린 전송도 속도 상한에 셈. 세지 않으면 틀린 본문으로 상한을 피할 수 있음
- 에이전트 결정: 네 설정이 0이나 음수면 기동을 실패시킴. 잘못된 값이 첫 메시지에서야 드러나는 것을 막음
- 에이전트 결정: `id` 검사가 상한 검사보다 먼저임. `id` 가 없거나 빈 구독은 상한에 찼어도 `INVALID_INPUT_VALUE`
- 에이전트 결정: `send-rate-per-second` 가 `send-burst` 보다 커도 기동을 허용함. 한꺼번에 받는 양은 `send-burst` 로 막힘

## 남은 후속 작업

- 실제 iOS, Android 앱으로는 실행하지 않음. 배포 뒤 채팅 접속과 전송 확인이 필요
- 상한에 걸려 버려진 메시지는 서버가 다시 보내지 않음. 앱의 재전송 여부는 앱 쪽 판단
- 검증이 결함이 아니라고 남긴 것: 같은 연결의 구독 검사와 기록이 한 동작이 아님, 로그인 시간 제한 예약이 연결 종료와 겹치면 만료까지 항목이 남음(만료 때 정리)
- 부하가 높을 때 `CompanionListQueryCountIntegrationTest` 가 한 번 실패, 단독 실행과 이후 전체 실행은 통과(이 브릭이 바꾸지 않은 테스트)
- mortar 엔진: 빈 뼈대 검사 기록 뒤에 main을 병합하면 수용 검사가 `git update-ref ... nonexistent object` 로 멈춤
- 사람에게 넘긴 요청(`mortar request list` 의 `handed_over`): 0건
- 고친 기존 테스트
  - `ChatStompInterceptorConnectTest.kt`: 생성자 구성만 바뀜, 검사 내용은 같음
  - `ChatStompInterceptorFrameGuardTest.kt`: 생성자 구성, SEND 메시지를 로그인한 연결로 바꿈(로그인 전 SEND는 이제 목적지와 무관하게 거절)
  - `ErrorCodeStatusTest.kt`: 새 오류 코드 2개의 상태를 표에 추가
- gate 경고 원문
  - `warning: acceptance tests changed after the implementation started (acceptance-tests-r3.md, a new round): src/test/java/com/dogGetDrunk/meetjyou/acceptance/ChatFrameGuardAcceptanceTest.kt`
  - `warning: existing tests changed outside the acceptance folder: `src/test/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompInterceptorConnectTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompInterceptorFrameGuardTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/exception/ErrorCodeStatusTest.kt` (modified); name each in result.md and tell the human why it changed`

## 미션 기준 결과

- 미션 20261229-security-perf-convention-mission v1 (머지 전 확인 때 2판. 2판은 푸시 발송 기준만 바꿔 이 브릭의 기준은 같음)
- G1 (전부): 확인됨. 허용 목록, 로그인 전 거절, 종료 신호 통과, 10초 제한, 두 앱이 보내는 네 명령의 동작을 수용 테스트로 실행(실제 앱으로는 실행하지 않음)
- G2 (전부): 확인됨. 전송 초과분만 버림과 연결 유지, 구독 11번째 거절, 틀린 본문의 입력 오류를 수용 테스트로 실행
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16, AC17
- 확인되지 않은 사례: 없음
