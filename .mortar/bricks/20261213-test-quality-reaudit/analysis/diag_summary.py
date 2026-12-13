"""Summarizes the test-run health diagnostics (spec REQ-007) into one JSON file.

Inputs, all under build/reports/diag/ (made by diag_runs.sh and the PIT baseline runs):
  pit-<name>.log            verbose PIT baselines (`./gradlew pitest -PpitestVerbose -PtestContextCacheMax=<n>`)
  <step>-<n>/*.xml          Gradle JUnit XML of each diagnostic test run, <step>-<n>/kover/report.xml for Kover runs
Run: python3 diag_summary.py <repo root> <out.json>  (not -I: it imports check_skipped from this folder)
"""
import glob
import json
import os
import re
import sys
import xml.etree.ElementTree as ET

import check_skipped

CACHE_STATS = re.compile(r"ApplicationContext cache statistics: \[[^\]]*?size = (\d+), maxSize = (\d+), "
                         r"parentContextCount = \d+, hitCount = (\d+), missCount = (\d+), failureCount = (\d+)\]")
PIT_LINES = {
    "testsExamined": re.compile(r">> (\d+) tests examined"),
    "coverageSeconds": re.compile(r"Calculated coverage in (\d+) seconds"),
    "lineCoverage": re.compile(r">> Line Coverage \(for mutated classes only\): (\d+/\d+)"),
    "mutations": re.compile(r">> Generated (\d+) mutations Killed (\d+)"),
}
# What the RestTemplate debug log says about a response: its status and the content type it is read as.
CLIENT_RESPONSE = re.compile(r"Response (\d{3}[ A-Z_]*)")
CLIENT_READING = re.compile(r'Reading to \[[^\]]*\](?: as "([^"]+)")?')
APPLE_SPEC = "AppleInvalidClaimsLoginIntegrationTest"


def last_cache_stats(text):
    """The final statistics line: size is the number of contexts alive at the end, missCount how many were built."""
    found = CACHE_STATS.findall(text)
    if not found:
        return None
    size, max_size, hits, misses, failures = (int(v) for v in found[-1])
    return {"size": size, "maxSize": max_size, "hitCount": hits, "missCount": misses, "failureCount": failures}


def pit_baseline(path):
    with open(path, encoding="utf-8", errors="replace") as f:
        text = f.read()
    out = {"cacheStats": last_cache_stats(text)}
    for key, pattern in PIT_LINES.items():
        match = pattern.search(text)
        out[key] = match.groups() if match and len(match.groups()) > 1 else (match.group(1) if match else None)
    skipped = check_skipped.skipped_tests(text.splitlines())
    out["skipped"] = [{"class": c, "name": n} for c, n in skipped]
    return out


def junit_run(directory):
    """Totals, failing leaves and cache statistics of one Gradle test run."""
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    failing, stats_text = [], []
    for path in sorted(glob.glob(os.path.join(directory, "*.xml"))):
        root = ET.parse(path).getroot()
        for key in totals:
            totals[key] += int(root.get(key, 0))
        out_node = root.find("system-out")
        if out_node is not None and out_node.text:
            stats_text.append(out_node.text)
        for case in root.iter("testcase"):
            problem = case.find("failure")
            if problem is None:
                problem = case.find("error")
            if problem is not None:
                message = (problem.get("message") or problem.text or "").strip().splitlines()
                failing.append({"class": case.get("classname"), "name": case.get("name"),
                                "message": message[0][:300] if message else ""})
    joined = "\n".join(stats_text)
    return {"totals": totals, "failing": failing, "cacheStats": last_cache_stats(joined),
            "clientResponses": client_responses(joined) if failing else None}


def client_responses(text):
    """Distinct (status, content type) pairs the client saw, to show what a failing request got back."""
    pairs = {}
    status = None
    for line in text.splitlines():
        response = CLIENT_RESPONSE.search(line)
        if response and "RestTemplate" in line:
            status = response.group(1).strip()
            continue
        reading = CLIENT_READING.search(line)
        if reading and "RestTemplate" in line and status:
            key = f"{status} | {reading.group(1) or '-'}"
            pairs[key] = pairs.get(key, 0) + 1
            status = None
    return pairs


def kover_totals(directory):
    path = os.path.join(directory, "kover", "report.xml")
    if not os.path.exists(path):
        return None
    root = ET.parse(path).getroot()
    out = {}
    for counter in root.findall("counter"):
        covered, missed = int(counter.get("covered")), int(counter.get("missed"))
        out[counter.get("type")] = {"covered": covered, "missed": missed, "total": covered + missed}
    return out


def flaky_rate(runs, prefixes):
    """prefixes: one run-name prefix or a tuple of them."""
    chosen = {k: v for k, v in runs.items() if k.startswith(prefixes)}
    failed = [k for k, v in chosen.items() if any(APPLE_SPEC in (f["class"] or "") for f in v["failing"])]
    return {"runs": len(chosen), "runsWithAppleFailure": len(failed), "failedRuns": sorted(failed)}


def main(root, out_path):
    diag = os.path.join(root, "build", "reports", "diag")
    report = {"pitBaselines": {}, "runs": {}}
    for path in sorted(glob.glob(os.path.join(diag, "pit-*.log"))):
        report["pitBaselines"][os.path.basename(path)[4:-4]] = pit_baseline(path)
    for directory in sorted(glob.glob(os.path.join(diag, "*-*/"))):
        name = os.path.basename(os.path.normpath(directory))
        run = junit_run(directory)
        run["kover"] = kover_totals(directory)
        report["runs"][name] = run
    report["appleFlaky"] = {"alone": flaky_rate(report["runs"], "apple1-"),
                            "authPackage": flaky_rate(report["runs"], "apple2-"),
                            "fullRuns": flaky_rate(report["runs"], ("caponly-", "kover0-", "kover8-"))}
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
