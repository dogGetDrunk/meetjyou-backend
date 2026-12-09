"""Checks every number in the epic report, the artifact page and this task's G3 section against its own source value.

Usage (from the repository root):
    python3 .pipeline/tasks/20261207-loadtest-wrapup/number_check.py <artifact index.html>
Writes .pipeline/tasks/20261207-loadtest-wrapup/number-check.md and exits 1 on any failure (2 when a source check fails).

How a number passes:
- A claim names what a number means and renders the expected text from that meaning's source value, with the
  words around it. It passes only when that exact text is in the named section of the document, so a wrong value,
  a value from another repetition or round, or a number moved to another sentence fails.
- Every number in a document must sit inside a passing claim or an explicit label (a stage name, a round name,
  a date, a section number). A number that nothing covers fails as "unclaimed".
Sources (spec REQ-003): improvement-3 numbers come only from this task's measurement/ files. Earlier time points
come from that round's measurement/ files or, where a round kept no raw data or the fact is a local experiment,
from a named section of that round's result.md, intent.md or epic.md, read with the words around the value.
"""
import collections
import glob
import json
import re
import statistics
import subprocess
import sys

TASKS = ".pipeline/tasks"
HERE = f"{TASKS}/20261207-loadtest-wrapup"
REPORT = "docs/loadtest/improvement-loop-report.md"
PROTOCOL = "docs/loadtest/measurement-protocol.md"
NUM = re.compile(r"(?<![0-9A-Za-z_.#])\d(?:[\d,]*\d)?(?:\.\d+)?(?![0-9A-Za-z_])")
# Names that carry a digit but no measured value: improvement and round names, dates, section references.
NAMES = re.compile(r"개선 [1-3]|[1-9]회차|20\d\d-\d\d(?:-\d\d)?(?:~\d\d)?|\(\d+절\)")
REPS = ["R1", "R2", "R3", "R4", "R5"]
STAGES = ["1", "2", "2.5", "3", "3.5", "4", "5", "6", "8", "10"]
JOIN = "POST /parties/{uuid}/join-requests"
CONNECT = "STOMP CONNECT"
SEND = "STOMP SEND echo"


# ---------- formatting ----------

def f2(x):
    return f"{x:.2f}"


def f1(x):
    return f"{x:.1f}"


def stage(rate):
    return f"{rate:g}"


def rng(values, fmt=f1):
    return f"{fmt(min(values))}~{fmt(max(values))}"


def rng0(values):
    return f"{round(min(values))}~{round(max(values))}"


def ms(x):
    return f"{x:,}"


def plus(a, b):
    return f"+{(a / b - 1) * 100:.1f}%"


class SourceError(Exception):
    pass


def need(condition, what):
    if not condition:
        raise SourceError(what)


# ---------- sources ----------

def read(path):
    return open(path, encoding="utf-8").read()


def section_of(path, heading):
    """Text of one markdown section: from a heading containing `heading` to the next heading of any level."""
    out, inside = [], False
    for line in read(path).split("\n"):
        if line.startswith("#"):
            if inside:
                break
            inside = heading in line
            continue
        if inside:
            out.append(line)
    need(out, f"{path}: no section '{heading}'")
    return "\n".join(out)


def quote(path, heading, pattern):
    """Regex groups from one section (or, with an empty heading, the whole file) of a document, so a value is read
    together with the words that give it meaning."""
    m = re.search(pattern, section_of(path, heading) if heading else read(path))
    need(m, f"{path} [{heading}]: no match for {pattern}")
    return m.groups() if m.groups() else (m.group(0),)


class Round:
    """One time point with committed raw data: result JSON per repetition and stage, and the resource table."""

    def __init__(self, folder):
        self.folder = f"{TASKS}/{folder}/measurement"
        self.runs = collections.defaultdict(dict)
        for path in glob.glob(f"{self.folder}/R?-*.json"):
            d = json.load(open(path))
            self.runs[d["repetition"]][d["rate"]] = d
        need(sorted(self.runs) == REPS, f"{self.folder}: repetitions {sorted(self.runs)}")
        self.limit = {r: max((d for d in s.values() if d["verdict"] == "PASS"), key=lambda d: d["rate"])
                      for r, s in self.runs.items()}
        self.fail = {r: next((d for d in s.values() if d["verdict"] == "FAIL"), None) for r, s in self.runs.items()}
        self.flows = [round(self.limit[r]["flowsPerSec"], 2) for r in REPS]
        self.med = statistics.median(self.flows)
        self.spread = (max(self.flows) - min(self.flows)) / self.med * 100
        self.med_reps = [r for r in REPS if round(self.limit[r]["flowsPerSec"], 2) == self.med]
        commits = {d["serverCommit"] for s in self.runs.values() for d in s.values()}
        need(len(commits) == 1, f"{self.folder}: server commits {commits}")
        self.commit = commits.pop()[:7]
        self.analysis = self._analysis()

    def _analysis(self):
        out, rep = {}, None
        for line in read(f"{self.folder}/analysis.md").split("\n"):
            if line.startswith("## R"):
                rep = line[3:].strip()
                out[rep] = {}
            cells = [c.strip() for c in line.split("|")[1:-1]]
            if rep and len(cells) == 11 and cells[1] in ("PASS", "FAIL"):
                out[rep][cells[0]] = {"st": float(cells[4]), "id": float(cells[5]), "ussy": float(cells[6]),
                                      "app": float(cells[8]), "bp": float(cells[10])}
        return out

    def res(self, st, col):
        """One resource column at a stage, over every repetition that reached it (its FAIL stage included)."""
        vals = [self.analysis[r][st][col] for r in REPS if st in self.analysis[r]]
        need(vals, f"{self.folder}: no analysis rows for stage {st}")
        return vals

    def stages(self):
        return ", ".join(stage(self.limit[r]["rate"]) for r in REPS)

    def rps(self, r):
        return self.limit[r]["requestsPerSec"]

    def rps_near(self, fmt):
        """rps at the median repetition(s); every median repetition must print the same text."""
        vals = {fmt(self.rps(r)) for r in self.med_reps}
        need(len(vals) == 1, f"{self.folder}: median repetitions print rps {vals}")
        return vals.pop()

    def limit_stage(self):
        vals = {self.limit[r]["rate"] for r in REPS}
        need(len(vals) == 1, f"{self.folder}: limit stages differ {vals}")
        return stage(vals.pop())

    def fail_stage(self):
        vals = {self.fail[r]["rate"] for r in REPS}
        need(len(vals) == 1, f"{self.folder}: FAIL stages differ {vals}")
        return stage(vals.pop())

    @staticmethod
    def judged(d, name):
        return next(j for j in d["judgements"] if j["name"] == name)

    def p95_at(self, rate, name, reps=REPS):
        return [self.judged(self.runs[r][rate], name)["p95Millis"] for r in reps if rate in self.runs[r]]

    def fail_names(self, r):
        d = self.fail[r]
        return [j["name"] for j in d["judgements"] if j["state"] == "FAIL"] if d else []

    def fail_counts(self):
        c = collections.Counter()
        for r in REPS:
            c.update(self.fail_names(r))
        return c

    def fail_p95(self, r):
        return [j["p95Millis"] for j in self.fail[r]["judgements"] if j["state"] == "FAIL"]

    def flows_at(self, st):
        return [self.runs[r][float(st)]["flowsPerSec"] for r in REPS if float(st) in self.runs[r]]


