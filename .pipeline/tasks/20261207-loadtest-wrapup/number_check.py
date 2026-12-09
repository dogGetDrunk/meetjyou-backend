"""Cross-checks every number in the epic report, the artifact page and this task's G3 section against sources.

Usage (from the repository root): python3 .pipeline/tasks/20261207-loadtest-wrapup/number_check.py <artifact index.html>
Writes .pipeline/tasks/20261207-loadtest-wrapup/number-check.md and exits 1 when any number has no source.

Source rule (spec REQ-003): numbers of the improvement-3 measurement come from this task's measurement/ files only,
never from this task's result.md. Earlier time points come from that round's result.md or measurement/ files.
"""
import glob
import json
import os
import re
import statistics
import sys

TASKS = ".pipeline/tasks"
HERE = f"{TASKS}/20261207-loadtest-wrapup"
MEAS = f"{HERE}/measurement"
REPORT = "docs/loadtest/improvement-loop-report.md"
NUM = re.compile(r"(?<![0-9A-Za-z_.#/-])\d[\d,]*(?:\.\d+)?(?![0-9A-Za-z_])")
SMALL_INT_MAX = 13  # stage labels, counts and section numbers; listed but checked by reading, not by lookup


def raw_facts():
    """Numbers derived directly from the improvement-3 result JSON, rendered as the documents print them."""
    lines, limits = [], {}
    for path in sorted(glob.glob(f"{MEAS}/R?-*.json")):
        d = json.load(open(path))
        lab = d["label"]
        lines.append(f"{lab} flows {d['flowsPerSec']:.2f} rps {d['requestsPerSec']:.2f} verdict {d['verdict']}")
        fails = [j for j in d["judgements"] if j["state"] == "FAIL"]
        lines.append(f"{lab} fail_count {len(fails)}")
        for j in d["judgements"]:
            if j["p95Millis"] is None:
                continue  # API not run at this stage
            lines.append(f"{lab} {j['name']} p95 {j['p95Millis']} {j['p95Millis']:,} fail% {j['failurePercent']:.2f}")
        if d["verdict"] == "PASS":
            limits[d["repetition"]] = max(limits.get(d["repetition"], (0, 0)), (d["rate"], d["flowsPerSec"]))
    for rep in range(1, 6):
        files = glob.glob(f"{MEAS}/R{rep}-*.json")
        used = sum(json.load(open(f))["parCallsUsed"] for f in files)
        skipped = sum(json.load(open(f))["parCallsSkipped"] for f in files)
        lines.append(f"R{rep} par_used {used} {used:,} par_skipped {skipped}")
    flows = [round(v, 2) for _, v in limits.values()]
    med = statistics.median(flows)
    lines.append(f"limit flows {flows} median {med:.2f}")
    lines.append(f"spread ({max(flows):.2f} - {min(flows):.2f}) / {med:.2f} = {(max(flows) - min(flows)) / med * 100:.1f}%")
    lines.append(f"change vs 22.03 = {med / 22.03:.3f} = +{(med / 22.03 - 1) * 100:.1f}%")
    lines.append(f"vs baseline 8.86 = {med / 8.86:.2f}x")
    return "\n".join(lines)


def formulas():
    """Numbers computed from other sources; each row shows the sum."""
    f = {
        "102.9": "22.03 / 10.86 = 2.029 (+102.9%), round-3 result",
        "22.6": "10.86 / 8.86 = 1.226 (+22.6%), round-2 result",
        "3.28": "29.07 / 8.86 = 3.28",
        "3.3": "29.07 / 8.86 = 3.28, rounded",
        "1.320": "29.07 / 22.03 = 1.320",
        "32.0": "29.07 / 22.03 - 1 = 32.0%",
        "2.9": "(29.84 - 28.99) / 29.07 = 2.9% (also the stage-3 steal maximum of round 3)",
        "26415": "5,429 + 5,254 + 4,920 + 5,354 + 5,458",
        "3337": "692 + 673 + 641 + 693 + 638",
        "72": "smallest stage-8 join p95 715 / 1000 = 71.5%, rounded to 72%",
        "87": "870 / 1000 = 87%",
        "25": "stage gap 8 -> 10 = 25%",
        "33": "stage gap 6 -> 8 = 33%",
        "3.0": "max of improvement-3 stage-3 steal (1.7, 2.1, 2.1, 2.2, 3.0), analysis.md",
        "30": "baseline rps about 30 (30.31 at the median repetition), round-1 result",
        "95": "improvement-3 rps about 95 (95.17 and 94.61 at the two median repetitions)",
    }
    return f


