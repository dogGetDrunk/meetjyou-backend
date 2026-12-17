"""Draws the fixed-seed samples whose hand judgments give the precision of each tool rule (spec REQ-010).

Run (from this folder): python3 -I samples.py <out.json>
Reads data/pit-summary.json and data/smells.json. The judgments live in data/sample-judgments.json, keyed by
group and sample id; build_report.py computes each group's precision from them, so a judgment is never
copied into the report by hand.
"""
import json
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data")

# One seed for every group, printed in the report, so anyone can draw the same samples again.
SEED = 20261217
TEST_SAMPLE_SIZE = 20
EDGE_SAMPLE_SIZE = 20
SMELL_SAMPLE_SIZE = 10
TEST_GROUPS = {"no_kill": ("no_kill",), "redundant": ("redundant_subset", "redundant_equal")}


def draw(population, size, rng):
    """A sorted population keeps the draw independent of dict order in the input files."""
    population = sorted(population, key=lambda item: item["id"])
    return population if len(population) <= size else rng.sample(population, size)


def test_population(pit, categories):
    tests = pit["merged"]["categories"]["tests"]
    context = pit["merged"].get("subsetContext", {})
    out = []
    for key, value in tests.items():
        if value["category"] in categories:
            item = {"id": key, "category": value["category"], "covered": value.get("covered"),
                    "killed": value.get("killed")}
            if key in context:
                item["subsumedBy"] = context[key]["example"]
                item["subsumers"] = context[key]["subsumers"]
            out.append(item)
    return out


def edge_population(pit):
    return [dict(r, id=f"{r['cls']}#{r['method']}:{r['line']}:{r['mutator']}")
            for r in pit["merged"]["survivors"] if r["kind"] == "edge"]


def smell_population(smells, kind):
    if kind.endswith("(files)"):
        # File-level rules (mystery guest) mark a file, not a leaf.
        return [{"id": path, "file": path} for path, v in smells["files"].items() if kind.split("(")[0] in v["smells"]]
    return [{"id": f"{leaf['file']}:{leaf['line']}", "file": leaf["file"], "line": leaf["line"], "leaf": leaf["leaf"]}
            for leaf in smells["leaves"] if kind in leaf["smells"]]


def build(pit, smells):
    groups = {}
    for name, categories in TEST_GROUPS.items():
        groups[name] = draw(test_population(pit, categories), TEST_SAMPLE_SIZE, random.Random(f"{SEED}-{name}"))
    groups["edge"] = draw(edge_population(pit), EDGE_SAMPLE_SIZE, random.Random(f"{SEED}-edge"))
    for kind in sorted(smells["counts"]):
        groups[f"smell:{kind}"] = draw(smell_population(smells, kind), SMELL_SAMPLE_SIZE,
                                       random.Random(f"{SEED}-smell:{kind}"))
    return {"seed": SEED, "groups": groups}


def main(argv):
    with open(os.path.join(DATA, "pit-summary.json"), encoding="utf-8") as f:
        pit = json.load(f)
    with open(os.path.join(DATA, "smells.json"), encoding="utf-8") as f:
        smells = json.load(f)
    with open(argv[1], "w", encoding="utf-8") as f:
        json.dump(build(pit, smells), f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(sys.argv)