class Baseline:
    """Round 1 kept no raw data in the repository: its numbers come from the tables of its result.md."""

    def __init__(self):
        self.path = f"{TASKS}/20261207-loadtest-round-1/result.md"
        rows = re.findall(r"^\| (R\d) \| ([\d.]+) \| ([\d.]+) \| ([\d.]+) \|", section_of(self.path, "반복별 한계"), re.M)
        need([r[0] for r in rows] == REPS, "round 1: repetition table")
        self.stage = {r: s for r, s, _, _ in rows}
        self.flow = {r: float(f) for r, _, f, _ in rows}
        self.rps = {r: float(p) for r, _, _, p in rows}
        self.flows = [self.flow[r] for r in REPS]
        self.med = statistics.median(self.flows)
        self.spread = (max(self.flows) - min(self.flows)) / self.med * 100
        self.med_rep = next(r for r in REPS if self.flow[r] == self.med)
        res = section_of(self.path, "서버 자원")
        self.res = {m[0]: [float(x) for x in m[1:]] for m in re.findall(
            r"^\| ([\d.]+) \| ([\d.]+)~([\d.]+) \| ([\d.]+)~([\d.]+) \| [\d.~]+ \| ([\d.]+)~([\d.]+) \|", res, re.M)}
        self.counts = quote(self.path, "반복별 한계", r"STOMP CONNECT (\d)/5.*STOMP SEND echo (\d)/5.*join-requests` (\d)/5")
        self.commit = quote(self.path, "조건", r"서버 커밋 `(\w{7})`")[0]
        self.send_r3 = quote(self.path, "p95 여유", r"\| R3 \| 3 \| (\d+)\(")[0]
        self.reached3 = [r for r in REPS if float(self.stage[r]) >= 2.5]  # limit 2.5 means it ran stage 3 and failed there

    def stages(self):
        return ", ".join(self.stage[r] for r in REPS)

    def steal3(self):
        return self.res["3"][0], self.res["3"][1]

    def idle3(self):
        return self.res["3"][2:4]

    def app3(self):
        return self.res["3"][4:6]


def log_counts(folder):
    out = {}
    for r in REPS:
        kv = re.findall(r"^(\w+)=(\d+)$", read(f"{TASKS}/{folder}/measurement/{r}.app-log-counts.txt"), re.M)
        out[r] = {k: int(v) for k, v in kv}
    return out


class Facts:
    def __init__(self):
        self.B = Baseline()
        self.R2 = Round("20261207-loadtest-round-2")
        self.R3 = Round("20261207-loadtest-round-3")
        self.I = Round("20261207-loadtest-wrapup")
        self.IL = log_counts("20261207-loadtest-wrapup")
        self.R3L = log_counts("20261207-loadtest-round-3")
        B, R2, R3, I = self.B, self.R2, self.R3, self.I
        self.pool = [self.IL[r]["pool_timeout"] for r in REPS]
        self.err500 = [self.IL[r]["unexpected_exception"] for r in REPS]
        self.common = [n for n, c in I.fail_counts().items() if c == 5]
        self.join8 = I.p95_at(8.0, JOIN)
        self.st3 = [B.steal3()] + [(min(R.res("3", "st")), max(R.res("3", "st"))) for R in (R2, R3, I)]
        self.n3 = [len(B.reached3)] + [len(R.res("3", "st")) for R in (R2, R3, I)]
        self.b_rps = f"{round(B.rps[B.med_rep])}"
        self.i_rps = I.rps_near(lambda x: f"{round(x)}")
        r1, r2, r3 = (f"{TASKS}/20261207-loadtest-round-{n}" for n in (1, 2, 3))
        self.sql = quote(f"{r1}/result.md", "결과 요약",
                         r"연결\(이미 들어간 방에 다시 입장\): (\d+)번 → (\d+)번[\s\S]*메시지 전송: (\d+)번 → (\d+)번[^.\n]*\. "
                         r"방 잠금을 잡은 뒤에 실행되는 문은 (\d+)번 → (\d+)번")
        merges = subprocess.run(["git", "log", "--format=%s", "HEAD"], capture_output=True, text=True, check=True).stdout
        self.pr = {}
        for n, k in ((364, 1), (370, 2), (371, 3)):
            need(f"Merge pull request #{n} from dogGetDrunk/task/20261207-loadtest-round-{k}" in merges, f"PR #{n} merge")
            self.pr[n] = f"PR #{n}"
        self.pool2 = quote(f"{r2}/result.md", "서버 자원", r"풀 대기 초과 ([\d,]+~[\d,]+)건")[0]
        self.api15 = quote(f"{r2}/result.md", "결과 요약", r"API (\d+)개 안팎이 함께 FAIL")[0]
        self.share = quote(f"{r2}/result.md", "대상을 고른 방법", r"DB 문장 시간의 ([\d.]+)%")[0]
        self.rows5000 = quote(f"{r2}/result.md", "로컬 재현 전후", r"호출당 읽은 행 \| 약 ([\d,]+) \|")[0]
        self.cpu = quote(f"{r2}/result.md", "결과 요약", r"MySQL CPU ([\d.]+)% → ([\d.]+)%.*읽은 행 ([\d,]+만) → ([\d,]+만)")
        self.explain = quote(f"{r3}/result.md", "결과 요약", r"작성 시각 인덱스로 (\d+)행")[0]
        self.posts = quote(f"{r3}/result.md", "결과 요약", r"글 ([\d,]+)개 전부")[0]
        self.threads = quote(f"{r3}/intent.md", "근본 원인", r"예약 작업 스레드 (\d)개 → .*?(\d)개로만 바꾸면")
        self.execs = quote(f"{r3}/result.md", "결과 요약", r"수신 채널에 전용 스레드 (\d+)개, 송신 채널에 (\d+)개")
        self.bean_month = quote(f"{r3}/intent.md", "근본 원인", r"(2026-11)-07 커밋")[0]
        self.local8 = quote(f"{r3}/result.md", "남은 후속", r"가입 신청 p95가 ([\d,]+~[\d,]+)ms")[0]
        app_yml = read("src/main/resources/application.yml")
        size = re.search(r"^\s+maximum-pool-size: (\d+)", app_yml, re.M)
        timeout = re.search(r"^\s+connection-timeout: (\d+)000\b", app_yml, re.M)
        need(size and timeout, "Hikari pool settings")
        self.pool_conf = (size.group(1), timeout.group(1))
        self.vm_month = quote(f"{HERE}/epic.md", "", r"(2026-10) \"DB VM 증설 불가\"")[0]
        self.v1 = quote(f"{HERE}/epic.md", "",
                        r"한계가 초당 흐름 ([\d.]+), ([\d.]+), ([\d.]+)\(한계 단계 (\d), (\d), (\d)\)이라 흔들림 지표가 (\d+)%\. "
                        r"이 값이 2단계와 3단계 사이 간격\((\d+)%\)")
        self.v1_conn = quote(f"{HERE}/epic.md", "", r"`STOMP CONNECT` ([\d,]+), ([\d,]+), ([\d,]+)ms")
        self.v1_noise = quote(f"{HERE}/epic.md", "", r"반복마다 (\d~\d)배 달랐음")[0]
        self.v1_steps = quote(f"{HERE}/epic.md", "", r"v1 `([\d, ]+)` → v2")[0]
        self.steps = quote(PROTOCOL, "", r"\| 단계 높이\(초당 세션\) \| ([\d., ]+) \|")[0]
        self.judge = quote(PROTOCOL, "", r"표본이 \*\*(\d+)개 이상\*\* 일 때만 판정\. \*\*p95 ([\d,]+)ms 이하\*\* 이고 \*\*실패율 ([\d.]+)% 이하\*\*")
        self.majority = quote(PROTOCOL, "", r"5회 중 (\d)회 이상\(과반\)")[0]
        self.vcpu = quote("docs/adr/0003-multi-cloud-component-placement.md", "", r"`t4g\.small`\((\d)vCPU")[0]
        self.mysql = quote(f"{r3}/result.md", "조건", r"MySQL ([\d.]+)\)")[0]
        fixture = re.search(r"Prepared (\d+) parties for (\d+) accounts", read(f"{HERE}/measurement/fixture-R1.txt"))
        need(fixture and fixture.group(1) == fixture.group(2), "fixture count")
        self.accounts = f"{int(fixture.group(1)):,}"
        need(int(self.posts.replace(",", "")) == int(fixture.group(1)) + 1, "posts = fixture parties + 1 real post")
        need(all(v["bp"] == 0 for R in (R2, R3, I) for rep in R.analysis.values() for v in rep.values()),
             "buffer pool miss not 0 everywhere")
        need(all(d["warmupSec"] == 120 and d["holdSec"] == 180 for R in (R2, R3, I) for s in R.runs.values() for d in s.values()),
             "warmup/hold")
        need(self.judge == ("50", "1,000", "1.0"), f"protocol thresholds {self.judge}")
        r2_four = sorted(n for n, c in R2.fail_counts().items() if c == 4)
        need(r2_four == sorted(["GET /posts", "GET /posts/{uuid}", JOIN, CONNECT]) and max(R2.fail_counts().values()) == 4,
             f"round 2: APIs failing 4/5 {r2_four}")
        need(sorted(n for n, c in R3.fail_counts().items() if c >= 3) == [CONNECT, SEND]
             and R3.fail_counts()[CONNECT] == 5 and R3.fail_counts()[SEND] == 5, "round 3: first failing APIs")
        need(I.limit_stage() == "8" and I.fail_stage() == "10" and R3.limit_stage() == "6" and R3.fail_stage() == "8",
             "limit and FAIL stages")
        need([r for r in REPS if 3.0 not in R2.runs[r]] == ["R2"] and R2.fail["R2"]["rate"] == 2.5, "round 2: R2 failed at 2.5")
        need(B.reached3 == ["R1", "R2", "R3"], "baseline: repetitions that reached stage 3")
        n4 = {len(I.fail_names(r)) for r in ("R4", "R5")}
        need(n4 == {len(self.common) + 2} and {len(I.fail_names(r)) for r in ("R1", "R2", "R3")} == {len(self.common)},
             "improvement 3: FAIL API counts")
        need(I.fail_counts()["POST /parties"] == 2 and I.fail_counts()["POST /posts"] == 2, "create APIs 2/5")
        need(all(I.judged(I.runs[r][8.0], n)["failures"] == 0 for r in REPS for n in (CONNECT, SEND)), "chat failures at 8")
        self.flows3 = [B.flow["R3"]] + [x for R in (R2, R3, I) for x in R.flows_at("3")]
        need(R3.spread < 5 and I.spread < 5, "spread after improvement 2 below 5%")
        types = read(f"{HERE}/measurement/unexpected-exception-types.txt")
        need(all(re.search(rf"^{r} {self.IL[r]['unexpected_exception']} org\.springframework\.transaction\.CannotCreateTransactionException\s*$",
                           types, re.M) for r in REPS), "500 types")
        need(all(self.R3L[r]["pool_timeout"] == 0 and self.R3L[r]["unexpected_exception"] == 0 for r in REPS), "round 3 logs")
        self.jump = round(min(I.res("8", "st")) / min(I.res("6", "st")))


