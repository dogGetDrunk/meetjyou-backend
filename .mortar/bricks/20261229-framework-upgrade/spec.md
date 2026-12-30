# Spec

> Public repository: this file describes the behaviour after the change only.

## Background facts (checked 2026-12-30)

- Spring Framework 6.2.19 `StompSubProtocolHandler.handleMessageFromClient` keeps its own per-connection state. Before the inbound channel (and so before `ChatStompInterceptor`) it refuses, with an `IllegalStateException`: a CONNECT/STOMP on a connection that already has one, and any other frame, heartbeats and DISCONNECT included, on a connection without one. 6.2.1 passed all of these to the interceptor.
- The refusal reaches `ChatStompErrorHandler.handleClientMessageProcessingError(clientMessage, ex)`. The STOMP session id is written into the frame's headers right after the check, so a frame that reaches the error handler without a session id was refused by Spring's check and never reached our interceptor. Every later failure carries one. A frame that could not be parsed has `clientMessage == null`.
- When the error handler returns null, Spring sends nothing and leaves the connection open. When it returns an ERROR frame, Spring sends it and closes the connection. When it returns any other frame, a RECEIPT included, Spring sends it and leaves the connection open (`sendToClient` closes only after ERROR, the same in 6.2.1 and 6.2.19).
- The DISCONNECT that the server makes when a socket closes (`afterSessionEnded`) goes straight to the inbound channel, not through the new check, so it still reaches the interceptor and passes there.
- `ErrorDeliveringWebSocketSession` sends one ERROR frame and drops every later frame of that connection, so a client can never receive a second ERROR.
- On 6.2.1 a DISCONNECT before login went through the simple broker, whose acknowledgement Spring turns into: an ERROR frame with `message:Session closed.` and an empty body, then a close; or, when the DISCONNECT asked for a `receipt`, a RECEIPT frame with that `receipt-id`, without a close.
- Spring Boot 3.5.16 manages Tomcat 10.1.55, Flyway 11.7.2, Spring Security 6.5.11, Hibernate 6.6.53. Flyway 10.20.1 and 11.7.2 compute the same checksum for all 64 migration files (computed locally with both versions). Both create the same history table on MySQL; 11 only leaves out the explicit `ENGINE=InnoDB`, which is the server's default.

## 요구사항

### REQ-001 Versions

