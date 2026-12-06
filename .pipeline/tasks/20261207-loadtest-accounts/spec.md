# Spec

> Intent: batch issuance of load-test tokens for numbered synthetic accounts (option A), cap 2,000, token lifetime left to the existing `LOAD_TEST_TOKEN_TTL_MILLIS` setting.
> Human decision (2026-12-07): intent success criterion 3 says "403"; the existing rejection is 401 `AUTHENTICATION_FAILED`. Read as "the same rejection as the existing single issue" (see decisions.md).

## 요구사항

### REQ-001 Batch issue for numbered synthetic accounts

- Requirement: `POST /api/v1/internal/load-test-tokens` with header `X-Load-Test-Secret` and body `{"count": N}` returns one access token per account for accounts 1..N, with each account's `userUuid`, and one `expiresAt`. Account i is the user whose social account is (KAKAO, `loadtest-` + i zero-padded to 7 digits), nickname `lt-` + the same 7 digits (10 chars). Existing accounts are reused, only missing ones are created (with the social row, role USER, email null). Resolution per number: (1) social account (KAKAO, `loadtest-%07d`), one batch query; (2) numbers not found there: user with nickname `lt-%07d`, one batch query — found means a synthetic account whose social row was removed (e.g. by a cleanup tool), so the social row is added back and the user reused; (3) otherwise created. Step 2 cannot reach a real account: `-` is outside every nickname pattern (`RegistrationRequest`, `DevRegisterRequest`, `UserUpdateRequest`) Tokens are signed with `JwtProvider.generateAccessToken(uuid, role, props.ttlMillis)`, `expiresAt = now + ttlMillis`
- Acceptance (intent criteria 1, 2, 8):
  - N distinct `userUuid`s, in account-number order; each token's subject is that uuid and authenticates that user on a protected endpoint (`GET /api/v1/users/me/profile` → 200 with that uuid)
  - Same N again → same uuids in the same order, `user` row count unchanged. Larger M > N → first N uuids unchanged, only M − N users created
  - `expiresAt` follows `ttlMillis` (two different settings give the matching expiry)
- Test ID: AT-001, AT-002, AT-008
- Tests:
  - AT-001 new `LoadTestTokenBatchIntegrationTest` (SpringBootTest + MockMvc, H2): real HTTP path proves controller wiring, `SecurityConfig` permitAll, JSON shape and that a returned token authenticates on `/users/me/profile`. New because no existing test calls the load-test endpoint over HTTP or checks a token against the auth filter (`LoadTestTokenIntegrationTest` calls the service with a mocked `JwtProvider`)
  - AT-002 same new integration spec: reuse and incremental creation need real JPA queries (the `IN` lookup), which the mocked unit tests cannot prove
  - AT-008 `LoadTestTokenServiceTest` (changed: new `when` cases for the batch method with a mocked `JwtProvider`, asserting the `ttlMillis` passed to it and `expiresAt` for two property values). Unit level because it only checks arithmetic on the property; the existing single-issue cases stay as they are

### REQ-002 Same gate as the single issue

- Requirement: the batch path checks `props.enabled` and the secret exactly like `issueToken` (shared private check, constant-time compare) before reading `count` or touching the DB. Rejection throws `LoadTestTokenForbiddenException` (401 `AUTHENTICATION_FAILED`). After the gate, `count < 1` or `count > 2000` throws `LoadTestTokenCountOutOfRangeException` (`InvalidInputException`, `INVALID_INPUT_VALUE`, 400). No new `ErrorCode`
- Acceptance (intent criterion 3): disabled, missing secret, wrong secret → 401 and no user created; count 0, −1, 2001 → 400 and no user created; count 1 and 2000 accepted
- Test ID: AT-003
- Tests: `LoadTestTokenServiceTest` (changed: new cases for the batch method; `verify(exactly = 0)` on `userRepository.saveAll`/`save` and on the lookup for each rejection; boundary values 0, 1, 2000, 2001 by equivalence partitioning and boundary analysis). The HTTP status mapping of both exceptions is already pinned by `ErrorCodeStatusTest`; AT-001's integration spec adds one 401 case over HTTP so the endpoint is proven to reject through the real handler

### REQ-003 Namespace isolation

- Requirement: the batch path derives every external id it reads or writes from the account number only (`loadtest-%07d`, provider KAKAO). It never looks up or issues for any other identity
- Acceptance (intent criterion 4): with a real-shaped user (KAKAO, numeric external id) and the `loadtest-synthetic` user present, a batch issue returns neither uuid and leaves both rows (nickname, preferences) unchanged; every user the batch returns has exactly one social account, KAKAO with a `loadtest-` prefix. A synthetic user `lt-0000002` saved without a social row is reused (same uuid) and gets KAKAO `loadtest-0000002` back
- Test ID: AT-004
- Tests: new cases in `LoadTestTokenBatchIntegrationTest` (needs real data and queries; no existing test covers the batch path)

### REQ-004 Rate limit

- Requirement: `AuthRateLimitFilter.LIMITED_PATHS` gets `/api/v1/internal/load-test-tokens` → 5 per minute per IP
- Acceptance (intent criterion 5): 5 requests pass, the 6th gets 429. Only AT-005 exercises the limit: `LoadTestTokenBatchIntegrationTest` sends every request with its own `remoteAddr` (helper with a counter), so its cases never share a bucket whatever their order or the cached context
- Test ID: AT-005
- Tests: `AuthRateLimitFilterTest` (changed: one new `when` for the new path, same shape as the login case). New case rather than editing the login case so the login check stays as it is

### REQ-005 Required preferences

