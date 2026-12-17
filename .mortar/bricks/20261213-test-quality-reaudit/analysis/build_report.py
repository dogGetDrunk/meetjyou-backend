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
        lines.append(f"- 외 {len(tests) - limit}개(전체 목록: 브릭 폴더 `analysis/data/pit-summary.json`)")
    return "\n".join(lines)


# Sample groups (samples.py) and the verdict that confirms the tool rule; precision = confirmed / sample size.
SAMPLE_GROUPS = {
    "no_kill": ("무검출", "useless"), "redundant": ("중복(진부분집합, 동일 집합)", "redundant"),
    "edge": ("생존 변이: 경계와 분기 누락", "missing"),
}
SMELL_CONFIRMED = "smell"
LOW_PRECISION = 0.5
VERDICT_LABELS = {
    "useless": "실제로 쓸모없음", "operator_gap": "DEFAULTS 연산자로 깰 수 없는 동작을 검사",
    "outside_mutation": "변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사", "redundant": "같은 동작을 다른 테스트가 이미 검사",
    "distinct_value": "다른 동작이나 입력을 검사", "missing": "검사되지 않는 입력이 실제로 있음",
    "not_missing": "동작이 같거나 도달할 수 없는 방어 코드", "smell": "냄새 맞음", "not_smell": "냄새 아님",
}
DEFECT_LABELS = {
    "defect-a1-plan-json-key-leak": "A1 계획서 요청의 `@JsonIgnore` 제거(JSON 키 새어 나감)",
    "defect-a2-party-time-dependent-hash": "A2 파티 요청의 `@JsonIgnore` 제거(시각 의존 해시)",
    "defect-b-uuid-binary": "B 멱등 키 `resource_uuid` 의 `@JdbcTypeCode(VARCHAR)` 제거",
}


def sample_population(ctx, group):
    counts = ctx["pit"]["merged"]["categories"]["counts"]
    if group == "no_kill":
        return counts.get("no_kill", 0)
    if group == "redundant":
        return counts.get("redundant_subset", 0) + counts.get("redundant_equal", 0)
    if group == "edge":
        return ctx["summary"]["edge"]
    return ctx["smells"]["counts"].get(group.split(":", 1)[1], 0)


def precision_rows(ctx):
    """(group, label, population, sample size, confirmed, precision, verdict counts) per sample group."""
    rows = []
    for group, items in ctx["samples"]["groups"].items():
        judged = ctx["judgments"].get(group, {})
        if group.startswith("smell:"):
            label, confirm = SMELL_LABELS.get(group[6:], group[6:]), SMELL_CONFIRMED
        else:
            label, confirm = SAMPLE_GROUPS[group]
        verdicts = [judged[i["id"]]["verdict"] for i in items if i["id"] in judged]
        confirmed = sum(1 for v in verdicts if v == confirm)
        precision = confirmed / len(verdicts) if verdicts else None
        counts = {v: verdicts.count(v) for v in sorted(set(verdicts))}
        rows.append((group, label, sample_population(ctx, group), len(verdicts), confirmed, precision, counts))
    return rows


def table_precision(ctx):
    rows = []
    for _, label, population, n, confirmed, precision, counts in precision_rows(ctx):
        trust = "-" if precision is None else ("신뢰 낮음" if precision < LOW_PRECISION else "사용")
        detail = ", ".join(f"{VERDICT_LABELS.get(k, k)} {v}" for k, v in counts.items())
        rows.append([label, population, n, confirmed, pct(precision), trust, detail])
    return md_table(["규칙", "도구 검출", "표본", "규칙대로 맞음", "정밀도", "판정", "표본 판정 내역"], rows)


def judged_list(ctx, group):
    items = ctx["samples"]["groups"][group]
    judged = ctx["judgments"][group]
    lines = []
    for item in items:
        j = judged[item["id"]]
        name = item["id"].split("::")[0].rsplit(".", 1)[-1] if "::" in item["id"] else item["id"].rsplit("/", 1)[-1]
        leaf = item["id"].split("::", 1)[1].split(" › ")[-1] if "::" in item["id"] else ""
        where = f"`{name}` {leaf}".strip()
        lines.append(f"- {where}: {VERDICT_LABELS.get(j['verdict'], j['verdict'])}. {j['why']}")
    return "\n".join(lines)


def table_controls(ctx):
    rows = []
    for key, c in ctx["process"]["controls"].items():
        rows.append([key, c["runs"], c["mutants"], c["control"], c["controlKilled"], c["timedOut"],
                     pct(c["maxTimedOutRatio"]), c["memoryError"], c["reruns"]])
    return md_table(["소스셋과 엔진", "실행", "변이", "대조군", "대조군 검출(잡음)", "시간 초과", "패키지별 최대 시간 초과 비율",
                     "메모리 오류", "재실행"], rows)


