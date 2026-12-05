# Spec

Root cause: external input is converted by library calls (UUID.fromString, Enum.valueOf, Spring Data sort resolution, Nimbus/Google JWT parsing) whose failures are generic exceptions; nothing translates them at the boundary, so `GlobalExceptionHandler.handleUnexpectedException` answers 500 + Discord alert. Fix per input kind at its boundary; sort is shared by every paged endpoint, so it is translated once in `GlobalExceptionHandler`.

Base: 3175248. All six cases reproduced there with a throwaway integration probe (deleted) on 2026-12-05.

## 요구사항

### REQ-001 Author UUID path variable

- 요구사항: `GET /api/v1/posts/author/{authorUuid}` declares `authorUuid: UUID`, so Spring raises `MethodArgumentTypeMismatchException`, already mapped to 400 `INVALID_INPUT_VALUE` by `handleExceptionInternal`. `UUID.fromString` in the controller is removed.
- 수용 기준: `GET /posts/author/not-a-uuid` → 400, `errorCode = INVALID_INPUT_VALUE`. A valid UUID still reaches `postService.getPostsByHostUuid` with the same UUID.
- 수용 테스트 ID: AT-001
- 테스트: new `PostControllerBadInputTest` (standalone MockMvc with `GlobalExceptionHandler`, like `TermsControllerTest`). No existing test calls this endpoint (grep `author/` in src/test: only `PostAuthorSummaryIntegrationTest`, which tests the author summary of other endpoints), so a new test is needed. Cases: malformed UUID → 400 [reproduction]; valid UUID → 200 and service called with that UUID [guard].

### REQ-002 Apple id_token algorithm

- 요구사항: `AppleJwtDecoder.verifySignature` rejects a header algorithm other than RS256 with `InvalidJwtException` (logged at warn) before building a verifier. No catch of `JOSEException` around `SignedJWT.verify`: past the RS256 check it is only reachable through a malformed key Apple served (`InvalidKeyException`), a provider fault that must not be masked as 401 (human decision, C-r1-04). A JWKS lookup failure still propagates as `ExternalServiceException` (503).
- 수용 기준: Login with an Apple token signed HS256 (kid of a served key) → 401 `INVALID_JWT`. Login with RS256 and valid claims still succeeds; JWKS lookup failure still 503 `SOCIAL_PROVIDER_UNAVAILABLE`.
- 수용 테스트 ID: AT-002
- 테스트: change `AppleInvalidClaimsLoginIntegrationTest` (merged into its `invalidTokens()` table as "HS256 signed, served kid" → 401) [reproduction], plus `AppleInvalidClaimsDecoderTest` (changed: unit case asserting `InvalidJwtException` for HS256 [reproduction] and for an RS384-signed token with the served RSA key [guard: on base RSASSAVerifier accepts RS384, so this pins the new RS256-only rule]). The 503 case already exists there (as it is) [guard].

### REQ-003 Google id_token parse vs provider failure

- 요구사항: `GoogleVerifier` splits verification into three steps:
  1. Parse: `GoogleIdToken.parse(googleIdTokenVerifier.jsonFactory, token)`. `IllegalArgumentException` or `IOException` → `InvalidJwtException` (401).
  2. Keys: `googleIdTokenVerifier.publicKeysManager.publicKeys` (fetch/cached certs). `IOException` or `GeneralSecurityException` → `ExternalServiceException(SOCIAL_PROVIDER_UNAVAILABLE)` (503).
  3. Verify: `googleIdTokenVerifier.verify(parsedToken)`. `false` → `InvalidJwtException` (wrong key and wrong-length signature both land here: the library returns false, it does not throw). `IOException` or `GeneralSecurityException` → 503: past step 2 they only come from a key refetch inside verify (cache expired in between).
- 수용 기준: token `abc` → 401 `INVALID_JWT`; token with non-JSON header (`QUJD.e30.c2ln`) → 401 `INVALID_JWT`; key fetch IOException → 503 `SOCIAL_PROVIDER_UNAVAILABLE`; valid token path unchanged.
- 수용 테스트 ID: AT-003
- 테스트: change `GoogleVerifierTest` (its mocks target `verify(String)`, which the code no longer calls; re-point them to the new steps, keep every existing check). Add cases using a real `GoogleIdTokenVerifier` built over a mocked `GooglePublicKeysManager` returning a generated RSA key (no network):
  - `abc` → `InvalidJwtException` [reproduction]
  - non-JSON header → `InvalidJwtException` [reproduction]
  - wrong-length signature → `InvalidJwtException` [guard; base result unknown. If it does not raise `GeneralSecurityException` on this JDK the case still asserts 401 via the false-return path, and the changelog records it]
  - success: RS256 token signed with the generated key, valid `iss`/`aud`/`exp`/`nonce` → returns subject and verified email [guard, C-r1-05: proves the real three-step chain, not only mocks]
  - key fetch `IOException` → `ExternalServiceException(SOCIAL_PROVIDER_UNAVAILABLE)` [guard]

