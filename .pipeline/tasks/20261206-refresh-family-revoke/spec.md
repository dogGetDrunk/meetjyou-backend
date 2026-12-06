# Spec

Scope: refresh-token reuse detection and logout revoke only the login session (token family) the presented token belongs to, identified by a new nullable `refresh_token.session_id` column. Legacy rows (`session_id IS NULL`, issued before deploy, ≤ 30 days) keep today's behavior. No API, response, error code or JWT claim change.

## Requirements

### REQ-001 Session id on every new refresh-token row (intent criterion 5)

- Requirement: `RefreshToken` gets `sessionId: UUID?` (column `session_id`, `CHAR(36)`, `@JdbcTypeCode(Types.VARCHAR)`, `updatable = false`). The constructor parameter has no default, so every caller states it. `TokenPairIssuer.issue(user, rotatedFrom)` sets it to `rotatedFrom?.sessionId ?: UUID.randomUUID()`: login, sign-up (both `SocialRegistrationService` paths), and a rotation from a legacy token start a new session; a rotation from a token with a session id inherits it. `DevUserAuthService.issueTokenPair` is replaced by `TokenPairIssuer.issue(user)` (it duplicated it), so `TokenPairIssuer` is the only production code that constructs `RefreshToken`.
- Acceptance: (a) two `issue(user)` calls produce two different non-null session ids; (b) `issue(user, rotatedFrom = r)` with `r.sessionId = S` saves a row with `S`; (c) `issue(user, rotatedFrom = legacy)` with null session id saves a row with a new non-null id; (d) dev token issue goes through `TokenPairIssuer`; (e) the grace retry rotates from the replacement and inherits the replacement's session id; (f) a normal rotation inherits the presented token's session id.
- Acceptance test ID: AT-001
- Tests:
  - New `src/test/.../user/TokenPairIssuerTest.kt` for (a)(b)(c): no test of `TokenPairIssuer` exists; the services' tests mock or bypass it.
  - `DevUserAuthServiceTest` changed for (d): the constructor now takes `TokenPairIssuer`; its existing cases assert on the issued response through a real `TokenPairIssuer` over the mocked repository, plus a saved-row capture asserting a non-null session id.
  - `UserAuthServiceTest` changed for (e)(f): the existing "유효한 토큰이고 DB 레코드가 정상이면" and "revoked이지만 grace window 안의 최신 교체 토큰(N-1)이면" cases capture the saved row and assert its session id equals the presented/replacement token's.
  - `RefreshTokenFixtures.refreshToken` gains `sessionId: UUID? = UUID.randomUUID()`; legacy cases pass `null`.
- Enforcement (C-r1-03): production constructions of `RefreshToken` today are `TokenPairIssuer.issue` and `DevUserAuthService.issueTokenPair` only (`LoadTestTokenService.issueToken` issues an access token and stores no refresh row). After the change only `TokenPairIssuer` constructs it. A new `ConventionTest` case fails when any production file other than `user/TokenPairIssuer.kt` and the entity file calls the `RefreshToken(` constructor (regex excludes `GeneratedRefreshToken(`, `isRefreshToken(`, the class declaration). New test because no existing check restricts where an entity is constructed; red check: temporarily keep the old `DevUserAuthService` construction and confirm the case fails. The constructor parameter stays `UUID?` (no default) because legacy unit fixtures need null; a persist-time null check was rejected because a missed path would then fail logins instead of falling back to the old revocation scope.

### REQ-002 Reuse detection revokes only that session (intent criteria 1, 2, 4)

