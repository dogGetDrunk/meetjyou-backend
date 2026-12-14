package com.dogGetDrunk.meetjyou.support

import org.testcontainers.DockerClientFactory

/**
 * Removes the containers this JVM started itself, other than Ryuk, once a spec class that starts its own
 * server is done in a measurement run.
 *
 * PIT runs a spec class again for every mutant in the same worker JVM. A spec that stops its container in
 * its last test leaves it running whenever a mutant makes an earlier step fail, and Ryuk removes a JVM's
 * containers only when the JVM exits. One package kept a dozen such servers up at once until Docker's
 * memory ran out and the shared measurement server was killed, so every later test run failed on a lost
 * connection and counted as a kill.
 */
internal object MeasurementTestContainers {
    private const val RYUK_LABEL = "org.testcontainers.ryuk"

    fun removeOwn(): Int {
        val client = DockerClientFactory.instance().client()
        val own = client.listContainersCmd()
            .withShowAll(true)
            .withLabelFilter(mapOf(DockerClientFactory.TESTCONTAINERS_SESSION_ID_LABEL to DockerClientFactory.SESSION_ID))
            .exec()
            .filter { it.labels?.containsKey(RYUK_LABEL) != true }
        own.forEach { client.removeContainerCmd(it.id).withForce(true).withRemoveVolumes(true).exec() }
        return own.size
    }
}
