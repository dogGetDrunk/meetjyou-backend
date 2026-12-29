package com.dogGetDrunk.meetjyou.deploy

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.yaml.snakeyaml.Yaml
import java.io.File

/**
 * Issue #416: the deploy job holds the production secrets, so the code it runs is pinned to commits,
 * its token can only read, and container logs on the host are capped.
 */
class DeployPinningTest : BehaviorSpec({
    Given("deploy.yml") {
        val actions = DeployWorkflowFile.steps().mapNotNull { it["uses"] }.map { it.toString() }

        Then("모든 외부 액션이 커밋으로 고정된다") {
            actions.shouldNotBeEmpty()
            actions.filterNot { PINNED_ACTION.matches(it) }.shouldBeEmpty()
        }

        Then("토큰 권한은 저장소 읽기뿐이고 job이 넓히지 않는다") {
            DeployWorkflowFile.root()["permissions"] shouldBe mapOf("contents" to "read")
            DeployWorkflowFile.jobs().filter { it.containsKey("permissions") }.shouldBeEmpty()
        }
    }

    Given("docker-compose.yml") {
        val services = Yaml().load<Map<String, Any>>(File(COMPOSE_FILE).readText())["services"] as Map<*, *>

        listOf("spring_boot", "nginx").forEach { service ->
            Then("$service 로그의 파일 크기와 개수에 상한이 있다") {
                val logging = (services[service] as Map<*, *>)["logging"] as? Map<*, *>
                logging shouldNotBe null
                logging?.get("driver") shouldBe "json-file"
                logging?.get("options") shouldBe mapOf("max-size" to "20m", "max-file" to "5")
            }
        }
    }
}) {
    companion object {
        private const val COMPOSE_FILE = "docker-compose.yml"
        private val PINNED_ACTION = Regex("[^@]+@[0-9a-f]{40}")
    }
}
