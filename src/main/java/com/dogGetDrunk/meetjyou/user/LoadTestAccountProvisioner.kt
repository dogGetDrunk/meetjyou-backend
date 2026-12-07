package com.dogGetDrunk.meetjyou.user

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

private const val SYNTHETIC_NICKNAME = "loadtest"

// Kakao ids are numeric and only ever come out of a verified Kakao token, so no real login can match this one.
private const val SYNTHETIC_EXTERNAL_ID = "loadtest-synthetic"
private val SYNTHETIC_PROVIDER = AuthProvider.KAKAO

// Numbered accounts share the same non-numeric "loadtest-" namespace as the single account.
private const val NUMBERED_EXTERNAL_ID_PREFIX = "loadtest-"

// '-' is outside every nickname pattern (sign-up, dev sign-up, profile update), so no real user can
// hold one of these; 3 + 7 characters fill the VARCHAR(10) nickname column exactly.
private const val NUMBERED_NICKNAME_PREFIX = "lt-"
private const val ACCOUNT_NUMBER_FORMAT = "%07d"
private const val FIRST_ACCOUNT_NUMBER = 1

/**
 * Finds or creates the synthetic load-test accounts. Every identity it reads or writes is derived
 * here, inside the KAKAO "loadtest-" namespace, so no caller can steer it to a real account. Runs in
 * the caller's transaction.
 */
@Component
class LoadTestAccountProvisioner(
    private val userRepository: UserRepository,
    private val loadTestAccountRepository: LoadTestAccountRepository,
) {
    private val log = LoggerFactory.getLogger(LoadTestAccountProvisioner::class.java)

    fun single(): User =
        userRepository.findBySocialAccount(SYNTHETIC_PROVIDER, SYNTHETIC_EXTERNAL_ID)
            ?: userRepository.save(newUser(SYNTHETIC_NICKNAME, SYNTHETIC_EXTERNAL_ID))

    /**
     * Accounts 1..count in number order. Account i is found by its social identity; failing that by
     * its nickname, which only this class can write, so a synthetic user whose social row was removed
     * (by a cleanup tool) gets it back instead of colliding on the unique nickname; failing both it is
     * created. Lookups are batched, never one query per account.
     */
    fun numbered(count: Int): List<User> {
        val numbers = (FIRST_ACCOUNT_NUMBER..count).toList()
        val bySocial = loadTestAccountRepository
            .findSocialAccountsWithUser(SYNTHETIC_PROVIDER, numbers.map(::externalIdOf))
            .associate { it.externalId to it.user }
        val withoutSocial = numbers.filter { externalIdOf(it) !in bySocial }
        val repaired = repairWithoutSocialAccount(withoutSocial)
        val created = createNumbered(withoutSocial.filter { it !in repaired })

        return numbers.map { number ->
            bySocial[externalIdOf(number)] ?: repaired[number] ?: created[number]
                ?: error("Load-test account $number was neither found nor created")
        }
    }

    private fun repairWithoutSocialAccount(numbers: List<Int>): Map<Int, User> {
        if (numbers.isEmpty()) return emptyMap()
        val numberByNickname = numbers.associateBy(::nicknameOf)
        val repaired = loadTestAccountRepository.findAllByNicknameIn(numberByNickname.keys).associateBy { user ->
            numberByNickname.getValue(user.nickname)
        }
        repaired.forEach { (number, user) -> user.addSocialAccount(SYNTHETIC_PROVIDER, externalIdOf(number), null) }
        if (repaired.isNotEmpty()) {
            log.warn("Load-test accounts missing their social account were repaired. count={}", repaired.size)
        }
        return repaired
    }

    private fun createNumbered(numbers: List<Int>): Map<Int, User> {
        if (numbers.isEmpty()) return emptyMap()
        val users = numbers.associateWith { number -> newUser(nicknameOf(number), externalIdOf(number)) }
        userRepository.saveAll(users.values)
        log.warn("Load-test accounts created. count={}", users.size)
        return users
    }

    private fun newUser(nickname: String, externalId: String): User {
        val user = User(
            email = null,
            nickname = nickname,
            authProvider = SYNTHETIC_PROVIDER,
            externalId = externalId,
        )
        user.addSocialAccount(SYNTHETIC_PROVIDER, externalId, null)
        return user
    }

    private fun externalIdOf(number: Int): String =
        "$NUMBERED_EXTERNAL_ID_PREFIX${ACCOUNT_NUMBER_FORMAT.format(number)}"

    private fun nicknameOf(number: Int): String =
        "$NUMBERED_NICKNAME_PREFIX${ACCOUNT_NUMBER_FORMAT.format(number)}"
}
