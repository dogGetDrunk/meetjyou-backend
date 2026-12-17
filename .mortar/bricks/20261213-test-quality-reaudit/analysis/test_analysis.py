"""Checks the analysis rules on small hand-made inputs. Run: python3 -m unittest test_analysis (from this folder)."""
import os
import unittest

import check_skipped as cs
import pit_matrix as pm

SPEC = "com.dogGetDrunk.meetjyou.party.PartyServiceTest"


def mutant(key, killing=(), succeeding=(), status=None, mutator="NegateConditionalsMutator",
           method="join", source_set="test", cls="com.dogGetDrunk.meetjyou.party.PartyService"):
    if status is None:
        status = "KILLED" if killing else ("SURVIVED" if succeeding else "NO_COVERAGE")
    return {
        "cls": cls, "method": method, "desc": "()V", "line": key, "mutator": mutator,
        "indexes": str(key), "description": "negated conditional", "status": status, "file": "PartyService.kt",
        "killing": [f"[engine:kotest]/[spec:{SPEC}]/[test:{t}]" for t in killing],
        "succeeding": [f"[engine:kotest]/[spec:{SPEC}]/[test:{t}]" for t in succeeding],
        "sourceSet": source_set,
    }


def key(leaf):
    return pm.test_key(SPEC, leaf)


class CanonicalTestTest(unittest.TestCase):
    def test_junit_platform_format_keeps_full_kotest_path(self):
        raw = f"[engine:kotest]/[spec:{SPEC}]/[test:Given a]/[test:When b]/[test:Then c]"
        self.assertEqual(pm.canonical_test(raw), (SPEC, "Given a › When b › Then c", "kotest"))

    def test_kotest_plugin_format_maps_to_the_same_key(self):
        raw = f"{SPEC}.{SPEC}/Given a -- When b -- Then c"
        spec, leaf, _ = pm.canonical_test(raw)
        self.assertEqual((spec, leaf), (SPEC, "Given a › When b › Then c"))

    def test_class_prefixed_format_seen_in_mutations_xml(self):
        raw = f"{SPEC}.[engine:kotest]/[spec:{SPEC}]/[test:Given a]/[test:Then c]"
        self.assertEqual(pm.canonical_test(raw), (SPEC, "Given a › Then c", "kotest"))

    def test_junit_jupiter_method(self):
        raw = "[engine:junit-jupiter]/[class:a.B]/[method:works()]"
        self.assertEqual(pm.canonical_test(raw), ("a.B", "works()", "junit-jupiter"))


class ClassifyTestsTest(unittest.TestCase):
    def setUp(self):
        mutants = [
            mutant(1, killing=["unique", "big"]),
            mutant(2, killing=["unique"]),            # only "unique" kills it
            mutant(3, killing=["big", "sub"]),
            mutant(4, killing=["big"]),               # "sub" kills a proper subset of "big"
            mutant(5, killing=["g1", "g2", "g3"]),    # an equal-set group of three
            mutant(6, succeeding=["nokill"]),         # covered, never killed
        ]
        self.merged = pm.merge_mutants([mutants])
        all_tests = [key(t) for t in ["unique", "big", "sub", "g1", "g2", "g3", "nokill", "idle"]]
        all_tests.append(pm.test_key("com.dogGetDrunk.meetjyou.convention.ConventionTest", "rule"))
        self.category, self.stats, self.groups = pm.classify_tests(self.merged, all_tests)

    def test_unique_kill_makes_a_test_useful(self):
        self.assertEqual(self.category[key("unique")], "unique")

    def test_proper_subset_is_redundant(self):
        self.assertEqual(self.category[key("sub")], "redundant_subset")

    def test_equal_set_group_keeps_one_representative(self):
        self.assertEqual(self.category[key("g1")], "equal_group_representative")
        self.assertEqual(self.category[key("g2")], "redundant_equal")
        self.assertEqual(self.category[key("g3")], "redundant_equal")
        self.assertEqual(self.groups, [[key("g1"), key("g2"), key("g3")]])

    def test_covered_without_kill(self):
        self.assertEqual(self.category[key("nokill")], "no_kill")

    def test_test_without_coverage_is_counted_apart(self):
        self.assertEqual(self.category[key("idle")], "no_coverage")

    def test_convention_test_is_out_of_scope(self):
        conv = pm.test_key("com.dogGetDrunk.meetjyou.convention.ConventionTest", "rule")
        self.assertEqual(self.category[conv], "out_of_scope")

    def test_meaningless_set(self):
        meaningless = sorted(t for t, c in self.category.items() if c in pm.MEANINGLESS)
        self.assertEqual(meaningless, sorted([key("sub"), key("g2"), key("g3"), key("nokill")]))