# ---------- documents ----------

class Doc:
    def __init__(self, name, text, mask):
        self.name, self.text = name, text
        self.sections = self._sections()
        visible = mask(text)
        self.tokens = [[m.start(), m.end(), m.group(), None] for m in NUM.finditer(visible)]
        self.rows = []

    def _sections(self):
        out, pos, title = [], 0, "(머리)"
        for m in re.finditer(r"^(#+ .*|\s*<h[12][^>]*>.*?</h[12]>|const (\w+) =.*)$", self.text, re.M):
            out.append((pos, title))
            pos = m.start()
            title = f"script {m.group(2)}" if m.group(2) else re.sub(r"<[^>]+>", "", m.group(0)).lstrip("#").strip()
        out.append((pos, title))
        return out

    def section_at(self, pos):
        title = "(머리)"
        for start, t in self.sections:
            if start <= pos:
                title = t
        return title

    def claim(self, section, snippet, source, kind="claim"):
        for m in re.finditer(re.escape(snippet), self.text):
            if section not in self.section_at(m.start()):
                continue
            inside = [t for t in self.tokens if m.start() <= t[0] and t[1] <= m.end()]
            if inside and all(t[3] is not None for t in inside):
                continue  # already covered; a repeated sentence needs its own claim
            for t in inside:
                t[3] = t[3] or kind
            self.rows.append((section, snippet, source, "일치" if kind == "claim" else "표기", [t[2] for t in inside]))
            return
        self.rows.append((section, snippet, source, "불일치", []))

    def label(self, section, snippet, why):
        self.claim(section, snippet, why, kind="label")

    def unclaimed(self):
        return [(self.section_at(t[0]), t[2], self.text[max(0, t[0] - 30):t[1] + 30].replace("\n", " "))
                for t in self.tokens if t[3] is None]


def blank(m):
    return " " * len(m.group())


def mask_md(text):
    """Code spans hold identifiers (commits, paths), headings are titles, and NAMES are names; none is data."""
    text = re.sub(r"`[^`\n]*`", blank, text)
    text = re.sub(r"^#.*$", blank, text, flags=re.M)
    return NAMES.sub(blank, text)


def mask_html(text):
    """Keep the visible text and the page's data arrays; drop markup, attributes, styles and drawing code."""
    keep = [" "] * len(text)
    hidden = [(m.start(), m.end()) for m in re.finditer(r"<(script|style)\b.*?</\1>", text, re.S)]
    body = text.index("<body")
    for m in re.finditer(r">([^<>]+)<", text):
        a = m.start(1)
        if a < body or any(s <= a < e for s, e in hidden):
            continue
        keep[a:m.end(1)] = m.group(1)
    for m in re.finditer(r"^const (P|FIX|SAME|ST|STEAL|APP|FLOW) = .*?\];$", text, re.M | re.S):
        keep[m.start():m.end()] = text[m.start():m.end()]
    return NAMES.sub(blank, "".join(keep))


# ---------- the report ----------

