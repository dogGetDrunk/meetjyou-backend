package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshToken
import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshTokenRepository
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.CustomJwtException
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.RefreshTokenReuseDetectedException
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.assertWaitedOnLock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.mockk
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Bean
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * Runs refresh-token rotation and logout against a real MySQL, two transactions at a time. H2
 * neither locks nor snapshots like InnoDB, so these races can only be checked here. The holder
 * transaction does its work and stays open until the contender is seen waiting on a lock in
 * performance_schema.data_lock_waits, which makes every interleaving deterministic.
 *
 * UserAuthService is a Spring bean here (not built by hand) so its own @Transactional rules,
 * rollback rules included, apply to the contender exactly as in production.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@ContextConfiguration(classes = [RefreshTokenRotationConcurrencyDockerTest.Config::class])
class RefreshTokenRotationConcurrencyDockerTest : BehaviorSpec() {

    // Only the user and refresh-token packages: the application class's
    // @ConfigurationPropertiesScan would bind properties classes this slice has no values for.
    // Plain class named by @ContextConfiguration, not a @Configuration: component scanning of the full
    // application contexts in this source set would pick that up and swap in the mocked services below.
    @EntityScan(basePackageClasses = [User::class, RefreshToken::class])
    @EnableJpaRepositories(basePackageClasses = [UserRepository::class, RefreshTokenRepository::class])
    class Config {
        @Bean
        fun jwtProvider() = JwtProvider(JWT_SECRET, ACCESS_EXPIRATION_MILLIS, REFRESH_EXPIRATION_MILLIS, ISSUER)

        @Bean
        fun userAuthService(
            userRepository: UserRepository,
            refreshTokenRepository: RefreshTokenRepository,
            jwtProvider: JwtProvider,
            transactionManager: PlatformTransactionManager,
        ) = UserAuthService(
            socialVerifierRegistry = mockk(relaxed = true),
            userRepository = userRepository,
            jwtProvider = jwtProvider,
            refreshTokenRepository = refreshTokenRepository,
            tokenPairIssuer = TokenPairIssuer(jwtProvider, refreshTokenRepository),
            transactionTemplate = TransactionTemplate(transactionManager),
            rotationOverlapSeconds = ROTATION_OVERLAP_SECONDS,
        )
    }

    @Autowired
    private lateinit var sut: UserAuthService

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var dataSource: DataSource

    private val sequence = AtomicInteger()
    private val tx by lazy { TransactionTemplate(transactionManager) }
    private val jdbc by lazy { JdbcTemplate(dataSource) }

    private fun seedUser(): User {
        val n = sequence.incrementAndGet()
        return userRepository.save(User(email = null, nickname = "rt$n", authProvider = AuthProvider.KAKAO, externalId = "rt-$n"))
    }

    /**
     * Stores a fresh refresh token for [user] in a new session, as a login would, and returns the
     * raw JWT. [sessionId] null stores a token as issued before session ids existed.
     */
    private fun issueInitialToken(user: User, sessionId: UUID? = UUID.randomUUID()): String {
        val generated = jwtProvider.generateRefreshToken(user.uuid)
        refreshTokenRepository.save(
            RefreshToken(jti = generated.jti.toString(), user = user, expiresAt = generated.expiresAt, sessionId = sessionId)
        )
        return generated.token
    }

    private fun issueLegacyToken(user: User): String = issueInitialToken(user, sessionId = null)

    /** Rotates [times] times from [rawRefreshToken] and returns every token of the chain, oldest first. */
    private fun rotateChain(rawRefreshToken: String, times: Int): List<String> {
        val chain = mutableListOf(rawRefreshToken)
        repeat(times) { chain.add(rotate(chain.last())) }
        return chain
    }

    private fun sessionOf(rawRefreshToken: String): String =
        jdbc.queryForObject(SELECT_SESSION_ID, String::class.java, jtiOf(rawRefreshToken)) ?: error("no session id")

    private fun validTokenCountInSession(sessionId: String): Int =
        jdbc.queryForObject(COUNT_VALID_TOKENS_IN_SESSION, Int::class.java, sessionId) ?: 0

