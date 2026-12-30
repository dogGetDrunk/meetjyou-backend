package com.dogGetDrunk.meetjyou.user

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshTokenRepository
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifierRegistry
import com.dogGetDrunk.meetjyou.user.dto.DevRegisterRequest
import com.dogGetDrunk.meetjyou.user.dto.LoginRequest
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import org.slf4j.LoggerFactory
import org.springframework.transaction.support.TransactionTemplate

private const val EMAIL = "private-person@example.com"
private const val TOKEN = "zq9x7-social-token"
private const val TOKEN_START_LENGTH = 5

class LoginLogPrivacyTest : BehaviorSpec({

    val userRepository = mockk<UserRepository>(relaxed = true)
    val jwtProvider = mockk<JwtProvider>(relaxed = true)
    val refreshTokenRepository = mockk<RefreshTokenRepository>(relaxed = true)
    val issuer = TokenPairIssuer(jwtProvider, refreshTokenRepository)
    val user = UserFixtures.user(email = EMAIL)

    given("개발용 로그인") {
        val sut = DevUserAuthService(userRepository, issuer)
        every { userRepository.findByEmail(EMAIL) } returns user
        every { userRepository.findByUuid(user.uuid) } returns user

        then("로그에 이메일 없이 uuid만 남긴다") {
            val lines = logsOf(DevUserAuthService::class.java) {
                runCatching { sut.registerOrLogin(DevRegisterRequest(email = EMAIL, nickname = "dev")) }
                runCatching { sut.getTokenForUser(user.uuid) }
            }

            lines.shouldNotBeEmpty()
            lines.forEach {
                it shouldNotContain EMAIL
                it shouldContain user.uuid.toString()
            }
        }
    }

    given("소셜 로그인") {
        val sut = UserAuthService(
            mockk<SocialVerifierRegistry>(relaxed = true),
            userRepository,
            jwtProvider,
            refreshTokenRepository,
            issuer,
            mockk<TransactionTemplate>(relaxed = true),
            rotationOverlapSeconds = 30L,
        )

        then("로그에 토큰 앞부분도 남기지 않는다") {
            val lines = logsOf(UserAuthService::class.java) {
                runCatching { sut.loginViaSocial(LoginRequest(AuthProvider.GOOGLE, idToken = TOKEN)) }
            }

            lines.shouldNotBeEmpty()
            lines.forEach { it shouldNotContain TOKEN.take(TOKEN_START_LENGTH) }
        }
    }
})

private fun logsOf(type: Class<*>, block: () -> Unit): List<String> {
    val logger = LoggerFactory.getLogger(type) as Logger
    val appender = ListAppender<ILoggingEvent>().apply { start() }
    logger.addAppender(appender)
    try {
        block()
    } finally {
        logger.detachAppender(appender)
    }
    return appender.list.map { it.formattedMessage }
}
