"""Turns one finished PIT package report into the small files the audit keeps, and judges it against the gate.

The report folder (HTML, mutations.xml, linecoverage.xml) is deleted by the run script afterwards, so this
writes everything later analysis reads: the kill matrix (pit_matrix.parse_mutations fields) as .json.gz, and
the exact counts with the gate verdict (gate_rules.verdict) as JSON for the package's .done file.

Run: python3 -I pit_summary.py <report dir> <matrix .json.gz> <summary .json> <timeout pct> [--diagnostic]
Exit 0 when the package is within every limit (always for a diagnostic run), EXIT_BREACH otherwise,
EXIT_UNFINISHED when the report is missing or not closed.
"""
import gzip
import json
import os
import sys
import xml.etree.ElementTree as ET

# -I leaves the script's own folder off sys.path; the sibling modules live there.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gate_rules  # noqa: E402
from pit_matrix import parse_mutations  # noqa: E402

EXIT_BREACH = 5
EXIT_UNFINISHED = 6
CONTROL_DESCRIPTION = "kotlin/jvm/internal/Intrinsics::checkNotNull"


def counts_of(mutants):
    by_status = {}
    for m in mutants:
        by_status[m["status"]] = by_status.get(m["status"], 0) + 1
    control = [m for m in mutants if CONTROL_DESCRIPTION in m["description"]]
    return {
        "total": len(mutants),
        "status": by_status,
        "control": len(control),
        "control_killed": sum(1 for m in control if m["status"] == "KILLED"),
        "timed_out": by_status.get("TIMED_OUT", 0),
        "memory_error": by_status.get("MEMORY_ERROR", 0),
    }


def line_coverage(path):
    """Covered blocks and the tests that cover at least one block, from PIT's linecoverage.xml."""
    if not os.path.exists(path):
        return None
    root = ET.parse(path).getroot()
    blocks = root.findall("block")
    tests = {t.get("name") for block in blocks for t in block.iter("test")}
    return {"blocks": len(blocks), "tests": len(tests)}


def summarize(report_dir, timeout_pct, diagnostic):
    xml_path = os.path.join(report_dir, "mutations.xml")
    if not os.path.exists(xml_path):
        return None, None
    with open(xml_path, encoding="utf-8") as handle:
        text = handle.read()
    if "</mutations>" not in text:
        return None, None
    mutants = parse_mutations(text, "")
    for m in mutants:
        del m["sourceSet"]
    counts = counts_of(mutants)
    breaches = gate_rules.verdict(counts, timeout_pct)
    summary = {
        "counts": counts,
        "breaches": breaches,
        "diagnostic": diagnostic,
        "lineCoverage": line_coverage(os.path.join(report_dir, "linecoverage.xml")),
    }
    return mutants, summary


def main(argv):
    report_dir, matrix_path, summary_path, timeout_pct = argv[1], argv[2], argv[3], float(argv[4])
    diagnostic = "--diagnostic" in argv[5:]
    mutants, summary = summarize(report_dir, timeout_pct, diagnostic)
    if summary is None:
        print(f"unfinished report in {report_dir}", file=sys.stderr)
        return EXIT_UNFINISHED
    os.makedirs(os.path.dirname(matrix_path), exist_ok=True)
    with gzip.open(matrix_path, "wt", encoding="utf-8") as handle:
        json.dump(mutants, handle, ensure_ascii=False)
    with open(summary_path, "w", encoding="utf-8") as handle:
        json.dump(summary, handle, ensure_ascii=False, indent=1)
    print(json.dumps({"counts": summary["counts"], "breaches": summary["breaches"]}, ensure_ascii=False))
    return EXIT_BREACH if summary["breaches"] and not diagnostic else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
