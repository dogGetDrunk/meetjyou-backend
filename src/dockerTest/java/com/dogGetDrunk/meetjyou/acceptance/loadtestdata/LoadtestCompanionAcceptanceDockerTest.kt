package com.dogGetDrunk.meetjyou.acceptance.loadtestdata

import com.dogGetDrunk.meetjyou.loadtestdata.ENV_PASSWORD
import com.dogGetDrunk.meetjyou.loadtestdata.ENV_URL
import com.dogGetDrunk.meetjyou.loadtestdata.ENV_USER
import com.dogGetDrunk.meetjyou.loadtestdata.ExitCode
import com.dogGetDrunk.meetjyou.loadtestdata.LoadtestDataCli
import com.dogGetDrunk.meetjyou.support.MySqlDatabase
import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.util.UUID

private data class CliRun(val exit: Int, val output: String)

private fun cli(db: MySqlDatabase, vararg args: String): CliRun {
    val buffer = ByteArrayOutputStream()
    val env = mapOf(ENV_URL to db.jdbcUrl, ENV_USER to db.username, ENV_PASSWORD to db.password)
    val exit = PrintStream(buffer, true, Charsets.UTF_8).use { LoadtestDataCli.run(args.toList(), env, it) }
    return CliRun(exit, buffer.toString(Charsets.UTF_8))
}

private fun jdbc(db: MySqlDatabase) = JdbcTemplate(DriverManagerDataSource(db.jdbcUrl, db.username, db.password))

private fun JdbcTemplate.count(sql: String): Long = queryForObject(sql, Long::class.java) ?: -1L

private val COMPANION_TABLES = listOf(
    "post", "companion_member", "companion_application", "companion_plan", "companion_plan_marker", "chat_room",
    "chat_message", "chat_participant", "comp_preference", "post_view_counts", "post_view_logs",
)

/** AC22: the load-test data tool writes the companion tables, removes all it wrote, and guards the new schema. */
class LoadtestCompanionAcceptanceDockerTest : BehaviorSpec({
    Given("AC22 마이그레이션된 DB에 실제 계정과 개인 계획서가 있을 때") {
        Then("AC22 seed는 모집글, companion 표, 새 chat_room에 쓰고 cleanup은 쓴 것을 남김없이 지운다") {
            val db = SharedMySql.newMigratedDatabase()
            val sql = jdbc(db)
            val realUser = UUID.randomUUID().toString()
            sql.update(
                "INSERT INTO `user` (uuid, nickname, auth_provider, external_id) VALUES (?, 'realusr1', 'KAKAO', '4100000999')",
                realUser,
            )
            sql.update(
                """INSERT INTO plan (uuid, title, itin_start, itin_finish, destination, center_lat, center_lng, owner_id,
                   region_code) SELECT ?, '내 계획', NOW(), NOW(), '제주', 33.5, 126.5, id, '00' FROM `user` WHERE uuid = ?""",
                UUID.randomUUID().toString(), realUser,
            )

            val seed = cli(db, "seed", "--users", "8", "--messages-per-party", "3", "--confirm", db.name)
            withClue(seed.output) { seed.exit shouldBe ExitCode.OK }
            sql.count("SELECT COUNT(*) FROM post") shouldBe 2L
            sql.count("SELECT COUNT(*) FROM chat_room WHERE post_id IS NOT NULL") shouldBe 2L
            sql.count("SELECT COUNT(*) FROM companion_member WHERE member_status = 'JOINED'") shouldBe 8L
            sql.count("SELECT COUNT(*) FROM companion_application WHERE status = 'ACCEPTED'") shouldBe 6L
            sql.count("SELECT COUNT(*) FROM companion_application WHERE status = 'PENDING'") shouldBe 1L
            sql.count("SELECT COUNT(*) FROM chat_message") shouldBe 6L
            sql.count("SELECT COUNT(*) FROM companion_plan") shouldBeGreaterThan 0L

            val cleanup = cli(db, "cleanup", "--confirm", db.name)
            withClue(cleanup.output) { cleanup.exit shouldBe ExitCode.OK }
            COMPANION_TABLES.forEach { table -> withClue(table) { sql.count("SELECT COUNT(*) FROM $table") shouldBe 0L } }
            sql.count("SELECT COUNT(*) FROM `user` WHERE external_id LIKE 'loadtest-seed-%'") shouldBe 0L
            sql.count("SELECT COUNT(*) FROM user_social_account WHERE external_id LIKE 'loadtest-seed-%'") shouldBe 0L
            sql.count("SELECT COUNT(*) FROM `user` WHERE nickname = 'realusr1'") shouldBe 1L
            sql.count("SELECT COUNT(*) FROM plan WHERE title = '내 계획'") shouldBe 1L
        }
    }

    Given("AC22 스키마 검사") {
        Then("AC22 Flyway가 만든 지금 스키마에서는 plan 명령이 통과한다") {
            val run = cli(SharedMySql.newMigratedDatabase(), "plan")
            withClue(run.output) { run.exit shouldBe ExitCode.OK }
        }
        Then("AC22 post를 가리키는 선언 안 된 외래 키가 생기면 plan이 알리고 거부한다") {
            val db = SharedMySql.newMigratedDatabase()
            jdbc(db).execute(
                "CREATE TABLE loadtest_probe (id INT PRIMARY KEY, post_id INT NOT NULL, FOREIGN KEY (post_id) REFERENCES post (id))",
            )

            val run = cli(db, "plan")

            withClue(run.output) { run.exit shouldBe ExitCode.REFUSED }
            run.output shouldContain "undeclared foreign key loadtest_probe.post_id -> post"
        }
    }
})