def table_sets(ctx):
    rows = []
    kover = ctx.get("kover", {}).get("perSourceSet", {})
    for name, s in ctx["pit"]["perSourceSet"].items():
        st, corr = s["statuses"], s["statusesCorrected"]
        total = sum(st.values())
        rows.append([name, total, st.get("KILLED", 0), st.get("SURVIVED", 0), st.get("NO_COVERAGE", 0),
                     st.get("TIMED_OUT", 0), st.get("MEMORY_ERROR", 0), st.get("RUN_ERROR", 0),
                     pct(st.get("KILLED", 0) / total if total else None),
                     pct(corr.get("KILLED", 0) / total if total else None),
                     pct(kover.get(name, {}).get("line")), pct(kover.get(name, {}).get("branch"))])
    return md_table(["소스셋", "변이(잡음 포함)", "검출", "생존", "미실행", "시간 초과", "메모리 오류", "실행 오류",
                     "검출률", "보정 검출률", "줄 커버리지", "분기 커버리지"], rows)


def table_descartes(ctx):
    rows = []
    d = ctx["descartes"]
    for name, s in list(d["perSourceSet"].items()) + [("test+dockerTest 합침", d["merged"])]:
        st = s["statuses"]
        rows.append([name, sum(st.values()), st.get("KILLED", 0), st.get("SURVIVED", 0), st.get("NO_COVERAGE", 0),
                     st.get("TIMED_OUT", 0), len(s["pseudoTested"])])
    return md_table(["소스셋", "극단 변이", "검출", "생존", "미실행", "시간 초과", "가짜로 테스트된 메서드"], rows)


def pseudo_list(ctx, source):
    d = ctx["descartes"]
    methods = d["merged"]["pseudoTested"] if source == "merged" else d["perSourceSet"][source]["pseudoTested"]
    by_pkg = {}
    for m in methods:
        pkg = m["cls"].split(".meetjyou.", 1)[-1].split(".", 1)[0]
        by_pkg.setdefault(pkg, []).append(f"`{m['cls'].rsplit('.', 1)[-1]}.{m['method']}`")
    return "\n".join(f"- {pkg} ({len(v)}): {', '.join(v)}" for pkg, v in sorted(by_pkg.items()))


def table_equivalence(ctx):
    rows = []
    runs, main = ctx["diag"]["runs"], ctx["diag"]["mainKover"]
    for task in ("test", "dockerTest", "gatlingTest"):
        on, off = runs.get(f"measured-{task}", {}), runs.get(f"plain-{task}", {})

        def passed(run):
            t = run.get("totals", {})
            return t.get("tests", 0) - t.get("failures", 0) - t.get("errors", 0) - t.get("skipped", 0)

        def line(cov):
            return f"{cov['LINE']['covered']}/{cov['LINE']['total']}" if cov and cov.get("LINE") else "-"
        def app(cov):
            return f"{cov['APP_LINE']['covered']}/{cov['APP_LINE']['total']}" if cov and cov.get("APP_LINE") else "-"

        def differ(diff):
            if diff is None:
                return "-"
            gap = diff["onlyOn"] + diff["onlyOff"]
            files = sorted({g.rsplit("/", 1)[-1].split(":")[0] for g in gap})
            return f"{len(gap)}" + (f" ({', '.join(files)})" if files else "")
        rows.append([task, passed(on), passed(off), line(on.get("kover")), line(off.get("kover")),
                     app(on.get("kover")), app(off.get("kover")), differ(ctx["diag"]["appLineDiff"].get(task))])
    return md_table(["테스트 태스크", "통과(측정용 설정 켬)", "통과(끔)", "덮인 줄 전체(켬)", "덮인 줄 전체(끔)",
                     "운영 코드 덮인 줄(켬)", "운영 코드 덮인 줄(끔)", "켬과 끔이 다른 운영 코드 줄"], rows)


def table_caponly(ctx):
    run = ctx["diag"]["runs"]["caponly"]
    by_class = {}
    for f in run["failing"]:
        by_class[f["class"].rsplit(".", 1)[-1]] = by_class.get(f["class"].rsplit(".", 1)[-1], 0) + 1
    rows = [[k, v] for k, v in sorted(by_class.items(), key=lambda kv: (-kv[1], kv[0]))]
    return md_table(["테스트 클래스", "실패한 테스트"], rows)


def table_past_defects(ctx):
    rows = []
    for key, tasks in ctx["diag"]["pastDefects"].items():
        cells = []
        for task in ("test", "dockerTest"):
            t = tasks.get(task, {})
            failing = sorted({f["class"].rsplit(".", 1)[-1] for f in t.get("failing", [])})
            cells.append(f"{len(t.get('failing', []))}/{t.get('totals', {}).get('tests', 0)}" +
                         (f" ({', '.join(failing)})" if failing else ""))
        rows.append([DEFECT_LABELS.get(key, key)] + cells)
    return md_table(["되살린 결함", "test 실패/전체", "dockerTest 실패/전체"], rows)


