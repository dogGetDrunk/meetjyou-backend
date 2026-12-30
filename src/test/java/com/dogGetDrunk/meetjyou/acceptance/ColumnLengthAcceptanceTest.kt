package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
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
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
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
class ColumnLengthAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var noticeRepository: NoticeRepository
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var termsRepository: TermsRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var appVersionRepository: AppVersionRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

    init {
        extensions(SpringExtension())

        given("AC1 Notice.title column length 50") {
            `when`("saved with exactly 50 characters") {
                then("AC1 persists the full title") {
                    val title = exactLengthUnique(NOTICE_TITLE_MAX)
                    val saved = saveInTx { noticeRepository.saveAndFlush(Notice(title, "body")) }

                    readInTx { noticeRepository.findByUuid(saved.uuid)?.title } shouldBe title
                }
            }
            `when`("saved with 51 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(NOTICE_TITLE_MAX + 1)
                    val candidate = Notice(tooLong, "body")

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { noticeRepository.saveAndFlush(candidate) }
                    }
                    readInTx { noticeRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 Preference.name column length 20") {
            `when`("saved with exactly 20 characters") {
                then("AC1 persists the full name") {
                    val name = exactLengthUnique(PREFERENCE_NAME_MAX)
                    saveInTx { preferenceRepository.saveAndFlush(Preference(PreferenceType.ETC, name)) }

                    val found = findPreferences(name)
                    found.shouldHaveSize(1)
                    found.single().name shouldBe name
                }
            }
            `when`("saved with 21 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(PREFERENCE_NAME_MAX + 1)

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { preferenceRepository.saveAndFlush(Preference(PreferenceType.ETC, tooLong)) }
                    }
                    findPreferences(tooLong).shouldBeEmpty()
                }
            }
        }

        given("AC1 Terms.version column length 20") {
            `when`("saved with exactly 20 characters") {
                then("AC1 persists the full version") {
                    val version = exactLengthUnique(TERMS_VERSION_MAX)
                    val candidate = newTerms(version = version)
                    saveInTx { termsRepository.saveAndFlush(candidate) }

                    readInTx { termsRepository.findByUuid(candidate.uuid)?.version } shouldBe version
                }
            }
            `when`("saved with 21 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newTerms(version = exactLengthUnique(TERMS_VERSION_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { termsRepository.saveAndFlush(candidate) }
                    }
                    readInTx { termsRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 Terms.contentHash column length 64") {
            `when`("saved with exactly 64 characters") {
                then("AC1 persists the full content hash") {
                    val hash = exactLengthUnique(TERMS_HASH_MAX)
                    val candidate = newTerms(contentHash = hash)
                    saveInTx { termsRepository.saveAndFlush(candidate) }

                    readInTx { termsRepository.findByUuid(candidate.uuid)?.contentHash } shouldBe hash
                }
            }
            `when`("saved with 65 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newTerms(contentHash = exactLengthUnique(TERMS_HASH_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { termsRepository.saveAndFlush(candidate) }
                    }
                    readInTx { termsRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 User.nickname column length 10") {
            `when`("saved with exactly 10 characters") {
                then("AC1 persists the full nickname") {
                    val nickname = exactLengthUnique(USER_NICKNAME_MAX)
                    val candidate = newUser(nickname = nickname)
                    saveInTx { userRepository.saveAndFlush(candidate) }

                    readInTx { userRepository.findByUuid(candidate.uuid)?.nickname } shouldBe nickname
                }
            }
            `when`("saved with 11 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newUser(nickname = exactLengthUnique(USER_NICKNAME_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { userRepository.saveAndFlush(candidate) }
                    }
                    readInTx { userRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 User.externalId column length 100") {
            `when`("saved with exactly 100 characters") {
                then("AC1 persists the full externalId") {
                    val externalId = exactLengthUnique(USER_EXTERNAL_ID_MAX)
                    val candidate = newUser(externalId = externalId)
                    saveInTx { userRepository.saveAndFlush(candidate) }

                    readInTx { userRepository.findByUuid(candidate.uuid)?.externalId } shouldBe externalId
                }
            }
            `when`("saved with 101 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newUser(externalId = exactLengthUnique(USER_EXTERNAL_ID_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { userRepository.saveAndFlush(candidate) }
                    }
                    readInTx { userRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 User.bio column length 50") {
            `when`("saved with null bio") {
                then("AC1 persists null bio") {
                    val candidate = newUser(bio = null)
                    saveInTx { userRepository.saveAndFlush(candidate) }

                    val loaded = readInTx { userRepository.findByUuid(candidate.uuid) }
                    loaded.shouldNotBeNull()
                    loaded.bio.shouldBeNull()
                }
            }
            `when`("saved with exactly 50 characters") {
                then("AC1 persists the full bio") {
                    val bio = exactLengthUnique(USER_BIO_MAX)
                    val candidate = newUser(bio = bio)
                    saveInTx { userRepository.saveAndFlush(candidate) }

                    readInTx { userRepository.findByUuid(candidate.uuid)?.bio } shouldBe bio
                }
            }
            `when`("saved with 51 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val candidate = newUser(bio = exactLengthUnique(USER_BIO_MAX + 1))

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { userRepository.saveAndFlush(candidate) }
                    }
                    readInTx { userRepository.findByUuid(candidate.uuid) }.shouldBeNull()
                }
            }
        }

        given("AC1 AppVersion.version column length 20") {
            `when`("saved with exactly 20 characters") {
                then("AC1 persists the full version") {
                    val version = exactLengthUnique(APP_VERSION_MAX)
                    saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false)) }

                    findAndroidVersion(version)?.version shouldBe version
                }
            }
            `when`("saved with 21 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(APP_VERSION_MAX + 1)

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, tooLong, false)) }
                    }
                    findAndroidVersion(tooLong).shouldBeNull()
                }
            }
        }
    }

    private fun findPreferences(name: String): List<Preference> =
        readInTx { preferenceRepository.findAllByTypeAndNameIn(PreferenceType.ETC, listOf(name)) }

    private fun findAndroidVersion(version: String): AppVersion? =
        readInTx { appVersionRepository.findByVersionAndPlatform(version, Platform.ANDROID) }

    private fun newTerms(
        version: String = exactLengthUnique(TERMS_VERSION_MAX),
        contentHash: String = exactLengthUnique(TERMS_HASH_MAX),
    ): Terms = Terms(
        type = TermsType.TERMS_OF_SERVICE,
        version = version,
        displayText = "Terms display text",
        required = true,
        contentObjectKey = "terms/published/${UUID.randomUUID()}.html",
        contentHash = contentHash,
        status = TermsStatus.INACTIVE,
        effectiveAt = Instant.now(),
    )

    private fun newUser(
        nickname: String = exactLengthUnique(USER_NICKNAME_MAX),
        externalId: String = exactLengthUnique(USER_NICKNAME_MAX),
        bio: String? = null,
    ): User {
        val user = User(
            email = null,
            nickname = nickname,
            authProvider = AuthProvider.KAKAO,
            externalId = externalId,
        )
        user.bio = bio
        return user
    }

    private fun exactLengthUnique(length: Int): String {
        val seed = UUID.randomUUID().toString().replace(DASH, "")
        return seed.repeat((length / seed.length) + 1).take(length)
    }

    private fun <T : Any> saveInTx(action: () -> T): T =
        tx.execute { action() } ?: error("Transaction returned null")

    private fun <T> readInTx(action: () -> T): T =
        tx.execute { action() } as T

    private companion object {
        const val DASH = "-"
        const val NOTICE_TITLE_MAX = 50
        const val PREFERENCE_NAME_MAX = 20
        const val TERMS_VERSION_MAX = 20
        const val TERMS_HASH_MAX = 64
        const val USER_NICKNAME_MAX = 10
        const val USER_EXTERNAL_ID_MAX = 100
        const val USER_BIO_MAX = 50
        const val APP_VERSION_MAX = 20
    }
}
