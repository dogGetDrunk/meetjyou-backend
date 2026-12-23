package com.dogGetDrunk.meetjyou.version

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * AT-005: a /check that runs while an admin write is still uncommitted rebuilds the summary from the
 * old committed rows. The write must evict the cache only after its commit, or that stale summary
 * stays cached until the next write and a forced update never reaches the apps.
 * No test-managed transaction (NOT_SUPPORTED): the writer's own transaction has to really commit
 * for afterCommit to run, and the /check runs on another thread with its own connection.
 */
@DataJpaTest(showSql = false)
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = ["spring.datasource.url=$H2_URL"])
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AppVersionCacheCommitTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var appVersionRepository: AppVersionRepository
    @Autowired private lateinit var platformStoreUrlRepository: PlatformStoreUrlRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

    init {
        extensions(SpringExtension())

        given("AT-005 강제 업데이트를 켜는 트랜잭션이 아직 커밋 전일 때") {
            `when`("그 사이 다른 스레드의 /check 가 옛 값으로 캐시를 다시 채우고 쓰기가 커밋되면") {
                then("커밋 뒤 /check 는 새 값을 보여준다") {
                    // A fresh service per run: its cache starts empty, whatever ran before.
                    val service = AppVersionService(appVersionRepository, platformStoreUrlRepository)
                    tx.executeWithoutResult {
                        appVersionRepository.save(
                            AppVersion(
                                platform = Platform.IOS, version = LATEST, forceUpdate = false, storeReleased = true,
                            )
                        )
                    }
                    service.checkVersion(Platform.IOS, CLIENT).updateRequired shouldBe false

                    val written = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    val executor = Executors.newFixedThreadPool(2)
                    try {
                        val writer = executor.submit<Result<Unit>> {
                            runCatching {
                                tx.executeWithoutResult {
                                    service.setForceUpdate(LATEST, Platform.IOS, true)
                                    written.countDown()
                                    val released = release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                                    check(released) { "writer release timed out" }
                                }
                            }
                        }
                        written.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true

                        val duringWrite = executor.submit<Boolean> {
                            service.checkVersion(Platform.IOS, CLIENT).updateRequired
                        }.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        duringWrite shouldBe false

                        release.countDown()
                        writer.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).getOrThrow()
                    } finally {
                        release.countDown()
                        executor.shutdownNow()
                    }

                    service.checkVersion(Platform.IOS, CLIENT).updateRequired shouldBe true
                }
            }
        }
    }

    private companion object {
        const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"
        const val LATEST = "2.0.0"
        const val CLIENT = "1.0.0"
        const val TIMEOUT_SECONDS = 10L
    }
}

// Used by this configuration alone: a second live context on the same name fails to start (H2DatabaseOwnership).
private const val H2_URL = "jdbc:h2:mem:appversioncache;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"