class MergeAcrossSourceSetsTest(unittest.TestCase):
    def test_unique_in_one_run_becomes_redundant_after_merge(self):
        test_run = [mutant(1, killing=["a"])]
        docker_run = [mutant(1, killing=["b"], source_set="dockerTest"), mutant(2, killing=["b"], source_set="dockerTest")]
        alone, _, _ = pm.classify_tests(pm.merge_mutants([test_run]), [key("a")])
        merged, _, _ = pm.classify_tests(pm.merge_mutants([test_run, docker_run]), [key("a"), key("b")])
        self.assertEqual(alone[key("a")], "unique")
        self.assertEqual(merged[key("a")], "redundant_subset")

    def test_killed_in_any_run_counts_as_killed(self):
        merged = pm.merge_mutants([[mutant(1, succeeding=["a"])], [mutant(1, killing=["b"], source_set="dockerTest")]])
        self.assertEqual(next(iter(merged.values()))["status"], "KILLED")


class NoiseAndSurvivorTest(unittest.TestCase):
    def test_generated_data_class_method_is_noise(self):
        self.assertTrue(pm.is_noise(mutant(1, method="component2")))
        self.assertTrue(pm.is_noise(dict(mutant(1), description="removed call to kotlin/jvm/internal/Intrinsics::checkNotNull")))
        self.assertFalse(pm.is_noise(mutant(1, method="join")))

    def test_survivor_kinds(self):
        self.assertEqual(pm.survivor_kind(mutant(1, succeeding=["a"], mutator="ConditionalsBoundaryMutator")), "edge")
        self.assertEqual(pm.survivor_kind(mutant(1, succeeding=["a"], mutator="NullReturnValsMutator")), "assert")
        self.assertEqual(pm.survivor_kind(mutant(1, succeeding=["a"], mutator="MathMutator")), "arith")
        self.assertEqual(pm.survivor_kind(mutant(1)), "no_coverage")
        self.assertIsNone(pm.survivor_kind(mutant(1, killing=["a"])))

    def test_pseudo_tested_method_has_only_surviving_covered_mutants(self):
        merged = pm.merge_mutants([[
            mutant(1, succeeding=["a"], method="silent"), mutant(2, succeeding=["a"], method="silent"),
            mutant(3, succeeding=["a"], method="checked"), mutant(4, killing=["a"], method="checked"),
        ]])
        self.assertEqual([m["method"] for m in pm.pseudo_tested_methods(merged)], ["silent"])

    def test_package_score_excludes_noise_and_reports_both_rates(self):
        merged = pm.merge_mutants([[
            mutant(1, killing=["a"]), mutant(2, status="TIMED_OUT"), mutant(3, succeeding=["a"]),
            mutant(4, succeeding=["a"], method="component1"),
        ]])
        score = pm.package_scores(merged)["party"]
        self.assertEqual((score["total"], score["noise"]), (3, 1))
        self.assertEqual((score["strict"], score["detected_rate"]), (round(1 / 3, 4), round(2 / 3, 4)))


if __name__ == "__main__":
    unittest.main()


