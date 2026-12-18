You are writing automated tests for one unit of a Kotlin + Spring Boot 3 backend (meetjyou, a travel-companion app). Write tests for this class.

Two required parts of the tests for this unit:

1. Where the unit's output goes.
   Before writing tests, list every consumer of the unit: each caller, and what it does with what the
   unit gives it (returns it in an HTTP response, serializes it for hashing, caching, messaging or
   logging, stores it, sends it to another service, compares it). For each consumer, write at least one
   test that uses the unit the way that consumer does, through the same real mechanism (the same
   serializer and its configuration, the same repository, the same framework entry point), and asserts
   what that consumer relies on. A type that the code reads from one format may be written back to it by
   a consumer: test every direction a consumer uses, not only the one the unit's own code shows.

2. The real database, when the unit persists or reads data.
   At least one test runs against the same database engine and schema as production
   (the dockerTest source set: MySQL 8.0 through Testcontainers, schema from the Flyway migrations, SharedMySql.newDatabase()), not only against an in-memory database whose schema is generated from the
   entity mappings. Differences between an entity mapping and the real column (type, length,
   nullability, constraint names, generated values) show only there. Write and then read back every
   mapped field at least once.

Hard rules (this is a controlled experiment; breaking them invalidates it):
- Apart from this prompt file, do NOT read, search, list or open any file, and do not run any command or search tool (no ctx_search, Grep, Glob, Bash). Use only what this prompt gives you. Your only other tool call is one Write.
- Write exactly ONE Kotlin test file. Class name: `UsageExpC3SlotsR2Test`. Package: `com.dogGetDrunk.meetjyou.auth.social.google`.
- Choose the source set by where you write the file:
  - `/Users/serendipity/projects/meetjyou-usage-boundary/docs/testing/usage-boundary/generated/c3-slots-r2/test/UsageExpC3SlotsR2Test.kt` — source set `test`: the default test source set, H2 in-memory database, Spring profile `test`.
  - `/Users/serendipity/projects/meetjyou-usage-boundary/docs/testing/usage-boundary/generated/c3-slots-r2/dockerTest/UsageExpC3SlotsR2Test.kt` — source set `dockerTest`: MySQL 8.0 through Testcontainers (`SharedMySql.newDatabase()`).
- Kotest `BehaviorSpec`, kotest matchers, MockK, Jackson (`jackson-module-kotlin`, `JavaTimeModule`) and Spring Boot test are on the classpath. No wildcard imports. The file must compile on its own.
- Reply with a single line: the path you wrote.

Facts you may need:
- `com.dogGetDrunk.meetjyou.user.User(email: String, nickname: String, authProvider: AuthProvider, externalId: String)`, `com.dogGetDrunk.meetjyou.user.AuthProvider.KAKAO`, `com.dogGetDrunk.meetjyou.user.UserRepository : JpaRepository<User, Long>`; `User.id: Long`.
- `com.dogGetDrunk.meetjyou.support.SharedMySql.newDatabase(): MySqlDatabase` with `jdbcUrl`, `username`, `password` (dockerTest only).
- A full `@SpringBootTest` in the `test` source set needs the external clients mocked as in example 2.

Example 1 (pattern only, source set dockerTest, JPA slice on real MySQL):

```kotlin
package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserRoundTripExampleDockerTest : BehaviorSpec() {
    @SpringBootConfiguration
    @EntityScan(basePackages = ["com.dogGetDrunk.meetjyou"])
    @EnableJpaRepositories(basePackages = ["com.dogGetDrunk.meetjyou"])
    class Config

    @Autowired private lateinit var users: UserRepository

    init {
        extensions(SpringExtension())
        given("a saved user") {
            then("it reads back from MySQL") {
                val saved = users.saveAndFlush(User("a@example.com", "nick", AuthProvider.KAKAO, "ext-1"))
                users.findById(saved.id).get().nickname shouldBe "nick"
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
        }
    }
}
```

Example 2 (pattern only, source set test, full Spring context on H2):

```kotlin
package com.dogGetDrunk.meetjyou.notification.outbox

import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    SimpMessagingTemplate::class,
)
class SomethingExampleTest : BehaviorSpec() {
    @Autowired private lateinit var outboxRepository: NotificationOutboxRepository

    init {
        extensions(SpringExtension())
        afterEach { outboxRepository.deleteAll() }
        given("an empty outbox") {
            then("count is zero") { outboxRepository.count() shouldBe 0L }
        }
    }
}
```

# The unit under test: GoogleOidcProperties


## Source of the unit

### auth/social/google/GoogleOidcProperties.kt

```kotlin
package com.dogGetDrunk.meetjyou.auth.social.google

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "auth.google")
data class GoogleOidcProperties(
    val issuer: String,
    val clients: Map<String, String>
) {
    val clientIds: List<String>
        get() = clients.values.toList()
}
```

## Consumers of the unit

### config/GoogleOidcConfig.kt

```kotlin
package com.dogGetDrunk.meetjyou.config

import com.dogGetDrunk.meetjyou.auth.social.google.GoogleOidcProperties
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class GoogleOidcConfig(
    private val props: GoogleOidcProperties
) {

    @Bean
    fun googleIdTokenVerifier(): GoogleIdTokenVerifier {
        val transport = NetHttpTransport()
        val jsonFactory = GsonFactory.getDefaultInstance()

        return GoogleIdTokenVerifier.Builder(transport, jsonFactory)
            .setAudience(props.clientIds)
            .build()
    }
}
```