- 요구사항: `gradle.properties` sets `springBootVersion=3.5.16`. `build.gradle.kts` sets `extra["tomcat.version"] = "10.1.63"` beside the existing `testcontainers.version` override, with a comment saying why (Boot 3.5.16, the last free 3.5 release, manages 10.1.55) and when to delete it (once the Boot version in use manages the same or a newer Tomcat).
- 수용 기준: AC1. Without any `-P` option the runtime classpath holds Spring Boot 3.5.16 and `tomcat-embed-core`, `tomcat-embed-el`, `tomcat-embed-websocket` 10.1.63.
- 수용 테스트 ID: AT-001
- 테스트: new. No existing test looks at library versions. It reads them at run time (`SpringBootVersion.getVersion()`, `ServerInfo.getServerNumber()`, and the jar each Tomcat module's class was loaded from).

### REQ-002 Existing suites

- 요구사항: `./gradlew test build` and `./gradlew dockerTest` pass on the new versions. No existing expectation is changed, no test is removed or skipped. A failure is fixed in product code or build settings.
- 수용 기준: AC2 (gate and CI), AC3 (CI, which has Docker), AC12.
- 수용 테스트 ID: AT-002
- 테스트: existing suites as they are. AC12 is proven by the existing chat integration and acceptance tests (`ChatIntegrationTest`, `ChatFrameGuardAcceptanceTest`).

### REQ-003 Frames refused by Spring's own check get today's answer

- 요구사항: `ChatStompErrorHandler` recognises a frame refused before our interceptor (all of: the exception itself is an `IllegalStateException`, `clientMessage` is present, and `SimpMessageHeaderAccessor.getSessionId(clientMessage.headers)`, Spring's own header and never a client-supplied native one, is null) and answers by the rules of the entry check:

| Frame | Answer | Case |
|---|---|---|
| CONNECT, STOMP (the connection already has one) | ERROR `INVALID_INPUT_VALUE`, value `roomUuid`, close | AC4, AC5, AC10 |
| SUBSCRIBE, UNSUBSCRIBE, SEND, ACK, NACK | ERROR `UNAUTHENTICATED`, close | AC6 |
| Any other STOMP command | ERROR `CHAT_COMMAND_NOT_ALLOWED`, close | AC7 |
| DISCONNECT without `receipt` | ERROR `Session closed.` with an empty body, close | AC8 |
| DISCONNECT with `receipt` | RECEIPT with that id, connection left open as today: the client closes it, or the login time limit does with 1008 | AC8 |
| Heartbeat | nothing sent, connection left open until the login time limit closes it with 1008 | AC9 |

- The command rules stay in one place: the allowlist of `ChatStompInterceptor` is what decides, so a command added there later needs no second edit. The error handler answers CONNECT/STOMP, DISCONNECT and heartbeats itself, since the interceptor never refuses those for lacking a login. For every other STOMP command it asks the interceptor for the refusal of a frame without a logged-in session. It does not compare Spring's exception text.
- A frame without a command counts as a heartbeat only when its message type is `HEARTBEAT`; any other one stays `INTERNAL_SERVER_ERROR`.
- One answer per connection (AC10): the first ERROR is the only one a client gets, because `ErrorDeliveringWebSocketSession` drops everything after it. A frame that arrives after the refusal must not be processed either: no message is stored, no room is entered, and the bound room stays.
- `ChatConnectHandler.rejectIfAlreadyConnected` and the interceptor's own checks stay: Spring forgets a connection after it refused a CONNECT, so ours is still the guard for the frames that follow.
- Every other failure is answered as today: a parse failure and an unexpected exception raised in our checks stay `INTERNAL_SERVER_ERROR` and are logged at ERROR by our handler (AC11). A refused frame is logged at INFO as today; DISCONNECT and heartbeats are not logged by our handler.
- 수용 기준: AC4 to AC11
- 수용 테스트 ID: AT-003
- 테스트: existing `ChatFrameGuardAcceptanceTest`, `ChatStompFrameGuardIntegrationTest`, `ChatCustomConfigAcceptanceTest` (heartbeats only) as they are prove AC4 to AC9 and most of AC11; 18 of them fail on the new versions before the change. New tests only for what they do not send: the same-room second login in all four CONNECT/STOMP pairs and any different-room pair that is missing (AC4), each of ACK, NACK, UNSUBSCRIBE and DISCONNECT with `receipt` where missing, frames sent right after a refused login, in the same socket message and in the next one, after a refused first login and after a refused second one (AC10), and an unexpected exception during login staying `INTERNAL_SERVER_ERROR` (AC11).

### REQ-004 A database migrated by the old version

- 요구사항: no change to `db/migration` or the Flyway settings. The migration history written by Flyway 10.20.1 passes validation on the new version and nothing is applied again.
- 수용 기준: AC13
- 수용 테스트 ID: AT-004
- 테스트: new dockerTest. Existing ones only migrate an empty database with the current Flyway. A database from `SharedMySql.newMigratedDatabase()` gets the checksums that Flyway 10.20.1 computes, from the committed file `src/dockerTest/resources/flyway/history-flyway-10.20.1.tsv` (tab-separated, no header: version, description, script, checksum; 64 rows), written over its `flyway_schema_history` rows with the same version. The file was generated with Flyway 10.20.1 before the version change and is never regenerated. Until the implementation starts it lies in this brick's folder under the same file name; the implementation adds an identical copy at the path above, and the test reads it from the class path (`/flyway/history-flyway-10.20.1.tsv`). The test fails unless every row of the file matches exactly one history row with the same version, description and script. Then a Flyway configured like the application (location `classpath:db/migration`, `baselineOnMigrate`, baseline version 1) validates and migrates it: 0 migrations executed, history rows unchanged. Migrations newer than the file keep the row they have, so later migrations do not break the test.

### REQ-005 HTTP answers to requests the framework refuses

- 요구사항: same status and same `ErrorResponse` body as before the upgrade.

| Request | Status | `errorCode` |
|---|---|---|
| Unknown path, authenticated | 404 | `NOT_FOUND` |
| Existing path, unsupported method, authenticated | 405 | `METHOD_NOT_ALLOWED` |
| Broken JSON body on a public POST | 400 | `INVALID_INPUT_VALUE` |
| Malformed UUID in a path, authenticated | 400 | `INVALID_INPUT_VALUE` |
| Private path without a token | 401 | `MISSING_AUTHORIZATION_HEADER` |

- The whole body is compared: `status`, `errorCode`, `message` (the 404 and 401 rows carry the message of their `ErrorCode`; the 405 row and both 400 rows carry the standard HTTP reason phrase, `Method Not Allowed` and `Bad Request`, which `GlobalExceptionHandler.handleExceptionInternal` uses), and `values` as the current version returns them (an empty list where there is no value).
- 수용 기준: AC14
- 수용 테스트 ID: AT-005
- 테스트: existing tests cover some of these as unit tests of `GlobalExceptionHandler`; a new test sends real HTTP requests, since the embedded server and the filter chain are what changes. Expected values are the ones the code before the upgrade returns; the test passes both before and after the version change.

### REQ-006 Rule document

- 요구사항: `.claude/rules/chat.md` says that Spring 6.2.19 refuses these frames first, that `ChatStompErrorHandler` answers them by the interceptor's rules, and drops the sentence that Spring passes a second CONNECT through. It also says why `ChatConnectHandler.rejectIfAlreadyConnected` must stay: Spring forgets the connection once it refused a second CONNECT. The brick session asks for this change with the engine's rule-document request (`--kind rule-docs`) in milestone 4, since it cannot write `.claude/` itself.
- 테스트: none (document)

## 확정 인터페이스

### API 시그니처·DTO

- No HTTP or STOMP contract changes. No new `ErrorCode`.
- `src/dockerTest/resources/flyway/history-flyway-10.20.1.tsv` as described in REQ-004.

### DB 스키마

- No change.

## 마일스톤

1. Fixture for REQ-004 generated with Flyway 10.20.1 (done, in the brick folder)
2. Acceptance tests by the tester
3. The fixture's copy under `src/dockerTest/resources/flyway/`, then REQ-001 and REQ-003 together, so no commit leaves the chat answers changed
4. REQ-006, gate, verification, PR (CI runs dockerTest)

## Accepted side effects

- Spring itself logs one ERROR line when it refuses a frame other than CONNECT and SUBSCRIBE. Heartbeats and DISCONNECT before login now cause such a line. Hiding that logger would also hide real send failures, so it stays; the login time limit bounds how long a connection can do it.