class SmellRulesTest(unittest.TestCase):
    """One positive and one negative case per smell rule (spec REQ-005)."""

    def smells_of(self, leaf_body, helpers=frozenset()):
        import smells
        return smells.leaf_smells(leaf_body, smells.strip_strings_and_comments(leaf_body), helpers)

    def test_assertion_free(self):
        self.assertIn("assertion_free", self.smells_of("sut.run()"))
        self.assertNotIn("assertion_free", self.smells_of("sut.run() shouldBe 1"))

    def test_assertion_delegated_to_a_helper_is_not_assertion_free(self):
        self.assertNotIn("assertion_free", self.smells_of("rejects256(kind)", frozenset({"rejects256"})))

    def test_empty_test(self):
        self.assertIn("empty_test", self.smells_of("  // later\n"))
        self.assertNotIn("empty_test", self.smells_of("x shouldBe 1"))

    def test_sleepy_test(self):
        self.assertIn("sleepy_test", self.smells_of("Thread.sleep(300)\nx shouldBe 1"))
        self.assertNotIn("sleepy_test", self.smells_of("eventually(1.seconds) { x shouldBe 1 }"))

    def test_conditional_logic(self):
        self.assertIn("conditional_logic", self.smells_of("for (p in paths) { p shouldBe 1 }"))
        self.assertNotIn("conditional_logic", self.smells_of('`when`("a") { x shouldBe 1 }'))

    def test_exception_handling_is_catch_only(self):
        self.assertIn("exception_handling", self.smells_of("try { run() } catch (e: Exception) { fail() }"))
        self.assertNotIn("exception_handling", self.smells_of("try { x shouldBe 1 } finally { reset() }"))

    def test_redundant_print(self):
        self.assertIn("redundant_print", self.smells_of('println(x)\nx shouldBe 1'))
        self.assertNotIn("redundant_print", self.smells_of('x shouldBe "println"'))

    def test_duplicate_assert(self):
        self.assertIn("duplicate_assert", self.smells_of("count() shouldBe 1L\nrun()\ncount() shouldBe 1L"))
        self.assertNotIn("duplicate_assert", self.smells_of("verify(exactly = 1) {\n a()\n}\nverify(exactly = 1) {\n b()\n}"))

    def test_sensitive_equality(self):
        self.assertIn("sensitive_equality", self.smells_of('path.toString() shouldBe "nickname"'))
        self.assertNotIn("sensitive_equality", self.smells_of('path.name shouldBe "nickname"'))

    def test_string_absence_check(self):
        self.assertIn("string_absence_check", self.smells_of('json.contains("itinStartAfterNow") shouldBe false'))
        self.assertNotIn("string_absence_check", self.smells_of('keys shouldContain "id"'))

    def test_real_clock(self):
        self.assertIn("real_clock", self.smells_of("val t = Instant.now()\nt shouldBe t"))
        self.assertNotIn("real_clock", self.smells_of("val t = clock.instant()\nt shouldBe t"))

    def test_leaf_extraction_takes_innermost_kotest_calls_and_junit_methods(self):
        import smells
        code = 'class A : BehaviorSpec({\n given("g") {\n  `when`("w") {\n   then("t1") { 1 shouldBe 1 }\n   then("t2") { 2 shouldBe 2 }\n  }\n }\n})\nclass B {\n @Test\n fun works() { assertTrue(true) }\n}\n'
        self.assertEqual([leaf[0] for leaf in smells.extract_leaves(code)], ["t1", "t2", "works"])


class GradleMatchTest(unittest.TestCase):
    def test_gradle_leaf_without_matrix_entry_becomes_a_no_coverage_key(self):
        matrix = {pm.test_key(SPEC, "a › b › ok")}
        gradle = [(SPEC, "Then: ok"), (SPEC, "Then: ok"), (SPEC, "Then: idle")]
        keys = pm.all_test_keys(gradle, matrix)
        self.assertEqual(len(keys), 3)
        self.assertIn(pm.test_key(SPEC, "a › b › ok"), keys)


