You are writing the specification of one unit of a Kotlin + Spring Boot backend, for a tester who will NOT see its source code.
Apart from this prompt file, do NOT read, search or open any file and do not run any command. Your only other tool call is one Write.

Describe the intended behavior of the unit: its purpose, inputs and their rules, invariants, outputs, error behavior, and how it must behave with JSON serialization and the database where that matters for its users. Describe behavior, not implementation (no annotation or library names unless they are part of the contract). Do not write tests. At most 400 words, Markdown, English.
Write it to: /Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/specs/a2.md
Then reply with one line: the path you wrote.

UNIT: CreatePartyRequest

## How the unit is used

CreatePartyRequest is the JSON body of `POST /parties`. The controller validates it with Bean Validation (`@Valid`). `PartyInfoService` computes `IdempotencyKeyService.hashRequest(request)` (SHA-256 of the Spring ObjectMapper serialization of the request) and stores it with the Idempotency-Key header; a retry with the same key and a different hash is rejected with 409 (`IdempotencyKeyConflictException`), the same key and the same hash returns the party created the first time. Mobile clients retry a failed request with the same body and the same key, possibly minutes later.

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
### party/dto/CreatePartyRequest.kt

```kotlin
package com.dogGetDrunk.meetjyou.party.dto

import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.fasterxml.jackson.annotation.JsonIgnore
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

data class CreatePartyRequest(
    @field:Size(max = Party.NAME_MAX_LENGTH)
    @field:NotBlank
    val name: String,
    @field:Min(1)
    @field:Max(PartyInfoLimits.MAX_CAPACITY)
    val capacity: Int,
    val itinStart: Instant,
    val itinFinish: Instant,
    @field:NotBlank
    @field:Size(max = TravelDestination.NAME_MAX_LENGTH)
    val location: String,
    @field:Size(max = Region.CODE_MAX_LENGTH)
    val regionCode: String? = null,
    val placeId: Long? = null,
    val tourContentId: String? = null,
    val planUuid: UUID? = null,
) {

    @AssertTrue(message = "일정 시작 시각은 현재 시각 이후여야 합니다. (Buffer = 2 min)")
    @Schema(hidden = true)
    fun isItinStartAfterNow(): Boolean = !PartyInfoLimits.isStartInPast(itinStart)

    @AssertTrue(message = "일정 종료 시각은 일정 시작 시각 이후여야 합니다.")
    @Schema(hidden = true)
    @JsonIgnore
    fun isItinFinishAfterItinStart(): Boolean = itinFinish.isAfter(itinStart)
}

object PartyInfoLimits {
    const val MAX_CAPACITY = 10L
    private const val START_BUFFER_MINUTES = 2L

    fun isStartInPast(itinStart: Instant): Boolean =
        itinStart.truncatedTo(ChronoUnit.MINUTES)
            .isBefore(Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(START_BUFFER_MINUTES, ChronoUnit.MINUTES))
}
```