- Requirement: created accounts get GENDER O, AGE TWENTY, PERSONALITY INTROVERTED; existing accounts get only the missing required types on each issue. One shared helper `fillMissingRequiredPreferences(users: List<User>)` serves both the single and the batch path: one `findAllByUser_IdIn` for all ids, one `findAllByTypeIn` for the catalog, one `saveAll`
- Acceptance (intent criterion 6): after a batch issue every returned account has the three required types; an account that had only PERSONALITY BOLD gets GENDER and AGE added and keeps BOLD
- Test ID: AT-006
- Tests: new case in `LoadTestTokenBatchIntegrationTest`. Existing `LoadTestTokenIntegrationTest` and `LoadTestTokenServiceTest` single-issue cases stay as they are and keep proving the single path after the helper is generalized

### REQ-006 MySQL limits

- Requirement: 2,000 accounts can be created on MySQL with `nickname VARCHAR(10) UNIQUE` and the social-identity unique index
- Acceptance (intent criterion 7): a batch issue of 2,000 on a fresh Flyway-migrated MySQL succeeds, the users with nickname `lt-%` are exactly `lt-0000001`..`lt-0002000` (2,000 rows, namespace count, not the whole table: Flyway may seed other rows) and KAKAO `loadtest-0______` social rows number 2,000, and a second call leaves both counts unchanged. The spec owns its database (`SharedMySql.newDatabase`), so no cleanup is needed. The test logs the elapsed time of the first call (result.md reports it; not asserted)
- Test ID: AT-007
- Tests: new `LoadTestTokenBatchDockerTest` (SpringBootTest on `SharedMySql`, same setup as `TermsPublishConcurrencyDockerTest`). New because H2 builds the schema from the entity and does not enforce the Flyway `VARCHAR(10)` limit

### REQ-007 Build

- Acceptance (intent criterion 9): `agent-pipeline gate` (build incl. detekt, Konsist, test) and `./gradlew dockerTest` pass
- Test ID: AT-009

## 확정 인터페이스

### API 시그니처·DTO

```kotlin
// user/LoadTestTokenController.kt (existing controller, new method)
@PostMapping("/load-test-tokens")
fun issueBatch(
    @RequestHeader("X-Load-Test-Secret", required = false) secret: String?,
    @RequestBody request: LoadTestTokenBatchRequest,
): LoadTestTokenBatchResponse

// user/dto/LoadTestTokenBatchRequest.kt
data class LoadTestTokenBatchRequest(val count: Int)

// user/dto/LoadTestTokenBatchResponse.kt
data class LoadTestTokenBatchResponse(val accounts: List<LoadTestAccountToken>, val expiresAt: Instant) {
    companion object { fun of(tokens: List<LoadTestAccountToken>, expiresAt: Instant) }
}
data class LoadTestAccountToken(val userUuid: UUID, val accessToken: String)

// LoadTestTokenService
@Transactional fun issueBatch(providedSecret: String?, count: Int): LoadTestTokenBatchResponse

// LoadTestAccountRepository (new Spring Data Repository<User, Long>; kept out of UserRepository, which is at detekt's TooManyFunctions limit)
@Query("SELECT a FROM UserSocialAccount a JOIN FETCH a.user WHERE a.provider = :provider AND a.externalId IN :externalIds")
fun findSocialAccountsWithUser(provider: AuthProvider, externalIds: Collection<String>): List<UserSocialAccount>
fun findAllByNicknameIn(nicknames: Collection<String>): List<User>
```

- `LoadTestAccountProvisioner` (new @Component, caller's transaction): `single(): User` (the fixed `loadtest-synthetic` account, moved from the service unchanged), `numbered(count): List<User>` (resolution order of REQ-001). Owns every load-test identity and name format; the service keeps the gate, count check, preferences and tokens. Split for detekt's TooManyFunctions limit (11) and so that only one class derives identities
- `SecurityConfig`: `requestMatchers(HttpMethod.POST, "$V1/internal/load-test-tokens").permitAll()`
- Missing or unreadable body → existing `HttpMessageNotReadableException` handling (400) before the gate; acceptable because it touches no data
- Kill switch log line also names the batch path
- Body `count` is an `Int`; values outside `Int` fail JSON parsing (400)

### DB 스키마

- No change. Rows written: `user`, `user_social_account`, `user_preference`

### Known behavior (decided here)

- Two concurrent first-time batch calls for the same numbers: the loser hits `uk_user_nickname` or `uk_social_account_provider_external` (unmapped in `UniqueConstraintConflicts`) → 500 and its transaction rolls back; a retry reuses the winner's accounts. Operator-only endpoint, issued once before a run; no mapping added
- First creation of 2,000 accounts is one transaction of about 10,000 single-row inserts (IDENTITY ids prevent JDBC batching). Prod DB sits in another cloud, so the call may take long; the operator can grow `count` in steps (creation is incremental). AT-007 records the local time; the round-trip risk goes to result.md follow-ups for the scenario and round tasks
- Accounts that later become non-NORMAL (withdrawn) still get a token; `JwtAuthFilter` rejects it. Not handled: synthetic accounts are not withdrawn by any planned scenario

## 마일스톤

1. Repository query + shared gate/preference helper refactor + batch service method + DTOs + exception
2. Controller, `SecurityConfig`, rate-limit path, kill switch log
3. Tests AT-001..AT-008, dockerTest AT-007
4. Rule docs: `.claude/rules/auth.md` public path list (new path, 5/min), `.claude/rules/user.md` load-test account description (numbered accounts, `lt-` nickname, why unreachable by real login, nickname-based repair)
5. Gate, verification
