package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.business.auth.LoadTestTokenCountOutOfRangeException
import com.dogGetDrunk.meetjyou.common.exception.business.auth.LoadTestTokenForbiddenException
import com.dogGetDrunk.meetjyou.config.property.LoadTestTokenProperties
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.Instant

class LoadTestTokenServiceTest : BehaviorSpec() {

    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val loadTestAccountRepository = mockk<LoadTestAccountRepository>(relaxed = true)
    private val userPreferenceRepository = mockk<UserPreferenceRepository>(relaxed = true)
    private val preferenceRepository = mockk<PreferenceRepository>(relaxed = true)
    private val jwtProvider = mockk<JwtProvider>(relaxed = true)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun service(props: LoadTestTokenProperties) =
        LoadTestTokenService(
            props,
            LoadTestAccountProvisioner(userRepository, loadTestAccountRepository),
            userPreferenceRepository,
            preferenceRepository,
            jwtProvider,
        )

    private fun verifyNoAccountAccess() {
        verify(exactly = 0) { loadTestAccountRepository.findSocialAccountsWithUser(any(), any()) }
        verify(exactly = 0) { loadTestAccountRepository.findAllByNicknameIn(any()) }
        verify(exactly = 0) { userRepository.saveAll(any<Iterable<User>>()) }
        verify(exactly = 0) { jwtProvider.generateAccessToken(any(), any(), any()) }
    }

