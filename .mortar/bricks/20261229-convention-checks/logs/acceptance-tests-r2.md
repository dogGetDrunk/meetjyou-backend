### X-2 test-defect

- The approved intent puts the MySQL width of 20 characters on the preference name (AC1). It also records that these two classes save a 40-character preference name, so as they stand they fail at the save step, before they check anything of their own.
- The 40-character name comes only from the shared helper judged in X-1. What the two classes check (separate databases per context, the start-up refusal on a shared name) contradicts nothing in this brick's documents.
- The intent's risk section approves changing how the helper makes the name and keeping what is checked. The two classes do not compile without that helper, so the three files are replaced as one set, with both classes' assertions unchanged.

## Technique tables

Notes on this round:

- Rewritten files keep their cases and expected results. Expected locations are now built from a path and a line, because the project's line reference check scans test files too. Lines over the lint limit of 120 characters are split.
- The sign-up log test no longer assumes which repository method reads the preferences: the spec settles one query matched by (type, name), not its name.
- Property-based checks: none needed. No case states a rule over an open input range that the partitions below do not cover.

### Equivalence partitioning

| Case | Valid partitions | Invalid partitions |
|---|---|---|
| AC1 | value of exactly the width; null for the nullable bio | value one character over the width |
| AC2 | mapped equals MySQL; unbounded mapped at 4000 or more; column unknown to MySQL; empty input | mapped narrower; mapped wider; default 255 on a narrower column; unbounded mapped under 4000 |
| AC3 | same owner with another value; same value with another owner | the same row twice, for each of the four constraints; a constraint handled elsewhere gives no code |
| AC4 | named constraint; no `@Table`; no constraints; `unique = true` only; MySQL-only name listed | name missing; name empty; one of two missing; mapped name on no entity |
| AC5 | 0, 1 and 6 kinds on edit; 6 kinds on create | name stored only under another type |
| AC6 | all six kinds; optional kinds empty; kept, replaced and cleared kinds on update | none |
| AC7 | none | name missing from the table (post, user); name only under another type (user) |
| AC8 | call outside a loop; call in a `for` range; receiver that is no repository; clean helper; scope function | each loop form; each collection operation and variant; repository extension; direct, transitive and recursive helper |
| AC9 | none | words separated by space, slash, parentheses or comma; line, block and KDoc comments; exception or quote beside other Korean |
| AC10 | English only; one Korean word; three quote forms; English between Korean words; exact exception phrase; code string | none |
| AC11 | searchable region; JOINED member | unknown region; unsearchable region; no membership; LEFT; BANNED |
| AC12 | uuid or provider in the log | email in the log; part of an id token or access token in the log |

### Boundary value analysis

| Case | Boundary | Values tested |
|---|---|---|
| AC1 | widths 10, 20, 50, 64, 100 | width, width + 1 |
| AC2 | bounded width n | n - 1, n, n + 1 |
| AC2 | unbounded floor 4000 | 3999, 4000, above 4000 |
| AC5, AC6 | preference reads | 0 with nothing selected (post), at most 1 otherwise |
| AC6 | deletes on update | at most 1 |
| AC9, AC10 | consecutive Korean words | 1 passes, 2 is reported |

### Decision table: exceptions of the loop check (AC8)

| Call in a loop | Listed as an exception | Outcome |
|---|---|---|
| yes | no | reported |
| yes | yes | not reported, entry counts as used |
| no | yes | entry reported as unused |
| no | no | nothing |

### Decision table: comment check (AC9, AC10)

| Two or more Korean words in a row | All inside quotes or an exception phrase | Outcome |
|---|---|---|
| yes | no | reported |
| yes | yes | passes |
| no | either | passes |

### State transitions

