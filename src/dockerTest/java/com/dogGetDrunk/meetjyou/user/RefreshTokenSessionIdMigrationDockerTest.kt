package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.support.MySqlDatabase
import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID
import org.flywaydb.core.Flyway

/**
 * V57 adds refresh_token.session_id while refresh tokens issued before it are still in use. The
 * H2 test schema is generated from the entities and never runs Flyway, so only MySQL shows that
 * the migration applies over existing rows and leaves them without a session (the legacy,
 * user-wide revocation path).
 */
class RefreshTokenSessionIdMigrationDockerTest : BehaviorSpec({
    val mysql = SharedMySql.newDatabase()

    beforeSpec {
        migrate(mysql, target = VERSION_BEFORE_SESSION_ID)
        connect(mysql).use { connection -> insertUserWithRefreshToken(connection) }
        migrate(mysql, target = VERSION_SESSION_ID)
    }

    Given("V57 이전에 발급된 refresh token 행은") {
        When("V57이 적용되면") {
            Then("세션 번호 없이 남는다") {
                connect(mysql).use { connection ->
                    readSessionId(connection, LEGACY_JTI) shouldBe null
                }
            }
        }
    }

    Given("V57 이후 refresh_token 테이블은") {
        When("세션 번호 인덱스를 조회하면") {
            Then("session_id 칼럼에 인덱스가 있다") {
                connect(mysql).use { connection ->
                    countSessionIdIndexColumns(connection) shouldBe 1
                }
            }
        }
    }
})

// The Flyway version right before the session_id migration, and that migration itself.
private const val VERSION_BEFORE_SESSION_ID = "56"
private const val VERSION_SESSION_ID = "57"
private const val USER_ID = 20L
private val LEGACY_JTI = UUID.randomUUID().toString()

private val INSERT_USER = """
    INSERT INTO user (id, uuid, email, nickname, auth_provider, external_id, role, status)
    VALUES (?, ?, NULL, 'legacyrt', 'KAKAO', 'kakao-legacy-rt', 'USER', 'NORMAL')
""".trimIndent()

private val INSERT_REFRESH_TOKEN = """
    INSERT INTO refresh_token (jti, user_id, expires_at, revoked)
    VALUES (?, ?, NOW() + INTERVAL 30 DAY, FALSE)
""".trimIndent()

private const val SELECT_SESSION_ID = "SELECT session_id FROM refresh_token WHERE jti = ?"
private val COUNT_SESSION_ID_INDEX_COLUMNS = """
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'refresh_token'
      AND index_name = 'idx_refresh_token_session_id' AND column_name = 'session_id'
""".trimIndent()

private fun migrate(mysql: MySqlDatabase, target: String) {
    Flyway.configure()
        .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
        .target(target)
        .load()
        .migrate()
}

private fun connect(mysql: MySqlDatabase): Connection =
    DriverManager.getConnection(mysql.jdbcUrl, mysql.username, mysql.password)

private fun insertUserWithRefreshToken(connection: Connection) {
    connection.prepareStatement(INSERT_USER).use { statement ->
        statement.setLong(1, USER_ID)
        statement.setString(2, UUID.randomUUID().toString())
        statement.executeUpdate()
    }
    connection.prepareStatement(INSERT_REFRESH_TOKEN).use { statement ->
        statement.setString(1, LEGACY_JTI)
        statement.setLong(2, USER_ID)
        statement.executeUpdate()
    }
}

private fun readSessionId(connection: Connection, jti: String): String? =
    connection.prepareStatement(SELECT_SESSION_ID).use { statement ->
        statement.setString(1, jti)
        statement.executeQuery().use { rows ->
            rows.next()
            rows.getString(1)
        }
    }

private fun countSessionIdIndexColumns(connection: Connection): Int =
    connection.prepareStatement(COUNT_SESSION_ID_INDEX_COLUMNS).use { statement ->
        statement.executeQuery().use { rows ->
            rows.next()
            rows.getInt(1)
        }
    }
