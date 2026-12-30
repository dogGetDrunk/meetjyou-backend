## Technique tables

This round repairs test setup only. The conditions below are unchanged, and no case lost a test.

### Equivalence partitioning

| Case | Input or state | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1 | Value length per column | Exactly the MySQL width, null bio | One character over the width |
| AC2 | Mapped width against MySQL | Equal, unbounded column with 4000 or more, column unknown to MySQL | Narrower, wider, default 255 on a narrower column, unbounded below 4000 |
| AC3 | Second row on a unique key | Differs in one key column | Same key, giving the mapped code; key handled elsewhere, giving no code |
| AC4 | Constraint declaration and mapped name | Named, no constraint, unique column only, declared name, MySQL-only name | Unnamed, empty name, mapped name declared nowhere |
| AC5 | Companion preferences sent | None, one type, six types | Name stored only under another type |
| AC6 | Preferences sent at sign-up or update | All six types, optional types empty, some kept and some replaced | None (missing names are AC7) |
| AC7 | Name missing from the preference table | None | Missing name in a post edit, missing name in a profile update, name stored only under another type |
| AC8 | Place of the repository call | Outside a loop, in the range expression, other receiver, listed exception | In a loop body, in a collection operation, through a same-file helper, in a repository extension |
| AC9, AC10 | Comment text | English, one Korean word, quoted Korean, listed official name, code string | Two or more Korean words in a row outside quotes |
| AC11 | Region code and membership | Searchable region, joined member | Unknown region, unsearchable region, no membership, left, banned |
| AC12 | Entry path | Sign-up, social login by ID token, social login by access token, dev login, dev token issue | A log event holding an email or a token fragment |

### Boundary value analysis

| Case | Boundary | Values |
|---|---|---|
| AC1 | Column width | Width, width + 1 for 10, 20, 50, 64 and 100 |
| AC2 | Bounded width | Width - 1, width, width + 1 |
| AC2 | Unbounded floor | 3999, 4000, 5000 |
| AC5 | Number of preference types | 0, 1, 6 |
| AC5, AC6 | Preference SELECT count | At most 1 (0 when nothing is sent) |
| AC6 | Old preference DELETE count | At most 1 on update, exactly 1 for the direct bulk delete |
| AC9, AC10 | Korean words in a row | 1 allowed, 2 reported |

### Decision table: AC12 log content

| Path | User uuid logged | Provider in the request log | Email logged | Token fragment logged |
|---|---|---|---|---|
| Sign-up | Yes | Not stated | No | Not applicable |
| Social login, ID token | Yes | Yes | No | No |
| Social login, access token | Yes | Yes | No | No |
| Dev login | Yes | Not stated | No | Not applicable |
| Dev token issue | Yes | Not stated | No | Not applicable |

### State transitions: stored preferences (AC5, AC6, AC7)