class ContainerTest(unittest.TestCase):
    def test_container_path_is_dropped_when_its_leaf_is_present(self):
        merged = {"m1": {"killing": {"S::a", "S::a › b"}, "covering": {"S::a", "S::a › b", "S::c"}}}
        self.assertEqual(pm.drop_containers(merged), ["S::a"])
        self.assertEqual(merged["m1"]["killing"], {"S::a › b"})
        self.assertEqual(merged["m1"]["covering"], {"S::a › b", "S::c"})


import build_report as br


class ReportRenderTest(unittest.TestCase):
    CTX = {"a": {"b": 0.1234, "n": 7}, "rows": [{"x": 3}]}

    def test_placeholders_take_values_from_data(self):
        out = br.render_md("n={{a.n}} p={{pct:a.b}} x={{rows.0.x}}", self.CTX)
        self.assertEqual(out, "n=7 p=12.3% x=3")

    def test_missing_value_fails_instead_of_printing_a_guess(self):
        with self.assertRaises(KeyError):
            br.render_md("{{a.missing}}", self.CTX)

    def test_table_converts_to_html_with_escaped_pipes(self):
        md = br.md_table(["h1", "h2"], [["a|b", "`c`"]])
        html_out = br.md_to_html(md)
        self.assertIn('data-label="h1">a|b</td>', html_out)
        self.assertIn("<code>c</code>", html_out)
        # Each cell names its column, so the narrow-screen layout can show a row as "column: value" lines.
        self.assertIn('data-label="h2"><code>c</code>', html_out)

    def test_template_has_no_unknown_table_or_line_reference(self):
        import re
        with open(os.path.join(os.path.dirname(__file__), "report_template.md"), encoding="utf-8") as f:
            text = f.read()
        for name in re.findall(r"\{\{table:(\w+)\}\}", text):
            self.assertIn(name, br.TABLES)
        self.assertIsNone(re.search(r"\.(kt|kts|md|yml|py):\d", text))

    def test_precision_counts_only_the_confirming_verdict_and_flags_low_rules(self):
        ctx = {
            "pit": {"merged": {"categories": {"counts": {"no_kill": 9}}}}, "summary": {"edge": 0},
            "smells": {"counts": {"sleepy_test": 4}},
            "samples": {"groups": {"no_kill": [{"id": "a"}, {"id": "b"}],
                                   "smell:sleepy_test": [{"id": "c"}, {"id": "d"}]}},
            "judgments": {"no_kill": {"a": {"verdict": "useless"}, "b": {"verdict": "operator_gap"}},
                          "smell:sleepy_test": {"c": {"verdict": "smell"}, "d": {"verdict": "smell"}}},
        }
        rows = {r[0]: r for r in br.precision_rows(ctx)}
        self.assertEqual(rows["no_kill"][2:6], (9, 2, 1, 0.5))
        self.assertEqual(rows["smell:sleepy_test"][2:6], (4, 2, 2, 1.0))
        table = br.table_precision(ctx)
        self.assertIn("신뢰 낮음", br.table_precision(dict(ctx, judgments=dict(
            ctx["judgments"], no_kill={"a": {"verdict": "operator_gap"}, "b": {"verdict": "operator_gap"}}))))
        self.assertNotIn("신뢰 낮음", table)


class EncodingTest(unittest.TestCase):
    def test_percent_encoded_names_are_decoded(self):
        raw = "[engine:kotest]/[spec:a.S]/[test:H1%3A x %2Fauth]/[test:y]"
        self.assertEqual(pm.canonical_test(raw)[1], "H1: x /auth › y")

    def test_removed_condition_survivor_is_a_branch_miss(self):
        m = {"status": "SURVIVED", "mutator": "RemoveConditionalMutator_EQUAL_ELSE"}
        self.assertEqual(pm.survivor_kind(m), "edge")