- Requirement: in `UserAuthService.resolveActiveRecord`, the reuse branch calls a private `revokeSessionOf(record)`: session id present → `refreshTokenRepository.revokeAllBySessionId(sessionId, Instant.now())`; null → `revokeAllByUser(record.user)` (today's behavior). The log line adds the session id (`null` for legacy). `noRollbackFor = RefreshTokenReuseDetectedException` and the grace branch are unchanged.
- New repository method: `@Modifying @Query("update RefreshToken r set r.revoked = true, r.revokedAt = :now where r.sessionId = :sessionId and r.revoked = false") fun revokeAllBySessionId(sessionId: UUID, now: Instant): Int`. `revoked = false` keeps `revoked_at` and `replaced_by_jti` of already-revoked rows (chain links and grace evidence). `revokedAt` is set so the row records when it was cut; `replacedByJti` stays null, so the grace path never accepts these rows.
- Acceptance: (a) reuse of a token with session id S outside grace → every non-revoked row of S is revoked, a token of another session S2 of the same user still refreshes successfully; (b) same after 12 rotations of S (above the 10-hop cap of the logout chain walk), reusing the first token; (c) reuse of a legacy token (null session id) revokes every token of the user, including rows that have a session id; (d) the reuse revocation is committed although the request fails.
- Acceptance test ID: AT-002
- Tests:
  - `UserAuthServiceTest` changed: "revoked이고 grace window를 벗어났으면" and "revoked이고 교체 토큰도 이미 소진됐으면(재사용 공격)" now verify `revokeAllBySessionId(S, any())` once and `revokeAllByUser` never. New case "세션 번호 없는 옛 토큰이 grace window 밖에서 재사용되면" verifies `revokeAllByUser(user)` once: no existing case covers a null session id.
  - `RefreshTokenRotationConcurrencyDockerTest` changed: "A → B → C로 두 번 회전된 상태에서 / A를 다시 쓰면" becomes a chain of 12 rotations with a second login session of the same user; asserts no valid token left in S, the other session's token still refreshes (b, a, d — d because the service runs in its own transaction and the count is read after it failed). New docker case for (c): legacy rows inserted by JDBC with `session_id = NULL` plus a session-id row of the same user; reusing the legacy old token leaves the user with 0 valid tokens. MySQL is needed because the bulk UPDATE's matching and the committed state after a failed request are what is checked.

### REQ-003 Logout revokes only that session (intent criterion 3, 4)

- Requirement: `UserAuthService.logout`: after `lockPresentedRecord`, session id present → `revokeAllBySessionId(sessionId, now)` (no chain walk, any chain length); null → today's code (`findChainHeadForUpdate`, over-cap fallback `revokeAllByUser`). The KDoc is updated to say why.
- Acceptance: (a) logout with a token of S revokes every non-revoked row of S whatever the chain length, keeps `replaced_by_jti` links and earlier `revoked_at` values, and another session of the same user still refreshes; (b) a refresh with the logged-out token afterwards fails (reuse) and the other session still refreshes; (c) logout racing a refresh of the same token still leaves 0 valid tokens in S and the chain link intact (existing docker case); (d) legacy logout behaves as today (chain head revoked, over-cap → user-wide).
- Acceptance test ID: AT-003
- Tests:
  - `UserAuthServiceTest` changed: "유효한 토큰이고 DB 레코드가 존재하면" and "이미 다음 토큰으로 회전된 토큰이면" verify `revokeAllBySessionId` and no chain lookup beyond the presented jti; "이미 로그아웃된(교체 없이 폐기된) 토큰이면" keeps asserting the presented row is untouched (the bulk update filters `revoked = false`); "체인이 상한보다 길게 이어지면" uses legacy (null) fixtures and keeps verifying `revokeAllByUser` (d). A new legacy case "세션 번호 없는 옛 토큰이 회전된 상태면" keeps the chain-head behavior covered (moved from the old rotated case, whose checks move to the session-id path).
  - `RefreshTokenRotationConcurrencyDockerTest` changed: "A가 이미 B로 회전된 상태에서 / A로 logout하면" becomes 12 rotations + another session; asserts 0 valid in S, other session refreshes, `replaced_by_jti` of A is still B (a). New docker case for (b). Existing "refresh와 logout이 겹치면" unchanged (c); it now runs on session-id rows.
  - Legacy MySQL coverage kept (C-r1-02): legacy variants of the two logout docker cases ("A가 이미 B로 회전된 상태에서 / A로 logout하면" and "refresh와 logout이 겹치면"), with the initial token inserted with `session_id = NULL`. Rotating a legacy token produces a row with a new session id (REQ-001 c), so the legacy logout walks the chain from a null-session row to that head exactly as today; assertions are the original ones (0 valid tokens for the user, chain link kept, contender waited on a lock). These keep the chain-hop `FOR UPDATE` order covered on MySQL while legacy rows exist.

### REQ-004 Concurrency (intent criteria 6, 7)

- Requirement: no new locking code. Lock order stays: presented row first (`findForUpdateByJti`), then the session's rows via the bulk UPDATE's index scan ("session scan"). Analysis:
  - Ordering premise (C-r1-01): `refresh_token.id` is `BIGINT AUTO_INCREMENT` (V2), and the InnoDB secondary index `idx_refresh_token_session_id` orders entries by `(session_id, id)`. A rotation always inserts a row with a larger id than the head it rotates from, so the new entry lands after the head in S's index range. A session scan waiting on the head's record lock has not locked any gap after it, so the insert never waits on the scan.
  - Rotation of head B (T2, holds B, inserts C in S) vs reuse of old A (T1): T1 locks A, its UPDATE scans `session_id = S` in index order and waits on B; after T2 commits it reads B (now revoked, skipped) and C (inserted, current read) and revokes C. Expected: rotation succeeds, reuse fails with `RefreshTokenReuseDetectedException` and commits; 0 valid in S.
  - Reuse (T1) first, rotation of B (T2) second: T2 waits on B's row lock; after T1 commits, B is revoked with `replaced_by_jti` null → grace returns null → T2 is treated as reuse (revokes S again, 0 rows) and fails with `RefreshTokenReuseDetectedException`. Expected: 0 valid in S.
  - Rotation never scans, so it takes no part in a deadlock with a session scan (premise above).
  - Accepted deadlocks (C-r1-04): any two session scans of the same S that start from different presented rows: reuse vs reuse, reuse vs session-id logout, logout vs logout. Each holds its own presented row and scans into the other's. Under the project concurrency rule (CLAUDE.md "Concurrency bugs": rare races from unnatural overlaps → full rollback + 409 `CONCURRENT_REQUEST_CONFLICT`, alert kept) no structural prevention is added. Remaining state: the survivor's UPDATE revokes every non-revoked row of S, so S ends with 0 valid tokens whichever side loses; the loser's own revocation is redundant. Not tested (no prevention to guard), recorded in `auth.md`.
- Acceptance: (a) in both orders above S ends with 0 valid tokens, the contender's outcome is the expected one named above, and the other session of the same user is untouched; (b) every existing `RefreshTokenRotationConcurrencyDockerTest` case passes; (c) the contender really waited on a lock.
- Acceptance test ID: AT-004
- Tests: two new cases in `RefreshTokenRotationConcurrencyDockerTest` using `contend` (holder = rotation of the head / contender = reuse of an old token whose `revoked_at` was moved 60 s back by JDBC; and the reverse, holder = reuse wrapped in `runCatching` so the holder transaction commits under `noRollbackFor`). No existing case races reuse against rotation.

### REQ-005 Migration (intent criterion 8)

- Requirement: `V55__add_refresh_token_session_id.sql`: `ALTER TABLE refresh_token ADD COLUMN session_id CHAR(36) NULL, ADD INDEX idx_refresh_token_session_id (session_id);`. No backfill. If #344's migration merges first, renumber to the next free version (file and the test constants).
- Acceptance: on MySQL, migrating to V54, inserting a refresh-token row, then migrating to V55 succeeds; the existing row has `session_id` NULL; the index exists; the entity column width matches (`EntityColumnWidthDockerTest` passes unchanged).
- Acceptance test ID: AT-005
- Tests: new `src/dockerTest/.../user/RefreshTokenSessionIdMigrationDockerTest.kt` following `UserEmailNullableDockerTest` (partial Flyway target). H2 builds its schema from the entities and never runs Flyway, so only a MySQL test sees the migration. `EntityColumnWidthDockerTest` as is.

### REQ-006 Module rules (intent criterion 9)

- Requirement: `.claude/rules/auth.md`: replace the "Open issue: reuse detection revokes every session" line and update the "Refresh rotation concurrency" bullet: session id rule (set only in `TokenPairIssuer`, new at login/sign-up/legacy rotation, inherited on rotation), reuse and logout revoke `session_id` rows, legacy null rows keep user-wide reuse revocation and the chain-walk logout until they expire, withdrawal still revokes all sessions. The "locks follow chain order, deadlock-free" sentence is limited to the legacy chain walk; the session scan's accepted deadlocks (every pair of session scans from different presented rows, REQ-004) → 409 `CONCURRENT_REQUEST_CONFLICT`, alert kept, S still ends fully revoked; a `ConventionTest` case keeps `RefreshToken` construction in `TokenPairIssuer`.
- Acceptance: the rule file states the above, no line numbers.
- Acceptance test ID: AT-006
- Tests: none (document); checked in self-review.

## STRIDE (auth change)

| Category | Applies | Assessment |
|---|---|---|
| Spoofing | No change | A token is still accepted only with a valid signature, a stored row and a matching `userUuid` claim (`UserAuthService.refreshToken`). |
| Tampering | No | The session id lives only in the DB row, never in the JWT or a request; a client cannot pick which session gets revoked. |
| Repudiation | Improved | Reuse log line carries user uuid and session id. |
| Information disclosure | No | Session id is not returned in any response or log beyond the server log. |
| Denial of service | Reduced | A leaked token can now end only its own session, not every device of the user. Bulk UPDATE cost is bounded by one session's rows via `idx_refresh_token_session_id`. |
| Elevation of privilege | No | Role and user binding unchanged; legacy rows fall back to the stricter user-wide revocation. |

## Fixed interfaces

### API signatures and DTOs

- No HTTP API, DTO, error code or JWT claim change.
- `RefreshTokenRepository.revokeAllBySessionId(sessionId: UUID, now: Instant): Int` (new).
- `RefreshToken(jti, user, expiresAt, sessionId: UUID?)`; `sessionId` has no default. `revoked`, `revokedAt`, `replacedByJti` move to body properties (start empty, changed by `revoke()` or bulk revocation); test fixtures set them after construction.
- `DevUserAuthService(userRepository, tokenPairIssuer)` replaces `(userRepository, jwtProvider, refreshTokenRepository)`.

### DB schema

- `refresh_token.session_id CHAR(36) NULL`, index `idx_refresh_token_session_id`.

## Milestones

1. Migration, entity, repository, `TokenPairIssuer`, `DevUserAuthService` + unit tests (REQ-001, REQ-005 file).
2. Reuse and logout paths + unit tests (REQ-002, REQ-003).
3. Docker tests (REQ-002 to REQ-005), run locally with `./gradlew dockerTest` (the gate runs `test build` only; CI runs `dockerTest`).
4. `auth.md` (REQ-006).
