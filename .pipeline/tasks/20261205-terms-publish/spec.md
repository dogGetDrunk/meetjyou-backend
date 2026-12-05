# Spec

Base: origin/main `3175248`. Intent success criteria SC1–SC7.

## Design summary

- Three disjoint object-key namespaces in the one bucket:
  - legacy published keys (existing rows): `terms/<slug>/v<version>.html` (`TermsType.objectKeyPrefix`), never issued again
  - staging (upload PAR target): `terms/staging/<slug>/v<version>.html`
  - published (written only by the server at publish): `terms/published/<random UUID>.html`
  - Disjointness holds by literal prefix regardless of the `version` string (OCI object names are flat; no path normalization), so no version validation is needed for the guarantee
- Publish flow (`TermsService.publishTerms`, no `@Transactional` on the method):
  1. `termsContentUrlGenerator.publishContent(type, version, expectedHash)` — OCI GET of the staging object, SHA-256 compare (case-insensitive, as today), then OCI PUT of the same byte array to a fresh published key with `If-None-Match: *`. Returns the published key, or `null` when the staging object is missing or the hash differs → `TermsContentVerificationException` (unchanged code/status)
  2. One write transaction (`TransactionTemplate`, precedent `UserProfileImageService`): duplicate-version check → read current ACTIVE → if present: mark INACTIVE and `saveAndFlush` → insert new row → publish `TermsReconsentEvent` (unchanged)
  - Both OCI calls run before any DB access, so open-in-view holds no connection during them (rule in `OpenInViewConfig` kdoc: an outside call before any DB access stays under open-in-view); no path exclusion
  - A duplicate version is detected only after the OCI GET+PUT; the published object written by a failed publish stays as an orphan (intent: accepted)
- Single ACTIVE per type: Flyway `V54__terms_single_active_per_type.sql`
  ```sql
  ALTER TABLE terms
      ADD COLUMN active_type VARCHAR(30) GENERATED ALWAYS AS (CASE WHEN status = 'ACTIVE' THEN type END) VIRTUAL,
      ADD UNIQUE KEY uk_terms_active_type (active_type);
  ```
  - NULL for non-ACTIVE rows → any number of INACTIVE rows; a future SCHEDULED-like status (follow-up task 20261205-terms-effective-consent) is NULL too and does not conflict
  - Loser of a concurrent publish: insert hits `uk_terms_active_type` → `DataIntegrityViolationException` → `UniqueConstraintConflicts` → 409 `CONCURRENT_REQUEST_CONFLICT`
  - Why supersede-flush-first: Hibernate flushes inserts before updates and IDENTITY inserts immediately, so inserting the new ACTIVE row while the old one is still ACTIVE would violate the index on every normal publish
  - Interleavings: (a) both read previous v1 → T1 updates v1 (row X lock) → T2's update waits → T1 inserts v2, commits → T2's update proceeds, its insert of v3 conflicts with v2 → 409. (b) no previous row: both insert → T2's unique check waits on T1's uncommitted key → duplicate after commit → 409. (c) fully sequential: second publish supersedes the first normally (correct sequential semantics)
- Image rollback (C-r1-01, accepted risk, human-approved): deploy.yml auto-rolls back to the previous image when the new one fails its health check, after Flyway already applied V54. The previous code inserts before deactivating, so admin publish returns 500 until a forward deploy or `ALTER TABLE terms DROP INDEX uk_terms_active_type, DROP COLUMN active_type`. Consent changes and sign-up are unaffected. Recorded in `result.md` and `.claude/rules/terms.md`
- H2 tests build the schema from entities, so the generated column/index exists only on MySQL: pinned in `src/dockerTest`

## Requirements

### REQ-001 Upload PAR targets staging only (SC1)

- Requirement: `generateUploadPar(type, version)` issues the PAR and returns `objectKey` for `TermsContentKeys.staging(type, version)`; nothing else issues PARs for `terms/` keys
- Acceptance: for every `TermsType` and arbitrary versions (incl. `""`, `../x`, `1.0`), the staging key starts with `terms/staging/`; no legacy key and no published key starts with `terms/staging/`; neither root is a prefix of any `TermsType.objectKeyPrefix + "/"`; the PAR request's object name equals the staging key
- Acceptance test ID: AT-001
- Tests: new `TermsContentKeysTest` (no existing test covers key namespaces); new case in a new `TermsContentUrlGeneratorImplTest` capturing `createUploadPar(objectKey)` (the impl has no unit test today); `TermsServiceTest` "createContentUploadPar" kept as is (delegation only)

### REQ-002 Publish stores the verified bytes immutably (SC2, SC3)

