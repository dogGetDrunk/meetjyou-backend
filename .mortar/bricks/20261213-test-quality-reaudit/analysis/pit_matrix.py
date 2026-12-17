"""Reads PIT mutations.xml files (full mutation matrix) and classifies mutants and tests.

Run: python3 -I pit_matrix.py <out.json> <gradle test-results dir> <sourceSet>="<glob of matrix .json.gz>" [...]
     [--skipped="<glob of check_skipped.py JSON>"] [--flaky=<JSON list of flaky test classes>]
Standard library only, so it runs on any machine with Python 3 (run from this folder).
"""
import gzip
import json
import os
import re
import sys
import xml.etree.ElementTree as ET
from urllib.parse import unquote
from collections import Counter, defaultdict

# PIT statuses. Only KILLED names a killing test reliably; the others are counted, not attributed.
DETECTED_STATUSES = {"KILLED", "TIMED_OUT", "MEMORY_ERROR", "RUN_ERROR"}

# Mutators of PIT's DEFAULTS group, grouped by what a survivor says about the tests.
# PIT 1.30 DEFAULTS mutate conditions with RemoveConditional (EQUAL_ELSE, ORDER_ELSE: the condition is forced
# false) instead of NegateConditionals; a survivor of either means a branch no test checks.
EDGE_MUTATORS = {"ConditionalsBoundaryMutator", "NegateConditionalsMutator", "RemoveConditionalMutator_EQUAL_ELSE",
                 "RemoveConditionalMutator_ORDER_ELSE", "RemoveConditionalMutator_EQUAL_IF",
                 "RemoveConditionalMutator_ORDER_IF"}
ASSERT_MUTATORS = {
    "BooleanFalseReturnValsMutator", "BooleanTrueReturnValsMutator", "EmptyObjectReturnValsMutator",
    "NullReturnValsMutator", "PrimitiveReturnsMutator", "VoidMethodCallMutator",
}
ARITH_MUTATORS = {"MathMutator", "IncrementsMutator", "InvertNegsMutator"}

# Compiler-generated code: a mutant here is noise, not a test gap. Kept as data so the report can print it.
NOISE_METHOD_PATTERNS = [r"^component\d+$", r"^copy(\$default)?$", r"^equals$", r"^hashCode$", r"^toString$"]
NOISE_DESCRIPTION_PATTERNS = [r"kotlin/jvm/internal/Intrinsics"]

# Tests that check files, conventions or SQL rather than running mutable Kotlin code.
OUT_OF_SCOPE_PACKAGES = ["com.dogGetDrunk.meetjyou.convention."]
OUT_OF_SCOPE_CLASSES = [
    "com.dogGetDrunk.meetjyou.config.ManagementPortBindingTest",
    "com.dogGetDrunk.meetjyou.deploy.DeployWorkflowSecretsTest",
    "com.dogGetDrunk.meetjyou.deploy.WriteDotenvDockerTest",
]
OUT_OF_SCOPE_CLASS_NAME_PATTERN = r"Migration\w*DockerTest$"

PACKAGE_ROOT = "com.dogGetDrunk.meetjyou."

# test and dockerTest mutate the same main code, so a mutant either of them kills is judged on the combined
# matrix; gatlingTest mutates the Gatling tooling and stands alone (spec REQ-004).
COMBINED_SOURCE_SETS = ("test", "dockerTest")

# Tests shown to fail at random. A mutant only they killed may be a chance failure, so the corrected score
# counts it as survived (spec REQ-007). The repeat runs add any further flaky class through --flaky.
DEFAULT_FLAKY_CLASSES = ["com.dogGetDrunk.meetjyou.auth.social.apple.AppleInvalidClaimsLoginIntegrationTest"]


def short_mutator(fqcn):
    return fqcn.rsplit(".", 1)[-1]


def mutant_id(m):
    return "|".join([m["cls"], m["method"], m["desc"], str(m["line"]), m["mutator"], m["indexes"]])


def is_noise(m):
    if any(re.search(p, m["method"]) for p in NOISE_METHOD_PATTERNS):
        return True
    return any(re.search(p, m["description"]) for p in NOISE_DESCRIPTION_PATTERNS)


