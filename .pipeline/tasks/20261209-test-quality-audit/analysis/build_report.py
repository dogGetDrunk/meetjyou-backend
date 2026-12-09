"""Builds docs/testing/test-quality-audit.md and .html from report_template.md and data/*.json.

Run (from this folder): python3 build_report.py <repo root>
Every number in both files comes from the data files through this script (spec REQ-007, critique
C-r1-09): `{{path.to.value}}` and `{{pct:path}}` placeholders, and `{{table:name}}` blocks.
"""
import html
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data")
OUT_DIR = os.path.join("docs", "testing")
OUT_NAME = "test-quality-audit"

CATEGORY_LABELS = {
    "unique": "고유 검출 있음",
    "equal_group_representative": "동일 집합 그룹 대표",
    "spread": "고유 0, 여러 테스트에 나뉘어 겹침",
    "redundant_subset": "중복(진부분집합)",
    "redundant_equal": "중복(동일 집합, 대표 아님)",
    "no_kill": "무검출(커버만 함)",
    "no_coverage": "커버 0",
    "out_of_scope": "측정 범위 밖",
}
LAYER_LABELS = {
    "unit": "단위(Spring 없음)", "spring_h2": "Spring 통합(H2)", "docker_mysql": "dockerTest(실제 MySQL)",
    "convention": "컨벤션(Konsist, 파일 검사)", "gatling_unit": "부하 도구 단위(gatlingTest)",
}
SURVIVOR_LABELS = {"edge": "경계와 분기 누락", "assert": "결과 검증 누락", "arith": "계산 결과 검증 누락",
                   "other": "기타", "no_coverage": "미실행"}
SMELL_LABELS = {
    "assertion_free": "검증문 없음", "empty_test": "빈 테스트", "sleepy_test": "잠자는 테스트",
    "conditional_logic": "조건문과 반복문", "exception_handling": "예외를 직접 잡아 판정",
    "redundant_print": "출력문", "duplicate_assert": "같은 검증 반복", "sensitive_equality": "toString 비교",
    "string_absence_check": "문자열 부분 일치로 부재 검사", "real_clock": "실제 시계 사용",
    "mystery_guest(files)": "외부 파일과 환경 읽기(파일 단위)",
}


def load(name):
    with open(os.path.join(DATA, name), encoding="utf-8") as f:
        return json.load(f)


def lookup(ctx, path):
    cur = ctx
    for part in path.split("."):
        cur = cur[int(part)] if isinstance(cur, list) else cur[part]
    return cur


def pct(value):
    return "-" if value is None else f"{value * 100:.1f}%"


def md_table(header, rows):
    lines = ["| " + " | ".join(header) + " |", "|" + "---|" * len(header)]
    lines += ["| " + " | ".join(str(c).replace("|", "\\|") for c in row) + " |" for row in rows]
    return "\n".join(lines)


def table_layers(ctx):
    layers = ctx["layers"]["layers"]
    total = ctx["layers"]["total"]
    rows = [[LAYER_LABELS.get(k, k), v["classes"], v["leaves"], pct(v["leaves"] / total)] for k, v in
            sorted(layers.items(), key=lambda kv: -kv[1]["leaves"])]
    rows.append(["합계", sum(v["classes"] for v in layers.values()), total, "100.0%"])
    return md_table(["계층", "클래스", "테스트", "비율"], rows)


def table_packages(ctx):
    rows = []
    for pkg, s in ctx["pit"]["merged"]["packages"].items():
        cov = ctx.get("kover", {}).get("packages", {}).get(pkg, {})
        rows.append([pkg, s.get("total", 0), s.get("noise", 0), s.get("KILLED", 0), s.get("SURVIVED", 0),
                     s.get("NO_COVERAGE", 0), s.get("TIMED_OUT", 0) + s.get("MEMORY_ERROR", 0) + s.get("RUN_ERROR", 0),
                     pct(s.get("strict")), pct(s.get("detected_rate")), pct(s.get("strict_with_noise")),
                     pct(cov.get("line")), pct(cov.get("branch"))])
    return md_table(["패키지", "변이", "잡음(제외)", "검출", "생존", "미실행", "시간 초과 등", "엄격 검출률",
                     "검출률(시간 초과 등 포함)", "엄격 검출률(잡음 포함)", "줄 커버리지", "분기 커버리지"], rows)


