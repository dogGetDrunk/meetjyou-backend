### V-r1-01 REQ-010 rule updates are not in `.claude/rules`; the live rules still describe the removed delete behavior

- **Kind:** a requirement in the spec (and an accepted critique item's rule update) is not implemented.
- **Grounds:**
  - The diff changes no file under `.claude/rules/`. Updated texts exist only as drafts in the brick folder (`.mortar/bricks/20261222-companion-api/rules/party.md`, `post-plan.md`, `chat.md`), and nothing loads rules from there.
  - `.claude/rules/party.md:11` still says "`DELETE /posts/{uuid}` hides it again (`Post.hide`: new `uuid`, empty content, ...)". The diff deletes `Post.hide`.
  - `.claude/rules/party.md:34` still says "`DELETE /posts` only hides the listing" and that a companion is hard-deleted only by "a lone in-progress host leaving or withdrawing". `CompanionExitService.deleteCompanion` now hard-deletes it.
  - `.claude/rules/post-plan.md:24` still says "`DELETE /posts/{uuid}` hides it again with a new `uuid`; the companion stays". It also still says `updatePost` changes only the post's own fields, while `PostService.updatePost` now applies `companion`.
  - `.claude/rules/chat.md:25-26` lists `MEMBER_BANNED`, `MEMBER_LEFT` and `USER_WITHDRAWN` as close reasons, without `COMPANION_DELETED`.
  - The live rules do not mention `CompanionRouteResolver`, the `/posts/{postUuid}/...` route family or the delete's lock order.
  - `decisions.md` and `spec-changelog.md` record no decision to defer or relocate this work.
- **Decision text:**
  - REQ-010: "`.claude/rules/party.md` and `post-plan.md`: delete meaning (DELETE = companion deleted with the gate; `Post.hide` gone; ...) and the delete's lock order (post → JOINED memberships → pending applications, no plain membership read first), the new route family and its resolver, hidden = draft only. `chat.md`: `COMPANION_DELETED` close reason."
  - Intent, 포함 범위: "규칙 문서 `.claude/rules/party.md`, `post-plan.md` 의 삭제 의미와 새 경로 반영".
  - C-r1-01 (수용): "spec 문장을 고치고 규칙 갱신에 순서를 적음".
- **Decision broken:** REQ-010, C-r1-01, and the intent's included-scope line on rule documents.
- **Impact:** These rules load automatically for anyone working in `companion/`, `post/` or `chat/`. After merge they would state that deleting a post keeps the companion and its chat, the opposite of the code. The lock-order constraint that C-r1-01 asked to record would also be missing.

### V-r1-02 The `COMPANION_HAS_MEMBERS` message differs from the one the spec fixes

- **Kind:** a decision implemented differently.
- **Grounds:** `src/main/java/com/dogGetDrunk/meetjyou/common/exception/ErrorCode.kt` (diff line 806) defines `COMPANION_HAS_MEMBERS(HttpStatus.CONFLICT, "Cannot delete while other members are in the companion")`. `ErrorResponse` returns `errorCode.message` to the client. `decisions.md` and `spec-changelog.md` record no change to this text.
- **Decision text:** REQ-004 step 5: "409 new `COMPANION_HAS_MEMBERS` (`CompanionHasMembersException`, message "동행에 다른 멤버가 있어 삭제할 수 없어요")".
- **Decision broken:** REQ-004, step 5.
- **Impact:** Low. The status and error code match the spec, but the response body and the generated error-code table carry an English sentence instead of the Korean one. The other entries in `ErrorCode` are also in English, so the spec text and the file's convention disagree and one of them needs a recorded decision.

## Follow-ups

- `CompanionListQueryCountIntegrationTest` counts SQL statements for `/users/me/companions` and the admin per-user list only. The admin full list (`getAllCompanions`) has its own query and no statement-count check, although REQ-006's test line speaks of "the lists".
