---
description: Terms module rules — loaded only when working in terms/ package
paths:
  - "**/terms/**"
---

# Terms Module

- Required-terms consent is enforced only at registration (`UserService.createUser` → `validateRequiredTermsAgreement`)
- `TermsReconsentEvent` only sends a push (notification outbox) — it does not block API access for users who haven't re-consented
- Current version of a type = the row with the latest `effectiveAt <= now` (equal → larger `id`); one rule (`TermsRepository.findCurrentTerms` / `findFirstByTypeAndEffectiveAtLessThanEqual...`) serves the list, sign-up validation, consent recording, content URL and resend eligibility. A future-dated publish needs no job: it becomes current at its `effectiveAt`, and the previous version stays current until then
- **Never read `status`** to decide which version is current (20261205-terms-effective-consent, phase 1 of removing it). It is still written by publish (previous ACTIVE → INACTIVE, new row ACTIVE) only so a rolled-back image, which reads it, keeps working. Phase 2 (stop writing it, drop `status`, `active_type`, `uk_terms_active_type`) is a follow-up; after it, image rollback is forward-fix only
- Publish rejects an explicit `effectiveAt` earlier than the current version's (400 `TERMS_EFFECTIVE_AT_BEFORE_CURRENT`), checked in a short read-only transaction before the OCI calls and again in the write transaction; `POST /terms` is excluded from open-in-view for that read. Earlier than a scheduled version is allowed (it takes effect first)
- Content URL: current and scheduled versions are served (the reconsent push links to the scheduled one), superseded ones get 409 `INACTIVE_TERMS_ACCESS` (a well-formed request rejected for the current state)
- Resend eligibility reads other rows, so the `findByUuidForUpdate` row lock must stay the first read of its transaction (InnoDB snapshot is taken at the first non-locking read)
- `user_terms` is an append-only consent history: each change inserts a row, the latest `id` per (user, terms type) is the current state. Never update rows in place or add a unique key over `action` — the same action must be insertable again (V41, #224). The H2 schema lacks Flyway constraints, so pin schema behavior in `src/dockerTest` (`UserTermsConsentHistoryDockerTest`)
- Published content is immutable: upload PARs are issued only for staging keys (`TermsContentKeys.staging`), and publish copies the verified bytes to a fresh `terms/published/<uuid>.html` with `If-None-Match: *`. Never issue a PAR, or write, for a published or legacy (`TermsType.toObjectKey`) key — users consented to those bytes. Publish holds no transaction or connection during its OCI calls; `TermsPublishConnectionIntegrationTest` pins it
- One ACTIVE row per type is enforced by `uk_terms_active_type` (V54, generated column that is `type` while ACTIVE, NULL otherwise; MySQL only, pinned by `TermsPublishConcurrencyDockerTest`). The loser of a concurrent publish gets 409 `CONCURRENT_REQUEST_CONFLICT`. Publish must deactivate and flush the previous row before inserting the new one, and find it by status alone (no `effectiveAt` filter). A new non-ACTIVE status must evaluate to NULL in that column
- Image rollback after V54 (accepted risk, 20261205-terms-publish): the pre-V54 code inserts before deactivating, so admin publish returns 500 on a rolled-back image. Recover with a forward deploy, or `ALTER TABLE terms DROP INDEX uk_terms_active_type, DROP COLUMN active_type`