class SkippedTestGuardTest(unittest.TestCase):
    """The line format of a PIT skip in a verbose run, with a coverage line for the same test that must not count.

    The previous brick's fixture was a .log file, which the repository ignores, so it was never committed; this
    one is rebuilt from the format check_skipped.SKIP_LINE matches and is checked against a real run in the
    rehearsal."""

    FIXTURE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures", "pit-skip-verbose.txt")

    def read_fixture(self):
        with open(self.FIXTURE, encoding="utf-8") as handle:
            return handle.readlines()

    def test_real_pit_line_yields_the_skipped_leaf_and_ignores_coverage_lines(self):
        skipped = cs.skipped_tests(self.read_fixture())
        self.assertEqual(skipped, [(
            "com.dogGetDrunk.meetjyou.version.ZzProbeFailingTest",
            "[engine:kotest]/[spec:com.dogGetDrunk.meetjyou.version.ZzProbeFailingTest]"
            "/[test:probe]/[test:always]/[test:fails]",
        )])

    def test_test_off_the_allowlist_is_disallowed(self):
        self.assertEqual(len(cs.disallowed(cs.skipped_tests(self.read_fixture()))), 1)

    def test_allowlisted_class_passes(self):
        line = ("PIT >> INFO : MINION : PIT >> SEVERE : Description [testClass="
                "com.dogGetDrunk.meetjyou.post.PostIdempotencyIntegrationTest, name=[engine:kotest]/[test:x]]")
        self.assertEqual(cs.disallowed(cs.skipped_tests([line])), [])


class FlakyCorrectionAndIdentityTest(unittest.TestCase):
    APPLE = "com.dogGetDrunk.meetjyou.auth.social.apple.AppleInvalidClaimsLoginIntegrationTest"

    def test_mutant_killed_only_by_a_flaky_class_counts_as_survived(self):
        merged = {
            "a": dict(mutant(1), status="KILLED", killing={f"{self.APPLE}::x"}),
            "b": dict(mutant(2), status="KILLED", killing={f"{self.APPLE}::x", key("Then ok")}),
        }
        corrected = pm.corrected_for_flaky(merged, [self.APPLE])
        self.assertEqual((corrected["a"]["status"], corrected["b"]["status"]), ("SURVIVED", "KILLED"))
        self.assertEqual(merged["a"]["status"], "KILLED")

    def test_matrix_test_without_a_gradle_leaf_is_unmapped(self):
        gradle = [(SPEC, "Then ok")]
        self.assertEqual(pm.unmapped_matrix_keys(gradle, {key("Then ok"), key("Then ghost")}), [key("Then ghost")])

    def test_gradle_leaf_skipped_by_pit_is_counted_as_skipped_not_no_coverage(self):
        gradle = [(SPEC, "Then ok"), (SPEC, "Then red"), (SPEC, "Then idle")]
        matrix_keys = {key("Then ok")}
        category = {k: "no_coverage" for k in pm.all_test_keys(gradle, matrix_keys)}
        category[key("Then ok")] = "unique"
        skipped = [(SPEC, f"[engine:kotest]/[spec:{SPEC}]/[test:Given a]/[test:Then red]")]
        pm.mark_skipped(category, matrix_keys, skipped)
        breakdown = pm.leftover_breakdown(category, matrix_keys)
        self.assertEqual(breakdown, {"total": 2, "skipped": 1, "no_coverage": 1})


import gzip
import io
import json
import re
import tempfile

import gate_rules
import pit_summary
import stream_filter as sf

MUT = ("MutationIdentifier [location=Location [clazz=com.dogGetDrunk.meetjyou.version.AppVersionService, "
       "method=check, methodDesc=()V], indexes=[{i}], mutator=org.pitest.mutationtest.engine.gregor.mutators.VoidMethodCallMutator]")


def running(i, control):
    desc = "removed call to kotlin/jvm/internal/Intrinsics::checkNotNullParameter" if control else "removed call to foo"
    return (f"stderr  : 오후 2:21:21 PIT >> FINE : Running mutation MutationDetails [id={MUT.format(i=i)}, "
            f"filename=A.kt, block=[1], lineNumber=3, description={desc}, testsInOrder=[x]]\n")


def detected(i, status):
    return f"stderr  : 오후 2:21:21 PIT >> FINE : Mutation {MUT.format(i=i)} detected = {status} by [t]\n"


