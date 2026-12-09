"""Counts tests per layer from Gradle's JUnit XML results.

Run (from this folder): python3 layers.py <repo root> <test-results dir> <out.json>
Also writes test-classes.json (test class -> layer) next to <out.json>, read by pit_matrix.py.
Layer of a test class = where it lives and what it starts: src/dockerTest (real MySQL), src/gatlingTest
(load tooling), @SpringBootTest/@DataJpaTest/@WebMvcTest in src/test (Spring on H2), the convention
package (Konsist and file checks), everything else in src/test (no Spring).
"""
import glob
import json
import os
import re
import sys
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict

SPRING_ANNOTATIONS = re.compile(r"@SpringBootTest|@DataJpaTest|@WebMvcTest")
TASKS = ["test", "dockerTest", "gatlingTest"]


def layer_of(source_root, path, code):
    if source_root == "src/dockerTest":
        return "docker_mysql"
    if source_root == "src/gatlingTest":
        return "gatling_unit"
    if "/convention/" in path:
        return "convention"
    if SPRING_ANNOTATIONS.search(code):
        return "spring_h2"
    return "unit"


def class_layers(root):
    layers = {}
    for source_root in ["src/test", "src/dockerTest", "src/gatlingTest"]:
        for path in glob.glob(os.path.join(root, source_root, "**", "*.*"), recursive=True):
            if not path.endswith((".kt", ".java")) or "/java/" not in path:
                continue
            with open(path, encoding="utf-8") as f:
                code = f.read()
            fqcn = path.split("/java/", 1)[1].rsplit(".", 1)[0].replace("/", ".")
            layers[fqcn] = layer_of(source_root, path, code)
    return layers


def count(root, results):
    layers = class_layers(root)
    leaves, seconds, classes = Counter(), defaultdict(float), defaultdict(set)
    per_task = Counter()
    for task in TASKS:
        for path in glob.glob(os.path.join(results, task, "*.xml")):
            for case in ET.parse(path).getroot().iter("testcase"):
                layer = layers.get(case.get("classname"), "unknown")
                leaves[layer] += 1
                seconds[layer] += float(case.get("time") or 0)
                classes[layer].add(case.get("classname"))
                per_task[task] += 1
    return {
        "total": sum(leaves.values()),
        "perTask": dict(per_task),
        "layers": {k: {"classes": len(classes[k]), "leaves": leaves[k], "seconds": round(seconds[k], 1)} for k in sorted(leaves)},
    }


if __name__ == "__main__":
    with open(os.path.join(os.path.dirname(sys.argv[3]), "test-classes.json"), "w", encoding="utf-8") as f:
        json.dump(class_layers(sys.argv[1]), f, ensure_ascii=False, indent=1, sort_keys=True)
    data = count(sys.argv[1], sys.argv[2])
    with open(sys.argv[3], "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
    print(json.dumps(data, ensure_ascii=False))
