package com.dogGetDrunk.meetjyou.support

import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.discovery.DiscoverySelectors
import org.junit.platform.engine.discovery.PackageNameFilter
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder
import org.junit.platform.launcher.core.LauncherFactory
import java.io.File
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

    @JvmStatic
    fun main(args: Array<String>) {
        val roots = args.map(::File).map { it.toPath() }.toSet()
        val request = LauncherDiscoveryRequestBuilder.request()
            .selectors(DiscoverySelectors.selectClasspathRoots(roots))
            .filters(PackageNameFilter.includePackageNames(ROOT_PACKAGE))
            .build()
        val launcher = LauncherFactory.create()
        val failures = (1..RUNS).map { run ->
            val listener = FailureCollector()
            launcher.execute(request, listener)
            println("$MARKER run=$run tests=${listener.tests} failed=${listener.failed.size}")
            listener.failed.forEach { println("$MARKER run=$run failed ${it.key} :: ${it.value}") }
            listener.failed.keys
        }
        val onlySecond = failures[1] - failures[0]
        val onlyFirst = failures[0] - failures[1]
        onlySecond.forEach { println("$MARKER differs second-only $it") }
        onlyFirst.forEach { println("$MARKER differs first-only $it") }
        exitProcess(if (onlySecond.isEmpty() && onlyFirst.isEmpty()) 0 else 1)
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
