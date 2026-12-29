# Spec

> 공개 레포에 남는 문서라 고친 뒤의 동작만 적음. 재현 방법은 어떤 산출물에도 적지 않음.

## 요구사항

### REQ-001 허용 명령 목록과 로그인 확인 (AC1~AC5, AC17)

- 요구사항: `ChatStompInterceptor.preSend` 의 기본 분기를 거절로 바꿈
  - 명령이 없는 프레임(생존 신호): 항상 통과
  - `CONNECT` , `STOMP` : 지금의 연결 검사
  - `DISCONNECT` : 항상 통과(앱이 보낸 것과 서버가 연결 종료 때 만드는 것이 같은 통로로 옴)
  - `SUBSCRIBE` , `SEND` , `UNSUBSCRIBE` , `ACK` , `NACK` : 세션 속성 `ChatSessionAttributes.USER_UUID` 가 없으면 `UnauthenticatedException` . 오류 큐 구독도 같음. 있으면 구독과 전송은 지금의 검사, 나머지는 통과
  - 그 밖의 명령: 로그인 여부와 관계없이 `ChatCommandNotAllowedException` ( `CHAT_COMMAND_NOT_ALLOWED` )
- 거절은 지금의 경로를 그대로 씀: 인터셉터의 예외 → `ChatStompErrorHandler` → `ERROR` 프레임(message 헤더 = errorCode, 본문 = `ErrorResponse` ) → 연결 종료
- STOMP에 없는 명령은 인터셉터에 오기 전에 해석이 실패함. 지금 응답( `INTERNAL_SERVER_ERROR` )을 바꾸지 않음
- 수용 기준: AC1, AC2, AC3, AC4, AC5, AC17
- 수용 테스트 ID: AT-001
- 테스트: AC1과 AC17은 기존 `ChatIntegrationTest` , `ChatStompFrameGuardIntegrationTest` 를 그대로 씀. AC2~AC5는 새로 만듦(기존 테스트에 로그인 전 상태와 이 명령들을 다루는 것이 없음)

### REQ-002 로그인 시간 제한 (AC6, AC7)

- 요구사항: `ChatWebSocketSessionRegistry` 가 연결이 열릴 때 `connect-timeout` 뒤에 실행할 확인을 예약함
  - 실행 시점에 연결이 열려 있고 `USER_UUID` 가 없으면 `CloseStatus.POLICY_VIOLATION` (1008), 사유 `CONNECT_TIMEOUT` 으로 닫음
  - 있으면 아무것도 하지 않음. 연결이 먼저 닫히면 예약을 취소함
  - `ERROR` 프레임은 보내지 않음(답할 명령이 없음). 종료 사유가 신호임
- 예약은 WebSocket 브로커의 스케줄러 `messageBrokerTaskScheduler` 를 씀. `@Scheduled` 작업의 스케줄러에 연결 닫기를 얹지 않고, 새 실행기 빈도 만들지 않음(실행기 빈을 더하면 채팅 채널의 스레드 배정이 조용히 바뀔 수 있음). 이 빈은 `WebSocketConfig` 를 쓰는 설정이 만들므로 순환을 피하려고 지연 주입함
- 기각: `@Scheduled` 로 열린 연결을 훑기(닫기가 막히면 푸시 발송 등 다른 예약 작업이 늦어짐), Spring의 첫 메시지 제한 시간만 줄이기(로그인이 아닌 첫 프레임으로 검사 대상에서 빠지고, 새 연결이 열릴 때만 검사함)
- 수용 기준: AC6, AC7
- 수용 테스트 ID: AT-002
- 테스트: 새로 만듦(시간 제한을 다루는 기존 테스트 없음). 짧은 `connect-timeout` 을 준 컨텍스트를 씀

### REQ-003 전송 속도 상한 (AC8~AC11)