class StreamFilterTest(unittest.TestCase):
    """Result line parser and the early-stop rule (spec REQ-007: 100 results, twice the limit)."""

    def feed(self, lines, timeout_pct=5.0, diagnostic=False):
        counter = sf.Counter(timeout_pct, diagnostic)
        for line in lines:
            counter.feed(line)
        return counter

    def test_detected_and_unfinished_lines_are_counted_and_control_is_known_by_description(self):
        c = self.feed([running(1, True), detected(1, "KILLED"), running(2, False), detected(2, "SURVIVED"),
                       "PIT >> FINE : Setting 3 unfinished runs to TIMED_OUT state\n"])
        self.assertEqual(c.processed, 5)
        self.assertEqual(c.status, {"KILLED": 1, "SURVIVED": 1, "TIMED_OUT": 3})
        self.assertEqual((c.control_done, c.control_killed), (1, 1))

    def control_run(self, survived, killed):
        lines = []
        for i in range(survived):
            lines += [running(i, True), detected(i, "SURVIVED")]
        for i in range(survived, survived + killed):
            lines += [running(i, True), detected(i, "KILLED")]
        return lines

    def test_no_early_stop_below_the_minimum_results(self):
        # 99 results: 2 x limit max(1, 0.99) = 2, three killed controls would pass it, but too few results yet
        c = self.feed(self.control_run(96, 3))
        self.assertEqual(c.processed, 99)
        self.assertIsNone(c.stop_reason)

    def test_early_stop_at_the_minimum_when_twice_the_limit_is_passed(self):
        c = self.feed(self.control_run(97, 3))
        self.assertEqual(c.processed, 100)
        self.assertIn("control KILLED 3", c.stop_reason)

    def test_exactly_twice_the_limit_does_not_stop(self):
        c = self.feed(self.control_run(98, 2))
        self.assertIsNone(c.stop_reason)

    def test_timeouts_use_the_given_rate(self):
        # 100 survived then 11 timeouts: 111 results, 2 x 5 % = 11.1 allows 11, 2 x 2.5 % = 5.55 does not
        lines = [detected(i, "SURVIVED") for i in range(100)]
        lines.append("PIT >> FINE : Setting 11 unfinished runs to TIMED_OUT state\n")
        self.assertIsNone(self.feed(lines, timeout_pct=5.0).stop_reason)
        self.assertIn("TIMED_OUT 11", self.feed(lines, timeout_pct=2.5).stop_reason)

    def test_diagnostic_run_never_stops(self):
        self.assertIsNone(self.feed(self.control_run(90, 30), diagnostic=True).stop_reason)

    def test_only_listed_lines_are_kept_and_long_results_are_cut(self):
        self.assertTrue(sf.keep("오후 2:19:22 PIT >> FINE : MINION : MEASUREMENT_H2_RESET_ACTIVE\n"))
        self.assertTrue(sf.keep("PIT >> SEVERE : Description [testClass=a.B, name=x]\n"))
        self.assertTrue(sf.keep("INFO tc.testcontainers/ryuk:0.12.0 -- Creating container for image: x\n"))
        self.assertFalse(sf.keep("FINE : MINION : \tat org.apache.catalina.core.ApplicationFilterChain.internalDoFilter\n"))
        self.assertFalse(sf.keep("FINE : Gathering coverage for test Description [testClass=a.B]\n"[:30]))
        long_line = detected(1, "KILLED").rstrip("\n") + "x" * 2000 + "\n"
        self.assertLessEqual(len(sf.trimmed(long_line)), sf.RESULT_LINE_MAX + 10)

    def test_run_writes_state_and_returns_the_stop_code(self):
        with tempfile.TemporaryDirectory() as d:
            kept, state = os.path.join(d, "k.log"), os.path.join(d, "s.json")
            code = sf.run(io.StringIO("".join(self.control_run(97, 3))), kept, state, sf.Counter(5.0))
            self.assertEqual(code, sf.EXIT_EARLY_STOP)
            with open(state, encoding="utf-8") as f:
                self.assertEqual(json.load(f)["control_killed"], 3)

    def test_cache_statistics_line_is_kept_only_at_a_new_largest_size(self):
        def stats(size, hits):
            return ("PIT >> FINE : MINION : DEBUG org.springframework.test.context.cache : Spring test "
                    f"ApplicationContext cache statistics: [DefaultContextCache@1 size = {size}, maxSize = 32, "
                    f"parentContextCount = 0, hitCount = {hits}, missCount = 1, failureCount = 0]\n")
        sizes = [1, 1, 2, 2, 1, 2, 3, 3]
        with tempfile.TemporaryDirectory() as d:
            kept, state = os.path.join(d, "k.log"), os.path.join(d, "s.json")
            sf.run(io.StringIO("".join(stats(s, i) for i, s in enumerate(sizes))), kept, state, sf.Counter(5.0))
            with open(kept, encoding="utf-8") as f:
                kept_sizes = [int(re.search(r"size = (\d+)", line)[1]) for line in f]
            with open(state, encoding="utf-8") as f:
                saved = json.load(f)
        self.assertEqual(kept_sizes, [1, 2, 3])
        self.assertEqual((saved["cache_size_max"], saved["cache_max_size"]), (3, 32))