def report_claims(d, F):
    B, R2, R3, I = F.B, F.R2, F.R3, F.I
    r1, r2, r3, ep, raw = "1회차 result.md", "2회차 result.md", "3회차 result.md", "epic.md v2", "개선 3 원자료"
    pool = f"{min(F.pool)}~{max(F.pool)}"
    i10 = {c: I.res("10", c) for c in ("st", "id", "app")}
    r2_35_st, r2_35_id, r3_8_id = R2.res("3.5", "st"), R2.res("3.5", "id"), R3.res("8", "id")
    r2_send3 = R2.p95_at(3.0, SEND, [r for r in REPS if 3.0 in R2.runs[r] and R2.runs[r][3.0]["verdict"] == "PASS"])
    r3_chat8 = [R3.judged(R3.fail[r], n)["p95Millis"] for r in REPS for n in (CONNECT, SEND)]
    fail_p95 = [p for r in REPS for p in I.fail_p95(r)]
    conn10 = [I.judged(I.fail[r], CONNECT)["failurePercent"] for r in REPS]
    sql, steal_b = F.sql, round(B.steal3()[1])

    S = "(머리)"

    S = "결론"
    d.label(S, "풀 대기 초과 일부가 500으로", "상태 코드")
    d.label(S, "풀 고갈의 500 응답", "상태 코드")
    d.claim(S, f"**기준선 {f2(B.med)} → 개선 1 뒤 {f2(R2.med)} → 개선 2 뒤 {f2(R3.med)} → 개선 3 뒤 {f2(I.med)}, 기준선 대비 약 {I.med / B.med:.1f}배**",
            f"중앙값: {r1} 반복별 한계, 2회차와 3회차 결과 JSON, {raw} 결과 JSON. 배수 {f2(I.med)} ÷ {f2(B.med)}")
    d.claim(S, f"(약 {F.b_rps} → {F.i_rps} rps)", f"중앙값 반복의 rps: {r1} {B.med_rep} {B.rps[B.med_rep]}, {raw} {'와 '.join(I.med_reps)}")
    d.claim(S, "운영에서 5회씩, 네 번 잼", "반복 R1~R5, 시점 4개")
    d.claim(S, f"**{B.spread:.1f}% → {I.spread:.1f}%**", f"(최대 − 최소) ÷ 중앙값: {r1}, {raw}")
    d.claim(S, f"지금 한계({I.limit_stage()}단계와 {I.fail_stage()}단계 사이)", f"{raw} 결과 JSON 판정")
    d.claim(S, f"{I.fail_stage()}단계에서 API {len(F.common)}개가 동시에", f"{raw} 결과 JSON, 5회 모두 FAIL한 API 수")
    d.claim(S, "채팅 처리 스레드 2개", "3회차 intent.md 근본 원인")

    S = "한눈에"
    d.claim(S, f"bar [{f2(B.med)}, {f2(R2.med)}, {f2(R3.med)}, {f2(I.med)}]", "결론과 같은 중앙값")
    d.label(S, "0 --> 32", "축 범위")
    d.claim(S, "초당 화면 흐름, 운영 5회", "반복 수")
    d.label(S, "(5회 중 3회 이상)", "규약의 처음 무너지는 API 정의")
    d.claim(S, f"| 기준선 | `{B.commit}` | 없음 | {f2(B.med)} | {F.b_rps} | {B.stages()} | {B.spread:.1f}% | "
               f"채팅 연결 {B.counts[0]}/5, 채팅 전송 {B.counts[1]}/5, 가입 신청 {B.counts[2]}/5 | "
               f"채팅이 먼저 무너짐. 3단계 DB steal {steal_b}%, 앱 CPU {round(max(B.app3()))}% |",
            f"{r1} 조건, 반복별 한계, 서버 자원 3단계(steal {rng(B.steal3())}, 앱 {rng(B.app3())})")
    d.claim(S, f"| 개선 1 뒤 | `{R2.commit}` | 채팅 DB 왕복 줄이기({F.pr[364]}) | {f2(R2.med)} ({plus(R2.med, B.med)}) | "
               f"{R2.rps_near(f1)} | {R2.stages()} | {R2.spread:.1f}% | "
               "채팅 연결, 가입 신청, 모집글 목록, 모집글 상세 각 4/5 등(시스템 전체) | "
               f"DB VM CPU 포화. 3.5단계 steal {rng0(r2_35_st)}%, idle {rng0(r2_35_id)}% |",
            "2회차 결과 JSON(커밋, 한계, 첫 FAIL 단계 API 4/5 집합), analysis.md 3.5단계, PR 번호는 2회차 result.md")
    d.claim(S, f"| 개선 2 뒤 | `{R3.commit}` | + 모집글 목록 두 단계 조회({F.pr[370]}) | {f2(R3.med)} ({plus(R3.med, R2.med)}) | "
               f"{R3.rps_near(f1)} | {R3.stages()} | {R3.spread:.1f}% | "
               f"채팅 연결 {R3.fail_counts()[CONNECT]}/5, 채팅 전송 {R3.fail_counts()[SEND]}/5(이 둘만) | "
               f"채팅 처리 줄. {R3.fail_stage()}단계 DB idle {rng0(r3_8_id)}%로 DB는 여유 |",
            "3회차 결과 JSON, analysis.md 8단계")
    d.claim(S, f"| 개선 3 뒤 | `{I.commit}` | + 채팅 채널 전용 실행기({F.pr[371]}) | {f2(I.med)} ({plus(I.med, R3.med)}) | "
               f"{F.i_rps} | {I.stages()} | {I.spread:.1f}% | 같은 API {len(F.common)}개 각 5/5(함께 무너짐) | "
               f"DB 연결 대기. {I.fail_stage()}단계 풀 대기 초과 {pool}건, steal {rng0(i10['st'])}% |",
            f"{raw}: 결과 JSON, R*.app-log-counts.txt pool_timeout, analysis.md 10단계")
    d.claim(S, f"기준선 대비 배수는 {f2(I.med)} ÷ {f2(B.med)} = {I.med / B.med:.2f}", "계산")
    d.claim(S, "반복별 한계(초당 흐름): 기준선 " + ", ".join(f2(B.flow[r]) for r in REPS)
            + " / 개선 1 뒤 " + ", ".join(f2(x) for x in R2.flows) + " / 개선 2 뒤 " + ", ".join(f2(x) for x in R3.flows)
            + " / 개선 3 뒤 " + ", ".join(f2(x) for x in I.flows), f"{r1} 표, 각 회차 결과 JSON")

    S = "측정 방법"
    d.claim(S, "반복마다 정리하고 가짜 행 0건", "각 회차 cleanup 기록(cleanup verified)")
    d.claim(S, f"p95 1초나 실패율 1%를 넘으면 그 단계 FAIL. 표본 {F.judge[0]}개 미만인 API는 판정에서 뺌", "measurement-protocol.md 판정")
    d.claim(S, f"초당 세션 {F.steps}. 단계마다 예열 120초, 유지 180초", "measurement-protocol.md 단계 표, 결과 JSON warmupSec와 holdSec")
    d.claim(S, "반복 5회, 시점 비교는", "measurement-protocol.md 반복")
    d.claim(S, "1회차가 v2 전에 v1로 잰 3회는", f"{ep} v1 3회")
    d.claim(S, f"`t4g.small` {F.vcpu} vCPU, DB OCI VM의 MySQL {F.mysql}", "ADR 0003(앱 vCPU), 3회차 result.md 조건(MySQL 버전)")
    d.claim(S, f"가짜 계정 {F.accounts}개, 반복마다 파티와 모집글 {F.accounts}개씩 준비", f"{raw} fixture-R1.txt, {r3} 운영 EXPLAIN의 글 {F.posts}개(가짜 + 실제 1)")

    S = "기준선 (1회차"
    d.claim(S, f"채팅 연결과 채팅 전송(5회 중 각 {B.counts[0]}회)", f"{r1} 반복별 한계")
    need(B.counts[0] == B.counts[1], "baseline chat counts equal")
    d.claim(S, f"(3단계 {B.send_r3}ms)", f"{r1} p95 여유 R3")
    d.claim(S, f"앱 CPU는 3단계에서도 {round(max(B.app3()))}% 안팎인데 DB VM은 3단계 steal {steal_b}%, idle {round(min(B.idle3()))}%", f"{r1} 서버 자원 3단계")
    d.claim(S, f"DB 문을 각각 {sql[0]}개 보내는 경로", f"{r1} 결과 요약(개선 전 문 수)")
    d.claim(S, f"({F.vm_month} \"증설 불가\" 결정과 같은 방향)", f"{ep} 1회차 판정")
    d.claim(S, f"개선 1({F.pr[364]}): 채팅 연결(이미 들어간 방 재입장)의 DB 문 {sql[0]} → {sql[1]}, 메시지 전송 {sql[2]} → {sql[3]}, 방 잠금 아래 문 {sql[4]} → {sql[5]}",
            f"{r1} 결과 요약")
    d.label(S, "연결만 줄이기", "설명")

    S = "개선 1 뒤 (2회차"
    d.claim(S, f"한계 중앙값 {f2(B.med)} → {f2(R2.med)}({plus(R2.med, B.med)})", "중앙값")
    d.claim(S, f"3단계 채팅 p95가 약 절반(전송 {B.send_r3} → {rng(r2_send3, str)}ms)", f"{r1} R3 3단계, 2회차 결과 JSON 3단계 PASS 반복")
    d.claim(S, f"3.5단계에서 API {F.api15}개 안팎이 동시에 FAIL, 커넥션 풀 대기 초과 {F.pool2}건", f"{r2} 결과 요약, 서버 자원(로그는 남지 않음)")
    d.claim(S, f"3.5단계 DB steal {rng0(r2_35_st)}%, idle {rng0(r2_35_id)}%", "2회차 analysis.md 3.5단계")
    d.claim(S, f"DB 문장 시간의 {F.share}%, 호출당 약 {F.rows5000}행", f"{r2} 대상을 고른 방법, 로컬 재현 전후")
    d.label(S, "계획 테이블이 비어 있으면(운영 0행)", "설명(정리 기록)")
    d.claim(S, f"개선 2({F.pr[370]})", f"{r3}")
    d.claim(S, f"로컬 3단계에서 MySQL CPU {F.cpu[0]}% → {F.cpu[1]}%, 읽은 행 {F.cpu[2]} → {F.cpu[3]}", f"{r2} 결과 요약")

    S = "개선 2 뒤 (3회차"
    d.claim(S, f"한계 중앙값 {f2(R2.med)} → {f2(R3.med)}({plus(R3.med, R2.med)}), 흔들림 {R2.spread:.1f}% → {R3.spread:.1f}%, 5회 모두 {R3.limit_stage()}단계",
            "2회차, 3회차 결과 JSON")
    d.claim(S, f"같은 3.5단계 DB steal {rng(r2_35_st)}% → {rng(R3.res('3.5', 'st'))}%", "2회차, 3회차 analysis.md 3.5단계")
    d.claim(S, f"인덱스로 {F.explain}행만 읽음", f"{r3} 결과 요약")
    d.claim(S, f"5회 모두 {R3.fail_stage()}단계에서", "3회차 결과 JSON")
    d.claim(S, f"(p95 {ms(min(r3_chat8))}~{ms(max(r3_chat8))}ms)", "3회차 결과 JSON 8단계 채팅 두 API")
    d.claim(S, f"(DB idle {rng0(r3_8_id)}%)", "3회차 analysis.md 8단계")
    d.claim(S, f"예약 작업용 스레드 {F.threads[0]}개에서", "3회차 intent.md 근본 원인")
    d.claim(S, f"{F.bean_month}에 예약 작업을 떼려고", "3회차 intent.md 근본 원인")
    d.claim(S, f"\"스레드 {F.threads[0]}개 vs {F.threads[1]}개\"", "3회차 intent.md 로컬 인과 실험")
    d.claim(S, f"개선 3({F.pr[371]}): 채팅 수신 채널에 전용 스레드 {F.execs[0]}개, 송신 채널에 {F.execs[1]}개", f"{r3} 결과 요약")
    d.claim(S, f"(로컬 8단계 p95 {F.local8}ms)", f"{r3} 남은 후속 작업")
    d.label(S, "채팅은 1초 이하가 됐으나", "판정 기준 1초")

    S = "개선 3 뒤 (마무리"
    d.claim(S, f"한계 중앙값 {f2(R3.med)} → {f2(I.med)}({plus(I.med, R3.med)}), 흔들림 {I.spread:.1f}%, 5회 모두 {I.limit_stage()}단계", f"{raw} 결과 JSON")
    d.claim(S, f"{I.limit_stage()}단계 채팅 연결 {rng(I.p95_at(8.0, CONNECT), str)}ms, 전송 {rng(I.p95_at(8.0, SEND), str)}ms, 실패 0",
            f"{raw} 결과 JSON 8단계")
    d.claim(S, f"5회 모두 {I.fail_stage()}단계에서 같은 API {len(F.common)}개가 FAIL(R4, R5는 표본이 {F.judge[0]}개를 넘은 파티 생성과 모집글 생성까지 {len(F.common) + 2}개)",
            f"{raw} 결과 JSON 10단계")
    d.claim(S, f"p95 {min(fail_p95) / 1000:.1f}~{max(fail_p95) / 1000:.1f}초, 채팅 연결 실패 {round(min(conn10))}~{round(max(conn10))}%",
            f"{raw} 결과 JSON 10단계 FAIL API p95 {ms(min(fail_p95))}~{ms(max(fail_p95))}ms, CONNECT 실패율 {rng(conn10, f2)}%")
    d.claim(S, f"커넥션 풀({F.pool_conf[0]}개) 대기 {F.pool_conf[1]}초 초과 {pool}건, 그중 반복당 {min(F.err500)}~{max(F.err500)}건이 500",
            f"{raw} R*.app-log-counts.txt, 풀 크기와 대기 시간은 application.yml Hikari 설정")
    d.claim(S, f"{I.fail_stage()}단계 DB steal {rng0(i10['st'])}%, idle {rng0(i10['id'])}%, 앱 CPU {rng0(i10['app'])}%", f"{raw} analysis.md 10단계")
    d.claim(S, f"{I.limit_stage()}단계에서 여유가 가장 작은 API는 예측대로 가입 신청(p95 {rng(F.join8, str)}ms)", f"{raw} 결과 JSON 8단계")
    d.claim(S, f"{I.fail_stage()}단계에서는 가입 신청 하나가 아니라", f"{raw} 결과 JSON")

    S = "병목이 옮겨 간 길"
    d.claim(S, f"기준선 {f2(B.med)}<br/>채팅이 먼저 무너짐<br/>3단계 steal {steal_b}%", r1)
    d.claim(S, f"개선 1: 채팅 DB 문 {sql[0]}→{sql[1]}", f"{r1} 결과 요약")
    d.claim(S, f"개선 1 뒤 {f2(R2.med)}<br/>DB VM CPU 포화<br/>3.5단계 idle {rng0(r2_35_id)}%", "2회차")
    d.claim(S, f"개선 2 뒤 {f2(R3.med)}<br/>채팅 처리 줄<br/>예약 작업 스레드 {F.threads[0]}개", "3회차")
    d.claim(S, f"개선 3 뒤 {f2(I.med)}<br/>DB 연결 대기<br/>풀 대기 초과 {pool}건", raw)
    d.claim(S, f"- 기준선 {f2(B.med)}: 채팅이 먼저 무너짐, 3단계 steal {steal_b}% → 개선 1(채팅 DB 문 {sql[0]} → {sql[1]})", f"{r1}")
    d.claim(S, f"- 개선 1 뒤 {f2(R2.med)}: DB VM CPU 포화, 3.5단계 idle {rng0(r2_35_id)}%", "2회차 결과 JSON, analysis.md")
    d.claim(S, f"- 개선 2 뒤 {f2(R3.med)}: 채팅 처리 줄, 예약 작업 스레드 {F.threads[0]}개", "3회차 결과 JSON, intent.md")
    d.claim(S, f"- 개선 3 뒤 {f2(I.med)}: DB 연결 대기, 풀 대기 초과 {pool}건", raw)
    d.label(S, "개선 1과 2는", "개선 이름(개선 2)")

    S = "같은 부하에서의 변화"
    d.claim(S, f"같은 3단계(초당 세션 3, 네 시점의 초당 흐름 {rng(F.flows3)})",
            f"3단계 초당 흐름 {min(F.flows3):.2f}~{max(F.flows3):.2f}(기준선은 3단계를 통과한 R3만 남음)")
    d.claim(S, "값은 3단계까지 간 반복 중 최댓값이고, 앞 시점은 3단계 전에", "아래 표")
    d.claim(S, "bar [" + ", ".join(f1(hi) for _, hi in F.st3) + "]", "아래 표의 최댓값")
    d.claim(S, "3단계 DB VM steal % (3단계까지 간 반복 중 최댓값)", "제목")
    d.label(S, "0 --> 60", "축 범위")
    d.label(S, "| 시점 | 3단계 DB steal 범위 | 반복 수 |", "표 머리(단계 이름)")
    d.claim(S, f"| 기준선 | {rng(F.st3[0])}% | {F.n3[0]}(R1~R3, R4와 R5는 2.5단계에서 FAIL) |", f"{r1} 서버 자원 3단계, 반복별 한계")
    d.claim(S, f"| 개선 1 뒤 | {rng(F.st3[1])}% | {F.n3[1]}(R2는 2.5단계에서 FAIL) |", "2회차 analysis.md 3단계, 결과 JSON")
    d.claim(S, f"| 개선 2 뒤 | {rng(F.st3[2])}% | {F.n3[2]} |", "3회차 analysis.md 3단계")
    d.claim(S, f"| 개선 3 뒤 | {rng(F.st3[3])}% | {F.n3[3]} |", f"{raw} analysis.md 3단계")

    S = "규약 변경 이력"
    d.claim(S, f"단계 {F.v1_steps}, 3회 반복", f"{ep} 규약 v2")
    d.claim(S, f"초당 흐름 {F.v1[0]}, {F.v1[1]}, {F.v1[2]}(단계 {F.v1[3]}, {F.v1[4]}, {F.v1[5]})로 흔들림 {F.v1[6]}%, 단계 2와 3 사이 간격({F.v1[7]}%)", f"{ep} 규약 v2")
    d.claim(S, f"반복마다 {F.v1_noise}배 달랐음(3단계 채팅 연결 {F.v1_conn[0]}, {F.v1_conn[1]}, {F.v1_conn[2]}ms)", f"{ep} 규약 v2")
    d.claim(S, "한계 근처 단계를 촘촘히(2, 2.5, 3, 3.5, 4, 5, 6), 반복 5회", "measurement-protocol.md 단계 표")
    d.claim(S, "v1 3회는", f"{ep}")

    S = "측정의 한계"
    d.label(S, "규약에 7, 9단계가 없음", "규약에 없는 단계 이름")
    d.claim(S, f"개선 2 뒤 한계는 {R3.limit_stage()}과 {R3.fail_stage()} 사이, 개선 3 뒤는 {I.limit_stage()}과 {I.fail_stage()} 사이라 개선 3의 +{(I.med / R3.med - 1) * 100:.0f}%",
            "결과 JSON")
    d.claim(S, f"({round(B.spread)}%, {round(R2.spread)}%)", "흔들림 반올림")
    d.claim(S, "개선 2 이후에는 DB가 여유로워 흔들림이 5% 아래로", f"3회차 {R3.spread:.1f}%, 개선 3 {I.spread:.1f}%")
    d.label(S, "에픽 기준 G2의", "기준 id")
    d.claim(S, "버퍼 풀 미스는 모든 측정에서 0%", "2회차, 3회차, 개선 3 analysis.md BP miss 전부 0")

    S = "남은 병목과 후속"
    d.claim(S, f"{I.fail_stage()}단계에서 풀 대기 초과 {pool}건, DB steal {rng0(i10['st'])}%, idle {rng0(i10['id'])}%", raw)
    d.claim(S, f"운영 {I.limit_stage()}단계에서도 여유가 가장 작은 API(p95 {rng(F.join8, str)}ms)", f"{raw} 결과 JSON 8단계")
    d.claim(S, f"다만 {I.fail_stage()}단계에서는 모든 API가", f"{raw} 결과 JSON")
    d.claim(S, f"{F.vm_month} \"DB VM 증설 불가\" 결정", ep)
    d.label(S, "풀 고갈이 500으로 나감**: 일시적 과부하를 503으로", "상태 코드")

    S = "시점별 반복"
    for name, R in (("기준선", None), ("개선 1 뒤", R2), ("개선 2 뒤", R3), ("개선 3 뒤", I)):
        cells = []
        for r in REPS:
            fl, st, rps = (B.flow[r], B.stage[r], B.rps[r]) if R is None else \
                (R.limit[r]["flowsPerSec"], stage(R.limit[r]["rate"]), R.rps(r))
            cells.append(f"{f2(fl)} ({st}, {f2(rps)}{' rps' if r == 'R1' and R is None else ''})")
        d.claim(S, f"| {name} | " + " | ".join(cells) + " |", f"{r1} 표" if R is None else "결과 JSON 한계 단계")
    S = "개선 3 뒤 단계별"
    for st in STAGES:
        d.claim(S, f"| {st} | {rng(I.flows_at(st), f2)} | {rng(I.res(st, 'st'))}% | {rng(I.res(st, 'id'))}% | {rng(I.res(st, 'app'))}% |",
                f"{raw} 결과 JSON flowsPerSec, analysis.md")
    d.claim(S, "버퍼 풀 미스는 모든 단계 0%", f"{raw} analysis.md BP miss")
    d.claim(S, f"6단계에서 8단계로 갈 때 steal이 약 {F.jump}배로 뜀({rng(I.res('6', 'st'))}% → {rng(I.res('8', 'st'))}%)",
            f"{raw} analysis.md, 최솟값끼리 {min(I.res('8', 'st'))} ÷ {min(I.res('6', 'st'))}")


