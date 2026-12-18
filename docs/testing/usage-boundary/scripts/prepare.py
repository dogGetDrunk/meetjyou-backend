"""Build inputs and writer prompts for the usage-and-boundary instruction check.

Run from the repository root with a clean src tree:
  python3 -I docs/testing/usage-boundary/scripts/prepare.py

Per defect (see ../defects.md), writes under docs/testing/usage-boundary/:
  diffs/<key>.diff          the src/main part of the fix commit (applied in reverse = buggy variant)
  inputs/<key>/code.md      the unit's buggy source, comments stripped, imports left unused dropped
  inputs/<key>/consumers.md the buggy-state source of every src/main file naming the unit (max 8)
  prompts/<key>-<condition>-r<n>.md

Conditions (everything else identical):
  neutral - the earlier control's neutral header and the unit's buggy source
  slots   - the same, plus the draft's instruction body after the header's first paragraph and the
            "Consumers of the unit" section
"""
import pathlib
import re
import subprocess

ROOT = pathlib.Path(".").resolve()
EXP = ROOT / "docs/testing/usage-boundary"
HEADER = ROOT / "docs/testing/oracle-experiment/scripts/neutral_header.md"
DRAFT = EXP / "draft.md"
MAIN_PREFIX = "src/main/java/com/dogGetDrunk/meetjyou/"
REAL_DB_TEST_LOCATION = (
    "the dockerTest source set: MySQL 8.0 through Testcontainers, schema from the Flyway migrations, "
    "SharedMySql.newDatabase()"
)
MAX_CONSUMERS = 8
REPETITIONS = 3
CONDITIONS = ["neutral", "slots"]

DEFECTS = {
    "c1": {"commit": "cc5e188", "unit": "PostService", "package": "com.dogGetDrunk.meetjyou.post",
           "file": "post/PostService.kt"},
    "c2": {"commit": "346db10", "unit": "ErrorCode", "package": "com.dogGetDrunk.meetjyou.common.exception",
           "file": "common/exception/ErrorCode.kt"},
    "c3": {"commit": "34bdcba", "unit": "GoogleOidcProperties",
           "package": "com.dogGetDrunk.meetjyou.auth.social.google",
           "file": "auth/social/google/GoogleOidcProperties.kt"},
}


def git(*args: str, stdin: str | None = None) -> str:
    return subprocess.run(["git", *args], cwd=ROOT, input=stdin, capture_output=True, text=True,
                          check=True).stdout


# Same two helpers as docs/testing/oracle-experiment/scripts/build_inputs.py.
def strip_comments(source: str) -> str:
    source = re.sub(r"/\*.*?\*/\n?", "", source, flags=re.S)
    lines = [line for line in source.splitlines() if not line.strip().startswith("//")]
    lines = [re.sub(r"\s+//.*$", "", line) for line in lines]
    return re.sub(r"\n{3,}", "\n\n", "\n".join(lines)).strip() + "\n"


def drop_unused_imports(source: str) -> str:
    lines = source.splitlines()
    body = "\n".join(line for line in lines if not line.startswith("import "))
    kept = []
    for line in lines:
        if line.startswith("import "):
            simple = line.split(".")[-1].strip()
            if not re.search(rf"\b{re.escape(simple)}\b", body):
                continue
        kept.append(line)
    return "\n".join(kept) + "\n"


def fenced(title: str, body: str) -> str:
    return f"### {title}\n\n```kotlin\n{body.rstrip()}\n```\n"


def instruction_body() -> str:
    text = DRAFT.read_text()
    block = text.split("```text\n", 1)[1].split("```", 1)[0]
    return block.replace("{REAL_DB_TEST_LOCATION}", REAL_DB_TEST_LOCATION).rstrip() + "\n"


def consumer_paths(unit: str, unit_file: str) -> list[str]:
    hits = git("grep", "-l", "-F", unit, "--", "src/main").splitlines()
    others = [h for h in hits if h != f"{MAIN_PREFIX}{unit_file}"]
    if len(others) > MAX_CONSUMERS:
        print(f"{unit}: {len(others)} consumer files, keeping the first {MAX_CONSUMERS}")
    return others[:MAX_CONSUMERS]


def build_inputs(key: str, defect: dict) -> None:
    diff = git("show", "--format=", defect["commit"], "--", "src/main")
    (EXP / "diffs").mkdir(parents=True, exist_ok=True)
    (EXP / "diffs" / f"{key}.diff").write_text(diff)
    out = EXP / "inputs" / key
    out.mkdir(parents=True, exist_ok=True)
    git("apply", "-R", stdin=diff)
    try:
        unit_path = ROOT / MAIN_PREFIX / defect["file"]
        code = drop_unused_imports(strip_comments(unit_path.read_text()))
        consumers = [(p, strip_comments((ROOT / p).read_text()))
                     for p in consumer_paths(defect["unit"], defect["file"])]
    finally:
        git("apply", stdin=diff)
    (out / "code.md").write_text(fenced(defect["file"], code))
    (out / "consumers.md").write_text("".join(fenced(p.removeprefix(MAIN_PREFIX), src) for p, src in consumers))


def class_name(key: str, condition: str, rep: int) -> str:
    return f"UsageExp{key.upper()}{condition.capitalize()}R{rep}Test"


def compose(key: str, defect: dict, condition: str, rep: int, header: str) -> str:
    inputs = EXP / "inputs" / key
    run_id = f"{key}-{condition}-r{rep}"
    section = f"## Source of the unit\n\n{(inputs / 'code.md').read_text()}"
    if condition == "slots":
        first, rest = header.split("\n\n", 1)
        header = f"{first}\n\n{instruction_body()}\n{rest}"
        section += f"\n## Consumers of the unit\n\n{(inputs / 'consumers.md').read_text()}"
    return (
        header.replace("{CLASS}", class_name(key, condition, rep))
        .replace("{PACKAGE}", defect["package"])
        .replace("{OUT}", str(EXP / "generated" / run_id))
        .replace("{UNIT}", defect["unit"])
        .replace("{CONTEXT}", "")
        .replace("{CONDITION}", section)
    )


def main() -> None:
    if git("status", "--porcelain", "src"):
        raise SystemExit("src has uncommitted changes; run on a clean tree")
    header = HEADER.read_text()
    prompts = EXP / "prompts"
    prompts.mkdir(parents=True, exist_ok=True)
    for key, defect in DEFECTS.items():
        build_inputs(key, defect)
        for condition in CONDITIONS:
            for rep in range(1, REPETITIONS + 1):
                (prompts / f"{key}-{condition}-r{rep}.md").write_text(compose(key, defect, condition, rep, header))
    if git("status", "--porcelain", "src"):
        raise SystemExit("src not restored")
    print(f"wrote {len(DEFECTS) * len(CONDITIONS) * REPETITIONS} prompts")


if __name__ == "__main__":
    main()