| Start | Event | End |
|---|---|---|
| No stored preferences | Post edit, post creation or sign-up with known names | Exactly the sent pairs |
| Stored set | Profile update with known names | Exactly the new set |
| Stored set | Update with a missing name | Error, stored set unchanged |
| Stored sets of two users | Bulk delete of two types for one user | Only those types of that user are gone |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/AuthPrivacyLogAcceptanceTest.kt`

Cases: AC12

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.social.SocialPrincipal
import com.dogGetDrunk.meetjyou.auth.social.SocialToken
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifier
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifierRegistry
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.DevUserAuthService
import com.dogGetDrunk.meetjyou.user.TokenPairIssuer
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserAuthService
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserService
import com.dogGetDrunk.meetjyou.user.dto.DevRegisterRequest
import com.dogGetDrunk.meetjyou.user.dto.LoginRequest
import com.dogGetDrunk.meetjyou.user.dto.RegistrationRequest
import com.dogGetDrunk.meetjyou.user.dto.TokenResponse
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.mockk.every
import io.mockk.mockk
import org.slf4j.LoggerFactory
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.lang.reflect.Proxy

class AuthPrivacyLogAcceptanceTest : BehaviorSpec({

    fun captureLogs(target: Class<*>, action: () -> Unit): List<ILoggingEvent> {
        val logger = LoggerFactory.getLogger(target) as Logger
        val previousLevel = logger.level
        val appender = ListAppender<ILoggingEvent>()
        appender.start()
        logger.level = Level.INFO
        logger.addAppender(appender)
        return try {
            action()
            appender.list.toList()
        } finally {
            logger.detachAppender(appender)
            appender.stop()
            logger.level = previousLevel
        }
    }

    fun List<ILoggingEvent>.containsText(needle: String): Boolean = any { event ->
        event.formattedMessage.contains(needle) ||
            event.argumentArray.orEmpty().any { it?.toString()?.contains(needle) == true }
    }

    // Every list read answers all rows: the spec settles one read matched by (type, name), not its method.
    fun preferencesHolding(vararg rows: Preference): PreferenceRepository {
        val type = PreferenceRepository::class.java
        return type.cast(
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
                if (method.returnType == List::class.java) rows.toList() else error("Unexpected call: ${method.name}")
            },
        )
    }

    // Written by hand: MockK's any() cannot build a SocialToken, whose subtypes are all value classes.
    fun verifierAnswering(principal: SocialPrincipal): SocialVerifier = object : SocialVerifier {
        override fun verifyAndExtract(token: SocialToken, nonce: String?): SocialPrincipal = principal
    }

    given("AC12 UserService.createUser sign-up log") {
        `when`("a user signs up with a verified email") {
            then("AC12 logs the user uuid and omits the email") {
                val email = "signup-private@secret-domain.test"
                val userRepository = mockk<UserRepository>(relaxed = true)
                every { userRepository.saveAndFlush(any<User>()) } answers { firstArg() }
                val service = UserService(
                    userRepository,
                    preferencesHolding(
                        Preference(PreferenceType.GENDER, Gender.M.name),
                        Preference(PreferenceType.AGE, Age.TWENTY.name),
                    ),
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                )
                val request = RegistrationRequest(
                    nickname = "newuser",
                    bio = null,
                    gender = Gender.M,
                    age = Age.TWENTY,
                    personalities = emptyList(),
                    travelStyles = emptyList(),
                    diet = emptyList(),
                    etc = emptyList(),
                    authProvider = AuthProvider.GOOGLE,
                    idToken = "id-token-value",
                    agreedTermsUuids = emptyList(),
                )
                val principal = SocialPrincipal(AuthProvider.GOOGLE, "google-sub", email)
                var created: User? = null

                val logs = captureLogs(UserService::class.java) {
                    created = service.createUser(request, principal)
                }

                val uuid = created?.uuid ?: error("Created user missing")
                logs.containsText(uuid.toString()).shouldBeTrue()
                logs.containsText(email).shouldBeFalse()
            }
        }
    }

    given("AC12 UserAuthService.loginViaSocial logs") {
        listOf(
            "idToken" to LoginRequest(AuthProvider.KAKAO, idToken = "z9q7x-secret-id-token"),
            "accessToken" to LoginRequest(AuthProvider.KAKAO, accessToken = "z9q7x-secret-access-token"),
        ).forEach { (kind, request) ->
            `when`("logging in with $kind") {
                then("AC12 logs provider and uuid without any token prefix or email") {
                    val tokenPrefix = "z9q7x"
                    val email = "login-private@secret-domain.test"
                    val user = User(email, "loginuser", AuthProvider.KAKAO, "kakao-sub")
                    val verifier = verifierAnswering(SocialPrincipal(AuthProvider.KAKAO, "kakao-sub", email))
                    val registry = mockk<SocialVerifierRegistry> {
                        every { get(AuthProvider.KAKAO) } returns verifier
                    }
                    val userRepository = mockk<UserRepository> {
                        every { findBySocialAccount(AuthProvider.KAKAO, "kakao-sub") } returns user
                    }
                    val issuer = mockk<TokenPairIssuer> {
                        every { issue(user) } returns TokenResponse(user.uuid, "access", "refresh")
                    }
                    val service = UserAuthService(
                        socialVerifierRegistry = registry,
                        userRepository = userRepository,
                        jwtProvider = mockk(relaxed = true),
                        refreshTokenRepository = mockk(relaxed = true),
                        tokenPairIssuer = issuer,
                        transactionTemplate = TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true)),
                        rotationOverlapSeconds = 30L,
                    )

                    val logs = captureLogs(UserAuthService::class.java) {
                        service.loginViaSocial(request)
                    }

                    logs.any {
                        it.formattedMessage.contains("request received", ignoreCase = true) &&
                            it.formattedMessage.contains(AuthProvider.KAKAO.name) &&
                            !it.formattedMessage.contains(tokenPrefix)
                    }.shouldBeTrue()
                    logs.containsText(tokenPrefix).shouldBeFalse()
                    logs.containsText(email).shouldBeFalse()
                    logs.containsText(user.uuid.toString()).shouldBeTrue()
                }
            }
        }
    }

    given("AC12 DevUserAuthService logs") {
        `when`("registerOrLogin creates or re-authenticates a dev user") {
            then("AC12 logs the user uuid and omits the email") {
                val email = "dev-login-private@secret-domain.test"
                val user = User(email, "devuser", AuthProvider.KAKAO, "dev-$email")
                val userRepository = mockk<UserRepository> {
                    every { findByEmail(email) } returns user
                }
                val issuer = mockk<TokenPairIssuer> {
                    every { issue(user) } returns TokenResponse(user.uuid, "access", "refresh")
                }
                val service = DevUserAuthService(userRepository, issuer)

                val logs = captureLogs(DevUserAuthService::class.java) {
                    service.registerOrLogin(DevRegisterRequest(email, "devuser"))
                }

                logs.containsText(user.uuid.toString()).shouldBeTrue()
                logs.containsText(email).shouldBeFalse()
            }
        }

        `when`("getTokenForUser issues a token for an existing user") {
            then("AC12 logs the user uuid and omits the email") {
                val email = "dev-token-private@secret-domain.test"
                val user = User(email, "devuser", AuthProvider.KAKAO, "dev-$email")
                val userRepository = mockk<UserRepository> {
                    every { findByUuid(user.uuid) } returns user
                }
                val issuer = mockk<TokenPairIssuer> {
                    every { issue(user) } returns TokenResponse(user.uuid, "access", "refresh")
                }
                val service = DevUserAuthService(userRepository, issuer)

                val logs = captureLogs(DevUserAuthService::class.java) {
                    service.getTokenForUser(user.uuid)
                }

                logs.containsText(user.uuid.toString()).shouldBeTrue()
                logs.containsText(email).shouldBeFalse()
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PreferenceBatchAcceptanceTest.kt`

