"""Checks the analysis rules on small hand-made inputs. Run: python3 -m unittest test_analysis (from this folder)."""
import unittest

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
        self.assertEqual(pm.canonical_test(raw), (SPEC, "Given a / When b / Then c", "kotest"))

    def test_kotest_plugin_format_maps_to_the_same_key(self):
        raw = f"{SPEC}.{SPEC}/Given a -- When b -- Then c"
        spec, leaf, _ = pm.canonical_test(raw)
        self.assertEqual((spec, leaf), (SPEC, "Given a / When b / Then c"))

    def test_class_prefixed_format_seen_in_mutations_xml(self):
        raw = f"{SPEC}.[engine:kotest]/[spec:{SPEC}]/[test:Given a]/[test:Then c]"
        self.assertEqual(pm.canonical_test(raw), (SPEC, "Given a / Then c", "kotest"))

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
