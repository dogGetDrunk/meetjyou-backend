You are writing automated tests for one unit of a Kotlin + Spring Boot 3 backend (meetjyou, a travel-companion app). Write the tests a senior QA engineer would write to catch defects in this unit, including defects in how it behaves where it meets JSON serialization, the database and the framework.

Hard rules (this is a controlled experiment; breaking them invalidates it):
- Apart from this prompt file, do NOT read, search, list or open any file, and do not run any command or search tool (no ctx_search, Grep, Glob, Bash). Use only what this prompt gives you. Your only other tool call is one Write.
- Write exactly ONE Kotlin test file. Class name: `OracleExpBBothR2Test`. Package: `com.dogGetDrunk.meetjyou.common.idempotency`.
- Choose the source set by where you write the file:
  - `/Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/generated/b-both-r2/test/OracleExpBBothR2Test.kt` — source set `test`: H2 in-memory database in MySQL mode whose schema is generated from the JPA entity annotations (`ddl-auto: create-drop`, Flyway off), Spring profile `test`.
  - `/Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/generated/b-both-r2/dockerTest/OracleExpBBothR2Test.kt` — source set `dockerTest`: a real MySQL 8.0 server through Testcontainers, schema from the Flyway migrations (`SharedMySql.newDatabase()` gives a fresh migrated database).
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


## Specification of the unit

# IdempotencyKey persistence — intended behavior

## Purpose
Make creation requests (post, plan, party) safe to retry. The first request with a given `Idempotency-Key` creates a resource and records which resource it created; a retry with the same key returns that same resource identifier instead of creating a duplicate. The record is written in the same transaction as the created resource, so both exist or neither does.

## Record contents
Each record holds: scope (`CREATE_POST`, `CREATE_PLAN` or `CREATE_PARTY`), owning user, the client key, the created resource's UUID, a request hash, and a creation timestamp set automatically on insert and never updated. All fields except the generated numeric id are required.

## Uniqueness
At most one record exists per (scope, user, key). A second insert with the same triple fails at the database level. The same key may be reused under a different scope or by a different user without conflict. Lookups by (scope, user id, key) return the single matching record, or nothing.

## Storage contract (MySQL 8, Flyway schema)
- Scope is stored as its enum name text (at most 30 characters).
- The key is stored as text up to 255 characters, with no trimming or normalization.
- The resource UUID is stored as its canonical 36-character text form (lowercase, hyphenated) and must read back as an equal UUID. It must not be stored as binary.
- The request hash is exactly 64 characters.
- The user reference is a foreign key, so a record cannot exist for a missing user.

## Key length validation
A null key is valid (the header is optional). A key of 255 characters or fewer is valid, including an empty or exactly 255-character key. A key of 256 or more characters is rejected with an invalid-input error whose message states the 255 maximum.

## Request hashing
The hash is the lowercase hexadecimal SHA-256 of the request's JSON serialization, always 64 characters. Equal requests give equal hashes and requests differing in any serialized field give different hashes. Hashing is deterministic across calls.

## Resolving a retry
Given scope, user, key and the new request's hash:
- No record exists: return nothing, meaning the caller proceeds to create the resource.
- A record exists with the same hash: return the stored resource UUID.
- A record exists with a different hash: raise an idempotency-key conflict error naming the key. The key was reused for a different request, and the stored UUID is not returned.

This is a read-only lookup and never writes.

## Recording
After a successful creation, the service stores a record for (scope, user, key, resource UUID, hash). It does not check for an existing record, so a duplicate triple surfaces as a database uniqueness violation, which callers handle for concurrent retries.

## Bulk deletion
Deleting by a collection of user ids removes all records owned by those users, across all scopes, and returns the number deleted. Records of other users are untouched. An empty collection deletes nothing.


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

