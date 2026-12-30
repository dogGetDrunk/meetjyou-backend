package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.sql.Connection
import java.sql.SQLException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** Check branch only: does changing an application's status take a lock on its post row? */
class StatusUpdatePostLockProbeDockerTest : BehaviorSpec({
    val mysql = SharedMySql.newMigratedDatabase()

    fun Connection.run(sql: String) = createStatement().use { it.execute(sql) }

    fun transaction(): Connection = mysql.rootConnection().apply {
        run("SET SESSION innodb_lock_wait_timeout = 3")
        autoCommit = false
    }

    beforeSpec {
        mysql.rootConnection().use {
            it.run("CREATE TABLE probe_post (id INT PRIMARY KEY) ENGINE = InnoDB")
            it.run(
                """
                CREATE TABLE probe_application (
                    id BIGINT PRIMARY KEY, post_id INT NOT NULL, status VARCHAR(10) NOT NULL, note VARCHAR(500) NULL,
                    CONSTRAINT fk_probe_post FOREIGN KEY (post_id) REFERENCES probe_post (id),
                    INDEX idx_probe_post_status (post_id, status)
                ) ENGINE = InnoDB
                """.trimIndent(),
            )
            it.run("INSERT INTO probe_post (id) VALUES (1)")
            it.run("INSERT INTO probe_application (id, post_id, status) VALUES (1, 1, 'PENDING')")
        }
    }

    given("another transaction holds the post row") {
        then("a status change times out waiting, a note change does not") {
            transaction().use { holder ->
                holder.run("SELECT id FROM probe_post WHERE id = 1 FOR UPDATE")
                transaction().use { writer ->
                    writer.run("UPDATE probe_application SET note = 'x' WHERE id = 1")
                    val error = shouldThrow<SQLException> {
                        writer.run("UPDATE probe_application SET status = 'REJECTED' WHERE id = 1")
                    }
                    error.errorCode shouldBe LOCK_WAIT_TIMEOUT
                    writer.rollback()
                }
                holder.rollback()
            }
        }
    }

    given("reject holds the application and cancel holds the post and waits for the application") {
        then("the status change deadlocks and MySQL rolls back the cancel") {
            transaction().use { reject ->
                transaction().use { cancel ->
                    reject.run("SELECT id FROM probe_application WHERE id = 1 FOR UPDATE")
                    cancel.run("SELECT id FROM probe_post WHERE id = 1 FOR UPDATE")
                    val waiting = CompletableFuture.supplyAsync {
                        runCatching { cancel.run("SELECT id FROM probe_application WHERE id = 1 FOR UPDATE") }
                    }
                    Thread.sleep(QUEUE_MILLIS)
                    val rejected = runCatching {
                        reject.run("UPDATE probe_application SET status = 'REJECTED' WHERE id = 1")
                    }
                    val cancelled = waiting.get(WAIT_SECONDS, TimeUnit.SECONDS)
                    val codes = listOf(rejected, cancelled).map { (it.exceptionOrNull() as SQLException?)?.errorCode }
                    codes shouldBe listOf(null, DEADLOCK)
                    reject.rollback()
                    cancel.rollback()
                }
            }
        }
    }
}) {
    companion object {
        private const val LOCK_WAIT_TIMEOUT = 1205
        private const val DEADLOCK = 1213
        private const val QUEUE_MILLIS = 1_000L
        private const val WAIT_SECONDS = 10L
    }
}
