# Spec

## 설계 요약

- `ERROR` 는 Spring의 대기열을 거치지 않음. 거절을 처리하는 스레드가 진행 중인 전송이 끝나기를 기다렸다가 직접 쓰고, 그 뒤에 Spring이 하던 대로 연결을 닫음
- `ERROR` 가 아닌 메시지는 Spring의 `ConcurrentWebSocketSessionDecorator` 가 지금처럼 처리
- 끼워 넣는 자리: `SubProtocolWebSocketHandler.decorateSession` (Spring이 재정의용으로 연 메서드). 이 메서드를 재정의한 핸들러를 쓰려면 `@EnableWebSocketMessageBroker` 대신 그 애너테이션이 불러오는 설정 클래스를 상속해야 함(Spring 문서가 허용하는 방식)

### 기각한 설계

- 오류 처리기( `ChatStompErrorHandler` )가 직접 `ERROR` 를 보내고 `null` 을 돌려주기: 해석할 수 없는 명령에는 세션 정보가 없어 그 경우를 못 고치고, 오류를 "만드는" 클래스에 전송과 종료까지 섞임
- 안쪽 세션의 `close` 에서 대기열이 빌 때까지 기다리기: 그 시점에는 Spring이 이미 닫는 중으로 표시해 대기열을 버림
- 대기열 크기와 전송 시작 시각을 보며 기다렸다 닫기: Spring이 대기열에서 꺼낸 뒤 전송을 시작하기 전에 두 값이 모두 0인 틈이 있어 유실이 드물게 남음
- 먼저 기다린 쪽이 먼저 쓰는 공정한 잠금으로 순서 지키기: 잠금 설정 한 단어에 순서가 걸리는데, 그 단어를 지워도 테스트가 통과할 때가 있음. "거절 중" 표시를 기다리기 전에 먼저 세우면 뒤 메시지가 버려져 순서가 항상 같음
- 기다리지 않고 앞 전송을 맡은 스레드가 `ERROR` 와 종료까지 넘겨받기: 스레드는 안 묶이지만 종료를 미루는 상태가 늘어남. 앱이 멈춘 경우에만 이득이라 과함

## 요구사항

### REQ-001 거절 사유가 연결 종료보다 먼저 나감

- 요구사항: 세션에 다른 메시지를 쓰는 중에 `ERROR` 를 보내면 그 쓰기가 끝난 바로 다음에 `ERROR` 가 나가고, 그 뒤에는 어떤 메시지도 나가지 않음
- 수용 기준: intent AC1, AC2, AC3
- 수용 테스트 ID: AT-001
- 테스트:
  - AC1, AC2: `ChatStompFrameGuardIntegrationTest` 를 고침(케이스 2개 추가, 기존 케이스는 그대로). 기존 케이스는 전송이 겹치는지를 정하지 못해 고치기 전에도 대부분 통과하므로 그대로는 증명이 안 됨. 겹침은 테스트 지원 클래스가 서버의 `CONNECTED` 전송 완료를 붙잡아 만듦
  - AC3: 새 단위 테스트 `ErrorDeliveringWebSocketSessionTest` . 대기 중인 메시지가 있는 상태를 실제 소켓으로는 정해진 순서로 만들 수 없음

### REQ-002 기다림에 상한이 있음

- 요구사항: 앞 전송이 세션의 전송 제한 시간(Spring 설정값, 기본 10초) 안에 끝나지 않으면 `ERROR` 를 포기하고 경고 로그를 남김. 그 뒤 Spring이 연결을 닫음
- 수용 기준: intent AC4
- 수용 테스트 ID: AT-002
- 테스트: 새 단위 테스트 `ErrorDeliveringWebSocketSessionTest` (제한 시간을 짧게 주고 확인. 기존 테스트에는 이 클래스를 다루는 것이 없음)

### REQ-003 평소 채팅은 그대로

- 요구사항: `ERROR` 가 아닌 메시지의 순서, 대기열 한도, 전송 제한 시간, 채널 실행기 연결이 그대로임
- 수용 기준: intent AC5
- 수용 테스트 ID: AT-003
- 테스트: 기존 채팅 테스트와 `ChatChannelExecutorIntegrationTest` 를 그대로 사용

### REQ-004 고치기 전 코드에서 실패함

- 수용 기준: intent AC6
- 확인: AT-001의 통합 테스트를 수정 전 코드에서 먼저 실행해 실패 출력을 `result.md` 에 기록

## 확정 인터페이스

### 클래스

- `chat/connection/ErrorDeliveringWebSocketSession(socket: WebSocketSession, sendTimeLimit: Int, bufferSizeLimit: Int) : ConcurrentWebSocketSessionDecorator`
- `config/WebSocketConfig.kt` 의 `ChatMessageBrokerConfiguration : DelegatingWebSocketMessageBrokerConfiguration` . `WebSocketConfig` 에서 `@EnableWebSocketMessageBroker` 제거. 같은 파일에 두는 이유: 채팅 규칙 파일이 이 파일을 고칠 때 자동으로 읽히고, 애너테이션이 없는 이유가 바로 옆에 보임

### API 시그니처, DTO

없음( `ERROR` 의 헤더와 본문 형식 그대로)

### DB 스키마

없음

## 마일스톤

1. 재현 통합 테스트를 만들고 수정 전 코드에서 실패 확인
2. 세션 클래스와 연결 설정, 단위 테스트
3. 채팅 테스트 통과, 실제로 느린 앱을 흉내 낸 임시 실험(커밋하지 않음)
4. gate, PR
