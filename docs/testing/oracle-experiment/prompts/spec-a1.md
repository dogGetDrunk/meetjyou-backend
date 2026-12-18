You are writing the specification of one unit of a Kotlin + Spring Boot backend, for a tester who will NOT see its source code.
Apart from this prompt file, do NOT read, search or open any file and do not run any command. Your only other tool call is one Write.

Describe the intended behavior of the unit: its purpose, inputs and their rules, invariants, outputs, error behavior, and how it must behave with JSON serialization and the database where that matters for its users. Describe behavior, not implementation (no annotation or library names unless they are part of the contract). Do not write tests. At most 400 words, Markdown, English.
Write it to: /Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/specs/a1.md
Then reply with one line: the path you wrote.

UNIT: CreatePlanRequest

## How the unit is used

CreatePlanRequest is the JSON body of `POST /plans`. The controller validates it with Bean Validation (`@Valid`). `PlanService.createPlan(request, idempotencyKey)` computes `IdempotencyKeyService.hashRequest(request)` (SHA-256 of the Spring ObjectMapper serialization of the request) and stores it with the Idempotency-Key header; a retry with the same key and a different hash is rejected with 409 (`IdempotencyKeyConflictException`), the same key and the same hash returns the plan created the first time.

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

## Source
### plan/dto/CreatePlanRequest.kt

```kotlin
package com.dogGetDrunk.meetjyou.plan.dto

import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.TravelDestination
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class CreatePlanRequest(
    @field:NotBlank
    @field:Size(max = 20)
    val title: String,
    val itinStart: Instant,
    val itinFinish: Instant,
    @field:NotBlank
    @field:Size(max = TravelDestination.NAME_MAX_LENGTH)
    val location: String,
    @field:DecimalMin(CreateMarkerRequest.MIN_LAT)
    @field:DecimalMax(CreateMarkerRequest.MAX_LAT)
    val centerLat: Double,
    @field:DecimalMin(CreateMarkerRequest.MIN_LNG)
    @field:DecimalMax(CreateMarkerRequest.MAX_LNG)
    val centerLng: Double,
    @field:Size(max = 500)
    val memo: String?,
    @field:Valid
    @field:Size(max = CreateMarkerRequest.MAX_MARKERS)
    val markers: List<CreateMarkerRequest> = emptyList(),
    @field:Size(max = Region.CODE_MAX_LENGTH)
    val regionCode: String? = null,
    val placeId: Long? = null,
    val tourContentId: String? = null,
) {
    @AssertTrue(message = "일정 종료 시각은 일정 시작 시각 이후여야 합니다.")
    fun isItinFinishAfterItinStart(): Boolean = itinFinish.isAfter(itinStart)
}
```
