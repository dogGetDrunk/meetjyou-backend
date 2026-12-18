# Handoff: usage and boundary instruction check (for an independent session)

Agent-facing. The human reads the report this produces, not this file.

## Goal

Check, on past defects nobody involved in writing it has seen, whether the two-part test-writing
instruction in `docs/testing/usage-boundary/draft.md` ("Where the unit's output goes" and "The real
database") makes test-writing agents catch real past defects more often than a neutral instruction.

The draft's author did not look at the defects you will pick. Keep it that way: do not edit the draft,
do not reword it, do not add hints about your defects anywhere in the prompts.

## What already exists (reuse it)

- Previous experiments and their report: `docs/testing/oracle-separation-experiment.md`
- Harness: `docs/testing/oracle-experiment/scripts/` (`build_inputs.py`, `compose_prompts.py`,
  `run_eval.sh`, `judge_leaves.py`, `neutral_header.md`). `build_inputs.py` and `run_eval.sh` hard-code the
  three old defects (A1, A2, B); extend or copy them for the new defects rather than rewriting the method
- Method to keep: the buggy variant is HEAD with the defect diff applied in reverse of its fix; comments
  are stripped from every source shown to writers and imports made unused by the defect are dropped
  (they explain or hint at the fix); one Sonnet writer per prompt, which reads only its prompt file and
  writes one file without running anything; leaf-level verdicts on fixed vs buggy code

## Step 1: pick the defects (pre-registered rule, follow it as written)

1. Candidates: commits on `origin/main` whose subject starts with `fix` (Conventional Commits), newest
   first. Exclude the three defects already used: `@JsonIgnore` on `CreatePlanRequest` and on
   `CreatePartyRequest` validation methods, and `@JdbcTypeCode` on `IdempotencyKey.resourceUuid`.
2. A candidate is eligible only if all hold:
   - the fix changes production code under `src/main` (not only tests, docs, build, CI or infra)
   - the defect lives in one unit (one class, or a class plus its repository) and can be brought back by
     reverting the `src/main` part of the fix as one diff that still compiles
   - an automated test of that unit, in `test` or `dockerTest`, can observe it (it is not about
     timing under load, production data, or an outside service's live behavior)
3. Take the first three eligible candidates. Do not skip an eligible one because of what kind of defect
   it is: the point is to test the draft on defects it was not written for.
4. Record every candidate you looked at, eligible or not, with the reason, in
   `docs/testing/usage-boundary/defects.md`, before writing any prompt.

## Step 2: conditions

For each defect, 3 repetitions of each condition (18 writers in total, Sonnet):

- `neutral`: `neutral_header.md` with the unit's buggy source only (the same as the earlier control)
- `slots`: the same, plus the draft's "instruction body" text verbatim (with `{REAL_DB_TEST_LOCATION}`
  filled with the value given in the draft) placed right after the first paragraph of the header, plus
  a section "Consumers of the unit" holding the comment-stripped buggy-state source of every file under
  `src/main` that references the unit's class name (found by a plain text search; include them all in
  search order, at most 8 files; if more, take the first 8 and record that)

Keep everything else identical between the two conditions. Types a test needs only to compile may go in
both conditions, as the earlier control did for the `IdempotencyScope` enum.

## Step 3: run and judge

- Generated files are kept as `.kt.txt` (Konsist and detekt scan every `.kt` in the repo)
- Run the judge outside the sandbox (Docker); pass fully qualified class names to `--tests` (a Kotest
  wildcard filter fails with initializationError); use awk, not `grep -P`
- Raw JUnit XML stays uncommitted (stack-trace locations trip `LineReferenceConventionTest`); keep the
  leaf table with failure messages
- After the run `git status --short src` must be clean

## Step 4: decision rule (fixed now, apply as written)

- Main measure: files that catch the defect (at least one detecting leaf), `slots` vs `neutral`, out of 9
- `slots` catches at least 2 more files than `neutral`, and its misguided leaves (fail on fixed, pass on
  buggy) are not more than `neutral`'s → recommend adding the two parts to mortar
- Otherwise → do not recommend; say which part (if any) the generated tests used and why it did not help
- Report per defect too; a gain on one defect only is reported as such

## Deliverables

- `docs/testing/usage-boundary-experiment.md` in Korean for the human (style: the earlier report):
  defects picked and skipped, design, tables, per-defect reasons, the decision under the fixed rule,
  limits
- Inputs, prompts, generated tests, judge tables and scripts under `docs/testing/usage-boundary/`
- Branch from `origin/main`, full `./gradlew test` passing, commit, push, PR, merge after CI through the
  merge queue (GraphQL `enqueuePullRequest`; `gh pr merge` fails silently here), as `CLAUDE.md` allows
- Do not change `mortar` or anything outside this repository; that decision is the human's after the
  report