# Joins the levels of a nested test name; test names themselves contain " / " (decoded "%2F").
PATH_SEP = " › "
_JUNIT_PART = re.compile(r"\[(\w[\w-]*):([^\]]*)\]")


def canonical_test(raw):
    """Returns (spec class, leaf path, engine). Accepts both PIT name formats seen in practice."""
    # The JUnit platform id form percent-encodes "/" and ":" inside names; Gradle reports them decoded.
    raw = raw.strip()
    if "[engine:" in raw:
        raw = raw[raw.index("[engine:"):]
        parts = _JUNIT_PART.findall(raw)
        engine = parts[0][1]
        spec = next((v for k, v in parts if k in ("spec", "class")), "")
        leaf = [unquote(v) for k, v in parts if k in ("test", "method", "nested-class", "test-template")]
        return spec, PATH_SEP.join(leaf), engine
    head, sep, path = raw.partition("/")
    spec = head
    half = len(head) // 2
    if len(head) % 2 == 1 and head[:half] == head[half + 1:]:
        spec = head[:half]
    leaf = PATH_SEP.join(p.strip() for p in path.split(" -- ")) if sep else ""
    return spec, leaf, "kotest-plugin"


def test_key(spec, leaf):
    return f"{spec}::{leaf}"


def split_tests(text):
    return [t for t in (text or "").split("|") if t.strip()]


def parse_mutations(xml_text, source_set):
    root = ET.fromstring(xml_text)
    out = []
    for el in root.findall("mutation"):
        out.append({
            "cls": el.findtext("mutatedClass"),
            "method": el.findtext("mutatedMethod"),
            "desc": el.findtext("methodDescription") or "",
            "line": int(el.findtext("lineNumber") or 0),
            "mutator": short_mutator(el.findtext("mutator") or ""),
            "indexes": ",".join(i.text for i in el.iter("index")),
            "description": el.findtext("description") or "",
            "status": el.get("status"),
            "file": el.findtext("sourceFile"),
            "killing": split_tests(el.findtext("killingTests")),
            "succeeding": split_tests(el.findtext("succeedingTests")),
            "sourceSet": source_set,
        })
    return out


def package_of(cls):
    rest = cls[len(PACKAGE_ROOT):] if cls.startswith(PACKAGE_ROOT) else cls
    return rest.split(".", 1)[0] if "." in rest else "(root)"


def is_out_of_scope(spec):
    if any(spec.startswith(p) for p in OUT_OF_SCOPE_PACKAGES):
        return True
    if spec in OUT_OF_SCOPE_CLASSES:
        return True
    return re.search(OUT_OF_SCOPE_CLASS_NAME_PATTERN, spec) is not None


_STATUS_RANK = ["KILLED", "TIMED_OUT", "MEMORY_ERROR", "RUN_ERROR", "SURVIVED", "NO_COVERAGE", "NON_VIABLE"]


def _better_status(a, b):
    ra = _STATUS_RANK.index(a) if a in _STATUS_RANK else len(_STATUS_RANK)
    rb = _STATUS_RANK.index(b) if b in _STATUS_RANK else len(_STATUS_RANK)
    return a if ra <= rb else b


def merge_mutants(mutant_lists):
    """Merges the runs of several source sets by mutant identity. A mutant is killed if any run killed it."""
    merged = {}
    for mutants in mutant_lists:
        for m in mutants:
            key = mutant_id(m)
            killing = {test_key(*canonical_test(t)[:2]) for t in m["killing"]}
            covering = killing | {test_key(*canonical_test(t)[:2]) for t in m["succeeding"]}
            if key not in merged:
                merged[key] = dict(m, killing=set(), covering=set(), sourceSets=set())
            cur = merged[key]
            cur["status"] = _better_status(cur["status"], m["status"])
            cur["killing"] |= killing
            cur["covering"] |= covering
            cur["sourceSets"].add(m["sourceSet"])
    return merged


def drop_containers(merged):
    """Kotest reports a failing container next to its failing leaves, so a container path shows up as a
    test of its own. A key that is a path prefix of another key in the same spec is a container: drop it,
    its leaves already carry the result. Returns the dropped keys."""
    keys = {k for m in merged.values() for k in m["covering"]}
    containers = {k for k in keys if any(o.startswith(f"{k}{PATH_SEP}") for o in keys)}
    for m in merged.values():
        m["killing"] -= containers
        m["covering"] -= containers
    return sorted(containers)


