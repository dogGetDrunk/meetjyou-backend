"""Lists the tests PIT skipped because they failed without any mutation, and fails when one is off the allowlist.

PIT runs with skipFailingTests, so a red baseline no longer stops it; without this check a broken test would
drop out of the measurement silently. PIT names a skipped test only in its verbose log, as a SEVERE line
"Description [testClass=..., name=...]" written by the coverage minion, so run_pitest.sh passes -PpitestVerbose.

Run: python3 -I check_skipped.py <pit log> [<pit log> ...]   (exit 1 when a skipped test is not allowed)
     python3 -I check_skipped.py --junit <Gradle test-results dir>   (a Kover run: its failed tests instead)
A Kover run keeps going past failed tests (ignoreFailures), so the same allowlist judges its failures.
"""
import glob
import json
import os
import re
import sys
import xml.etree.ElementTree as ET

# Tests the brick intent names as known to fail outside a regular Gradle run (risk handling, rebuttal 3).
ALLOWED_SKIP_CLASSES = frozenset({
    "com.dogGetDrunk.meetjyou.auth.social.apple.AppleInvalidClaimsLoginIntegrationTest",
    "com.dogGetDrunk.meetjyou.post.PostIdempotencyIntegrationTest",
})

SKIP_LINE = re.compile(r"PIT >> SEVERE : Description \[testClass=(?P<cls>[^,\]]+), name=(?P<name>.*)\]\s*$")


def skipped_tests(lines):
    """Returns (test class, test name) pairs in first-seen order, each once."""
    seen = {}
    for line in lines:
        match = SKIP_LINE.search(line)
        if match:
            seen.setdefault((match["cls"], match["name"]), None)
    return list(seen)


def disallowed(skipped):
    return [entry for entry in skipped if entry[0] not in ALLOWED_SKIP_CLASSES]


def failed_tests(results_dir):
    """(class, name) of every test case with a failure or an error in Gradle's JUnit XML results."""
    failed = []
    for path in sorted(glob.glob(os.path.join(results_dir, "*.xml"))):
        for case in ET.parse(path).getroot().iter("testcase"):
            if case.find("failure") is not None or case.find("error") is not None:
                failed.append((case.get("classname"), case.get("name")))
    return failed


def main_junit(results_dir):
    failed = failed_tests(results_dir)
    bad = disallowed(failed)
    print(json.dumps({
        "failed": [{"class": c, "name": n} for c, n in failed],
        "disallowed": [{"class": c, "name": n} for c, n in bad],
    }, ensure_ascii=False, indent=1))
    return 1 if bad else 0


def main(paths):
    skipped = []
    for path in paths:
        with open(path, encoding="utf-8", errors="replace") as handle:
            skipped.extend(entry for entry in skipped_tests(handle) if entry not in skipped)
    bad = disallowed(skipped)
    print(json.dumps({
        "skipped": [{"class": c, "name": n} for c, n in skipped],
        "disallowed": [{"class": c, "name": n} for c, n in bad],
    }, ensure_ascii=False, indent=1))
    return 1 if bad else 0


if __name__ == "__main__":
    if sys.argv[1:2] == ["--junit"]:
        sys.exit(main_junit(sys.argv[2]))
    sys.exit(main(sys.argv[1:]))
