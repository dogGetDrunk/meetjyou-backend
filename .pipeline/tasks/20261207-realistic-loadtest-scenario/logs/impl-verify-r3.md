No defects found.

## Follow-ups
- C-r1-03 in `decisions.md` still bases its PAR estimate on a top stage of 16 sessions/s. The fix lowered the stage list to 1, 2, 3, 5, 8, 10, 13 (`docs/loadtest/measurement-protocol.md`, stage-height row). The PAR arithmetic does not change: 30 PAR sessions per stage and still 7 stages per repetition, so the old estimate overstates the load. Only the decision row's wording is stale.
- Runbook step 1-3 now sets the token switch and the token lifetime (`LOAD_TEST_TOKEN_TTL_MILLIS`) by editing the app host's `.env` directly. `deploy.yml` rewrites `.env` from GitHub secrets and has no TTL entry, so any deploy during a measurement drops the lifetime and resets the switch to whatever the secret says. Only the protocol's main-merge freeze guards against this. The runbook mentions the rewrite only in the shutdown step (6-2), not in step 1-3.
