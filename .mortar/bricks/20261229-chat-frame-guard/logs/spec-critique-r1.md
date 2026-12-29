### C-r1-01 Unspecified handling of missing or blank `id` header on `SUBSCRIBE` / `UNSUBSCRIBE`

- **Grounds**: `spec.md` (REQ-004) states: "연결마다 유지 중인 구독 id의 집합을 세션 속성에 둠", "이미 `max-subscriptions` 개를 유지 중일 때 새 id의 구독은 DB 조회 전에 `ChatSubscriptionLimitExceededException` (`CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`)으로 거절하고 지금 규칙대로 연결을 닫음", and "검사를 통과한 구독의 id만 더하고, `UNSUBSCRIBE` 는 그 id를 뺌". It does not specify behavior when the STOMP `id` header (`subscriptionId`) is absent or blank.
- **Impact**: `StompHeaderAccessor.subscriptionId` is nullable. Leaving this unspecified forces an arbitrary implementation choice: ignoring a missing `id` allows bypassing `max-subscriptions` (violating G2 and AC13), normalizing missing IDs to one shared key collapses distinct subscriptions into a single slot, and rejecting it requires choosing an `ErrorCode` not stated in the spec.
- **Suggested fix**: For the main designer to decide and state explicitly in REQ-004 how missing or blank `id` headers are handled on both `SUBSCRIBE` and `UNSUBSCRIBE` (including the `ErrorCode` and close behavior if rejected, plus a corresponding test case).

### C-r1-02 Missing test coverage for runtime overrides (AC16) and zero/negative startup failure (REQ-006)

- **Grounds**:
  - `intent.md` (AC16) requires testing: "설정을 따로 주지 않음 / 네 값을 설정으로 바꿈 | 10초, 초당 10건, 순간 20건, 구독 10개 / 바꾼 값이 적용됨".
  - `spec.md` (REQ-006) adds the requirement "0이나 음수는 기동 때 실패함", yet its test plan states only: "기본값과 바인딩은 새로 만듦. 코드의 상태 값은 기존 `ErrorCodeStatusTest` 의 표에 2행을 더함(고침)".
  - `spec.md` (REQ-002) specifies testing a short `connect-timeout` in a context, while REQ-003 and REQ-004 do not specify testing overridden values for `send-rate-per-second`, `send-burst`, or `max-subscriptions`.
- **Impact**:
  1. Property-binding tests prove only that `WebSocketProperties` binds the four keys; they do not verify that `ChatStompInterceptor` / `ChatSessionLimits` actually apply overridden `send-rate-per-second`, `send-burst`, and `max-subscriptions` at runtime instead of hardcoded defaults.
  2. The fail-fast startup rule for zero/negative values has no planned test for any of the four properties—particularly important for `connect-timeout: Duration`, where standard Jakarta `@Positive` does not validate `java.time.Duration`.
- **Suggested fix**: Extend the test plan in REQ-003/REQ-004 (or REQ-006) to verify runtime behavior when `send-rate-per-second`, `send-burst`, and `max-subscriptions` are overridden (matching REQ-002's `connect-timeout` test), and add tests verifying startup failure for zero and negative values on all four properties.

### C-r1-03 Unscoped `MethodArgumentResolutionException` handler can mask server-side bugs as `INVALID_INPUT_VALUE`

- **Grounds**:
  - `CLAUDE.md` (Error responses): "Malformed input is turned into a 4xx where that input is parsed (path type, DTO, token parser). Rejected: a global `IllegalArgumentException` → 400 handler, which would report server bugs as client errors".
  - `spec.md` (REQ-005): "`ChatController` 에 본문 해석 실패용 `@MessageExceptionHandler` 를 더함. 대상은 `MessageConversionException` 과 `MethodArgumentResolutionException` (빈 본문)" and "info 로그. error 로그를 남기지 않음".
- **Impact**: `MethodArgumentResolutionException` is thrown for any failed argument resolution on a `@MessageMapping` handler—not only an empty `@Payload` body. Catching it unconditionally in `ChatController` downgrades server-side signature, header, or resolver bugs to `INVALID_INPUT_VALUE` with an `info` log and no `error` log.
- **Suggested fix**: Scope the `MethodArgumentResolutionException` handling in REQ-005 to payload-body resolution failures (for example, checking the failed `methodParameter` carries `@Payload` / represents the message body) so non-payload resolution failures propagate as server errors, and note that boundary in REQ-005's tests.