def _per_test_sets(merged):
    covered, killed, killers = defaultdict(set), defaultdict(set), {}
    for key, m in merged.items():
        if is_noise(m):
            continue
        for t in m["covering"]:
            covered[t].add(key)
        for t in m["killing"]:
            killed[t].add(key)
        killers[key] = m["killing"]
    return covered, killed, killers


def _is_proper_subset_of_other(t, killed, killers):
    mine = killed[t]
    rarest = min(mine, key=lambda k: len(killers[k]))
    return any(u != t and mine < killed[u] for u in killers[rarest])


def subsumers(t, killed, killers):
    """Tests whose killed set strictly contains t's."""
    mine = killed[t]
    rarest = min(mine, key=lambda k: len(killers[k]))
    return sorted(u for u in killers[rarest] if u != t and mine < killed[u])


def subset_context(category, merged, layer_of_class):
    """For each proper-subset test: is a subsumer in the same layer, the same spec, and one example.
    Context only; the category itself follows the spec definition."""
    _, killed, killers = _per_test_sets(merged)
    out = {}
    for t, c in category.items():
        if c != "redundant_subset":
            continue
        subs = subsumers(t, killed, killers)
        spec = t.split("::", 1)[0]
        layer = layer_of_class.get(spec, "unknown")
        same_layer = [u for u in subs if layer_of_class.get(u.split("::", 1)[0], "unknown") == layer]
        out[t] = {"layer": layer, "subsumers": len(subs), "sameLayer": bool(same_layer),
                  "sameSpec": any(u.split("::", 1)[0] == spec for u in subs),
                  "example": (same_layer or subs)[0]}
    return out


def _equal_set_groups(candidates, killed):
    groups = defaultdict(list)
    for t in candidates:
        groups[frozenset(killed[t])].append(t)
    return [sorted(g) for g in groups.values() if len(g) > 1]


def classify_tests(merged, all_tests):
    """Puts every test in exactly one category (spec REQ-003)."""
    covered, killed, killers = _per_test_sets(merged)
    category, unique_count = {}, {}
    zero_unique = []
    for t in sorted(set(all_tests) | set(covered)):
        spec = t.split("::", 1)[0]
        unique_count[t] = sum(1 for k in killed[t] if len(killers[k]) == 1)
        if is_out_of_scope(spec):
            category[t] = "out_of_scope"
        elif not covered[t]:
            category[t] = "no_coverage"
        elif not killed[t]:
            category[t] = "no_kill"
        elif unique_count[t] > 0:
            category[t] = "unique"
        elif _is_proper_subset_of_other(t, killed, killers):
            category[t] = "redundant_subset"
        else:
            zero_unique.append(t)
    groups = _equal_set_groups(zero_unique, killed)
    for g in groups:
        category[g[0]] = "equal_group_representative"
        for t in g[1:]:
            category[t] = "redundant_equal"
    for t in zero_unique:
        category.setdefault(t, "spread")
    stats = {t: {"covered": len(covered[t]), "killed": len(killed[t]), "unique": unique_count[t]} for t in category}
    return category, stats, groups


MEANINGLESS = {"no_kill", "redundant_subset", "redundant_equal"}
# Categories with nothing to judge: the test ran no mutant or did not run at all.
NOT_MEASURABLE = {"out_of_scope", "no_coverage", "skipped"}


def corrected_for_flaky(merged, flaky_classes):
    """A copy where a mutant killed only by flaky test classes counts as survived."""
    flaky = set(flaky_classes)
    out = {}
    for key, m in merged.items():
        killers = m["killing"]
        if m["status"] == "KILLED" and killers and all(k.split("::", 1)[0] in flaky for k in killers):
            out[key] = dict(m, status="SURVIVED", killing=set())
        else:
            out[key] = m
    return out