| State before | Event | State after |
|---|---|---|
| row stored | the same row inserted again (AC3) | rejected, one row left |
| preferences stored | edit with a missing name (AC7) | error, the stored rows unchanged |
| preferences stored | edit with an emptied kind (AC6) | that kind cleared, the others as requested |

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
import org.springframework.transaction.support.TransactionCallback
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
                    val verifier = mockk<SocialVerifier> {
                        every { verifyAndExtract(any(), any()) } returns
                            SocialPrincipal(AuthProvider.KAKAO, "kakao-sub", email)
                    }
                    val registry = mockk<SocialVerifierRegistry> {
                        every { get(AuthProvider.KAKAO) } returns verifier
                    }
                    val userRepository = mockk<UserRepository> {
                        every { findBySocialAccount(AuthProvider.KAKAO, "kakao-sub") } returns user
                    }
                    val issuer = mockk<TokenPairIssuer> {
                        every { issue(user) } returns TokenResponse(user.uuid, "access", "refresh")
                    }
                    val txTemplate = mockk<TransactionTemplate> {
                        every { execute(any<TransactionCallback<TokenResponse>>()) } answers {
                            firstArg<TransactionCallback<TokenResponse>>().doInTransaction(mockk(relaxed = true))
                        }
                    }
                    val service = UserAuthService(
                        socialVerifierRegistry = registry,
                        userRepository = userRepository,
                        jwtProvider = mockk(relaxed = true),
                        refreshTokenRepository = mockk(relaxed = true),
                        tokenPairIssuer = issuer,
                        transactionTemplate = txTemplate,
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ColumnLengthAcceptanceTest.kt`
Cases: AC1

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ColumnLengthAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var noticeRepository: NoticeRepository
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var termsRepository: TermsRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var appVersionRepository: AppVersionRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

    init {
        extensions(SpringExtension())

        given("AC1 Notice.title column length 50") {
            `when`("saved with exactly 50 characters") {
                then("AC1 persists the full title") {
                    val title = exactLengthUnique(NOTICE_TITLE_MAX)
                    val saved = saveInTx { noticeRepository.saveAndFlush(Notice(title, "body")) }

                    readInTx { noticeRepository.findByUuid(saved.uuid)?.title } shouldBe title
                }
            }
            `when`("saved with 51 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(NOTICE_TITLE_MAX + 1)
                    val candidate = Notice(tooLong, "body")

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { noticeRepository.saveAndFlush(candidate) }
                    }
                    readInTx { noticeRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 Preference.name column length 20") {
            `when`("saved with exactly 20 characters") {
                then("AC1 persists the full name") {
                    val name = exactLengthUnique(PREFERENCE_NAME_MAX)
                    saveInTx { preferenceRepository.saveAndFlush(Preference(PreferenceType.ETC, name)) }

                    val found = findPreferences(name)
                    found.shouldHaveSize(1)
                    found.single().name shouldBe name
                }
            }
            `when`("saved with 21 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(PREFERENCE_NAME_MAX + 1)

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { preferenceRepository.saveAndFlush(Preference(PreferenceType.ETC, tooLong)) }
                    }
                    findPreferences(tooLong).shouldBeEmpty()
                }
            }
        }

        given("AC1 Terms.version column length 20") {
            `when`("saved with exactly 20 characters") {
                then("AC1 persists the full version") {
                    val version = exactLengthUnique(TERMS_VERSION_MAX)
                    val candidate = newTerms(version = version)
                    saveInTx { termsRepository.saveAndFlush(candidate) }

                    readInTx { termsRepository.findByUuid(candidate.uuid)?.version } shouldBe version
                }
            }
            `when`("saved with 21 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newTerms(version = exactLengthUnique(TERMS_VERSION_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { termsRepository.saveAndFlush(candidate) }
                    }
                    readInTx { termsRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 Terms.contentHash column length 64") {
            `when`("saved with exactly 64 characters") {
                then("AC1 persists the full content hash") {
                    val hash = exactLengthUnique(TERMS_HASH_MAX)
                    val candidate = newTerms(contentHash = hash)
                    saveInTx { termsRepository.saveAndFlush(candidate) }

                    readInTx { termsRepository.findByUuid(candidate.uuid)?.contentHash } shouldBe hash
                }
            }
            `when`("saved with 65 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newTerms(contentHash = exactLengthUnique(TERMS_HASH_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { termsRepository.saveAndFlush(candidate) }
                    }
                    readInTx { termsRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 User.nickname column length 10") {
            `when`("saved with exactly 10 characters") {
                then("AC1 persists the full nickname") {
                    val nickname = exactLengthUnique(USER_NICKNAME_MAX)
                    val candidate = newUser(nickname = nickname)
                    saveInTx { userRepository.saveAndFlush(candidate) }

                    readInTx { userRepository.findByUuid(candidate.uuid)?.nickname } shouldBe nickname
                }
            }
            `when`("saved with 11 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newUser(nickname = exactLengthUnique(USER_NICKNAME_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { userRepository.saveAndFlush(candidate) }
                    }
                    readInTx { userRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 User.externalId column length 100") {
            `when`("saved with exactly 100 characters") {
                then("AC1 persists the full externalId") {
                    val externalId = exactLengthUnique(USER_EXTERNAL_ID_MAX)
                    val candidate = newUser(externalId = externalId)
                    saveInTx { userRepository.saveAndFlush(candidate) }

                    readInTx { userRepository.findByUuid(candidate.uuid)?.externalId } shouldBe externalId
                }
            }
            `when`("saved with 101 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newUser(externalId = exactLengthUnique(USER_EXTERNAL_ID_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { userRepository.saveAndFlush(candidate) }
                    }
                    readInTx { userRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 User.bio column length 50") {
            `when`("saved with null bio") {
                then("AC1 persists null bio") {
                    val candidate = newUser(bio = null)
                    saveInTx { userRepository.saveAndFlush(candidate) }

                    val loaded = readInTx { userRepository.findByUuid(candidate.uuid) }
                    loaded.shouldNotBeNull()
                    loaded.bio.shouldBeNull()
                }
            }
            `when`("saved with exactly 50 characters") {
                then("AC1 persists the full bio") {
                    val bio = exactLengthUnique(USER_BIO_MAX)
                    val candidate = newUser(bio = bio)
                    saveInTx { userRepository.saveAndFlush(candidate) }

                    readInTx { userRepository.findByUuid(candidate.uuid)?.bio } shouldBe bio
                }
            }
            `when`("saved with 51 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newUser(bio = exactLengthUnique(USER_BIO_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { userRepository.saveAndFlush(candidate) }
                    }
                    readInTx { userRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 AppVersion.version column length 20") {
            `when`("saved with exactly 20 characters") {
                then("AC1 persists the full version") {
                    val version = exactLengthUnique(APP_VERSION_MAX)
                    saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false)) }

                    findAndroidVersion(version)?.version shouldBe version
                }
            }
            `when`("saved with 21 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(APP_VERSION_MAX + 1)

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, tooLong, false)) }
                    }
                    findAndroidVersion(tooLong).shouldBeNull()
                }
            }
        }
    }

    private fun findPreferences(name: String): List<Preference> =
        readInTx { preferenceRepository.findAllByTypeAndNameIn(PreferenceType.ETC, listOf(name)) }

    private fun findAndroidVersion(version: String): AppVersion? =
        readInTx { appVersionRepository.findByVersionAndPlatform(version, Platform.ANDROID) }

    private fun newTerms(
        version: String = exactLengthUnique(TERMS_VERSION_MAX),
        contentHash: String = exactLengthUnique(TERMS_HASH_MAX),
    ): Terms = Terms(
        type = TermsType.TERMS_OF_SERVICE,
        version = version,
        displayText = "Terms display text",
        required = true,
        contentObjectKey = "terms/published/${UUID.randomUUID()}.html",
        contentHash = contentHash,
        status = TermsStatus.INACTIVE,
        effectiveAt = Instant.now(),
    )

    private fun newUser(
        nickname: String = exactLengthUnique(USER_NICKNAME_MAX),
        externalId: String = exactLengthUnique(USER_NICKNAME_MAX),
        bio: String? = null,
    ): User {
        val user = User(
            email = null,
            nickname = nickname,
            authProvider = AuthProvider.KAKAO,
            externalId = externalId,
        )
        user.bio = bio
        return user
    }

    private fun exactLengthUnique(length: Int): String {
        val seed = UUID.randomUUID().toString().replace(DASH, "")
        return seed.repeat((length / seed.length) + 1).take(length)
    }

    private fun <T : Any> saveInTx(action: () -> T): T =
        tx.execute { action() } ?: error("Transaction returned null")

    private fun <T> readInTx(action: () -> T): T =
        tx.execute { action() } as T

    private companion object {
        const val DASH = "-"
        const val NOTICE_TITLE_MAX = 50
        const val PREFERENCE_NAME_MAX = 20
        const val TERMS_VERSION_MAX = 20
        const val TERMS_HASH_MAX = 64
        const val USER_NICKNAME_MAX = 10
        const val USER_EXTERNAL_ID_MAX = 100
        const val USER_BIO_MAX = 50
        const val APP_VERSION_MAX = 20
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/KoreanCommentsAcceptanceTest.kt`
Cases: AC9, AC10

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.KoreanComments
import com.dogGetDrunk.meetjyou.convention.SourceText
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder

// The project's line reference check reads this file too, so no literal joins a file name and a line.
private fun at(path: String, line: Int): String = "$path:$line"

class KoreanCommentsAcceptanceTest : BehaviorSpec({

    given("AC9 comments with two or more consecutive Hangul words outside quotes") {
        `when`("line comments separate Hangul words with space, slash, parentheses, or comma") {
            then("AC9 reports the path and line of every offending line") {
                val source = SourceText(
                    "Sample.kt",
                    """
                    package sample
                    // 여행 동행
                    // 지역/장소
                    // 지역(시도)
                    // 지역, 장소
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("Sample.kt", 2),
                    at("Sample.kt", 3),
                    at("Sample.kt", 4),
                    at("Sample.kt", 5),
                )
            }
        }

        `when`("block comments and KDoc contain consecutive Hangul words") {
            then("AC9 reports the exact comment lines") {
                val source = SourceText(
                    "Docs.kt",
                    """
                    package sample
                    /* 여행 동행 설명 */
                    /**
                     * 동행 목록 조회
                     */
                    class Docs
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("Docs.kt", 2),
                    at("Docs.kt", 4),
                )
            }
        }

        `when`("an exception phrase shares a line with other Korean words") {
            then("AC9 blanks only the exception phrase and still flags the line") {
                val source = SourceText(
                    "RegionDoc.kt",
                    """
                    package sample
                    // 수원시 장안구 검색 결과
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source), setOf("수원시 장안구")) shouldContainExactly
                    listOf(at("RegionDoc.kt", 2))
            }
        }

        `when`("a quoted Korean phrase shares a line with unquoted consecutive Hangul words") {
            then("AC9 still reports the line") {
                val source = SourceText(
                    "Mixed.kt",
                    """
                    package sample
                    // "예시" 실제 설명
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactly listOf(at("Mixed.kt", 2))
            }
        }
    }

    given("AC10 allowed comments and code strings") {
        `when`("comments hold English, a single Hangul word, quoted Korean, or English between Hangul words") {
            then("AC10 reports nothing") {
                val source = SourceText(
                    "Allowed.kt",
                    """
                    package sample
                    // English comment only
                    // returns 동행 list
                    // example: "여행 동행 찾기"
                    // label '여행 동행'
                    // field `여행 동행`
                    // 첫째 and 둘째
                    val label = "여행 동행 찾기"
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)).shouldBeEmpty()
            }
        }

        `when`("a comment or KDoc contains only an exact exception phrase") {
            then("AC10 reports nothing") {
                val source = SourceText(
                    "ExceptionOnly.kt",
                    """
                    package sample
                    // 수원시 장안구
                    /**
                     * 수원시 장안구
                     */
                    class ExceptionOnly
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source), setOf("수원시 장안구")).shouldBeEmpty()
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
            tx.executeWithoutResult {
                compPreferenceRepository.deleteAllInBatch()
                userPreferenceRepository.deleteAllInBatch()
                preferenceRepository.deleteAllInBatch()
                chatRoomRepository.deleteAllInBatch()
                companionMemberRepository.deleteAllInBatch()
                postRepository.deleteAllInBatch()
                userRepository.deleteAllInBatch()
            }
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

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/RepositoryCallsInLoopsAcceptanceTest.kt`
Cases: AC8

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.RepositoryCallsInLoops
import com.dogGetDrunk.meetjyou.convention.SourceText
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe

// The project's line reference check reads this file too, so no literal joins a file name and a line.
private fun at(path: String, line: Int): String = "$path:$line"

class RepositoryCallsInLoopsAcceptanceTest : BehaviorSpec({

    given("AC8 direct repository calls inside loop constructs") {
        `when`("a repository is called inside for, while, do-while, and repeat loops") {
            then("AC8 reports the path and line in each loop body") {
                val source = SourceText(
                    "LoopSamples.kt",
                    """
                    package sample
                    class LoopSamples(private val userRepository: UserRepository) {
                        fun forLoop(ids: List<Long>) {
                            for (id in ids) {
                                userRepository.findById(id)
                            }
                        }
                        fun whileLoop(cond: Boolean, id: Long) {
                            while (cond) {
                                userRepository.findById(id)
                            }
                        }
                        fun doWhileLoop(cond: Boolean, id: Long) {
                            do {
                                userRepository.findById(id)
                            } while (cond)
                        }
                        fun repeatLoop(id: Long) {
                            repeat(3) {
                                userRepository.findById(id)
                            }
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("LoopSamples.kt", 5),
                    at("LoopSamples.kt", 10),
                    at("LoopSamples.kt", 15),
                    at("LoopSamples.kt", 20),
                )
            }
        }

        `when`("a repository is called inside collection operations and their variants") {
            listOf(
                "forEach" to "ids.forEach { userRepository.findById(it) }",
                "onEach" to "ids.onEach { userRepository.findById(it) }",
                "map" to "ids.map { userRepository.findById(it) }",
                "flatMap" to "ids.flatMap { userRepository.findAllById(listOf(it)) }",
                "filter" to "ids.filter { userRepository.existsById(it) }",
                "associate" to "ids.associate { it to userRepository.findById(it) }",
                "groupBy" to "ids.groupBy { userRepository.findById(it) }",
                "partition" to "ids.partition { userRepository.existsById(it) }",
                "any" to "ids.any { userRepository.existsById(it) }",
                "all" to "ids.all { userRepository.existsById(it) }",
                "none" to "ids.none { userRepository.existsById(it) }",
                "count" to "ids.count { userRepository.existsById(it) }",
                "find" to "ids.find { userRepository.existsById(it) }",
                "first" to "ids.first { userRepository.existsById(it) }",
                "last" to "ids.last { userRepository.existsById(it) }",
                "single" to "ids.single { userRepository.existsById(it) }",
                "fold" to "ids.fold(0) { acc, it -> acc + userRepository.countBy(it) }",
                "reduce" to "ids.reduce { acc, it -> userRepository.pick(acc, it) }",
                "sumOf" to "ids.sumOf { userRepository.countBy(it) }",
                "maxOf" to "ids.maxOf { userRepository.countBy(it) }",
                "minOf" to "ids.minOf { userRepository.countBy(it) }",
                "sortedBy" to "ids.sortedBy { userRepository.countBy(it) }",
                "distinctBy" to "ids.distinctBy { userRepository.findById(it) }",
                "takeWhile" to "ids.takeWhile { userRepository.existsById(it) }",
                "dropWhile" to "ids.dropWhile { userRepository.existsById(it) }",
                "removeIf" to "ids.toMutableList().removeIf { userRepository.existsById(it) }",
                "generateSequence" to "generateSequence { userRepository.findFirst() }",
                "forEachIndexed" to "ids.forEachIndexed { _, it -> userRepository.findById(it) }",
                "mapNotNull" to "ids.mapNotNull { userRepository.findById(it) }",
                "firstOrNull" to "ids.firstOrNull { userRepository.existsById(it) }",
                "associateBy" to "ids.associateBy { userRepository.findById(it) }",
                "associateWith" to "ids.associateWith { userRepository.findById(it) }",
                "mapTo" to "ids.mapTo(mutableListOf()) { userRepository.findById(it) }",
            ).forEach { (operation, body) ->
                then("AC8 flags $operation") {
                    val source = SourceText(
                        "Op.kt",
                        """
                        package sample
                        class Op(private val userRepository: UserRepository) {
                            fun run(ids: List<Long>) {
                                $body
                            }
                        }
                        """.trimIndent(),
                    )

                    RepositoryCallsInLoops.find(listOf(source)) shouldContainExactly listOf(at("Op.kt", 4))
                }
            }
        }
    }

    given("AC8 non-loop and non-repository calls") {
        `when`("the call is in a for range expression, outside loops, or on another receiver") {
            then("AC8 reports nothing") {
                val source = SourceText(
                    "Allowed.kt",
                    """
                    package sample
                    class Allowed(private val userRepository: UserRepository, private val helper: Helper) {
                        fun run(ids: List<Long>) {
                            userRepository.findAll()
                            for (user in userRepository.findAll()) {
                                helper.process(user)
                            }
                            ids.forEach { helper.save(it) }
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)).shouldBeEmpty()
            }
        }
    }

    given("AC8 extension functions on a Repository receiver") {
        `when`("a loop makes an unqualified or explicit this call inside a Repository extension") {
            then("AC8 flags both calls") {
                val source = SourceText(
                    "RepoExt.kt",
                    """
                    package sample
                    fun UserRepository.loadAll(ids: List<Long>) {
                        ids.forEach { findById(it) }
                        ids.forEach { this.findById(it) }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("RepoExt.kt", 3),
                    at("RepoExt.kt", 4),
                )
            }
        }

        `when`("a loop there calls only a scope function or a clean same-file helper") {
            then("AC8 reports nothing") {
                val source = SourceText(
                    "RepoExtClean.kt",
                    """
                    package sample
                    fun UserRepository.formatAll(ids: List<Long>): List<String> =
                        ids.map { id -> id.let { format(it) } }

                    private fun format(id: Long): String = id.toString()
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)).shouldBeEmpty()
            }
        }
    }

    given("AC8 same-file helper calls") {
        `when`("a loop calls a helper that directly or transitively calls a repository") {
            then("AC8 reports the call site in the loop") {
                val source = SourceText(
                    "Helpers.kt",
                    """
                    package sample
                    class Helpers(private val userRepository: UserRepository) {
                        fun run(ids: List<Long>) {
                            ids.forEach { directHelper(it) }
                            ids.forEach { outerHelper(it) }
                            ids.forEach { cleanHelper(it) }
                        }
                        private fun directHelper(id: Long) = userRepository.findById(id)
                        private fun outerHelper(id: Long) = directHelper(id)
                        private fun cleanHelper(id: Long) = id.toString()
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("Helpers.kt", 4),
                    at("Helpers.kt", 5),
                )
            }
        }

        `when`("same-file helpers recurse mutually and reach a repository") {
            then("AC8 terminates and reports the loop call site") {
                val source = SourceText(
                    "Recursive.kt",
                    """
                    package sample
                    class Recursive(private val userRepository: UserRepository) {
                        fun run(ids: List<Long>) {
                            ids.forEach { first(it) }
                        }
                        private fun first(id: Long) { second(id) }
                        private fun second(id: Long) {
                            userRepository.findById(id)
                            first(id)
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactly listOf(at("Recursive.kt", 4))
            }
        }
    }

    given("AC8 exceptions and unusedExceptions") {
        val source = SourceText(
            "Batch.kt",
            """
            package sample
            class Batch(private val userRepository: UserRepository) {
                fun allowed(ids: List<Long>) {
                    ids.forEach { userRepository.findById(it) }
                }
                fun forbidden(ids: List<Long>) {
                    ids.forEach { userRepository.findById(it) }
                }
            }
            """.trimIndent(),
        )

        `when`("an exception matches a real violation and another matches nothing") {
            then("AC8 suppresses only the matched function and reports the unused exception") {
                val exceptions = setOf("Batch.allowed", "Batch.stale")

                RepositoryCallsInLoops.find(listOf(source), exceptions) shouldContainExactly
                    listOf(at("Batch.kt", 7))
                RepositoryCallsInLoops.unusedExceptions(listOf(source), exceptions) shouldBe setOf("Batch.stale")
            }
        }

        `when`("all exceptions match violations") {
            then("AC8 returns an empty unusedExceptions set") {
                val exceptions = setOf("Batch.allowed")

                RepositoryCallsInLoops.unusedExceptions(listOf(source), exceptions) shouldBe emptySet<String>()
            }
        }

        `when`("sources are empty") {
            then("AC8 returns no findings and marks every exception unused") {
                val exceptions = setOf("Batch.allowed")

                RepositoryCallsInLoops.find(emptyList(), exceptions).shouldBeEmpty()
                RepositoryCallsInLoops.unusedExceptions(emptyList(), exceptions) shouldBe exceptions
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/UniqueConstraintAcceptanceTest.kt`
Cases: AC3

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.UniqueConstraintConflicts
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreference
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class UniqueConstraintAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var userPreferenceRepository: UserPreferenceRepository
    @Autowired private lateinit var notificationPreferenceRepository: UserNotificationPreferenceRepository
    @Autowired private lateinit var appVersionRepository: AppVersionRepository
    @Autowired private lateinit var termsRepository: TermsRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

    init {
        extensions(SpringExtension())

        given("AC3 UserPreference unique constraint uq_user_preference") {
            `when`("the same user and preference are inserted twice on H2") {
                then("AC3 maps the real H2 exception to CONCURRENT_REQUEST_CONFLICT and keeps one row") {
                    val user = saveUser()
                    val preference = savePreference()
                    saveInTx { userPreferenceRepository.saveAndFlush(UserPreference(user, preference)) }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx { userPreferenceRepository.saveAndFlush(UserPreference(user, preference)) }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.CONCURRENT_REQUEST_CONFLICT
                    readInTx { userPreferenceRepository.findAllByUser_IdIn(listOf(user.id)) }.shouldHaveSize(1)
                }
            }
            `when`("the same user gets two different preferences") {
                then("AC3 persists both rows") {
                    val user = saveUser()
                    val first = savePreference()
                    val second = savePreference()
                    saveInTx {
                        userPreferenceRepository.saveAndFlush(UserPreference(user, first))
                        userPreferenceRepository.saveAndFlush(UserPreference(user, second))
                    }

                    readInTx { userPreferenceRepository.findAllByUser_IdIn(listOf(user.id)) }.shouldHaveSize(2)
                }
            }
        }

        given("AC3 UserNotificationPreference unique constraint uk_unp_user_type") {
            `when`("the same user and notification type are inserted twice on H2") {
                then("AC3 maps the real H2 exception to CONCURRENT_REQUEST_CONFLICT and keeps one row") {
                    val user = saveUser()
                    saveInTx {
                        notificationPreferenceRepository.saveAndFlush(
                            UserNotificationPreference(user, NotificationType.CHAT_MESSAGE),
                        )
                    }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx {
                            notificationPreferenceRepository.saveAndFlush(
                                UserNotificationPreference(user, NotificationType.CHAT_MESSAGE),
                            )
                        }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.CONCURRENT_REQUEST_CONFLICT
                    readInTx { notificationPreferenceRepository.findAllByUser(user) }.shouldHaveSize(1)
                }
            }
            `when`("the same user gets two different notification types") {
                then("AC3 persists both rows") {
                    val user = saveUser()
                    saveInTx {
                        notificationPreferenceRepository.saveAndFlush(
                            UserNotificationPreference(user, NotificationType.CHAT_MESSAGE),
                        )
                        notificationPreferenceRepository.saveAndFlush(
                            UserNotificationPreference(user, NotificationType.NOTICE),
                        )
                    }

                    readInTx { notificationPreferenceRepository.findAllByUser(user) }.shouldHaveSize(2)
                }
            }
        }

        given("AC3 AppVersion unique constraint uk_version_platform") {
            `when`("the same version and platform are inserted twice on H2") {
                then("AC3 maps the real H2 exception to DUPLICATE_VERSION and keeps one row") {
                    val version = shortId()
                    saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false)) }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false)) }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.DUPLICATE_VERSION
                    countVersions(Platform.ANDROID, version) shouldBe 1
                }
            }
            `when`("the same version is inserted for different platforms") {
                then("AC3 persists both rows") {
                    val version = shortId()
                    saveInTx {
                        appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false))
                        appVersionRepository.saveAndFlush(AppVersion(Platform.IOS, version, false))
                    }

                    countVersions(Platform.ANDROID, version) shouldBe 1
                    countVersions(Platform.IOS, version) shouldBe 1
                }
            }
        }

        given("AC3 Terms unique constraint uk_terms_type_version") {
            `when`("the same type and version are inserted twice on H2") {
                then("AC3 maps the real H2 exception to DUPLICATE_TERMS_VERSION and keeps one row") {
                    val version = shortId()
                    saveInTx { termsRepository.saveAndFlush(newTerms(version)) }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx { termsRepository.saveAndFlush(newTerms(version)) }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.DUPLICATE_TERMS_VERSION
                    countTerms(version) shouldBe 1
                }
            }
            `when`("the same type is inserted with two different versions") {
                then("AC3 persists both rows") {
                    val first = shortId()
                    val second = shortId()
                    saveInTx {
                        termsRepository.saveAndFlush(newTerms(first))
                        termsRepository.saveAndFlush(newTerms(second))
                    }

                    countTerms(first) shouldBe 1
                    countTerms(second) shouldBe 1
                }
            }
        }

        given("AC3 a constraint handled outside UniqueConstraintConflicts") {
            `when`("a duplicate User.nickname violates uk_user_nickname on H2") {
                then("AC3 returns null from UniqueConstraintConflicts.errorCodeFor") {
                    val nickname = shortId().take(NICKNAME_LENGTH)
                    saveInTx {
                        userRepository.saveAndFlush(User(null, nickname, AuthProvider.KAKAO, shortId()))
                    }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx {
                            userRepository.saveAndFlush(User(null, nickname, AuthProvider.KAKAO, shortId()))
                        }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception).shouldBeNull()
                }
            }
        }
    }

    private fun saveUser(): User = saveInTx {
        val id = shortId()
        userRepository.saveAndFlush(User(null, id.take(NICKNAME_LENGTH), AuthProvider.KAKAO, id))
    }

    private fun savePreference(): Preference = saveInTx {
        preferenceRepository.saveAndFlush(Preference(PreferenceType.ETC, shortId()))
    }

    private fun countVersions(platform: Platform, version: String): Int =
        readInTx { appVersionRepository.findAllByPlatform(platform).count { it.version == version } }

    private fun countTerms(version: String): Int = readInTx {
        termsRepository.findAll().count { it.type == TermsType.TERMS_OF_SERVICE && it.version == version }
    }

    private fun newTerms(version: String): Terms = Terms(
        type = TermsType.TERMS_OF_SERVICE,
        version = version,
        displayText = "Terms text",
        required = true,
        contentObjectKey = "terms/published/${UUID.randomUUID()}.html",
        contentHash = "a".repeat(HASH_LENGTH),
        status = TermsStatus.INACTIVE,
        effectiveAt = Instant.now(),
    )

    private fun shortId(): String = UUID.randomUUID().toString().replace(DASH, "").take(SHORT_ID_LENGTH)

    private fun <T : Any> saveInTx(action: () -> T): T =
        tx.execute { action() } ?: error("Transaction returned null")

    private fun <T> readInTx(action: () -> T): T =
        tx.execute { action() } as T

    private companion object {
        const val DASH = "-"
        const val SHORT_ID_LENGTH = 16
        const val NICKNAME_LENGTH = 10
        const val HASH_LENGTH = 64
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/UniqueConstraintNamesAcceptanceTest.kt`
Cases: AC4

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.UniqueConstraintNames
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import jakarta.persistence.Column
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

@Table(uniqueConstraints = [UniqueConstraint(columnNames = ["a", "b"])])
private class UnnamedDefaultEntity

@Table(uniqueConstraints = [UniqueConstraint(name = "", columnNames = ["a"])])
private class UnnamedEmptyEntity

@Table(uniqueConstraints = [UniqueConstraint(name = "uk_valid", columnNames = ["a"])])
private class NamedConstraintEntity

@Table(
    uniqueConstraints = [
        UniqueConstraint(name = "uk_first", columnNames = ["a"]),
        UniqueConstraint(columnNames = ["b"]),
    ],
)
private class MixedConstraintEntity

private class WithoutTableEntity

@Table
private class EmptyConstraintsEntity

@Table
private class UniqueColumnOnlyEntity(
    @Column(unique = true)
    val token: String,
)

class UniqueConstraintNamesAcceptanceTest : BehaviorSpec({

    given("AC4 UniqueConstraintNames.unnamed") {
        `when`("an entity omits the constraint name") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(UnnamedDefaultEntity::class.java)) shouldContainExactly
                    listOf("UnnamedDefaultEntity")
            }
        }

        `when`("an entity declares an empty constraint name") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(UnnamedEmptyEntity::class.java)) shouldContainExactly
                    listOf("UnnamedEmptyEntity")
            }
        }

        `when`("an entity mixes one named and one unnamed constraint") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(MixedConstraintEntity::class.java)) shouldContainExactly
                    listOf("MixedConstraintEntity")
            }
        }

        `when`("entities have named constraints, no table annotation, no constraints, or unique columns only") {
            then("AC4 reports nothing") {
                val allowed = listOf(
                    NamedConstraintEntity::class.java,
                    WithoutTableEntity::class.java,
                    EmptyConstraintsEntity::class.java,
                    UniqueColumnOnlyEntity::class.java,
                )

                UniqueConstraintNames.unnamed(allowed).shouldBeEmpty()
            }
        }

        `when`("valid and invalid entities are passed together") {
            then("AC4 reports only the offending entity simple names") {
                val mixed = listOf(
                    NamedConstraintEntity::class.java,
                    UnnamedDefaultEntity::class.java,
                    UniqueColumnOnlyEntity::class.java,
                    MixedConstraintEntity::class.java,
                )

                UniqueConstraintNames.unnamed(mixed) shouldContainExactlyInAnyOrder
                    listOf("UnnamedDefaultEntity", "MixedConstraintEntity")
            }
        }
    }

    given("AC4 UniqueConstraintNames.undeclared") {
        val entities = listOf(NamedConstraintEntity::class.java, MixedConstraintEntity::class.java)

        `when`("a mapped name is declared on an entity") {
            then("AC4 reports nothing") {
                UniqueConstraintNames.undeclared(setOf("uk_valid", "uk_first"), entities).shouldBeEmpty()
            }
        }

        `when`("a mapped name is absent from all entities and not in mySqlOnly") {
            then("AC4 reports the missing constraint name") {
                UniqueConstraintNames.undeclared(setOf("uk_missing"), entities) shouldContainExactly
                    listOf("uk_missing")
            }
        }

        `when`("a mapped name is absent from all entities but listed in mySqlOnly") {
            then("AC4 exempts it") {
                UniqueConstraintNames.undeclared(
                    names = setOf("uk_terms_active_type"),
                    entities = entities,
                    mySqlOnly = setOf("uk_terms_active_type"),
                ).shouldBeEmpty()
            }
        }

        `when`("declared, mySqlOnly, and missing names are mixed") {
            then("AC4 reports only the missing names") {
                val undeclared = UniqueConstraintNames.undeclared(
                    names = setOf("uk_valid", "uk_terms_active_type", "uk_ghost_one", "uk_ghost_two"),
                    entities = entities,
                    mySqlOnly = setOf("uk_terms_active_type"),
                )

                undeclared shouldContainExactlyInAnyOrder listOf("uk_ghost_one", "uk_ghost_two")
            }
        }

        `when`("names is empty") {
            then("AC4 reports nothing") {
                UniqueConstraintNames.undeclared(emptySet(), entities).shouldBeEmpty()
            }
        }
    }
})
```

## Earlier tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/support/StoredRows.kt`
Contradicts: AC1

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability.support

import com.dogGetDrunk.meetjyou.place.RegionRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import org.springframework.context.ApplicationContext
import java.util.UUID

/** Reads and writes the database one context uses, through that context's own repositories. */
class StoredRows(context: ApplicationContext) {
    private val preferences = context.getBean(PreferenceRepository::class.java)
    private val regions = context.getBean(RegionRepository::class.java)

    /** Saves one row under a name nothing else uses and returns the name. */
    fun save(): String {
        val name = "$NAME_PREFIX${UUID.randomUUID().toString().replace(DASH, "").take(NAME_SUFFIX_LENGTH)}"
        preferences.save(Preference(PreferenceType.ETC, name))
        return name
    }

    fun has(name: String): Boolean =
        preferences.findAllByTypeAndNameIn(PreferenceType.ETC, listOf(name)).isNotEmpty()

    fun regionCount(): Long = regions.count()

    fun regionNames(vararg codes: String): List<String> = regions.findAllById(codes.toList()).map { it.name }

    private companion object {
        const val NAME_PREFIX = "row-"
        const val DASH = "-"
        const val NAME_SUFFIX_LENGTH = 16
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/ContextDatabaseAcceptanceTest.kt`
Contradicts: AC1

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability

import com.dogGetDrunk.meetjyou.acceptance.stability.support.StoredRows
import com.dogGetDrunk.meetjyou.acceptance.stability.support.TestApps
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/**
 * Contexts on the default test settings do not share a database, so closing one, which drops its
 * tables, reaches no other context (AC1, AC2, AC3).
 */
class ContextDatabaseAcceptanceTest : BehaviorSpec({

    given("AC1 기본 설정의 컨텍스트 2개") {
        listOf("먼저 뜬", "나중에 뜬").forEachIndexed { closedIndex, label ->
            then("AC1 $label 컨텍스트를 닫아도 남은 쪽의 테이블과 행이 그대로다") {
                TestApps.app().use { first ->
                    TestApps.app().use { second ->
                        val contexts = listOf(first, second)
                        val closed = contexts[closedIndex]
                        val survivor = StoredRows((contexts - closed).single())
                        val row = survivor.save()
                        val regions = survivor.regionCount()

                        closed.close()

                        survivor.has(row) shouldBe true
                        survivor.regionCount() shouldBe regions
                        survivor.has(survivor.save()) shouldBe true
                    }
                }
            }
        }
    }

    given("AC2 기본 설정의 컨텍스트 2개 중 하나에 저장한 행") {
        then("AC2 어느 쪽에서 저장해도 다른 컨텍스트에는 없다") {
            TestApps.app().use { first ->
                TestApps.app().use { second ->
                    val firstRows = StoredRows(first)
                    val secondRows = StoredRows(second)
                    val fromFirst = firstRows.save()
                    val fromSecond = secondRows.save()

                    firstRows.has(fromFirst) shouldBe true
                    secondRows.has(fromSecond) shouldBe true
                    secondRows.has(fromFirst) shouldBe false
                    firstRows.has(fromSecond) shouldBe false
                }
            }
        }
    }

    given("AC3 닫힌 컨텍스트와 같은 설정") {
        then("AC3 다시 띄우면 새 DB에 테이블과 초기 지역 데이터가 채워진다") {
            val (oldRow, seededRegions) = TestApps.app().use { context ->
                val rows = StoredRows(context)
                rows.save() to rows.regionCount()
            }

            TestApps.app().use { context ->
                val rows = StoredRows(context)

                seededRegions shouldBeGreaterThan 0L
                rows.regionCount() shouldBe seededRegions
                rows.regionNames("00", "11") shouldContainExactlyInAnyOrder listOf("미지정", "서울특별시")
                rows.has(oldRow) shouldBe false
                rows.has(rows.save()) shouldBe true
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/NamedDatabaseAcceptanceTest.kt`
Contradicts: AC1

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability

import com.dogGetDrunk.meetjyou.acceptance.stability.support.BareApp
import com.dogGetDrunk.meetjyou.acceptance.stability.support.BrokenApp
import com.dogGetDrunk.meetjyou.acceptance.stability.support.BrokenInitializer
import com.dogGetDrunk.meetjyou.acceptance.stability.support.StoredRows
import com.dogGetDrunk.meetjyou.acceptance.stability.support.TestApps
import com.dogGetDrunk.meetjyou.acceptance.stability.support.causes
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.util.UUID

private const val H2_MEMORY = "jdbc:h2:mem:"
private const val H2_OPTIONS = ";MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

// Never connected to: the bare application has no data source.
private const val MYSQL_URL = "jdbc:mysql://localhost/acceptance_shared"

// Makes the second context a different configuration from the first.
private val OTHER_CONFIGURATION = "acceptance.variant" to "second"

/**
 * Two live contexts on one named H2 database would drop each other's tables on close, so the second one
 * must not start (AC13). The main path runs the whole application; the rules on names and on failed
 * starts run an empty one, to which the same start-up check applies.
 */
class NamedDatabaseAcceptanceTest : BehaviorSpec({

    given("AC13 이름을 정한 H2 DB를 쓰는 살아 있는 앱") {
        then("AC13 설정이 다른 두 번째 컨텍스트는 DB 이름을 알리며 기동에 실패하고 첫 번째의 데이터는 그대로다") {
            val name = newName()
            TestApps.app(TestApps.DATABASE_URL to urlOf(name)).use { first ->
                val rows = StoredRows(first)
                val row = rows.save()

                val failure = shouldThrowAny {
                    TestApps.app(TestApps.DATABASE_URL to urlOf(name), OTHER_CONFIGURATION).close()
                }

                conflictMessage(failure) shouldContain "$H2_MEMORY$name"
                rows.has(row) shouldBe true
            }
        }

        then("AC13 첫 번째가 닫힌 뒤에는 두 번째 컨텍스트가 뜨고 테이블을 쓴다") {
            val name = newName()
            TestApps.app(TestApps.DATABASE_URL to urlOf(name)).close()

            TestApps.app(TestApps.DATABASE_URL to urlOf(name), OTHER_CONFIGURATION).use { second ->
                val rows = StoredRows(second)

                rows.regionCount() shouldBeGreaterThan 0L
                rows.has(rows.save()) shouldBe true
            }
        }
    }

    given("AC13 거절된 기동") {
        then("AC13 거절된 기동 뒤에도 첫 번째가 이름을 쥐고 있어 다음 기동도 실패한다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                repeat(2) {
                    val failure = shouldThrowAny { TestApps.bare(urlOf(name)).close() }

                    conflictMessage(failure) shouldContain "$H2_MEMORY$name"
                }
            }
        }

        then("AC13 거절된 컨텍스트는 이름을 쥐지 않아 첫 번째가 닫히면 새 컨텍스트가 뜬다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                shouldThrowAny { TestApps.bare(urlOf(name)).close() }
            }

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }
    }

    given("AC13 DB 이름 비교") {
        then("AC13 세미콜론 뒤 옵션이 달라도 이름이 같으면 실패한다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                val failure = shouldThrowAny { TestApps.bare("$H2_MEMORY$name").close() }

                conflictMessage(failure) shouldContain "$H2_MEMORY$name"
            }
        }

        listOf(
            "대소문자만 다른 이름" to { newName().let { urlOf(it.lowercase()) to urlOf(it.uppercase()) } },
            "이름 없는 H2 주소" to { H2_MEMORY to H2_MEMORY },
            "H2 메모리 DB가 아닌 같은 주소" to { MYSQL_URL to MYSQL_URL },
        ).forEach { (label, urls) ->
            then("AC13 $label 는 함께 떠도 된다") {
                val (firstUrl, secondUrl) = urls()
                TestApps.bare(firstUrl).use { first ->
                    TestApps.bare(secondUrl).use { second ->
                        first.isActive shouldBe true
                        second.isActive shouldBe true
                    }
                }
            }
        }
    }

    given("AC13 이름을 정한 컨텍스트가 다른 이유로 기동에 실패함") {
        then("AC13 빈을 만들다 기동에 실패한 컨텍스트는 이름을 놓는다") {
            val name = newName()
            val failure = shouldThrowAny { TestApps.bare(urlOf(name), BrokenApp::class.java).close() }
            messagesOf(failure) shouldContain BrokenApp.REASON

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }

        then("AC13 초기화 단계에서 기동에 실패한 컨텍스트는 이름을 놓는다") {
            val name = newName()
            val failure = shouldThrowAny {
                TestApps.bare(urlOf(name), BareApp::class.java, listOf(BrokenInitializer)).close()
            }
            messagesOf(failure) shouldContain BrokenInitializer.REASON

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }
    }
})

/** A name no other test uses. The letters matter: a name of digits alone has no upper case. */
private fun newName(): String = "acceptance_${UUID.randomUUID().toString().replace("-", "")}"

private fun urlOf(name: String): String = "$H2_MEMORY$name$H2_OPTIONS"

private fun conflictMessage(failure: Throwable): String =
    failure.causes().filterIsInstance<IllegalStateException>().joinToString("\n") { it.message.orEmpty() }

private fun messagesOf(failure: Throwable): String =
    failure.causes().joinToString("\n") { it.message.orEmpty() }
```

## Questions

None.