Cases: AC5, AC6, AC7

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.social.SocialPrincipal
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PreferenceNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostService
import com.dogGetDrunk.meetjyou.post.dto.CompanionSpec
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.CompPreference
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.Diet
import com.dogGetDrunk.meetjyou.preference.Etc
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.TravelStyle
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserService
import com.dogGetDrunk.meetjyou.user.dto.RegistrationRequest
import com.dogGetDrunk.meetjyou.user.dto.UserUpdateRequest
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.hibernate.resource.jdbc.spi.StatementInspector
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

class PreferenceSqlInspector : StatementInspector {
    override fun inspect(sql: String): String {
        recorded.get().add(sql)
        return sql
    }

    companion object {
        private val recorded: ThreadLocal<MutableList<String>> = ThreadLocal.withInitial { mutableListOf() }

        fun reset() = recorded.get().clear()

        fun statements(): List<String> = recorded.get().toList()
    }
}

private const val INSPECTOR_PROPERTY = "spring.jpa.properties.hibernate.session_factory.statement_inspector"
private const val INSPECTOR_CLASS = "com.dogGetDrunk.meetjyou.acceptance.PreferenceSqlInspector"

@SpringBootTest(properties = ["$INSPECTOR_PROPERTY=$INSPECTOR_CLASS"])
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class PreferenceBatchAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var companionMemberRepository: CompanionMemberRepository
    @Autowired private lateinit var companionApplicationRepository: CompanionApplicationRepository
    @Autowired private lateinit var applicationInboxRepository: ApplicationInboxRepository
    @Autowired private lateinit var companionPlanReader: CompanionPlanReader
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var compPreferenceRepository: CompPreferenceRepository
    @Autowired private lateinit var userPreferenceRepository: UserPreferenceRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val currentUuid = ThreadLocal<UUID>()
    private val currentUserProvider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(transactionManager) }

    private val companionService by lazy {
        CompanionService(
            postRepository, companionPlanReader, chatRoomRepository,
            mockk(relaxed = true), mockk(relaxed = true), companionMemberRepository,
            companionApplicationRepository, applicationInboxRepository, userRepository,
            mockk(relaxed = true), currentUserProvider, PlaceTestDoubles.regionCatalog(),
        )
    }
    private val postService by lazy {
        PostService(
            postRepository, userRepository, compPreferenceRepository, preferenceRepository,
            companionService, companionPlanReader, companionMemberRepository,
            mockk(relaxed = true), currentUserProvider, chatRoomRepository,
            mockk(relaxed = true), PlaceTestDoubles.regionCatalog(),
        )
    }
    private val userService by lazy {
        UserService(
            userRepository, preferenceRepository, userPreferenceRepository,
            currentUserProvider, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        )
    }

    init {
        extensions(SpringExtension())
        beforeSpec {
            every { currentUserProvider.uuid } answers { currentUuid.get() }
            every { currentUserProvider.user } answers {
                userRepository.findByUuid(currentUuid.get()) ?: error("Test user missing")
            }
        }
        afterEach {
            currentUuid.remove()
            deleteAllRows()
        }

        given("AC5 PostService.updatePost companion preferences") {
            `when`("0 preferences are provided") {
                then("AC5 issues zero preference SELECTs and stores nothing") {
                    val (host, post) = seedPublishedPost()
                    PreferenceSqlInspector.reset()

                    runAs(host.uuid) { postService.updatePost(post.uuid, editWith(CompanionSpec())) }

                    countPreferenceSelects() shouldBe 0
                    storedCompPrefs(post.uuid).shouldBeEmpty()
                }
            }
            `when`("1 preference type is provided") {
                then("AC5 reads preference at most once and stores the exact pair") {
                    val (host, post) = seedPublishedPost()
                    seedAllStandardPreferences()
                    val spec = CompanionSpec(gender = listOf(Gender.M))
                    PreferenceSqlInspector.reset()

                    runAs(host.uuid) { postService.updatePost(post.uuid, editWith(spec)) }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedCompPrefs(post.uuid) shouldContainExactlyInAnyOrder listOf(PreferenceType.GENDER to "M")
                }
            }
            `when`("all 6 preference types are provided") {
                then("AC5 reads preference at most once and stores every pair") {
                    val (host, post) = seedPublishedPost()
                    seedAllStandardPreferences()
                    val spec = sixTypeSpec()
                    PreferenceSqlInspector.reset()

                    runAs(host.uuid) { postService.updatePost(post.uuid, editWith(spec)) }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedCompPrefs(post.uuid) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
            `when`("the same name exists only under another PreferenceType") {
                then("AC5 rejects the mismatch with PreferenceNotFoundException") {
                    val (host, post) = seedPublishedPost()
                    tx.executeWithoutResult {
                        preferenceRepository.save(Preference(PreferenceType.TRAVEL_STYLE, "M"))
                    }
                    val spec = CompanionSpec(gender = listOf(Gender.M))

                    val error = shouldThrow<PreferenceNotFoundException> {
                        runAs(host.uuid) { postService.updatePost(post.uuid, editWith(spec)) }
                    }

                    error.errorCode shouldBe ErrorCode.PREFERENCE_NOT_FOUND
                    storedCompPrefs(post.uuid).shouldBeEmpty()
                }
            }
        }

        given("AC5 PostService.createPost publishing a hidden companion") {
            `when`("all 6 preference types are provided") {
                then("AC5 reads preference at most once and stores every pair") {
                    val (host, party) = seedHiddenCompanion()
                    seedAllStandardPreferences()
                    val request = CreatePostRequest(
                        partyUuid = party.legacyPartyUuid,
                        title = "Title",
                        content = "Body",
                        isInstant = false,
                        companionSpec = sixTypeSpec(),
                    )
                    PreferenceSqlInspector.reset()

                    runAs(host.uuid) { postService.createPost(request) }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedCompPrefs(party.uuid) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
        }

        given("AC6 UserService.createUser") {
            `when`("all 6 preference types are populated") {
                then("AC6 reads preference at most once and stores every pair") {
                    seedAllStandardPreferences()
                    val request = fullRegistrationRequest()
                    val principal = SocialPrincipal(AuthProvider.KAKAO, "sub-full", null)
                    PreferenceSqlInspector.reset()

                    val user = tx.execute { userService.createUser(request, principal) }
                        ?: error("Created user missing")

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
            `when`("optional selections are empty") {
                then("AC6 reads preference at most once and stores only the selected types") {
                    seedAllStandardPreferences()
                    val request = RegistrationRequest(
                        nickname = shortNickname(),
                        bio = null,
                        gender = Gender.F,
                        age = Age.THIRTY,
                        personalities = listOf(Personality.BOLD),
                        travelStyles = emptyList(),
                        diet = emptyList(),
                        etc = emptyList(),
                        authProvider = AuthProvider.KAKAO,
                        idToken = "id-token",
                        agreedTermsUuids = emptyList(),
                    )
                    val principal = SocialPrincipal(AuthProvider.KAKAO, "sub-partial", null)
                    PreferenceSqlInspector.reset()

                    val user = tx.execute { userService.createUser(request, principal) }
                        ?: error("Created user missing")

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder listOf(
                        PreferenceType.GENDER to "F",
                        PreferenceType.AGE to "THIRTY",
                        PreferenceType.PERSONALITY to "BOLD",
                    )
                }
            }
        }

        given("AC6 UserService.updateUser and bulk delete") {
            `when`("replacing all 6 types while keeping some existing preferences") {
                then("AC6 reads preference at most once, deletes at most once, and stores the new set") {
                    seedAllStandardPreferences()
                    val user = seedUserWithStandardPreferences()
                    val update = UserUpdateRequest(
                        nickname = user.nickname,
                        bio = "Updated",
                        gender = Gender.M,
                        age = Age.THIRTY,
                        personalities = listOf(Personality.INTROVERTED, Personality.BOLD),
                        travelStyles = listOf(TravelStyle.RELAX),
                        diet = listOf(Diet.VEGAN),
                        etc = listOf(Etc.NOT_SMOKE),
                    )
                    PreferenceSqlInspector.reset()

                    runAs(user.uuid) { userService.updateUser(update) }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    countUserPreferenceDeletes() shouldBeLessThanOrEqual 1
                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder listOf(
                        PreferenceType.GENDER to "M",
                        PreferenceType.AGE to "THIRTY",
                        PreferenceType.PERSONALITY to "INTROVERTED",
                        PreferenceType.PERSONALITY to "BOLD",
                        PreferenceType.TRAVEL_STYLE to "RELAX",
                        PreferenceType.DIET to "VEGAN",
                        PreferenceType.ETC to "NOT_SMOKE",
                    )
                }
            }
            `when`("optional lists are emptied on update") {
                then("AC6 clears the emptied types with at most one DELETE and at most one SELECT") {
                    seedAllStandardPreferences()
                    val user = seedUserWithStandardPreferences()
                    val update = UserUpdateRequest(
                        nickname = user.nickname,
                        bio = null,
                        gender = Gender.M,
                        age = Age.TWENTY,
                        personalities = listOf(Personality.INTROVERTED),
                        travelStyles = emptyList(),
                        diet = emptyList(),
                        etc = emptyList(),
                    )
                    PreferenceSqlInspector.reset()

                    runAs(user.uuid) { userService.updateUser(update) }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    countUserPreferenceDeletes() shouldBeLessThanOrEqual 1
                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder listOf(
                        PreferenceType.GENDER to "M",
                        PreferenceType.AGE to "TWENTY",
                        PreferenceType.PERSONALITY to "INTROVERTED",
                    )
                }
            }
            `when`("deleteByUserIdAndTypeIn is called directly for two types") {
                then("AC6 deletes only those types of that user in one DELETE statement") {
                    seedAllStandardPreferences()
                    val target = seedUserWithStandardPreferences()
                    val other = seedUserWithStandardPreferences()
                    PreferenceSqlInspector.reset()

                    tx.executeWithoutResult {
                        userPreferenceRepository.deleteByUserIdAndTypeIn(
                            target.id,
                            listOf(PreferenceType.DIET, PreferenceType.ETC),
                        )
                    }

                    countUserPreferenceDeletes() shouldBe 1
                    storedUserPrefs(target.id) shouldContainExactlyInAnyOrder listOf(
                        PreferenceType.GENDER to "M",
                        PreferenceType.AGE to "TWENTY",
                        PreferenceType.PERSONALITY to "INTROVERTED",
                        PreferenceType.TRAVEL_STYLE to "FOOD",
                    )
                    storedUserPrefs(other.id) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
        }

        given("AC7 missing preference mixed into an update") {
            `when`("PostService.updatePost includes a missing preference name") {
                then("AC7 throws PreferenceNotFoundException and preserves previous CompPreference rows") {
                    val (host, post) = seedPublishedPost()
                    tx.executeWithoutResult {
                        val stored = preferenceRepository.save(Preference(PreferenceType.GENDER, "M"))
                        compPreferenceRepository.save(CompPreference(post, stored))
                    }
                    val spec = CompanionSpec(gender = listOf(Gender.M), age = listOf(Age.TWENTY))

                    shouldThrow<PreferenceNotFoundException> {
                        runAs(host.uuid) { postService.updatePost(post.uuid, editWith(spec)) }
                    }

                    storedCompPrefs(post.uuid) shouldContainExactlyInAnyOrder listOf(PreferenceType.GENDER to "M")
                }
            }
            `when`("UserService.updateUser includes a missing preference name") {
                then("AC7 throws IllegalStateException and preserves previous UserPreference rows") {
                    seedAllStandardPreferences()
                    val user = seedUserWithStandardPreferences()
                    tx.executeWithoutResult { deleteBoldPersonality() }

                    shouldThrow<IllegalStateException> {
                        runAs(user.uuid) { userService.updateUser(updateAddingBold(user)) }
                    }

                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
            `when`("UserService.updateUser includes a name present only under another PreferenceType") {
                then("AC7 throws IllegalStateException and preserves previous UserPreference rows") {
                    seedAllStandardPreferences()
                    val user = seedUserWithStandardPreferences()
                    tx.executeWithoutResult {
                        deleteBoldPersonality()
                        preferenceRepository.save(Preference(PreferenceType.TRAVEL_STYLE, "BOLD"))
                    }

                    shouldThrow<IllegalStateException> {
                        runAs(user.uuid) { userService.updateUser(updateAddingBold(user)) }
                    }

                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
        }
    }

    // Users go last and through the entity: sign-up also stores a social account row, which only the
    // cascade removes. A batch delete would break its foreign key and roll the whole cleanup back.
    private fun deleteAllRows() = tx.executeWithoutResult {
        compPreferenceRepository.deleteAllInBatch()
        userPreferenceRepository.deleteAllInBatch()
        preferenceRepository.deleteAllInBatch()
        chatRoomRepository.deleteAllInBatch()
        companionMemberRepository.deleteAllInBatch()
        postRepository.deleteAllInBatch()
        userRepository.deleteAll()
    }

    private fun editWith(spec: CompanionSpec) = UpdatePostRequest("Title", "Body", false, spec)

    private fun updateAddingBold(user: User) = UserUpdateRequest(
        nickname = user.nickname,
        bio = "Changed",
        gender = Gender.M,
        age = Age.TWENTY,
        personalities = listOf(Personality.INTROVERTED, Personality.BOLD),
        travelStyles = listOf(TravelStyle.FOOD),
        diet = listOf(Diet.ANYTHING),
        etc = listOf(Etc.DONT_CARE),
    )

    private fun deleteBoldPersonality() {
        val bold = preferenceRepository.findAllByTypeAndNameIn(PreferenceType.PERSONALITY, listOf("BOLD"))
        preferenceRepository.deleteAll(bold)
    }

    private fun seedAllStandardPreferences() = tx.executeWithoutResult {
        STANDARD_PREFERENCES.forEach { (type, name) -> preferenceRepository.save(Preference(type, name)) }
    }

    private fun seedUserWithStandardPreferences(): User = tx.execute {
        val id = shortNickname()
        val user = userRepository.save(User(null, id, AuthProvider.KAKAO, "ext-$id"))
        SIX_TYPE_EXPECTED.forEach { (type, name) ->
            val pref = preferenceRepository.findAllByTypeAndNameIn(type, listOf(name)).single()
            userPreferenceRepository.save(UserPreference(user, pref))
        }
        user
    } ?: error("User seed failed")

    private fun seedPublishedPost(): Pair<User, Post> = tx.execute {
        val id = shortNickname()
        val host = userRepository.save(User(null, id, AuthProvider.KAKAO, "ext-$id"))
        val post = postRepository.save(Post(START, FINISH, "Seoul", 1, 4, "Trip"))
        companionMemberRepository.save(CompanionMember(post, host, CompanionRole.HOST))
        chatRoomRepository.save(ChatRoom(post))
        post.publish(host, "Trip", "Content", false)
        host to postRepository.save(post)
    } ?: error("Post seed failed")

    private fun seedHiddenCompanion(): Pair<User, Post> = tx.execute {
        val id = shortNickname()
        val host = userRepository.save(User(null, id, AuthProvider.KAKAO, "ext-$id"))
        val party = postRepository.save(Post(START, FINISH, "Seoul", 1, 4, "Draft"))
        companionMemberRepository.save(CompanionMember(party, host, CompanionRole.HOST))
        chatRoomRepository.save(ChatRoom(party))
        host to party
    } ?: error("Companion seed failed")

    private fun sixTypeSpec() = CompanionSpec(
        gender = listOf(Gender.M),
        age = listOf(Age.TWENTY),
        personalities = listOf(Personality.INTROVERTED),
        travelStyles = listOf(TravelStyle.FOOD),
        diet = listOf(Diet.ANYTHING),
        etc = listOf(Etc.DONT_CARE),
    )

    private fun fullRegistrationRequest() = RegistrationRequest(
        nickname = shortNickname(),
        bio = null,
        gender = Gender.M,
        age = Age.TWENTY,
        personalities = listOf(Personality.INTROVERTED),
        travelStyles = listOf(TravelStyle.FOOD),
        diet = listOf(Diet.ANYTHING),
        etc = listOf(Etc.DONT_CARE),
        authProvider = AuthProvider.KAKAO,
        idToken = "id-token",
        agreedTermsUuids = emptyList(),
    )

    private fun storedCompPrefs(postUuid: UUID): List<Pair<PreferenceType, String>> = tx.execute {
        val post = postRepository.findVisibleByUuid(postUuid) ?: error("Post missing")
        compPreferenceRepository.findAllByPost(post).map { it.preference.type to it.preference.name }
    }.orEmpty()

    private fun storedUserPrefs(userId: Long): List<Pair<PreferenceType, String>> = tx.execute {
        userPreferenceRepository.findAllByUser_IdIn(listOf(userId))
            .map { it.preference.type to it.preference.name }
    }.orEmpty()

    private fun runAs(uuid: UUID, action: () -> Unit) {
        currentUuid.set(uuid)
        try {
            tx.executeWithoutResult { action() }
        } finally {
            currentUuid.remove()
        }
    }

    private fun countPreferenceSelects(): Int {
        val matching = PreferenceSqlInspector.statements().filter { PREFERENCE_SELECT.containsMatchIn(it) }
        return withClue("preference SELECTs:\n${matching.joinToString("\n")}") { matching.size }
    }

    private fun countUserPreferenceDeletes(): Int {
        val matching = PreferenceSqlInspector.statements().filter { USER_PREFERENCE_DELETE.containsMatchIn(it) }
        return withClue("user_preference DELETEs:\n${matching.joinToString("\n")}") { matching.size }
    }

    private fun shortNickname(): String = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)

    private companion object {
        const val NICKNAME_LENGTH = 8
        val START: Instant = Instant.parse("2030-05-01T00:00:00Z")
        val FINISH: Instant = Instant.parse("2030-05-03T00:00:00Z")
        val PREFERENCE_SELECT = Regex(
            """^\s*select\b[\s\S]*\bfrom\s+[`"]?preference[`"]?(?:\s|$)""",
            RegexOption.IGNORE_CASE,
        )
        val USER_PREFERENCE_DELETE = Regex(
            """^\s*delete\s+from\s+[`"]?user_preference[`"]?(?:\s|$)""",
            RegexOption.IGNORE_CASE,
        )
        val SIX_TYPE_EXPECTED = listOf(
            PreferenceType.GENDER to "M",
            PreferenceType.AGE to "TWENTY",
            PreferenceType.PERSONALITY to "INTROVERTED",
            PreferenceType.TRAVEL_STYLE to "FOOD",
            PreferenceType.DIET to "ANYTHING",
            PreferenceType.ETC to "DONT_CARE",
        )
        val STANDARD_PREFERENCES = SIX_TYPE_EXPECTED + listOf(
            PreferenceType.GENDER to "F",
            PreferenceType.AGE to "THIRTY",
            PreferenceType.PERSONALITY to "BOLD",
            PreferenceType.TRAVEL_STYLE to "RELAX",
            PreferenceType.DIET to "VEGAN",
            PreferenceType.ETC to "NOT_SMOKE",
        )
    }
}
```

## Questions

None.