    // Moves the token's rotation out of the grace window, so presenting it again is plain reuse.
    private fun ageRevocation(rawRefreshToken: String) {
        jdbc.update(AGE_REVOCATION, jtiOf(rawRefreshToken))
    }

    private fun rotate(rawRefreshToken: String): String = sut.refreshToken(rawRefreshToken).refreshToken

    private fun validTokenCount(user: User): Int =
        jdbc.queryForObject(COUNT_VALID_TOKENS, Int::class.java, user.id) ?: 0

    private fun replacedByOf(rawRefreshToken: String): String? =
        jdbc.queryForObject(SELECT_REPLACED_BY, String::class.java, jwtProvider.getJti(rawRefreshToken))

    private fun jtiOf(rawRefreshToken: String): String = jwtProvider.getJti(rawRefreshToken)

    private class Contention(val contender: Result<Unit>, val contenderWaitedOnLock: Boolean)

    /**
     * Runs [holder] in a transaction kept open until [contender] waits on a lock (or
     * [maxLockWaitMillis] passes), then commits the holder and reports how the contender ended.
     * The contender runs outside any test transaction so the service's own one decides commit
     * or rollback.
     */
    private fun contend(holder: () -> Unit, contender: () -> Unit, maxLockWaitMillis: Long = LOCK_WAIT_TIMEOUT_MILLIS): Contention {
        val holderReady = CountDownLatch(1)
        val release = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val holderDone = executor.submit {
                tx.executeWithoutResult {
                    holder()
                    holderReady.countDown()
                    release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                }
            }
            holderReady.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
            val contenderDone = executor.submit<Result<Unit>> { runCatching { contender() } }
            val waited = awaitLockWait(maxLockWaitMillis)
            release.countDown()
            holderDone.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            return Contention(contenderDone.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), waited)
        } finally {
            executor.shutdownNow()
        }
    }

    // performance_schema needs more than the app user's privileges. data_lock_waits, not
    // innodb_trx.trx_state: the latter is a cached view and missed a real wait in CI (#200).
    private fun awaitLockWait(maxMillis: Long): Boolean {
        val deadline = System.currentTimeMillis() + maxMillis
        while (System.currentTimeMillis() < deadline) {
            if (mysql.countLockWaits() >= 1) return true
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
        return false
    }

    companion object {
        private val mysql = SharedMySql.newDatabase()

        @JvmStatic
        @DynamicPropertySource
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.datasource.hikari.minimum-idle") { POOL_SIZE }
        }

        private const val JWT_SECRET = "ZG9ja2VyLXRlc3Qtc2VjcmV0LWtleS0wMTIzNDU2Nzg5YWJjZGVm"
        private const val ISSUER = "meetjyou-docker-test"
        private const val ACCESS_EXPIRATION_MILLIS = 1_800_000L
        private const val REFRESH_EXPIRATION_MILLIS = 2_592_000_000L
        private const val ROTATION_OVERLAP_SECONDS = 30L
        private const val POOL_SIZE = 5
        private const val TIMEOUT_SECONDS = 30L
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 10_000L
        private const val POLL_INTERVAL_MILLIS = 50L
        private const val COUNT_VALID_TOKENS =
            "SELECT COUNT(*) FROM refresh_token WHERE user_id = ? AND revoked = FALSE AND expires_at > NOW()"
        private const val SELECT_REPLACED_BY = "SELECT replaced_by_jti FROM refresh_token WHERE jti = ?"
        private const val SELECT_SESSION_ID = "SELECT session_id FROM refresh_token WHERE jti = ?"
        private const val COUNT_VALID_TOKENS_IN_SESSION =
            "SELECT COUNT(*) FROM refresh_token WHERE session_id = ? AND revoked = FALSE AND expires_at > NOW()"
        private const val AGE_REVOCATION =
            "UPDATE refresh_token SET revoked_at = NOW() - INTERVAL 60 SECOND WHERE jti = ?"

        // More rotations than the legacy logout chain walk follows (MAX_CHAIN_HOPS = 10).
        private const val LONG_CHAIN_ROTATIONS = 12

        // The newest row for a user: the token the rotation chain currently ends at.
        private const val SELECT_HEAD_JTI = "SELECT jti FROM refresh_token WHERE user_id = ? ORDER BY id DESC LIMIT 1"
    }

    init {
        extensions(SpringExtension())

        given("유효한 refresh token A 하나로") {
            `when`("refresh를 동시에 두 번 요청하면") {
                then("둘 다 성공하지만 살아있는 토큰은 하나만 남는다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)

                    val contention = contend(
                        holder = { sut.refreshToken(a) },
                        contender = { sut.refreshToken(a) },
                    )

                    contention.contender.getOrThrow()
                    validTokenCount(user) shouldBe 1
                    assertWaitedOnLock(contention.contenderWaitedOnLock, contention.contender)
                }
            }
        }

        given("A가 방금 B로 회전된 상태에서") {
            `when`("A의 grace 재시도가 먼저 잡고 B의 refresh가 겹치면") {
                then("B refresh는 재시도가 만든 토큰에서 다시 회전해 살아있는 토큰이 하나만 남는다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)
                    val b = rotate(a)

                    val contention = contend(
                        holder = { sut.refreshToken(a) },
                        contender = { sut.refreshToken(b) },
                    )

                    contention.contender.getOrThrow()
                    validTokenCount(user) shouldBe 1
                    assertWaitedOnLock(contention.contenderWaitedOnLock, contention.contender)
                }
            }

            `when`("B의 refresh가 먼저 잡고 A의 grace 재시도가 겹치면") {
                then("재시도는 이미 소비된 B를 보고 탈취로 처리되어 살아있는 토큰이 없다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)
                    val b = rotate(a)

                    val contention = contend(
                        holder = { sut.refreshToken(b) },
                        contender = { sut.refreshToken(a) },
                    )

                    contention.contender.exceptionOrNull().shouldBeInstanceOf<CustomJwtException>()
                    validTokenCount(user) shouldBe 0
                    assertWaitedOnLock(contention.contenderWaitedOnLock, contention.contender)
                }
            }
        }

        given("세션 S에서 A가 12번 회전됐고 같은 유저의 다른 세션 X가 있을 때") {
            `when`("A를 다시 쓰면") {
                then("재사용 탐지로 S의 토큰만 모두 폐기된 채 커밋되고 X는 계속 refresh된다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)
                    val x = issueInitialToken(user)
                    rotateChain(a, LONG_CHAIN_ROTATIONS)

                    shouldThrow<RefreshTokenReuseDetectedException> { sut.refreshToken(a) }

                    validTokenCountInSession(sessionOf(a)) shouldBe 0
                    validTokenCount(user) shouldBe 1
                    rotate(x)
                }
            }
        }

        given("세션 번호 없는 옛 토큰 A가 B → C로 회전됐고 같은 유저의 다른 세션 X가 있을 때") {
            `when`("A를 다시 쓰면") {
                then("지금처럼 그 유저의 토큰이 모두 폐기된다") {
                    val user = seedUser()
                    val a = issueLegacyToken(user)
                    issueInitialToken(user)
                    rotateChain(a, 2)

                    shouldThrow<RefreshTokenReuseDetectedException> { sut.refreshToken(a) }

                    validTokenCount(user) shouldBe 0
                }
            }
        }

        given("세션 S의 머리 토큰 B와 grace window를 벗어난 옛 토큰 A가 있을 때") {
            `when`("B의 refresh가 먼저 잡고 A의 재사용이 겹치면") {
                then("재사용 폐기가 refresh가 만든 새 토큰까지 덮어 S에 쓸 수 있는 토큰이 남지 않는다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)
                    val x = issueInitialToken(user)
                    val b = rotate(a)
                    ageRevocation(a)

                    val contention = contend(
                        holder = { sut.refreshToken(b) },
                        contender = { sut.refreshToken(a) },
                    )

                    contention.contender.exceptionOrNull().shouldBeInstanceOf<RefreshTokenReuseDetectedException>()
                    validTokenCountInSession(sessionOf(a)) shouldBe 0
                    assertWaitedOnLock(contention.contenderWaitedOnLock, contention.contender)
                    rotate(x)
                }
            }

            `when`("A의 재사용이 먼저 잡고 B의 refresh가 겹치면") {
                then("refresh는 폐기된 B를 보고 재사용으로 실패해 S에 쓸 수 있는 토큰이 남지 않는다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)
                    val x = issueInitialToken(user)
                    val b = rotate(a)
                    ageRevocation(a)

                    val contention = contend(
                        // The reuse fails on purpose; noRollbackFor keeps the holder transaction
                        // committable, as it is in production.
                        holder = { runCatching { sut.refreshToken(a) } },
                        contender = { sut.refreshToken(b) },
                    )

                    contention.contender.exceptionOrNull().shouldBeInstanceOf<RefreshTokenReuseDetectedException>()
                    validTokenCountInSession(sessionOf(a)) shouldBe 0
                    assertWaitedOnLock(contention.contenderWaitedOnLock, contention.contender)
                    rotate(x)
                }
            }
        }

        given("유효한 refresh token A로") {
            `when`("refresh와 logout이 겹치면") {
                then("refresh가 만든 새 토큰까지 폐기되고 체인 연결은 유지된다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)

                    val contention = contend(
                        holder = { sut.refreshToken(a) },
                        contender = { sut.logout(a) },
                    )

                    contention.contender.getOrThrow()
                    validTokenCount(user) shouldBe 0
                    assertWaitedOnLock(contention.contenderWaitedOnLock, contention.contender)
                    replacedByOf(a) shouldBe jdbc.queryForObject(SELECT_HEAD_JTI, String::class.java, user.id)
                }
            }
        }

        given("세션 번호 없는 옛 토큰 A로") {
            `when`("refresh와 logout이 겹치면") {
                then("logout이 체인을 따라가 refresh가 만든 새 토큰까지 폐기하고 체인 연결은 유지된다") {
                    val user = seedUser()
                    val a = issueLegacyToken(user)

                    val contention = contend(
                        holder = { sut.refreshToken(a) },
                        contender = { sut.logout(a) },
                    )

                    contention.contender.getOrThrow()
                    validTokenCount(user) shouldBe 0
                    assertWaitedOnLock(contention.contenderWaitedOnLock, contention.contender)
                    replacedByOf(a) shouldBe jdbc.queryForObject(SELECT_HEAD_JTI, String::class.java, user.id)
                }
            }
        }

        given("세션 S에서 A가 12번 회전됐고 같은 유저의 다른 세션 X가 있을 때") {
            `when`("A로 logout하면") {
                then("S의 체인 끝까지 폐기되고 A → B 연결은 지워지지 않으며 X는 계속 refresh된다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)
                    val x = issueInitialToken(user)
                    val chain = rotateChain(a, LONG_CHAIN_ROTATIONS)

                    sut.logout(a)

                    validTokenCountInSession(sessionOf(a)) shouldBe 0
                    replacedByOf(a) shouldBe jtiOf(chain[1])
                    rotate(x)
                }
            }

            `when`("로그아웃한 토큰으로 다시 refresh하면") {
                then("재사용으로 실패하고 X는 계속 refresh된다") {
                    val user = seedUser()
                    val a = issueInitialToken(user)
                    val x = issueInitialToken(user)
                    val head = rotateChain(a, LONG_CHAIN_ROTATIONS).last()
                    sut.logout(head)

                    shouldThrow<RefreshTokenReuseDetectedException> { sut.refreshToken(head) }

                    validTokenCount(user) shouldBe 1
                    rotate(x)
                }
            }
        }

        given("세션 번호 없는 옛 토큰 A가 이미 B로 회전된 상태에서") {
            `when`("A로 logout하면") {
                then("체인을 따라가 B도 폐기되고 A → B 연결은 지워지지 않는다") {
                    val user = seedUser()
                    val a = issueLegacyToken(user)
                    val b = rotate(a)

                    sut.logout(a)

                    validTokenCount(user) shouldBe 0
                    replacedByOf(a) shouldBe jtiOf(b)
                }
            }
        }
    }
}

