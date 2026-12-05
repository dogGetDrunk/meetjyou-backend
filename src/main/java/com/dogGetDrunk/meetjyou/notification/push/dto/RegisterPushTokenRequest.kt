package com.dogGetDrunk.meetjyou.notification.push.dto

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.notification.push.PushToken
import jakarta.validation.constraints.NotBlank

data class RegisterPushTokenRequest(
    @field:NotBlank
    val token: String,
    @field:NotBlank
    val platform: String,
    @field:NotBlank
    val appVersion: String,
    @field:NotBlank
    val deviceModel: String,
) {
    // Case-insensitive on purpose: clients send "android", "IOS" and so on. An unknown value is the
    // client's input error (400), not a server fault.
    val platformEnum: PushToken.PushPlatform
        get() = runCatching { PushToken.PushPlatform.valueOf(platform.uppercase()) }.getOrElse {
            throw InvalidInputException(
                errorCode = ErrorCode.INVALID_INPUT_VALUE,
                value = platform,
                message = "Platform must be one of: $ALLOWED_PLATFORMS",
            )
        }

    private companion object {
        val ALLOWED_PLATFORMS = PushToken.PushPlatform.entries.joinToString { it.name.lowercase() }
    }
}
