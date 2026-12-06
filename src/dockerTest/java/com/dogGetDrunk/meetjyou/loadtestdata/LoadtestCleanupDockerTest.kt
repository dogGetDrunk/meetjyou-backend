package com.dogGetDrunk.meetjyou.loadtestdata

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private val CLEANUP_TABLES = CleanupTables.ALL.map { it.name }

private fun baselineKeys(db: LoadtestDb): Map<String, Set<String>> = CLEANUP_TABLES.associateWith { db.keys(it) }

/** A synthetic and a real user, each with a row in every cleanup table, plus rows crossing between them. */
private class MixedData(val db: LoadtestDb) {
    val baseline = baselineKeys(db)
    val connection = db.connect()
    val fixture = LoadtestFixture(connection)
    val fake = fixture.footprint(fixture.user("loadtest-fixture-a"), synthetic = true)
    val real = fixture.footprint(fixture.user("4000000001"), synthetic = false)

    init {
        fixture.crossRows(fake, real)
    }
}

// AT-002, AT-003, AT-004, AT-006
class LoadtestCleanupDockerTest : BehaviorSpec({
    Given("모든 정리 대상 표에 가짜 행, 실제 행, 그 둘이 섞인 행이 있고 적재 도구 데이터도 있으면") {
        val db = LoadtestDb.migrated()
        val data = MixedData(db)
        db.cli("seed", "--users", "8", "--messages-per-party", "3", "--confirm", db.name).exit shouldBe ExitCode.OK

        When("cleanup을 청크 크기 1로 실행하면") {
            val run = db.cli("cleanup", "--parties-per-tx", "1", "--users-per-tx", "1", "--confirm", db.name)

            Then("가짜 행이 사용자 행까지 모두 지워지고 실제 행은 키 단위로 그대로 남는다") {
                withClue(run.output) { run.exit shouldBe ExitCode.OK }
                run.output shouldContain "cleanup verified"
                data.fixture.fake.byTable.keys shouldBe CLEANUP_TABLES.toSet()
                // The comparison printed after deleting: synthetic left, real before, still present, missing, new.
                val printed = run.output.lines().map { it.trim().split(Regex("\\s+")) }.associateBy { it[0] }
                for (table in CLEANUP_TABLES) {
                    val real = "${data.baseline.getValue(table).size + data.fixture.real.of(table).size}"
                    withClue("report line of $table") { printed[table] shouldBe listOf(table, "0", real, real, "0", "0") }
                }
                for (table in CLEANUP_TABLES) {
                    val now = db.keys(table)
                    withClue("synthetic rows left in $table") { now.intersect(data.fixture.fake.of(table)).shouldBeEmpty() }
                    withClue("real rows of $table") { now shouldBe data.baseline.getValue(table) + data.fixture.real.of(table) }
                }
                data.fixture.realOwned.byTable.keys shouldContainAll listOf("chat_message", "party_application", "user_party")
                data.connection.queryLong("SELECT COUNT(*) FROM user_social_account WHERE external_id LIKE 'loadtest-%'") shouldBe 0
            }
        }
    }

    Given("가짜와 실제가 섞인 데이터에서 plan을 실행하면") {
        val db = LoadtestDb.migrated()
        val data = MixedData(db)
        val before = db.checksums()
        val run = db.cli("plan")

        Then("아무것도 쓰지 않고 표별 가짜, 실제 사용자가 만든 가짜, 실제 행 수가 고정물과 맞다") {
            withClue(run.output) { run.exit shouldBe ExitCode.OK }
            db.checksums() shouldBe before
            val printed = run.output.lines().map { it.trim().split(Regex("\\s+")) }.associateBy { it[0] }
            for (table in CleanupTables.ALL) {
                val realOwned = if (table.tracksRealOwned) "${data.fixture.realOwned.of(table.name).size}" else "-"
                val real = data.baseline.getValue(table.name).size + data.fixture.real.of(table.name).size
                val expected = listOf(table.name, "${data.fixture.fake.of(table.name).size}", realOwned, "$real")
                withClue(table.name) { printed[table.name] shouldBe expected }
            }
        }
    }

    Given("확인 인자가 없거나 다른 DB 이름이면") {
        val db = LoadtestDb.migrated()
        MixedData(db)
        val before = db.checksums()

        Then("seed와 cleanup은 아무것도 쓰지 않고 거부한다") {
            for (args in listOf(listOf("cleanup"), listOf("cleanup", "--confirm", "other"), listOf("seed", "--users", "4"))) {
                val run = db.cli(*args.toTypedArray())
                withClue("$args: ${run.output}") { run.exit shouldBe ExitCode.REFUSED }
                run.output shouldContain "Nothing written"
            }
            db.checksums() shouldBe before
        }
        Then("접속 정보가 없으면 사용법 오류로 끝난다") {
            LoadtestDataCli.run(listOf("plan"), emptyMap(), System.out) shouldBe ExitCode.USAGE
        }
    }

    Given("실제 데이터를 망가뜨릴 상태가 있으면") {
        val blockers = mapOf(
            "JOINED member of a real party" to { data: MixedData ->
                // crossRows left the synthetic user as a LEFT member of the real party.
                data.fixture.execute("UPDATE user_party SET member_status = 'JOINED' WHERE party_id = ? AND user_id = ?", data.real.party, data.fake.user)
            },
            "real party links a synthetic plan" to { data: MixedData ->
                data.fixture.execute("UPDATE party SET plan_id = ? WHERE id = ?", data.fake.plan, data.real.party)
            },
            "real post links a synthetic plan" to { data: MixedData ->
                data.fixture.execute("UPDATE post SET plan_id = ? WHERE id = ?", data.fake.plan, data.real.post)
            },
        )
        for ((message, makeBlocker) in blockers) {
            When("$message 이면") {
                val db = LoadtestDb.migrated()
                makeBlocker(MixedData(db))
                val before = db.checksums()
                val run = db.cli("cleanup", "--confirm", db.name)

                Then("cleanup은 그 행을 알리고 아무것도 지우지 않는다") {
                    withClue(run.output) { run.exit shouldBe ExitCode.REFUSED }
                    run.output shouldContain message
                    run.output shouldContain "nothing deleted"
                    db.checksums() shouldBe before
                }
            }
        }
    }

    Given("정리 도중 실제 사용자가 행 하나를 지우고 하나를 만들면") {
        val db = LoadtestDb.migrated()
        val data = MixedData(db)
        val removed = data.fixture.real.of("notification").single()
        // Stands in for live traffic: fires while cleanup deletes the synthetic party.
        db.rootConnection().use { root ->
            root.update(
                """
                CREATE TRIGGER live_traffic AFTER DELETE ON party FOR EACH ROW
                BEGIN
                    DELETE FROM notification WHERE id = $removed;
                    INSERT INTO notification (uuid, type, message, reference_id, user_id) VALUES (UUID(), 1, 'live', 0, ${data.real.user});
                END
                """.trimIndent(),
            )
        }
        val run = db.cli("cleanup", "--confirm", db.name)

        Then("새 실제 행은 참고로, 사라진 실제 행은 실패로 보고한다") {
            run.exit shouldBe ExitCode.REFUSED
            // The run prints the counts before deleting first and the comparison after deleting last.
            val notification = run.output.lines().last { it.startsWith("notification ") }.trim().split(Regex("\\s+"))
            notification shouldBe listOf("notification", "0", "1", "0", "1", "1")
            run.output shouldContain "missing real rows in notification: $removed"
            run.output shouldContain "cleanup check FAILED"
        }
    }
})