- Requirement: `publishContent` reads the staging object, compares SHA-256, and PUTs exactly the read bytes to `terms/published/<uuid>.html` with `If-None-Match: *` and `Content-Type: text/html; charset=utf-8`; returns that key. Missing object or hash mismatch → `null`, no PUT. The saved `Terms.contentObjectKey` is the returned published key; `contentHash` is the request hash
- `OracleObjectStorageService.putObjectIfAbsent(objectKey, content, contentType)`: sends `ifNoneMatch("*")`, `contentLength`; any `BmcException`, 412 included → `ExternalServiceException(IMAGE_STORAGE_UNAVAILABLE)` (503, same code the PAR path uses for the shared bucket). 412 on a fresh UUID key is not necessarily a bug: the SDK's default retry can re-send a PUT whose first attempt was stored but whose response was lost (C-r1-04); the admin retries and gets a new key. Nothing is ever overwritten
- Acceptance: the PUT body equals the GET body byte-for-byte; two publishes get different published keys; the PUT carries `If-None-Match: *`; a 412 or other OCI error surfaces as 503; on mismatch/missing no PUT and no DB row
- Acceptance test ID: AT-002
- Tests: `OracleObjectStorageServiceTest` — new cases for `putObjectIfAbsent` (request headers, 412 → 503, other error → 503); `TermsContentUrlGeneratorImplTest` (new) — bytes/hash/key cases; `TermsServiceTest` publish cases changed: "verification fails" now stubs `publishContent` → null and asserts no save (changed), "saved row points at returned published key" (changed from the existing "no previous active" case by asserting the saved row's key)

### REQ-003 One ACTIVE row per type, loser gets 409 (SC4, SC5)

- Requirement: migration V54; `Terms.UNIQUE_ACTIVE_TYPE = "uk_terms_active_type"` constant; `UniqueConstraintConflicts` maps it to `CONCURRENT_REQUEST_CONFLICT`; publish write order supersede → `saveAndFlush` → insert
- Acceptance: on MySQL, (a) overlapping publishes of v2 and v3 over an existing ACTIVE v1 → exactly one succeeds, the other throws a `DataIntegrityViolationException` that `UniqueConstraintConflicts.errorCodeFor` maps to `CONCURRENT_REQUEST_CONFLICT`, exactly one ACTIVE row; (b) same for two first publishes of a type with no rows; (c) sequential publishes (first, then second) both succeed, the first ends INACTIVE, one ACTIVE row
- The supersede read selects by `status = ACTIVE` only (`findByTypeAndStatus`), never filtered by `effectiveAt`: a pending future-dated ACTIVE row must be superseded too, or its survival would turn a plain sequential publish into a 409 (C-r1-03). (d) boundary: an existing ACTIVE row with `effectiveAt` in the future, then a sequential publish → succeeds, old row INACTIVE, one ACTIVE row
- Overlap is forced, not hoped for: a `@SpyBean TermsRepository` makes `findByTypeAndStatus` call the real method and then await a 2-party `CyclicBarrier` only when the calling thread is one of the two publish workers of cases (a)/(b) (a thread-local/registered-thread check), so sequential cases (c)/(d) and any other caller never touch it (C-r1-02). The await has a bounded timeout (10s) that fails with a clear message; the test asserts both workers passed the barrier before checking outcomes; storage is a `@MockBean` returning a fresh published key
- Acceptance test ID: AT-003
- Tests: new `TermsPublishConcurrencyDockerTest` in `src/dockerTest` (H2 has no generated column, existing tests cannot see the index); `UniqueConstraintConflicts` has no table test to extend (checked: mapping is exercised through the docker test's `errorCodeFor` assertion)

### REQ-004 No connection held during publish OCI calls (SC6)

- Requirement: as in the design summary; `publishTerms` has no outer transaction
- Acceptance: `POST /api/v1/terms` as ADMIN with `ObjectStorageClient` mocked: every recorded OCI call (GET staging, PUT published) has `isActualTransactionActive == false` and Hikari active connections `== 0`; the case asserts the exact recorded operations first so a run that never reaches OCI fails; the row is saved
- Acceptance test ID: AT-004
- Tests: new `TermsPublishConnectionIntegrationTest` following `ImageParConnectionIntegrationTest` (`EXTERNAL_CALL_H2_URL`, `ExternalCallTestConfig`); no existing test covers the terms route

### REQ-005 Existing behavior and build (SC5, SC7)

- Duplicate version → 409 `DUPLICATE_TERMS_VERSION`, no event; previous ACTIVE → INACTIVE + one `TermsReconsentEvent`; no previous → no event
- Acceptance test ID: AT-005
- Tests: existing `TermsServiceTest` publish cases changed to the new collaborators (duplicate check now runs after `publishContent`, so "duplicate" asserts no save/no event instead of "no verification"); `TermsReconsentBroadcastApiIntegrationTest`, `TermsReconsentFailureIntegrationTest`, `BroadcastConcurrencyDockerTest` change only their mock stub (`verifyContent` → `publishContent`); `./gradlew build`, `./gradlew dockerTest`

## Fixed interfaces

### API

- `POST /api/v1/terms/content/par/upload?type=&version=` → `TermsUploadPar(objectKey, par)` unchanged shape; `objectKey` now `terms/staging/<slug>/v<version>.html`. Swagger description updated (upload goes to a staging key; publish copies it to an immutable key)
- `POST /api/v1/terms` request/response unchanged. New possible 409 `CONCURRENT_REQUEST_CONFLICT` documented in Swagger

### Kotlin

- `TermsContentKeys` (object, `terms` package): `STAGING_ROOT = "terms/staging/"`, `PUBLISHED_ROOT = "terms/published/"`, `staging(type, version)`, `newPublished(): String`
- `TermsContentUrlGenerator`: `verifyContent` replaced by `publishContent(type: TermsType, version: String, expectedHash: String): String?`. Interface name kept to limit churn (3 test classes mock it)
- `TermsType.toObjectKey` kept only for legacy keys (used by tests/fixtures); not used by upload or publish
- `OracleObjectStorageService.putObjectIfAbsent(objectKey: String, content: ByteArray, contentType: String)`

### DB

- V54 above. No entity field for `active_type` (`ddl-auto: none` in prod)

## Docs

- `.claude/rules/terms.md`: published content is immutable (staging vs published namespaces, never issue a PAR for a published key); one ACTIVE per type enforced by `uk_terms_active_type` (a new non-ACTIVE status must map to NULL); keep the open-issue line, pointing at the follow-up task

## Milestones

1. Keys + storage put + generator publishContent (AT-001, AT-002)
2. Service flow + migration + mapping (AT-002 service part, AT-003, AT-005)
3. Connection test (AT-004), docs, gate
