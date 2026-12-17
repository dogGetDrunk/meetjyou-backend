You are writing the specification of one unit of a Kotlin + Spring Boot backend, for a tester who will NOT see its source code.
Apart from this prompt file, do NOT read, search or open any file and do not run any command. Your only other tool call is one Write.

Describe the intended behavior of the unit: its purpose, inputs and their rules, invariants, outputs, error behavior, and how it must behave with JSON serialization and the database where that matters for its users. Describe behavior, not implementation (no annotation or library names unless they are part of the contract). Do not write tests. At most 400 words, Markdown, English.
Write it to: /Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/specs/b.md
Then reply with one line: the path you wrote.

UNIT: IdempotencyKey persistence (IdempotencyKey, IdempotencyKeyRepository, IdempotencyKeyService)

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

## Source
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
