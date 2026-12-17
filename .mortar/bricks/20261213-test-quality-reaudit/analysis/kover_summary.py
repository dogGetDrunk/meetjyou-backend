"""Summarizes Kover XML reports (JaCoCo format) per top-level package.

Run (from this folder): python3 kover_summary.py <out.json> all=<report.xml> [test=<report.xml> ...]
`all` (every test task in one run) fills the per-package table; the others give per-source-set totals.
"""
import json
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict

PACKAGE_ROOT = "com/dogGetDrunk/meetjyou/"


def top_package(name):
    rest = name[len(PACKAGE_ROOT):] if name.startswith(PACKAGE_ROOT) else name
    return rest.split("/", 1)[0] if rest else "(root)"


def counters(element):
    out = {}
    for c in element.findall("counter"):
        out[c.get("type")] = (int(c.get("covered")), int(c.get("missed")))
    return out


def ratio(covered_missed):
    covered, missed = covered_missed
    total = covered + missed
    return round(covered / total, 4) if total else None


def summarize(path):
    root = ET.parse(path).getroot()
    per_pkg = defaultdict(lambda: defaultdict(lambda: [0, 0]))
    for pkg in root.findall("package"):
        top = top_package(pkg.get("name"))
        for kind, (cov, miss) in counters(pkg).items():
            per_pkg[top][kind][0] += cov
            per_pkg[top][kind][1] += miss
    total = counters(root)
    return {
        "total": {"line": ratio(total.get("LINE", (0, 0))), "branch": ratio(total.get("BRANCH", (0, 0)))},
        "packages": {p: {"line": ratio(v["LINE"]), "branch": ratio(v["BRANCH"])} for p, v in sorted(per_pkg.items())},
    }


def main(argv):
    out = {"perSourceSet": {}}
    for pair in argv[2:]:
        name, path = pair.split("=", 1)
        summary = summarize(path)
        if name == "all":
            out["total"] = summary["total"]
            out["packages"] = summary["packages"]
        else:
            out["perSourceSet"][name] = summary["total"]
    with open(argv[1], "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(sys.argv)
