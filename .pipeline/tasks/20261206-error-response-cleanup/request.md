# Error response cleanup: sort alert and superseded terms status (FE-17, FE-22)

Epic: 20261206-sprint103-fe-feedback (version 1; the full document is copied to epic.md in the task folder). Source: the human reviewed the backend-to-frontend sprint 103 doc item by item on 2026-12-06 and asked for this fix. Base: origin/main f7ed2b8. After merge, the main session updates the frontend doc; the task only notes in result.md what the doc should now say.

Owned criteria:
- G3: a sort error answered with 400 because the request has a sort parameter sends no Discord alert; the same error without a sort parameter (server defect, 500) keeps the alert. Both cases tested.
- G4: a content request for a superseded terms version answers with a state-rejection status instead of 400 INACTIVE_TERMS_ACCESS. Current and scheduled versions are still served.

Human decisions (2026-12-06): the alert on every client sort 400 must go; the superseded-terms code must change because the request is well-formed but impossible in the current state (project rule: rejected for current state = 409, malformed = 400).

Decide in the intent (ask the human): 409 or 404 for superseded terms (default proposal 409).

Evidence: GlobalExceptionHandler.handleSortFailure (GlobalExceptionHandler.kt:209-222) calls discordAlertService.sendAlert; tests GlobalExceptionHandlerTest, SortParameterIntegrationTest. INACTIVE_TERMS_ACCESS(BAD_REQUEST) at ErrorCode.kt:95, thrown only at TermsService.kt:269; InactiveTermsAccessException extends InvalidInputException (passes the ErrorCode through, no fixed status). Pinned by ErrorCodeStatusTest.kt:33 and TermsServiceTest.kt:241; .claude/rules/terms.md:14 says 400. Size S. No migration.