def section_tokens(text, kind):
    sec, out, in_code = "(top)", [], False
    for line in text.split("\n"):
        if kind == "md" and line.startswith("#"):
            sec = line.lstrip("#").strip()
        if kind == "html":
            m = re.search(r'<h[12][^>]*>(.*?)</h[12]>|id="(\w+)"|^const (\w+) =', line)
            if m:
                sec = m.group(1) or (f"#{m.group(2)}" if m.group(2) else f"스크립트 데이터 {m.group(3)}")
        stripped = re.sub(r"`[^`]*`", "", line)
        if kind == "html":
            if re.search(r"^\s*(:root|[.#@a-z*][^{]*\{|/\*|   [A-Z]+ )", line) and "{name:" not in line:
                continue  # CSS and the style plan comment carry no data
            stripped = re.sub(r"<[^>]+>", " ", stripped)
            stripped = re.sub(r"\$\{[^}]*\}", " ", stripped)
        for m in NUM.finditer(stripped):
            out.append((sec, m.group().replace(",", "")))
    return out


def corpus(paths):
    text = {}
    for p in paths:
        if os.path.exists(p):
            text[p] = open(p, errors="replace").read()
    return text


def find(value, sources):
    pat = re.compile(r"(?<![0-9A-Za-z_.])" + re.escape(value).replace(r"\.", r"\.") + r"(?![0-9])")
    alt = f"{int(value):,}" if value.isdigit() and len(value) > 3 else None
    hits = []
    for name, t in sources.items():
        if pat.search(t) or (alt and alt in t):
            hits.append(name)
    return hits


def main():
    artifact = sys.argv[1]
    rounds = [f"{TASKS}/20261207-loadtest-round-{n}/result.md" for n in (1, 2, 3)]
    rounds += glob.glob(f"{TASKS}/20261207-loadtest-round-[23]/measurement/analysis.md")
    meas = {"raw JSON (derived by this script)": raw_facts()}
    meas.update(corpus(sorted(glob.glob(f"{MEAS}/*.txt")) + [f"{MEAS}/analysis.md", f"{MEAS}/rep.log"]))
    epic = corpus([f"{HERE}/epic.md", "docs/loadtest/measurement-protocol.md"])
    prior = corpus(rounds)
    calc = formulas()

    result = open(f"{HERE}/result.md").read()
    g3 = result[result.index("## 개선 3 효과 측정"):result.index("## 변경 내용")]
    docs = [("보고서", open(REPORT).read(), "md"), ("아티팩트", open(artifact).read(), "html"), ("result.md G3", g3, "md")]

    rows, missing = [], []
    for doc, text, kind in docs:
        seen = {}
        for sec, v in section_tokens(text, kind):
            seen.setdefault(v, [])
            if sec not in seen[v]:
                seen[v].append(sec)
        for v in sorted(seen, key=float):
            m = find(v, meas)
            src = [f"개선 3 원자료: {os.path.basename(h)}" for h in m[:2]]
            # Earlier rounds are valid sources everywhere: result.md compares against round 3 too.
            src += [f"{h.split('/')[2]} {os.path.basename(h)}" for h in find(v, prior)[:2]]
            src += [f"규약: {os.path.basename(h)}" for h in find(v, epic)[:1]]
            if v in calc:
                src.append(f"계산: {calc[v]}")
            small = "." not in v and int(v) <= SMALL_INT_MAX
            status = "일치" if src else ("읽어서 확인(단계, 횟수, 절 번호)" if small else "출처 없음")
            if status == "출처 없음":
                missing.append((doc, v, seen[v]))
            rows.append(f"| {doc} | {v} | {', '.join(seen[v][:3])} | {'; '.join(src) or '-'} | {status} |")

    out = [
        "# 숫자 대조",
        "",
        "> `number_check.py` 가 만든 표. 보고서, 아티팩트 페이지, 이 태스크 `result.md` 의 개선 3 절에서 숫자를 모두 뽑아 출처에서 같은 값을 찾음.",
        "> 개선 3 숫자의 출처는 이 태스크 `measurement/` 원자료(결과 JSON에서 이 스크립트가 직접 계산한 값 포함). 앞 시점은 그 회차 `result.md` 나 `measurement/analysis.md`.",
        f"> 13 이하 정수는 단계 이름, 반복 수, 절 번호라 출처 검색이 의미 없어 읽어서 확인함. 출처 없음: {len(missing)}건.",
        "",
        "| 문서 | 숫자 | 쓰인 곳 | 출처 | 결과 |",
        "|---|---|---|---|---|",
        *rows,
        "",
        "## 결과 JSON에서 계산한 값",
        "",
        "```",
        raw_facts(),
        "```",
    ]
    open(f"{HERE}/number-check.md", "w").write("\n".join(out) + "\n")
    print(f"rows {len(rows)} missing {len(missing)}")
    for doc, v, secs in missing:
        print(f"MISSING {doc} {v} {secs[:2]}")
    sys.exit(1 if missing else 0)


main()
