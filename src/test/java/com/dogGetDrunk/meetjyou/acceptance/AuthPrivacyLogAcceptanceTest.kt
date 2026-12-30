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
