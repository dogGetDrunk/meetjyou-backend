package com.dogGetDrunk.meetjyou.support

import com.dogGetDrunk.meetjyou.measurement.MeasurementContextRegistry
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.platform.engine.TestDescriptor
import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.UniqueId
import org.junit.platform.engine.support.descriptor.AbstractTestDescriptor
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.launcher.TestIdentifier

private const val STUBBED = "stubbed"

/**
 * The measurement listener is registered for every dockerTest run, so anything it does before checking for a
 * measurement run also changes the regular CI run. A spec class ending must leave the MockK stubs of a
 * regular run alone, while PlaceDb's pools are still closed by their own listener.
 */
class MeasurementListenersRegularRunDockerTest : BehaviorSpec({
    Given("스펙 클래스 하나가 끝났다는 실행 이벤트가 오면") {
        val specEnded = specClassIdentifier()

        When("측정 리스너가 그 이벤트를 받으면") {
            val greeter = mockk<Greeter>(relaxed = true)
            every { greeter.greet() } returns STUBBED
            MeasurementMySqlResetListener().executionFinished(specEnded, TestExecutionResult.successful())

            Then("평소 실행에서는 MockK 목의 응답이 그대로 남고, 측정 실행에서만 지워진다") {
                val expected = if (MeasurementContextRegistry.MEASUREMENT_RUN) "" else STUBBED
                greeter.greet() shouldBe expected
            }
        }

        When("장소 DB 연결 풀 리스너가 그 이벤트를 받으면") {
            val pool = PlaceDbPools.open(SharedMySql.newDatabase())
            PlaceDbPoolsListener().executionFinished(specEnded, TestExecutionResult.successful())

            Then("측정 여부와 상관없이 풀이 닫힌다") {
                pool.isClosed shouldBe true
            }
        }
    }
})

interface Greeter {
    fun greet(): String
}

private fun specClassIdentifier(): TestIdentifier {
    val id = UniqueId.forEngine("kotest").append("spec", Greeter::class.java.name)
    val descriptor = object : AbstractTestDescriptor(id, Greeter::class.java.simpleName, ClassSource.from(Greeter::class.java)) {
        override fun getType(): TestDescriptor.Type = TestDescriptor.Type.CONTAINER
    }
    return TestIdentifier.from(descriptor)
}
