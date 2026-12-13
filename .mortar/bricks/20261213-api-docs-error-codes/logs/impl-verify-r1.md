No defects found.

## Follow-ups

- The "COMPLETED parties are read-only except leaving" bullet in `.claude/rules/party.md` still opens with "read-only except leaving", although the same bullet now lists more allowed writes. The list itself matches the new behavior. Only the opening phrase is out of date.
- The Swagger section in `ApiErrorDocs.COMPLETED_PARTY` adds plan delete ("계획서 삭제") to the allowed list. REQ-002 names only plan edit and marker replace. This matches the intent's decision to allow plan delete and keep `isPlanPublic`, so it was not reported as a defect, but the spec text is narrower than the doc.
