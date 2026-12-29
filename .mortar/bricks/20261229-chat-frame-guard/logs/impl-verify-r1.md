### V-r1-01 Required `.claude/rules/chat.md` update is missing

- **Kind**: Requirement in the intent's included scope and spec's change list not implemented
- **Grounds**:
  - `intent.md` (`## 포함 범위`): "`.claude/rules/chat.md` 갱신"
  - `spec.md` (`## 바꿀 파일`): "- `.claude/rules/chat.md`"
  - `spec.md` (`## 마일스톤`): "3. 본문 해석 실패 응답, 규칙 문서"
  - `diff.patch` contains no diff entry for `.claude/rules/chat.md`, and `.claude/rules/chat.md` in the checkout still reflects only the pre-change behavior: it has no mention of the command allowlist / `CHAT_COMMAND_NOT_ALLOWED`, pre-auth rules (`DISCONNECT` / heartbeat / `UNAUTHENTICATED`), the connect timeout (`CONNECT_TIMEOUT` on `messageBrokerTaskScheduler`), per-connection send rate limiting (`RATE_LIMIT_EXCEEDED`, `ChatSessionLimits`, `ChatErrorQueueSender`), per-connection subscription limits (`CHAT_SUBSCRIPTION_LIMIT_EXCEEDED`, required `id` header on `SUBSCRIBE`), or malformed-body exception handling (`MessageConversionException` / messaging `MethodArgumentNotValidException` → `INVALID_INPUT_VALUE`), and it still attributes CONNECT/SUBSCRIBE checks directly to `ChatStompInterceptor` instead of `ChatConnectHandler` and `ChatSubscriptionHandler`.
- **Decision broken**: `intent.md` (`## 포함 범위`), `spec.md` (`## 바꿀 파일`, `## 마일스톤`)
- **Impact**: Future edits in `chat/` will lack the updated module rules covering the allowlist, connect timeout scheduler choice, lazy messaging template wiring, per-connection limits, malformed-body handling boundary, and handler split, increasing the risk of regressions.

## Follow-ups

- `ChatSubscriptionHandler.subscribe` calls `validateSubscriptionSlot` before `validateDestination` and calls `addSubscription` only afterward without reserving the slot, so concurrent `SUBSCRIBE` frames on the same session could race past `maxSubscriptions`.
- `ChatLimitsAcceptanceTest.kt` tests missing/blank `id` on `SUBSCRIBE` only with 0 active subscriptions, not while already at `max-subscriptions` (though `ChatSubscriptionHandler.subscribe` does implement the `id`-first order recorded in `decisions.md` for `acceptance-tests-r1 Q1`).
- `ChatWebSocketSessionRegistry` stores the `ScheduledFuture` in `connectTimeouts` inside `afterConnectionEstablished` without guarding against a concurrent `afterConnectionClosed` running first; if that occurs, the entry remains in the map until the timeout fires (where `!session.isOpen` turns it into a no-op and removes it).
