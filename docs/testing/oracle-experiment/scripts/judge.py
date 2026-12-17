"""Classify every generated test file from the JUnit XML that run_eval.sh kept.

Run from the repository root: python3 -I docs/testing/oracle-experiment/scripts/judge.py
Writes results/judgments.tsv and results/summary.md.

A file's outcome on one code version is "pass" when it ran at least one test and none failed or
errored, "fail" when any test failed or errored, "none" when no result exists (the spec did not
start, for example a Spring context that could not load counts as an error in the XML).
  detected  : fail on the buggy code, pass on the fixed code
  missed    : pass on both
  misguided : pass on the buggy code, fail on the fixed code (encodes the bug as intended)
  broken    : fail on both, or no result on either side
  compile   : did not compile (dropped before running)
"""
import collections
import pathlib
import xml.etree.ElementTree as ET

EXP = pathlib.Path("docs/testing/oracle-experiment")
RESULTS = EXP / "results"
DEFECTS = ["a1", "a2", "b"]
CONDITIONS = ["code", "spec", "both"]
REPETITIONS = 3


def class_name(defect: str, condition: str, rep: int) -> str:
    return f"OracleExp{defect.upper()}{condition.capitalize()}R{rep}Test"


def outcomes(phase: str) -> dict:
    found = {}
    for xml in (RESULTS / "junit" / phase).glob("TEST-*.xml"):
        suite = ET.parse(xml).getroot()
        name = suite.get("name", "").rsplit(".", 1)[-1]
        tests = int(suite.get("tests", 0))
        bad = int(suite.get("failures", 0)) + int(suite.get("errors", 0))
        previous = found.get(name, (0, 0))
        found[name] = (previous[0] + tests, previous[1] + bad)
    return {name: ("fail" if bad else "pass" if tests else "none", tests, bad) for name, (tests, bad) in found.items()}


def classify(fixed: str, buggy: str) -> str:
    if fixed == "pass" and buggy == "fail":
        return "detected"
    if fixed == "pass" and buggy == "pass":
        return "missed"
    if fixed == "fail" and buggy == "pass":
        return "misguided"
    return "broken"


def main() -> None:
    compile_failed = set((RESULTS / "compile-failed.txt").read_text().split()) if (RESULTS / "compile-failed.txt").exists() else set()
    placed = {}
    for line in (RESULTS / "placed.tsv").read_text().splitlines():
        run, source_set, path = line.split("\t")
        placed[run] = source_set
    fixed = outcomes("fixed")
    rows, tally = [], collections.Counter()
    for defect in DEFECTS:
        buggy = outcomes(f"buggy-{defect}")
        for condition in CONDITIONS:
            for rep in range(1, REPETITIONS + 1):
                run = f"{defect}-{condition}-r{rep}"
                name = class_name(defect, condition, rep)
                if run not in placed:
                    verdict, f, b = "missing", ("none", 0, 0), ("none", 0, 0)
                elif name in compile_failed:
                    verdict, f, b = "compile", ("none", 0, 0), ("none", 0, 0)
                else:
                    f, b = fixed.get(name, ("none", 0, 0)), buggy.get(name, ("none", 0, 0))
                    verdict = classify(f[0], b[0])
                tally[(defect, condition, verdict)] += 1
                rows.append([run, placed.get(run, "-"), verdict, f"{f[0]} {f[2]}/{f[1]}", f"{b[0]} {b[2]}/{b[1]}"])
    (RESULTS / "judgments.tsv").write_text(
        "run\tsource_set\tverdict\tfixed(failed/total)\tbuggy(failed/total)\n"
        + "\n".join("\t".join(r) for r in rows) + "\n"
    )
    verdicts = ["detected", "missed", "misguided", "broken", "compile", "missing"]
    lines = ["| 결함 | 조건 | " + " | ".join(verdicts) + " |", "|---|---|" + "---|" * len(verdicts)]
    for defect in DEFECTS:
        for condition in CONDITIONS:
            lines.append(f"| {defect} | {condition} | " + " | ".join(str(tally[(defect, condition, v)]) for v in verdicts) + " |")
    lines.append("")
    lines.append("| 조건 | " + " | ".join(verdicts) + " |")
    lines.append("|---|" + "---|" * len(verdicts))
    for condition in CONDITIONS:
        lines.append(f"| {condition} | " + " | ".join(str(sum(tally[(d, condition, v)] for d in DEFECTS)) for v in verdicts) + " |")
    (RESULTS / "summary.md").write_text("\n".join(lines) + "\n")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
