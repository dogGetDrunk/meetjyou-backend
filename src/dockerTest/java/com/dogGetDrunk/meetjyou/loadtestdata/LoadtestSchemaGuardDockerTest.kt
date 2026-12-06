package com.dogGetDrunk.meetjyou.loadtestdata

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

// AT-005
class LoadtestSchemaGuardDockerTest : BehaviorSpec({
    Given("Flyway가 만든 현재 스키마이면") {
        val db = LoadtestDb.migrated()

        Then("정리 대상 표를 가리키는 외래키가 모두 선언되어 있다") {
            val result = db.connect().use { SchemaGuard(it, SqlCatalog.load()).check() }
            withClue("undeclared ${result.undeclared}, vanished ${result.vanished}") { result.passed.shouldBeTrue() }
        }
    }

    Given("정리 대상 표를 가리키는 외래키가 새로 생기면") {
        val changes = mapOf(
            "loadtest_probe.user_id -> user" to
                "CREATE TABLE loadtest_probe (id INT PRIMARY KEY, user_id INT NOT NULL, FOREIGN KEY (user_id) REFERENCES `user` (id))",
            "loadtest_probe.party_id -> party" to
                "CREATE TABLE loadtest_probe (id INT PRIMARY KEY, party_id INT NOT NULL, FOREIGN KEY (party_id) REFERENCES party (id))",
            "loadtest_probe.room_id -> chat_room" to
                "CREATE TABLE loadtest_probe (id INT PRIMARY KEY, room_id INT NOT NULL, FOREIGN KEY (room_id) REFERENCES chat_room (room_id))",
            "notification.party_id -> party" to
                "ALTER TABLE notification ADD COLUMN party_id INT NULL, ADD FOREIGN KEY (party_id) REFERENCES party (id)",
        )
        for ((edge, ddl) in changes) {
            When("$edge 이면") {
                val db = LoadtestDb.migrated()
                val connection = db.connect()
                val fixture = LoadtestFixture(connection)
                fixture.footprint(fixture.user("loadtest-guard"), synthetic = true)
                connection.update(ddl)
                val before = db.checksums()
                val cleanup = db.cli("cleanup", "--confirm", db.name)
                val plan = db.cli("plan")

                Then("plan과 cleanup이 그 외래키를 알리고 실패하며 아무것도 지우지 않는다") {
                    withClue(cleanup.output) { cleanup.exit shouldBe ExitCode.REFUSED }
                    cleanup.output shouldContain "undeclared foreign key $edge"
                    cleanup.output shouldContain "nothing deleted"
                    withClue(plan.output) { plan.exit shouldBe ExitCode.REFUSED }
                    plan.output shouldContain "undeclared foreign key $edge"
                    db.checksums() shouldBe before
                }
            }
        }
    }
})
