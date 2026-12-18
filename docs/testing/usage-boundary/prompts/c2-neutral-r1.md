You are writing automated tests for one unit of a Kotlin + Spring Boot 3 backend (meetjyou, a travel-companion app). Write tests for this class.

Hard rules (this is a controlled experiment; breaking them invalidates it):
- Apart from this prompt file, do NOT read, search, list or open any file, and do not run any command or search tool (no ctx_search, Grep, Glob, Bash). Use only what this prompt gives you. Your only other tool call is one Write.
- Write exactly ONE Kotlin test file. Class name: `UsageExpC2NeutralR1Test`. Package: `com.dogGetDrunk.meetjyou.common.exception`.
- Choose the source set by where you write the file:
  - `/Users/serendipity/projects/meetjyou-usage-boundary/docs/testing/usage-boundary/generated/c2-neutral-r1/test/UsageExpC2NeutralR1Test.kt` — source set `test`: the default test source set, H2 in-memory database, Spring profile `test`.
  - `/Users/serendipity/projects/meetjyou-usage-boundary/docs/testing/usage-boundary/generated/c2-neutral-r1/dockerTest/UsageExpC2NeutralR1Test.kt` — source set `dockerTest`: MySQL 8.0 through Testcontainers (`SharedMySql.newDatabase()`).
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

# The unit under test: ErrorCode


## Source of the unit

### common/exception/ErrorCode.kt

