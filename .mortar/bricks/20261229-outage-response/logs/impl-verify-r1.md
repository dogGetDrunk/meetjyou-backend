### V-r1-01 `.claude/rules/auth.md` changed without an approved rule-document change request

- **Kind:** rule-document change with no approved request (a change outside approved scope for rule documents)
- **Grounds:**
  - `.claude/rules/auth.md` lines 23 and 27 (diff hunk `@@ -20,10 +20,11 @@`): adds the bullet `No database connection is not a bad token` describing `JwtAuthFilter` handing non-`BusinessException` errors to the global handler (503 `DATABASE_UNAVAILABLE`), and updates the `Apple JWKS` bullet to document `ProviderJwkSources`, rate-limit behavior (known kid valid, unknown kid rejected, no usable set → 503), and `BoundedHttpTransport` (3 s connect/read).
  - Prompt rule-document review ledger: `` `.claude/rules/auth.md`: no approved request for its present text ``.
  - Note on text precision: line 27 writes `"with no such set it is a provider outage (503) on every lookup"`, which relies on the preceding `"while the outage tolerance allows"` clause to cover the expired-set (`>= outageTolerance`) branch required by `REQ-002` and `C-r1-02`.
  - Although `intent.md` (포함 범위: `"규칙 문서 갱신: .claude/rules/auth.md, 삭제 규칙이 적힌 모듈 규칙"`) and `spec.md` (`REQ-008`) plan this update, no approved rule-change request is recorded for the present text.
- **Decision it breaks:** Rule-document approval check (`## Rule documents this brick changed`: report `"a change that has no approved request"`), `REQ-008`.
- **Impact:** Unapproved rule text is committed to `.claude/rules/auth.md`, which governs future agent work under `**/auth/**` and `**/config/SecurityConfig.kt`.

### V-r1-02 `.claude/rules/user.md` changed without an approved rule-document change request

- **Kind:** rule-document change with no approved request (a change outside approved scope for rule documents)
- **Grounds:**
  - `.claude/rules/user.md` line 20 (diff hunk `@@ -17,7 +17,7 @@`): updates the `Purge` bullet from `"profile image deleted first (outside the transaction)"` to `"profile image files of every target deleted first, whatever hasProfileImage says (outside the transaction; a target whose delete fails waits for the next day)"`.
  - Prompt rule-document review ledger: `` `.claude/rules/user.md`: no approved request for its present text ``.
  - Although `intent.md` (포함 범위: `"규칙 문서 갱신: .claude/rules/auth.md, 삭제 규칙이 적힌 모듈 규칙"`) and `spec.md` (`REQ-008`) plan updating the module rule for purge deletion behavior, no approved rule-change request is recorded for the present text.
- **Decision it breaks:** Rule-document approval check (`## Rule documents this brick changed`: report `"a change that has no approved request"`), `REQ-008`.
- **Impact:** Unapproved rule text is committed to `.claude/rules/user.md`, which governs future agent work under `**/user/**`.

## Follow-ups

- `src/main/java/com/dogGetDrunk/meetjyou/auth/social/apple/AppleJwksCache.kt`: the class KDoc still mentions `Nimbus [JWKSourceBuilder]` even though the builder chain moved to `ProviderJwkSources`.
- `src/main/java/com/dogGetDrunk/meetjyou/auth/social/ProviderJwkSources.kt`: `RecordingJwkSetSource` stores the `currentTime` parameter supplied by Nimbus while `LastKnownKeysJwkSource.isUsable` compares it against `System.currentTimeMillis()`, which would diverge if a caller or test used a non-wall-clock time source.
- `src/main/java/com/dogGetDrunk/meetjyou/common/exception/GlobalExceptionHandler.kt`: as already noted in `decisions.md`, a cyclic exception cause chain dispatched through Spring MVC triggers `StackOverflowError` before `handleDatabaseFailure` runs, though `isDatabaseConnectionFailure()` itself guards against cycles.
