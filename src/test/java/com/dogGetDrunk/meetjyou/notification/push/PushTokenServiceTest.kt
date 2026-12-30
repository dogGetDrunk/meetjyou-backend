package com.dogGetDrunk.meetjyou.notification.push

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.push.dto.RegisterPushTokenRequest
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.Instant

class PushTokenServiceTest : BehaviorSpec() {

    private val pushTokenRepository = mockk<PushTokenRepository>(relaxed = true)
    private val appVersionRepository = mockk<AppVersionRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val sut = PushTokenService(
        pushTokenRepository, appVersionRepository, currentUserProvider, userRepository, PushDeliveryProperties(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        given("register 호출 시") {
            val appVersion = AppVersion(platform = Platform.ANDROID, version = "1.0.0", forceUpdate = false)
            val request = RegisterPushTokenRequest(
                token = "fcm-token",
                platform = "ANDROID",
                appVersion = "1.0.0",
                deviceModel = "Pixel 9",
            )

            `when`("다른 계정이 등록했던 토큰을 새 계정이 다시 등록하면") {
                then("토큰 소유자가 현재 유저로 재할당된다") {
                    val previousOwner = UserFixtures.user()
                    val newOwner = UserFixtures.user(email = "new@test.com", nickname = "newbie", externalId = "ext-new")
                    val existing = PushToken(
                        token = "fcm-token",
                        platform = PushToken.PushPlatform.ANDROID,
                        deviceModel = "Pixel 8",
                        active = false,
                        user = previousOwner,
                        appVersion = appVersion,
                    )

                    every { currentUserProvider.uuid } returns newOwner.uuid
                    every { userRepository.findByUuidForUpdate(newOwner.uuid) } returns newOwner
                    every { appVersionRepository.findByVersionAndPlatform("1.0.0", Platform.ANDROID) } returns appVersion
                    every { pushTokenRepository.findByToken("fcm-token") } returns existing
                    every { pushTokenRepository.save(any()) } returnsArgument 0

                    sut.register(request)

                    existing.user shouldBe newOwner
                    existing.active shouldBe true
                    existing.deviceModel shouldBe "Pixel 9"
                }
            }
        }

        given("활성 토큰이 상한만큼 있는 사용자가 새 토큰을 등록할 때") {
            val user = UserFixtures.user()
            val appVersion = AppVersion(platform = Platform.ANDROID, version = "1.0.0", forceUpdate = false)
            val registeredAt = Instant.parse("2026-12-01T00:00:00Z")
            val existing = (1..MAX_ACTIVE).map { index ->
                PushToken(
                    token = "old-$index",
                    platform = PushToken.PushPlatform.ANDROID,
                    user = user,
                    appVersion = appVersion,
                ).also { it.lastRegisteredAt = registeredAt.plusSeconds(index.toLong()) }
            }

            `when`("등록하면") {
                then("가장 오래전에 등록한 하나가 꺼지고 이모지는 잘리지 않는다") {
                    every { currentUserProvider.uuid } returns user.uuid
                    every { userRepository.findByUuidForUpdate(user.uuid) } returns user
                    every {
                        appVersionRepository.findByVersionAndPlatform("1.0.0", Platform.ANDROID)
                    } returns appVersion
                    every { pushTokenRepository.findByToken("new") } returns null
                    every { pushTokenRepository.save(any()) } returnsArgument 0
                    every { pushTokenRepository.findAllByUserIdInAndActiveTrue(any()) } returns existing
                    val saved = slot<PushToken>()

                    sut.register(RegisterPushTokenRequest("new", "ANDROID", "1.0.0", "${"a".repeat(63)}$EMOJI"))

                    verify { pushTokenRepository.save(capture(saved)) }
                    saved.captured.deviceModel shouldBe "a".repeat(63)
                    existing.filterNot { it.active }.map { it.token } shouldBe listOf("old-1")
                }
            }
        }

        given("register 요청의 platform 값이") {
            fun requestWith(platform: String) = RegisterPushTokenRequest(
                token = "fcm-token",
                platform = platform,
                appVersion = "1.0.0",
                deviceModel = "Pixel 9",
            )

            `when`("허용 목록(android, ios, web) 밖이면") {
                then("500이 아니라 INVALID_INPUT_VALUE(400)의 InvalidInputException을 던진다") {
                    val user = UserFixtures.user()
                    every { currentUserProvider.uuid } returns user.uuid
                    every { userRepository.findByUuidForUpdate(user.uuid) } returns user

                    val e = shouldThrow<InvalidInputException> { sut.register(requestWith("linux")) }
                    e.errorCode shouldBe ErrorCode.INVALID_INPUT_VALUE
                }
            }
            `when`("대소문자가 섞여 있으면") {
                then("대소문자를 무시하고 해당 플랫폼으로 해석한다") {
                    requestWith("android").platformEnum shouldBe PushToken.PushPlatform.ANDROID
                    requestWith("IOS").platformEnum shouldBe PushToken.PushPlatform.IOS
                    requestWith("Web").platformEnum shouldBe PushToken.PushPlatform.WEB
                }
            }
        }
    }

    private companion object {
        const val MAX_ACTIVE = 10
        const val EMOJI = "\uD83D\uDE00"
    }
}