def table_categories(ctx):
    cat = ctx["pit"]["merged"]["categories"]
    rows = [[CATEGORY_LABELS[k], cat["counts"].get(k, 0), pct(cat["counts"].get(k, 0) / cat["total"])]
            for k in CATEGORY_LABELS]
    rows.append(["합계", cat["total"], "100.0%"])
    return md_table(["분류", "테스트", "전체 대비"], rows)


def table_categories_per_set(ctx):
    rows = []
    for name, s in ctx["pit"]["perSourceSet"].items():
        c = s["categories"]
        rows.append([name, c["total"], c["meaningless"], pct(c["meaninglessRatioOfAll"]),
                     pct(c["meaninglessRatioOfMeasurable"])])
    return md_table(["소스셋(단독 계산)", "테스트", "무의미", "전체 대비", "측정 가능 대비"], rows)


def table_survivors(ctx):
    counts = {}
    for r in ctx["pit"]["merged"]["survivors"]:
        counts.setdefault(r["package"], {}).setdefault(r["kind"], 0)
        counts[r["package"]][r["kind"]] += 1
    kinds = list(SURVIVOR_LABELS)
    rows = [[pkg] + [c.get(k, 0) for k in kinds] for pkg, c in sorted(counts.items())]
    rows.append(["합계"] + [sum(c.get(k, 0) for c in counts.values()) for k in kinds])
    return md_table(["패키지"] + [SURVIVOR_LABELS[k] for k in kinds], rows)


def table_smells(ctx):
    counts = ctx["smells"]["counts"]
    rows = [[SMELL_LABELS.get(k, k), counts.get(k, 0)] for k in SMELL_LABELS]
    return md_table(["냄새", "검출"], rows)


def table_identity(ctx):
    rows = []
    for name, s in ctx["pit"]["perSourceSet"].items():
        i = s["identity"]
        rows.append([name, i["gradleLeaves"], i["matrixLeafTests"], i["containersDropped"], i["gradleSpecs"],
                     i["matrixSpecs"], len(i["specsUnderTwoEngines"])])
    return md_table(["소스셋", "Gradle leaf", "행렬의 leaf", "뺀 상위 묶음", "Gradle 스펙", "행렬의 스펙",
                     "두 엔진에 나온 스펙"], rows)


def list_tests(ctx, category, limit=None):
    tests = [t for t, v in ctx["pit"]["merged"]["categories"]["tests"].items() if v["category"] == category]
    shown = tests if limit is None else tests[:limit]
    lines = [f"- `{t.split('::')[0].rsplit('.', 1)[-1]}` {t.split('::', 1)[1]}" for t in shown]
    if limit is not None and len(tests) > limit:
        lines.append(f"- 외 {len(tests) - limit}개(전체 목록: 태스크 폴더 `analysis/data/pit-summary.json`)")
    return "\n".join(lines)


TABLES = {
    "layers": table_layers, "packages": table_packages, "categories": table_categories,
    "categories_per_set": table_categories_per_set, "survivors": table_survivors, "smells": table_smells,
    "identity": table_identity,
}


def render_md(template, ctx):
    def repl(m):
        expr = m.group(1).strip()
        if expr.startswith("table:"):
            return TABLES[expr[6:]](ctx)
        if expr.startswith("list:"):
            category, _, limit = expr[5:].partition(":")
            return list_tests(ctx, category, int(limit) if limit else None)
        if expr.startswith("pct:"):
            return pct(lookup(ctx, expr[4:]))
        return str(lookup(ctx, expr))
    return re.sub(r"\{\{(.+?)\}\}", repl, template)


def _inline(text):
    text = html.escape(text, quote=False)
    text = re.sub(r"`([^`]+)`", r"<code>\1</code>", text)
    text = re.sub(r"\*\*([^*]+)\*\*", r"<strong>\1</strong>", text)
    return re.sub(r"\[([^\]]+)\]\((https?://[^)]+)\)", r'<a href="\2">\1</a>', text)


