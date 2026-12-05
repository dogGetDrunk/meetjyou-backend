No defects found.

## Follow-ups

- Almost all of the fix diff is the `origin/main` merge (tasks `20261205-bad-request-500` and `20261205-check-then-write-race`). This task's own code change is only the test-pool `minimum-idle: 2` in `src/test/resources/application-test.yml:10-11`. That setting only changes how many idle connections the pool opens up front. `TermsPublishConnectionIntegrationTest` checks `activeConnections`, the connections in use, so the setting does not change what it proves. The concurrency dockerTests that need a warm pool still set `minimum-idle` themselves.
