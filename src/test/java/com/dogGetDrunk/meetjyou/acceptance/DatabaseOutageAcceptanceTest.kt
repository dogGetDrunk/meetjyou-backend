package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.GlobalExceptionHandler
import com.dogGetDrunk.meetjyou.common.exception.isDatabaseConnectionFailure
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.io.Decoders
import io.jsonwebtoken.security.Keys
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.hibernate.exception.JDBCConnectionException
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.web.client.RestTemplateBuilder
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.dao.QueryTimeoutException
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.jdbc.BadSqlGrammarException
import org.springframework.jdbc.CannotGetJdbcConnectionException
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.transaction.TransactionSystemException
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.sql.Connection
import java.sql.SQLException
import java.sql.SQLNonTransientConnectionException
import java.sql.SQLRecoverableException
import java.sql.SQLTimeoutException
import java.sql.SQLTransientConnectionException
import java.util.Date
import java.util.UUID
import java.util.function.Supplier
import javax.sql.DataSource

/**
 * AC1..AC5, AC28: HTTP responses and operational alerts when DB connections cannot be acquired vs
 * invalid tokens vs non-connection DB failures, plus cyclic cause-chain safety.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.connection-timeout=500",
    ],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    DiscordAlertService::class,
)
class DatabaseOutageAcceptanceTest : BehaviorSpec() {
    @LocalServerPort private var port: Int = 0
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var discordAlertService: DiscordAlertService

    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }

    // Avoid Apache HttpClient 5's automatic retry on HTTP 503 so each call hits the server once.
    private val noRetryRest by lazy {
        val factory = SimpleClientHttpRequestFactory()
        TestRestTemplate(
            RestTemplateBuilder()
                .rootUri("http://localhost:$port")
                .requestFactory(Supplier { factory }),
        ).also {
            it.restTemplate.requestFactory = factory
            it.restTemplate.messageConverters = rest.restTemplate.messageConverters
            it.restTemplate.errorHandler = rest.restTemplate.errorHandler
        }
    }

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString().take(NICKNAME_LENGTH)
        return userRepository.saveAndFlush(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    private fun withExhaustedPool(block: () -> Unit) {
        val held = mutableListOf<Connection>()
        try {
            repeat(pool.maximumPoolSize) { held += dataSource.connection }
            block()
        } finally {
            held.forEach { runCatching { it.close() } }
        }
    }

    private fun get(path: String, bearerToken: String? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        bearerToken?.let { headers.setBearerAuth(it) }
        return noRetryRest.exchange(path, HttpMethod.GET, HttpEntity<Unit>(headers), String::class.java)
    }

    private fun alertStatuses(): List<Int> =
        Mockito.mockingDetails(discordAlertService).invocations
            .filter { it.method.name == SEND_ALERT_METHOD }
            .map { it.arguments[STATUS_ARG_INDEX] as Int }

    private fun assertDatabaseUnavailable(response: ResponseEntity<String>) {
        response.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        response.body?.contains(ErrorCode.DATABASE_UNAVAILABLE.name) shouldBe true
        alertStatuses() shouldContainExactly listOf(HttpStatus.SERVICE_UNAVAILABLE.value())
    }

    private fun assertPoolOutageForUser(path: String) {
        val user = newUser()
        val token = jwtProvider.generateAccessToken(user.uuid, user.role)
        withExhaustedPool { assertDatabaseUnavailable(get(path, token)) }
    }

    private fun invalidTokens(user: User): List<Pair<String, String>> = listOf(
        "expired" to jwtProvider.generateAccessToken(user.uuid, user.role, EXPIRED_MILLIS),
        "forged" to forgedToken(user.uuid),
        "malformed" to MALFORMED_TOKEN,
        "refresh" to jwtProvider.generateRefreshToken(user.uuid).token,
    )

    private fun forgedToken(userUuid: UUID): String {
        val key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(FORGED_SECRET_BASE64))
        val now = Date()
        return Jwts.builder()
            .issuer(FORGED_ISSUER)
            .subject(userUuid.toString())
            .claim("userUuid", userUuid.toString())
            .claim("token_type", "access")
            .issuedAt(now)
            .expiration(Date(now.time + VALID_LIFETIME_MILLIS))
            .signWith(key, Jwts.SIG.HS256)
            .compact()
    }

    private fun registerPoolOutageCases() {
        given("AC1..AC3 DB 연결을 모두 쓴 상태에서") {
            `when`("캐시에 없는 사용자가 유효한 토큰으로 비공개 경로를 요청하면") {
                then("AC1 503 DATABASE_UNAVAILABLE과 운영 알림 1건을 반환한다") {
                    assertPoolOutageForUser(PRIVATE_PATH)
                }
            }
            `when`("캐시에 없는 사용자가 유효한 토큰으로 DB를 쓰는 공개 조회 경로를 요청하면") {
                then("AC2 503 DATABASE_UNAVAILABLE과 운영 알림 1건을 반환한다") {
                    assertPoolOutageForUser(PUBLIC_DB_READ_PATH)
                }
            }
            `when`("토큰 없이 DB를 쓰는 공개 조회 경로를 요청하면") {
                then("AC3 503 DATABASE_UNAVAILABLE과 운영 알림 1건을 반환한다") {
                    withExhaustedPool { assertDatabaseUnavailable(get(PUBLIC_DB_READ_PATH)) }
                }
            }
        }
    }

    private fun registerRecoveryCases() {
        given("AC5 DB 연결 고갈로 503을 받은 직후") {
            `when`("연결이 돌아온 뒤 같은 토큰으로 다시 요청하면") {
                then("AC5 실패가 캐시에 남지 않고 200으로 응답한다") {
                    val user = newUser()
                    val token = jwtProvider.generateAccessToken(user.uuid, user.role)
                    withExhaustedPool {
                        assertDatabaseUnavailable(get(PRIVATE_PATH, token))
                    }
                    Mockito.reset(discordAlertService)
                    get(PRIVATE_PATH, token).statusCode shouldBe HttpStatus.OK
                    alertStatuses().shouldBeEmpty()
                }
            }
        }
    }

    private fun registerInvalidTokenCases() {
        given("AC4 만료·위조·형식 오류·refresh 토큰이 주어졌을 때") {
            val user = newUser()
            invalidTokens(user).forEach { (kind, token) ->
                `when`("DB 정상 상태에서 $kind 토큰을 보내면") {
                    then("AC4 비공개는 401·알림 없음, 공개 조회는 200·알림 없음이다") {
                        get(PRIVATE_PATH, token).statusCode shouldBe HttpStatus.UNAUTHORIZED
                        get(PUBLIC_DB_READ_PATH, token).statusCode shouldBe HttpStatus.OK
                        alertStatuses().shouldBeEmpty()
                    }
                }
                `when`("DB 연결 고갈 상태에서 $kind 토큰을 보내면") {
                    then("AC4 비공개는 401·알림 없음, 공개 조회는 503 DATABASE_UNAVAILABLE·알림 1건이다") {
                        withExhaustedPool {
                            get(PRIVATE_PATH, token).statusCode shouldBe HttpStatus.UNAUTHORIZED
                            alertStatuses().shouldBeEmpty()
                            assertDatabaseUnavailable(get(PUBLIC_DB_READ_PATH, token))
                        }
                    }
                }
            }
        }
    }

    private fun registerHandlerClassificationCases() {
        given("AC28/AC1 GlobalExceptionHandler가 DB 예외를 분류할 때") {
            connectionFailurePaths().forEach { (label, path) ->
                `when`("$label 예외가 발생하면") {
                    then("AC1 503 DATABASE_UNAVAILABLE과 503 알림을 보낸다") {
                        assertMvcError(
                            path,
                            HttpStatus.SERVICE_UNAVAILABLE,
                            ErrorCode.DATABASE_UNAVAILABLE,
                        )
                    }
                }
            }
            nonConnectionFailurePaths().forEach { (label, path) ->
                `when`("$label 예외가 발생하면") {
                    then("AC28 503이 아닌 500 INTERNAL_SERVER_ERROR와 500 알림을 보낸다") {
                        assertMvcError(
                            path,
                            HttpStatus.INTERNAL_SERVER_ERROR,
                            ErrorCode.INTERNAL_SERVER_ERROR,
                        )
                    }
                }
            }
        }
    }

    private fun registerCyclicCauseChainCases() {
        given("AC28 원인 사슬이 순환할 때") {
            `when`("연결 실패가 없는 순환 사슬을 isDatabaseConnectionFailure로 판별하면") {
                then("AC28 스택 오버플로 없이 false를 반환한다") {
                    val first = RuntimeException("first")
                    val second = RuntimeException("second", first)
                    first.initCause(second)
                    val failure = DataAccessResourceFailureException("cyclic", first)
                    failure.isDatabaseConnectionFailure() shouldBe false
                }
            }
            `when`("연결 실패가 포함된 순환 사슬을 isDatabaseConnectionFailure로 판별하면") {
                then("AC28 스택 오버플로 없이 true를 반환한다") {
                    val conn = SQLRecoverableException("link failure")
                    val wrapper = RuntimeException("wrapper", conn)
                    conn.initCause(wrapper)
                    val failure = DataAccessResourceFailureException("cyclic", wrapper)
                    failure.isDatabaseConnectionFailure() shouldBe true
                }
            }
        }
    }

    private fun buildHandlerMvc(sentStatuses: MutableList<Int>): MockMvc {
        val alertMock = mockk<DiscordAlertService>(relaxed = true) {
            every { sendAlert(any(), any(), any(), any(), any()) } answers {
                sentStatuses += arg<Int>(STATUS_ARG_INDEX)
            }
        }
        return MockMvcBuilders
            .standaloneSetup(FailingDbController())
            .setControllerAdvice(GlobalExceptionHandler(alertMock))
            .build()
    }

    private fun assertMvcError(
        path: String,
        expectedStatus: HttpStatus,
        expectedCode: ErrorCode,
    ) {
        val sentStatuses = mutableListOf<Int>()
        val mvc = buildHandlerMvc(sentStatuses)
        mvc.get(path).andExpect {
            status { isEqualTo(expectedStatus.value()) }
            jsonPath("$.errorCode") { value(expectedCode.name) }
        }
        sentStatuses shouldContainExactly listOf(expectedStatus.value())
    }

    private fun connectionFailurePaths(): List<Pair<String, String>> = listOf(
        "CannotGetJdbcConnectionException" to "/test/db/cannot-get-conn",
        "JDBCConnectionException" to "/test/db/jdbc-conn",
        "SQLTransientConnectionException" to "/test/db/sql-transient-conn",
        "SQLNonTransientConnectionException" to "/test/db/sql-nontransient-conn",
        "SQLRecoverableException" to "/test/db/sql-recoverable",
    )

    private fun nonConnectionFailurePaths(): List<Pair<String, String>> = listOf(
        "BadSqlGrammarException" to "/test/db/bad-sql",
        "TransactionSystemException" to "/test/db/tx-system",
        "QueryTimeoutException" to "/test/db/query-timeout",
    )

    @RestController
    private class FailingDbController {
        @GetMapping("/test/db/cannot-get-conn")
        fun cannotGetConnection(): Unit = throw CannotGetJdbcConnectionException("pool exhausted")

        @GetMapping("/test/db/jdbc-conn")
        fun jdbcConnection(): Unit = throw JDBCConnectionException("conn dropped", SQLException("closed"))

        @GetMapping("/test/db/sql-transient-conn")
        fun transientConnection(): Unit = throw DataAccessResourceFailureException(
            "transient",
            SQLTransientConnectionException("timeout"),
        )

        @GetMapping("/test/db/sql-nontransient-conn")
        fun nonTransientConnection(): Unit = throw DataAccessResourceFailureException(
            "non-transient",
            SQLNonTransientConnectionException("rejected"),
        )

        @GetMapping("/test/db/sql-recoverable")
        fun recoverable(): Unit = throw DataAccessResourceFailureException(
            "comms",
            SQLRecoverableException("link failure"),
        )

        @GetMapping("/test/db/bad-sql")
        fun badSql(): Unit = throw BadSqlGrammarException("select", "SELECT nope", SQLException("syntax error"))

        @GetMapping("/test/db/tx-system")
        fun txSystem(): Unit = throw TransactionSystemException("commit failed")

        @GetMapping("/test/db/query-timeout")
        fun queryTimeout(): Unit = throw QueryTimeoutException("query timed out", SQLTimeoutException("timeout"))
    }

    init {
        extensions(SpringExtension())

        beforeEach { Mockito.reset(discordAlertService) }

        registerPoolOutageCases()
        registerRecoveryCases()
        registerInvalidTokenCases()
        registerHandlerClassificationCases()
        registerCyclicCauseChainCases()
    }

    private companion object {
        const val PRIVATE_PATH = "/api/v1/users/me/notification-settings"
        const val PUBLIC_DB_READ_PATH = "/api/v1/notices"
        const val NICKNAME_LENGTH = 10
        const val EXPIRED_MILLIS = -60_000L
        const val VALID_LIFETIME_MILLIS = 60_000L
        const val MALFORMED_TOKEN = "not-a-jwt"
        const val FORGED_ISSUER = "forged-issuer"
        const val FORGED_SECRET_BASE64 = "Zm9yZ2VkLXNlY3JldC1rZXktZm9yLWFjY2VwdGFuY2UtdGVzdC0xMjM0NTY="
        const val SEND_ALERT_METHOD = "sendAlert"
        const val STATUS_ARG_INDEX = 1
    }
}