def _table_html(lines):
    cells = [[c.strip().replace("\\|", "|") for c in re.split(r"(?<!\\)\|", ln.strip().strip("|"))] for ln in lines]
    head, body = cells[0], cells[2:]
    out = ["<div class=\"table-wrap\"><table><thead><tr>"]
    out += [f"<th>{_inline(c)}</th>" for c in head]
    out.append("</tr></thead><tbody>")
    for row in body:
        out.append("<tr>" + "".join(f"<td>{_inline(c)}</td>" for c in row) + "</tr>")
    out.append("</tbody></table></div>")
    return "".join(out)


def md_to_html(md):
    out, lines, i = [], md.splitlines(), 0
    while i < len(lines):
        ln = lines[i]
        if ln.startswith("|"):
            block = []
            while i < len(lines) and lines[i].startswith("|"):
                block.append(lines[i])
                i += 1
            out.append(_table_html(block))
            continue
        if ln.startswith("- "):
            out.append("<ul>")
            while i < len(lines) and lines[i].startswith(("- ", "  ")):
                if lines[i].startswith("- "):
                    out.append(f"<li>{_inline(lines[i][2:])}</li>")
                i += 1
            out.append("</ul>")
            continue
        heading = re.match(r"^(#{1,4}) (.*)", ln)
        if heading:
            level = len(heading.group(1))
            out.append(f"<h{level}>{_inline(heading.group(2))}</h{level}>")
        elif ln.startswith("> "):
            out.append(f"<p class=\"note\">{_inline(ln[2:])}</p>")
        elif ln.strip():
            out.append(f"<p>{_inline(ln)}</p>")
        i += 1
    return "\n".join(out)


def derived(ctx):
    """Values the template needs that are computed from more than one field."""
    merged = ctx["pit"]["merged"]
    killed = sum(p.get("KILLED", 0) for p in merged["packages"].values())
    total = sum(p.get("total", 0) for p in merged["packages"].values())
    kinds = {}
    for r in merged["survivors"]:
        kinds[r["kind"]] = kinds.get(r["kind"], 0) + 1
    layers = ctx["layers"]
    flaky = ", ".join(f"`{t}` {n}회" for t, n in ctx["ci"]["flakyByTest"].items())
    return {
        "summary": {"strict": round(killed / total, 4) if total else None, "edge": kinds.get("edge", 0),
                    "assert": kinds.get("assert", 0), "killed": killed, "total": total},
        "layer_ratio": {k: v["leaves"] / layers["total"] for k, v in layers["layers"].items()},
        "ci_flaky_list": flaky,
        "tools": dict(load("tools.json"), mutators=", ".join(
            f"{name.replace('Mutator', '')} {count}" for name, count in merged["mutators"].items())),
        "pit_commit": load("tools.json")["commit"],
    }


def main(root):
    ctx = {"pit": load("pit-summary.json"), "smells": load("smells.json"), "layers": load("layers.json"),
           "ci": load("ci.json")}
    ctx.update(derived(ctx))
    kover_path = os.path.join(DATA, "kover-summary.json")
    if os.path.exists(kover_path):
        ctx["kover"] = load("kover-summary.json")
    with open(os.path.join(HERE, "report_template.md"), encoding="utf-8") as f:
        md = render_md(f.read(), ctx)
    with open(os.path.join(HERE, "page_template.html"), encoding="utf-8") as f:
        page = f.read().replace("<!--CONTENT-->", md_to_html(md))
    os.makedirs(os.path.join(root, OUT_DIR), exist_ok=True)
    with open(os.path.join(root, OUT_DIR, f"{OUT_NAME}.md"), "w", encoding="utf-8") as f:
        f.write(md)
    with open(os.path.join(root, OUT_DIR, f"{OUT_NAME}.html"), "w", encoding="utf-8") as f:
        f.write(page)


if __name__ == "__main__":
    main(sys.argv[1])
