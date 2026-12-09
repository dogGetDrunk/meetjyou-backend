### V-r1-01 `result.md` has no artifact link, no `owner` read-scope check and no record of the HTML source search

- **Kind:** an acceptance criterion not met, and an accepted critique item not implemented.
- **Grounds:** at the verified commit, `.pipeline/tasks/20261207-loadtest-wrapup/result.md` has no artifact link anywhere. The summary at `result.md:12` points to "시각화 아티팩트(아래 "아티팩트")", but no "아티팩트" section exists. Lines 101–113 are empty headings. The file also records no `get_artifact` read-scope result and no result of searching the HTML source for addresses, accounts, secrets or names. The artifact HTML exists somewhere, because `number_check.py` takes it as `sys.argv[1]` (`number_check.py:115`) and `number-check.md:210` onward quotes it. Its publication and privacy are recorded nowhere in the task folder.
- **Decision broken:**
  - REQ-004 acceptance: "발행 성공, 읽기 범위 `owner` 확인 … 운영 주소(호스트, IP, 도메인), 계정 이름, 비밀값, 사람 이름 없음(대조표 작성 때 HTML 소스를 검색해 확인하고 결과를 `result.md` 에)". Also "발행 링크를 `result.md` 에".
  - C-r1-05 (수용): "발행 뒤 `get_artifact` 로 읽기 범위가 `owner` 인지 확인하고 그 결과를 `result.md` 에 적음".
  - Intent 성공 기준 4: "아티팩트 하나가 비공개로 발행되고 … 링크가 `result.md` 에 있음".
- **Impact:** AT-004 has no evidence. Nobody can confirm from the repo that the artifact was published, is private, or is free of operational details. That is the gap C-r1-05 was accepted to close.

### V-r1-02 The number check passes any number whose string appears in any source file, and accepts earlier rounds as a source for improvement-3 numbers

- **Kind:** an accepted critique item not implemented, and an acceptance criterion not met.
- **Grounds (`.pipeline/tasks/20261207-loadtest-wrapup/number_check.py`):**
  - **Earlier rounds accepted for improvement-3 numbers.** `:138–139` adds hits from the round-1/2/3 `result.md` and `analysis.md` files as valid sources for every number in every document ("Earlier rounds are valid sources everywhere"). This includes the report's improvement-3 numbers and the `result.md` G3 section.
  - **String presence only.** `find` (`:104–111`) only tests whether the value's string occurs anywhere in a file. It never compares a number with the specific value it claims to stand for. A status other than `일치` arises only when no file at all contains the string (`:144`), so a mismatch can never be reported.
  - **Meaningless sources pass as evidence.** In `number-check.md`:
    - 412 (round-2 SEND p95) is sourced to "개선 3 원자료: R1.app.vmstat.txt" (`:195`);
    - 939 (v1 CONNECT p95) to `R2.app.vmstat.txt` / `R5.app.vmstat.txt` (`:200`);
    - 500 to `R2.app.vmstat.txt` / `cleanup-before-R2.txt` (`:196`).
  - **Hard-coded formula rows.** Entries in `formulas()` (`:53–73`, e.g. "72", "87", "30", "95") are attached as sources and count as a match without being computed.
  - **One row per distinct value, not per occurrence.** `:129–135` merge different meanings of the same value into one row. `:147` truncates "쓰인 곳" to three sections.
- **Decision broken:**
  - C-r1-02 (수용): "개선 3 뒤 숫자의 출처는 `measurement/` 원자료로 고정".
  - REQ-003: "보고서 … 에 나오는 숫자마다 한 줄: 숫자, 쓰인 곳 … 출처, 일치 여부". The source rule: "개선 3 뒤 숫자는 이 태스크 `measurement/` 의 원자료 파일을 출처로 함".
  - REQ-003 acceptance: "불일치 0".
- **Impact:** "불일치 0" carries no weight. A transcribed or swapped number still records `일치` if the string appears in any file, and many 2–4 digit values appear in vmstat output. Examples: the wrong repetition's value, or a round-3 value written as an improvement-3 value. C-r1-02 was accepted to rule out exactly this failure. AT-001 and AT-003 rest on this table.

### V-r1-03 `result.md` has no number-check summary

- **Kind:** an acceptance criterion not met.
- **Grounds:** `.pipeline/tasks/20261207-loadtest-wrapup/result.md` has no line giving the number of values checked or the mismatch count. The only count is the script's header line in `number-check.md:5` ("출처 없음: 0건"). That reports missing sources, not mismatches.
- **Decision broken:**
  - REQ-003 acceptance: "`result.md` 에 대조 결과 요약(숫자 개수, 불일치 0)".
  - Intent 성공 기준 3: "대조 결과를 `result.md` 에 남김".
- **Impact:** the task record does not state that intent criterion 3 was met.

### V-r1-04 The report's conclusion gives only two of the four time-point medians

- **Kind:** an acceptance criterion not met.
- **Grounds:** `docs/loadtest/improvement-loop-report.md`, section "1. 결론" (diff line 14), states only "초당 화면 흐름 8.86 → 29.07, 약 3.3배". The improvement-1 and improvement-2 medians (10.86, 22.03) are not in the conclusion. They appear only in section 2.
- **Decision broken:** REQ-002 절 구성 1: "결론: 네 시점의 한계 중앙값과 기준선 대비 배수, 지금 한계를 정하는 것, 남은 일".
- **Impact:** low. The numbers are in section 2. The conclusion still does not match the fixed section content.

## Follow-ups

- `result.md:21` still shows G4 as "(작성 중)" with empty grounds. The "비평 결정", "구현 후 검증", "gate 근거" and "핵심 결정과 기각한 대안" sections are still empty.
- Spot checks of report numbers against earlier rounds all matched:
  - baseline: per-rep limits, stage-3 steal 49.6–50.2%, first-failing API counts;
  - improvement 1: stage-3 steal 35.7–39.4%, 4/5 APIs, 1,100–1,529, 55.6%;
  - improvement 2: stage-3 steal 2.0–2.9%, 74.3–76.1%, 691.

  Only the checking method above is in question, not these values.
