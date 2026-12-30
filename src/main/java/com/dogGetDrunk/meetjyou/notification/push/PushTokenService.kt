package com.dogGetDrunk.meetjyou.notification.push

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.auth.UnauthenticatedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PushTokenNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.VersionNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.push.dto.PushTokenResponse
import com.dogGetDrunk.meetjyou.notification.push.dto.RegisterPushTokenRequest
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
class PushTokenService(
    private val pushTokenRepository: PushTokenRepository,
    private val appVersionRepository: AppVersionRepository,
    private val currentUserProvider: CurrentUserProvider,
    private val userRepository: UserRepository,
    private val properties: PushDeliveryProperties,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val log = LoggerFactory.getLogger(PushTokenService::class.java)

    @Transactional
    fun register(request: RegisterPushTokenRequest): PushTokenResponse {
        val userUuid = currentUserProvider.uuid
        // The user row lock is the first read on purpose: under REPEATABLE READ a read before it would
        // hide the tokens that a concurrent registration of this user commits while we wait.
        val user = userRepository.findByUuidForUpdate(userUuid) ?: throw UserNotFoundException(userUuid)

        val appVersionPlatform = request.platformEnum.toAppVersionPlatform()
        val appVersion = appVersionRepository.findByVersionAndPlatform(request.appVersion, appVersionPlatform)
            ?: throw VersionNotFoundException(request.appVersion)

        val saved = pushTokenRepository.save(buildToken(request, user, appVersion))
        deactivateBeyondCap(saved)
        log.info("Registered push token: userUuid=$userUuid, platform=${saved.platform}, tokenUuid=${saved.uuid}")
        return PushTokenResponse.of(saved)
    }

    private fun buildToken(request: RegisterPushTokenRequest, user: User, appVersion: AppVersion): PushToken {
        val deviceModel = truncateDeviceModel(request.deviceModel)
        val existing = pushTokenRepository.findByToken(request.token)
        val entity = if (existing != null) {
            // The same device token can be re-registered by a different account after a
            // re-login; keeping the old owner would deliver that account's pushes here.
            existing.user = user
            existing.appVersion = appVersion
            existing.deviceModel = deviceModel
            existing.active = true
            existing
        } else {
            PushToken(
                token = request.token,
                platform = request.platformEnum,
                deviceModel = deviceModel,
                active = true,
                user = user,
                appVersion = appVersion,
            )
        }
        entity.lastRegisteredAt = clock.instant()
        return entity
    }

    // The registered token always stays; of the others the most recently registered do. Among equal
    // times the one created first goes first.
    private fun deactivateBeyondCap(registered: PushToken) {
        val others = pushTokenRepository.findAllByUserIdInAndActiveTrue(listOf(registered.user.id))
            .filter { it.token != registered.token }
        val newestFirst = compareByDescending<PushToken> { it.lastRegisteredAt ?: it.createdAt }
            .thenByDescending { it.id }
        others.sortedWith(newestFirst)
            .drop(properties.maxActiveTokensPerUser - 1)
            .forEach { it.active = false }
    }

    @Transactional
    fun deactivate(token: String) {
        val entity = pushTokenRepository.findByToken(token)
            ?: throw PushTokenNotFoundException(token)

        val currentUserUuid = currentUserProvider.uuid
        if (entity.user.uuid == currentUserUuid) {
            entity.active = false
        } else {
            throw UnauthenticatedException(currentUserUuid.toString())
        }

        log.info("Deactivated push token: userUuid=${entity.user.uuid}, platform=${entity.platform}, tokenUuid=${entity.uuid}")
    }

    private fun PushToken.PushPlatform.toAppVersionPlatform(): Platform =
        when (this) {
            PushToken.PushPlatform.IOS -> Platform.IOS
            PushToken.PushPlatform.ANDROID -> Platform.ANDROID
            PushToken.PushPlatform.WEB -> throw InvalidInputException(
                errorCode = ErrorCode.INVALID_INPUT_VALUE,
                value = "WEB",
                message = "Web platform does not support app versioning",
            )
        }
}

// Cuts to the column width without leaving half of a surrogate pair behind.
private fun truncateDeviceModel(deviceModel: String): String {
    if (deviceModel.length <= PushToken.DEVICE_MODEL_LENGTH) return deviceModel
    val last = PushToken.DEVICE_MODEL_LENGTH - 1
    val end = if (deviceModel[last].isHighSurrogate()) last else PushToken.DEVICE_MODEL_LENGTH
    return deviceModel.substring(0, end)
}
