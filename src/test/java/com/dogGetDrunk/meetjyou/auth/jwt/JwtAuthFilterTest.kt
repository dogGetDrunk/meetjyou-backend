package com.dogGetDrunk.meetjyou.auth.jwt

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.jwt.InvalidJwtException
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserStatus
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import jakarta.servlet.FilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder

class JwtAuthFilterTest : BehaviorSpec() {

    private val jwtProvider = mockk<JwtProvider>()
    private val userRepository = mockk<UserRepository>()
    private val objectMapper = ObjectMapper().registerKotlinModule()
    private lateinit var filter: JwtAuthFilter

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach {
            clearAllMocks()
            SecurityContextHolder.clearContext()
            // A fresh cache per test: Kotest may run several leaves on one spec instance.
            filter = JwtAuthFilter(jwtProvider, objectMapper, AuthenticatedUserCache(userRepository), mockk())
        }

        given("유효한 access token으로 요청이 들어올 때") {
            val user = UserFixtures.user()

            `when`("계정 status가 NORMAL이면") {
                then("SecurityContext에 인증 정보를 설정하고 체인을 통과시킨다") {
                    every { jwtProvider.extractToken(any()) } returns "valid.token"
                    every { jwtProvider.validateAccessTokenOrThrow("valid.token") } returns Unit
                    every { jwtProvider.getUserUuid("valid.token") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user

                    var passed = false
                    val chain = FilterChain { _, _ -> passed = true }
                    val request = MockHttpServletRequest("GET", "/api/v1/users/me/profile")
                    val response = MockHttpServletResponse()

                    filter.doFilter(request, response, chain)

                    passed shouldBe true
                    SecurityContextHolder.getContext().authentication.isAuthenticated shouldBe true
                }
            }

            `when`("DB의 role이 ADMIN이면") {
                then("토큰 claim과 무관하게 ADMIN 권한으로 인증한다") {
                    user.role = Role.ADMIN
                    every { jwtProvider.extractToken(any()) } returns "valid.token"
                    every { jwtProvider.validateAccessTokenOrThrow("valid.token") } returns Unit
                    every { jwtProvider.getUserUuid("valid.token") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns user

                    val request = MockHttpServletRequest("GET", "/api/v1/notices")
                    filter.doFilter(request, MockHttpServletResponse()) { _, _ -> }

                    SecurityContextHolder.getContext().authentication.authorities.map { it.authority } shouldBe
                        listOf(Role.ADMIN.name)
                }
            }

            listOf(UserStatus.DELETED, UserStatus.PURGED).forEach { inactive ->
                `when`("계정 status가 ${inactive}이면") {
                    then("401이 아닌 403 USER_WITHDRAWN을 반환하고 체인을 통과시키지 않는다") {
                        user.status = inactive
                        every { jwtProvider.extractToken(any()) } returns "valid.token"
                        every { jwtProvider.validateAccessTokenOrThrow("valid.token") } returns Unit
                        every { jwtProvider.getUserUuid("valid.token") } returns user.uuid
                        every { userRepository.findByUuid(user.uuid) } returns user

                        var passed = false
                        val chain = FilterChain { _, _ -> passed = true }
                        val request = MockHttpServletRequest("GET", "/api/v1/users/me/profile")
                        val response = MockHttpServletResponse()

                        filter.doFilter(request, response, chain)

                        passed shouldBe false
                        response.status shouldBe 403
                        response.contentAsString shouldContain ErrorCode.USER_WITHDRAWN.name
                        SecurityContextHolder.getContext().authentication shouldBe null
                    }
                }
            }

            `when`("토큰의 유저를 찾을 수 없으면") {
                then("탈퇴로 간주해 403을 반환하고 체인을 통과시키지 않는다") {
                    every { jwtProvider.extractToken(any()) } returns "valid.token"
                    every { jwtProvider.validateAccessTokenOrThrow("valid.token") } returns Unit
                    every { jwtProvider.getUserUuid("valid.token") } returns user.uuid
                    every { userRepository.findByUuid(user.uuid) } returns null

                    var passed = false
                    val chain = FilterChain { _, _ -> passed = true }
                    val request = MockHttpServletRequest("GET", "/api/v1/users/me/profile")
                    val response = MockHttpServletResponse()

                    filter.doFilter(request, response, chain)

                    passed shouldBe false
                    response.status shouldBe 403
                }
            }
        }

        given("유효하지 않은 access token으로 요청이 들어올 때") {
            `when`("토큰 검증에 실패하면") {
                then("401을 반환하고 체인을 통과시키지 않는다") {
                    every { jwtProvider.extractToken(any()) } returns "invalid.token"
                    every { jwtProvider.validateAccessTokenOrThrow("invalid.token") } throws InvalidJwtException()

                    var passed = false
                    val chain = FilterChain { _, _ -> passed = true }
                    val request = MockHttpServletRequest("GET", "/api/v1/users/me/profile")
                    val response = MockHttpServletResponse()

                    filter.doFilter(request, response, chain)

                    passed shouldBe false
                    response.status shouldBe 401
                }
            }
        }
    }
}
