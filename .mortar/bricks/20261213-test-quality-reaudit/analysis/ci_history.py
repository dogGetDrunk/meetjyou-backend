"""Summarizes CI run history: durations and failure classes.

Run (from this folder): python3 ci_history.py <out.json> <runs page JSON> [...]
Pages come from: gh api "repos/dogGetDrunk/meetjyou-backend/actions/workflows/ci.yml/runs?per_page=100&page=N"
  --jq '[.workflow_runs[] | {id, event, conclusion, run_attempt, created_at, run_started_at, updated_at, head_branch}]'
The failure classes were judged by reading each failed log (gh run view <id> --log-failed); the reasons
are in data/ci-history.md.
"""
import json
import statistics
import sys
from datetime import datetime

# run id -> (class, failing test). "flaky" = the same code passed on a rerun, in the merge queue, or
# before reaching main; "flaky_suspected" = a test already confirmed flaky failed on a PR.
FAILURES = {
    42367967382: ("flaky", "BroadcastConcurrencyDockerTest"),
    42649167679: ("unknown", "PlaceImportApiIntegrationTest"),
    42812719208: ("flaky", "ChatAccessRevocationIntegrationTest"),
    46869848496: ("real", "compileDockerTestKotlin"),
    46881916277: ("flaky_suspected", "ChatAccessRevocationIntegrationTest"),
    46903366186: ("flaky", "ChatStompFrameGuardIntegrationTest"),
    47004768007: ("flaky", "ChatStompFrameGuardIntegrationTest"),
    47478877245: ("unknown", "SharedMySqlDockerTest"),
    47479806350: ("flaky", "dockerTest MySQL connection"),
    47545052249: ("flaky", "ChatStompFrameGuardIntegrationTest"),
    47592285212: ("real", "EntityColumnWidthDockerTest"),
    47623081839: ("flaky", "ChatStompFrameGuardIntegrationTest"),
    47624864170: ("flaky", "ChatStompFrameGuardIntegrationTest"),
    47692064968: ("flaky", "ChatStompFrameGuardIntegrationTest"),
    47834084016: ("real", "compileDockerTestKotlin"),
    49227775540: ("real", "RefreshTokenRotationConcurrencyDockerTest"),
}


def minutes(run):
    start = datetime.fromisoformat(run["run_started_at"].replace("Z", "+00:00"))
    end = datetime.fromisoformat(run["updated_at"].replace("Z", "+00:00"))
    return (end - start).total_seconds() / 60


def duration_stats(runs, event):
    values = sorted(minutes(r) for r in runs if r["event"] == event and r["conclusion"] == "success")
    if not values:
        return None
    return {"runs": len(values), "median": round(statistics.median(values), 1),
            "p90": round(values[int(len(values) * 0.9)], 1)}


def main(argv):
    runs = []
    for path in argv[2:]:
        with open(path, encoding="utf-8") as f:
            runs.extend(json.load(f))
    # Only failures inside the fetched window count; an older run drops out once 200 newer ones exist.
    ids = {r["id"] for r in runs}
    failures = {i: v for i, v in FAILURES.items() if i in ids}
    flaky = [i for i, (c, _) in failures.items() if c == "flaky"]
    by_test = {}
    for i in flaky:
        by_test[failures[i][1]] = by_test.get(failures[i][1], 0) + 1
    data = {
        "runs": len(runs),
        "from": min(r["created_at"] for r in runs)[:10],
        "to": max(r["created_at"] for r in runs)[:10],
        "durations": {e: duration_stats(runs, e) for e in ["pull_request", "merge_group", "push"]},
        "failedRuns": sum(1 for r in runs if r["conclusion"] == "failure"),
        "rerunPassed": sum(1 for r in runs if r["run_attempt"] > 1 and r["conclusion"] == "success"),
        "flakyRuns": len(flaky),
        "flakyRatio": round(len(flaky) / len(runs), 4),
        "flakyByTest": dict(sorted(by_test.items(), key=lambda kv: -kv[1])),
        "realFailures": sum(1 for c, _ in failures.values() if c == "real"),
        "unknownFailures": sum(1 for c, _ in failures.values() if c in ("unknown", "flaky_suspected")),
    }
    with open(argv[1], "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
    print(json.dumps(data, ensure_ascii=False))


if __name__ == "__main__":
    main(sys.argv)
