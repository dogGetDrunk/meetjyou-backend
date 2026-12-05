package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.business.auth.LoadTestTokenForbiddenException
import com.dogGetDrunk.meetjyou.config.property.LoadTestTokenProperties
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.user.dto.LoadTestTokenResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.time.Instant

private const val SYNTHETIC_NICKNAME = "loadtest"

// Kakao ids are numeric and only ever come out of a verified Kakao token, so no real login can match this one.
private const val SYNTHETIC_EXTERNAL_ID = "loadtest-synthetic"
private val SYNTHETIC_PROVIDER = AuthProvider.KAKAO

// Arbitrary values for the preferences sign-up requires (UserPreferenceData.from): without them the
// account breaks the admin user list and every profile read.
private val SYNTHETIC_REQUIRED_PREFERENCES = mapOf(
    PreferenceType.GENDER to "O",
    PreferenceType.AGE to "TWENTY",
    PreferenceType.PERSONALITY to "INTROVERTED",
)

/**
 * Issues short-lived access tokens for a single, fixed synthetic account so load tests can hit
 * authenticated endpoints in the release profile without a real OAuth login. Gated by a static
 * secret compared in constant time; see LoadTestTokenKillSwitch for the startup safety check.
 *
 * Every issue brings the account up to what a real sign-up guarantees (social identity, required
 * preferences), so an account left over from an older version is repaired the next time a load
 * test switches the endpoint on, without a data migration.
 */
@Service
class LoadTestTokenService(
    private val props: LoadTestTokenProperties,
    private val userRepository: UserRepository,
    private val userPreferenceRepository: UserPreferenceRepository,
    private val preferenceRepository: PreferenceRepository,
    private val jwtProvider: JwtProvider,
) {
    private val log = LoggerFactory.getLogger(LoadTestTokenService::class.java)

    @Transactional
    fun issueToken(providedSecret: String?): LoadTestTokenResponse {
        if (!props.enabled || !isSecretValid(providedSecret)) {
            log.warn("Load-test token request rejected.")
            throw LoadTestTokenForbiddenException()
        }

        val user = userRepository.findBySocialAccount(SYNTHETIC_PROVIDER, SYNTHETIC_EXTERNAL_ID)
            ?: createSyntheticUser()
        fillMissingRequiredPreferences(user)

        val accessToken = jwtProvider.generateAccessToken(user.uuid, user.role, props.ttlMillis)
        log.warn("Load-test token issued. uuid={}", user.uuid)

        return LoadTestTokenResponse(accessToken, Instant.now().plusMillis(props.ttlMillis))
    }

    private fun createSyntheticUser(): User {
        val user = User(
            email = null,
            nickname = SYNTHETIC_NICKNAME,
            authProvider = SYNTHETIC_PROVIDER,
            externalId = SYNTHETIC_EXTERNAL_ID,
        )
        user.addSocialAccount(SYNTHETIC_PROVIDER, SYNTHETIC_EXTERNAL_ID, null)
        return userRepository.save(user)
    }

    // Adds only the required types the account lacks; values it already has are left alone.
    private fun fillMissingRequiredPreferences(user: User) {
        val presentTypes = userPreferenceRepository.findAllByUser_IdIn(listOf(user.id))
            .map { it.preference.type }
            .toSet()
        val missing = SYNTHETIC_REQUIRED_PREFERENCES.filterKeys { it !in presentTypes }
        if (missing.isEmpty()) return

        val catalog = preferenceRepository.findAllByTypeIn(missing.keys)
        val added = missing.map { (type, name) ->
            val preference = catalog.firstOrNull { it.type == type && it.name == name }
                ?: throw IllegalStateException("Preference catalog is missing type=$type, name=$name")
            UserPreference(user, preference)
        }
        userPreferenceRepository.saveAll(added)
    }

    private fun isSecretValid(provided: String?): Boolean {
        if (provided.isNullOrEmpty() || props.secret.isEmpty()) return false
        return MessageDigest.isEqual(provided.toByteArray(), props.secret.toByteArray())
    }
}
