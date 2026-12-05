# Block post image writes on completed parties (FE-13)

Epic: 20261206-sprint103-fe-feedback (version 1; the full document is copied to epic.md in the task folder). Source: the human reviewed the backend-to-frontend sprint 103 doc item by item on 2026-12-06 and asked for this fix. Base: origin/main f7ed2b8. After merge, the main session updates the frontend doc; the task only notes in result.md what the doc should now say.

Owned criterion G1: on a COMPLETED party, the post image upload PAR (POST /posts/{postUuid}/img/par/upload) and the post image delete (DELETE /posts/{postUuid}/img) are rejected with 409 PARTY_COMPLETED after the host check; a non-host still gets 403 first.

Human decision (2026-12-06): post images must be blocked with 409 like every other write on a completed party.

Evidence: both routes call PostService.assertCurrentUserIsPostHost (OracleObjectStorageController.kt:86, :121; PostService.kt:186), which checks only the current host. Every other completed-party write calls Party.requireNotCompleted() after the host check (.claude/rules/party.md, COMPLETED parties are read-only).

Expected: add the completion check after validateCurrentHost, no row lock (same level as the party image confirm). Tests for 403-before-409 and 409 on both routes. Touch .claude/rules/post-plan.md where it lists completed-party writes. Size S. No migration.
