The diff matches the spec. I found one defect, in `result.md`, plus one follow-up.

### V-r1-01 Epic G3 row in `result.md` says the fix was confirmed by "3 local runs" and leaves out the unmet stage-8 criterion

- **Kind:** an acceptance criterion not met (REQ-005 AC-8). The epic section reports this task's result in a way that contradicts the recorded measurement and the human decision. It is a silent reversal by documentation.
- **Grounds:**
  - `.pipeline/tasks/20261207-loadtest-round-3/result.md:26`, the G3 row for improvement 3, reads: "확인됨 | 스레드 덤프와 로컬 인과 실험으로 원인 확정, 수정 뒤 테스트와 로컬 재현 3회로 확인".
  - The same file (`result.md:139-157`) records **6** fixed-build local runs. Stage 8 passed in only **3 of 6**, and the first run failed. Line 157 says "의도 성공 기준 4는 미충족".
  - The human decision in `decisions.md:26` reads "의도 성공 기준 4(로컬 재현 8단계 3회 모두 PASS)는 미충족으로 남기고 이 태스크는 지금 범위로 마침(기각-감수)". It accepts the criterion as unmet and recorded. It does not treat it as confirmed.
  - The spec, REQ-003 "Runs", says "every one of the three stage-8 runs must PASS (no median: a single FAIL fails AT-003)".
- **Decision broken:**
  - REQ-005 AC-8: "epic criteria section for G3 with this task's part and result".
  - Intent success criterion 4.
  - The human decision recorded in `decisions.md` (기각-감수 for criterion 4).
- **Impact:** The epic criteria table is the summary the epic and its next task read. It says improvement 3 was confirmed by three local runs. Someone reading only that row would conclude AT-003 passed. In fact the 3-of-3 rule failed, and 6 runs were made instead of the spec's 3. The unmet criterion and the human acceptance appear only further down the file.

## Follow-ups

- `docs/ops/loadtest-production-runbook.md` section 5 keeps the old "count from the live container log" commands as an option, scoped "컨테이너가 그대로일 때만". REQ-004 says the per-repetition log save "replaces" that wording. The new method is now primary, so I did not treat this as a defect. It is worth a look in PR review.