class GateRulesTest(unittest.TestCase):
    """Limits from measurement.env at their boundaries (spec REQ-006)."""

    def counts(self, total=1000, control=200, control_killed=0, timed_out=0, memory_error=0):
        return {"total": total, "control": control, "control_killed": control_killed,
                "timed_out": timed_out, "memory_error": memory_error}

    def test_control_limit_has_a_floor_of_one_and_one_percent_above_it(self):
        self.assertEqual(gate_rules.control_limit(50), 1)
        self.assertEqual(gate_rules.control_limit(300), 3)
        self.assertEqual(gate_rules.verdict(self.counts(control=300, control_killed=3), 5), [])
        self.assertEqual(len(gate_rules.verdict(self.counts(control=300, control_killed=4), 5)), 1)

    def test_timeout_limit_just_below_equal_and_above(self):
        self.assertEqual(gate_rules.verdict(self.counts(timed_out=49), 5), [])
        self.assertEqual(gate_rules.verdict(self.counts(timed_out=50), 5), [])
        self.assertEqual(len(gate_rules.verdict(self.counts(timed_out=51), 5)), 1)
        self.assertEqual(len(gate_rules.verdict(self.counts(timed_out=26), 2.5)), 1)

    def test_memory_error_floor_of_two_for_small_packages(self):
        self.assertEqual(gate_rules.verdict(self.counts(total=40, memory_error=2), 5), [])
        self.assertEqual(len(gate_rules.verdict(self.counts(total=40, memory_error=3), 5)), 1)
        self.assertEqual(gate_rules.verdict(self.counts(total=1000, memory_error=10), 5), [])


MUTATIONS_XML = """<?xml version="1.0" encoding="UTF-8"?>
<mutations partial="true">
<mutation detected='true' status='KILLED' numberOfTestsRun='2'><sourceFile>A.kt</sourceFile><mutatedClass>com.dogGetDrunk.meetjyou.version.A</mutatedClass><mutatedMethod>check</mutatedMethod><methodDescription>()V</methodDescription><lineNumber>3</lineNumber><mutator>org.pitest.mutationtest.engine.gregor.mutators.VoidMethodCallMutator</mutator><indexes><index>4</index></indexes><blocks><block>1</block></blocks><killingTests>[engine:kotest]/[spec:com.dogGetDrunk.meetjyou.version.ATest]/[test:a]</killingTests><succeedingTests>[engine:kotest]/[spec:com.dogGetDrunk.meetjyou.version.ATest]/[test:b]</succeedingTests><description>removed call to kotlin/jvm/internal/Intrinsics::checkNotNullParameter</description></mutation>
<mutation detected='true' status='TIMED_OUT' numberOfTestsRun='1'><sourceFile>A.kt</sourceFile><mutatedClass>com.dogGetDrunk.meetjyou.version.A</mutatedClass><mutatedMethod>check</mutatedMethod><methodDescription>()V</methodDescription><lineNumber>4</lineNumber><mutator>org.pitest.mutationtest.engine.gregor.mutators.MathMutator</mutator><indexes><index>9</index></indexes><blocks><block>1</block></blocks><killingTests/><succeedingTests/><description>Replaced integer addition</description></mutation>
</mutations>
"""


