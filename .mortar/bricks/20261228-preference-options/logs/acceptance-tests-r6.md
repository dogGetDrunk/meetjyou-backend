### X-2 product-defect

- All eight cases (`AC1`–`AC8`) are grounded in the approved `intent.md`, `spec.md`, and recorded `decisions.md`; reviewing the locked tests against those documents finds no test defect and no criteria gap.
- For `AC1`–`AC6`, the repair trigger ("passes on the empty skeleton as well") came from the initial skeleton rather than the tests. As recorded in `decisions.md`, the first skeleton commit (`425da0f`) already added the seven new values settled in `spec.md`, which completed the behavior under test for the H2-backed checks. When the same locked tests were run against a skeleton omitting those additions (`d5c4147`), `mortar gate --new-tests` was accepted and the gate failed as expected.
- For `AC7` and `AC8`, the configured gate (`./gradlew test build`) does not execute `dockerTest`. As already recorded in `decisions.md` (resolution of `acceptance-tests-r3 Q2`), those two cases are verified separately via `./gradlew dockerTest` (in PR CI and locally when Docker is available), so a passing local gate is not evidence that they pass on an empty skeleton or fail to assert behavior.
- No changes to the locked tests are warranted; keeping them intact is correct.

## Questions

None.