- 요구사항: 연결마다 bucket4j 버킷 하나. 용량 = `send-burst` , 채움 = 초당 `send-rate-per-second` 개를 고르게(greedy)
  - 인터셉터에서 로그인과 목적지 검사를 통과한 `SEND` 마다 1개를 씀. 본문이 틀린 전송도 셈
  - 남은 것이 없으면 `preSend` 가 null을 돌려 그 프레임만 버리고(수신 대기열에 넣지 않음), 보낸 연결의 `/user/queue/errors` 로 `ErrorResponse(RATE_LIMIT_EXCEEDED)` 를 버린 메시지마다 1건 보냄
  - 연결은 유지되고 `ERROR` 프레임은 보내지 않음
- 버킷은 세션 속성에 둠: 연결이 끝나면 함께 사라지고, 한 연결의 상한이 다른 연결에 영향을 주지 않음
- 알림은 지금 `@SendToUser(broadcast = false)` 와 같은 길을 씀: 세션 id를 목적지로 하는 사용자 메시지
- 기각: 컨트롤러에서 세기(이미 대기열과 처리 스레드를 쓴 뒤임), 연결 닫기(다시 연결해 밀린 메시지를 보내는 정상 앱을 끊음), 사용자마다 세기(점검에서 연결마다로 정함)
- 수용 기준: AC8, AC9, AC10, AC11
- 수용 테스트 ID: AT-003
- 테스트: 새로 만듦(속도 상한을 다루는 기존 테스트 없음)

### REQ-004 구독 수 상한 (AC12~AC14)

- 요구사항: 연결마다 유지 중인 구독 id의 집합을 세션 속성에 둠
  - 이미 `max-subscriptions` 개를 유지 중일 때 새 id의 구독은 DB 조회 전에 `ChatSubscriptionLimitExceededException` ( `CHAT_SUBSCRIPTION_LIMIT_EXCEEDED` )으로 거절하고 지금 규칙대로 연결을 닫음
  - 검사를 통과한 구독의 id만 더하고, `UNSUBSCRIBE` 는 그 id를 뺌
  - 같은 id로 다시 구독하면 하나로 셈(브로커도 같은 id의 두 번째 구독을 무시함)
  - 오류 큐 구독도 셈
  - `id` 헤더가 없거나 비어 있는 `SUBSCRIBE` 는 `InvalidInputException` ( `INVALID_INPUT_VALUE` )으로 거절하고 연결을 닫음. STOMP 규격상 필수 값이고, 지금도 브로커가 그런 구독을 무시해 메시지를 받지 못하므로 정상 앱은 항상 보냄
  - `id` 가 없는 `UNSUBSCRIBE` 는 지금처럼 통과하고 집합은 바꾸지 않음
- 수용 기준: AC12, AC13, AC14
- 수용 테스트 ID: AT-004
- 테스트: 새로 만듦(구독 수를 다루는 기존 테스트 없음). id가 없는 구독의 거절도 확인함

### REQ-005 형식이 틀린 전송 본문 (AC15)

- 요구사항: `ChatController` 에 본문 해석 실패용 `@MessageExceptionHandler` 를 더함. 대상은 `MessageConversionException` 과 `MethodArgumentNotValidException` (messaging 패키지의 것, 본문 해석기가 빈 본문에 던짐)뿐임. 상위 타입 `MethodArgumentResolutionException` 은 본문이 아닌 인자의 서버 결함도 담으므로 잡지 않고 지금처럼 서버 오류로 남김
  - 보낸 연결의 오류 큐로 `ErrorResponse(INVALID_INPUT_VALUE)` . 본문의 내용은 응답과 로그에 싣지 않음
  - info 로그. error 로그를 남기지 않음
  - 공백뿐인 메시지와 1000자 초과는 지금 코드( `EMPTY_CHAT_MESSAGE` , `CHAT_MESSAGE_TOO_LONG` ) 그대로
- 수용 기준: AC15
- 수용 테스트 ID: AT-005
- 테스트: 새로 만듦(기존 `ChatControllerExceptionTest` 는 유니크 제약 위반만 다룸). 본문이 아닌 인자의 해석 실패가 서버 오류로 남는 것도 확인함

### REQ-006 설정과 오류 코드 (AC16)

