package com.dogGetDrunk.meetjyou.support

import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier

/**
 * Closes the pooled [PlaceDb] connections once their spec class is done, in every dockerTest run: PlaceDb
 * always opens a pool, and a pool left open keeps its connections and housekeeping thread until the JVM ends.
 * Kept apart from the measurement listener, which does nothing outside a measurement run.
 */
class PlaceDbPoolsListener : TestExecutionListener {
    override fun executionFinished(testIdentifier: TestIdentifier, testExecutionResult: TestExecutionResult) {
        if (specClassOf(testIdentifier) != null) PlaceDbPools.closeAll()
    }
}
