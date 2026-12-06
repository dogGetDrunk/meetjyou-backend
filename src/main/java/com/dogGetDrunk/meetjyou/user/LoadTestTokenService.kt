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
import com.dogGetDrunk.meetjyou.user.dto.LoadTestAccountToken
import com.dogGetDrunk.meetjyou.user.dto.LoadTestTokenBatchResponse
import com.dogGetDrunk.meetjyou.user.dto.LoadTestTokenResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.time.Instant

private const val MIN_BATCH_ACCOUNTS = 1
const val MAX_BATCH_ACCOUNTS = 2_000

// Arbitrary values for the preferences sign-up requires (UserPreferenceData.from): without them the
// account breaks the admin user list and every profile read.
private val SYNTHETIC_REQUIRED_PREFERENCES = mapOf(
    PreferenceType.GENDER to "O",
    PreferenceType.AGE to "TWENTY",
    PreferenceType.PERSONALITY to "INTROVERTED",
)

/**
 * Issues short-lived access tokens for synthetic accounts so load tests can hit authenticated
 * endpoints in the release profile without a real OAuth login: one fixed account (issueToken), or
 * numbered accounts 1..count so every virtual user is a different person (issueBatch). Both are gated
 * by the same static secret compared in constant time; see LoadTestTokenKillSwitch for the startup
 * safety check. Which accounts exist is LoadTestAccountProvisioner's job.
 *
 * Every issue brings the accounts up to what a real sign-up guarantees (social identity, required
 * preferences), so an account left over from an older version is repaired the next time a load
 * test switches the endpoint on, without a data migration.
 */
@Service
class LoadTestTokenService(
    private val props: LoadTestTokenProperties,
    private val accounts: LoadTestAccountProvisioner,
    private val userPreferenceRepository: UserPreferenceRepository,
    private val preferenceRepository: PreferenceRepository,
    private val jwtProvider: JwtProvider,
) {
    private val log = LoggerFactory.getLogger(LoadTestTokenService::class.java)

    @Transactional
    fun issueToken(providedSecret: String?): LoadTestTokenResponse {
        validateAccess(providedSecret)

        val user = accounts.single()
        fillMissingRequiredPreferences(listOf(user))

        val accessToken = jwtProvider.generateAccessToken(user.uuid, user.role, props.ttlMillis)
        log.warn("Load-test token issued. uuid={}", user.uuid)

        return LoadTestTokenResponse(accessToken, Instant.now().plusMillis(props.ttlMillis))
    }

    @Transactional
    fun issueBatch(providedSecret: String?, count: Int): LoadTestTokenBatchResponse {
        validateAccess(providedSecret)
        validateCount(count)

        val users = accounts.numbered(count)
        fillMissingRequiredPreferences(users)

        val tokens = users.map { user ->
            LoadTestAccountToken.of(user, jwtProvider.generateAccessToken(user.uuid, user.role, props.ttlMillis))
        }
        log.warn("Load-test batch tokens issued. count={}", count)

        return LoadTestTokenBatchResponse.of(tokens, Instant.now().plusMillis(props.ttlMillis))
    }

    // Checked before anything else, so a caller without the secret learns nothing and touches no data.
    private fun validateAccess(providedSecret: String?) {
        if (!props.enabled || !isSecretValid(providedSecret)) {
            log.warn("Load-test token request rejected.")
            throw LoadTestTokenForbiddenException()
        }
    }

    private fun validateCount(count: Int) {
        if (count !in MIN_BATCH_ACCOUNTS..MAX_BATCH_ACCOUNTS) {
            throw LoadTestTokenCountOutOfRangeException(count, MAX_BATCH_ACCOUNTS)
        }
    }

    // Adds only the required types each account lacks; values it already has are left alone.
    private fun fillMissingRequiredPreferences(users: List<User>) {
        val presentByUser = userPreferenceRepository.findAllByUser_IdIn(users.map { it.id })
            .groupBy({ it.user.id }, { it.preference.type })
        val missingByUser = users.associateWith { user ->
            SYNTHETIC_REQUIRED_PREFERENCES.keys - presentByUser[user.id].orEmpty().toSet()
        }.filterValues { it.isNotEmpty() }
        if (missingByUser.isEmpty()) return

        val catalog = resolveRequiredCatalog(missingByUser.values.flatten().toSet())
        val added = missingByUser.flatMap { (user, types) ->
            types.map { type -> UserPreference(user, catalog.getValue(type)) }
        }
        userPreferenceRepository.saveAll(added)
    }

    private fun resolveRequiredCatalog(types: Set<PreferenceType>): Map<PreferenceType, Preference> {
        val catalog = preferenceRepository.findAllByTypeIn(types)
        return types.associateWith { type ->
            val name = SYNTHETIC_REQUIRED_PREFERENCES.getValue(type)
            catalog.firstOrNull { it.type == type && it.name == name }
                ?: error("Preference catalog is missing type=$type, name=$name")
        }
    }

    private fun isSecretValid(provided: String?): Boolean {
        if (provided.isNullOrEmpty() || props.secret.isEmpty()) return false
        return MessageDigest.isEqual(provided.toByteArray(), props.secret.toByteArray())
    }
}