# ---------- the G3 section of result.md ----------

def result_claims(d, F):
    R2, R3, I, IL = F.R2, F.R3, F.I, F.IL
    raw = "개선 3 원자료"
    pool = f"{min(F.pool)}~{max(F.pool)}"

    S = "조건"
    start = re.search(r"^R1 window (\d{4}-\d\d-\d\d)T(\d\d:\d\d)", read(f"{HERE}/measurement/R1.app-log-counts.txt"), re.M)
    end = re.search(r"^\S+T(\d\d:\d\d):\d\dZ all done$", read(f"{HERE}/measurement/rep.log"), re.M)
    need(start and end, "measurement window")
    d.claim(S, f"측정: {start.group(1)} {start.group(2)}Z~{end.group(1)}Z", f"{raw} R1.app-log-counts.txt 시작, rep.log all done")
    d.claim(S, f"MySQL {F.mysql}", "3회차 result.md 조건(같은 DB)")
    d.claim(S, f"가짜 계정 {F.accounts}개, 반복마다 파티 {F.accounts}개 픽스처", f"{raw} fixture-R*.txt")
    d.claim(S, f"단계 {F.steps}(초당 세션), 예열 120초, 유지 180초", "measurement-protocol.md, 결과 JSON")
    d.claim(S, f"p95 1초나 실패율 1%를 넘으면 FAIL, 표본 {F.judge[0]}개 미만은 판정 안 함", "measurement-protocol.md 판정")
    d.claim(S, "5회 모두 반복 시작과 끝에", f"{raw} rep.log")
    d.label(S, "10초 간격 6번 모두 2 이하", "반복 전 DB 안정 확인 절차(run-all.sh)")

    S = "반복별 한계"
    for r in REPS:
        L, Fd = I.limit[r], I.fail[r]
        p = I.fail_p95(r)
        conn = Round.judged(Fd, CONNECT)["failurePercent"]
        d.claim(S, f"| {r} | {stage(L['rate'])} | {f2(L['flowsPerSec'])} | {f2(L['requestsPerSec'])} | {stage(Fd['rate'])} | "
                   f"API {len(p)}개 FAIL, p95 {ms(min(p))}~{ms(max(p))}ms, CONNECT 실패 {f2(conn)}% |", f"{raw} {r}-*.json")
    d.claim(S, f"초당 흐름 {f2(I.med)}({'와 '.join(I.med_reps)}, 단계 {I.limit_stage()}), 약 {F.i_rps} rps", f"{raw} 결과 JSON")
    d.claim(S, f"3회차 {f2(R3.med)} 대비 **{plus(I.med, R3.med)}** ({f2(I.med)} ÷ {f2(R3.med)} = {I.med / R3.med:.3f})", "3회차 결과 JSON, 계산")
    d.claim(S, f"({f2(max(I.flows))} − {f2(min(I.flows))}) ÷ {f2(I.med)} = {I.spread:.1f}%** (3회차 {R3.spread:.1f}%)", "계산")
    d.claim(S, f"(5회 중 {F.majority}회 이상)**: {len(F.common)}개가 각 5/5", f"measurement-protocol.md, {raw} 결과 JSON")
    d.label(S, "알림 센터 조회 3개와 읽음 3개", "API 이름 목록")
    d.claim(S, f"파티 생성과 모집글 생성은 2/5(R4, R5에서만 표본 {F.judge[0]}개를 넘음)", f"{raw} 결과 JSON")
    d.claim(S, f"규약에 9단계가 없어 진짜 한계는 {I.limit_stage()}과 {I.fail_stage()} 사이(간격 {(10 / 8 - 1) * 100:.0f}%). "
               f"3회차 한계도 {R3.limit_stage()}과 {R3.fail_stage()} 사이였으므로 {plus(I.med, R3.med)}는", "규약 단계, 계산")
    d.claim(S, f"{I.fail_stage()}단계 실제 도달 부하: 초당 흐름 {rng([I.fail[r]['flowsPerSec'] for r in REPS], f2)}, "
               f"rps {rng([I.fail[r]['requestsPerSec'] for r in REPS], f2)}", f"{raw} R*-10.json")

    S = "한계 단계(8)의 p95"
    names = [JOIN, "GET /posts/{uuid}", "GET /posts", SEND, CONNECT]
    for r in REPS:
        d.claim(S, f"| {r} | " + " | ".join(str(Round.judged(I.runs[r][8.0], n)["p95Millis"]) for n in names) + " |", f"{raw} {r}-8.json")
    d.claim(S, f"표본 {F.judge[0]}개 이상인 API 중 p95 상위", "measurement-protocol.md")
    d.claim(S, f"(기준의 {round(min(F.join8) / 10)}~{round(max(F.join8) / 10)}%)", f"{min(F.join8)} ÷ 1,000, {max(F.join8)} ÷ 1,000")
    d.claim(S, f"채팅 연결과 전송은 {I.limit_stage()}단계에서 실패 0", f"{raw} R*-8.json failures")
    snd = [Round.judged(R3.fail[r], SEND)["p95Millis"] for r in REPS]
    con = [Round.judged(R3.fail[r], CONNECT)["p95Millis"] for r in REPS]
    d.claim(S, f"3회차 운영 {R3.fail_stage()}단계는 SEND echo {ms(min(snd))}~{ms(max(snd))}ms, CONNECT {ms(min(con))}~{ms(max(con))}ms로 FAIL",
            "3회차 결과 JSON 8단계")

    S = "서버 자원"
    for st in ("6", "8", "10"):
        d.claim(S, f"| {st} | {rng(I.res(st, 'st'))}% | {rng(I.res(st, 'id'))}% | {rng(I.res(st, 'ussy'))}% | {rng(I.res(st, 'app'))}% | "
                   f"{round(max(I.res(st, 'bp')))}% |", f"{raw} analysis.md {st}단계")
    d.label(S, "vmstat 5초와 DB 상태 30초 간격", "수집 간격(monitor.sh, dbcheck.sh)")
    d.claim(S, f"8단계 자원은 3회차 8단계(steal {rng(R3.res('8', 'st'))}%, idle {rng(R3.res('8', 'id'))}%)", "3회차 analysis.md 8단계")
    d.claim(S, f"채팅 줄이 풀려 {I.limit_stage()}단계를 통과함", f"{raw} 결과 JSON")
    d.claim(S, f"{I.fail_stage()}단계에서도 DB idle이 {rng0(I.res('10', 'id'))}% 남고 앱 CPU는 {round(statistics.mean(I.res('10', 'app')), -1):.0f}% 안팎",
            f"{raw} analysis.md 10단계")

    S = "정리와 잔여"
    need(len(glob.glob(f"{HERE}/measurement/cleanup-before-R*.txt")) == 5, "cleanup files")
    fin = read(f"{HERE}/measurement/cleanup-final.txt")
    d.claim(S, "반복 전 정리 5회", f"{raw} cleanup-before-R*.txt 5개")
    after = fin[fin.index("real missing"):]
    real = {m[0]: [int(x) for x in m[1:]] for m in re.findall(r"^(\w+)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)$", after, re.M)}
    need(fin.rstrip().endswith("cleanup verified") and all(v[0] == 0 and v[3] == 0 and v[4] == 0 for v in real.values())
         and all(v[1] == v[2] for v in real.values()), "final cleanup: synthetic 0, real rows unchanged")
    d.claim(S, f"(사용자 {real['user'][2]}, 파티 {real['party'][2]}, 모집글 {real['post'][2]}, 리프레시 토큰 {real['refresh_token'][2]} 등, 사라진 행 0, 새 행 0",
            f"{raw} cleanup-final.txt 실제 행 수")
    d.claim(S, "가짜 행 0건", f"{raw} cleanup-*.txt cleanup verified")
    d.label(S, "10단계의 500 알림 포함", "단계 이름과 상태 코드")
    d.label(S, "발급 요청 401 확인", "상태 코드")

    S = "PAR 호출과 서버 로그"
    d.label(S, "예상 못 한 예외(500)", "상태 코드")
    used, srv = [], []
    for r in REPS:
        files = glob.glob(f"{HERE}/measurement/{r}-*.json")
        u = sum(json.load(open(f))["parCallsUsed"] for f in files)
        s = sum(json.load(open(f))["parCallsSkipped"] for f in files)
        c = IL[r]
        used.append(u)
        srv.append(c["par_created"])
        d.claim(S, f"| {r} | {u:,} | {s} | {c['par_created']} | {c['pool_timeout']} | {c['unexpected_exception']} | {c['oci_errors']} |",
                f"{raw} {r}-*.json parCallsUsed와 parCallsSkipped 합, {r}.app-log-counts.txt")
    d.claim(S, f"합: 시뮬레이션 {sum(used):,}, 서버 생성 {sum(srv):,}", "위 표의 합")
    d.claim(S, "500은 모두", f"{raw} unexpected-exception-types.txt")
    d.claim(S, f"커넥션 풀에서 {F.pool_conf[1]}초 안에", "application.yml Hikari connection-timeout")
    d.claim(S, "3회차는 풀 대기 초과와 500 모두 0건", "3회차 R*.app-log-counts.txt")

    S = "중단 규칙 판정"
    d.claim(S, f"{I.fail_stage()}단계 DB steal {rng0(I.res('10', 'st'))}%, 커넥션 풀 대기 초과 {pool}건", raw)
    d.claim(S, f"(2회차 idle {rng0(R2.res('3.5', 'id'))}%)", "2회차 analysis.md 3.5단계")
    d.claim(S, f"흔들림 {I.spread:.1f}%는 단계 한 칸({(10 / 8 - 1) * 100:.0f}%)", "계산")