def diag_numbers(ctx):
    """Headline numbers of the diagnostic runs the narrative quotes."""
    runs = ctx["diag"]["runs"]
    cap = runs["caponly"]
    pseudo = ctx["descartes"]["merged"]["pseudoTested"]
    precision = {row[0]: row[5] for row in precision_rows(ctx)}
    return {
        "contexts": runs["uncapped"]["cacheStats"]["missCount"],
        "capMisses": cap["cacheStats"]["missCount"], "capMax": cap["cacheStats"]["maxSize"],
        "capFailures": len(cap["failing"]), "capTests": cap["totals"]["tests"],
        "capClasses": len({f["class"] for f in cap["failing"]}),
        "capTableMissing": sum(1 for f in cap["failing"] if "not found" in f["message"]),
        "pseudoMethods": len(pseudo), "pseudoClasses": len({m["cls"] for m in pseudo}),
        "precision": precision,
    }


def process_summary():
    """Control noise, timeouts, reruns and disk use of the main measurement, from the run records."""
    import glob
    controls = {}
    for path in sorted(glob.glob(os.path.join(DATA, "summary", "*.json"))):
        name = os.path.basename(path)[:-5]
        if name.endswith("-skipped"):
            continue
        parts = name.split("-")
        if parts[0] not in ("test", "dockerTest", "gatlingTest") or parts[1] not in ("gregor", "descartes"):
            continue
        with open(path, encoding="utf-8") as f:
            counts = json.load(f)["counts"]
        # The cost spec's solo pass re-runs every mutant of its package, so it is counted on its own row.
        solo = " 단독 실행" if name.endswith(".solo") else ""
        c = controls.setdefault(f"{parts[0]} {parts[1]}{solo}", {"runs": 0, "mutants": 0, "control": 0, "controlKilled": 0,
                                                            "timedOut": 0, "memoryError": 0, "maxTimedOutRatio": 0.0,
                                                            "reruns": 0})
        c["runs"] += 1
        c["mutants"] += counts["total"]
        c["control"] += counts["control"]
        c["controlKilled"] += counts["control_killed"]
        c["timedOut"] += counts["timed_out"]
        c["memoryError"] += counts["memory_error"]
        if counts["total"]:
            c["maxTimedOutRatio"] = max(c["maxTimedOutRatio"], counts["timed_out"] / counts["total"])
    main_rows = []
    with open(os.path.join(DATA, "runs.tsv"), encoding="utf-8") as f:
        for line in f:
            cols = line.rstrip("\n").split("\t")
            if len(cols) > 8 and cols[4] == "main":
                main_rows.append(cols)
    per_label = {}
    for cols in main_rows:
        per_label[cols[0]] = per_label.get(cols[0], 0) + 1
    for cols in main_rows:
        key = f"{cols[1]} {cols[2]}{' 단독 실행' if cols[0].endswith('.solo') else ''}"
        if key in controls and per_label[cols[0]] > 1:
            controls[key]["reruns"] += 1
    start, end = min(r[6] for r in main_rows), max(r[7] for r in main_rows)
    peak, low = 0, None
    with open(os.path.join(DATA, "disk.tsv"), encoding="utf-8") as f:
        next(f)
        for line in f:
            t, _, _, _, total, free = line.rstrip("\n").split("\t")
            if start <= t <= end:
                peak = max(peak, int(total))
                low = int(free) if low is None else min(low, int(free))
    return {"controls": controls, "mainStart": start, "mainEnd": end, "diskPeakGb": round(peak / 1024 / 1024, 2),
            "freeLowGb": round(low / 1024 / 1024, 1) if low is not None else None,
            "fingerprints": sorted({r[5] for r in main_rows})}


TABLES = {
    "layers": table_layers, "packages": table_packages, "categories": table_categories,
    "categories_per_set": table_categories_per_set, "survivors": table_survivors, "smells": table_smells,
    "identity": table_identity, "precision": table_precision, "controls": table_controls, "sets": table_sets,
    "descartes": table_descartes, "equivalence": table_equivalence, "caponly": table_caponly,
    "past_defects": table_past_defects,
}


def render_md(template, ctx):
    def repl(m):
        expr = m.group(1).strip()
        if expr.startswith("table:"):
            return TABLES[expr[6:]](ctx)
        if expr.startswith("judged:"):
            return judged_list(ctx, expr[7:])
        if expr.startswith("pseudo:"):
            return pseudo_list(ctx, expr[7:])
        if expr.startswith("list:"):
            category, _, limit = expr[5:].partition(":")
            return list_tests(ctx, category, int(limit) if limit else None)
        if expr.startswith("pct:"):
            return pct(lookup(ctx, expr[4:]))
        value = lookup(ctx, expr)
        return ", ".join(str(v) for v in value) if isinstance(value, list) else str(value)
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
    # The column name rides on each cell so a narrow screen can show a row as "column: value" lines.
    labels = [html.escape(re.sub(r"[`*]", "", c), quote=True) for c in head]
    for row in body:
        out.append("<tr>" + "".join(f"<td data-label=\"{label}\">{_inline(c)}</td>"
                                    for label, c in zip(labels, row)) + "</tr>")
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
           "ci": load("ci.json"), "descartes": load("pit-descartes.json"), "diag": load("diag.json"),
           "samples": load("samples.json"), "judgments": load("sample-judgments.json"), "process": process_summary()}
    ctx.update(derived(ctx))
    ctx["dx"] = diag_numbers(ctx)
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
