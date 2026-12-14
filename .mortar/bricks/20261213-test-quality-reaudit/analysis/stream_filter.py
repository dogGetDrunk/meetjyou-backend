"""Reads a PIT run's verbose output as it streams, keeps only the lines the audit needs, and stops a package early.

PIT's verbose output was up to 1.1 GB per package in the previous brick (30 of its 33 GB on disk). The audit
reads only a few kinds of line from it, so only those are written (KEEP_PATTERNS, result lines cut to
RESULT_LINE_MAX characters; the full kill matrix comes from mutations.xml).

While the run goes, it counts mutation results: a "detected = <status>" line per mutant a worker finished,
and "Setting <n> unfinished runs to <status> state" when PIT gives up on a worker (timeouts, memory errors).
Control mutants (a removed Kotlin null-check call, which cannot change behaviour) are known from the
"Running mutation" line's description. Once EARLY_STOP_MIN results are in and a count passes twice its
limit (gate_rules.limit), it writes the reason and exits with EXIT_EARLY_STOP; the run script then stops
Gradle. The exact verdict is made at the end from mutations.xml (pit_summary.py).

Run: <pit output> | python3 -I stream_filter.py <kept log> <state json> <timeout pct> [--diagnostic]
"""
import json
import os
import re
import sys

# -I leaves the script's own folder off sys.path; the sibling modules live there.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gate_rules  # noqa: E402

EXIT_EARLY_STOP = 4
RESULT_LINE_MAX = 600
STATE_EVERY = 50

KEEP_PATTERNS = (
    "Description [testClass=",          # a test PIT skipped (check_skipped.py)
    "MEASUREMENT_",                     # measurement support lines (resets, failed tests, repeat)
    " detected = ",                     # one mutation result
    "unfinished runs to",               # results PIT set after a worker stopped
    "Minion exited abnormally",
    "Exit code was",
    "PIT >> SEVERE",
    "PIT >> WARNING",
    "Creating container for image",     # a Testcontainers container start (expected 0 with a shared server)
    "Created ",                         # "Created N mutation test units"
    "Completed in",
    "BUILD ",
    "FAILURE",
    "OutOfMemoryError",
    "Could not connect",
)

MUTANT_ID = re.compile(r"MutationIdentifier \[location=.*?mutator=[^\]]+\]")
RUNNING = re.compile(r"Running mutation MutationDetails \[id=(?P<id>MutationIdentifier \[.*?mutator=[^\]]+\]).*?description=(?P<desc>[^,]*)")
DETECTED = re.compile(r"Mutation (?P<id>MutationIdentifier \[.*?mutator=[^\]]+\]) detected = (?P<status>[A-Z_]+)")
UNFINISHED = re.compile(r"Setting (?P<n>\d+) unfinished runs to (?P<status>[A-Z_]+) state")
CONTROL_DESCRIPTION = "kotlin/jvm/internal/Intrinsics::checkNotNull"
# Spring logs these once per test (290,000 lines, about 90% of the kept log, for auth alone). The audit
# only needs the largest cache size a package reached, so a line is kept only when it sets a new maximum.
CACHE_STATS = re.compile(r"Spring test ApplicationContext cache statistics: \[[^\]]*?size = (?P<size>\d+), maxSize = (?P<max>\d+)")


class Counter:
    """Mutation results seen so far, and the reason to stop early if any."""

    def __init__(self, timeout_pct, diagnostic=False):
        self.timeout_pct = timeout_pct
        self.diagnostic = diagnostic
        self.status = {}
        self.control_ids = set()
        self.control_done = 0
        self.control_killed = 0
        self.stop_reason = None
        self.cache_size_max = None
        self.cache_max_size = None

    @property
    def processed(self):
        return sum(self.status.values())

    def cache_line_is_new_max(self, line):
        """Records a context cache statistics line; True when it sets a new largest cache size."""
        stats = CACHE_STATS.search(line)
        if not stats:
            return False
        size = int(stats["size"])
        self.cache_max_size = int(stats["max"])
        if self.cache_size_max is not None and size <= self.cache_size_max:
            return False
        self.cache_size_max = size
        return True

    def feed(self, line):
        running = RUNNING.search(line)
        if running and CONTROL_DESCRIPTION in running["desc"]:
            self.control_ids.add(running["id"])
        detected = DETECTED.search(line)
        if detected:
            self._count(detected["status"], 1)
            if detected["id"] in self.control_ids:
                self.control_done += 1
                if detected["status"] == "KILLED":
                    self.control_killed += 1
        unfinished = UNFINISHED.search(line)
        if unfinished:
            self._count(unfinished["status"], int(unfinished["n"]))
        if (detected or unfinished) and self.stop_reason is None and not self.diagnostic:
            self.stop_reason = self.early_stop_reason()

    def _count(self, status, n):
        self.status[status] = self.status.get(status, 0) + n

    def early_stop_reason(self):
        """A count past twice its limit once EARLY_STOP_MIN results are in, else None."""
        if self.processed < gate_rules.EARLY_STOP_MIN:
            return None
        checks = (
            ("control KILLED", self.control_killed, gate_rules.control_limit(self.control_done)),
            ("TIMED_OUT", self.status.get("TIMED_OUT", 0), gate_rules.timeout_limit(self.processed, self.timeout_pct)),
            ("MEMORY_ERROR", self.status.get("MEMORY_ERROR", 0), gate_rules.memory_limit(self.processed)),
        )
        for name, count, limit in checks:
            if count > gate_rules.EARLY_STOP_FACTOR * limit:
                return f"{name} {count} > {gate_rules.EARLY_STOP_FACTOR} x limit {limit:g} after {self.processed} results"
        return None

    def state(self):
        return {
            "processed": self.processed,
            "status": self.status,
            "control_done": self.control_done,
            "control_killed": self.control_killed,
            "stop_reason": self.stop_reason,
            "cache_size_max": self.cache_size_max,
            "cache_max_size": self.cache_max_size,
        }


def keep(line):
    return any(pattern in line for pattern in KEEP_PATTERNS)


def trimmed(line):
    if " detected = " in line and len(line) > RESULT_LINE_MAX:
        return f"{line[:RESULT_LINE_MAX]} ...\n"
    return line


def write_state(path, counter):
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(counter.state(), handle)


def run(stream, kept_path, state_path, counter):
    seen = 0
    with open(kept_path, "w", encoding="utf-8") as kept:
        for line in stream:
            if keep(line) or counter.cache_line_is_new_max(line):
                kept.write(trimmed(line))
            before = counter.processed
            counter.feed(line)
            if counter.processed != before:
                seen += 1
                if seen % STATE_EVERY == 0:
                    write_state(state_path, counter)
            if counter.stop_reason:
                kept.write(f"STREAM_FILTER_EARLY_STOP {counter.stop_reason}\n")
                break
    write_state(state_path, counter)
    return EXIT_EARLY_STOP if counter.stop_reason else 0


def main(argv):
    kept_path, state_path, timeout_pct = argv[1], argv[2], float(argv[3])
    counter = Counter(timeout_pct, diagnostic="--diagnostic" in argv[4:])
    stream = open(sys.stdin.fileno(), encoding="utf-8", errors="replace", closefd=False)
    return run(stream, kept_path, state_path, counter)


if __name__ == "__main__":
    sys.exit(main(sys.argv))
