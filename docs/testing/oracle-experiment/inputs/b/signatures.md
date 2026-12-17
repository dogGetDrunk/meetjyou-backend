### signatures (bodies and annotations omitted)

```kotlin
package com.dogGetDrunk.meetjyou.common.idempotency

// JPA entity, table idempotency_key
class IdempotencyKey(
    val scope: IdempotencyScope,
    val user: com.dogGetDrunk.meetjyou.user.User,
    val idempotencyKey: String,
    val resourceUuid: java.util.UUID,
    val requestHash: String,
) {
    val id: Long
    val createdAt: java.time.Instant
}

// Spring Data JPA repository
interface IdempotencyKeyRepository : JpaRepository<IdempotencyKey, Long> {
    fun findByScopeAndUser_IdAndIdempotencyKey(scope: IdempotencyScope, userId: Long, idempotencyKey: String): IdempotencyKey?
    fun deleteAllByUserIdIn(userIds: Collection<Long>): Int
}

// Spring @Service
class IdempotencyKeyService(idempotencyKeyRepository: IdempotencyKeyRepository, objectMapper: ObjectMapper) {
    fun validateKeyLength(key: String?)            // throws InvalidInputException when longer than MAX_KEY_LENGTH
    fun hashRequest(request: Any): String          // 64 hex chars
    fun resolveExisting(scope: IdempotencyScope, user: User, key: String, requestHash: String): java.util.UUID?
    fun record(scope: IdempotencyScope, user: User, key: String, resourceUuid: java.util.UUID, requestHash: String)
    companion object { const val MAX_KEY_LENGTH = 255 }
}
```
