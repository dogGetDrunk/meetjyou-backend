### X-2 product-defect

- The repair trigger stating that `AC1`, `AC2`, `AC3`, `AC4`, `AC5`, `AC6`, `AC7`, `AC8`, `AC9`, `AC10`, `AC11`, `AC14`, and `AC15` pass on the empty skeleton resulted from a build-configuration defect in `build.gradle.kts` (now covered by `spec.md` `REQ-003`), not from a defect in the locked acceptance tests.
- As recorded in `decisions.md`, `tasks.withType<Test>` previously did not declare `.github/workflows/ci.yml` and `scripts/ci-queue-skip.py` as test inputs, so Gradle reused a cached pass (`:test FROM-CACHE`) on the empty skeleton instead of re-executing the suite.
- Direct inspection of `build.gradle.kts` confirms `tasks.withType<Test>` now declares both `.github/workflows/ci.yml` and `scripts/ci-queue-skip.py` via `queueCheckFiles` with `PathSensitivity.RELATIVE`, matching the existing `deployFiles` declaration directly above it; `decisions.md` records this fix in commit `4b1260c`, and `spec.md` `REQ-003` and `spec-changelog.md` document the requirement.
- With that input declaration in place, changing, removing, or reverting either `.github/workflows/ci.yml` or `scripts/ci-queue-skip.py` invalidates Gradle's test task cache; `decisions.md` records that re-running `mortar gate --new-tests` with the unchanged locked tests against the empty skeleton returned `accepted`, with all 13 cases failing as expected.
- Reviewing the available locked test definitions for `AC1`, `AC2`, `AC3`, `AC4`, `AC5`, `AC6`, `AC7`, `AC8`, `AC9`, `AC10`, `AC11`, `AC14`, and `AC15` against `intent.md`, `spec.md`, `decisions.md`, and `config/detekt/detekt.yml` found no defect that would cause them to be skipped, assert nothing, or pass without the required behavior, and no requirement change that needs a test edit. (Note that the trailing portion of the third test definition was truncated in the prompt; no defect is indicated there, and `decisions.md` confirms the unchanged suite fails on all 13 cases on the empty skeleton once Gradle runs it.)
- No acceptance test files are modified or rewritten in this round because `X-2` is judged `product-defect`, already addressed by the `build.gradle.kts` input declaration.

## Questions

None.
