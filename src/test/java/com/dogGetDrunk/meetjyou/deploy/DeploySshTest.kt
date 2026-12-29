package com.dogGetDrunk.meetjyou.deploy

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Issue #416: the deploy talks only to the server whose host key we registered, and a remote script
 * runs to its end with its exit code reaching the job.
 */
class DeploySshTest : BehaviorSpec({
    val validEnv = mapOf(
        "DEPLOY_HOST" to "deploy.example.com",
        "DEPLOY_USER" to "deployer",
        "SSH_PRIVATE_KEY" to "first line\r\nlast line",
        "DEPLOY_HOST_KEY" to HOST_KEY,
    )

    Given("접속 준비 스크립트") {
        listOf("", "  \n").forEach { blank ->
            When("서버 신원 값이 비어 있으면 (길이 ${blank.length})") {
                val sshDir = File(tempdir(), "ssh")
                val result = runSetup(sshDir, validEnv + ("DEPLOY_HOST_KEY" to blank))

                Then("어떤 시크릿인지 알리고 실패하며 접속 파일을 만들지 않는다") {
                    result.exitCode shouldNotBe 0
                    result.output shouldContain "DEPLOY_HOST_KEY"
                    sshDir.exists() shouldBe false
                }
            }
        }

        When("값이 모두 있으면") {
            val sshDir = File(tempdir(), "ssh")
            val result = runSetup(sshDir, validEnv)
            val options = run(listOf("ssh", "-G", "-F", File(sshDir, "config").path, HOST_ALIAS))
                .output.lines()

            Then("등록한 신원만 받아들이는 접속 설정을 만든다") {
                result.exitCode shouldBe 0
                File(sshDir, "deploy_known_hosts").readText() shouldBe "$HOST_ALIAS $HOST_KEY\n"
                options.shouldContainAll(
                    "hostname deploy.example.com",
                    "user deployer",
                    "stricthostkeychecking true",
                    "hostkeyalias $HOST_ALIAS",
                    "userknownhostsfile ${sshDir.path}/deploy_known_hosts",
                    "globalknownhostsfile /dev/null",
                )
            }

            Then("접속 키의 줄바꿈을 OpenSSH가 읽는 형식으로 맞춘다") {
                File(sshDir, "deploy_key").readText() shouldBe "first line\nlast line\n"
            }
        }
    }

    Given("deploy.yml의 접속") {
        val steps = DeployWorkflowFile.steps()

        Then("이미지를 만들기 전에 신원을 확인하고 실패를 무시하지 않는다") {
            val setup = steps.indexOfFirst { "${it["run"]}".contains(SETUP_SCRIPT) }
            val build = steps.indexOfFirst { "${it["run"]}".contains("docker buildx build") }
            setup shouldNotBe -1
            setup shouldBeLessThan build
            "${steps[setup]["run"]}" shouldContain "ssh $HOST_ALIAS true"
            steps[setup].keys.intersect(setOf("if", "continue-on-error")).shouldBeEmpty()
        }

        Then("모든 ssh와 scp가 신원을 확인하는 설정을 쓴다") {
            val commands = steps.flatMap { "${it["run"] ?: ""}".lines() }.map { it.trim() }
                .filter { SSH_COMMAND.containsMatchIn(it) }
            commands.shouldNotBeEmpty()
            commands.filterNot { it.contains(HOST_ALIAS) }.shouldBeEmpty()
            commands.filter { SSH_OPTION.containsMatchIn(it) }.shouldBeEmpty()
        }
    }

    Given("입력을 읽는 명령이 든 원격 배포 스크립트") {
        val scripts = DeployWorkflowFile.stepScripts().values.filter { it.contains("up -d --no-deps spring_boot") }
        scripts shouldHaveSize 1
        val script = scripts.single().replace("\${{ github.sha }}", SHA)

        When("모든 명령이 성공하면") {
            val home = deployHome(tempdir())
            val result = runDeploy(home, script, pullExitCode = 0)

            Then("마지막 정리까지 실행하고 성공한다") {
                result.exitCode shouldBe 0
                File(home, "meetjyou/CURRENT_TAG").readText().trim() shouldBe SHA
                File(home, "docker.log").readText() shouldContain "image prune"
            }
        }

        When("이미지를 받지 못하면") {
            val home = deployHome(tempdir())
            val result = runDeploy(home, script, pullExitCode = 1)

            Then("실패가 job까지 전달되고 앱을 바꾸지 않는다") {
                result.exitCode shouldBe 1
                File(home, "docker.log").readText().lines().filter { it.contains(" up ") }.shouldBeEmpty()
            }
        }
    }
}) {
    private data class Result(val exitCode: Int, val output: String)

    companion object {
        private const val SETUP_SCRIPT = ".github/scripts/setup-deploy-ssh.sh"
        private const val HOST_ALIAS = "meetjyou-deploy"
        private const val HOST_KEY = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIExample"
        private const val SHA = "0123456789abcdef"
        private const val TIMEOUT_SECONDS = 30L
        private val SSH_COMMAND = Regex("""(^|[\s;&|(])(ssh|scp)\s""")
        private val SSH_OPTION = Regex("""(ssh|scp)\s+-""")

        // Every docker call drains stdin, as "docker compose exec" does on the host.
        private val DOCKER_STUB = """
            #!/bin/sh
            cat > /dev/null
            echo "docker ${'$'}*" >> "${'$'}HOME/docker.log"
            case "${'$'}*" in
              "compose pull") exit "${'$'}PULL_EXIT_CODE" ;;
              inspect*) echo "ssove/meetjyou:$SHA" ;;
            esac
        """.trimIndent()

        private fun runSetup(sshDir: File, env: Map<String, String>): Result =
            run(listOf("bash", SETUP_SCRIPT, sshDir.path), env)

        private fun deployHome(home: File): File {
            File(home, "meetjyou").mkdirs()
            val bin = File(home, "bin").apply { mkdirs() }
            val stubs = mapOf(
                // The remote side of ssh: sshd hands the command to the user's shell.
                "ssh" to "#!/bin/sh\nshift\nexec sh -c \"$*\"",
                "docker" to DOCKER_STUB,
                "curl" to "#!/bin/sh\necho '{\"status\":\"UP\"}'",
                "sleep" to "#!/bin/sh\nexit 0",
            )
            stubs.forEach { (name, body) ->
                val file = File(bin, name)
                file.writeText("$body\n")
                file.setExecutable(true)
            }
            return home
        }

        private fun runDeploy(home: File, script: String, pullExitCode: Int): Result {
            // GitHub runs a "run" step as a file with "bash -e".
            val file = File(home, "step.sh").apply { writeText(script) }
            val env = mapOf(
                "HOME" to home.path,
                "PATH" to "${File(home, "bin").path}:${System.getenv("PATH")}",
                "PULL_EXIT_CODE" to "$pullExitCode",
            )
            return run(listOf("bash", "-e", file.path), env)
        }

        private fun run(command: List<String>, env: Map<String, String> = emptyMap()): Result {
            val output = File.createTempFile("deploy-ssh", ".log")
            try {
                val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output)
                    .apply { environment().putAll(env) }.start()
                process.outputStream.close()
                check(process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "timed out: $command" }
                return Result(process.exitValue(), output.readText())
            } finally {
                output.delete()
            }
        }
    }
}
