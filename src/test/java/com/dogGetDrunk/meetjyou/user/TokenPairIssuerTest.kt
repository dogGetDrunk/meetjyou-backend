package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.auth.jwt.GeneratedRefreshToken
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshToken
import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshTokenRepository
import com.dogGetDrunk.meetjyou.auth.support.RefreshTokenFixtures
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDateTime
import java.util.UUID

class TokenPairIssuerTest : BehaviorSpec() {
    private val jwtProvider = mockk<JwtProvider>(relaxed = true)
    private val refreshTokenRepository = mockk<RefreshTokenRepository>()
    private val saved = mutableListOf<RefreshToken>()
    private val sut = TokenPairIssuer(jwtProvider, refreshTokenRepository)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach {
            // InstancePerLeaf may still reuse this instance for the first leaf, so start empty.
            saved.clear()
            every { refreshTokenRepository.save(any()) } answers { firstArg<RefreshToken>().also { saved.add(it) } }
            every { jwtProvider.generateRefreshToken(any()) } answers {
                GeneratedRefreshToken(
                    token = "refresh.token",
                    jti = UUID.randomUUID(),
                    expiresAt = LocalDateTime.now().plusDays(REFRESH_TTL_DAYS),
                )
            }
        }

        val user = UserFixtures.user()

        given("회전 원본 없이 발급하면(로그인, 가입)") {
            `when`("두 번 발급하면") {
                then("매번 새 세션 번호를 가진 행을 저장한다") {
                    sut.issue(user)
                    sut.issue(user)

                    val first = saved[0].sessionId.shouldNotBeNull()
                    val second = saved[1].sessionId.shouldNotBeNull()
                    first shouldNotBe second
                }
            }
        }

        given("세션 번호가 있는 토큰에서 회전하면") {
            `when`("발급하면") {
                then("같은 세션 번호를 물려받은 행을 저장하고 원본을 새 토큰으로 이어 폐기한다") {
                    val rotatedFrom = RefreshTokenFixtures.refreshToken(user = user)

                    sut.issue(user, rotatedFrom = rotatedFrom)

                    saved.single().sessionId shouldBe rotatedFrom.sessionId
                    rotatedFrom.revoked shouldBe true
                    rotatedFrom.replacedByJti shouldBe saved.single().jti
                }
            }
        }

        given("세션 번호 없는 옛 토큰에서 회전하면") {
            `when`("발급하면") {
                then("새 세션 번호를 가진 행을 저장한다") {
                    val legacy = RefreshTokenFixtures.refreshToken(user = user, sessionId = null)

                    sut.issue(user, rotatedFrom = legacy)

                    saved.single().sessionId.shouldNotBeNull()
                }
            }
        }
    }

    private companion object {
        const val REFRESH_TTL_DAYS = 30L
    }
}
