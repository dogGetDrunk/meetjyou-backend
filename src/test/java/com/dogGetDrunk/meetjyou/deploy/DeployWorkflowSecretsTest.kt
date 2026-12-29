package com.dogGetDrunk.meetjyou.deploy

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.maps.shouldNotBeEmpty

/**
 * Issue #303: GitHub pastes ${{ secrets.X }} into the script text before the shell runs it, so a
 * secret holding $, backticks or backslashes was rewritten (or executed) on the deploy host.
 * Secrets must reach scripts through step `env` instead; this keeps the pattern from coming back.
 */
class DeployWorkflowSecretsTest : BehaviorSpec({
    Given("deploy.yml의 모든 step에서") {
        val scripts = DeployWorkflowFile.stepScripts()

        Then("셸 스크립트를 찾는다") {
            scripts.shouldNotBeEmpty()
        }

        Then("run과 script 본문에 비밀값 식이 직접 들어가지 않는다") {
            scripts.filterValues { it.contains(SECRET_EXPRESSION) }.keys.shouldBeEmpty()
        }
    }
}) {
    companion object {
        private const val SECRET_EXPRESSION = "\${{ secrets."
    }
}
