### V-r1-01 Association-path sorts use a third, unlisted id query instead of the fallback spec.md fixed

- Kind: the fixed interface differs from the code, and REQ-003's fallback is done a different way (a silent reversal: spec.md still says the old thing, and only spec-changelog.md records the change).
- Grounds:
  - `src/main/java/com/dogGetDrunk/meetjyou/post/PostListQueries.kt` (diff lines 322-331) adds `findPageIdsSortedByAssociation(pageable)`.
  - `PostService.findPostPageIds` (diff lines 399-404) sends any sort property that contains `.` to that query, and every other sort to `findPageIds`.
  - spec.md "확정 인터페이스" lists only "`PostRepository`: + `findPageIds(pageable: Pageable): Page<Long>`, + `findAllWithAuthorByIdIn(ids: Collection<Long>): List<Post>`; − `findAllWithAuthor`".
  - spec.md REQ-003 says: "the id query declares the old query's joins as plain (non-fetch) joins (...) and AT-001 must stay green with them."
  - spec-changelog.md (2026-12-08, REQ-003, "Association-path sorts use a second id query...") is the only record of the change. spec.md was not updated, and decisions.md has no human approval for changing the decision to match the code.
- Decision it breaks: REQ-003 (association-sort fallback), the fixed interface for `PostRepository`, and C-r1-04 ("Fallback join declaration applies to both id queries").
- Impact: the repository surface differs from the fixed interface. The requirement "AT-001 must stay green with the joins declared" is never exercised, because AT-001 runs only the join-free `findPageIds`. The rows examined by the association-sort path are not measured by any test.

### V-r1-02 The all-posts count query's rows examined on the test image is not recorded

- Kind: an accepted critique item not implemented.
- Grounds:
  - decisions.md C-r1-02: "the all-posts count measured 0 rows examined per call on MySQL 8.0.41 locally (digest-L1, 2,289 calls); M1 records it on the test image".
  - spec.md REQ-001 test: "M1 records its value on the test image".
  - spec-changelog.md records only totals: M1 "955 rows at 315 posts and 6,055 at 2,015", M2 "40 rows examined over 3 statements (id page, fetch, count)". The count statement's own value is never given.
- Decision it breaks: C-r1-02 and the REQ-001 test definition.
- Impact: the bound of 60 assumes "count 0". Without the recorded per-statement value, nobody can check that the count stays inside the bound for the reason the spec gives rather than by margin.

### V-r1-03 The local reproduction rerun (REQ-004, AT-004) has no records

- Kind: an acceptance criterion not met.
- Grounds:
  - spec.md REQ-004: "after implementation, rerun the local stage-3 reproduction ... and record MySQL container CPU (hold-window average), statement time, rows examined and the post list digest's rows per call next to the 'before' run (`A-scan`) and the index simulation (`B-idx`)". Its test is "records in `measurement/local/`, numbers in `result.md`".
  - `measurement/local/` holds only `A-scan.*`, `B-idx.*`, `L1-3.json`, `digest-L1.txt`, `run-local.sh` and `application-lt.yml`. No after-implementation run exists.
- Decision it breaks: REQ-004 / AT-004 (intent success criterion 3).
- Impact: the reference measurement of improvement 2 (CPU ≤ 13.2%, rows per call down 90% or more) is missing.

### V-r1-04 `result.md` is still the empty template (REQ-005, AT-005)

- Kind: an acceptance criterion not met.
- Grounds:
  - `.pipeline/tasks/20261207-loadtest-round-2/result.md` contains only headings and the placeholder "추가 _, 고침 _, 합침 _, 삭제 _".
  - spec.md REQ-005 requires the round-2 production measurement, the `## 에픽 기준 결과` section for G3, and the `## 남은 후속 작업` list from C-r1-08.
  - spec.md M4 orders "`result.md` (REQ-005), verification, PR". AT-005's test is "document check in self-review and verification".
  - decisions.md (human decision) also routes the unmet "개선 전 코드에서 실패" for the host list to result.md. REQ-002 says the same.
- Decision it breaks: REQ-005 / AT-005 (intent success criterion 5), C-r1-08, and the human decision recorded in decisions.md on the host list.
- Impact: three things are unrecorded:
  - the G3 epic record
  - the follow-ups the intent sends to result.md
  - the human-decided gap in criterion 1 for the host list
