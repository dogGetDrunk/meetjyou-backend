No defects found.

## Follow-ups

- The fix diff only renames `V52__add_party_notice.sql` to `V51__add_party_notice.sql`; the content is unchanged (similarity 100%). No code, test or config references either version name, so the rename breaks nothing. Before merge, check again that `origin/main` still has no `V51`. If party-first-creation merges first, this task has to renumber again and re-run `./gradlew dockerTest` (REQ-005, C-r1-01).
- The round-1 follow-up on `result.md` is still open. This run cannot confirm that the local `./gradlew dockerTest` run (including `PartyNoticeColumnDockerTest`) has been recorded there for the `V51` file name, as REQ-005 (C-r1-02) requires.
