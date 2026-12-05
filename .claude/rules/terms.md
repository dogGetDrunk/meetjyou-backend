---
description: Terms module rules — loaded only when working in terms/ package
paths:
  - "**/terms/**"
---

# Terms Module

- Required-terms consent is enforced only at registration (`UserService.createUser` → `validateRequiredTermsAgreement`)
- `TermsReconsentEvent` only sends a push (notification outbox) — it does not block API access for users who haven't re-consented
- Active terms = `status = ACTIVE` **and** `effectiveAt <= now`
- `user_terms` is an append-only consent history: each change inserts a row, the latest `id` per (user, terms type) is the current state. Never update rows in place or add a unique key over `action` — the same action must be insertable again (V41, #224). The H2 schema lacks Flyway constraints, so pin schema behavior in `src/dockerTest` (`UserTermsConsentHistoryDockerTest`)
- Published content is immutable: upload PARs are issued only for staging keys (`TermsContentKeys.staging`), and publish copies the verified bytes to a fresh `terms/published/<uuid>.html` with `If-None-Match: *`. Never issue a PAR, or write, for a published or legacy (`TermsType.toObjectKey`) key — users consented to those bytes. Publish makes both OCI calls before any DB access (no transaction, no open-in-view connection held); `TermsPublishConnectionIntegrationTest` pins it
- One ACTIVE row per type is enforced by `uk_terms_active_type` (V54, generated column that is `type` while ACTIVE, NULL otherwise; MySQL only, pinned by `TermsPublishConcurrencyDockerTest`). The loser of a concurrent publish gets 409 `CONCURRENT_REQUEST_CONFLICT`. Publish must deactivate and flush the previous row before inserting the new one, and find it by status alone (no `effectiveAt` filter). A new non-ACTIVE status must evaluate to NULL in that column
- Image rollback after V54 (accepted risk, 20261205-terms-publish): the pre-V54 code inserts before deactivating, so admin publish returns 500 on a rolled-back image. Recover with a forward deploy, or `ALTER TABLE terms DROP INDEX uk_terms_active_type, DROP COLUMN active_type`
- **Open issue:** publishing sets the previous version INACTIVE immediately; if the new version's `effectiveAt` is in the future, that terms type disappears until then, required-consent validation silently skips it, and consent changes are recorded against the not-yet-effective version. Follow-up task 20261205-terms-effective-consent