# ---------- the artifact page ----------

def artifact_claims(d, F):
    B, R2, R3, I = F.B, F.R2, F.R3, F.I
    raw = "개선 3 원자료"
    pool = f"{min(F.pool)}~{max(F.pool)}"
    i10_st = I.res("10", "st")

    S = "병목 세 개를"
    d.claim(S, f"버티는 부하가 {I.med / B.med:.1f}배가 됨", f"{f2(I.med)} ÷ {f2(B.med)}")
    d.claim(S, "네 번 쟀음", "시점 4개")
    d.claim(S, "운영에서 5회 반복한", "반복 수")
    d.claim(S, f"<span>{f2(B.med)}</span> <span>→ {f2(I.med)}</span>", "중앙값")
    d.claim(S, f"<span>약 {F.b_rps}</span> <span>→ {F.i_rps}</span>", "중앙값 반복의 rps")
    d.claim(S, f"<span>{B.spread:.1f}%</span> <span>→ {I.spread:.1f}%</span>", "흔들림")
    d.claim(S, "막대 = 5회 반복 한계의 중앙값", "반복 수")
    d.claim(S, "p95 1초나 실패율 1%를 넘기 전", "measurement-protocol.md")
    S = "병목은 DB와"
    d.label(S, "개선 1과 2는", "개선 이름(개선 2)")
    d.claim(S, f"{I.fail_stage()}단계에서 DB 연결을 오래 쥐는 경로", raw)
    S = "같은 부하에서 DB VM"
    d.claim(S, "값은 3단계까지 간 반복 중 최댓값", "보고서 6절과 같은 계산")
    d.claim(S, f"3단계(초당 세션 3, 네 시점의 초당 흐름 {rng(F.flows3)})", "1회차 R3, 각 회차 결과 JSON 3단계")
    S = "개선 3 뒤: 8단계부터"
    d.claim(S, f"개선 3 뒤: {I.limit_stage()}단계부터 DB steal이 치솟음", f"{raw} analysis.md")
    d.claim(S, "띠는 5회의 최소에서 최대", "반복 수")
    d.claim(S, f"6단계에서 8단계로 갈 때 steal이 약 {F.jump}배로 뛰고, {I.fail_stage()}단계에서 API {len(F.common)}개가 함께 무너짐", raw)
    S = "네 시점 비교"
    d.claim(S, f"5회 중 {F.majority}회 이상 FAIL 단계에서", "measurement-protocol.md")
    d.label(S, "같은 R 번호라도", "반복 이름")
    S = "이렇게 쟀음"
    d.claim(S, f"운영 서버(앱 {F.vcpu} vCPU, 별도 클라우드의 DB VM)", "ADR 0003")
    d.claim(S, f"초당 세션 {F.steps} 계단, 단계마다 예열 120초와 유지 180초", "measurement-protocol.md")
    d.claim(S, "반복 5회, 중앙값 비교", "measurement-protocol.md")
    d.claim(S, "가짜 행 0건", f"{raw} cleanup")
    d.claim(S, f"처음 3회 측정은 단계가 성겨 흔들림 {F.v1[6]}%", "epic.md v2")
    d.claim(S, "5회로 늘린 규약", "measurement-protocol.md")
    S = "이 숫자의 한계"
    d.label(S, "규약에 7, 9단계가 없음", "규약에 없는 단계 이름")
    d.claim(S, f"개선 3의 +{(I.med / R3.med - 1) * 100:.0f}%는 단계 단위 값이고 실제 폭은 {R3.limit_stage()}~{R3.fail_stage()}과 {I.limit_stage()}~{I.fail_stage()} 사이", "결과 JSON")
    d.claim(S, f"앞의 두 시점 흔들림({round(B.spread)}%, {round(R2.spread)}%)", "흔들림")
    d.claim(S, "버퍼 풀 미스는 모든 측정에서 0%", "analysis.md")
    S = "남은 일"
    d.claim(S, f"{I.fail_stage()}단계 커넥션 풀 대기 초과 {pool}건", f"{raw} app-log-counts")
    d.label(S, "일시적 과부하를 503으로", "상태 코드")
    d.claim(S, f"풀 고갈이 500으로 나감(반복당 {min(F.err500)}~{max(F.err500)}건)", f"{raw} app-log-counts")
    d.claim(S, f"{I.limit_stage()}단계에서 여유가 가장 작음(p95 {rng(F.join8, str)}ms)", f"{raw} 결과 JSON")

    # Data arrays every chart and the comparison table are drawn from.
    S = "script P"
    rows = [("기준선", B.med, F.b_rps, B.stage[B.med_rep], [B.flow[r] for r in REPS], B.stages(), B.spread),
            ("개선 1 뒤", R2.med, R2.rps_near(f1), stage(R2.limit[R2.med_reps[0]]["rate"]), R2.flows, R2.stages(), R2.spread),
            ("개선 2 뒤", R3.med, R3.rps_near(f1), R3.limit_stage(), R3.flows, R3.stages(), R3.spread),
            ("개선 3 뒤", I.med, F.i_rps, I.limit_stage(), I.flows, I.stages(), I.spread)]
    for name, med, rps, st, reps, stages, spread in rows:
        d.claim(S, f"{{name:'{name}', med:{f2(med)}, rps:'{rps}', stage:'{st}', reps:[{','.join(f2(x) for x in reps)}], "
                   f"stages:'{stages}', spread:'{spread:.1f}%'", "보고서와 같은 출처(중앙값, rps, 반복별 한계, 흔들림)")
    d.claim(S, f"api:'채팅 연결 {B.counts[0]}/5, 채팅 전송 {B.counts[1]}/5, 가입 신청 {B.counts[2]}/5'", "1회차 result.md")
    d.claim(S, f"ev:'3단계 DB steal {round(B.steal3()[1])}%, 앱 CPU {round(max(B.app3()))}%'", "1회차 result.md 서버 자원")
    d.claim(S, f"fix:'채팅 DB 왕복 줄이기({F.pr[364]})', api:'채팅 연결, 가입 신청, 모집글 목록, 모집글 상세 각 4/5 등'", "2회차 결과 JSON")
    d.claim(S, f"ev:'3.5단계 steal {rng0(R2.res('3.5', 'st'))}%, idle {rng0(R2.res('3.5', 'id'))}%'", "2회차 analysis.md")
    d.claim(S, f"fix:'모집글 목록 두 단계 조회({F.pr[370]})', api:'채팅 연결 5/5, 채팅 전송 5/5'", "3회차 결과 JSON")
    d.claim(S, f"ev:'예약 작업 스레드 {F.threads[0]}개를 채팅이 같이 씀, {R3.fail_stage()}단계 DB idle {rng0(R3.res('8', 'id'))}%'", "3회차 intent.md, analysis.md")
    d.claim(S, f"fix:'채팅 채널 전용 실행기({F.pr[371]})', api:'같은 API {len(F.common)}개 각 5/5'", raw)
    d.claim(S, f"ev:'{I.fail_stage()}단계 풀 대기 초과 {pool}건, steal {rng0(i10_st)}%'", raw)
    S = "script FIX"
    d.claim(S, f"'개선 1: 채팅 DB 문 {F.sql[0]} → {F.sql[1]} ({F.pr[364]})'", "1회차 result.md 결과 요약")
    d.claim(S, f"'개선 2: 목록 두 단계 조회 ({F.pr[370]})','개선 3: 채팅 전용 실행기 ({F.pr[371]})'", "PR 번호")
    S = "script SAME"
    d.claim(S, "const SAME = [" + ",".join(f"['{n}',{f1(hi)},'{rng((lo, hi))}%, {k}회']" for n, (lo, hi), k in
                                           zip(("기준선", "개선 1 뒤", "개선 2 뒤", "개선 3 뒤"), F.st3, F.n3)) + "];",
            "보고서 6절 표와 같은 출처")
    S = "script ST"
    d.claim(S, "const ST = [" + ",".join(f"'{s}'" for s in STAGES) + "];", f"{raw} 단계")
    S = "script STEAL"
    d.claim(S, "const STEAL = [" + ",".join(f"[{f1(min(I.res(s, 'st')))},{f1(max(I.res(s, 'st')))}]" for s in STAGES) + "];", f"{raw} analysis.md")
    S = "script APP"
    d.claim(S, "const APP = [" + ",".join(f"[{f1(min(I.res(s, 'app')))},{f1(max(I.res(s, 'app')))}]" for s in STAGES) + "];", f"{raw} analysis.md")
    S = "script FLOW"
    d.claim(S, "const FLOW = [" + ",".join(f"'{rng(I.flows_at(s), f2)}'" for s in STAGES) + "];", f"{raw} 결과 JSON flowsPerSec")


