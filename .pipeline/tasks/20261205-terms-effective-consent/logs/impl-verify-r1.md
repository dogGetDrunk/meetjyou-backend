### V-r1-01 The new error code's message differs from the fixed interface

- **Kind:** a fixed interface that differs from the code.
- **Grounds:** `src/main/java/com/dogGetDrunk/meetjyou/common/exception/ErrorCode.kt:99` declares `TERMS_EFFECTIVE_AT_BEFORE_CURRENT(HttpStatus.BAD_REQUEST, "Terms effective date precedes the current version")`. The spec's 확정 인터페이스 section (spec.md:104) fixes it as `ErrorCode.TERMS_EFFECTIVE_AT_BEFORE_CURRENT(HttpStatus.BAD_REQUEST, "Terms effective date must not precede the current version")`. The code and the status (400) match. The message text does not.
- **Decision it breaks:** spec.md 확정 인터페이스, API 시그니처·DTO (REQ-004 / AT-004).
- **Impact:** the `message` field of the 400 error response differs from the agreed contract. Nothing pins the message, so no test catches it: `ErrorCodeStatusTest` checks only the status.

## Follow-ups

- `result.md` is still the empty template. Milestone 5 and the accepted items C-r1-04, C-r1-05 and C-r1-07 need four records in it before the PR: the status grep result, the production-data premise check, the empty migration diff, and the phase-2 follow-up entry.
- `TermsPublishConnectionIntegrationTest` publishes without `effectiveAt`. Since the spec-changelog change that skips the check for immediate publishes, its current-version query never runs in that test. The read-only transaction still opens before the OCI calls, so the test still pins the open-in-view exclusion. No test measures connections on a publish with an explicit `effectiveAt`.
- The REQ-004 body in `spec.md:60` still says "(없으면 지금)". The spec-changelog entry exempts the immediate publish, but the spec body was not updated to match.
