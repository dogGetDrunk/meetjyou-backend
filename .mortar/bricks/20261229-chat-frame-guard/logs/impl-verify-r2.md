## Closure

- V-r1-01: closed — `.claude/rules/chat.md:34` documents the entry-rule allowlist and pre-auth/command rejections (`.claude/rules/chat.md:34-35`), per-connection send/subscription limits (`.claude/rules/chat.md:36-37`), and connect timeout (`.claude/rules/chat.md:38`), `.claude/rules/chat.md:54` documents malformed-body handling, and `.claude/rules/chat.md:14`, `.claude/rules/chat.md:40`, `.claude/rules/chat.md:53`, and `.claude/rules/chat.md:58` attribute CONNECT/SUBSCRIBE checks to `ChatConnectHandler` and `ChatSubscriptionHandler`, matching the checkout code (`ChatStompInterceptor.kt:30-96`, `ChatConnectHandler.kt:56`, `ChatSubscriptionHandler.kt:24-36`, `ChatSessionLimits.kt:21-32`, `ChatErrorQueueSender.kt:16-32`, `ChatWebSocketSessionRegistry.kt:36-101`, `ChatController.kt:57-62`, `WebSocketProperties.kt:6-32`).

No defects found.

## Follow-ups

- `.claude/rules/chat.md:36` describes the subscription limit and missing `id` rejection without naming `CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`, the blank-`id` check in `ChatSubscriptionHandler.subscribe`, or the `@Lazy` wiring of `SimpMessagingTemplate` in `ChatErrorQueueSender` (and `.claude/rules/chat.md:38` omits the exact bean name `messageBrokerTaskScheduler` and its `@Lazy` injection in `ChatWebSocketSessionRegistry`).
- `.claude/rules/chat.md:53` still names only `CONNECT / SUBSCRIBE` for `ChatStompErrorHandler` rejections, though `ChatStompInterceptor` now also rejects disallowed commands, unauthenticated frames, and non-`/pub/` `SEND` destinations through the same path.
- `.claude/rules/chat.md:54` omits the exact class names (`MessageConversionException` and messaging `MethodArgumentNotValidException`), which could help avoid accidentally catching `org.springframework.web.bind.MethodArgumentNotValidException` or `MethodArgumentResolutionException`.
- `.claude/rules/chat.md:36` does not mention that malformed-body `SEND` frames still consume a send-rate token (`ChatStompInterceptor.handleSend` runs before `ChatController`).