- 요구사항: 아래 "확정 인터페이스"의 설정 4개와 `ErrorCode` 2개. 기본값은 `WebSocketProperties` 에 두고 `application.yml` 은 바꾸지 않음. 0이나 음수는 기동 때 실패함
- 수용 기준: AC16
- 수용 테스트 ID: AT-006
- 테스트: 기본값과 바인딩은 새로 만듦. 네 값을 모두 바꾼 컨텍스트에서 바꾼 상한과 시간이 실제로 적용되는지 확인하고, 네 값마다 0과 음수에서 기동이 실패하는지 확인함. 코드의 상태 값은 기존 `ErrorCodeStatusTest` 의 표에 2행을 더함(고침)

## 확정 인터페이스

### API 시그니처·DTO

- 설정(접두어 `app.websocket` )

| 키 | 타입 | 기본값 |
|---|---|---|
| `connect-timeout` | Duration | `10s` |
| `send-rate-per-second` | Long | `10` |
| `send-burst` | Long | `20` |
| `max-subscriptions` | Int | `10` |

- `WebSocketProperties` 의 프로퍼티: `connectTimeout` , `sendRatePerSecond` , `sendBurst` , `maxSubscriptions`
- `ErrorCode.CHAT_COMMAND_NOT_ALLOWED` : 400, "Chat command is not allowed"
- `ErrorCode.CHAT_SUBSCRIPTION_LIMIT_EXCEEDED` : 409, "Too many subscriptions on this connection"
- 앱에서 보이는 응답

| 상황 | 전달 | errorCode | 연결 |
|---|---|---|---|
| 허용 목록 밖의 표준 명령 | `ERROR` 프레임 | `CHAT_COMMAND_NOT_ALLOWED` | 닫힘 |
| 로그인 전의 구독, 전송, 구독 해제, 확인 응답 | `ERROR` 프레임 | `UNAUTHENTICATED` | 닫힘 |
| `id` 가 없는 구독 | `ERROR` 프레임 | `INVALID_INPUT_VALUE` | 닫힘 |
| 구독 상한 초과 | `ERROR` 프레임 | `CHAT_SUBSCRIPTION_LIMIT_EXCEEDED` | 닫힘 |
| 전송 상한 초과 | `/user/queue/errors` | `RATE_LIMIT_EXCEEDED` | 유지 |
| 형식이 틀린 본문 | `/user/queue/errors` | `INVALID_INPUT_VALUE` | 유지 |
| 로그인 시간 초과 | 종료 코드 1008, 사유 `CONNECT_TIMEOUT` | 없음 | 닫힘 |

- `ErrorResponse` 의 형식은 바꾸지 않음
- 수용 테스트는 WebSocket 연결과 설정, `ErrorCode` 로만 확인함. 내부 클래스의 생성자는 확정 인터페이스가 아님

### DB 스키마

변경 없음

## 바꿀 파일

- `chat/connection/ChatStompInterceptor.kt` : 허용 목록, 로그인 확인, 상한 호출
- `chat/connection/ChatSessionLimits.kt` (새 파일): 연결마다의 버킷과 구독 집합
- `chat/connection/ChatErrorQueueSender.kt` (새 파일): 보낸 연결의 오류 큐로 알림. `SimpMessagingTemplate` 은 지연 주입(인터셉터 → 템플릿 → 채널 → 인터셉터 순환)
- `chat/connection/ChatWebSocketSessionRegistry.kt` : 로그인 시간 제한
- `chat/connection/ChatSessionAttributes.kt` : 속성 이름 2개
- `chat/ChatController.kt` : 본문 해석 실패 처리
- `config/property/WebSocketProperties.kt` , `common/exception/ErrorCode.kt` , `common/exception/business/chat/` 의 예외 2개
- `.claude/rules/chat.md`
- 테스트: `ErrorCodeStatusTest` , 생성자가 바뀐 기존 인터셉터 테스트 2개, 새 테스트

## 마일스톤

1. 오류 코드, 설정, 허용 목록과 로그인 확인
2. 구독과 전송 상한, 로그인 시간 제한
3. 본문 해석 실패 응답, 규칙 문서
