"""Finds test smells in Kotlin/Java test sources with fixed text rules.

Run (from this folder): python3 smells.py <repo root> <out.json>
The rules are regular expressions, not a parser, so every smell's precision is measured by reading
samples (spec REQ-005); a rule under 50% precision is reported as unreliable, not counted.
"""
import json
import os
import re
import sys
from collections import defaultdict

SOURCE_ROOTS = ["src/test", "src/dockerTest", "src/gatlingTest"]
TEST_FILE_PATTERN = re.compile(r"(Test|Tests|Spec)\.(kt|java)$")

# Kotest test and container calls. A leaf is a call whose body holds no other such call.
KOTEST_CALL = re.compile(
    r"(?<![\w.])(Given|given|When|`when`|Then|then|And|and|context|describe|test|it|should|expect|feature|scenario)"
    r"\s*\(\s*\"")
STRING_SPEC_CALL = re.compile(r"^\s*\"([^\"\n]+)\"\s*\{", re.M)
JUNIT_TEST = re.compile(r"@Test(?!\w)[\s\S]{0,200}?\b(?:fun|void)\s+(`[^`]+`|\w+)\s*\([^)]*\)[^{]*\{")

ASSERTION = re.compile(
    r"\bshould\w*|\bassert\w*|\bverify\w*|\bcoVerify\w*|\bconfirmVerified|\bexpect\w*\(|\bfail\(|\.andExpect|"
    r"\binspecting|\bforAll\w*|\bforOne|\bforNone|\bforExactly")

SMELL_RULES = {
    "assertion_free": None,  # derived: no ASSERTION match in the leaf body
    "empty_test": None,      # derived: body has no code
    "sleepy_test": re.compile(r"\bThread\.sleep\(|\bdelay\(|TimeUnit\.\w+\.sleep\("),
    "conditional_logic": re.compile(r"(?<![\w`])if\s*\(|(?<![\w`])for\s*\(|(?<![\w`])while\s*\(|(?<![\w`])when\s*(\([^\"]|\{)"),
    "exception_handling": re.compile(r"\bcatch\s*\("),
    "redundant_print": re.compile(r"(?<![\w.])print(ln)?\(|System\.(out|err)\."),
    "duplicate_assert": None,  # derived: the same assertion line twice in one leaf
    "sensitive_equality": re.compile(r"toString\(\)\s*(shouldBe|shouldContain|==)|assertEquals\([^)]*toString\(\)"),
    "string_absence_check": re.compile(r"contains\([^)]*\)\s*shouldBe\s*false|shouldNotContain\s*\(?\s*\"|assertFalse\([^)]*contains\("),
    "real_clock": re.compile(r"\b(LocalDateTime|LocalDate|Instant|ZonedDateTime|OffsetDateTime)\.now\(|System\.currentTimeMillis\("),
}
# File-level smell: the test reads files or the environment that the test itself does not set up.
MYSTERY_GUEST = re.compile(r"\bFile\(|\bFiles\.(read|lines|newBufferedReader)|Path\.of\(|Paths\.get\(|System\.getenv\(|getResource")


def strip_strings_and_comments(code):
    """Blanks string and comment contents (keeps length and newlines) so brace matching is safe."""
    out, i, n = [], 0, len(code)
    while i < n:
        two = code[i:i + 2]
        if two == "//":
            j = code.find("\n", i)
            j = n if j < 0 else j
            out.append(" " * (j - i))
            i = j
        elif two == "/*":
            j = code.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out.append(re.sub(r"[^\n]", " ", code[i:j]))
            i = j
        elif code.startswith('"""', i):
            j = code.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out.append('"' + re.sub(r"[^\n]", " ", code[i + 1:j - 1]) + '"')
            i = j
        elif code[i] == '"':
            j = _end_of_string(code, i)
            out.append('"' + " " * (j - i - 2) + '"')
            i = j
        else:
            out.append(code[i])
            i += 1
    return "".join(out)


def _end_of_string(code, start):
    i, depth = start + 1, 0
    while i < len(code):
        c = code[i]
        if c == "\\":
            i += 2
            continue
        if code.startswith("${", i):
            depth += 1
            i += 2
            continue
        if c == "}" and depth:
            depth -= 1
        elif c == '"' and not depth:
            return i + 1
        elif c == "\n" and not depth:
            return i
        i += 1
    return len(code)


def matching_brace(masked, open_index):
    depth = 0
    for i in range(open_index, len(masked)):
        if masked[i] == "{":
            depth += 1
        elif masked[i] == "}":
            depth -= 1
            if depth == 0:
                return i
    return len(masked) - 1


