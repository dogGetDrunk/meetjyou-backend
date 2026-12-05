package com.dogGetDrunk.meetjyou.version

import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.assertWaitedOnLock
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * Two admin writes on one app version row never lose each other's change: the write paths read the
 * row with SELECT ... FOR UPDATE, so the second waits and then works on the committed row. Each
 * call runs in its own transaction, as the service proxy runs it in production. MySQL only: H2 is
 * READ COMMITTED and shows no lock wait.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AppVersionLostUpdateDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var appVersionRepository: AppVersionRepository
    @Autowired private lateinit var platformStoreUrlRepository: PlatformStoreUrlRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }
    private val service by lazy { AppVersionService(appVersionRepository, platformStoreUrlRepository) }
    private val versionCounter = AtomicInteger()

    // Both sides are service writes that return the previous value of the column they set.
    private class Outcome(val holder: Result<Boolean>, val contender: Result<Boolean>, val contenderWaitedOnLock: Boolean)

    private fun seed(): String {
        val version = "1.${versionCounter.incrementAndGet()}.0"
        tx.executeWithoutResult {
            appVersionRepository.save(AppVersion(platform = Platform.IOS, version = version, forceUpdate = false))
        }
        return version
    }

    private fun stored(version: String): AppVersion =
        tx.execute { appVersionRepository.findByVersionAndPlatform(version, Platform.IOS) } ?: error("version missing")

    /** [holder] runs and keeps its row lock until [contender] is seen waiting on a lock, then commits. */
    private fun race(holder: () -> Boolean, contender: () -> Boolean): Outcome {
        val locked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val holderResult = executor.submit<Result<Boolean>> {
                runCatching {
                    tx.execute {
                        val value = holder()
                        locked.countDown()
                        check(release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "holder release timed out" }
                        value
                    } ?: error("holder returned nothing")
                }
            }
            locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
            val contenderResult = executor.submit<Result<Boolean>> {
                runCatching { tx.execute { contender() } ?: error("contender returned nothing") }
            }
            val waited = awaitLockWait()
            release.countDown()
            return Outcome(
                holderResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                contenderResult.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                waited,
            )
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    // data_lock_waits, not innodb_trx.trx_state: the latter is a cached view (see CLAUDE.md).
    private fun awaitLockWait(): Boolean {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            if (mysql.countLockWaits() == 1) return true
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
        return false
    }

    init {
        extensions(SpringExtension())

        given("관리자가 강제 업데이트를 켜는 트랜잭션이 버전 행을 잡고 있을 때") {
            `when`("AT-004 같은 버전의 스토어 출시 표시가 동시에 들어오면") {
                then("출시 표시는 행 잠금을 기다린 뒤 반영되고 두 변경이 모두 남는다") {
                    val version = seed()

                    val outcome = race(
                        holder = { service.setForceUpdate(version, Platform.IOS, true) },
                        contender = { service.setStoreReleased(version, Platform.IOS, true) },
                    )

                    assertWaitedOnLock(outcome.contenderWaitedOnLock, outcome.contender)
                    outcome.holder.getOrThrow() shouldBe false
                    outcome.contender.getOrThrow() shouldBe false
                    val row = stored(version)
                    row.forceUpdate shouldBe true
                    row.storeReleased shouldBe true
                }
            }

            `when`("AT-004 같은 버전의 강제 업데이트 끄기가 동시에 들어오면") {
                then("각자 직전 커밋 값을 이전 값으로 돌려받고 늦게 커밋한 값이 남는다") {
                    val version = seed()

                    val outcome = race(
                        holder = { service.setForceUpdate(version, Platform.IOS, true) },
                        contender = { service.setForceUpdate(version, Platform.IOS, false) },
                    )

                    assertWaitedOnLock(outcome.contenderWaitedOnLock, outcome.contender)
                    outcome.holder.getOrThrow() shouldBe false
                    outcome.contender.getOrThrow() shouldBe true
                    stored(version).forceUpdate shouldBe false
                }
            }
        }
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

        private const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"
        private const val POOL_SIZE = 5
        private const val TIMEOUT_SECONDS = 30L
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 10_000L
        private const val POLL_INTERVAL_MILLIS = 50L
    }
}