def mark_skipped(category, matrix_keys, skipped_pairs):
    """Gradle leaves without a matrix entry that PIT skipped (red without mutation) move from no_coverage to
    skipped. skipped_pairs: (class, raw PIT test name) from check_skipped.py; matched by spec and last segment."""
    wanted = Counter()
    for cls, raw in skipped_pairs:
        spec, leaf, _ = canonical_test(raw)
        wanted[(spec or cls, _last_segment(leaf.split(PATH_SEP)[-1]))] += 1
    for t in sorted(category):
        if t in matrix_keys or category[t] != "no_coverage":
            continue
        spec, leaf = t.split("::", 1)
        pair = (spec, _last_segment(leaf.split(" #", 1)[0]))
        if wanted[pair] > 0:
            wanted[pair] -= 1
            category[t] = "skipped"
    return category


def unmapped_matrix_keys(gradle_names, matrix_keys):
    """Matrix tests with no Gradle leaf of the same spec and last name segment (spec REQ-002: must be none)."""
    by_spec = defaultdict(Counter)
    for cls, name in gradle_names:
        by_spec[cls][_last_segment(name)] += 1
    unmapped = []
    for k in sorted(matrix_keys):
        spec, leaf = k.split("::", 1)
        last = _last_segment(leaf.split(PATH_SEP)[-1])
        if by_spec[spec][last] > 0:
            by_spec[spec][last] -= 1
        else:
            unmapped.append(k)
    return unmapped


def leftover_breakdown(category, matrix_keys):
    """Gradle leaves missing from the matrix, split into the categories that explain why."""
    counts = Counter(c for t, c in category.items() if t not in matrix_keys)
    return {"total": sum(counts.values()), **dict(counts)}


def survivor_kind(m):
    if m["status"] == "NO_COVERAGE":
        return "no_coverage"
    if m["status"] != "SURVIVED":
        return None
    if m["mutator"] in EDGE_MUTATORS:
        return "edge"
    if m["mutator"] in ASSERT_MUTATORS:
        return "assert"
    if m["mutator"] in ARITH_MUTATORS:
        return "arith"
    return "other"


def package_scores(merged):
    rows = defaultdict(Counter)
    for m in merged.values():
        pkg = package_of(m["cls"])
        if is_noise(m):
            rows[pkg]["noise"] += 1
            rows[pkg]["noise_KILLED"] += m["status"] == "KILLED"
            continue
        rows[pkg]["total"] += 1
        rows[pkg][m["status"]] += 1
    out = {}
    for pkg, c in sorted(rows.items()):
        total = c["total"]
        detected = sum(c[s] for s in DETECTED_STATUSES)
        out[pkg] = dict(c, strict=_ratio(c["KILLED"], total), detected_rate=_ratio(detected, total),
                        strict_with_noise=_ratio(c["KILLED"] + c["noise_KILLED"], total + c["noise"]))
    return out


def pseudo_tested_methods(merged):
    """Methods whose covered mutants all survived: the tests run them but notice no change."""
    by_method = defaultdict(list)
    for m in merged.values():
        if not is_noise(m):
            by_method[(m["cls"], m["method"], m["desc"])].append(m)
    result = []
    for (cls, method, desc), ms in sorted(by_method.items()):
        covered = [m for m in ms if m["status"] != "NO_COVERAGE"]
        if covered and all(m["status"] == "SURVIVED" for m in covered):
            result.append({"cls": cls, "method": method, "desc": desc, "mutants": len(covered)})
    return result


def _ratio(n, d):
    return round(n / d, 4) if d else None


def load_matrix(path, source_set):
    """A package's mutants from the summary pit_summary.py writes (the PIT report itself is deleted)."""
    with gzip.open(path, "rt", encoding="utf-8") as f:
        mutants = json.load(f)
    for m in mutants:
        m["sourceSet"] = source_set
    return mutants


def load_runs(pairs):
    """pairs: "<sourceSet>=<glob of matrix .json.gz or mutations.xml>"; every file of a source set is one run."""
    import glob
    runs = []
    for pair in pairs:
        source_set, pattern = pair.split("=", 1)
        for path in sorted(glob.glob(pattern)):
            if path.endswith(".json.gz"):
                runs.append(load_matrix(path, source_set))
                continue
            with open(path, encoding="utf-8") as f:
                text = f.read()
            if "</mutations>" not in text:
                print(f"skip unfinished report {path}", file=sys.stderr)
                continue
            runs.append(parse_mutations(text, source_set))
    return runs


