## Closure
- V-r1-01: closed — `.pipeline/tasks/20261207-loadtest-wrapup/result.md:113` records the artifact link. Line 115 records the `get_artifact` read scope `"read":"owner"`, and line 116 records the HTML source search for addresses, accounts, secrets and names with its result (whole section: `result.md:111-118`).
- V-r1-02: closed — `.pipeline/tasks/20261207-loadtest-wrapup/number_check.py:241` reads improvement-3 values only from this task's `measurement/` (`Round("20261207-loadtest-wrapup")`, log counts at `:242`). `:348` `Doc.claim` passes a number only when the rendered expected sentence, built from that meaning's source value, is in the named section. `:364` `unclaimed` fails any number no claim covers. `:353` gives a repeated sentence its own claim. The string-presence `find`, the cross-round fallback and the hard-coded `formulas()` rows are gone.
- V-r1-03: closed — `.pipeline/tasks/20261207-loadtest-wrapup/result.md:105` gives the number-check summary: report 512 numbers, mismatches 0. G3 section and artifact follow at `:106-107`, matching `number-check.md:9`, `:129` and `:190`.
- V-r1-04: closed — `docs/loadtest/improvement-loop-report.md:8` now states all four medians in the conclusion: "기준선 8.86 → 개선 1 뒤 10.86 → 개선 2 뒤 22.03 → 개선 3 뒤 29.07, 기준선 대비 약 3.3배".

No defects found.

## Follow-ups
- `result.md:108` says the mutation check caught all 5 planted errors and that the old string check passed 3 of them. This run is read-only, so it did not re-run that check, and the claim is unverified here.
- `result.md:142` still holds `GATE_PLACEHOLDER` in the "gate 근거" section.
