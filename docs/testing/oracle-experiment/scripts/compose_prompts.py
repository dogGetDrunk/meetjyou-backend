"""Compose one test-writer prompt per (defect, condition, repetition).

Run from the repository root after the specs exist:
  python3 -I docs/testing/oracle-experiment/scripts/compose_prompts.py <prompt-dir>

Conditions:
  code  - the unit's (buggy) source, no specification
  spec  - the specification and public signatures, no source
  both  - the specification and the (buggy) source
Everything else (usage context, rules, examples) is identical across conditions.

Neutral control (pass --neutral): the unit's (buggy) source under scripts/neutral_header.md, which drops
the three parts of the common header that may have primed boundary testing: the "senior QA engineer ...
JSON serialization, the database and the framework" sentence, the usage context, and the contrast of
where each source set's schema comes from (entity annotations vs Flyway migrations).
"""
import pathlib
import sys

ROOT = pathlib.Path(".").resolve()
EXP = ROOT / "docs/testing/oracle-experiment"
DEFECTS = ["a1", "a2", "b"]
CONDITIONS = ["code", "spec", "both"]
REPETITIONS = 3


def condition_section(defect: str, condition: str) -> str:
    inputs = EXP / "inputs" / defect
    spec = (EXP / "specs" / f"{defect}.md").read_text()
    code = (inputs / "code.md").read_text()
    signatures = (inputs / "signatures.md").read_text()
    if condition == "code":
        return f"## Source of the unit\n\n{code}"
    if condition == "spec":
        return (
            "## Specification of the unit (you do not get its source)\n\n"
            f"{spec}\n\n## Public signatures\n\n{signatures}"
        )
    return f"## Specification of the unit\n\n{spec}\n\n## Source of the unit\n\n{code}"


def type_facts(defect: str) -> str:
    """Neutral control keeps only the type definitions a test needs to compile (B's IdempotencyScope enum),
    not the usage paragraph or the migration DDL around it in context.md."""
    context = (EXP / "inputs" / defect / "context.md").read_text()
    marker = "### common/idempotency/IdempotencyScope.kt"
    if marker not in context:
        return ""
    block = context.split(marker, 1)[1].split("\n### ", 1)[0]
    return f"## Types the unit uses\n\n{marker}{block.rstrip()}\n"


def class_name(defect: str, condition: str, rep: int) -> str:
    return f"OracleExp{defect.upper()}{condition.capitalize()}R{rep}Test"


def main(prompt_dir: pathlib.Path, neutral: bool) -> None:
    header = (EXP / "scripts" / ("neutral_header.md" if neutral else "common_header.md")).read_text()
    conditions = ["neutral"] if neutral else CONDITIONS
    prompt_dir.mkdir(parents=True, exist_ok=True)
    for defect in DEFECTS:
        unit, package = (EXP / "inputs" / defect / "unit.txt").read_text().splitlines()[:2]
        context = type_facts(defect) if neutral else (EXP / "inputs" / defect / "context.md").read_text()
        for condition in conditions:
            for rep in range(1, REPETITIONS + 1):
                run_id = f"{defect}-{condition}-r{rep}"
                prompt = (
                    header.replace("{CLASS}", class_name(defect, condition, rep))
                    .replace("{PACKAGE}", package)
                    .replace("{OUT}", str(EXP / "generated" / run_id))
                    .replace("{UNIT}", unit)
                    .replace("{CONTEXT}", context)
                    .replace("{CONDITION}", condition_section(defect, "code" if neutral else condition))
                )
                (prompt_dir / f"{run_id}.md").write_text(prompt)
    print(f"wrote {len(DEFECTS) * len(conditions) * REPETITIONS} prompts to {prompt_dir}")


if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]), "--neutral" in sys.argv[2:])
