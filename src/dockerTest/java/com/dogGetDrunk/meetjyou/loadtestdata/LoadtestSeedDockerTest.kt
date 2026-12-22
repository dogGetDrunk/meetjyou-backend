package com.dogGetDrunk.meetjyou.loadtestdata

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.utility.DockerImageName
import java.sql.Connection

private const val IMAGE = "mysql:8.0.41"
private const val SMALL_BUFFER_POOL = "8M"

private fun realKeysAndFakeCounts(db: LoadtestDb): Pair<Map<String, Set<String>>, Map<String, Long>> =
    db.connect().use { connection ->
        val sql = SqlCatalog.load()
        FakeClosure(connection, sql).build()
        val report = TableReport(connection, sql)
        report.realKeys() to report.fakeCounts()
    }

private fun totalCounts(connection: Connection): Map<String, Long> =
    CleanupTables.ALL.associate { it.name to connection.queryLong("SELECT COUNT(*) FROM ${it.quotedName}") }

// AT-001
class LoadtestSeedDockerTest : BehaviorSpec({
    Given("버퍼 풀을 $SMALL_BUFFER_POOL 로 띄운 MySQL에") {
        val mysql = MySQLContainer(DockerImageName.parse(IMAGE))
        mysql.withCommand("--innodb-buffer-pool-size=$SMALL_BUFFER_POOL")
        mysql.start()
        LoadtestDb.migrate(mysql.jdbcUrl, mysql.username, mysql.password)
        val db = LoadtestDb(mysql.jdbcUrl, mysql.username, mysql.password, mysql.databaseName)
        val (realBefore, fakeBefore) = realKeysAndFakeCounts(db)
        val totalBefore = db.connect().use { totalCounts(it) }

        When("seed로 버퍼 풀보다 큰 데이터를 넣으면") {
            val run = db.cli("seed", "--users", "800", "--messages-per-party", "200", "--confirm", db.name)

            Then("데이터 크기가 버퍼 풀을 넘고, 넣은 행은 모두 가짜이며 실제 행은 그대로다") {
                withClue(run.output) { run.exit shouldBe ExitCode.OK }
                run.output shouldContain "rows/s"
                db.connect().use { connection ->
                    connection.update("SET SESSION information_schema_stats_expiry = 0")
                    connection.createStatement().use { it.execute("ANALYZE TABLE chat_message, post, `user`") }
                    val size = connection.queryLong(
                        "SELECT SUM(data_length + index_length) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE()",
                    )
                    size shouldBeGreaterThan connection.queryLong("SELECT @@innodb_buffer_pool_size")
                    val (realAfter, fakeAfter) = realKeysAndFakeCounts(db)
                    realAfter shouldBe realBefore
                    val totalAfter = totalCounts(connection)
                    for (table in CleanupTables.NAMES) {
                        val added = totalAfter.getValue(table) - totalBefore.getValue(table)
                        withClue(table) { fakeAfter.getValue(table) - fakeBefore.getValue(table) shouldBe added }
                    }
                }
            }
            Then("넣은 데이터를 cleanup이 모두 지운다") {
                val cleanup = db.cli("cleanup", "--confirm", db.name)
                withClue(cleanup.output) { cleanup.exit shouldBe ExitCode.OK }
                mysql.stop()
            }
        }
    }

    Given("사용자 8명을 메시지 3개씩으로 넣으면") {
        val db = LoadtestDb.migrated()
        db.cli("seed", "--users", "8", "--messages-per-party", "3", "--confirm", db.name).exit shouldBe ExitCode.OK

        Then("두 그룹이 고정 모양대로 들어가고 뒤 그룹은 앞 그룹만 가리킨다") {
            db.connect().use { connection ->
                fun count(sql: String) = connection.queryLong(sql)
                count("SELECT COUNT(*) FROM post") shouldBe 2
                count("SELECT COUNT(*) FROM companion_member WHERE member_status = 'JOINED'") shouldBe 8
                count("SELECT COUNT(*) FROM companion_application WHERE status = 'ACCEPTED'") shouldBe 6
                count("SELECT COUNT(*) FROM companion_application WHERE status = 'PENDING'") shouldBe 1
                count("SELECT COUNT(*) FROM chat_message") shouldBe 6
                count("SELECT COUNT(*) FROM post_view_logs") shouldBe 4
                count("SELECT MAX(views) FROM post_view_counts") shouldBe 4
                count(
                    """
                    SELECT COUNT(*) FROM companion_application a
                    JOIN companion_member m ON m.post_id = a.post_id AND m.user_id = a.applicant_id
                    WHERE a.status = 'ACCEPTED' AND a.status_changed_at = m.joined_at AND a.applied_at < m.joined_at
                    """.trimIndent(),
                ) shouldBe 6
            }
        }
    }

    Given("적재한 계정이 이미 있으면") {
        val db = LoadtestDb.migrated()
        db.connect().use { LoadtestFixture(it).user("loadtest-seed-1") }
        val before = db.checksums()
        val run = db.cli("seed", "--users", "4", "--confirm", db.name)

        Then("아무것도 쓰지 않고 거부한다") {
            withClue(run.output) { run.exit shouldBe ExitCode.REFUSED }
            run.output shouldContain "run cleanup first"
            db.checksums() shouldBe before
        }
    }

    Given("첫 닉네임 접두의 범위에 실제 닉네임이 있으면") {
        val db = LoadtestDb.migrated()
        db.connect().use { it.update("UPDATE `user` SET nickname = 'lts0000002' WHERE role = 'ADMIN'") }
        db.cli("seed", "--users", "4", "--messages-per-party", "1", "--confirm", db.name).exit shouldBe ExitCode.OK

        Then("다음 접두를 쓴다") {
            val nicknames = db.connect().use { it.queryStrings("SELECT nickname FROM `user` WHERE external_id LIKE 'loadtest-seed-%'") }
            nicknames.size shouldBe 4
            nicknames.forEach { it shouldStartWith "ltt" }
        }
    }

    Given("모든 닉네임 접두가 이미 쓰이고 있으면") {
        val db = LoadtestDb.migrated()
        db.connect().use { connection ->
            val fixture = LoadtestFixture(connection)
            SeedShape.NICKNAME_PREFIXES.forEachIndexed { index, prefix ->
                val user = fixture.user("${4_100_000_000L + index}")
                connection.update("UPDATE `user` SET nickname = ? WHERE id = ?", listOf(SeedShape.nickname(prefix, 1), user))
            }
        }
        val before = db.checksums()
        val run = db.cli("seed", "--users", "4", "--confirm", db.name)

        Then("아무것도 쓰지 않고 거부한다") {
            withClue(run.output) { run.exit shouldBe ExitCode.REFUSED }
            run.output shouldContain "every nickname prefix is taken"
            db.checksums() shouldBe before
        }
    }
})
