package com.dogGetDrunk.meetjyou.deploy

import com.dogGetDrunk.meetjyou.auth.social.apple.AppleClientSecretFactory
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Issue #303: deploy secrets used to be pasted into a remote heredoc, so the shell rewrote $,
 * backticks and backslashes, and Compose then interpolated $VAR and cut " #..." comments.
 * This writes a .env with the deploy script and reads it back through Compose's own parser,
 * the same one `docker compose up` uses for env_file. Needs the Docker CLI, not a daemon.
 */
class WriteDotenvDockerTest : BehaviorSpec({
    Given("특수문자, 여러 줄, 빈 값이 든 비밀값을 write-dotenv.sh로 기록하면") {
        val values = TRICKY_VALUES + mapOf("APPLE_PRIVATE_KEY" to multiLinePkcs8Pem())

        When("Compose가 그 .env를 env_file로 읽을 때") {
            val environment = composeEnvironment(values)

            Then("모든 값이 등록한 그대로 컨테이너 환경변수가 된다") {
                environment shouldBe values
            }

            Then("여러 줄 .p8 키를 앱이 그대로 읽을 수 있다") {
                val key = environment.getValue("APPLE_PRIVATE_KEY")
                AppleClientSecretFactory.parsePrivateKey(key).algorithm shouldBe "EC"
            }
        }
    }
}) {
    companion object {
        private const val SCRIPT = ".github/scripts/write-dotenv.sh"
        private const val ENV_PREFIX = "DOTENV_"
        private const val PROCESS_TIMEOUT_SECONDS = 60L
        private const val SERVICE = "probe"
        private const val PEM_LINE_LENGTH = 64

        private val COMPOSE_FILE = """
            services:
              $SERVICE:
                image: alpine
                env_file: [.env]
        """.trimIndent()

        private val TRICKY_VALUES = mapOf(
            "PLAIN" to "jdbc:mysql://db.example:3306/meetjyou?useSSL=true",
            "DOLLAR" to "pa\$\$word\$1",
            "BRACED" to "x\${HOME}y",
            "COMMAND" to "\$(id) `id`",
            "BACKSLASH" to "a\\b\\\\c\\",
            "LITERAL_BACKSLASH_N" to "line\\nstill-one-line",
            "QUOTES" to "it's \"quoted\"",
            "HASH" to "before #after",
            "SPACES" to "  lead and trail  ",
            "EMPTY" to "",
            "FLAT_PEM" to "-----BEGIN PRIVATE KEY----- MIGTAgEA abc -----END PRIVATE KEY-----",
        )

        private fun composeEnvironment(values: Map<String, String>): Map<String, String> {
            val dir = Files.createTempDirectory("write-dotenv")
            try {
                Files.writeString(dir.resolve("compose.yml"), COMPOSE_FILE)
                writeDotenv(dir.resolve(".env"), values)
                val json = run(dir, mapOf(), "docker", "compose", "config", "--format", "json")
                return parseEnvironment(json)
            } finally {
                dir.toFile().deleteRecursively()
            }
        }

        private fun writeDotenv(out: Path, values: Map<String, String>) {
            val env = values.mapKeys { (name, _) -> "$ENV_PREFIX$name" }
            run(Path.of("."), env, "bash", Path.of(SCRIPT).toAbsolutePath().toString(), out.toString())
        }

        // `config` prints a literal $ as $$ so its output stays valid Compose; undo that to compare.
        private fun parseEnvironment(json: String): Map<String, String> {
            val node = ObjectMapper().readTree(json).path("services").path(SERVICE).path("environment")
            return node.properties().associate { (name, value) -> name to value.asText().replace("$$", "$") }
        }

        private fun run(dir: Path, env: Map<String, String>, vararg command: String): String {
            val builder = ProcessBuilder(*command).directory(dir.toFile()).redirectErrorStream(true)
            builder.environment().putAll(env)
            val process = builder.start()
            val output = process.inputStream.bufferedReader().readText()
            check(process.waitFor(PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "timed out: ${command.joinToString(" ")}" }
            check(process.exitValue() == 0) { "failed: ${command.joinToString(" ")}\n$output" }
            return output
        }

        // A .p8 file as Apple ships it: 64-column base64 lines and a trailing newline.
        private fun multiLinePkcs8Pem(): String {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec("secp256r1"))
            val der = generator.generateKeyPair().private.encoded
            val body = Base64.getEncoder().encodeToString(der).chunked(PEM_LINE_LENGTH).joinToString("\n")
            return "-----BEGIN PRIVATE KEY-----\n$body\n-----END PRIVATE KEY-----\n"
        }
    }
}
