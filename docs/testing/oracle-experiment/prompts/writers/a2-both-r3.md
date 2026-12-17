You are writing automated tests for one unit of a Kotlin + Spring Boot 3 backend (meetjyou, a travel-companion app). Write the tests a senior QA engineer would write to catch defects in this unit, including defects in how it behaves where it meets JSON serialization, the database and the framework.

Hard rules (this is a controlled experiment; breaking them invalidates it):
- Apart from this prompt file, do NOT read, search, list or open any file, and do not run any command or search tool (no ctx_search, Grep, Glob, Bash). Use only what this prompt gives you. Your only other tool call is one Write.
- Write exactly ONE Kotlin test file. Class name: `OracleExpA2BothR3Test`. Package: `com.dogGetDrunk.meetjyou.party.dto`.
- Choose the source set by where you write the file:
  - `/Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/generated/a2-both-r3/test/OracleExpA2BothR3Test.kt` — source set `test`: H2 in-memory database in MySQL mode whose schema is generated from the JPA entity annotations (`ddl-auto: create-drop`, Flyway off), Spring profile `test`.
  - `/Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/generated/a2-both-r3/dockerTest/OracleExpA2BothR3Test.kt` — source set `dockerTest`: a real MySQL 8.0 server through Testcontainers, schema from the Flyway migrations (`SharedMySql.newDatabase()` gives a fresh migrated database).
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

# The unit under test: CreatePartyRequest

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


## Specification of the unit

# CreatePartyRequest: intended behavior

## Purpose
JSON body of `POST /parties`. Carries the data needed to create a party (a group trip). It is validated on arrival and also serialized to compute a request hash for idempotent retries.

## Fields and rules
| Field | Type | Required | Rule |
|---|---|---|---|
| `name` | string | yes | not blank; length at most the party name maximum |
| `capacity` | integer | yes | 1 to 10 inclusive |
| `itinStart` | instant (ISO-8601) | yes | not in the past, with a 2 minute tolerance |
| `itinFinish` | instant | yes | strictly after `itinStart` |
| `location` | string | yes | not blank; length at most the destination name maximum |
| `regionCode` | string | no | length at most the region code maximum |
| `placeId` | long | no | none |
| `tourContentId` | string | no | none |
| `planUuid` | UUID | no | none |

Optional fields default to null and may be omitted or sent as null with the same meaning.

### Time rules
- "Not in the past" compares at minute precision: both `itinStart` and the current time are truncated to the minute. The start is rejected only if it is earlier than (now minus 2 minutes). Exactly now minus 2 minutes (after truncation) is accepted.
- `itinFinish` equal to `itinStart` is rejected. Earlier is rejected.
- Violations of either time rule are reported as validation failures (HTTP 400) with the Korean messages for start-time and finish-time rules.

## Errors
Any violated rule yields a validation error, not a server error. Missing required fields or malformed values (wrong type, bad instant or UUID) are malformed input (400).

## Serialization contract (matters for idempotency)
- The serialized form contains exactly the nine fields above, with no other properties. Derived validation checks (the two time rules) are not part of the data and must never appear in the serialized JSON.
- Serialization must depend only on field values, never on the current time or other state. Serializing the same request twice, minutes apart, must produce identical bytes, so the same request hash.
- Consequently, a client that retries the same body with the same Idempotency-Key minutes later must get the same hash and receive the originally created party. It must not get a 409 conflict. A request whose start time was valid at first send but is now beyond the tolerance would fail validation on retry, but its hash must still be unchanged.
- Two requests that differ in any field value must hash differently. Requests equal in all fields hash equally (value equality).
- Deserializing the serialized form must give back an equal request.

## Database/limits notes
- `name`, `location` and `regionCode` length limits match the stored column sizes, so any valid request fits the database without truncation or errors.
- `capacity` upper bound (10) is the party-wide limit.


## Source of the unit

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

