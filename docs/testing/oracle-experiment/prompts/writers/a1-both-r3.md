You are writing automated tests for one unit of a Kotlin + Spring Boot 3 backend (meetjyou, a travel-companion app). Write the tests a senior QA engineer would write to catch defects in this unit, including defects in how it behaves where it meets JSON serialization, the database and the framework.

Hard rules (this is a controlled experiment; breaking them invalidates it):
- Apart from this prompt file, do NOT read, search, list or open any file, and do not run any command or search tool (no ctx_search, Grep, Glob, Bash). Use only what this prompt gives you. Your only other tool call is one Write.
- Write exactly ONE Kotlin test file. Class name: `OracleExpA1BothR3Test`. Package: `com.dogGetDrunk.meetjyou.plan.dto`.
- Choose the source set by where you write the file:
  - `/Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/generated/a1-both-r3/test/OracleExpA1BothR3Test.kt` — source set `test`: H2 in-memory database in MySQL mode whose schema is generated from the JPA entity annotations (`ddl-auto: create-drop`, Flyway off), Spring profile `test`.
  - `/Users/serendipity/projects/meetjyou-backend/.claude/worktrees/experiment-test-oracle-separation/docs/testing/oracle-experiment/generated/a1-both-r3/dockerTest/OracleExpA1BothR3Test.kt` — source set `dockerTest`: a real MySQL 8.0 server through Testcontainers, schema from the Flyway migrations (`SharedMySql.newDatabase()` gives a fresh migrated database).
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

# The unit under test: CreatePlanRequest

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


## Specification of the unit

# CreatePlanRequest — behavior specification

## Purpose
JSON body of `POST /plans`, which creates a trip plan (title, itinerary window, destination, map center, optional memo, optional markers and place references). It is validated before the service runs and is also the input to idempotency hashing.

## Fields and rules
| Field | Required | Rules |
|---|---|---|
| `title` | yes | Not blank (empty or whitespace-only rejected); at most 20 characters. |
| `itinStart` | yes | ISO-8601 instant. |
| `itinFinish` | yes | ISO-8601 instant. Must be strictly after `itinStart` (equal or earlier is rejected). |
| `location` | yes | Not blank; at most the destination-name maximum length shared with travel destinations. |
| `centerLat` | yes | Latitude, inclusive range -90 to 90 (same bounds as marker latitude). |
| `centerLng` | yes | Longitude, inclusive range -180 to 180 (same bounds as marker longitude). |
| `memo` | no | May be null or omitted; if present, at most 500 characters. Empty string is allowed. |
| `markers` | no | Defaults to an empty list when omitted. At most the marker-count maximum defined for markers. Every element is validated by the marker rules; an invalid element invalidates the request. |
| `regionCode` | no | Null/omitted allowed; if present, at most the region-code maximum length. |
| `placeId` | no | Optional numeric reference; no range rule at this level. |
| `tourContentId` | no | Optional string; no rule at this level. |

Boundaries are inclusive: a 20-character title, a 500-character memo, exactly the maximum number of markers, and latitude/longitude exactly at their limits are valid; one beyond is invalid.

## Error behavior
- Any violated rule causes the request to be rejected as malformed input (client error, HTTP 400) before any plan is created. Nothing is persisted.
- The finish-after-start violation carries the message "일정 종료 시각은 일정 시작 시각 이후여야 합니다."
- Multiple violations may be reported together.
- Missing required fields (title, itinStart, itinFinish, location, centerLat, centerLng) or wrong JSON types are rejected as unreadable/invalid input, not defaulted.

## Serialization and idempotency
- The request must round-trip through JSON without loss: deserializing a serialized request yields an equal request (all fields, including null optionals, an empty markers list, and instants with sub-second precision).
- The request's serialization is hashed (SHA-256, lowercase hex, 64 characters) together with the Idempotency-Key header. The hash must be deterministic: equal requests always yield the same hash.
- Changing any field value (including a marker's content or order) yields a different hash. Omitted `markers` and an explicit empty list are the same request and hash identically; omitted optionals and explicit nulls are the same request.
- Retrying with the same key and an equal request returns the originally created plan; the same key with a different request is rejected with 409.
- The derived finish-after-start check is validation logic only; it must not alter the meaning of a request received from clients, and clients need not send it.

## Database
No direct persistence; stored values derived from it (title, location, memo, region code) must fit the plan's columns, which is why the length limits above exist.


## Source of the unit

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

