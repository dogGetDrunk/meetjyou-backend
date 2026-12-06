package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.auth.jwt.GeneratedRefreshToken
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshToken
import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshTokenRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.user.dto.DevRegisterRequest
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import java.time.LocalDateTime
import java.util.UUID

class DevUserAuthServiceTest : BehaviorSpec() {
    // given/when 블록 본문은 spec 초기화 시점에 실행되므로,
    // mock은 class-level val로 선언하고 beforeEach로 상태만 초기화한다.
    private val userRepository: UserRepository = mockk(relaxed = true)
    private val jwtProvider: JwtProvider = mockk(relaxed = true)
    private val refreshTokenRepository: RefreshTokenRepository = mockk(relaxed = true)
    private val sut = DevUserAuthService(userRepository, TokenPairIssuer(jwtProvider, refreshTokenRepository))

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach {
            clearAllMocks()
            every { refreshTokenRepository.save(any()) } answers { firstArg() }
        }
        afterSpec { unmockkAll() }

        // ── registerOrLogin ──────────────────────────────────────────────────

        given("registerOrLogin 호출 시") {
            `when`("해당 이메일의 유저가 DB에 없으면") {
                then("신규 유저를 생성하고 TokenResponse를 반환한다") {
                    val email = "new@local.dev"
                    val request = DevRegisterRequest(email = email, nickname = "신규유저")
                    val newUser = UserFixtures.user(email = email, nickname = "신규유저")
                    val capturedUser = slot<User>()

                    every { userRepository.findByEmail(email) } returns null
                    every { userRepository.save(capture(capturedUser)) } returns newUser
                    every { jwtProvider.generateAccessToken(any(), any()) } returns "access-token"
                    every { jwtProvider.generateRefreshToken(any()) } returns GeneratedRefreshToken(
                        token = "refresh-token",
                        jti = UUID.randomUUID(),
                        expiresAt = LocalDateTime.now().plusDays(30),
                    )

                    val result = sut.registerOrLogin(request)

                    verify(exactly = 1) { userRepository.save(any()) }
                    capturedUser.captured.email shouldBe email
                    capturedUser.captured.authProvider shouldBe AuthProvider.KAKAO
                    capturedUser.captured.externalId shouldBe "dev-$email"
                    result.uuid shouldBe newUser.uuid
                    result.accessToken shouldBe "access-token"
                    result.refreshToken shouldBe "refresh-token"
                }
            }

            `when`("해당 이메일의 유저가 이미 DB에 있으면") {
                then("기존 유저로 TokenResponse를 반환하고 save를 호출하지 않는다") {
                    val email = "existing@local.dev"
                    val request = DevRegisterRequest(email = email, nickname = "기존유저")
                    val existingUser = UserFixtures.user(email = email, nickname = "기존유저")

                    every { userRepository.findByEmail(email) } returns existingUser
                    every { jwtProvider.generateAccessToken(existingUser.uuid, any()) } returns "access-token"
                    every { jwtProvider.generateRefreshToken(existingUser.uuid) } returns GeneratedRefreshToken(
                        token = "refresh-token",
                        jti = UUID.randomUUID(),
                        expiresAt = LocalDateTime.now().plusDays(30),
                    )

                    val result = sut.registerOrLogin(request)

                    verify(exactly = 0) { userRepository.save(any()) }
                    result.uuid shouldBe existingUser.uuid
                    result.accessToken shouldBe "access-token"
                    result.refreshToken shouldBe "refresh-token"
                }
            }
        }

        // ── getTokenForUser ──────────────────────────────────────────────────

        given("getTokenForUser 호출 시") {
            `when`("해당 UUID의 유저가 DB에 있으면") {
                then("세션 번호가 있는 refresh token을 저장하고 해당 유저의 TokenResponse를 반환한다") {
                    val user = UserFixtures.user()
                    val saved = slot<RefreshToken>()
                    every { refreshTokenRepository.save(capture(saved)) } answers { firstArg() }

                    every { userRepository.findByUuid(user.uuid) } returns user
                    every { jwtProvider.generateAccessToken(user.uuid, any()) } returns "access-token"
                    every { jwtProvider.generateRefreshToken(user.uuid) } returns GeneratedRefreshToken(
                        token = "refresh-token",
                        jti = UUID.randomUUID(),
                        expiresAt = LocalDateTime.now().plusDays(30),
                    )

                    val result = sut.getTokenForUser(user.uuid)

                    saved.captured.sessionId.shouldNotBeNull()
                    result.uuid shouldBe user.uuid
                    result.accessToken shouldBe "access-token"
                    result.refreshToken shouldBe "refresh-token"
                }
            }

            `when`("해당 UUID의 유저가 DB에 없으면") {
                then("UserNotFoundException을 던진다") {
                    val unknownUuid = UUID.randomUUID()
                    every { userRepository.findByUuid(unknownUuid) } returns null

                    shouldThrow<UserNotFoundException> {
                        sut.getTokenForUser(unknownUuid)
                    }
                }
            }
        }
    }
}
