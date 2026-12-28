#!/usr/bin/env python3
"""Tells the merge queue run whether its content already passed the full check in a PR run.

Usage: python3 scripts/ci-queue-skip.py <queue commit>

Prints exactly one line, "true <evidence>" or "false <reason>", and always exits 0. Any doubt
(git failure, API failure, unexpected answer) is "false", so CI falls back to the full check.

A PR run checks the merge of the PR head and main as of that moment. main only moves forward, so
when the PR head already contains the queue commit's first parent it also contains that older
main, and the PR run checked exactly the PR head's content. This needs ci.yml to run for PRs into
main only.
"""

import json
import os
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

WORKFLOW_FILE = "ci.yml"
JOB_NAME = "build-and-test"
# A docs-only PR run succeeds without this step, so the step itself has to be a success.
GRADLE_STEP_NAME = "Build & Test + preference seed consistency test"

WORKFLOW_DIR = b".github/"
VERDICT_SCRIPT = b"scripts/ci-queue-skip.py"

REQUEST_TIMEOUT_SECONDS = 10
PAGE_SIZE = 100
# The API never returns more results than this for one query, whatever total_count says.
MAX_RESULTS = 1000
# Queried one by one: reading all queue runs would pass MAX_RESULTS some day and never skip again.
UNSUCCESSFUL_STATUSES = ("failure", "timed_out", "cancelled", "startup_failure")


class FullCheck(Exception):
    """The content is not known to have passed; the message says why."""


def git(*args, allowed_codes=(0,)):
    result = subprocess.run(["git", *args], capture_output=True, check=False)
    if result.returncode not in allowed_codes:
        raise FullCheck(f"git {args[0]} failed with exit code {result.returncode}")
    return result


def resolve(revision):
    result = git("rev-parse", "--verify", "--quiet", "--end-of-options", revision)
    return result.stdout.decode().strip()


def field(item, name, expected_type):
    value = item.get(name) if isinstance(item, dict) else None
    if type(value) is not expected_type:
        raise FullCheck(f"unexpected API answer: no usable {name}")
    return value


def env(name):
    value = os.environ.get(name, "")
    if not value:
        raise FullCheck(f"{name} is not set")
    return value


