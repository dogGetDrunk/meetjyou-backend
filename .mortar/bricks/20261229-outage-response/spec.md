# Spec

Paths below are relative to `src/main/java/com/dogGetDrunk/meetjyou` (`src/main`) and `src/test/java/com/dogGetDrunk/meetjyou` (`src/test`). Case ids (AC1..AC28) are the rows of `intent.md`.

## 요구사항

### REQ-001

- 요구사항: A request that cannot get a database connection answers 503 `DATABASE_UNAVAILABLE` and raises the server alert, with or without a token. Other failures keep their status.
- 수용 기준: AC1, AC2, AC3, AC4, AC5, AC28
- 수용 테스트 ID: AC1, AC2, AC3, AC4, AC5, AC28
- Design:
  - `ErrorCode.DATABASE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Database is unavailable")`.
  - New `common/exception/DatabaseConnectionFailure.kt`: a throwable is a connection failure when its cause chain holds `org.hibernate.exception.JDBCConnectionException`, `java.sql.SQLTransientConnectionException`, `java.sql.SQLNonTransientConnectionException`, `java.sql.SQLRecoverableException` (MySQL communication failures) or `org.springframework.jdbc.CannotGetJdbcConnectionException`. The walk stops on a repeated cause.
  - `GlobalExceptionHandler`: one new handler for `DataAccessException`, `TransactionException` and `JDBCConnectionException`. A connection failure goes through the business-exception path as `ExternalServiceException(DATABASE_UNAVAILABLE, "database", e)`; anything else goes to the unexpected-exception path (500). The existing more specific handlers keep winning.
  - `JwtAuthFilter`: a non-`BusinessException` thrown while authenticating is handed to the bean injected with `@Qualifier("handlerExceptionResolver")` and the chain stops. No principal is set. The `BusinessException` branch (401/403, ignored on public reads) is unchanged.
- 테스트: `src/test/auth/jwt/JwtAuthFilterTest.kt` and `JwtAuthFilterPublicReadTest.kt` change only the constructor call. `common/exception` `ErrorCodeStatusTest` gets one row. The AC rows themselves come from the tester.

### REQ-002

- 요구사항: With no usable key set, every Kakao or Apple lookup is a provider outage (503). With a usable set, an unknown kid stays 401 and a known kid stays valid while the fetch is rate limited.
- 수용 기준: AC11, AC12, AC13, AC14, AC27
- 수용 테스트 ID: AC11, AC12, AC13, AC14, AC27
- Design:
  - New `auth/social/ProviderJwkSources.kt` holding the Nimbus builder chain both providers use today (cache, refresh-ahead off, rate limit, outage tolerance), plus a `JWKSetSource` wrapper around the origin that records the last fetched set and its time.
  - Layer: a `JWKSource` wrapping the built Nimbus source (outside its cache, so no cache lifetime is reset) catches `RateLimitReachedException`.
  - The recorded set and its fetch time are one immutable object behind a single volatile reference.
  - While it is younger than the outage tolerance, the caller's `JWKSelector` selects from it. With no set, or one as old as the tolerance or older, throw a plain `KeySourceException` (both verifiers already turn it into 503).
  - `AppleJwksCache.create(...)` and `KakaoJwkSource.create(...)` keep their signatures and use the shared chain. Their own `RateLimitReachedException` catches go away.
- 테스트: `AppleJwksCacheTest` and `KakaoJwkSourceTest` as they are (they pin fetch counts, stale serving and unknown-kid rejection). Repeated lookups without any key set (AC11, AC12) and a known kid during a rate limit (AC27) have no existing case: added to those two specs.

### REQ-003

- 요구사항: The Google certificate fetch and the Discord send have a 3 s connect and 3 s read limit.
- 수용 기준: AC9, AC10
- 수용 테스트 ID: AC9, AC10
- Design:
  - New `auth/social/google/BoundedHttpTransport.kt`: a `com.google.api.client.http.HttpTransport` over `HttpURLConnection` that applies its own connect and read timeouts and ignores the library's per-request ones (`NetHttpTransport` and `createRequestFactory` are final, so there is no hook). Response headers are passed through: the library reads the cache lifetime of the keys from them.
  - `GoogleOidcConfig` builds the verifier on it. `GoogleOidcProperties.certsUrl` (`auth.google.certs-url`) defaults to Google's certificate URL so a test can point at a local server.
  - `DiscordAlertService` builds its `RestClient` on a `JdkClientHttpRequestFactory` over an HTTP/1.1 `java.net.http.HttpClient` with the connect limit; the factory carries the read limit. The client is an `internal val httpClient` so a test reads the connect limit off the client in use.
- 테스트: `DiscordAlertServiceTest` as it is (delivery still works). Timeout behaviour has no existing test: new tests with a local server that never answers; for Discord they also check the warning log and that the caller returns without waiting.

### REQ-004

- 요구사항: No pooled connection or transaction is held while a terms content PAR is created.
- 수용 기준: AC6, AC7, AC8
- 수용 테스트 ID: AC6, AC7, AC8
- Design: `TermsService.getTermsContentUrl` reads and validates inside the existing read-only `TransactionTemplate` and calls the generator after it. `createContentUploadPar` loses `@Transactional`. `OpenInViewConfig` excludes `/terms/*/content-url`.
- 테스트: `OpenInViewExclusionTest` changes (the new excluded route). `TermsServiceTest`, `TermsControllerTest` as they are (AC8). The connection count during the call is measured by the tester's tests.

