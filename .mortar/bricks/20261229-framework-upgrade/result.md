# 결과

> 브릭 `20261229-framework-upgrade`, 이슈 #417, 미션 `20261229-security-perf-convention-mission` v2

## 결과 요약

- 서버를 Spring Boot 3.4.1에서 3.5.16으로, Tomcat을 10.1.34에서 10.1.63으로 올림. 전체 테스트 2,572건이 기존 기대값 그대로 통과함
- 새 Spring이 우리 채팅 입구 검사보다 먼저 거절하는 명령에도 앱이 지금과 같은 답을 받게 함
- 실제 MySQL로 도는 테스트는 이 문서를 쓰는 시점에 아직 돌지 않음. PR의 자동 검사에서 확인하고, 통과해야만 머지함

## 변경 내용

- 버전: `gradle.properties` 의 Spring Boot, `build.gradle.kts` 의 Tomcat 고정(이유와 지울 조건을 주석에 적음)
- 채팅 오류 처리( `ChatStompErrorHandler` ): 새 Spring이 먼저 거절한 명령을 알아보고 입구 검사의 규칙으로 답함
  - 두 번째 로그인은 `INVALID_INPUT_VALUE`, 로그인 전 구독과 전송 등은 `UNAUTHENTICATED`, 허용하지 않는 명령은 `CHAT_COMMAND_NOT_ALLOWED`
  - 로그인 전 종료 신호에는 지금과 같은 안내나 수신 확인, 생존 신호에는 답하지 않음
  - 예상하지 못한 서버 오류는 계속 `INTERNAL_SERVER_ERROR`
- 채팅 입구 검사( `ChatStompInterceptor` ): 로그인 없는 연결의 거절 사유를 오류 처리기가 물을 수 있게 함. 규칙은 이 한 곳에만 있음
- 규칙 문서( `.claude/rules/chat.md` ): 틀려진 문장을 고치고 새 동작을 적음
- 테스트 수(base와 비교): 추가 83, 고침 0, 합침 0, 삭제 0. 추가한 것 중 68개는 잠긴 수용 테스트이고 15개는 오류 처리기의 단위 테스트임

## 비평 결정

- 1라운드 8건 모두 수용. 결함 1건: 거절을 알아보는 조건이 넓어, 예상하지 못한 서버 오류를 앱의 잘못으로 답할 수 있었음. 예외 종류와 Spring의 세션 번호를 함께 보도록 고침
- 나머지 7건은 계획과 테스트 범위의 보완

## 구현 후 검증

- 1라운드, 커밋 `d53fab5e`: No defects found.
- 실행 실패와 재시도: 없음

## gate 근거

- 원래 실행: `20261230T020220Z-66e07b5e`, 2026-12-30 11:02 KST 시작, 473.2초, 커밋 `d53fab5e`. `./gradlew test build` 성공, 2,572건 중 실패 0, 건너뜀 0
- 재사용한 최종 실행: `20261230T021219Z-5ef3f765`, 2026-12-30 11:12 KST, 1.5초, 구현 검증 기록만 더한 커밋에서 통과
- 구현 전 확인: 새 수용 테스트가 실패함을 엔진이 확인. 종료 코드로만 판단해 실패 이유는 확인되지 않음
- 구현이 시작된 뒤 바뀐 수용 테스트: 두 번 모두 엔진이 테스트의 문제로 판정해 테스트 작성자가 고침
  - 2라운드: `FlywayHistoryUpgradeAcceptanceDockerTest`, `ChatHeartbeatUpgradeAcceptanceTest`, `ChatUpgradeFrameGuardAcceptanceTest`
  - 3라운드: `ChatHeartbeatUpgradeAcceptanceTest`, `ChatUpgradeFrameGuardAcceptanceTest`

## 핵심 결정과 기각한 대안

- 사람 결정: 3.5.16까지만 올리고 4.x 이동은 #425로 등록함. 3.5도 무료 지원이 2026-06-30에 끝남
- 기각: 우리 검사를 Spring의 검사보다 앞으로 옮기기(Spring 내부를 더 많이 바꿔야 함), Spring의 오류 문구 비교(문구가 바뀌면 조용히 깨짐)
- 에이전트 결정: 새 Spring이 먼저 거절한 채팅 명령은 오류 처리기에서 우리 입구 검사의 규칙으로 답함. Spring의 오류 문구 대신 "세션 번호가 아직 없는 명령"으로 구분함. 문구는 버전마다 바뀔 수 있음
- 에이전트 결정: 로그인 전 종료 신호에는 지금과 똑같이 "Session closed." 안내나 수신 확인을 보냄. 앱이 받는 내용을 유지하기 위함
- 에이전트 결정: Spring이 거절할 때 스스로 남기는 오류 로그 한 줄은 그대로 둠. 이 로그를 끄면 진짜 전송 실패도 안 보임
- 에이전트 결정: 옛 Flyway의 적용 기록은 도구를 두 버전 넣지 않고, 옛 버전으로 계산한 검증 값 파일로 재현함. 빌드에 옛 라이브러리를 남기지 않기 위함
- 에이전트 결정: acceptance-tests-r1 Q1 예. 405와 두 400의 메시지는 표준 HTTP 문구, 404와 401은 오류 코드의 문구로 비교함. 지금 코드( `GlobalExceptionHandler.handleExceptionInternal` )가 그렇게 답하고, 목표가 올리기 전 응답의 유지임
- 에이전트 결정: 빈 뼈대 필요 없음 새 API, DTO, 오류 코드가 없고 테스트는 지금 있는 서버와 라이브러리만으로 컴파일됨

## 미션 기준 결과

- 미션 20261229-security-perf-convention-mission v2
- G12 (전부): 확인 대기. 전체 테스트는 새 버전에서 기대값 변경 없이 통과함. dockerTest는 Docker가 필요해 PR의 자동 검사에서 실행하고, 결과는 브릭 PR의 댓글에 남김
- 확인된 사례: AC1, AC2, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC14
- 확인되지 않은 사례: AC3 (dockerTest를 PR의 자동 검사에서 실행), AC13 (dockerTest를 PR의 자동 검사에서 실행)

## 사람에게 넘긴 일

- 엔진 기록 0건. 그 밖에 사람이 터미널에서 새 버전의 채팅 테스트를 1회 실행함(이 세션의 샌드박스가 모의 객체 도구를 막음)
- 규칙 문서: `.claude/rules/chat.md`, 종류 `rule-change`, 결과 반영됨. 근거: 승인된 의도의 포함 범위. 오케스트레이터가 두 Spring 버전의 바이트코드와 구현 코드로 대조함

## 남은 후속 작업

- 머지하면 운영에 자동 배포됨. 배포 뒤 서버 시작과 채팅 연결을 확인함
- Spring Boot 4.x 이동(#425). 테스트의 `@MockBean` 은 3.4부터 없어질 예정으로 표시돼 있어 그때 바꿔야 함
- Tomcat을 따로 고정한 줄은 쓰는 Boot 버전이 10.1.63 이상을 정하면 지움
- 로그인 전 생존 신호나 종료 신호가 오면 Spring이 서버 로그에 오류 한 줄을 남김. 앱이 받는 답은 같음
- 테스트가 없는 HTTP 응답이 새 버전에서 달라졌을 가능성은 남음
- 라이브러리 버전을 꾸준히 올리는 절차는 만들지 않음
- gate 경고: acceptance tests changed after the implementation started (acceptance-tests-r2.md, acceptance-tests-r3.md). 위 "gate 근거"에 적음
