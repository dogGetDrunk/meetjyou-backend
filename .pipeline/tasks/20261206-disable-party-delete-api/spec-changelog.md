# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-06 | REQ-002 | List deleteParty callees and remove the four left with no caller (`purgeRoomData`, two `deleteAllByRoomUuid`, `deleteAllByParty_Uuid`) | C-r1-01: intent scope covers dependencies only the removed method used; detekt doesn't flag unused public methods | claude-opus-5-5 |
| 2026-12-06 | REQ-002 | Add a party hard-delete grep over src/main with expected hit `PartyBulkDeleter` only | C-r1-02: method-name grep doesn't prove criterion 2 | claude-opus-5-5 |
| 2026-12-06 | REQ-004 | Fix the identifier grep (word match, expected none), add a prose grep with classified hits, add file-level comments of the three touched test files | C-r1-03: old regex contradicted its own expected output and missed prose | claude-opus-5-5 |
| 2026-12-06 | REQ-001 | AT-001 case moves to its own `given` named after AT-001 and the removed endpoint | C-r1-04: old heading carried another ID and said deletion commits | claude-opus-5-5 |
