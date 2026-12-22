---
description: App version rules — loaded only when working in version/ package
paths:
  - "**/version/**"
---

# Version Module

- `/check` runs on every app launch and reads a per-platform summary from memory (`AppVersionService.summaryCache`). Every write that changes a version evicts it **after commit** (`evictAfterCommit`): evicting inside the transaction lets a `/check` before the commit rebuild the summary from the old rows and keep it until the next write, so a forced update would silently not apply
- Changing or deleting a version reads its row with `findForUpdateByVersionAndPlatform` (row lock), so two admin writes to the same version never overwrite each other's fields
- A write that loses a race answers with the status the same request gets without a race: 404 `VERSION_NOT_FOUND` when the version was deleted meanwhile, 409 `DUPLICATE_VERSION` when another request added it first (unique index `uk_version_platform`, mapped in `UniqueConstraintConflicts`). No separate race code
