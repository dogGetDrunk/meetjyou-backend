package com.dogGetDrunk.meetjyou.deploy

import org.yaml.snakeyaml.Yaml
import java.nio.file.Files
import java.nio.file.Path

/** Reads deploy.yml for the specs in this package. */
internal object DeployWorkflowFile {
    private const val WORKFLOW = ".github/workflows/deploy.yml"

    fun root(): Map<*, *> = Yaml().load(Files.readString(Path.of(WORKFLOW)))

    fun jobs(): List<Map<*, *>> = (root()["jobs"] as Map<*, *>).values.map { it as Map<*, *> }

    fun steps(): List<Map<*, *>> = jobs().flatMap { it["steps"] as List<*> }.map { it as Map<*, *> }

    /** Step name -> shell text it runs: `run` for plain steps, `with.script` for script actions. */
    fun stepScripts(): Map<String, String> = steps().flatMap { step ->
        val with = step["with"] as? Map<*, *>
        listOfNotNull(step["run"], with?.get("script")).map { "${step["name"]}" to "$it" }
    }.toMap()
}
