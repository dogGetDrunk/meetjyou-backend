#!/usr/bin/env python3
"""Tests ci-queue-skip.py against real Git histories and a local HTTP server as the GitHub API."""

import contextlib
import http.server
import importlib.util
import io
import json
import os
import pathlib
import re
import shutil
import subprocess
import tempfile
import threading
import time
import unittest
import urllib.parse
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "scripts" / "ci-queue-skip.py"
REPOSITORY = "owner/name"
CURRENT_RUN_ID = 900
PR_RUN_ID = 500

spec = importlib.util.spec_from_file_location("ci_queue_skip", SCRIPT)
queue_skip = importlib.util.module_from_spec(spec)
spec.loader.exec_module(queue_skip)


class FakeApi(http.server.ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self):
        super().__init__(("127.0.0.1", 0), FakeApiHandler)
        self.pr_runs, self.jobs, self.queue_runs = [], [], []
        self.override = {}
        self.requests = []

    @property
    def url(self):
        return f"http://127.0.0.1:{self.server_port}"


class FakeApiHandler(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        url = urllib.parse.urlparse(self.path)
        query = dict(urllib.parse.parse_qsl(url.query))
        api = self.server
        api.requests.append((url.path, query, self.headers.get("Authorization")))
        if url.path.endswith("/jobs"):
            kind, name, items = "jobs", "jobs", api.jobs
        elif query.get("event") == "pull_request":
            kind, name = "pr_runs", "workflow_runs"
            items = [run for run in api.pr_runs if run["head_sha"] == query["head_sha"]]
        else:
            kind, name, items = "queue_runs", "workflow_runs", api.queue_runs
            if "status" in query:
                items = [run for run in items if run["conclusion"] == query["status"]]
        if kind in api.override:
            code, body = api.override[kind]
            if callable(body):
                body = body()
        else:
            size, page = int(query["per_page"]), int(query["page"])
            batch = items[size * (page - 1) : size * page]
            code, body = 200, json.dumps({"total_count": len(items), name: batch}).encode()
        self.send_response(code)
        self.end_headers()
        with contextlib.suppress(OSError):
            self.wfile.write(body)


def pr_run(sha, run_id=PR_RUN_ID, conclusion="success", started="2026-12-01T00:00:00Z", **extra):
    status = "completed" if conclusion else "in_progress"
    return {"id": run_id, "event": "pull_request", "head_sha": sha, "status": status,
            "conclusion": conclusion, "run_attempt": 1, "run_started_at": started, **extra}


def queue_run(run_id, tree, conclusion="success", attempt=1):
    status = "completed" if conclusion else "in_progress"
    return {"id": run_id, "event": "merge_group", "status": status, "conclusion": conclusion,
            "run_attempt": attempt, "head_commit": {"tree_id": tree}}


def job(gradle="success", name=queue_skip.JOB_NAME):
    return {"name": name, "steps": [{"name": "Checkout", "conclusion": "success"},
                                    {"name": queue_skip.GRADLE_STEP_NAME, "conclusion": gradle}]}


class Repo:
    IDENTITY = ("-c", "user.name=CI Test", "-c", "user.email=ci@example.invalid",
                "-c", "commit.gpgsign=false", "-c", "core.hooksPath=/dev/null")

    def __init__(self, path):
        self.path = path

    def git(self, *args):
        return subprocess.run(["git", *self.IDENTITY, *args], cwd=self.path, check=True,
                              capture_output=True, text=True).stdout.strip()

    def write(self, path, text):
        target = self.path / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text)

    def commit(self, message):
        self.git("add", "-A")
        self.git("commit", "-q", "-m", message)

    def merge_pr(self, onto="main"):
        """Checks out the commit the merge queue would build for the branch pr."""
        self.git("checkout", "-q", "--detach", onto)
        self.git("merge", "-q", "--no-ff", "-m", "queue", "pr")


class QueueSkipTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        """Builds the starting repository once; every test works on its own copy."""
        cls.workspace = pathlib.Path(tempfile.mkdtemp())
        cls.addClassCleanup(shutil.rmtree, cls.workspace, ignore_errors=True)
        cls.template = cls.workspace / "template"
        cls.template.mkdir()
        repo = Repo(cls.template)
        repo.git("init", "-q", "-b", "main", "--template=")
        repo.write("src/A.kt", "base")
        repo.commit("base")
        repo.git("checkout", "-q", "-b", "pr")
        repo.write("src/A.kt", "change")
        repo.commit("change")
        repo.merge_pr()

    def setUp(self):
        path = self.workspace / self.id().rsplit(".", 1)[-1]
        shutil.copytree(self.template, path)
        self.repo = Repo(path)
        self.api = FakeApi()
        threading.Thread(target=self.api.serve_forever, args=(0.01,), daemon=True).start()
        self.addCleanup(self.api.server_close)
        self.addCleanup(self.api.shutdown)
        self.describe_passed_pr()

    def enqueue(self, onto="main"):
        self.repo.merge_pr(onto)
        self.describe_passed_pr()

    def describe_passed_pr(self):
        """The API state of a PR that passed, seen from the queue run of the checked-out commit."""
        self.pr_head, self.tree = self.repo.git("rev-parse", "pr", "HEAD^{tree}").split()
        self.api.pr_runs = [pr_run(self.pr_head)]
        self.api.jobs = [job()]
        self.api.queue_runs = [queue_run(CURRENT_RUN_ID, self.tree, None),
                               queue_run(901, "0" * 40, None), queue_run(800, "1" * 40, "failure")]

    def environment(self, **changes):
        values = {"GITHUB_API_URL": self.api.url, "GITHUB_REPOSITORY": REPOSITORY,
                  "GITHUB_TOKEN": "secret-token", "GITHUB_RUN_ID": str(CURRENT_RUN_ID),
                  "GITHUB_RUN_ATTEMPT": "1", "no_proxy": "127.0.0.1", **changes}
        return {**os.environ, **values}

    def run_script(self, *args, **changes):
        result = subprocess.run(["python3", str(SCRIPT), *args], cwd=self.repo.path, text=True,
                                capture_output=True, env=self.environment(**changes))
        self.assertEqual((0, ""), (result.returncode, result.stderr))
        self.assertRegex(result.stdout, r"\A(true|false) [^\n]+\n\Z")
        return result.stdout.strip()

    def assert_full(self, reason, *args, **changes):
        line = self.run_script(*(args or ("HEAD",)), **changes)
        self.assertRegex(line, f"^false .*{reason}")

    def test_skips_content_that_passed_in_the_pr(self):
        self.assertRegex(self.run_script("HEAD"), rf"^true .*\b{PR_RUN_ID}\b")
        self.assertEqual({"Bearer secret-token"}, {auth for _, _, auth in self.api.requests})
        self.assertEqual({f"/repos/{REPOSITORY}/actions/workflows/ci.yml/runs",
                          f"/repos/{REPOSITORY}/actions/runs/{PR_RUN_ID}/jobs"},
                         {path for path, _, _ in self.api.requests})

    def test_full_check_when_main_moved_after_the_pr_check(self):
        self.repo.git("checkout", "-q", "main")
        self.repo.write("src/B.kt", "main moved")
        self.repo.commit("main moved")
        self.enqueue()
        self.assert_full("does not contain")

    def test_full_check_behind_another_queued_pr(self):
        self.repo.git("checkout", "-q", "-b", "other", "main")
        self.repo.write("src/B.kt", "other")
        self.repo.commit("other")
        self.repo.git("checkout", "-q", "--detach", "main")
        self.repo.git("merge", "-q", "--no-ff", "-m", "queue other", "other")
        self.enqueue(onto="HEAD")
        self.assert_full("does not contain")

    def test_full_check_when_the_queue_commit_has_other_content(self):
        self.repo.write("src/B.kt", "extra")
        self.repo.git("add", "-A")
        self.repo.git("commit", "-q", "--amend", "--no-edit")
        self.assert_full("differs")

    def test_full_check_when_the_pr_changes_the_check(self):
        for path in (".github/workflows/ci.yml", ".github/x", "scripts/ci-queue-skip.py"):
            with self.subTest(path=path):
                self.repo.git("checkout", "-q", "-B", "pr", self.pr_head)
                self.repo.write(path, "changed")
                self.repo.commit("change the check")
                self.enqueue()
                self.assert_full("changes the check itself")
        self.assertEqual([], self.api.requests)

    def test_full_check_when_a_workflow_is_moved_away(self):
        self.repo.git("checkout", "-q", "main")
        self.repo.write(".github/workflows/a.yml", "workflow")
        self.repo.commit("workflow")
        self.repo.git("checkout", "-q", "-B", "pr")
        self.repo.git("mv", ".github/workflows/a.yml", "a.yml")
        self.repo.commit("move")
        self.enqueue()
        self.assert_full("changes the check itself")

    def test_full_check_on_bad_arguments_and_commits(self):
        for args in (("HEAD", "HEAD"), ("no-such-ref",), ("--all",), ("",)):
            with self.subTest(args=args):
                self.assert_full("", *args)
        self.assertRegex(self.run_script(), "^false ")
        self.assert_full("1 known parents", "pr")
        self.assert_full("0 known parents", "main")

    def test_full_check_without_history_or_repository(self):
        shallow = self.repo.path / "shallow"
        self.repo.git("clone", "-q", "--depth", "2", f"file://{self.repo.path}", str(shallow))
        self.repo = Repo(shallow)
        self.assertRegex(self.run_script("HEAD"), "^false ")
        shutil.rmtree(shallow / ".git")
        self.assert_full("git rev-parse failed", GIT_CEILING_DIRECTORIES=str(shallow.parent))

    def test_full_check_when_a_git_lookup_fails(self):
        real = subprocess.run
        for command in ("rev-parse", "rev-list", "merge-base", "diff"):
            def fail(argv, command=command, **options):
                if argv[1] == command:
                    return subprocess.CompletedProcess(argv, 128, b"", b"")
                return real(argv, **options)

            with self.subTest(command=command), mock.patch.object(subprocess, "run", fail):
                self.assertIn(f"git {command} failed", self.run_in_process())

    def test_full_check_without_a_pr_run(self):
        self.api.pr_runs = []
        self.assert_full("no PR run")

    def test_the_latest_pr_run_decides(self):
        old, new = "2026-12-01T00:00:00Z", "2026-12-02T00:00:00Z"
        for conclusion in ("failure", "cancelled", None):
            with self.subTest(conclusion=conclusion):
                self.api.pr_runs = [pr_run(self.pr_head, 501, conclusion, new),
                                    pr_run(self.pr_head, 500, "success", old)]
                self.assert_full("501 is not a success")
        # An older run that was re-run later is the latest one.
        self.api.pr_runs = [pr_run(self.pr_head, 501, "success", old),
                            pr_run(self.pr_head, 500, "failure", new)]
        self.assert_full("500 is not a success")
        self.api.pr_runs = [pr_run(self.pr_head, 501, "success", new),
                            pr_run(self.pr_head, 500, "failure", old)]
        self.assertRegex(self.run_script("HEAD"), r"^true .*\b501\b")

    def test_full_check_when_the_gradle_step_did_not_pass(self):
        for jobs in ([job("skipped")], [job("failure")], [job(None)], [job(name="other")], []):
            with self.subTest(jobs=jobs):
                self.api.jobs = jobs
                self.assert_full("Gradle step")

    def test_full_check_when_the_same_content_was_not_a_clean_success_in_the_queue(self):
        for conclusion, attempt in (("failure", 1), ("timed_out", 1), ("cancelled", 1),
                                    (None, 1), ("success", 2)):
            with self.subTest(conclusion=conclusion, attempt=attempt):
                self.api.queue_runs = [queue_run(700, self.tree, conclusion, attempt)]
                self.assert_full("queue run 700")
        self.api.queue_runs = [queue_run(700, self.tree)]
        self.assertRegex(self.run_script("HEAD"), "^true ")

    def test_finds_an_old_queue_failure_behind_a_long_history(self):
        newer = [queue_run(1000 + i, "2" * 40) for i in range(1100)]
        failures = [queue_run(3000 + i, "3" * 40, "failure") for i in range(100)]
        self.api.queue_runs = newer + failures
        self.assertRegex(self.run_script("HEAD"), "^true ")
        self.api.queue_runs.append(queue_run(700, self.tree, "failure"))
        self.assert_full("queue run 700")

    def test_full_check_on_a_rerun_of_the_queue_run(self):
        self.assert_full("re-run", GITHUB_RUN_ATTEMPT="2")
        self.assertEqual([], self.api.requests)

    def test_full_check_without_an_environment_value(self):
        for name in ("GITHUB_API_URL", "GITHUB_REPOSITORY", "GITHUB_TOKEN", "GITHUB_RUN_ID",
                     "GITHUB_RUN_ATTEMPT"):
            with self.subTest(name=name):
                self.assert_full(f"{name} is not set", **{name: ""})

    def test_full_check_when_an_api_answer_is_unusable(self):
        too_many = json.dumps({"total_count": 1001, "workflow_runs": [], "jobs": []}).encode()
        incomplete = json.dumps({"total_count": 1, "workflow_runs": [], "jobs": []}).encode()
        incomplete_items = json.dumps(
            {"total_count": 1, "workflow_runs": [{"id": 1}], "jobs": [{"id": 1}]}).encode()
        answers = [(500, b"{}"), (403, b"{}"), (200, b""), (200, b"<html>"), (200, b"[]"),
                   (200, b"null"), (200, b"{}"), (200, b"\xff"), (200, too_many),
                   (200, incomplete), (200, incomplete_items)]
        for kind in ("pr_runs", "jobs", "queue_runs"):
            for answer in answers:
                with self.subTest(kind=kind, answer=answer):
                    self.api.override = {kind: answer}
                    self.assertRegex(self.run_in_process(), "^false ")

    def test_full_check_when_a_pr_run_has_no_start_time(self):
        self.api.pr_runs.append(pr_run(self.pr_head, 501, None, None))
        self.assert_full("run_started_at")

    def test_full_check_when_the_api_is_down_or_silent(self):
        self.assert_full("", GITHUB_API_URL="http://127.0.0.1:1")
        for kind in ("pr_runs", "jobs", "queue_runs"):
            self.api.override = {kind: (200, lambda: time.sleep(1) or b"{}")}
            with self.subTest(kind=kind), \
                    mock.patch.object(queue_skip, "REQUEST_TIMEOUT_SECONDS", 0.2):
                self.assertRegex(self.run_in_process(), "(?i)^false .*timed out")

    def run_in_process(self):
        previous = os.getcwd()
        output = io.StringIO()
        os.chdir(self.repo.path)
        try:
            with mock.patch.dict(os.environ, self.environment()), \
                    contextlib.redirect_stdout(output):
                queue_skip.main(["HEAD"])
        finally:
            os.chdir(previous)
        return output.getvalue().strip()


class WorkflowContractTest(unittest.TestCase):
    """The script finds the PR's result by these names and relies on PRs into main only."""

    def setUp(self):
        self.workflow = (ROOT / ".github/workflows" / queue_skip.WORKFLOW_FILE).read_text()

    def test_job_and_gradle_step_names(self):
        self.assertIn(f"\n  {queue_skip.JOB_NAME}:\n", self.workflow)
        step = re.search(rf"- name: {re.escape(queue_skip.GRADLE_STEP_NAME)}\n(.*?)(?=\n      - |\Z)",
                         self.workflow, re.S)
        self.assertIsNotNone(step)
        self.assertIn("run: ./gradlew build dockerTest", step.group(1))

    def test_pr_runs_only_for_main(self):
        trigger = re.search(r"\n  pull_request:\n((?:    .*\n)+)", self.workflow)
        self.assertIsNotNone(trigger)
        self.assertEqual("    branches:\n      - main\n", trigger.group(1))


if __name__ == "__main__":
    unittest.main()