### REQ-004 Unknown sort property

- 요구사항: `GlobalExceptionHandler` maps sort-path resolution failures to 400 `INVALID_INPUT_VALUE`, only when the request carries a `sort` parameter (C-r1-03: without one, the bad path came from server code, a defect that stays 500 via `handleUnexpectedException`):
  - `PropertyReferenceException` (derived queries) → 400 if `sort` present, else 500.
  - `InvalidDataAccessApiUsageException` whose cause chain contains `org.hibernate.query.sqm.PathElementException` or `UnknownPathException` (`@Query` JPQL + Pageable sort appended) → 400 if `sort` present. Any other `InvalidDataAccessApiUsageException`, or no `sort` param → 500, unchanged.
  - Alert kept (as every handled 4xx today), at info log level.
- Paged endpoints (16, across 6 controllers) and their query kind (C-r1-02). No paged native query exists (grep `nativeQuery = true`: only post view log/count and notification outbox, none paged):
  - JPQL `@Query`: `GET /posts` (findAllWithAuthor), `/posts/author/{uuid}`, `/users/{uuid}/advanced-info`, `/users/me/posts` (findAllByHost), `GET /parties` (findAllWithPlan), `/parties/plan/{uuid}`, `/parties/user/{uuid}`, `/users/me/parties`, `/users/me/applications`, `/notification-center/received-applications`, `/notification-center/sent-applications` (UserPartyRepository/PartyRepository JPQL)
  - Derived query: `GET /notices`, `/notification-center/notices` (findAllByOrderByCreatedAtDesc), `/plans/user/{uuid}`, `/users/me/plans` (findAllByOwner_Uuid), `GET /users` admin (findAllByStatusNot)
- 수용 기준: `GET /posts?sort=nope,desc`, `GET /posts?sort=party.nope` (JPQL kind), `GET /notices?sort=nope` (derived kind) → 400 `INVALID_INPUT_VALUE`. Default sort still 200. A path exception without a `sort` param → 500. An `InvalidDataAccessApiUsageException` without a path cause → 500.
- 수용 테스트 ID: AT-004
- 테스트: new `SortParameterIntegrationTest` (SpringBootTest, real chain and H2; the failure only exists with a real query, so no unit test can prove the routing end to end): one unknown-sort case per query kind plus the nested path [reproduction], default sort 200 [guard]. Unit cases added to `GlobalExceptionHandlerTest` (changed): `PropertyReferenceException` without `sort` param → 500 [guard], non-path `InvalidDataAccessApiUsageException` with `sort` → 500 [guard].

### REQ-005 Push token platform

- 요구사항: `RegisterPushTokenRequest.platformEnum` translates an unknown value into `InvalidInputException(INVALID_INPUT_VALUE, value, "Platform must be one of: android, ios, web")`, following `AppVersionController.toPlatform`. Case-insensitive parsing kept.
- 수용 기준: `platform: "linux"` → 400 `INVALID_INPUT_VALUE`. `"android"`, `"IOS"`, `"Web"` map to their enum values.
- 수용 테스트 ID: AT-005
- 테스트: change `PushTokenServiceTest` (it already builds `RegisterPushTokenRequest`; add the unknown-platform case expecting `InvalidInputException` [reproduction] and a mixed-case case [guard]). Status mapping of `InvalidInputException` is pinned by `ErrorCodeStatusTest` (as it is).

## 확정 인터페이스

### API 시그니처·DTO

- `GET /api/v1/posts/author/{authorUuid}`: path type String → UUID. Same URL; only malformed values change from 500 to 400. Swagger shows `format: uuid`.
- `POST /api/v1/push-tokens`: body unchanged (`platform: String`).
- Error body for new 400s: `ErrorResponse` with `INVALID_INPUT_VALUE`; 401s: `INVALID_JWT`.

### DB 스키마

- 변경 없음

## 마일스톤

1. REQ-001, REQ-005 (controller/DTO)
2. REQ-002, REQ-003 (auth)
3. REQ-004 (handler + integration test)
4. Red check (C-r1-01): on a local temporary commit that reverts only `src/main` to base (never pushed, dropped after), run every case labeled [reproduction] and confirm each fails; [guard] cases may pass on base. The six intent cases are all [reproduction]. Record the run in `result.md`.
