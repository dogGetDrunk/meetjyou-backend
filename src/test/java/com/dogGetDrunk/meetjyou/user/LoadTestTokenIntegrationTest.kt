package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.config.property.LoadTestTokenProperties
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.user.dto.UserPreferenceData
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

/**
 * AT-002 (integration): the synthetic load-test account is found through its social identity and
 * brought up to the required preferences on every issue, against real JPA mappings (social account
 * cascade, the findBySocialAccount query, preference rows).
 */
@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class LoadTestTokenIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var loadTestAccounts: LoadTestAccountRepository
    @Autowired private lateinit var userPreferences: UserPreferenceRepository
    @Autowired private lateinit var preferences: PreferenceRepository
    @Autowired private lateinit var manager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(manager) }
    private val sut by lazy {
        LoadTestTokenService(
            LoadTestTokenProperties(enabled = true, secret = SECRET),
            LoadTestAccountProvisioner(users, loadTestAccounts),
            userPreferences,
            preferences,
            mockk<JwtProvider>(relaxed = true),
        )
    }

    private fun issue() {
        tx.executeWithoutResult { sut.issueToken(SECRET) }
    }

    // H2 has no preference seed: add the catalog rows this test needs unless another test already did.
    private fun seedCatalog(): Map<Pair<PreferenceType, String>, Preference> = tx.execute {
        CATALOG.associateWith { (type, name) ->
            preferences.findAllByTypeAndNameIn(type, listOf(name)).firstOrNull()
                ?: preferences.save(Preference(type, name))
        }
    }.shouldNotBeNull()

    // Each case starts without a synthetic account, so it passes alone and in any order.
    private fun removeSyntheticUser() {
        tx.executeWithoutResult {
            val user = users.findBySocialAccount(AuthProvider.KAKAO, EXTERNAL_ID) ?: return@executeWithoutResult
            userPreferences.deleteAllByUserIdIn(listOf(user.id))
            users.delete(user)
        }
    }

    private fun syntheticPreferences(): List<Pair<PreferenceType, String>> = tx.execute {
        val user = users.findBySocialAccount(AuthProvider.KAKAO, EXTERNAL_ID).shouldNotBeNull()
        userPreferences.findAllByUser_IdIn(listOf(user.id)).map { it.preference.type to it.preference.name }
    }.shouldNotBeNull()

    init {
        extensions(SpringExtension())

        given("가짜 계정이 없는 DB에서") {
            then("첫 발급이 소셜 계정, USER 권한, 필수 선호도를 가진 계정을 만든다") {
                seedCatalog()
                removeSyntheticUser()

                issue()

                tx.executeWithoutResult {
                    val user = users.findBySocialAccount(AuthProvider.KAKAO, EXTERNAL_ID).shouldNotBeNull()
                    user.role shouldBe Role.USER
                    user.email shouldBe null
                    val prefs = userPreferences.findAllByUser_IdIn(listOf(user.id))
                    UserPreferenceData.from(prefs).gender shouldBe "O"
                }
                syntheticPreferences() shouldContainExactlyInAnyOrder REQUIRED
            }

            then("반복 발급해도 계정과 선호도 행이 늘지 않는다") {
                seedCatalog()
                removeSyntheticUser()
                issue()
                val usersBefore = users.count()
                val prefsBefore = userPreferences.count()

                issue()
                issue()

                users.count() shouldBe usersBefore
                userPreferences.count() shouldBe prefsBefore
                syntheticPreferences() shouldContainExactlyInAnyOrder REQUIRED
            }
        }

        given("성격 선호도만 가진 기존 가짜 계정이 있으면") {
            then("발급이 빠진 성별과 나이만 채우고 기존 성격 값은 그대로 둔다") {
                val catalog = seedCatalog()
                removeSyntheticUser()
                tx.executeWithoutResult {
                    // The production shape: created before V37 copied identities and V34 backfilled personality.
                    val legacy = User(
                        email = "synthetic-loadtest@internal.meetjyou",
                        nickname = "loadtest",
                        authProvider = AuthProvider.KAKAO,
                        externalId = EXTERNAL_ID,
                    )
                    legacy.addSocialAccount(AuthProvider.KAKAO, EXTERNAL_ID, null)
                    users.save(legacy)
                    userPreferences.save(UserPreference(legacy, catalog.getValue(PreferenceType.PERSONALITY to "BOLD")))
                }

                issue()

                syntheticPreferences() shouldContainExactlyInAnyOrder listOf(
                    PreferenceType.GENDER to "O",
                    PreferenceType.AGE to "TWENTY",
                    PreferenceType.PERSONALITY to "BOLD",
                )
            }
        }
    }

    private companion object {
        const val SECRET = "integration-test-secret-0123456789"
        const val EXTERNAL_ID = "loadtest-synthetic"
        val REQUIRED = listOf(
            PreferenceType.GENDER to "O",
            PreferenceType.AGE to "TWENTY",
            PreferenceType.PERSONALITY to "INTROVERTED",
        )
        val CATALOG = REQUIRED + (PreferenceType.PERSONALITY to "BOLD")
    }
}