def _call_bodies(code, masked):
    """Yields (name, start, body_start, body_end) for every Kotest call with a trailing block."""
    for m in KOTEST_CALL.finditer(code):
        name_start = m.end() - 1
        name_end = _end_of_string(code, name_start)
        brace = masked.find("{", name_end)
        between = masked[name_end:brace] if brace >= 0 else ""
        if brace < 0 or not re.fullmatch(r"[\s)]*(?:\)\s*)?", between.replace(",", " ")):
            continue
        yield code[name_start + 1:name_end - 1], m.start(), brace, matching_brace(masked, brace)


def extract_leaves(code):
    masked = strip_strings_and_comments(code)
    calls = list(_call_bodies(code, masked))
    leaves = []
    for name, start, b0, b1 in calls:
        if not any(b0 < s < b1 for _, s, _, _ in calls):
            leaves.append((name, code[b0 + 1:b1], masked[b0 + 1:b1], start))
    for m in JUNIT_TEST.finditer(code):
        b0 = m.end() - 1
        b1 = matching_brace(masked, b0)
        leaves.append((m.group(1).strip("`"), code[b0 + 1:b1], masked[b0 + 1:b1], m.start()))
    if not calls:
        for m in STRING_SPEC_CALL.finditer(code):
            b0 = m.end() - 1
            b1 = matching_brace(masked, b0)
            leaves.append((m.group(1), code[b0 + 1:b1], masked[b0 + 1:b1], m.start()))
    return leaves


FUNCTION_DEF = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(`[^`]+`|\w+)\s*\([^{=]*?[{=]")


def asserting_helpers(code, masked):
    """Names of functions in the file whose bodies assert; a leaf that calls one delegates its check."""
    names = set()
    for m in FUNCTION_DEF.finditer(masked):
        if masked[m.end() - 1] == "{":
            body = masked[m.end():matching_brace(masked, m.end() - 1)]
        else:
            body = masked[m.end():masked.find("\n\n", m.end())]
        if ASSERTION.search(body):
            names.add(m.group(1).strip("`"))
    return names


def _asserts(masked_body, helpers):
    if ASSERTION.search(masked_body):
        return True
    return any(re.search(rf"(?<![\w.]){re.escape(h)}\s*\(", masked_body) for h in helpers)


def leaf_smells(body, masked_body, helpers=frozenset()):
    found = []
    code_only = masked_body.strip()
    if not code_only:
        return ["empty_test", "assertion_free"]
    if not _asserts(masked_body, helpers):
        found.append("assertion_free")
    for smell, rule in SMELL_RULES.items():
        if rule is None:
            continue
        target = body if smell == "string_absence_check" else masked_body
        if rule.search(target):
            found.append(smell)
    # A line that only opens a block (verify { ... }, shouldThrow<X> { ... }) differs by its contents.
    assertion_lines = [ln.strip() for ln in body.splitlines()
                       if ASSERTION.search(ln) and len(ln.strip()) > 10 and not ln.rstrip().endswith("{")]
    if len(assertion_lines) != len(set(assertion_lines)):
        found.append("duplicate_assert")
    return found


def scan_file(path, rel):
    with open(path, encoding="utf-8") as f:
        code = f.read()
    leaves = extract_leaves(code)
    helpers = asserting_helpers(code, strip_strings_and_comments(code))
    rows = []
    for name, body, masked, start in leaves:
        line = code.count("\n", 0, start) + 1
        rows.append({"file": rel, "line": line, "leaf": name, "smells": leaf_smells(body, masked, helpers)})
    file_smells = ["mystery_guest"] if MYSTERY_GUEST.search(strip_strings_and_comments(code)) else []
    return rows, file_smells


def scan_repo(root):
    leaves, files = [], {}
    for src in SOURCE_ROOTS:
        for dirpath, _, names in os.walk(os.path.join(root, src)):
            for n in sorted(names):
                if not TEST_FILE_PATTERN.search(n):
                    continue
                path = os.path.join(dirpath, n)
                rel = os.path.relpath(path, root)
                rows, file_smells = scan_file(path, rel)
                leaves.extend(rows)
                files[rel] = {"leaves": len(rows), "smells": file_smells}
    return leaves, files


def summarize(leaves, files):
    counts = defaultdict(int)
    for row in leaves:
        for s in row["smells"]:
            counts[s] += 1
    counts["mystery_guest(files)"] = sum(1 for f in files.values() if f["smells"])
    return dict(sorted(counts.items()))


def main(argv):
    root, out = argv[1], argv[2]
    leaves, files = scan_repo(root)
    data = {"leafCount": len(leaves), "fileCount": len(files), "counts": summarize(leaves, files),
            "leaves": leaves, "files": files}
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
    print(json.dumps({"leafCount": data["leafCount"], "fileCount": data["fileCount"], "counts": data["counts"]}, ensure_ascii=False))


if __name__ == "__main__":
    main(sys.argv)
