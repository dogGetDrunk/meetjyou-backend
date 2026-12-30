package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.UniqueConstraintConflicts
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreference
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class UniqueConstraintAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var userPreferenceRepository: UserPreferenceRepository
    @Autowired private lateinit var notificationPreferenceRepository: UserNotificationPreferenceRepository
    @Autowired private lateinit var appVersionRepository: AppVersionRepository
    @Autowired private lateinit var termsRepository: TermsRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

    init {
        extensions(SpringExtension())

        given("AC3 UserPreference unique constraint uq_user_preference") {
            `when`("the same user and preference are inserted twice on H2") {
                then("AC3 maps the real H2 exception to CONCURRENT_REQUEST_CONFLICT and keeps one row") {
                    val user = saveUser()
                    val preference = savePreference()
                    saveInTx { userPreferenceRepository.saveAndFlush(UserPreference(user, preference)) }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx { userPreferenceRepository.saveAndFlush(UserPreference(user, preference)) }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.CONCURRENT_REQUEST_CONFLICT
                    readInTx { userPreferenceRepository.findAllByUser_IdIn(listOf(user.id)) }.shouldHaveSize(1)
                }
            }
            `when`("the same user gets two different preferences") {
                then("AC3 persists both rows") {
                    val user = saveUser()
                    val first = savePreference()
                    val second = savePreference()
                    saveInTx {
                        userPreferenceRepository.saveAndFlush(UserPreference(user, first))
                        userPreferenceRepository.saveAndFlush(UserPreference(user, second))
                    }

                    readInTx { userPreferenceRepository.findAllByUser_IdIn(listOf(user.id)) }.shouldHaveSize(2)
                }
            }
        }

        given("AC3 UserNotificationPreference unique constraint uk_unp_user_type") {
            `when`("the same user and notification type are inserted twice on H2") {
                then("AC3 maps the real H2 exception to CONCURRENT_REQUEST_CONFLICT and keeps one row") {
                    val user = saveUser()
                    saveInTx {
                        notificationPreferenceRepository.saveAndFlush(
                            UserNotificationPreference(user, NotificationType.CHAT_MESSAGE),
                        )
                    }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx {
                            notificationPreferenceRepository.saveAndFlush(
                                UserNotificationPreference(user, NotificationType.CHAT_MESSAGE),
                            )
                        }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.CONCURRENT_REQUEST_CONFLICT
                    readInTx { notificationPreferenceRepository.findAllByUser(user) }.shouldHaveSize(1)
                }
            }
            `when`("the same user gets two different notification types") {
                then("AC3 persists both rows") {
                    val user = saveUser()
                    saveInTx {
                        notificationPreferenceRepository.saveAndFlush(
                            UserNotificationPreference(user, NotificationType.CHAT_MESSAGE),
                        )
                        notificationPreferenceRepository.saveAndFlush(
                            UserNotificationPreference(user, NotificationType.NOTICE),
                        )
                    }

                    readInTx { notificationPreferenceRepository.findAllByUser(user) }.shouldHaveSize(2)
                }
            }
        }

        given("AC3 AppVersion unique constraint uk_version_platform") {
            `when`("the same version and platform are inserted twice on H2") {
                then("AC3 maps the real H2 exception to DUPLICATE_VERSION and keeps one row") {
                    val version = shortId()
                    saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false)) }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false)) }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.DUPLICATE_VERSION
                    countVersions(Platform.ANDROID, version) shouldBe 1
                }
            }
            `when`("the same version is inserted for different platforms") {
                then("AC3 persists both rows") {
                    val version = shortId()
                    saveInTx {
                        appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false))
                        appVersionRepository.saveAndFlush(AppVersion(Platform.IOS, version, false))
                    }

                    countVersions(Platform.ANDROID, version) shouldBe 1
                    countVersions(Platform.IOS, version) shouldBe 1
                }
            }
        }

        given("AC3 Terms unique constraint uk_terms_type_version") {
            `when`("the same type and version are inserted twice on H2") {
                then("AC3 maps the real H2 exception to DUPLICATE_TERMS_VERSION and keeps one row") {
                    val version = shortId()
                    saveInTx { termsRepository.saveAndFlush(newTerms(version)) }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx { termsRepository.saveAndFlush(newTerms(version)) }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.DUPLICATE_TERMS_VERSION
                    countTerms(version) shouldBe 1
                }
            }
            `when`("the same type is inserted with two different versions") {
                then("AC3 persists both rows") {
                    val first = shortId()
                    val second = shortId()
                    saveInTx {
                        termsRepository.saveAndFlush(newTerms(first))
                        termsRepository.saveAndFlush(newTerms(second))
                    }

                    countTerms(first) shouldBe 1
                    countTerms(second) shouldBe 1
                }
            }
        }

        given("AC3 a constraint handled outside UniqueConstraintConflicts") {
            `when`("a duplicate User.nickname violates uk_user_nickname on H2") {
                then("AC3 returns null from UniqueConstraintConflicts.errorCodeFor") {
                    val nickname = shortId().take(NICKNAME_LENGTH)
                    saveInTx {
                        userRepository.saveAndFlush(User(null, nickname, AuthProvider.KAKAO, shortId()))
                    }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx {
                            userRepository.saveAndFlush(User(null, nickname, AuthProvider.KAKAO, shortId()))
                        }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception).shouldBeNull()
                }
            }
        }
    }

    private fun saveUser(): User = saveInTx {
        val id = shortId()
        userRepository.saveAndFlush(User(null, id.take(NICKNAME_LENGTH), AuthProvider.KAKAO, id))
    }

    private fun savePreference(): Preference = saveInTx {
        preferenceRepository.saveAndFlush(Preference(PreferenceType.ETC, shortId()))
    }

    private fun countVersions(platform: Platform, version: String): Int =
        readInTx { appVersionRepository.findAllByPlatform(platform).count { it.version == version } }

    private fun countTerms(version: String): Int = readInTx {
        termsRepository.findAll().count { it.type == TermsType.TERMS_OF_SERVICE && it.version == version }
    }

    private fun newTerms(version: String): Terms = Terms(
        type = TermsType.TERMS_OF_SERVICE,
        version = version,
        displayText = "Terms text",
        required = true,
        contentObjectKey = "terms/published/${UUID.randomUUID()}.html",
        contentHash = "a".repeat(HASH_LENGTH),
        status = TermsStatus.INACTIVE,
        effectiveAt = Instant.now(),
    )

    private fun shortId(): String = UUID.randomUUID().toString().replace(DASH, "").take(SHORT_ID_LENGTH)

    private fun <T : Any> saveInTx(action: () -> T): T =
        tx.execute { action() } ?: error("Transaction returned null")

    private fun <T> readInTx(action: () -> T): T =
        tx.execute { action() } as T

    private companion object {
        const val DASH = "-"
        const val SHORT_ID_LENGTH = 16
        const val NICKNAME_LENGTH = 10
        const val HASH_LENGTH = 64
    }
}
