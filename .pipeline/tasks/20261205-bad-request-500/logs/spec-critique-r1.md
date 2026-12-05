### C-r1-01 Red check allows a fallback that never runs the new tests on base code, and does not say which cases must go red

- **Grounds:** Milestone 4 says the red check can be done "by checking the probe results above for integration routes". The spec also says the probe was "deleted" (spec.md line 5). The intent's success criteria say "각 재현 테스트가 수정 전 코드에서 실패함을 확인".
- **Second gap:** The spec adds cases that are not among the intent's six reproductions. These are the Google wrong-length signature case, the Apple RS384/PS256 header case, the `sort=party.nope` case and the non-path `InvalidDataAccessApiUsageException` → 500 case. The last one already passes on base, and the base result of the others is unknown. Milestone 4 says "each new/changed reproducing case fails on base" but never says which cases count as reproducing.
- **Impact:** The red check could pass on old probe output instead of the shipped tests. Or a guard case that is green on base could be read as a failed red check, or quietly dropped.
- **Suggested fix:** Remove the probe-results fallback, so every reproducing case runs against base code (a temporary local revert commit, never pushed). Label each test case as either "reproduction (must fail on base)" or "guard (may pass on base)". At minimum the six intent cases must be in the reproduction list.

### C-r1-02 The intent covers six paged controllers, but the spec names and verifies only two

- **Grounds:** The intent's scope line reads "존재하지 않는 정렬 필드 → 400, 전역 핸들러 한 곳에서 처리(페이지 목록 컨트롤러 6곳 공통)". REQ-004 catches only two exception shapes: `PropertyReferenceException`, and `InvalidDataAccessApiUsageException` caused by `PathElementException`/`UnknownPathException`. It tests only `/posts` and `/notices`.
- **What is missing:** The spec does not list the six endpoints or which query style each uses. Derived query, JPQL `@Query` and native query each fail differently.
- **Impact:** A paged endpoint backed by a native query (or a projection or Specification) fails an unknown sort with a different exception, such as an SQL grammar error. That would still be 500, and the claim that all six are fixed would be wrong without anyone noticing.
- **Suggested fix:** List the six endpoints with the query kind each uses. Either add one unknown-sort case per distinct query kind to `SortParameterIntegrationTest`, or record which endpoints stay 500 and why.

### C-r1-03 The `PropertyReferenceException` → 400 mapping is wider than "sort-path resolution failure"

- **Grounds:** REQ-004 maps every `PropertyReferenceException` to 400. The intent picked "전역 핸들러에서 정렬 경로 해석 실패만 400". It rejected the global 400 option because it "서버 내부 버그도 클라이언트 잘못으로 숨기고".
- **Why that matters:** A sort or property path built in server code (for example `Sort.by("typo")` or an example/Specification path) raises the same exception. It would then be reported as a client 400 at info level.
- **Impact:** A server defect gets reported as the client's fault. That is exactly what the intent set out to avoid.
- **Suggested fix:** The main designer should decide how to narrow it. One option: map to 400 only when the request actually carries a `sort` parameter, and otherwise fall through to `handleUnexpectedException`. The same narrowing could apply to the Hibernate path-exception branch. Add a test case for "path exception without a `sort` param → 500".

### C-r1-04 Apple `JOSEException` → 401 conversion has no test

- **Grounds:** REQ-002 requires that `SignedJWT.verify`'s `JOSEException` becomes `InvalidJwtException`. The intent's scope also lists "서명 검증 중 라이브러리 오류 → 401".
- **What the tests miss:** The planned tests (HS256, RS384/PS256 headers) are all stopped by the new RS256 pre-check before `verify` runs. So no test reaches the catch.
- **Impact:** A requirement in the intent's scope ships unverified. A wrong catch (wrong type, or one that also swallows the JWKS `ExternalServiceException`) would not be detected.
- **Suggested fix:** Add a unit case in `AppleInvalidClaimsDecoderTest` that drives `verify` into a `JOSEException` past the RS256 check, and assert `InvalidJwtException`. For example, an RS256 header with a served kid whose key the verifier rejects, or a stubbed verifier. If no such input is reachable, state that and drop the catch from the requirement.

### C-r1-05 No test runs the rewritten Google success path through the real library chain

- **Grounds:** REQ-003 replaces `verify(String)` with three steps: parse with `jsonFactory`, then `publicKeysManager.publicKeys`, then `verify(parsedToken)`. Under the test plan, existing checks are "re-pointed" to mocks of the new steps. The real `GoogleIdTokenVerifier` over a mocked `GooglePublicKeysManager` is used only for the failure cases (`abc`, non-JSON header, wrong-length signature).
- **Impact:** The intent's criterion "정상 토큰의 동작은 그대로" would be proven only against mocks of the very calls being introduced. A wrong `jsonFactory` or a `verify(GoogleIdToken)` signature that behaves differently than assumed would pass every test and break every Google login.
- **Suggested fix:** Add one real-verifier success case in `GoogleVerifierTest`. Sign an RS256 token with the generated key, give it valid `iss`/`aud`/`exp`, and assert the verified identity is returned.