    init {
        val secret = "a".repeat(32)
        val syntheticUser = User(
            email = null,
            nickname = "loadtest",
            authProvider = AuthProvider.KAKAO,
            externalId = "loadtest-synthetic",
        )
        val gender = Preference(PreferenceType.GENDER, "O")
        val age = Preference(PreferenceType.AGE, "TWENTY")
        val personality = Preference(PreferenceType.PERSONALITY, "INTROVERTED")
        val existingPersonality = Preference(PreferenceType.PERSONALITY, "BOLD")

        beforeEach { clearAllMocks() }

        given("load-test-token 기능이 꺼져있으면") {
            `when`("올바른 secret으로 요청해도") {
                then("거부된다") {
                    val sut = service(LoadTestTokenProperties(enabled = false, secret = secret))

                    shouldThrow<LoadTestTokenForbiddenException> { sut.issueToken(secret) }
                }
            }

            `when`("올바른 secret으로 묶음 발급을 요청해도") {
                then("거부되고 계정을 조회하거나 만들지 않는다") {
                    val sut = service(LoadTestTokenProperties(enabled = false, secret = secret))

                    shouldThrow<LoadTestTokenForbiddenException> { sut.issueBatch(secret, 10) }
                    verifyNoAccountAccess()
                }
            }
        }

        given("load-test-token 기능이 켜져있을 때 묶음 발급은") {
            val props = LoadTestTokenProperties(enabled = true, secret = secret, ttlMillis = 300_000)
            val sut = service(props)

            `when`("secret이 틀리거나 없으면") {
                then("개수 검사 전에 거부되고 계정을 조회하거나 만들지 않는다") {
                    shouldThrow<LoadTestTokenForbiddenException> { sut.issueBatch("wrong-secret", 0) }
                    shouldThrow<LoadTestTokenForbiddenException> { sut.issueBatch(null, 10) }
                    verifyNoAccountAccess()
                }
            }

            `when`("개수가 1 미만이거나 상한(2000)을 넘으면") {
                then("400 예외로 거부되고 계정을 조회하거나 만들지 않는다") {
                    listOf(Int.MIN_VALUE, -1, 0, MAX_BATCH_ACCOUNTS + 1, Int.MAX_VALUE).forEach { count ->
                        shouldThrow<LoadTestTokenCountOutOfRangeException> { sut.issueBatch(secret, count) }
                    }
                    verifyNoAccountAccess()
                }
            }

            `when`("개수가 경계값 1이나 상한 2000이면") {
                then("그 수만큼 계정을 만들고 토큰을 준다") {
                    every { preferenceRepository.findAllByTypeIn(any()) } returns listOf(gender, age, personality)

                    listOf(1, MAX_BATCH_ACCOUNTS).forEach { count ->
                        sut.issueBatch(secret, count).accounts.size shouldBe count
                    }
                }
            }
        }

        given("토큰 수명 설정이 다르면") {
            `when`("묶음 발급하면") {
                then("서명 수명과 만료 시각이 그 설정을 따른다") {
                    every { preferenceRepository.findAllByTypeIn(any()) } returns listOf(gender, age, personality)

                    listOf(60_000L, 3_600_000L).forEach { ttl ->
                        val sut = service(LoadTestTokenProperties(enabled = true, secret = secret, ttlMillis = ttl))
                        val before = Instant.now()

                        val response = sut.issueBatch(secret, 1)

                        verify { jwtProvider.generateAccessToken(any(), any(), ttl) }
                        response.expiresAt shouldBeGreaterThanOrEqualTo before.plusMillis(ttl)
                        response.expiresAt shouldBeLessThanOrEqualTo Instant.now().plusMillis(ttl)
                    }
                }
            }
        }

        given("load-test-token 기능이 켜져있으면") {
            val props = LoadTestTokenProperties(enabled = true, secret = secret, ttlMillis = 300_000)
            val sut = service(props)

            `when`("잘못된 secret으로 요청하면") {
                then("거부된다") {
                    shouldThrow<LoadTestTokenForbiddenException> { sut.issueToken("wrong-secret") }
                }
            }

            `when`("secret이 없으면") {
                then("거부된다") {
                    shouldThrow<LoadTestTokenForbiddenException> { sut.issueToken(null) }
                }
            }

            `when`("올바른 secret으로 요청하면") {
                then("소셜 계정으로 찾아 토큰을 발급하고 최초 1회만 계정을 생성한다") {
                    every {
                        userRepository.findBySocialAccount(AuthProvider.KAKAO, "loadtest-synthetic")
                    } returns null andThen syntheticUser
                    val created = slot<User>()
                    every { userRepository.save(capture(created)) } returns syntheticUser
                    every { preferenceRepository.findAllByTypeIn(any()) } returns listOf(gender, age, personality)
                    every {
                        jwtProvider.generateAccessToken(syntheticUser.uuid, syntheticUser.role, props.ttlMillis)
                    } returns "issued-token"

                    val first = sut.issueToken(secret)
                    first.accessToken shouldBe "issued-token"
                    verify(exactly = 1) { userRepository.save(any()) }
                    created.captured.role shouldBe Role.USER
                    created.captured.socialAccounts.map { it.provider to it.externalId } shouldBe
                        listOf(AuthProvider.KAKAO to "loadtest-synthetic")

                    sut.issueToken(secret)
                    verify(exactly = 1) { userRepository.save(any()) }
                    // Email is contact data only, never an identity lookup (user rules).
                    verify(exactly = 0) { userRepository.findByEmail(any()) }
                }
            }

            `when`("계정에 필수 선호도가 하나도 없으면") {
                then("세 종류를 모두 저장한다") {
                    every { userRepository.findBySocialAccount(any(), any()) } returns syntheticUser
                    every { userPreferenceRepository.findAllByUser_IdIn(any()) } returns emptyList()
                    every { preferenceRepository.findAllByTypeIn(any()) } returns listOf(gender, age, personality)
                    val saved = slot<List<UserPreference>>()
                    every { userPreferenceRepository.saveAll(capture(saved)) } answers { firstArg() }

                    sut.issueToken(secret)

                    saved.captured.map { it.preference } shouldContainExactlyInAnyOrder
                        listOf(gender, age, personality)
                }
            }

            `when`("계정에 성격만 있으면") {
                then("빠진 성별과 나이만 저장하고 기존 성격은 건드리지 않는다") {
                    every { userRepository.findBySocialAccount(any(), any()) } returns syntheticUser
                    every {
                        userPreferenceRepository.findAllByUser_IdIn(any())
                    } returns listOf(UserPreference(syntheticUser, existingPersonality))
                    val types = slot<Collection<PreferenceType>>()
                    every { preferenceRepository.findAllByTypeIn(capture(types)) } returns listOf(gender, age)
                    val saved = slot<List<UserPreference>>()
                    every { userPreferenceRepository.saveAll(capture(saved)) } answers { firstArg() }

                    sut.issueToken(secret)

                    types.captured shouldContainExactlyInAnyOrder listOf(PreferenceType.GENDER, PreferenceType.AGE)
                    saved.captured.map { it.preference } shouldContainExactlyInAnyOrder listOf(gender, age)
                    verify(exactly = 0) { userPreferenceRepository.deleteByUserIdAndTypeIn(any(), any()) }
                }
            }

            `when`("계정이 필수 선호도를 모두 가지고 있으면") {
                then("카탈로그를 읽지도 저장하지도 않는다") {
                    every { userRepository.findBySocialAccount(any(), any()) } returns syntheticUser
                    every { userPreferenceRepository.findAllByUser_IdIn(any()) } returns listOf(
                        UserPreference(syntheticUser, gender),
                        UserPreference(syntheticUser, age),
                        UserPreference(syntheticUser, existingPersonality),
                    )

                    sut.issueToken(secret)

                    verify(exactly = 0) { preferenceRepository.findAllByTypeIn(any()) }
                    verify(exactly = 0) { userPreferenceRepository.saveAll(any<List<UserPreference>>()) }
                }
            }

            `when`("선호도 카탈로그에 시딩 값이 없으면") {
                then("가입 경로와 같이 IllegalStateException으로 실패한다") {
                    every { userRepository.findBySocialAccount(any(), any()) } returns syntheticUser
                    every { userPreferenceRepository.findAllByUser_IdIn(any()) } returns emptyList()
                    every { preferenceRepository.findAllByTypeIn(any()) } returns listOf(gender, age)

                    shouldThrow<IllegalStateException> { sut.issueToken(secret) }
                }
            }
        }
    }
}
