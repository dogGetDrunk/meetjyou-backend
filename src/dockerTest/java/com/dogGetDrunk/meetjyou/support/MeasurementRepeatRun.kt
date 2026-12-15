package com.dogGetDrunk.meetjyou.support

import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.discovery.DiscoverySelectors
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder
import org.junit.platform.launcher.core.LauncherFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * Runs every dockerTest spec twice in one JVM and fails when the second run's failures differ from the
 * first. PIT runs a spec again for every mutant in the same JVM, so state a spec keeps between runs (a
 * companion's database, a cached Spring context) shows up as a kill the mutant did not cause; this run
 * finds such specs before a measurement does. Started by the measurement script (measurementRepeat
 * task), never by `dockerTest`.
 */
object MeasurementRepeatRun {
    private const val ROOT_PACKAGE = "com.dogGetDrunk.meetjyou"
    private const val RUNS = 2
    private const val MARKER = "MEASUREMENT_REPEAT"
    private const val CLASS_SUFFIX = ".class"

    @JvmStatic
    fun main(args: Array<String>) {
        // Kotest's engine finds nothing from a classpath-root selector (the run reported tests=0 and passed),
        // so every top-level class under the roots is selected by name; the engines keep the specs among them.
        // Gradle also lists output directories of languages with no sources (build/classes/java/dockerTest).
        val classes = args.map(::File).map { it.toPath() }.filter(Files::isDirectory).flatMap(::topLevelClassNames).sorted()
        val request = LauncherDiscoveryRequestBuilder.request()
            .selectors(classes.map(DiscoverySelectors::selectClass))
            .build()
        val launcher = LauncherFactory.create()
        val runs = (1..RUNS).map { run ->
            val listener = FailureCollector()
            launcher.execute(request, listener)
            println("$MARKER run=$run tests=${listener.tests} failed=${listener.failed.size}")
            listener.failed.forEach { println("$MARKER run=$run failed ${it.key} :: ${it.value}") }
            listener
        }
        exitProcess(if (compare(runs[0], runs[1])) 0 else 1)
    }

    /** Same failures in both runs, and a first run that ran tests at all (an empty run proves nothing). */
    private fun compare(first: FailureCollector, second: FailureCollector): Boolean {
        val onlySecond = second.failed.keys - first.failed.keys
        val onlyFirst = first.failed.keys - second.failed.keys
        onlySecond.forEach { println("$MARKER differs second-only $it") }
        onlyFirst.forEach { println("$MARKER differs first-only $it") }
        if (first.tests == 0) println("$MARKER no tests ran")
        if (first.tests != second.tests) println("$MARKER test count differs ${first.tests} ${second.tests}")
        return onlySecond.isEmpty() && onlyFirst.isEmpty() && first.tests > 0 && first.tests == second.tests
    }

    private fun topLevelClassNames(root: Path): List<String> = Files.walk(root).use { paths ->
        paths.filter { it.toString().endsWith(CLASS_SUFFIX) && '$' !in it.fileName.toString() }
            .map { root.relativize(it).toString().removeSuffix(CLASS_SUFFIX).replace(File.separatorChar, '.') }
            .filter { it.startsWith(ROOT_PACKAGE) }
            .toList()
    }

    private class FailureCollector : TestExecutionListener {
        var tests = 0
        val failed = linkedMapOf<String, String>()

        override fun executionFinished(testIdentifier: TestIdentifier, testExecutionResult: TestExecutionResult) {
            if (!testIdentifier.isTest) return
            tests++
            if (testExecutionResult.status == TestExecutionResult.Status.SUCCESSFUL) return
            val cause = testExecutionResult.throwable.map { it.toString().lineSequence().first() }.orElse("")
            failed[testIdentifier.uniqueId] = cause
        }
    }
}