### REQ-005

- 요구사항: Post download PARs only for posts that exist and are not hidden.
- 수용 기준: AC15, AC16, AC17, AC18, AC19, AC20
- 수용 테스트 ID: AC15, AC16, AC17, AC18, AC19, AC20
- Design:
  - `post/PostRepository.findVisibleUuidsIn(uuids)`: one query returning the uuids of non-hidden posts.
  - New `image/cloud/oracle/service/PostImageDownloadService.kt`: reads visibility in a short read-only transaction, then calls `PostImgService`. It is not `@Transactional`. Single: `PostNotFoundException` for a missing or hidden post. Bulk: the request size is already validated by `@Valid`; only visible uuids go to `PostImgService` (no call at all when none is visible), and the answer keeps length, order and repeated uuids, null where not visible.
  - `OracleObjectStorageController` post download routes use it; the bulk response type becomes `List<ParResponse?>`. The `/parties` routes and `PostImgService.create*` are unchanged.
- 테스트: `PostImgServiceTest`, `ImageParConnectionIntegrationTest`, `LegacyPartyImageAcceptanceTest` as they are. No existing test asks the post download routes about a missing or hidden post: the AC rows are new tests.

### REQ-006

- 요구사항: An image delete route answers 503 when storage fails; the profile photo flag stays on. The cleanup of deleted posts keeps going past a failure.
- 수용 기준: AC21, AC22, AC23, AC24
- 수용 테스트 ID: AC21, AC22, AC23, AC24
- Design:
  - `PostImgService.deletePostImg` returns whether both objects are gone. Both deletes run as separate statements (no short-circuit); an object already absent counts as gone, and `deleteObject` turns every failure into false. `PostImgService.removePostImg` throws `ExternalServiceException(IMAGE_STORAGE_UNAVAILABLE, uuid)` on false; both controller delete routes call it. `DeletedImageCleanupListener` keeps calling `deletePostImg`.
  - `UserProfileImageService.delete` throws the same exception when `deleteUserProfileImg` returns false, before clearing the flag.
- 테스트: `UserImgServiceTest` as it is (both deletes, false on failure). `PostImgServiceTest` and `UserProfileImageServiceTest` change: add the failure cases to their delete blocks. AC24: `DeletedImageCleanupIntegrationTest` as it is or one added case. AC22 and the three HTTP delete routes of AC21 and AC23: the tester's rows.

### REQ-007

- 요구사항: The purge deletes the profile files of every target, whatever the photo flag says.
- 수용 기준: AC25, AC26
- 수용 테스트 ID: AC25, AC26
- Design: `WithdrawnUserPurgeScheduler` calls `deleteUserProfileImg` for every target; failed ones are excluded as today. Update the comment.
- 테스트: `WithdrawnUserPurgeSchedulerTest` changes: the "no image is not deleted" expectation is reversed, stubs added for users without an image.

### REQ-008

- 요구사항: Module rules describe the new behaviour.
- 수용 기준: n/a (documentation)
- 수용 테스트 ID: -
- Design: `.claude/rules/auth.md` (key outage answers, shared key source, DB-down answer of the filter, Google timeout), `.claude/rules/user.md` (purge deletes every target's files).
- 테스트: `LineReferenceConventionTest` as it is.

## 확정 인터페이스

### API 시그니처·DTO

- `ErrorCode.DATABASE_UNAVAILABLE`, HTTP 503, body `ErrorResponse` with that code.
- `POST /api/v1/posts/{postUuid}/img/original/par/download`: 404 `POST_NOT_FOUND` for a missing or hidden post.
- `POST /api/v1/posts/img/thumbnail/par/download`: 200, array of `ParResponse` or null, same length and order as `uuid`.
- `DELETE /api/v1/users/me/img/profile`, `DELETE /api/v1/posts/{postUuid}/img`, `DELETE /api/v1/parties/{partyUuid}/img`: 503 `IMAGE_STORAGE_UNAVAILABLE` when storage fails, 204 otherwise.
- Configuration: `auth.kakao.jwks-uri`, `auth.apple.jwks-uri` (existing), `auth.google.certs-url` (new), `discord.webhook-url` (existing name as bound by `DiscordProperties`).
- `AppleJwksCache.create(origin, cacheTtl, outageTolerance, rateLimitInterval)` and `KakaoJwkSource.create(origin, cacheTtl, outageTolerance, rateLimitInterval)`: unchanged.
- `DiscordAlertService(props: DiscordProperties)` and `TermsService` constructor: unchanged. `JwtAuthFilter` gets a fourth parameter, `HandlerExceptionResolver`.
- Timeouts, readable by tests: `BoundedHttpTransport.connectTimeout` / `readTimeout` (`java.time.Duration`, on `googleIdTokenVerifier.publicKeysManager.transport`), `DiscordAlertService.CONNECT_TIMEOUT` / `READ_TIMEOUT` (`java.time.Duration`, public companion constants) and `DiscordAlertService.httpClient` (`internal val`, `connectTimeout()`). All limits are 3 s.

### DB 스키마

No change.

## 마일스톤

1. Tester writes the acceptance tests; red check.
2. REQ-001, REQ-002, REQ-003.
3. REQ-004 to REQ-007.
4. Rules, gate, verification, PR.
