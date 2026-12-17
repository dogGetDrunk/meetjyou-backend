package com.dogGetDrunk.meetjyou.support

import org.junit.platform.engine.UniqueId
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.launcher.TestIdentifier

// Engine segment, then the spec class segment.
private const val SPEC_DEPTH = 2

/**
 * The spec class name when [testIdentifier] is the spec class itself, right under the engine. Nested
 * containers can carry the same class source, and ending a spec's resources when one of its contexts
 * finishes would break the tests after it.
 */
internal fun specClassOf(testIdentifier: TestIdentifier): String? {
    if (!testIdentifier.isContainer) return null
    if (UniqueId.parse(testIdentifier.uniqueId).segments.size != SPEC_DEPTH) return null
    return (testIdentifier.source.orElse(null) as? ClassSource)?.className
}
