package com.dogGetDrunk.meetjyou.user.dto

import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Diet
import com.dogGetDrunk.meetjyou.preference.Etc
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.TravelStyle
import com.dogGetDrunk.meetjyou.user.AuthProvider
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.hibernate.validator.constraints.UniqueElements
import java.util.UUID

// No email field: the email is taken from the verified provider token. Older app builds that
// still send one are fine, since unknown JSON properties are ignored.
data class RegistrationRequest(
    @field:Size(min = 2, max = 8)
    @field:NotBlank
    @field:Pattern(regexp = "^[a-zA-Z0-9가-힣]+$")
    val nickname: String,
    @field:Size(max = 30)
    @field:Pattern(regexp = BIO_PATTERN)
    val bio: String?,
    val gender: Gender,
    val age: Age,
    @field:Size(min = 1, max = 3)
    @field:UniqueElements
    val personalities: List<Personality>,
    @field:UniqueElements
    @field:Size(max = 3)
    val travelStyles: List<TravelStyle>,
    @field:UniqueElements
    val diet: List<Diet>,
    @field:UniqueElements
    val etc: List<Etc>,
    val authProvider: AuthProvider,
    val idToken: String? = null,
    val accessToken: String? = null,
    val agreedTermsUuids: List<UUID>
) {
    fun preferenceNamesByType(): Map<PreferenceType, List<String>> = mapOf(
        PreferenceType.GENDER to listOf(gender.name),
        PreferenceType.AGE to listOf(age.name),
        PreferenceType.PERSONALITY to personalities.map { it.name },
        PreferenceType.TRAVEL_STYLE to travelStyles.map { it.name },
        PreferenceType.DIET to diet.map { it.name },
        PreferenceType.ETC to etc.map { it.name },
    )

    @AssertTrue(message = "credential 또는 accessToken 중 하나는 반드시 존재해야 합니다.")
    private fun isValidAuthentication(): Boolean =
        !(idToken.isNullOrBlank() && accessToken.isNullOrBlank())
}

fun String?.normalizeOrNull(): String? =
    this?.trim()
        ?.takeIf { it.isNotEmpty() }
