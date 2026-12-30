package com.dogGetDrunk.meetjyou.notification

import com.dogGetDrunk.meetjyou.auth.CustomUserPrincipal
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.push.PushToken
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.http.MediaType
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * What H2 cannot show: registrations of one user serialize on a row lock under REPEATABLE READ,
 * and the creation time of an outbox row survives the round trip through a MySQL TIMESTAMP, which
 * the delivery validity period is judged by.
 */
@SpringBootTest(
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class PushDeliveryDockerTest : BehaviorSpec() {
    @Autowired private lateinit var mvc: MockMvc
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var appVersions: AppVersionRepository
    @Autowired private lateinit var tokens: PushTokenRepository
    @Autowired private lateinit var outbox: NotificationOutboxRepository

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString().take(8)
        return users.save(User("$tag@example.com", "u$tag", AuthProvider.KAKAO, tag))
    }

    private fun register(user: UUID, token: String): Int {
        SecurityContextHolder.getContext().authentication =
            UsernamePasswordAuthenticationToken(CustomUserPrincipal(user), "unused", emptyList())
        return try {
            val body = """{"token":"$token","platform":"ANDROID","appVersion":"$VERSION","deviceModel":"Pixel"}"""
            mvc.perform(post("/api/v1/push-tokens").contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().response.status
        } finally {
            SecurityContextHolder.clearContext()
        }
    }

    init {
        extensions(SpringExtension())

        given("a user who already has the maximum number of active tokens") {
            `when`("more devices register at the same time") {
                then("the active tokens never exceed the maximum") {
                    val user = newUser()
                    val version = appVersions.save(AppVersion(Platform.ANDROID, VERSION, false))
                    repeat(MAX_ACTIVE) {
                        tokens.save(
                            PushToken(
                                token = "old-$it",
                                platform = PushToken.PushPlatform.ANDROID,
                                user = user,
                                appVersion = version,
                            ),
                        )
                    }
                    val start = CountDownLatch(1)
                    val executor = Executors.newFixedThreadPool(PARALLEL)
                    val requests = (1..PARALLEL).map { index ->
                        executor.submit(
                            Callable {
                                start.await()
                                register(user.uuid, "new-$index")
                            },
                        )
                    }
                    start.countDown()

                    requests.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }.all { it < 300 } shouldBe true
                    executor.shutdown()
                    tokens.findAllByUserIdInAndActiveTrue(listOf(user.id)).size shouldBe MAX_ACTIVE
                }
            }
        }

        given("an outbox row that was just saved") {
            `when`("it is read back") {
                then("its age is seconds, not a time zone offset") {
                    val row = outbox.save(
                        NotificationOutbox(user = newUser(), type = NotificationType.CHAT_MESSAGE, dataJson = "{}"),
                    )

                    val createdAt = outbox.findById(row.id).orElseThrow().createdAt

                    Duration.between(createdAt, Instant.now()).abs().seconds shouldBeLessThan TIMEOUT_SECONDS
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val VERSION = "9.9.9"
        private const val MAX_ACTIVE = 10
        private const val PARALLEL = 4
        private const val TIMEOUT_SECONDS = 30L

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { 6 }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
        }
    }
}
