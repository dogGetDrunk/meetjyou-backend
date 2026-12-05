### C-r1-01 Resend eligibility now depends on other rows, but the plan does not say how that read stays fresh

**Defect.** REQ-006 changes `validateResendable` from reading the locked row's own status to a check that depends on other rows: the locked row must equal the result of a query over the same type (spec.md:56). The spec keeps "잠금 후 판단 순서" (spec.md:61) but does not say how fresh that query must be. Under MySQL REPEATABLE READ, a plain SELECT reads the snapshot from the transaction's first non-locking read. If any plain read runs before the `FOR UPDATE`, for example loading the terms by uuid, a publish that commits during the lock wait stays invisible. Example: an immediate v2 publish displaces v1. The locked refresh of v1 is up to date, but the status it carries is now ignored. The current-version query does not see v2, so v1 still looks current and the resend goes through.

**Impact.** The old design was immune to this, because the publish wrote the INACTIVE status onto the locked row and the check read it under the lock. The new design can send a reconsent push for a displaced version. Intent success criterion 6 says displaced versions get 409 `TERMS_RECONSENT_NOT_APPLICABLE`. The spec keeps `BroadcastConcurrencyDockerTest` unchanged (spec.md:62), but that test is described only as a same-timestamp tie case, not as a resend racing a publish that displaces the version.

**Suggested fix.**
- State the invariant: the current-version query in `validateResendable` either runs as a locking read, or the row lock is the transaction's first read and no consistent read comes before it.
- Name a MySQL dockerTest that pins the case, or add one: resend of v1 is blocked on its lock while an immediate v2 publish commits, and the resend must then get 409.

### C-r1-02 Existing tests that stub the deleted repository methods are not listed as changed

**Defect.** REQ-003 deletes `findActiveTerms`, `findRequiredActiveTerms` and `existsByTypeAndStatus` (spec.md:34, spec.md:89). The spec itself says `TermsServiceTest` covers the list, sign-up validation and consent recording with a mocked repository (spec.md:21), so those given blocks stub methods that will no longer exist. The only existing tests the spec marks "고침" are three in the broadcaster area (spec.md:60-61, spec.md:46). Nothing is said about the `TermsServiceTest` cases for `getAllActiveTerms`, `validateRequiredTermsAgreement` and `recordConsentChange`, or about any other test that references the deleted methods.

**Impact.** Those tests stop compiling, so the gate fails. The implementing agent may not edit acceptance tests (CLAUDE.md, Pipeline guardrails: "구현 에이전트의 수용 테스트 수정 금지"), so it has to escalate in the middle of implementation.

**Suggested fix.** List every existing test that references the deleted methods, together with the new stubs (`findCurrentTerms(now)`, `findFirstByType...`), and mark them "고침" with a reason. Or state that they are rewritten by the same rule as the broadcaster test.

### C-r1-03 The same-timestamp tie-break for the list and sign-up path is untested

**Defect.** The common rule and the intent both say that on equal `effectiveAt`, the larger `id` is current (spec.md:5, intent.md:35). REQ-004 deliberately makes this reachable from the publish path ("같으면 허용", spec.md:42). `findCurrentTerms` implements the tie-break in hand-written JPQL `NOT EXISTS` (spec.md:86). AT-001 and AT-002 only build versions with different `effectiveAt` (spec.md:21, spec.md:26). The only tie coverage named is `BroadcastConcurrencyDockerTest` (spec.md:62), which exercises the resend path, not `findCurrentTerms`.

**Impact.** If the tie-break is wrong in the JPQL, both rows come back for one type, or none do. The list would then show two versions and sign-up validation would require the wrong one, and no test would fail.

**Suggested fix.** Add a case to `TermsEffectiveVersionIntegrationTest`: two rows of one type with equal `effectiveAt` in the past. `GET /terms/active` returns only the larger id, sign-up validation accepts only that uuid, and the consent record lands on it.

### C-r1-04 The REQ-003 check covers repository method names only, not every read of `status`