def gradle_leaf_names(results_dir, task):
    """Leaf tests Gradle ran, as (class, display name) pairs from its JUnit XML."""
    import glob
    import os
    names = []
    for path in glob.glob(os.path.join(results_dir, task, "*.xml")):
        for case in ET.parse(path).getroot().iter("testcase"):
            names.append((case.get("classname"), case.get("name")))
    return names


def identity_check(runs_of_set, gradle_names):
    """Spec C-r1-02: distinct test ids in the matrix vs Gradle's leaf count, and no spec under two engines."""
    engines_per_spec = defaultdict(set)
    ids = set()
    for mutants in runs_of_set:
        for m in mutants:
            for raw in m["killing"] + m["succeeding"]:
                spec, leaf, engine = canonical_test(raw)
                engines_per_spec[spec].add(engine)
                ids.add(test_key(spec, leaf))
    gradle_specs = {c for c, _ in gradle_names}
    return {
        "matrixTests": len(ids),
        "gradleLeaves": len(gradle_names),
        "gradleSpecs": len(gradle_specs),
        "matrixSpecs": len(engines_per_spec),
        "specsUnderTwoEngines": sorted(s for s, e in engines_per_spec.items() if len(e) > 1),
    }


_KOTEST_PREFIX = re.compile(r"^(Given|When|Then|And|But|Feature|Scenario|Context|Describe|It|Should|Expect): ")


def _last_segment(name):
    return _KOTEST_PREFIX.sub("", name.strip())


def all_test_keys(gradle_names, matrix_keys):
    """Every test Gradle ran, as matrix keys. Gradle keeps only the last name segment, which can repeat
    inside one spec, so the match is a per-spec multiset of last segments: a Gradle leaf left over has no
    matrix entry, which means it covered no mutant."""
    by_spec = defaultdict(Counter)
    for k in matrix_keys:
        spec, leaf = k.split("::", 1)
        by_spec[spec][_last_segment(leaf.split(PATH_SEP)[-1])] += 1
    keys = set(matrix_keys)
    leftovers = Counter()
    for cls, name in gradle_names:
        last = _last_segment(name)
        if by_spec[cls][last] > 0:
            by_spec[cls][last] -= 1
        else:
            leftovers[(cls, last)] += 1
            keys.add(f"{cls}::{last} #{leftovers[(cls, last)]}")
    return keys


def summarize_categories(category, stats, groups):
    counts = Counter(category.values())
    total = len(category)
    measurable = total - sum(counts[c] for c in NOT_MEASURABLE)
    meaningless = sum(counts[c] for c in MEANINGLESS)
    return {
        "total": total, "counts": dict(counts), "measurable": measurable,
        "meaningless": meaningless,
        "meaninglessRatioOfAll": _ratio(meaningless, total),
        "meaninglessRatioOfMeasurable": _ratio(meaningless, measurable),
        "equalGroups": len(groups), "equalGroupSizes": dict(Counter(len(g) for g in groups)),
        "tests": {t: dict(stats[t], category=c) for t, c in sorted(category.items())},
    }


def survivors(merged):
    rows = []
    for key, m in merged.items():
        kind = survivor_kind(m)
        if kind and not is_noise(m):
            rows.append({"kind": kind, "package": package_of(m["cls"]), "cls": m["cls"], "method": m["method"],
                         "line": m["line"], "mutator": m["mutator"], "description": m["description"],
                         "coveringTests": len(m["covering"])})
    return sorted(rows, key=lambda r: (r["kind"], r["cls"], r["line"]))


def status_counts(merged):
    return dict(Counter(m["status"] for m in merged.values()))


def parse_args(argv):
    """argv: out.json results_dir set=glob [set=glob ...] [--skipped=glob] [--flaky=file]"""
    import glob
    options = {"skipped": [], "flaky": list(DEFAULT_FLAKY_CLASSES)}
    positional = []
    for arg in argv[1:]:
        if arg.startswith("--skipped="):
            for path in sorted(glob.glob(arg.split("=", 1)[1])):
                with open(path, encoding="utf-8") as f:
                    options["skipped"].extend((e["class"], e["name"]) for e in json.load(f)["skipped"])
        elif arg.startswith("--flaky="):
            with open(arg.split("=", 1)[1], encoding="utf-8") as f:
                options["flaky"] = sorted(set(options["flaky"]) | set(json.load(f)))
        else:
            positional.append(arg)
    return positional[0], positional[1], positional[2:], options