class PitSummaryTest(unittest.TestCase):
    """Matrix extraction and counts from a fixed mutations.xml (spec REQ-008)."""

    def write_report(self, d, text):
        with open(os.path.join(d, "mutations.xml"), "w", encoding="utf-8") as f:
            f.write(text)

    def test_matrix_and_counts_from_a_closed_report(self):
        with tempfile.TemporaryDirectory() as d:
            self.write_report(d, MUTATIONS_XML)
            mutants, summary = pit_summary.summarize(d, 5.0, False)
            self.assertEqual(summary["counts"]["total"], 2)
            self.assertEqual(summary["counts"]["control_killed"], 1)
            self.assertEqual(summary["counts"]["timed_out"], 1)
            self.assertEqual(mutants[0]["killing"], ["[engine:kotest]/[spec:com.dogGetDrunk.meetjyou.version.ATest]/[test:a]"])
            matrix = os.path.join(d, "m.json.gz")
            code = pit_summary.main(["x", d, matrix, os.path.join(d, "s.json"), "5"])
            self.assertEqual(code, pit_summary.EXIT_BREACH)   # 1 timeout of 2 mutants is over 5 %
            loaded = pm.load_matrix(matrix, "test")
            self.assertEqual(loaded[0]["sourceSet"], "test")
            self.assertEqual(pm.mutant_id(loaded[0]), pm.mutant_id(pm.parse_mutations(MUTATIONS_XML, "test")[0]))

    def test_unclosed_report_is_unfinished(self):
        with tempfile.TemporaryDirectory() as d:
            self.write_report(d, MUTATIONS_XML.replace("</mutations>", ""))
            code = pit_summary.main(["x", d, os.path.join(d, "m.json.gz"), os.path.join(d, "s.json"), "5"])
            self.assertEqual(code, pit_summary.EXIT_UNFINISHED)

    def test_diagnostic_breach_still_exits_zero(self):
        with tempfile.TemporaryDirectory() as d:
            self.write_report(d, MUTATIONS_XML)
            code = pit_summary.main(["x", d, os.path.join(d, "m.json.gz"), os.path.join(d, "s.json"), "5", "--diagnostic"])
            self.assertEqual(code, 0)


JUNIT_XML = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="s" tests="3" failures="2" errors="0">
<testcase name="ok" classname="com.dogGetDrunk.meetjyou.version.ATest"/>
<testcase name="flaky" classname="com.dogGetDrunk.meetjyou.auth.social.apple.AppleInvalidClaimsLoginIntegrationTest"><failure message="x"/></testcase>
<testcase name="bad" classname="com.dogGetDrunk.meetjyou.version.ATest"><failure message="y"/></testcase>
</testsuite>
"""


class KoverFailureCheckTest(unittest.TestCase):
    """A Kover run's failures against the allowlist (spec REQ-005: one inside, one outside, fixed XML)."""

    def test_allowlisted_failure_passes_and_other_failure_is_disallowed(self):
        with tempfile.TemporaryDirectory() as d:
            with open(os.path.join(d, "TEST-x.xml"), "w", encoding="utf-8") as f:
                f.write(JUNIT_XML)
            failed = cs.failed_tests(d)
            self.assertEqual(len(failed), 2)
            self.assertEqual(cs.disallowed(failed), [("com.dogGetDrunk.meetjyou.version.ATest", "bad")])
            self.assertEqual(cs.main_junit(d), 1)
