"""Summarizes the test-run health diagnostics (spec REQ-007) into one JSON file.

Inputs: build/reports/diag/<step>/results/*.xml (Gradle JUnit XML of each run diag_runs.sh kept) and
<step>/kover-report.xml, plus the main Kover XML of each test task under data/kover/.
Run (from this folder): python3 -I diag_summary.py <repo root> <out.json>
"""
import glob
import json
import os
import re
import sys
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))


CACHE_STATS = re.compile(r"ApplicationContext cache statistics: \[[^\]]*?size = (\d+), maxSize = (\d+), "
                         r"parentContextCount = \d+, hitCount = (\d+), missCount = (\d+), failureCount = (\d+)\]")
# What the RestTemplate debug log says about a response: its status and the content type it is read as.
CLIENT_RESPONSE = re.compile(r"Response (\d{3}[ A-Z_]*)")
CLIENT_READING = re.compile(r'Reading to \[[^\]]*\](?: as "([^"]+)")?')


def last_cache_stats(text):
    """The statistics line with the most misses: the test task forks several JVMs, each with its own cache
    and its own log lines, and the busiest one shows how many contexts one suite run builds."""
    found = CACHE_STATS.findall(text)
    if not found:
        return None
    size, max_size, hits, misses, failures = max((tuple(int(v) for v in row) for row in found), key=lambda r: r[3])
    return {"size": size, "maxSize": max_size, "hitCount": hits, "missCount": misses, "failureCount": failures}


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


def kover_totals(path):
    if not os.path.exists(path):
        return None
    root = ET.parse(path).getroot()
    out = {}
    for counter in root.findall("counter"):
        covered, missed = int(counter.get("covered")), int(counter.get("missed"))
        out[counter.get("type")] = {"covered": covered, "missed": missed, "total": covered + missed}
    return out


def past_defects(directory):
    """Per revived defect (run_past_defects.sh): each test task's totals and the leaves that failed."""
    out = {}
    for defect_dir in sorted(glob.glob(os.path.join(directory, "defect-*/"))):
        tasks = {}
        for task in ("test", "dockerTest"):
            results = os.path.join(defect_dir, task)
            if os.path.isdir(results):
                run = junit_run(results)
                tasks[task] = {"totals": run["totals"], "failing": run["failing"]}
        out[os.path.basename(os.path.normpath(defect_dir))] = tasks
    return out


def main(root, out_path):
    """Every diagnostic run diag_runs.sh kept, and the main Kover XML of each test task beside them."""
    diag = os.path.join(root, "build", "reports", "diag")
    report = {"runs": {}, "mainKover": {}}
    for directory in sorted(glob.glob(os.path.join(diag, "*", "results"))):
        step = os.path.basename(os.path.dirname(directory))
        run = junit_run(directory)
        run["kover"] = kover_totals(os.path.join(os.path.dirname(directory), "kover-report.xml"))
        report["runs"][step] = run
    report["pastDefects"] = past_defects(os.path.join(root, "build", "reports", "past-defects"))
    for task in ("test", "dockerTest", "gatlingTest"):
        report["mainKover"][task] = kover_totals(os.path.join(HERE, "data", "kover", f"{task}-report.xml"))
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
