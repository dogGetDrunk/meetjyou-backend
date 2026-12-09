"""Per-stage resource averages (hold window) and key API p95 for a production measurement round.

Usage: python3 analyze.py <result-dir> R1 [R2 ...]
"""
import glob
import json
import os
import sys
from datetime import datetime, timedelta, timezone

KST = timezone(timedelta(hours=9))
KEY_APIS = ["STOMP SEND echo", "STOMP CONNECT", "POST /parties/{uuid}/join-requests", "GET /posts",
            "WS open /ws-chat", "GET /chat/rooms/{uuid}/messages"]


def vmstat_rows(path):
    rows = []
    header = None
    for line in open(path, errors="replace"):
        parts = line.split()
        if parts and parts[0] == "r":
            header = parts
            continue
        if header is None or len(parts) < len(header) or not parts[0].isdigit():
            continue
        tz = timezone.utc if header[-1] == "UTC" else KST
        ts = datetime.strptime(f"{parts[-2]} {parts[-1]}", "%Y-%m-%d %H:%M:%S").replace(tzinfo=tz)
        rows.append((ts, dict(zip(header[:-1], map(int, parts[:len(header) - 1])))))
    return rows[1:]  # first row is the since-boot average


def status_rows(path):
    rows = []
    for line in open(path):
        parts = line.split()
        if len(parts) < 2:
            continue
        ts = datetime.strptime(parts[0], "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)
        vals = dict(p.split("=") for p in parts[1:] if "=" in p)
        rows.append((ts, vals))
    return rows


def avg(rows, start, end, key):
    vals = [r[key] for ts, r in rows if start <= ts <= end]
    return sum(vals) / len(vals) if vals else float("nan")


def bp_miss(rows, start, end):
    inside = [(ts, v) for ts, v in rows if start <= ts <= end and "Innodb_buffer_pool_reads" in v]
    if len(inside) < 2:
        return float("nan")
    a, b = inside[0][1], inside[-1][1]
    reads = int(b["Innodb_buffer_pool_reads"]) - int(a["Innodb_buffer_pool_reads"])
    reqs = int(b["Innodb_buffer_pool_read_requests"]) - int(a["Innodb_buffer_pool_read_requests"])
    return 100.0 * reads / reqs if reqs else float("nan")


def main():
    result_dir = sys.argv[1]
    for rep in sys.argv[2:]:
        db = vmstat_rows(os.path.join(result_dir, f"{rep}.db.vmstat.txt"))
        app = vmstat_rows(os.path.join(result_dir, f"{rep}.app.vmstat.txt"))
        status = status_rows(os.path.join(result_dir, f"{rep}.db.status.txt"))
        stages = []
        for path in glob.glob(os.path.join(result_dir, f"{rep}-*.json")):
            stages.append(json.load(open(path)))
        stages.sort(key=lambda s: s["rate"])
        print(f"## {rep}")
        print("| stage | verdict | flows/s | rps | DB st | DB id | DB us+sy | DB si | app us+sy | app st | BP miss % |")
        print("|---|---|---|---|---|---|---|---|---|---|---|")
        for s in stages:
            start = datetime.fromisoformat(s["startedAt"].replace("Z", "+00:00")) + timedelta(seconds=s["warmupSec"])
            end = start + timedelta(seconds=s["holdSec"])
            print(f"| {s['rate']:g} | {s['verdict']} | {s['flowsPerSec']:.2f} | {s['requestsPerSec']:.2f} | "
                  f"{avg(db, start, end, 'st'):.1f} | {avg(db, start, end, 'id'):.1f} | "
                  f"{avg(db, start, end, 'us') + avg(db, start, end, 'sy'):.1f} | {avg(db, start, end, 'si'):.0f} | "
                  f"{avg(app, start, end, 'us') + avg(app, start, end, 'sy'):.1f} | {avg(app, start, end, 'st'):.1f} | "
                  f"{bp_miss(status, start, end):.3f} |")
        print()
        print("| stage | " + " | ".join(KEY_APIS) + " |")
        print("|---|" + "---|" * len(KEY_APIS))
        for s in stages:
            by_name = {a["name"]: a for a in s["judgements"]}
            cells = []
            for name in KEY_APIS:
                a = by_name.get(name)
                if not a or a.get("samples", 0) == 0:
                    cells.append("-")
                    continue
                mark = "" if a["state"] == "PASS" else f" {a['state']}"
                cells.append(f"{a.get('p95Millis')}/{a.get('failurePercent', 0):.1f}%{mark}")
            print(f"| {s['rate']:g} | " + " | ".join(cells) + " |")
        print()


if __name__ == "__main__":
    main()
