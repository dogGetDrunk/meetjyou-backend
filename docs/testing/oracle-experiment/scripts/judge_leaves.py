"""Leaf-level judgment (one row per test case), the unit the ISSTA 2026 study counts.

Run from the repository root: python3 -I docs/testing/oracle-experiment/scripts/judge_leaves.py
A leaf is judged by its result on the fixed code and on the code with its defect brought back:
  detecting : passes on fixed, fails on buggy
  misguided : fails on fixed, passes on buggy (asserts the buggy behavior)
  wrong     : fails on both (an expectation that is wrong either way)
  neutral   : passes on both
  absent    : ran on one side only (the spec could not start there)
A file counts as "catches the defect" when it has at least one detecting leaf.
Writes results/leaves.tsv and results/leaf-summary.md.
"""
import collections
import os
import pathlib
import re
import xml.etree.ElementTree as ET

RESULTS = pathlib.Path(os.environ.get("ORACLE_RESULTS", "docs/testing/oracle-experiment/results"))
DEFECTS = ["a1", "a2", "b"]
CONDITIONS = ["code", "spec", "both", "neutral"]


MESSAGES = {}
# Stack-trace locations (source file plus line) would trip LineReferenceConventionTest and carry no meaning here.
LOCATION = re.compile(r"\.(kt|java):\d+(:\d+)?")


def message_of(problem) -> str:
    if problem is None:
        return ""
    text = (problem.get("message") or "").splitlines()[0] if problem.get("message") else ""
    return LOCATION.sub(".\\1", text)[:200].replace("\t", " ")


def leaves(phase: str) -> dict:
    out = {}
    for xml in (RESULTS / "junit" / phase).glob("TEST-*.xml"):
        for case in ET.parse(xml).getroot().iter("testcase"):
            cls = case.get("classname", "").rsplit(".", 1)[-1]
            problem = case.find("failure") if case.find("failure") is not None else case.find("error")
            out[(cls, case.get("name"))] = "fail" if problem is not None else "pass"
            MESSAGES[(phase, cls, case.get("name"))] = message_of(problem)
    return out


def verdict(fixed, buggy):
    if fixed is None or buggy is None:
        return "absent"
    return {("pass", "fail"): "detecting", ("fail", "pass"): "misguided",
            ("fail", "fail"): "wrong", ("pass", "pass"): "neutral"}[(fixed, buggy)]


fixed = leaves("fixed")
rows, per_cond, files = [], collections.defaultdict(collections.Counter), collections.defaultdict(dict)
for defect in DEFECTS:
    buggy = leaves(f"buggy-{defect}")
    prefix = f"OracleExp{defect.upper()}"
    keys = {k for k in fixed if k[0].startswith(prefix)} | {k for k in buggy if k[0].startswith(prefix)}
    for cls, name in sorted(keys):
        v = verdict(fixed.get((cls, name)), buggy.get((cls, name)))
        condition = next(c for c in CONDITIONS if cls.startswith(f"{prefix}{c.capitalize()}"))
        per_cond[(defect, condition)][v] += 1
        files[(defect, condition)].setdefault(cls, set()).add(v)
        rows.append([defect, condition, cls, name, fixed.get((cls, name), "-"), buggy.get((cls, name), "-"), v,
                     MESSAGES.get(("fixed", cls, name), ""), MESSAGES.get((f"buggy-{defect}", cls, name), "")])

(RESULTS / "leaves.tsv").write_text("defect\tcondition\tclass\ttest\tfixed\tbuggy\tverdict\tfixed_message\tbuggy_message\n" + "\n".join("\t".join(r) for r in rows) + "\n")
kinds = ["detecting", "misguided", "wrong", "neutral", "absent"]
out = ["| 결함 | 조건 | 결함을 잡은 파일 | " + " | ".join(kinds) + " | 전체 leaf |", "|---|---|---|" + "---|" * (len(kinds) + 1)]
totals = collections.defaultdict(collections.Counter)
for defect in DEFECTS:
    for condition in CONDITIONS:
        if not files[(defect, condition)]:
            continue
        c = per_cond[(defect, condition)]
        caught = sum(1 for v in files[(defect, condition)].values() if "detecting" in v)
        ran = len(files[(defect, condition)])
        totals[condition].update(c)
        totals[condition]["caught"] += caught
        totals[condition]["files"] += ran
        out.append(f"| {defect} | {condition} | {caught}/{ran} | " + " | ".join(str(c[k]) for k in kinds) + f" | {sum(c.values())} |")
out += ["", "| 조건 | 결함을 잡은 파일 | " + " | ".join(kinds) + " | 전체 leaf |", "|---|---|" + "---|" * (len(kinds) + 1)]
for condition in [c for c in CONDITIONS if totals[c]["files"]]:
    t = totals[condition]
    out.append(f"| {condition} | {t['caught']}/{t['files']} | " + " | ".join(str(t[k]) for k in kinds) + f" | {sum(t[k] for k in kinds)} |")
(RESULTS / "leaf-summary.md").write_text("\n".join(out) + "\n")
print("\n".join(out))
