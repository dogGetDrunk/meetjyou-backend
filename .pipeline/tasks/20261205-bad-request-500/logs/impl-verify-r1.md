No defects found.

## Follow-ups

- Milestone 4 says to record the red-check run (src/main reverted to base, every [reproduction] case failing) in `result.md`. That file is still the empty template. Only the change log line about the wrong-length Google signature mentions the run. It needs to be filled in before the PR.
- The Apple HS256 login integration case (`AppleInvalidClaimsLoginIntegrationTest` `invalidTokens()`) checks only the 401 status, not `errorCode = INVALID_JWT`. The error code is covered only indirectly, by the decoder unit test throwing `InvalidJwtException`.