```kotlin
package com.dogGetDrunk.meetjyou.common.exception

import org.springframework.http.HttpStatus

enum class ErrorCode(
    val status: HttpStatus,
    val message: String,
) {
    DUPLICATE(HttpStatus.CONFLICT, "Duplicate value"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Value not found"),
    INVALID_INPUT_VALUE(HttpStatus.BAD_REQUEST, "Invalid input value"),

    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "HTTP method not supported for this path"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content type not supported"),
    PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "Request body is too large"),

    DUPLICATE_USER(HttpStatus.CONFLICT, "Duplicate email"),
    DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "Duplicate nickname"),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "User not found"),
    PROFILE_IMAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "Profile image not found"),

    SOCIAL_ACCOUNT_ALREADY_LINKED(HttpStatus.CONFLICT, "Social account is linked to another user"),
    SOCIAL_PROVIDER_ALREADY_LINKED(HttpStatus.CONFLICT, "Another account of this provider is already linked"),
    SOCIAL_ACCOUNT_NOT_LINKED(HttpStatus.NOT_FOUND, "Social account is not linked"),
    LAST_SOCIAL_ACCOUNT_UNLINK(HttpStatus.CONFLICT, "Cannot unlink the last social account"),

    TOKEN_COMMON(HttpStatus.UNAUTHORIZED, "The token has an issue"),
    EXPIRED_TOKEN(HttpStatus.UNAUTHORIZED, "The token has expired"),
    INCORRECT_TOKEN_SUBJECT(HttpStatus.UNAUTHORIZED, "The subject in the token is incorrect"),
    MISSING_AUTHORIZATION_HEADER(HttpStatus.UNAUTHORIZED, "This authorization header is invalid"),
    INVALID_JWT(HttpStatus.UNAUTHORIZED, "The JWT is invalid"),
    USER_WITHDRAWN(HttpStatus.FORBIDDEN, "This account has been withdrawn"),

    AUTHENTICATION_FAILED(HttpStatus.UNAUTHORIZED, "Authentication failed"),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Access denied"),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Unauthenticated"),

    VERSION_NOT_FOUND(HttpStatus.NOT_FOUND, "Version not found"),
    DUPLICATE_VERSION(HttpStatus.CONFLICT, "Duplicate version for platform"),

    NOTICE_NOT_FOUND(HttpStatus.NOT_FOUND, "Notice not found"),

    POST_NOT_FOUND(HttpStatus.NOT_FOUND, "Post not found"),

    PLAN_NOT_FOUND(HttpStatus.NOT_FOUND, "Plan not found"),

    PARTY_NOT_FOUND(HttpStatus.NOT_FOUND, "Party not found"),
    PARTY_RECRUITMENT_CLOSED(HttpStatus.CONFLICT, "Party recruitment is closed"),
    PARTY_FULL(HttpStatus.CONFLICT, "Party is at full capacity"),
    PARTY_CAPACITY_BELOW_JOINED(HttpStatus.CONFLICT, "Capacity cannot be lower than the current member count"),
    PARTY_POST_ALREADY_EXISTS(HttpStatus.CONFLICT, "This party already has a post"),
    PARTY_JOIN_NOT_ALLOWED(HttpStatus.CONFLICT, "Cannot join this party"),
    PARTY_SELF_BAN_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Cannot ban yourself"),
    PARTY_HOST_BAN_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Cannot ban the host"),
    PARTY_INACTIVE_MEMBER_BAN(HttpStatus.CONFLICT, "Target member is not active"),
    PARTY_INACTIVE_MEMBER_LEAVE(HttpStatus.CONFLICT, "Member is not active"),
    PARTY_JOIN_ALREADY_MEMBER(HttpStatus.CONFLICT, "User is already a member"),
    PARTY_JOIN_BANNED(HttpStatus.CONFLICT, "Banned users cannot rejoin"),
    PARTY_JOIN_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "No pending join request found"),
    PARTY_JOIN_REJECTED_COOLDOWN(HttpStatus.CONFLICT, "Cannot rejoin within 24 hours of rejection"),
    PARTY_JOIN_CANCEL_NOT_ALLOWED(HttpStatus.CONFLICT, "Only pending join requests can be cancelled"),
    PARTY_COMPLETED(HttpStatus.CONFLICT, "Completed party is read-only"),

    CHATROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "Chat room not found"),
    CHATROOM_ACCESS_DENIED(HttpStatus.FORBIDDEN, "Chat room access denied"),
    EMPTY_CHAT_MESSAGE(HttpStatus.BAD_REQUEST, "Chat message is empty"),
    CHAT_MESSAGE_TOO_LONG(HttpStatus.BAD_REQUEST, "Chat message is too long"),
    CHAT_MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "Chat message not found"),

    PUSH_TOKEN_NOT_FOUND(HttpStatus.NOT_FOUND, "Push token not found"),

    PREFERENCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Preference not found"),

    INVALID_TERMS_UUID(HttpStatus.BAD_REQUEST, "Invalid terms UUID"),
    TERMS_NOT_FOUND(HttpStatus.NOT_FOUND, "Terms not found"),
    INACTIVE_TERMS_ACCESS(HttpStatus.CONFLICT, "Inactive terms cannot be accessed"),
    INVALID_TERMS_AGREEMENT(HttpStatus.BAD_REQUEST, "Invalid terms agreement"),
    MISSING_REQUIRED_TERMS_AGREEMENT(HttpStatus.BAD_REQUEST, "Missing required terms agreement"),
    TERMS_CONTENT_VERIFICATION_FAILED(HttpStatus.BAD_REQUEST, "Terms content object could not be verified"),
    TERMS_EFFECTIVE_AT_BEFORE_CURRENT(HttpStatus.BAD_REQUEST, "Terms effective date precedes the current version"),
    DUPLICATE_TERMS_VERSION(HttpStatus.CONFLICT, "Duplicate terms version for type"),
    TERMS_RECONSENT_NOT_APPLICABLE(HttpStatus.CONFLICT, "Terms are not eligible for a reconsent broadcast"),

    SOCIAL_PROVIDER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Social login provider is unavailable"),
    IMAGE_STORAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Image storage is unavailable"),

    BROADCAST_ALREADY_SENT(HttpStatus.CONFLICT, "Broadcast was already sent"),

    PLACE_IMPORT_IN_PROGRESS(HttpStatus.CONFLICT, "A place import is already running"),

    IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT, "Idempotency key reused with a different request body"),

    CONCURRENT_REQUEST_CONFLICT(HttpStatus.CONFLICT, "Conflicting concurrent request, please retry"),

    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error"),

    RATE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),
}
```