def analyze(runs, gradle, options):
    """One matrix: categories, identity check and scores, raw and corrected for flaky tests."""
    merged = merge_mutants(runs)
    containers = drop_containers(merged)
    keys = {k for m in merged.values() for k in m["covering"]}
    category, stats, groups = classify_tests(merged, all_test_keys(gradle, keys))
    mark_skipped(category, keys, options["skipped"])
    corrected = corrected_for_flaky(merged, options["flaky"])
    identity = dict(identity_check(runs, gradle), containersDropped=len(containers), matrixLeafTests=len(keys),
                    unmappedMatrixTests=unmapped_matrix_keys(gradle, keys),
                    gradleLeavesWithoutMatrix=leftover_breakdown(category, keys))
    return merged, corrected, category, stats, groups, identity


def scores(merged, corrected):
    return {"statuses": status_counts(merged), "packages": package_scores(merged),
            "statusesCorrected": status_counts(corrected), "packagesCorrected": package_scores(corrected)}


def load_layers():
    layer_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "data", "test-classes.json")
    if not os.path.exists(layer_path):
        return {}
    with open(layer_path, encoding="utf-8") as f:
        return json.load(f)


def combined_report(merged, corrected, category, stats, groups, identity):
    context = subset_context(category, merged, load_layers())
    return dict(
        scores(merged, corrected), mutants=len(merged), identity=identity,
        noise=sum(1 for m in merged.values() if is_noise(m)),
        mutators=dict(Counter(m["mutator"] for m in merged.values()).most_common()),
        categories=summarize_categories(category, stats, groups),
        equalGroups=groups, survivors=survivors(merged), subsetContext=context,
        subsetSummary={
            "total": len(context),
            "sameLayer": sum(1 for v in context.values() if v["sameLayer"]),
            "sameSpec": sum(1 for v in context.values() if v["sameSpec"]),
            "byLayer": dict(Counter(v["layer"] for v in context.values())),
            "onlyOtherLayerByLayer": dict(Counter(v["layer"] for v in context.values() if not v["sameLayer"])),
        },
        pseudoTested=pseudo_tested_methods(merged),
    )


def main(argv):
    out_path, results_dir, pairs, options = parse_args(argv)
    report = {"perSourceSet": {}, "flakyClasses": options["flaky"],
              "skipped": [{"class": c, "name": n} for c, n in options["skipped"]]}
    runs_by_set, gradle_by_set = {}, {}
    for pair in pairs:
        source_set = pair.split("=", 1)[0]
        runs_by_set[source_set] = load_runs([pair])
        gradle_by_set[source_set] = gradle_leaf_names(results_dir, source_set)
        merged, corrected, category, stats, groups, identity = analyze(
            runs_by_set[source_set], gradle_by_set[source_set], options)
        summary = {k: v for k, v in summarize_categories(category, stats, groups).items() if k != "tests"}
        # gatlingTest has its own main code, so its pseudo-tested methods are judged on their own (spec REQ-010).
        report["perSourceSet"][source_set] = dict(scores(merged, corrected), identity=identity,
                                                  mutants=len(merged), categories=summary,
                                                  pseudoTested=pseudo_tested_methods(merged))
    combined = [s for s in COMBINED_SOURCE_SETS if s in runs_by_set]
    runs = [r for s in combined for r in runs_by_set[s]]
    gradle = [n for s in combined for n in gradle_by_set[s]]
    report["merged"] = dict(combined_report(*analyze(runs, gradle, options)), sourceSets=combined)
    report["rules"] = {"noiseMethods": NOISE_METHOD_PATTERNS, "noiseDescriptions": NOISE_DESCRIPTION_PATTERNS,
                       "outOfScopePackages": OUT_OF_SCOPE_PACKAGES, "outOfScopeClasses": OUT_OF_SCOPE_CLASSES,
                       "outOfScopeClassPattern": OUT_OF_SCOPE_CLASS_NAME_PATTERN,
                       "edgeMutators": sorted(EDGE_MUTATORS), "assertMutators": sorted(ASSERT_MUTATORS),
                       "combinedSourceSets": list(COMBINED_SOURCE_SETS)}
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(sys.argv)
