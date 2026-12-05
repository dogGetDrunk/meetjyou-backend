package com.dogGetDrunk.meetjyou.auth

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshTokenRepository
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.support.GoogleIdTokenStubs
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserStatus
import com.dogGetDrunk.meetjyou.user.WithdrawnUserPurgeScheduler
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.user.dto.NonceResponse
import com.dogGetDrunk.meetjyou.user.dto.TokenResponse
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.security.oauth2.jwt.JwtValidationException
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Drives the social sign-up/login flow and token usage through real HTTP requests against the
 * full filter chain. Only provider signature checks are mocked (Google verifier, Kakao decoder);
 * nonce issuance, session handling, registration and JWT authentication run as in production.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class AuthSecurityReproIntegrationTest : BehaviorSpec() {

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userPreferenceRepository: UserPreferenceRepository

    @Autowired
    private lateinit var preferenceRepository: PreferenceRepository

    @Autowired
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @Autowired
    private lateinit var withdrawnUserPurgeScheduler: WithdrawnUserPurgeScheduler

    @Value("\${local.server.port}")
    private var port: Int = 0

    @MockBean
    private lateinit var googleIdTokenVerifier: GoogleIdTokenVerifier

    @MockBean(name = "kakaoJwtDecoder")
    private lateinit var kakaoJwtDecoder: JwtDecoder

    // Auth endpoints are rate-limited per client IP; a distinct forwarded IP per test keeps the
    // tests from sharing buckets (requests arrive from 127.0.0.1, a trusted proxy for RemoteIpValve).
    private var clientIp = ""

    // GoogleVerifier parses the token before the (mocked) verifier sees it, so Google requests carry
    // the JWT-shaped token minted by the last Google stub; other providers' decoders accept any string.
    private var googleIdToken = STUB_ID_TOKEN

    private fun idTokenFor(provider: AuthProvider) =
        if (provider == AuthProvider.GOOGLE) googleIdToken else STUB_ID_TOKEN
    private var testCounter = 0

    // Not System.nanoTime(): on Apple Silicon it ticks every ~41.7ns, so `% 1000` yields only ~24
    // values and two sign-ups in one test collided on the UNIQUE nickname. "repro" + 5 digits fits 10 chars.
    private val nicknameCounter = AtomicInteger()

    private fun url(path: String) = "http://localhost:$port/api/v1$path"

    private fun post(path: String, entity: HttpEntity<*>): ResponseEntity<String> =
        restTemplate.postForEntity(url(path), entity, String::class.java)

    private fun ResponseEntity<*>.status(): HttpStatus = HttpStatus.valueOf(statusCode.value())

    private fun seedPreferences() {
        preferenceRepository.saveAll(
            listOf(
                Preference(PreferenceType.GENDER, Gender.M.name),
                Preference(PreferenceType.AGE, Age.TWENTY.name),
                Preference(PreferenceType.PERSONALITY, Personality.INTROVERTED.name),
            )
        )
    }

    private fun cleanup() {
        refreshTokenRepository.deleteAll()
        userPreferenceRepository.deleteAll()
        userRepository.deleteAll()
        preferenceRepository.deleteAll()
    }

    /** Issues a nonce and returns it with the session cookie that binds it. */
    private fun issueNonce(): Pair<String, String> {
        val response = restTemplate.postForEntity(
            url("/auth/nonce"), HttpEntity<Void>(jsonHeaders(null)), NonceResponse::class.java,
        )
        val sessionCookie = response.headers[HttpHeaders.SET_COOKIE]
            ?.first { it.startsWith("JSESSIONID") }
            ?.substringBefore(";")
            ?: error("No session cookie issued with nonce")
        val nonce = response.body?.nonce?.toString() ?: error("No nonce in body")
        return nonce to sessionCookie
    }

    /** Makes the Google verifier accept the next Google request's token as carrying the given claims. */
    private fun stubGoogleIdToken(subject: String, email: String, nonce: String, emailVerified: Boolean = true) {
        googleIdToken = GoogleIdTokenStubs.acceptAs(googleIdTokenVerifier, subject, email, nonce, emailVerified)
    }

    private fun stubKakaoIdTokenWithoutEmail(subject: String, nonce: String) {
        val jwt = Jwt.withTokenValue(STUB_ID_TOKEN)
            .header("alg", "RS256")
            .subject(subject)
            .claim("nonce", nonce)
            .build()
        `when`(kakaoJwtDecoder.decode(anyString())).thenReturn(jwt)
    }

    // An account without an email must log in again, refresh and call an authenticated API.
    private fun assertEmaillessAccountWorks(
        tokens: TokenResponse,
        loginWithFreshNonce: (String, String) -> HttpStatus,
    ) {
        val (loginNonce, loginCookie) = issueNonce()
        loginWithFreshNonce(loginNonce, loginCookie) shouldBe HttpStatus.OK
        refreshStatus(tokens.refreshToken) shouldBe HttpStatus.OK
        getMyProfileStatus(tokens.accessToken) shouldBe HttpStatus.OK
    }

    private fun jsonHeaders(sessionCookie: String?, bearer: String? = null) = HttpHeaders().apply {
        contentType = MediaType.APPLICATION_JSON
        set(X_FORWARDED_FOR, clientIp)
        sessionCookie?.let { add(HttpHeaders.COOKIE, it) }
        bearer?.let { setBearerAuth(it) }
    }

    /**
     * Sent as a raw map so the body keeps an "email" field even if the DTO drops it — older app
     * builds still send one and must keep working.
     */
    private fun register(provider: AuthProvider, claimedEmail: String, sessionCookie: String): ResponseEntity<String> {
        val body = mapOf(
            "email" to claimedEmail,
            "nickname" to "repro${nicknameCounter.incrementAndGet()}",
            "bio" to null,
            "gender" to Gender.M.name,
            "age" to Age.TWENTY.name,
            "personalities" to listOf(Personality.INTROVERTED.name),
            "travelStyles" to emptyList<String>(),
            "diet" to emptyList<String>(),
            "etc" to emptyList<String>(),
            "authProvider" to provider.name,
            "idToken" to idTokenFor(provider),
            "agreedTermsUuids" to emptyList<String>(),
        )
        return post("/auth/registration", HttpEntity(body, jsonHeaders(sessionCookie)))
    }

    private fun registerOrFail(provider: AuthProvider, claimedEmail: String, sessionCookie: String): TokenResponse {
        val response = register(provider, claimedEmail, sessionCookie)
        response.statusCode shouldBe HttpStatus.CREATED
        return objectMapper.readValue(response.body, TokenResponse::class.java)
    }

    private fun login(provider: AuthProvider, sessionCookie: String): HttpStatus {
        val body = mapOf("authProvider" to provider.name, "idToken" to idTokenFor(provider))
        return post("/auth/login", HttpEntity(body, jsonHeaders(sessionCookie))).status()
    }

    private fun getMyProfileStatus(bearerToken: String): HttpStatus {
        val entity = HttpEntity<Void>(jsonHeaders(null, bearerToken))
        return restTemplate.exchange(url("/users/me/profile"), HttpMethod.GET, entity, String::class.java).status()
    }

    /** Sends the token in the JSON body; [bearer] optionally adds an Authorization header too. */
    private fun refreshStatus(bodyToken: String, bearer: String? = null): HttpStatus =
        post("/auth/refresh", HttpEntity(mapOf(REFRESH_TOKEN_FIELD to bodyToken), jsonHeaders(null, bearer))).status()

    private fun logoutStatus(bodyToken: String, bearer: String? = null): HttpStatus =
        post("/auth/logout", HttpEntity(mapOf(REFRESH_TOKEN_FIELD to bodyToken), jsonHeaders(null, bearer))).status()

    // Validly signed but already past exp — what an app interceptor attaches when the access
    // token lapsed, which is exactly when it calls /auth/refresh.
    private fun expiredAccessTokenFor(tokens: TokenResponse): String {
        val user = userRepository.findByUuid(tokens.uuid) ?: error("User not saved")
        return jwtProvider.generateAccessToken(user.uuid, user.role, EXPIRED_TTL_MILLIS)
    }

    /** The pre-change contract: refresh token in the Authorization header, no body. */
    private fun headerOnlyStatus(path: String, refreshToken: String): HttpStatus =
        post(path, HttpEntity<Void>(jsonHeaders(null, refreshToken))).status()

    private fun loginWithGoogle(subject: String, email: String): HttpStatus {
        val (nonce, cookie) = issueNonce()
        stubGoogleIdToken(subject = subject, email = email, nonce = nonce)
        return login(AuthProvider.GOOGLE, cookie)
    }

    private fun withdrawStatus(accessToken: String): HttpStatus {
        val entity = HttpEntity<Void>(jsonHeaders(null, accessToken))
        return restTemplate.exchange(url("/users/me"), HttpMethod.DELETE, entity, String::class.java).status()
    }

    private fun adminUserListStatus(accessToken: String): HttpStatus {
        val entity = HttpEntity<Void>(jsonHeaders(null, accessToken))
        return restTemplate.exchange(url("/users"), HttpMethod.GET, entity, String::class.java).status()
    }

    // Moves the withdrawal back past the grace period instead of waiting for it.
    private fun expireWithdrawal(uuid: UUID) {
        val user = userRepository.findByUuid(uuid) ?: error("User not saved")
        user.withdraw(Instant.now().minus(User.WITHDRAWAL_GRACE_PERIOD).minusSeconds(1))
        userRepository.save(user)
    }

    private fun signUpWithGoogle(subject: String, email: String): TokenResponse {
        val (nonce, cookie) = issueNonce()
        stubGoogleIdToken(subject = subject, email = email, nonce = nonce)
        return registerOrFail(AuthProvider.GOOGLE, email, cookie)
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            testCounter++
            clientIp = "10.0.0.$testCounter"
            seedPreferences()
        }
        afterEach { cleanup() }

        given("H1: 가입으로 발급받은 refresh token을") {
            `when`("access token 자리(Authorization 헤더)에 넣어 일반 API를 호출하면") {
                then("401로 거부되어야 한다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-h1", email = "h1@gmail.com")

                    getMyProfileStatus(tokens.accessToken) shouldBe HttpStatus.OK
                    getMyProfileStatus(tokens.refreshToken) shouldBe HttpStatus.UNAUTHORIZED
                }
            }
        }

        given("access token을") {
            `when`("refresh 엔드포인트에 넣으면") {
                then("401로 거부되고, 정상 refresh token은 회전된다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-r1a", email = "r1a@gmail.com")

                    refreshStatus(tokens.accessToken) shouldBe HttpStatus.UNAUTHORIZED
                    refreshStatus(tokens.refreshToken) shouldBe HttpStatus.OK
                }
            }
        }

        // JwtAuthFilter never authenticates under /auth/, so any non-public /auth path — the removed
        // promote-admin, or a future authenticated endpoint placed there — fails closed with 401.
        given("관리자 승격 엔드포인트가 제거된 뒤") {
            `when`("로그인한 유저가 유효한 access token과 passphrase로 승격을 요청하면") {
                then("/auth 아래 비공개 경로는 fail-closed로 401을 받고 role은 USER로 남는다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-admin", email = "admin-try@gmail.com")
                    val body = mapOf("passphrase" to "dev-admin-passphrase")
                    val request = HttpEntity(body, jsonHeaders(null, tokens.accessToken))

                    post("/auth/promote-admin", request).status() shouldBe HttpStatus.UNAUTHORIZED
                    userRepository.findByUuid(tokens.uuid)?.role shouldBe Role.USER
                }
            }
        }

        given("refresh token을 예전처럼 Authorization 헤더에만 넣으면") {
            `when`("refresh·logout을 호출할 때") {
                then("body가 없어 400을 받는다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-legacy", email = "legacy@gmail.com")

                    headerOnlyStatus("/auth/refresh", tokens.refreshToken) shouldBe HttpStatus.BAD_REQUEST
                    headerOnlyStatus("/auth/logout", tokens.refreshToken) shouldBe HttpStatus.BAD_REQUEST
                }
            }
        }

        given("앱 인터셉터가 만료되거나 잘못된 access token을 헤더에 붙인 채") {
            `when`("body의 refresh token으로 refresh·logout을 호출하면") {
                then("헤더는 무시되고 정상 처리된다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-stale", email = "stale@gmail.com")

                    val expiredAccess = expiredAccessTokenFor(tokens)

                    getMyProfileStatus(expiredAccess) shouldBe HttpStatus.UNAUTHORIZED
                    refreshStatus(tokens.refreshToken, bearer = expiredAccess) shouldBe HttpStatus.OK
                    val second = signUpWithGoogle(subject = "google-sub-stale2", email = "stale2@gmail.com")
                    val secondExpiredAccess = expiredAccessTokenFor(second)
                    logoutStatus(second.refreshToken, bearer = secondExpiredAccess) shouldBe HttpStatus.NO_CONTENT
                }
            }
        }

        given("refresh token으로") {
            `when`("로그아웃하면") {
                then("204를 받고, 그 refresh token은 더 이상 회전되지 않는다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-logout", email = "logout@gmail.com")

                    logoutStatus(tokens.refreshToken) shouldBe HttpStatus.NO_CONTENT
                    refreshStatus(tokens.refreshToken) shouldBe HttpStatus.UNAUTHORIZED
                }
            }
        }

        given("소셜 가입이 처리되면") {
            `when`("그 provider·subject로 유저를 찾으면") {
                then("가입한 유저가 소셜 계정 테이블을 통해 조회된다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-linked", email = "linked@gmail.com")

                    val found = userRepository.findBySocialAccount(AuthProvider.GOOGLE, "google-sub-linked")

                    found?.uuid shouldBe tokens.uuid
                    userRepository.findBySocialAccount(AuthProvider.KAKAO, "google-sub-linked") shouldBe null
                }
            }
        }

        given("user 행에만 provider·external_id가 있고 소셜 계정 행은 없는 유저가") {
            `when`("그 소셜 계정으로 로그인하면") {
                then("식별은 소셜 계정 테이블로만 하므로 404를 받는다") {
                    userRepository.save(
                        UserFixtures.user(
                            email = "orphan@gmail.com",
                            nickname = "orphan",
                            authProvider = AuthProvider.GOOGLE,
                            externalId = "google-sub-orphan",
                        )
                    )
                    val (nonce, cookie) = issueNonce()
                    stubGoogleIdToken(subject = "google-sub-orphan", email = "orphan@gmail.com", nonce = nonce)

                    login(AuthProvider.GOOGLE, cookie) shouldBe HttpStatus.NOT_FOUND
                }
            }
        }

        given("탈퇴 시각 없이 status만 DELETED로 바꾼 유저를") {
            `when`("저장하면") {
                then("엔티티의 @Check가 H2 스키마에도 들어가 있어 거부된다") {
                    val broken = UserFixtures.user(email = "broken@gmail.com", nickname = "broken").apply {
                        status = UserStatus.DELETED
                    }

                    shouldThrow<DataIntegrityViolationException> { userRepository.save(broken) }
                }
            }
        }

        given("탈퇴한 유저가 유예기간 안에") {
            `when`("같은 소셜 계정으로 다시 로그인하면") {
                then("계정이 NORMAL로 복구되고 토큰을 받는다") {
                    val tokens = signUpWithGoogle(subject = SUB_RESTORE, email = "restore@gmail.com")
                    withdrawStatus(tokens.accessToken) shouldBe HttpStatus.OK

                    loginWithGoogle(SUB_RESTORE, "restore@gmail.com") shouldBe HttpStatus.OK

                    val restored = userRepository.findByUuid(tokens.uuid) ?: error("User not saved")
                    restored.status shouldBe UserStatus.NORMAL
                    restored.withdrawnAt shouldBe null
                }
            }
        }

        // JwtAuthFilter caches active users (AuthenticatedUserCache). The request right before each
        // change loads the entry, so a missed eviction shows up as the old state for up to the TTL.
        given("인증 유저 캐시가 채워진 상태에서") {
            `when`("탈퇴하면") {
                then("같은 access token의 다음 요청이 바로 403(탈퇴)을 받는다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-cache-withdraw", email = "cache-w@gmail.com")
                    getMyProfileStatus(tokens.accessToken) shouldBe HttpStatus.OK

                    withdrawStatus(tokens.accessToken) shouldBe HttpStatus.OK

                    getMyProfileStatus(tokens.accessToken) shouldBe HttpStatus.FORBIDDEN
                }
            }
            `when`("엔티티로 role을 ADMIN으로 바꾸면") {
                then("다음 요청부터 바로 관리자 API를 쓸 수 있다") {
                    val tokens = signUpWithGoogle(subject = "google-sub-cache-role", email = "cache-r@gmail.com")
                    adminUserListStatus(tokens.accessToken) shouldBe HttpStatus.FORBIDDEN

                    val user = userRepository.findByUuid(tokens.uuid) ?: error("User not saved")
                    user.role = Role.ADMIN
                    userRepository.save(user)

                    adminUserListStatus(tokens.accessToken) shouldBe HttpStatus.OK
                }
            }
        }

        given("탈퇴 후 유예기간(30일)이 지난 유저는") {
            `when`("purge 전에는 로그인이 막히고, purge가 돈 뒤에는") {
                then("같은 소셜 계정으로 새로 가입할 수 있고 옛 계정은 익명화된 채 남는다") {
                    val old = signUpWithGoogle(subject = SUB_PURGE, email = "purge@gmail.com")
                    withdrawStatus(old.accessToken) shouldBe HttpStatus.OK
                    expireWithdrawal(old.uuid)

                    loginWithGoogle(SUB_PURGE, "purge@gmail.com") shouldBe HttpStatus.FORBIDDEN

                    withdrawnUserPurgeScheduler.purgeExpiredWithdrawals()

                    loginWithGoogle(SUB_PURGE, "purge@gmail.com") shouldBe HttpStatus.NOT_FOUND
                    val renewed = signUpWithGoogle(subject = SUB_PURGE, email = "purge@gmail.com")
                    renewed.uuid shouldNotBe old.uuid
                    userRepository.findBySocialAccount(AuthProvider.GOOGLE, SUB_PURGE)?.uuid shouldBe renewed.uuid
                    val purged = userRepository.findByUuid(old.uuid) ?: error("Purged row must stay for FKs")
                    purged.status shouldBe UserStatus.PURGED
                    purged.email shouldBe null
                }
            }
        }

        given("H2: 소셜 id_token이 검증한 이메일과 다른 이메일을 요청 body에 넣어 가입하면") {
            `when`("가입이 처리된 뒤 저장된 이메일을 보면") {
                then("body 값이 아니라 검증된 id_token의 이메일이어야 한다") {
                    val (nonce, cookie) = issueNonce()
                    stubGoogleIdToken(subject = "google-sub-attacker", email = "attacker@gmail.com", nonce = nonce)
                    val tokens = registerOrFail(AuthProvider.GOOGLE, "victim@example.com", cookie)

                    val saved = userRepository.findByUuid(tokens.uuid) ?: error("User not saved")
                    saved.email shouldBe "attacker@gmail.com"
                }
            }
        }

        given("Google id_token의 email_verified가 false이면") {
            `when`("가입 후 로그인·토큰 갱신을 하면") {
                then("미검증 email은 저장하지 않고 모든 단계가 성공한다") {
                    val subject = "google-sub-unverified"
                    val (nonce, cookie) = issueNonce()
                    stubGoogleIdToken(subject, "unverified@gmail.com", nonce, emailVerified = false)

                    val tokens = registerOrFail(AuthProvider.GOOGLE, "unverified@gmail.com", cookie)

                    userRepository.findByUuid(tokens.uuid)?.email shouldBe null
                    assertEmaillessAccountWorks(tokens) { loginNonce, loginCookie ->
                        stubGoogleIdToken(subject, "unverified@gmail.com", loginNonce, emailVerified = false)
                        login(AuthProvider.GOOGLE, loginCookie)
                    }
                }
            }
        }

        given("Kakao id_token에 email이 없으면(이메일 제공 미동의)") {
            `when`("가입 후 로그인·토큰 갱신을 하면") {
                then("email 없이 모든 단계가 성공한다") {
                    val subject = "kakao-sub-no-email"
                    val (nonce, cookie) = issueNonce()
                    stubKakaoIdTokenWithoutEmail(subject, nonce)

                    val tokens = registerOrFail(AuthProvider.KAKAO, "ignored@example.com", cookie)

                    userRepository.findByUuid(tokens.uuid)?.email shouldBe null
                    assertEmaillessAccountWorks(tokens) { loginNonce, loginCookie ->
                        stubKakaoIdTokenWithoutEmail(subject, loginNonce)
                        login(AuthProvider.KAKAO, loginCookie)
                    }
                }
            }
        }

        given("미가입 유저가 nonce를 받아 로그인을 시도하고") {
            `when`("404를 받은 뒤 같은 세션·같은 id_token으로 가입하면") {
                then("가입이 성공한다") {
                    val (nonce, cookie) = issueNonce()
                    stubGoogleIdToken(subject = "google-sub-r3", email = "r3@gmail.com", nonce = nonce)

                    login(AuthProvider.GOOGLE, cookie) shouldBe HttpStatus.NOT_FOUND
                    register(AuthProvider.GOOGLE, "r3@gmail.com", cookie).status() shouldBe HttpStatus.CREATED
                }
            }
        }

        given("가입된 유저가 nonce를 받아 로그인에 성공한 뒤") {
            `when`("같은 세션·같은 id_token으로 다시 로그인하면") {
                then("nonce가 소비되어 401을 받는다") {
                    signUpWithGoogle(subject = "google-sub-replay", email = "replay@gmail.com")
                    val (nonce, cookie) = issueNonce()
                    stubGoogleIdToken(subject = "google-sub-replay", email = "replay@gmail.com", nonce = nonce)

                    login(AuthProvider.GOOGLE, cookie) shouldBe HttpStatus.OK
                    login(AuthProvider.GOOGLE, cookie) shouldBe HttpStatus.UNAUTHORIZED
                }
            }
        }

        given("nonce를 받아 가입에 성공한 뒤") {
            `when`("같은 세션·같은 id_token으로 로그인하면") {
                then("가입 때 nonce가 소비되어 401을 받는다") {
                    val (nonce, cookie) = issueNonce()
                    stubGoogleIdToken(subject = "google-sub-reg-replay", email = "reg-replay@gmail.com", nonce = nonce)

                    register(AuthProvider.GOOGLE, "reg-replay@gmail.com", cookie).status() shouldBe HttpStatus.CREATED
                    login(AuthProvider.GOOGLE, cookie) shouldBe HttpStatus.UNAUTHORIZED
                }
            }
        }

        given("Kakao JWK set을 가져오지 못하는 provider 장애 상황에서") {
            `when`("가입을 요청하면") {
                then("토큰 오류(401)로 위장되지 않고 공급자 장애(503)로 응답한다") {
                    val (_, cookie) = issueNonce()
                    val outage = JwtException("Couldn't retrieve remote JWK set")
                    `when`(kakaoJwtDecoder.decode(anyString())).thenThrow(outage)

                    val response = register(AuthProvider.KAKAO, "kakao@example.com", cookie)

                    response.status() shouldBe HttpStatus.SERVICE_UNAVAILABLE
                }
            }
        }

        given("만료된 Kakao id_token으로") {
            `when`("가입을 요청하면") {
                then("500이 아니라 401을 받는다") {
                    val (_, cookie) = issueNonce()
                    val expired = JwtValidationException(
                        "An error occurred while attempting to decode the Jwt: Jwt expired",
                        listOf(OAuth2Error("invalid_token", "Jwt expired", null)),
                    )
                    `when`(kakaoJwtDecoder.decode(anyString())).thenThrow(expired)

                    register(AuthProvider.KAKAO, "kakao@example.com", cookie).status() shouldBe HttpStatus.UNAUTHORIZED
                }
            }
        }
    }

    private companion object {
        const val STUB_ID_TOKEN = "stubbed-id-token"
        const val X_FORWARDED_FOR = "X-Forwarded-For"
        const val REFRESH_TOKEN_FIELD = "refreshToken"
        const val EXPIRED_TTL_MILLIS = -60_000L
        const val SUB_RESTORE = "google-sub-restore"
        const val SUB_PURGE = "google-sub-purge"
    }
}