def fetch(path, query):
    url = f"{env('GITHUB_API_URL')}/repos/{env('GITHUB_REPOSITORY')}/actions/{path}"
    request = urllib.request.Request(
        f"{url}?{urllib.parse.urlencode(query)}",
        headers={
            "Accept": "application/vnd.github+json",
            "Authorization": f"Bearer {env('GITHUB_TOKEN')}",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=REQUEST_TIMEOUT_SECONDS) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        with error:
            raise FullCheck(f"the API answered {error.code} for {path}") from error


def fetch_all(path, query, list_name):
    items = []
    page = 1
    while True:
        answer = fetch(path, {**query, "per_page": PAGE_SIZE, "page": page})
        total = field(answer, "total_count", int)
        if total > MAX_RESULTS:
            raise FullCheck(f"too many results to read all {list_name}")
        batch = field(answer, list_name, list)
        items.extend(batch)
        if len(items) >= total:
            return items
        if not batch:
            raise FullCheck(f"incomplete list of {list_name}")
        page += 1


def verify_same_content(commit):
    """Checks everything git alone can answer; returns the PR head and the commit's tree."""
    sha = resolve(f"{commit}^{{commit}}")
    parents = git("rev-list", "--parents", "-n", "1", sha).stdout.decode().split()[1:]
    if len(parents) != 2:
        raise FullCheck(f"the queue commit has {len(parents)} known parents, not 2")
    base, pr_head = parents

    ancestry = git("merge-base", "--is-ancestor", base, pr_head, allowed_codes=(0, 1))
    if ancestry.returncode != 0:
        raise FullCheck("the PR branch does not contain the commit it is merged onto")
    tree = resolve(f"{sha}^{{tree}}")
    if tree != resolve(f"{pr_head}^{{tree}}"):
        raise FullCheck("the queue commit's content differs from the PR head")

    changed = git("diff", "--no-renames", "--name-only", "-z", base, pr_head, "--").stdout
    for path in changed.split(b"\0"):
        if path.startswith(WORKFLOW_DIR) or path == VERDICT_SCRIPT:
            raise FullCheck(f"the PR changes the check itself: {path.decode(errors='replace')}")
    return pr_head, tree


def find_passed_pr_run(pr_head):
    runs = fetch_all(
        f"workflows/{WORKFLOW_FILE}/runs",
        {"event": "pull_request", "head_sha": pr_head},
        "workflow_runs",
    )
    if not runs:
        raise FullCheck("no PR run for the PR head")
    for run in runs:
        if field(run, "event", str) != "pull_request" or field(run, "head_sha", str) != pr_head:
            raise FullCheck("unexpected API answer: a run of another commit or event")

    # run_started_at is the start of the latest attempt, so a re-run of an older run counts as newer.
    latest = max(runs, key=lambda run: (field(run, "run_started_at", str), field(run, "id", int)))
    run_id = field(latest, "id", int)
    if field(latest, "status", str) != "completed" or latest.get("conclusion") != "success":
        raise FullCheck(f"the latest PR run {run_id} is not a success")
    return run_id


def verify_gradle_step(run_id):
    for job in fetch_all(f"runs/{run_id}/jobs", {"filter": "latest"}, "jobs"):
        if field(job, "name", str) != JOB_NAME:
            continue
        for step in field(job, "steps", list):
            if field(step, "name", str) == GRADLE_STEP_NAME and step.get("conclusion") == "success":
                return
    raise FullCheck(f"the Gradle step did not run successfully in PR run {run_id}")


def verify_no_unsuccessful_queue_run(tree, current_run_id):
    """A failure of the same content in the queue outweighs the PR's success."""
    path = f"workflows/{WORKFLOW_FILE}/runs"
    query = {"event": "merge_group"}
    # The newest runs also show the ones in progress and re-runs that ended as a success.
    newest = fetch(path, {**query, "per_page": PAGE_SIZE, "page": 1})
    field(newest, "total_count", int)
    runs = list(field(newest, "workflow_runs", list))
    for status in UNSUCCESSFUL_STATUSES:
        runs.extend(fetch_all(path, {**query, "status": status}, "workflow_runs"))

    for run in runs:
        run_id = field(run, "id", int)
        if field(run, "event", str) != "merge_group":
            raise FullCheck("unexpected API answer: a run of another event")
        status = field(run, "status", str)
        attempt = field(run, "run_attempt", int)
        run_tree = field(field(run, "head_commit", dict), "tree_id", str)
        if run_id == current_run_id or run_tree != tree:
            continue
        if status != "completed" or run.get("conclusion") != "success" or attempt != 1:
            raise FullCheck(f"queue run {run_id} of the same content is not a clean success")


def judge(args):
    if len(args) != 1:
        raise FullCheck("expected exactly one argument, the queue commit")
    pr_head, tree = verify_same_content(args[0])
    current_run_id = int(env("GITHUB_RUN_ID"))
    # A re-run keeps its run id, so the failed attempt before it would go unnoticed.
    if env("GITHUB_RUN_ATTEMPT") != "1":
        raise FullCheck("this queue run is a re-run")
    run_id = find_passed_pr_run(pr_head)
    verify_gradle_step(run_id)
    verify_no_unsuccessful_queue_run(tree, current_run_id)
    return f"PR run {run_id} passed the full check on the same content (tree {tree})"


def main(args):
    try:
        line = f"true {judge(args)}"
    except FullCheck as reason:
        line = f"false {reason}"
    except Exception as error:  # Whatever went wrong, the answer is the full check.
        line = f"false {type(error).__name__}: {error}"
    print(" ".join(line.split()).encode("ascii", "replace").decode())


if __name__ == "__main__":
    main(sys.argv[1:])