# ---------- run ----------

def write(docs, out_path):
    lines = ["# 숫자 대조", "",
             "> `number_check.py` 가 만든 표. 숫자마다 무엇의 값인지(주장)를 정하고, 그 값을 출처에서 직접 계산하거나 출처의 정해진 절에서 앞뒤 말과 함께 읽어 와, 같은 앞뒤 말을 가진 문장이 문서의 정해진 절에 있는지 봄.",
             "> 개선 3 숫자의 출처는 이 태스크 `measurement/` 원자료(결과 JSON, `analysis.md`, 앱 로그 건수, 정리와 픽스처 출력). 앞 시점은 그 회차 `measurement/`, 원자료를 커밋하지 않은 1회차는 그 `result.md` 표, 로컬 실험과 규약 이력은 그 회차 `result.md`, `intent.md`, `epic.md` 의 정해진 절.",
             "> 문서의 숫자는 모두 통과한 주장이나 표기(단계 이름, 회차 이름, 날짜, 절 번호) 안에 있어야 함. 어느 쪽에도 없는 숫자는 \"주장 없음\"으로 실패.", ""]
    total = 0
    for d in docs:
        bad = [r for r in d.rows if r[3] == "불일치"]
        loose = d.unclaimed()
        covered = sum(len(r[4]) for r in d.rows if r[3] != "불일치")
        total += len(bad) + len(loose)
        lines += [f"## {d.name}", "",
                  f"- 숫자 {len(d.tokens)}개 중 {covered}개를 주장 {sum(1 for r in d.rows if r[3] == '일치')}건과 표기 {sum(1 for r in d.rows if r[3] == '표기')}건이 덮음. 불일치 {len(bad)}, 주장 없음 {len(loose)}",
                  "", "| 절 | 문서 문장 | 출처 | 결과 |", "|---|---|---|---|"]
        for sec, snip, src, status, _ in d.rows:
            lines.append(f"| {sec} | {snip.replace('|', chr(92) + '|')} | {src.replace('|', '/')} | {status} |")
        for sec, val, ctx in loose:
            lines.append(f"| {sec} | …{ctx.replace('|', '/')}… ({val}) | - | 주장 없음 |")
        lines.append("")
    open(out_path, "w", encoding="utf-8").write("\n".join(lines))
    return total


def main():
    try:
        F = Facts()
        report = Doc("보고서", read(REPORT), mask_md)
        report_claims(report, F)
        result = read(f"{HERE}/result.md")
        g3 = result.index("## 개선 3 효과 측정")
        g3_end = result.find("\n## ", g3 + 1)
        res = Doc("result.md 개선 3 절", result[g3:g3_end if g3_end > 0 else len(result)], mask_md)
        result_claims(res, F)
        art = Doc("아티팩트", read(sys.argv[1]), mask_html)
        artifact_claims(art, F)
    except SourceError as e:
        print(f"SOURCE CHECK FAILED: {e}")
        sys.exit(2)
    fails = write([report, res, art], f"{HERE}/number-check.md")
    for d in (report, res, art):
        for sec, snip, _, status, _ in d.rows:
            if status == "불일치":
                print(f"MISMATCH {d.name} [{sec}] expected: {snip}")
        for sec, val, ctx in d.unclaimed():
            print(f"UNCLAIMED {d.name} [{sec}] {val}: …{ctx}…")
    print(f"failures {fails}")
    sys.exit(1 if fails else 0)


main()
