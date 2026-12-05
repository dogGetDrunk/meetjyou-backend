### C-r1-01 Callees left behind by the removed `deleteParty` are not planned or checked

- **Defect:** the intent's scope includes "`PartyService.deleteParty` 제거와, 그 메서드에만 쓰이던 의존이 생기면 함께 정리" (intent.md, 포함 범위). REQ-002 only handles the `DeletedImageOwnersEvent` import and the four constructor fields. It does not cover methods in other classes that may lose their only caller, for example repository delete queries or a chat purge helper. The rule doc lists the direct path's order as "chat data (`purgeRoomData`) → chat room → post → user_party → party", and it says `PartyBulkDeleter` uses its own immediate `@Modifying` JPQL deletes. So the direct path's callees may be different methods from the bulk path's.
- **Impact:** detekt and compilation do not flag a public repository or service method that nobody calls anymore. Dead delete queries could stay in the code, which goes against the intent's clean-up scope and against criterion 2 ("파티를 지우는 경로는 자동 삭제 하나뿐").
- **Fix:** in REQ-002, list each method `deleteParty` calls and the callers it has left after removal. Remove the ones left with no caller. Record the list and the result in `result.md`.

### C-r1-02 Criterion 2 ("the only party hard-delete is `PartyBulkDeleter`") has no check

- **Defect:** REQ-002's acceptance says "the only production code that hard-deletes a party is `PartyBulkDeleter`". Its only check is `git grep -n "deleteParty(" …`. That grep proves the method name is gone. It does not prove that nothing else hard-deletes a party, such as a `partyRepository.delete…` call or a JPQL/SQL `DELETE` on `Party`/`party` in another class.
- **Impact:** intent success criterion 2 is claimed without evidence.
- **Fix:** add a second grep over `src/main` for party hard-delete calls (`partyRepository.delete`, `delete from Party`, `DELETE FROM party`). State the expected hits (`PartyBulkDeleter` only) and record the output in `result.md`.

### C-r1-03 The AT-004 grep does not match its own expected result and misses prose references

- **Defect 1, the regex contradicts its expected output:** the pattern is `"deleteParty\b\|DELETE /parties/{partyUuid}"`, and the expected residual hits are "`deletePartyImg` and `deletePartyRecordsAndUnlinkedPlans`". If `\b` works, those two can never match. If `\b` is not supported in git grep's default basic regex on this platform, the pattern may match nothing at all and pass vacuously. Either way the stated expectation is wrong.
- **Defect 2, it only finds identifiers:** criterion 4 requires that no text assumes direct deletion. The grep only finds the method name and the literal path, so Korean or English prose slips through. Examples:
  - the existing case name "파티 삭제 API" in `DeletedImageCleanupIntegrationTest`
  - file-level comments or KDoc in that file (the intent scope lists "이미지 정리 통합 테스트 주석" in general, but the spec only removes "the obsolete H2 CASCADE comment in that case")
  - header comments in `PartyAggregateDeadlockDockerTest` and `PostUpdatePartyCompleteDeadlockDockerTest` that describe the removed delete scenarios (REQ-002 removes the blocks, helpers and imports but says nothing about their comments)
- **Fix:**
  - Use an explicit extended or word-match form, e.g. `git grep -nwE 'deleteParty|DELETE /parties/\{partyUuid\}' -- .claude src docs`, with the correct expected output (none).
  - Add a prose check, e.g. `파티 삭제` and `party delete`, over `.claude/rules` and the three touched test files, listing each expected remaining hit (post-delete or automatic-delete wording only).
  - Add the file-level comments of those three test files to REQ-004.

### C-r1-04 The AT-001 test is filed under another task's AT label and a "deletion commits" heading

- **Defect:** REQ-001 puts the AT-001 test inside the existing given "AT-002 삭제 경로가 커밋되면" of `DeletedImageCleanupIntegrationTest`. That heading carries a different acceptance ID and describes a deletion that commits. The new case asserts the opposite: 405, all rows kept, no image delete.
- **Impact:** a verifier tracing this task's AT-001 to a test name finds it under "AT-002". The heading also tells readers deletion happens in a case where it must not, which weakens AT-001 as evidence for criterion 1.
- **Fix:** put the 405 case in its own `given`, named after this task's AT-001 and the removed endpoint, either in the same file or in a party API integration test. Record its fully qualified name in `result.md`.
