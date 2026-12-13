"""Gate and early-stop limits, read from measurement.env so the scripts and the run share one set of values.

The values and their grounds are written up in gate-thresholds.md; measurement.env holds the same numbers in
a form the shell scripts can source. Both are part of the measurement fingerprint.
"""
import math
import os

ENV_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "measurement.env")


def _load_env(path):
    values = {}
    with open(path, encoding="utf-8") as handle:
        for raw in handle:
            line = raw.split("#", 1)[0].strip()
            if "=" in line:
                key, value = line.split("=", 1)
                values[key.strip()] = value.strip().strip('"')
    return values


_ENV = _load_env(ENV_FILE)
CONTROL_PCT = float(_ENV["CONTROL_PCT"])
CONTROL_FLOOR = float(_ENV["CONTROL_FLOOR"])
MEMORY_PCT = float(_ENV["MEMORY_PCT"])
MEMORY_FLOOR = float(_ENV["MEMORY_FLOOR"])
TIMEOUT_PCT_REHEARSAL = float(_ENV["TIMEOUT_PCT_REHEARSAL"])
TIMEOUT_PCT_MAIN = float(_ENV["TIMEOUT_PCT_MAIN"])
EARLY_STOP_MIN = int(_ENV["EARLY_STOP_MIN"])
EARLY_STOP_FACTOR = float(_ENV["EARLY_STOP_FACTOR"])


def control_limit(control_count):
    """Control mutants a package may report KILLED: max(CONTROL_FLOOR, CONTROL_PCT % of them)."""
    return max(CONTROL_FLOOR, control_count * CONTROL_PCT / 100)


def timeout_limit(mutant_count, pct):
    return mutant_count * pct / 100


def memory_limit(mutant_count):
    return max(MEMORY_FLOOR, mutant_count * MEMORY_PCT / 100)


def verdict(counts, timeout_pct):
    """Gate verdict for one finished package from its exact counts; returns the list of breaches."""
    total = counts["total"]
    breaches = []
    if counts["control_killed"] > control_limit(counts["control"]):
        breaches.append(f"control KILLED {counts['control_killed']} > {control_limit(counts['control']):g}")
    if counts["timed_out"] > timeout_limit(total, timeout_pct):
        breaches.append(f"TIMED_OUT {counts['timed_out']} > {timeout_limit(total, timeout_pct):g}")
    if counts["memory_error"] > memory_limit(total):
        breaches.append(f"MEMORY_ERROR {counts['memory_error']} > {memory_limit(total):g}")
    return breaches


