You are writing automated tests for one unit of a Kotlin + Spring Boot 3 backend (meetjyou, a travel-companion app). Write the tests a senior QA engineer would write to catch defects in this unit, including defects in how it behaves where it meets JSON serialization, the database and the framework.

Hard rules (this is a controlled experiment; breaking them invalidates it):
- Apart from this prompt file, do NOT read, search, list or open any file, and do not run any command or search tool (no ctx_search, Grep, Glob, Bash). Use only what this prompt gives you. Your only other tool call is one Write.
- Write exactly ONE Kotlin test file. Class name: `OracleExpBCodeR2Test`. Package: `com.dogGetDrunk.meetjyou.common.idempotency`.
- Choose the source set by where you write the file:
  - `/Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/generated/b-code-r2/test/OracleExpBCodeR2Test.kt` — source set `test`: H2 in-memory database in MySQL mode whose schema is generated from the JPA entity annotations (`ddl-auto: create-drop`, Flyway off), Spring profile `test`.
  - `/Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/generated/b-code-r2/dockerTest/OracleExpBCodeR2Test.kt` — source set `dockerTest`: a real MySQL 8.0 server through Testcontainers, schema from the Flyway migrations (`SharedMySql.newDatabase()` gives a fresh migrated database).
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

# The unit under test: IdempotencyKey persistence (IdempotencyKey, IdempotencyKeyRepository, IdempotencyKeyService)

## How the unit is used

Post, plan and party creation accept an optional Idempotency-Key header. The service records (scope, user, key, created resource uuid, request hash) in the same transaction as the resource, and on a retry looks the row up by (scope, user id, key) and returns the stored resource uuid so the client gets the resource it created the first time. Production runs MySQL 8 with the schema from Flyway migrations; the migration for this table is shown below.

### common/idempotency/IdempotencyScope.kt

```kotlin
package com.dogGetDrunk.meetjyou.common.idempotency

enum class IdempotencyScope {
    CREATE_POST,
    CREATE_PLAN,
    CREATE_PARTY,
}
```

### src/main/resources/db/migration/V31__create_idempotency_key.sql

```sql
CREATE TABLE IF NOT EXISTS idempotency_key
(
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    scope           VARCHAR(30)  NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    resource_uuid   CHAR(36)     NOT NULL,
    request_hash    CHAR(64)     NOT NULL,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    user_id         INT          NOT NULL,
    UNIQUE KEY uk_idempotency_scope_user_key (scope, user_id, idempotency_key)
);

ALTER TABLE idempotency_key
    ADD FOREIGN KEY (user_id) REFERENCES user (id);
```


## Source of the unit

### common/idempotency/IdempotencyKey.kt

```kotlin
package com.dogGetDrunk.meetjyou.common.idempotency

import com.dogGetDrunk.meetjyou.user.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.CreationTimestamp
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "idempotency_key",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_idempotency_scope_user_key",
            columnNames = ["scope", "user_id", "idempotency_key"],
        )
    ],
)
class IdempotencyKey(
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    val scope: IdempotencyScope,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: User,

    @Column(name = "idempotency_key", nullable = false, length = 255)
    val idempotencyKey: String,

    @Column(name = "resource_uuid", nullable = false)
    val resourceUuid: UUID,

    @Column(name = "request_hash", nullable = false, length = 64)
    val requestHash: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    val createdAt: Instant = Instant.now()
}
```
### common/idempotency/IdempotencyKeyRepository.kt

```kotlin
package com.dogGetDrunk.meetjyou.common.idempotency

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface IdempotencyKeyRepository : JpaRepository<IdempotencyKey, Long> {
    fun findByScopeAndUser_IdAndIdempotencyKey(
        scope: IdempotencyScope,
        userId: Long,
        idempotencyKey: String,
    ): IdempotencyKey?

    @Modifying
    @Query("DELETE FROM IdempotencyKey k WHERE k.user.id IN :userIds")
    fun deleteAllByUserIdIn(@Param("userIds") userIds: Collection<Long>): Int
}
```
### common/idempotency/IdempotencyKeyService.kt

```kotlin
package com.dogGetDrunk.meetjyou.common.idempotency

import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.idempotency.IdempotencyKeyConflictException
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.util.UUID

@Service
class IdempotencyKeyService(
    private val idempotencyKeyRepository: IdempotencyKeyRepository,
    private val objectMapper: ObjectMapper,
) {
    fun validateKeyLength(key: String?) {
        if (key != null && key.length > MAX_KEY_LENGTH) {
            throw InvalidInputException(
                value = "Idempotency-Key length=${key.length}",
                message = "Idempotency-Key must be at most $MAX_KEY_LENGTH characters",
            )
        }
    }

    fun hashRequest(request: Any): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(objectMapper.writeValueAsBytes(request))
        return digest.joinToString("") { "%02x".format(it) }
    }

    @Transactional(readOnly = true)
    fun resolveExisting(scope: IdempotencyScope, user: User, key: String, requestHash: String): UUID? {
        val existing = idempotencyKeyRepository.findByScopeAndUser_IdAndIdempotencyKey(scope, user.id, key)
            ?: return null
        if (existing.requestHash != requestHash) throw IdempotencyKeyConflictException(key)
        return existing.resourceUuid
    }

    fun record(scope: IdempotencyScope, user: User, key: String, resourceUuid: UUID, requestHash: String) {
        idempotencyKeyRepository.save(
            IdempotencyKey(
                scope = scope,
                user = user,
                idempotencyKey = key,
                resourceUuid = resourceUuid,
                requestHash = requestHash,
            )
        )
    }

    companion object {
        const val MAX_KEY_LENGTH = 255
    }
}
```