**Defect.** Intent success criterion 3 says production terms reads never use status as a condition (intent.md:63). REQ-003's acceptance only checks the deletion of three repository methods and the single caller of `findByTypeAndStatus` (spec.md:34-35). The verification is "`grep` 결과를 `result.md` 에" with no pattern given (spec.md:38). Status can also be read in places a method-name check misses:
- in-memory comparisons in services or entities (`terms.status == ACTIVE`, the kind of check `getTermsContentUrl` uses today);
- `@Query` strings mentioning `t.status`;
- readers in other modules, such as notification handlers.

**Impact.** A leftover status check could survive and break criterion 3 while the documented grep still passes.

**Suggested fix.** Define the check:
- **Pattern:** every reference to `TermsStatus`, `.status` on `Terms`, and `status` inside `@Query` strings under `src/main`.
- **Allowed exceptions:** the entity/enum declaration and the write path in `recordPublishedTerms`.
- **Recording:** list the result in `result.md`.

A Konsist rule is optional.

### C-r1-05 The production-data premise has no check procedure and no plan if it turns out false

**Defect.** The spec rests on an unverified premise "머지 전 사람 확인" (spec.md:9). It assumes two things:
- there are no `DRAFT` rows;
- for each type, the new rule's current version is today's ACTIVE row, or its predecessor when that row is scheduled.

The premise can fail on real data. The old code had no REQ-004 check, so a version may have been published with an earlier `effectiveAt` than the one it displaced. The new rule would then bring the older, INACTIVE row back as current. A DRAFT row with a past `effectiveAt` would also become current. The spec gives no query for the human to run, no AT or record location, and no branch for a failed premise. Data correction is out of reach anyway, because the intent excludes all DB migrations (intent.md:54).

**Impact.** Intent success criteria 1-2 in production depend on this premise, and the step as written cannot be verified. A silent failure changes which version users sign up under and which version their consent is recorded against.

**Suggested fix.** Spell out the step:
- **Query:** give the exact read-only SQL, for example per type comparing the rule's current row with the ACTIVE row and its predecessor, plus a count of DRAFT rows.
- **Record:** say where the result goes (`result.md`).
- **Failure branch:** state that if it fails, merge stops for a human decision gate, since a data fix is outside the intent.

### C-r1-06 REQ-004 reads intent criterion 4 more loosely than written, and the test skips the no-event check

**Defect.** Intent success criterion 4 says the request returns 400 "아무것도 저장되지 않음" (intent.md:64). The spec keeps the published-path object copied to OCI on rejection (spec.md:44). That is forced by the terms rule "Publish makes both OCI calls before any DB access", but it is still a narrower reading of the criterion. The decisions.md preamble makes "성공 기준 해석 변경" a human-gate trigger, and no human decision is recorded. Separately, the requirement says the rejection publishes no reconsent event (spec.md:42), but the planned test only checks "예외와 저장 없음" (spec.md:46).

**Impact.**
- The reinterpretation of criterion 4 has no recorded approval.
- A regression that publishes `TermsReconsentEvent` before the check would pass the test.

**Suggested fix.**
- Record the reading ("nothing in the DB, no event; the orphan OCI object is accepted like the duplicate-version rejection") as a human decision, or as a decisions.md entry with human approval.
- Make the "earlier → 400" case also verify that no event is published.

### C-r1-07 The phase-2 follow-up record required by the intent is missing from the plan

**Defect.** The intent requires phase 2 to be recorded under the follow-up work in `result.md`: stop the status writes, then drop `status`, `active_type` and `uk_terms_active_type` (intent.md:53, intent.md:74). The spec's milestones and requirements never mention it (spec.md:101-106). `result.md` appears only as the place for the grep, migration-diff and dockerTest records (spec.md:38, spec.md:68, spec.md:72).

**Impact.** An in-scope intent item has no requirement or acceptance check, so the human-agreed tracking for phase 2 (deliberately no issue) can be lost.

**Suggested fix.** Add the item to milestone 4 or REQ-008: `result.md` 후속 작업 lists the phase-2 task. That entry says it runs only after phase 1 is confirmed stable in production, names the schema objects to drop, and notes that rolling back that deploy is forward-fix only.
