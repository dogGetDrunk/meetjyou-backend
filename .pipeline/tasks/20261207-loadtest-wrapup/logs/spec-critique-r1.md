### C-r1-01 REQ-001 drops the buffer pool miss figure and leaves the measurement commit ambiguous

- **Grounds:** the intent's 포함 범위 lists the G3 record items as "단계별 DB steal과 자원, 버퍼 풀 미스", followed by "측정 커밋". REQ-001's column list has "단계별 서버 자원(6, 8, 10단계의 5회 범위)" and "조건(시간, 커밋, …)". It never mentions the buffer pool miss. Its "커밋" could mean the server commit `f43714d` or the commit that holds the measurement scripts and raw data.
- **Impact:** the implementer could write the G3 section without the buffer pool miss and still meet REQ-001's acceptance criterion ("위 칸이 모두 있고"). That would leave an intent in-scope item undelivered.
- **Suggested fix:** add "버퍼 풀 미스 (6, 8, 10단계)" to REQ-001's columns. Split the condition into two fields: server commit, and the measurement data commit.

### C-r1-02 Nothing in the plan checks the numbers in REQ-001 against the raw data

- **Grounds:** REQ-001's acceptance says "각 숫자가 `measurement/` 의 결과 JSON … 와 일치함", and its test says "REQ-003 의 숫자 대조표로 확인". REQ-003 only covers "보고서와 아티팩트에 나오는 숫자". The G3 section of `result.md` has many numbers that will not appear in the report: per-rep FAIL shapes, 6/8/10단계 resource ranges, PAR call counts, server log counts, cleanup residue.
- **Second problem, circular checking:** intent success criterion 3 names "이 태스크의 `result.md`" as a valid source for the report. So the report's 개선 3 numbers would be checked against a section that was never itself checked against `measurement/`.
- **Impact:** AT-001 has no evidence path. A transcription error in `result.md` would pass into the report with "일치" recorded.
- **Suggested fix:** pick one:
  - extend `number-check.md` to cover every number in the G3 section of `result.md`, with the raw file as source;
  - or require the report's 개선 3 numbers to name a `measurement/` file as their source, not `result.md`.

### C-r1-03 The plan never says which protocol the baseline used, yet compares it with v2 time points as if the same

- **Grounds:** report 7절 states the v1 protocol: "단계 1, 2, 3, 5, …, 3회", i.e. 3 repetitions with a coarser stage list. The intent calls the current one "공유 측정 규약 v2". The spec never says which time points (기준선, 개선 1 뒤) were measured under v1 and which under v2. It then compares all four directly:
  - 2절 table: "반복별 한계 단계" and "흔들림" in the same column;
  - 차트 1: median comparison, plus "기준선 대비 배수" in 1절;
  - 차트 3: "값은 5회 범위의 최댓값", but a v1 point has 3 reps;
  - REQ-004: "시점별 반복 5회의 한계(점)".
  
  The plan also compares by stage number ("3단계(초당 흐름 약 11)"). That is valid only if v1's stage 3 had the same load as v2's stage 3.
- **Impact:** if any time point is v1, the report presents medians, jitter and the "5회" ranges as comparable when they are not. That would make the headline multiplier and 차트 3 wrong or misleading, and the 3-vs-5 rep mismatch would show up as an unexplained gap in the table.
- **Suggested fix (open item for the main designer, not decided here):**
  - state the protocol version and rep count for each of the four time points in the spec header;
  - if any is v1, decide how the table, charts and multiplier handle it (separate marker, footnote, or exclusion from the multiplier);
  - compare 차트 3 by flows/s, not by stage number;
  - replace "5회" with "그 시점의 반복 수" wherever it applies.

### C-r1-04 The artifact's required charts carry numbers the report does not have, which breaks "same numbers as the report"

- **Grounds:** intent success criterion 4 says the artifact shows "md 보고서와 같은 결론과 숫자". REQ-004's acceptance says "숫자가 보고서와 같음". Two of REQ-004's own charts need data the report (REQ-002) never includes:
  - "개선 3 뒤 단계별 DB steal과 앱 CPU(1~10단계)". The report has step 3 steal only, and REQ-001 covers only 6/8/10단계;
  - "시점별 반복 5회의 한계(점)". If plotted in flows/s, the report's 2절 has only "반복별 한계 단계".
- **Impact:** the artifact cannot meet AT-004 as written. Either the charts get dropped during implementation, or the acceptance criterion is quietly broken.
- **Suggested fix:** pick one:
  - add those series (as a table) to the report, e.g. an appendix under 6절;
  - or narrow REQ-004's chart list to numbers the report already has.
  
  Either way, list the series in REQ-003 with their raw-data sources.

### C-r1-05 REQ-004 drops the "private" requirement from its acceptance, and the verifier cannot see the artifact

- **Grounds:** intent success criterion 4 says "아티팩트 하나가 비공개로 발행되고". REQ-004's acceptance has only "발행 성공, 숫자가 보고서와 같음", so the privacy check is gone. In addition:
  - the source lives in an out-of-repo scratchpad ("태스크 폴더 밖 scratchpad");
  - the result is a private claude.ai artifact;
  - the spec names no publishing tool or step, and no way to confirm the result is private.
  
  The headless, read-only implementation verifier can open neither the scratchpad nor the private artifact. The "아티팩트 구역" rows of `number-check.md`, and the rule against addresses, accounts, secrets and personal names, therefore cannot be checked independently.
- **Impact:** AT-004 and the artifact half of AT-003 cannot be verified. A public link, or a leaked operational detail, would go unnoticed.
- **Suggested fix (open item for the main designer):**
  - add "비공개 확인" and "운영 주소, 계정, 비밀값, 사람 이름 없음" to REQ-004's acceptance;
  - state how publishing is done and how privacy is confirmed;
  - state what evidence reaches the verifier without putting the artifact in the repo. For example, `number-check.md` could quote each artifact number with its chart and section label, plus a recorded statement that the publish mode is private.

### C-r1-06 REQ-002 has no acceptance check that the public report contains no operational addresses, accounts or secrets

- **Grounds:** REQ-002 10절 says "공개 레포라 운영 주소, 계정, 비밀값을 쓰지 않음". The report also quotes environment details (3절 "운영 EC2 앱 + OCI DB VM") and log-derived evidence (4절 "근거(자원, 로그, 로컬 재현)"). REQ-002's acceptance covers only sections, charts, the comparison table and line references. REQ-005 does carry this check ("비밀값이나 운영 주소 … 서술이 없음"), so the two documents are treated inconsistently.
- **Impact:** a host name, DB account name or log excerpt with an address could reach a public repo without failing any acceptance item.
- **Suggested fix:** add to REQ-002's acceptance: "운영 주소(호스트, IP, 도메인), 계정 이름, 비밀값 없음". Have the post-implementation verification check it.
