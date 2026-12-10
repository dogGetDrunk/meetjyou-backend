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
        self.assertIn("<td>a|b</td>", html_out)
        self.assertIn("<code>c</code>", html_out)

    def test_template_has_no_unknown_table_or_line_reference(self):
        import re
        with open(os.path.join(os.path.dirname(__file__), "report_template.md"), encoding="utf-8") as f:
            text = f.read()
        for name in re.findall(r"\{\{table:(\w+)\}\}", text):
            self.assertIn(name, br.TABLES)
        self.assertIsNone(re.search(r"\.(kt|kts|md|yml|py):\d", text))


class EncodingTest(unittest.TestCase):
    def test_percent_encoded_names_are_decoded(self):
        raw = "[engine:kotest]/[spec:a.S]/[test:H1%3A x %2Fauth]/[test:y]"
        self.assertEqual(pm.canonical_test(raw)[1], "H1: x /auth › y")

    def test_removed_condition_survivor_is_a_branch_miss(self):
        m = {"status": "SURVIVED", "mutator": "RemoveConditionalMutator_EQUAL_ELSE"}
        self.assertEqual(pm.survivor_kind(m), "edge")


class SkippedTestGuardTest(unittest.TestCase):
    """The PIT log line format comes from a real verbose run with a deliberately failing probe test."""

    FIXTURE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures", "pit-skip-verbose.log")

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
