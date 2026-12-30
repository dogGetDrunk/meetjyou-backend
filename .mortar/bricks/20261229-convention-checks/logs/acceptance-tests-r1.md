### X-1 test-defect

`src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/support/StoredRows.kt` generates preference names longer than the 20-character limit required by the MySQL schema and AC1 (`Preference.name` declares `@Column(length = 20)`). That makes both acceptance test classes using the shared helper fail during persistence on H2 once the column width is enforced. The helper's contract is only to save a row under a unique name and return it, so shortening the generated name to at most 20 unique characters fixes the defect while preserving every assertion of the callers. The updated file is provided under `## Earlier tests`.

## Technique tables

### Equivalence partitioning

| Case | Input / condition | Valid partitions | Invalid partitions |
|---|---|---|---|
| AC1 | Column strings (`Notice.title` 50, `Preference.name` 20, `Terms.version` 20, `Terms.contentHash` 64, `User.nickname` 10, `User.externalId` 100, `User.bio` 50, `AppVersion.version` 20) | Non-empty length ≤ max width; `null` for nullable `User.bio` | Length > max width (rejected by H2, row not persisted) |
| AC2 | `ColumnWidths.mismatches(mapped, mySqlBounded, mySqlUnbounded)` | Bounded exact match; unbounded mapped ≥ 4000; column absent from both MySQL maps; empty `mapped` | Bounded narrower than MySQL; bounded wider than MySQL; unbounded mapped < 4000 |
| AC3 | Duplicate rows on H2 for `UserPreference`, `UserNotificationPreference`, `AppVersion`, `Terms`, and `User.nickname` | Rows differing on one key column persist cleanly | Duplicate on `(user_id, preference_id)` → `CONCURRENT_REQUEST_CONFLICT`; `(user_id, notification_type)` → `CONCURRENT_REQUEST_CONFLICT`; `(version, platform)` → `DUPLICATE_VERSION`; `(type, version)` → `DUPLICATE_TERMS_VERSION`; duplicate `User.nickname` → `null` from `UniqueConstraintConflicts.errorCodeFor` |
| AC4 | `UniqueConstraintNames.unnamed` and `UniqueConstraintNames.undeclared` | Named `@Table(uniqueConstraints)`; entity without `@Table` or `uniqueConstraints`; `@Column(unique = true)` only; mapped name declared on entity; mapped name in `mySqlOnly`; empty `names` | `@Table(uniqueConstraints)` entry with omitted or empty `name`; mixed named and unnamed on one entity; mapped name absent from both entities and `mySqlOnly` |
| AC5 | `PostService` companion preferences (`createPost` / `updatePost`) | 0 preferences (0 `preference` SELECTs); 1 type (≤ 1 SELECT); all 6 types (≤ 1 SELECT) | Same name stored only under a different `PreferenceType` (`PreferenceNotFoundException`) |
| AC6 | `UserService.createUser` / `updateUser` and `UserPreferenceRepository.deleteByUserIdAndTypeIn` | All 6 types populated; optional lists empty (create omits, update clears old rows); update keeping previously stored rows without `uq_user_preference` collision; bulk delete scoped to user and types | N/A (invalid missing preference covered by AC7) |
| AC7 | Mixed valid + missing preference on `PostService.updatePost` and `UserService.updateUser` | All requested `(type, name)` pairs exist | One name absent from `preference` table; one name present only under another `PreferenceType` (`PreferenceNotFoundException` for post, `IllegalStateException` for user; prior rows unchanged after rollback) |
| AC8 | `RepositoryCallsInLoops.find` / `unusedExceptions` | Call outside loop; call in `for` range expression; non-repository receiver in loop; clean same-file helper in loop; non-repository scope call in `...Repository` extension; matched `File.function` exception; empty `sources` | Direct repo call in `for`, `while`, `do`, `repeat`, or collection ops (`forEach`, `onEach`, `map`, `flatMap`, `filter`, `associate`, `groupBy`, `partition`, `any`, `all`, `none`, `count`, `find`, `first`, `last`, `single`, `fold`, `reduce`, `sumOf`, `maxOf`, `minOf`, `sortedBy`, `distinctBy`, `takeWhile`, `dropWhile`, `removeIf`, `generateSequence`, and `Indexed`/`NotNull`/`OrNull`/`By`/`With`/`To` variants); unqualified and explicit `this.` calls in `...Repository` extension; direct, transitive, and recursive same-file helpers reaching a repo call; unused exception entries |
| AC9 | `KoreanComments.find` (violations) | Covered by AC10 | Line comment, block comment, and KDoc with 2+ Hangul words separated by space, `/`, `(`, `)`, or `,`; exception phrase beside other Korean on the same line; quoted Korean beside unquoted 2+ Hangul words on the same line |
| AC10 | `KoreanComments.find` (allowed) | English-only comment; single Hangul word in English comment; 2+ Hangul words inside `"…"`, `'…'`, or backticks; Hangul words separated by English text; Korean string literal outside comments; exact exception phrase alone in comment/KDoc | Covered by AC9 |
| AC11 | Region validation (`PlaceSearchService.search`, `TravelDestinationResolver.resolve`) and companion member check (`CompanionService.getCompanionMembers`, `getPartyMembers`) | Valid searchable region (`11`, `11680`); `JOINED` member | Unknown region (`99999`) → `INVALID_INPUT_VALUE`; unsearchable region (`00`) → `INVALID_INPUT_VALUE`; no membership / `LEFT` / `BANNED` → `ACCESS_DENIED` |
| AC12 | Logs in `UserService.createUser`, `UserAuthService.loginViaSocial`, `DevUserAuthService.registerOrLogin`, `DevUserAuthService.getTokenForUser` | Sign-up logs `uuid`; social login logs `provider` on request line and `uuid` on success (`idToken` and `accessToken`); dev login/token logs `uuid` | Email present in formatted message or argument array; social token or its 5-character prefix present in formatted message or argument array |

### Boundary value analysis

| Case | Target | Lower / valid boundary | Upper / valid boundary | Just outside (invalid) |
|---|---|---|---|---|
| AC1 | `Notice.title` | — | 50 chars | 51 chars |
| AC1 | `Preference.name` | — | 20 chars | 21 chars |
| AC1 | `Terms.version` | — | 20 chars | 21 chars |
| AC1 | `Terms.contentHash` | — | 64 chars | 65 chars |
| AC1 | `User.nickname` | — | 10 chars | 11 chars |
| AC1 | `User.externalId` | — | 100 chars | 101 chars |
| AC1 | `User.bio` | `null` | 50 chars | 51 chars |
| AC1 | `AppVersion.version` | — | 20 chars | 21 chars |
| AC2 | Bounded width vs MySQL `W` | `W` | `W` | `W - 1`, `W + 1` |
| AC2 | Unbounded (`TEXT`/`JSON`) width | `4000` | `5000` | `3999` |
| AC5 | Companion preference types | `0` types (0 SELECTs) | `6` types (≤ 1 SELECT) | — |
| AC6 | User preference reads / deletes | `0` optional lists | `6` types (≤ 1 SELECT, ≤ 1 DELETE) | — |

### Decision table testing

| Case | Conditions | Expected outcome |
|---|---|---|
| AC4 | Declared on entity = Y, in `mySqlOnly` = N | Allowed |
| AC4 | Declared on entity = N, in `mySqlOnly` = Y | Allowed |
| AC4 | Declared on entity = N, in `mySqlOnly` = N | Reported by `undeclared` |
| AC8 | In loop = Y, reaches repo = Y, matches exception = N | Reported by `find` |
| AC8 | In loop = Y, reaches repo = Y, matches exception = Y | Suppressed in `find`; not in `unusedExceptions` |
| AC8 | Exception listed = Y, matches violation = N | Returned by `unusedExceptions` |
| AC8 | In `for` range = Y, reaches repo = Y | Not reported |
| AC9/AC10 | Exception phrase on line = Y, other 2+ Hangul words on line = N | Not reported |
| AC9/AC10 | Exception phrase on line = Y, other 2+ Hangul words on line = Y | Reported |
| AC10 | 2+ Hangul words inside quotes = Y, outside quotes = N | Not reported |
| AC9 | 2+ Hangul words inside quotes = Y, outside quotes = Y | Reported |
| AC11 | Region found = N | `InvalidInputException` (`INVALID_INPUT_VALUE`), repository search not called |
| AC11 | Region found = Y, `searchable` = N | `InvalidInputException` (`INVALID_INPUT_VALUE`), repository search not called |
| AC11 | Region found = Y, `searchable` = Y | Allowed |
| AC11 | Membership exists = N | `PartyMemberAccessDeniedException` (`ACCESS_DENIED`), application query not called |
| AC11 | Membership exists = Y, `memberStatus` = `LEFT` or `BANNED` | `PartyMemberAccessDeniedException` (`ACCESS_DENIED`), application query not called |
| AC11 | Membership exists = Y, `memberStatus` = `JOINED` | Returns member list |

### State transition testing

Not applicable: no state values or state transitions are added or changed by this brick. (Rejected operations in AC1, AC3, AC5, AC7 explicitly assert no partial data change or corruption.)

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/ColumnLengthAcceptanceTest.kt`
Cases: AC1
```kotlin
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

                    val found = readInTx { preferenceRepository.findAllByTypeAndNameIn(PreferenceType.ETC, listOf(name)) }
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
                    readInTx {
                        preferenceRepository.findAllByTypeAndNameIn(PreferenceType.ETC, listOf(tooLong))
                    }.shouldBeEmpty()
                }
            }
        }

        given("AC1 Terms.version column length 20") {
            `when`("saved with exactly 20 characters") {
                then("AC1 persists the full version") {
                    val version = exactLengthUnique(TERMS_VERSION_MAX)
                    val candidate = newTerms(version = version, contentHash = exactLengthUnique(TERMS_HASH_MAX))
                    saveInTx { termsRepository.saveAndFlush(candidate) }

                    readInTx { termsRepository.findByUuid(candidate.uuid)?.version } shouldBe version
                }
            }
            `when`("saved with 21 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(TERMS_VERSION_MAX + 1)
                    val candidate = newTerms(version = tooLong, contentHash = exactLengthUnique(TERMS_HASH_MAX))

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
                    val candidate = newTerms(version = exactLengthUnique(TERMS_VERSION_MAX), contentHash = hash)
                    saveInTx { termsRepository.saveAndFlush(candidate) }

                    readInTx { termsRepository.findByUuid(candidate.uuid)?.contentHash } shouldBe hash
                }
            }
            `when`("saved with 65 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(TERMS_HASH_MAX + 1)
                    val candidate = newTerms(version = exactLengthUnique(TERMS_VERSION_MAX), contentHash = tooLong)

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
                    val tooLong = exactLengthUnique(USER_NICKNAME_MAX + 1)
                    val candidate = newUser(nickname = tooLong)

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
                    val tooLong = exactLengthUnique(USER_EXTERNAL_ID_MAX + 1)
                    val candidate = newUser(externalId = tooLong)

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
                    val tooLong = exactLengthUnique(USER_BIO_MAX + 1)
                    val candidate = newUser(bio = tooLong)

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

                    readInTx { appVersionRepository.findByVersionAndPlatform(version, Platform.ANDROID)?.version } shouldBe version
                }
            }
            `when`("saved with 21 characters") {
                then("AC1 is rejected by H2 and leaves no row stored") {
                    val tooLong = exactLengthUnique(APP_VERSION_MAX + 1)

                    shouldThrow<DataIntegrityViolationException> {
                        saveInTx { appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, tooLong, false)) }
                    }
                    readInTx { appVersionRepository.findByVersionAndPlatform(tooLong, Platform.ANDROID) }.shouldBeNull()
                }
            }
        }
    }

    private fun newTerms(version: String, contentHash: String): Terms = Terms(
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
    ): User = User(
        email = null,
        nickname = nickname,
        authProvider = AuthProvider.KAKAO,
        externalId = externalId,
    ).also { it.bio = bio }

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
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/ColumnWidthAcceptanceTest.kt`
Cases: AC2
```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.schema.ColumnWidth
import com.dogGetDrunk.meetjyou.schema.ColumnWidths
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith

class ColumnWidthAcceptanceTest : BehaviorSpec({

    given("AC2 bounded MySQL string columns") {
        `when`("mapped width equals MySQL width") {
            then("AC2 reports no mismatch") {
                val mapped = listOf(ColumnWidth("user.nickname", 10L), ColumnWidth("notice.title", 50L))
                val mySqlBounded = mapOf("user.nickname" to 10L, "notice.title" to 50L)

                ColumnWidths.mismatches(mapped, mySqlBounded, emptySet()).shouldBeEmpty()
            }
        }

        `when`("mapped width is narrower than MySQL width by one") {
            then("AC2 reports table.column and both widths") {
                val mapped = listOf(ColumnWidth("notice.title", 49L))
                val mySqlBounded = mapOf("notice.title" to 50L)

                val mismatches = ColumnWidths.mismatches(mapped, mySqlBounded, emptySet())
                mismatches.shouldHaveSize(1)
                mismatches.single() shouldStartWith "notice.title"
                mismatches.single() shouldContain "49"
                mismatches.single() shouldContain "50"
            }
        }

        `when`("mapped width is wider than MySQL width by one") {
            then("AC2 reports table.column and both widths") {
                val mapped = listOf(ColumnWidth("user.nickname", 11L))
                val mySqlBounded = mapOf("user.nickname" to 10L)

                val mismatches = ColumnWidths.mismatches(mapped, mySqlBounded, emptySet())
                mismatches.shouldHaveSize(1)
                mismatches.single() shouldStartWith "user.nickname"
                mismatches.single() shouldContain "11"
                mismatches.single() shouldContain "10"
            }
        }

        `when`("mapped width uses the default 255 for a narrower MySQL column") {
            then("AC2 reports table.column with 255 and the MySQL width") {
                val mapped = listOf(ColumnWidth("preference.name", 255L))
                val mySqlBounded = mapOf("preference.name" to 20L)

                val mismatches = ColumnWidths.mismatches(mapped, mySqlBounded, emptySet())
                mismatches.shouldHaveSize(1)
                mismatches.single() shouldStartWith "preference.name"
                mismatches.single() shouldContain "255"
                mismatches.single() shouldContain "20"
            }
        }
    }

    given("AC2 unbounded MySQL columns (TEXT and JSON)") {
        `when`("mapped width is exactly 4000") {
            then("AC2 accepts it") {
                val mapped = listOf(ColumnWidth("notification_outbox.data_json", 4000L))

                ColumnWidths.mismatches(mapped, emptyMap(), setOf("notification_outbox.data_json")).shouldBeEmpty()
            }
        }

        `when`("mapped width is above 4000") {
            then("AC2 accepts it") {
                val mapped = listOf(ColumnWidth("notification_outbox.data_json", 5000L))

                ColumnWidths.mismatches(mapped, emptyMap(), setOf("notification_outbox.data_json")).shouldBeEmpty()
            }
        }

        `when`("mapped width is 3999 (one below the floor)") {
            then("AC2 reports table.column with both widths") {
                val mapped = listOf(ColumnWidth("notification_outbox.data_json", 3999L))

                val mismatches = ColumnWidths.mismatches(mapped, emptyMap(), setOf("notification_outbox.data_json"))
                mismatches.shouldHaveSize(1)
                mismatches.single() shouldStartWith "notification_outbox.data_json"
                mismatches.single() shouldContain "3999"
                mismatches.single() shouldContain "4000"
            }
        }
    }

    given("AC2 mixed, unmapped, and empty inputs") {
        `when`("a mapped column is absent from both MySQL sets") {
            then("AC2 ignores it") {
                val mapped = listOf(ColumnWidth("post.id", 10L))

                ColumnWidths.mismatches(mapped, emptyMap(), emptySet()).shouldBeEmpty()
            }
        }

        `when`("mapped columns include a match, a narrow mapping, a wide mapping, and a short unbounded mapping") {
            then("AC2 reports only the three mismatches, each starting with table.column") {
                val mapped = listOf(
                    ColumnWidth("terms.version", 20L),
                    ColumnWidth("terms.content_hash", 32L),
                    ColumnWidth("user.bio", 255L),
                    ColumnWidth("notice.body", 1000L),
                )
                val mySqlBounded = mapOf(
                    "terms.version" to 20L,
                    "terms.content_hash" to 64L,
                    "user.bio" to 50L,
                )
                val mySqlUnbounded = setOf("notice.body")

                val mismatches = ColumnWidths.mismatches(mapped, mySqlBounded, mySqlUnbounded)
                mismatches.shouldHaveSize(3)
                mismatches[0] shouldStartWith "terms.content_hash"
                mismatches[1] shouldStartWith "user.bio"
                mismatches[2] shouldStartWith "notice.body"
            }
        }

        `when`("mapped list is empty") {
            then("AC2 returns an empty list") {
                ColumnWidths.mismatches(emptyList(), mapOf("user.nickname" to 10L), setOf("notice.body")).shouldBeEmpty()
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/UniqueConstraintAcceptanceTest.kt`
Cases: AC3
```kotlin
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
                    readInTx {
                        appVersionRepository.findAllByPlatform(Platform.ANDROID).count { it.version == version }
                    } shouldBe 1
                }
            }
            `when`("the same version is inserted for different platforms") {
                then("AC3 persists both rows") {
                    val version = shortId()
                    saveInTx {
                        appVersionRepository.saveAndFlush(AppVersion(Platform.ANDROID, version, false))
                        appVersionRepository.saveAndFlush(AppVersion(Platform.IOS, version, false))
                    }

                    readInTx {
                        appVersionRepository.findAllByPlatform(Platform.ANDROID).count { it.version == version }
                    } shouldBe 1
                    readInTx {
                        appVersionRepository.findAllByPlatform(Platform.IOS).count { it.version == version }
                    } shouldBe 1
                }
            }
        }

        given("AC3 Terms unique constraint uk_terms_type_version") {
            `when`("the same type and version are inserted twice on H2") {
                then("AC3 maps the real H2 exception to DUPLICATE_TERMS_VERSION and keeps one row") {
                    val version = shortId()
                    saveInTx { termsRepository.saveAndFlush(newTerms(TermsType.TERMS_OF_SERVICE, version)) }

                    val exception = shouldThrow<DataIntegrityViolationException> {
                        saveInTx { termsRepository.saveAndFlush(newTerms(TermsType.TERMS_OF_SERVICE, version)) }
                    }

                    UniqueConstraintConflicts.errorCodeFor(exception) shouldBe ErrorCode.DUPLICATE_TERMS_VERSION
                    readInTx {
                        termsRepository.findAll().count {
                            it.type == TermsType.TERMS_OF_SERVICE && it.version == version
                        }
                    } shouldBe 1
                }
            }
            `when`("the same type is inserted with two different versions") {
                then("AC3 persists both rows") {
                    val first = shortId()
                    val second = shortId()
                    saveInTx {
                        termsRepository.saveAndFlush(newTerms(TermsType.TERMS_OF_SERVICE, first))
                        termsRepository.saveAndFlush(newTerms(TermsType.TERMS_OF_SERVICE, second))
                    }

                    readInTx { termsRepository.existsByTypeAndVersion(TermsType.TERMS_OF_SERVICE, first) } shouldBe true
                    readInTx { termsRepository.existsByTypeAndVersion(TermsType.TERMS_OF_SERVICE, second) } shouldBe true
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

    private fun newTerms(type: TermsType, version: String): Terms = Terms(
        type = type,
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
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/UniqueConstraintNamesAcceptanceTest.kt`
Cases: AC4
```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.UniqueConstraintNames
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import jakarta.persistence.Column
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

@Table(uniqueConstraints = [UniqueConstraint(columnNames = ["a", "b"])])
private class UnnamedDefaultEntity

@Table(uniqueConstraints = [UniqueConstraint(name = "", columnNames = ["a"])])
private class UnnamedEmptyEntity

@Table(uniqueConstraints = [UniqueConstraint(name = "uk_valid", columnNames = ["a"])])
private class NamedConstraintEntity

@Table(
    uniqueConstraints = [
        UniqueConstraint(name = "uk_first", columnNames = ["a"]),
        UniqueConstraint(columnNames = ["b"]),
    ],
)
private class MixedConstraintEntity

private class WithoutTableEntity

@Table
private class EmptyConstraintsEntity

@Table
private class UniqueColumnOnlyEntity(
    @Column(unique = true)
    val token: String,
)

class UniqueConstraintNamesAcceptanceTest : BehaviorSpec({

    given("AC4 UniqueConstraintNames.unnamed") {
        `when`("an entity omits the constraint name") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(UnnamedDefaultEntity::class.java)) shouldContainExactly
                    listOf("UnnamedDefaultEntity")
            }
        }

        `when`("an entity declares an empty constraint name") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(UnnamedEmptyEntity::class.java)) shouldContainExactly
                    listOf("UnnamedEmptyEntity")
            }
        }

        `when`("an entity mixes one named and one unnamed constraint") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(MixedConstraintEntity::class.java)) shouldContainExactly
                    listOf("MixedConstraintEntity")
            }
        }

        `when`("entities declare named constraints, no table annotation, empty constraints, or unique=true columns only") {
            then("AC4 reports nothing") {
                val allowed = listOf(
                    NamedConstraintEntity::class.java,
                    WithoutTableEntity::class.java,
                    EmptyConstraintsEntity::class.java,
                    UniqueColumnOnlyEntity::class.java,
                )

                UniqueConstraintNames.unnamed(allowed).shouldBeEmpty()
            }
        }

        `when`("valid and invalid entities are passed together") {
            then("AC4 reports only the offending entity simple names") {
                val mixed = listOf(
                    NamedConstraintEntity::class.java,
                    UnnamedDefaultEntity::class.java,
                    UniqueColumnOnlyEntity::class.java,
                    MixedConstraintEntity::class.java,
                )

                UniqueConstraintNames.unnamed(mixed) shouldContainExactlyInAnyOrder
                    listOf("UnnamedDefaultEntity", "MixedConstraintEntity")
            }
        }
    }

    given("AC4 UniqueConstraintNames.undeclared") {
        val entities = listOf(NamedConstraintEntity::class.java, MixedConstraintEntity::class.java)

        `when`("a mapped name is declared on an entity") {
            then("AC4 reports nothing") {
                UniqueConstraintNames.undeclared(setOf("uk_valid", "uk_first"), entities).shouldBeEmpty()
            }
        }

        `when`("a mapped name is absent from all entities and not in mySqlOnly") {
            then("AC4 reports the missing constraint name") {
                UniqueConstraintNames.undeclared(setOf("uk_missing"), entities) shouldContainExactly
                    listOf("uk_missing")
            }
        }

        `when`("a mapped name is absent from all entities but listed in mySqlOnly") {
            then("AC4 exempts it") {
                UniqueConstraintNames.undeclared(
                    names = setOf("uk_terms_active_type"),
                    entities = entities,
                    mySqlOnly = setOf("uk_terms_active_type"),
                ).shouldBeEmpty()
            }
        }

        `when`("declared, mySqlOnly, and missing names are mixed") {
            then("AC4 reports only the missing names") {
                val undeclared = UniqueConstraintNames.undeclared(
                    names = setOf("uk_valid", "uk_terms_active_type", "uk_ghost_one", "uk_ghost_two"),
                    entities = entities,
                    mySqlOnly = setOf("uk_terms_active_type"),
                )

                undeclared shouldContainExactlyInAnyOrder listOf("uk_ghost_one", "uk_ghost_two")
            }
        }

        `when`("names is empty") {
            then("AC4 reports nothing") {
                UniqueConstraintNames.undeclared(emptySet(), entities).shouldBeEmpty()
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/UniqueConstraintNamesSchemaAcceptanceTest.kt`
Cases: AC4
```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.UniqueConstraintConflicts
import com.dogGetDrunk.meetjyou.convention.UniqueConstraintNames
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.user.UserUniqueConstraints
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotBeEmpty
import jakarta.persistence.EntityManagerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.test.context.ActiveProfiles

@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class UniqueConstraintNamesSchemaAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory

    init {
        extensions(SpringExtension())

        given("AC4 all production JPA entities and 409-mapped unique constraints") {
            `when`("UniqueConstraintNames scans the metamodel") {
                then("AC4 finds no unnamed @Table unique constraint") {
                    val entityClasses = entityManagerFactory.metamodel.entities.map { it.javaType }
                    entityClasses.shouldNotBeEmpty()

                    UniqueConstraintNames.unnamed(entityClasses).shouldBeEmpty()
                }

                then("AC4 exposes the four newly named constraints in UniqueConstraintConflicts.constraintNames") {
                    UniqueConstraintConflicts.constraintNames.shouldContainAll(
                        "uq_user_preference",
                        "uk_unp_user_type",
                        "uk_version_platform",
                        "uk_terms_type_version",
                    )
                }

                then("AC4 finds every mapped constraint name declared on an entity or exempted as MySQL-only") {
                    val entityClasses = entityManagerFactory.metamodel.entities.map { it.javaType }
                    val mapped = UniqueConstraintConflicts.constraintNames + setOf(
                        UserUniqueConstraints.NICKNAME,
                        UserUniqueConstraints.SOCIAL_IDENTITY,
                    )

                    UniqueConstraintNames.undeclared(
                        names = mapped,
                        entities = entityClasses,
                        mySqlOnly = setOf(Terms.UNIQUE_ACTIVE_TYPE),
                    ).shouldBeEmpty()
                }
            }
        }
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PreferenceBatchAcceptanceTest.kt`
Cases: AC5, AC6, AC7
```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PreferenceNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.auth.social.SocialPrincipal
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostService
import com.dogGetDrunk.meetjyou.post.dto.CompanionSpec
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.CompPreference
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.Diet
import com.dogGetDrunk.meetjyou.preference.Etc
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.TravelStyle
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserService
import com.dogGetDrunk.meetjyou.user.dto.RegistrationRequest
import com.dogGetDrunk.meetjyou.user.dto.UserUpdateRequest
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.hibernate.resource.jdbc.spi.StatementInspector
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

class PreferenceSqlInspector : StatementInspector {
    override fun inspect(sql: String): String {
        recorded.get().add(sql)
        return sql
    }

    companion object {
        private val recorded: ThreadLocal<MutableList<String>> = ThreadLocal.withInitial { mutableListOf() }

        fun reset() = recorded.get().clear()

        fun statements(): List<String> = recorded.get().toList()
    }
}

private const val INSPECTOR_PROPERTY = "spring.jpa.properties.hibernate.session_factory.statement_inspector"
private const val INSPECTOR_CLASS = "com.dogGetDrunk.meetjyou.acceptance.PreferenceSqlInspector"

@SpringBootTest(properties = ["$INSPECTOR_PROPERTY=$INSPECTOR_CLASS"])
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class PreferenceBatchAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var companionMemberRepository: CompanionMemberRepository
    @Autowired private lateinit var companionApplicationRepository: CompanionApplicationRepository
    @Autowired private lateinit var applicationInboxRepository: ApplicationInboxRepository
    @Autowired private lateinit var companionPlanReader: CompanionPlanReader
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var compPreferenceRepository: CompPreferenceRepository
    @Autowired private lateinit var userPreferenceRepository: UserPreferenceRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val currentUuid = ThreadLocal<UUID>()
    private val currentUserProvider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(transactionManager) }

    private val companionService by lazy {
        CompanionService(
            postRepository, companionPlanReader, chatRoomRepository,
            mockk(relaxed = true), mockk(relaxed = true), companionMemberRepository,
            companionApplicationRepository, applicationInboxRepository, userRepository,
            mockk(relaxed = true), currentUserProvider, PlaceTestDoubles.regionCatalog(),
        )
    }
    private val postService by lazy {
        PostService(
            postRepository, userRepository, compPreferenceRepository, preferenceRepository,
            companionService, companionPlanReader, companionMemberRepository,
            mockk(relaxed = true), currentUserProvider, chatRoomRepository,
            mockk(relaxed = true), PlaceTestDoubles.regionCatalog(),
        )
    }
    private val userService by lazy {
        UserService(
            userRepository, preferenceRepository, userPreferenceRepository,
            currentUserProvider, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        )
    }

    init {
        extensions(SpringExtension())
        beforeSpec {
            every { currentUserProvider.uuid } answers { currentUuid.get() }
            every { currentUserProvider.user } answers {
                userRepository.findByUuid(currentUuid.get()) ?: error("Test user missing")
            }
        }
        afterEach {
            currentUuid.remove()
            tx.executeWithoutResult {
                compPreferenceRepository.deleteAllInBatch()
                userPreferenceRepository.deleteAllInBatch()
                preferenceRepository.deleteAllInBatch()
                chatRoomRepository.deleteAllInBatch()
                companionMemberRepository.deleteAllInBatch()
                postRepository.deleteAllInBatch()
                userRepository.deleteAllInBatch()
            }
        }

        given("AC5 PostService.updatePost companion preferences") {
            `when`("0 preferences are provided") {
                then("AC5 issues zero preference SELECTs and stores nothing") {
                    val (host, post) = seedPublishedPost()
                    PreferenceSqlInspector.reset()

                    runAs(host.uuid) {
                        postService.updatePost(post.uuid, UpdatePostRequest("Title", "Body", false, CompanionSpec()))
                    }

                    countPreferenceSelects() shouldBe 0
                    storedCompPrefs(post.uuid).shouldBeEmpty()
                }
            }
            `when`("1 preference type is provided") {
                then("AC5 reads preference at most once and stores the exact pair") {
                    val (host, post) = seedPublishedPost()
                    seedAllStandardPreferences()
                    val spec = CompanionSpec(gender = listOf(Gender.M))
                    PreferenceSqlInspector.reset()

                    runAs(host.uuid) {
                        postService.updatePost(post.uuid, UpdatePostRequest("Title", "Body", false, spec))
                    }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedCompPrefs(post.uuid) shouldContainExactlyInAnyOrder listOf(PreferenceType.GENDER to "M")
                }
            }
            `when`("all 6 preference types are provided") {
                then("AC5 reads preference at most once and stores every pair") {
                    val (host, post) = seedPublishedPost()
                    seedAllStandardPreferences()
                    val spec = sixTypeSpec()
                    PreferenceSqlInspector.reset()

                    runAs(host.uuid) {
                        postService.updatePost(post.uuid, UpdatePostRequest("Title", "Body", false, spec))
                    }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedCompPrefs(post.uuid) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
            `when`("the same name exists only under another PreferenceType") {
                then("AC5 rejects the mismatch with PreferenceNotFoundException") {
                    val (host, post) = seedPublishedPost()
                    tx.executeWithoutResult { preferenceRepository.save(Preference(PreferenceType.TRAVEL_STYLE, "M")) }

                    val error = shouldThrow<PreferenceNotFoundException> {
                        runAs(host.uuid) {
                            postService.updatePost(
                                post.uuid,
                                UpdatePostRequest("Title", "Body", false, CompanionSpec(gender = listOf(Gender.M))),
                            )
                        }
                    }

                    error.errorCode shouldBe ErrorCode.PREFERENCE_NOT_FOUND
                    storedCompPrefs(post.uuid).shouldBeEmpty()
                }
            }
        }

        given("AC5 PostService.createPost publishing a hidden companion") {
            `when`("all 6 preference types are provided") {
                then("AC5 reads preference at most once and stores every pair") {
                    val (host, party) = seedHiddenCompanion()
                    seedAllStandardPreferences()
                    val request = CreatePostRequest(
                        partyUuid = party.legacyPartyUuid,
                        title = "Title",
                        content = "Body",
                        isInstant = false,
                        companionSpec = sixTypeSpec(),
                    )
                    PreferenceSqlInspector.reset()

                    runAs(host.uuid) { postService.createPost(request) }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedCompPrefs(party.uuid) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
        }

        given("AC6 UserService.createUser") {
            `when`("all 6 preference types are populated") {
                then("AC6 reads preference at most once and stores every pair") {
                    seedAllStandardPreferences()
                    val request = fullRegistrationRequest()
                    val principal = SocialPrincipal(AuthProvider.KAKAO, "sub-full", null)
                    PreferenceSqlInspector.reset()

                    val user = tx.execute { userService.createUser(request, principal) }
                        ?: error("Created user missing")

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
            `when`("optional selections are empty") {
                then("AC6 reads preference at most once and stores only the selected types") {
                    seedAllStandardPreferences()
                    val request = RegistrationRequest(
                        nickname = shortNickname(),
                        bio = null,
                        gender = Gender.F,
                        age = Age.THIRTY,
                        personalities = listOf(Personality.BOLD),
                        travelStyles = emptyList(),
                        diet = emptyList(),
                        etc = emptyList(),
                        authProvider = AuthProvider.KAKAO,
                        idToken = "id-token",
                        agreedTermsUuids = emptyList(),
                    )
                    val principal = SocialPrincipal(AuthProvider.KAKAO, "sub-partial", null)
                    PreferenceSqlInspector.reset()

                    val user = tx.execute { userService.createUser(request, principal) }
                        ?: error("Created user missing")

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder listOf(
                        PreferenceType.GENDER to "F",
                        PreferenceType.AGE to "THIRTY",
                        PreferenceType.PERSONALITY to "BOLD",
                    )
                }
            }
        }

        given("AC6 UserService.updateUser and bulk delete") {
            `when`("replacing all 6 types while keeping some existing preferences") {
                then("AC6 reads preference at most once, deletes at most once, and stores the new set") {
                    seedAllStandardPreferences()
                    val user = seedUserWithStandardPreferences()
                    val update = UserUpdateRequest(
                        nickname = user.nickname,
                        bio = "Updated",
                        gender = Gender.M,
                        age = Age.THIRTY,
                        personalities = listOf(Personality.INTROVERTED, Personality.BOLD),
                        travelStyles = listOf(TravelStyle.RELAX),
                        diet = listOf(Diet.VEGAN),
                        etc = listOf(Etc.NOT_SMOKE),
                    )
                    PreferenceSqlInspector.reset()

                    runAs(user.uuid) { userService.updateUser(update) }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    countUserPreferenceDeletes() shouldBeLessThanOrEqual 1
                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder listOf(
                        PreferenceType.GENDER to "M",
                        PreferenceType.AGE to "THIRTY",
                        PreferenceType.PERSONALITY to "INTROVERTED",
                        PreferenceType.PERSONALITY to "BOLD",
                        PreferenceType.TRAVEL_STYLE to "RELAX",
                        PreferenceType.DIET to "VEGAN",
                        PreferenceType.ETC to "NOT_SMOKE",
                    )
                }
            }
            `when`("optional lists are emptied on update") {
                then("AC6 clears the emptied types with at most one DELETE and at most one SELECT") {
                    seedAllStandardPreferences()
                    val user = seedUserWithStandardPreferences()
                    val update = UserUpdateRequest(
                        nickname = user.nickname,
                        bio = null,
                        gender = Gender.M,
                        age = Age.TWENTY,
                        personalities = listOf(Personality.INTROVERTED),
                        travelStyles = emptyList(),
                        diet = emptyList(),
                        etc = emptyList(),
                    )
                    PreferenceSqlInspector.reset()

                    runAs(user.uuid) { userService.updateUser(update) }

                    countPreferenceSelects() shouldBeLessThanOrEqual 1
                    countUserPreferenceDeletes() shouldBeLessThanOrEqual 1
                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder listOf(
                        PreferenceType.GENDER to "M",
                        PreferenceType.AGE to "TWENTY",
                        PreferenceType.PERSONALITY to "INTROVERTED",
                    )
                }
            }
            `when`("deleteByUserIdAndTypeIn is called directly for two types") {
                then("AC6 deletes only those types of that user in one DELETE statement") {
                    seedAllStandardPreferences()
                    val target = seedUserWithStandardPreferences()
                    val other = seedUserWithStandardPreferences()
                    PreferenceSqlInspector.reset()

                    tx.executeWithoutResult {
                        userPreferenceRepository.deleteByUserIdAndTypeIn(
                            target.id,
                            listOf(PreferenceType.DIET, PreferenceType.ETC),
                        )
                    }

                    countUserPreferenceDeletes() shouldBe 1
                    storedUserPrefs(target.id) shouldContainExactlyInAnyOrder listOf(
                        PreferenceType.GENDER to "M",
                        PreferenceType.AGE to "TWENTY",
                        PreferenceType.PERSONALITY to "INTROVERTED",
                        PreferenceType.TRAVEL_STYLE to "FOOD",
                    )
                    storedUserPrefs(other.id) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
        }

        given("AC7 missing preference mixed into an update") {
            `when`("PostService.updatePost includes a missing preference name") {
                then("AC7 throws PreferenceNotFoundException and preserves previous CompPreference rows") {
                    val (host, post) = seedPublishedPost()
                    val existing = tx.execute {
                        val pref = preferenceRepository.save(Preference(PreferenceType.GENDER, "M"))
                        compPreferenceRepository.save(CompPreference(post, pref))
                    } ?: error("CompPreference seed missing")

                    shouldThrow<PreferenceNotFoundException> {
                        runAs(host.uuid) {
                            postService.updatePost(
                                post.uuid,
                                UpdatePostRequest(
                                    "Changed",
                                    "Changed",
                                    false,
                                    CompanionSpec(gender = listOf(Gender.M), age = listOf(Age.TWENTY)),
                                ),
                            )
                        }
                    }

                    existing.id
                    storedCompPrefs(post.uuid) shouldContainExactlyInAnyOrder listOf(PreferenceType.GENDER to "M")
                }
            }
            `when`("UserService.updateUser includes a missing preference name") {
                then("AC7 throws IllegalStateException and preserves previous UserPreference rows") {
                    seedAllStandardPreferences()
                    val user = seedUserWithStandardPreferences()
                    tx.executeWithoutResult {
                        val missing = preferenceRepository.findAllByTypeAndNameIn(
                            PreferenceType.PERSONALITY,
                            listOf("BOLD"),
                        )
                        preferenceRepository.deleteAll(missing)
                    }

                    shouldThrow<IllegalStateException> {
                        runAs(user.uuid) {
                            userService.updateUser(
                                UserUpdateRequest(
                                    nickname = user.nickname,
                                    bio = "Changed",
                                    gender = Gender.M,
                                    age = Age.TWENTY,
                                    personalities = listOf(Personality.INTROVERTED, Personality.BOLD),
                                    travelStyles = listOf(TravelStyle.FOOD),
                                    diet = listOf(Diet.ANYTHING),
                                    etc = listOf(Etc.DONT_CARE),
                                ),
                            )
                        }
                    }

                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
            `when`("UserService.updateUser includes a name present only under another PreferenceType") {
                then("AC7 throws IllegalStateException and preserves previous UserPreference rows") {
                    seedAllStandardPreferences()
                    val user = seedUserWithStandardPreferences()
                    tx.executeWithoutResult {
                        val bold = preferenceRepository.findAllByTypeAndNameIn(
                            PreferenceType.PERSONALITY,
                            listOf("BOLD"),
                        )
                        preferenceRepository.deleteAll(bold)
                        preferenceRepository.save(Preference(PreferenceType.TRAVEL_STYLE, "BOLD"))
                    }

                    shouldThrow<IllegalStateException> {
                        runAs(user.uuid) {
                            userService.updateUser(
                                UserUpdateRequest(
                                    nickname = user.nickname,
                                    bio = null,
                                    gender = Gender.M,
                                    age = Age.TWENTY,
                                    personalities = listOf(Personality.INTROVERTED, Personality.BOLD),
                                    travelStyles = listOf(TravelStyle.FOOD),
                                    diet = listOf(Diet.ANYTHING),
                                    etc = listOf(Etc.DONT_CARE),
                                ),
                            )
                        }
                    }

                    storedUserPrefs(user.id) shouldContainExactlyInAnyOrder SIX_TYPE_EXPECTED
                }
            }
        }
    }

    private fun seedAllStandardPreferences() = tx.executeWithoutResult {
        STANDARD_PREFERENCES.forEach { (type, name) -> preferenceRepository.save(Preference(type, name)) }
    }

    private fun seedUserWithStandardPreferences(): User = tx.execute {
        val id = shortNickname()
        val user = userRepository.save(User(null, id, AuthProvider.KAKAO, "ext-$id"))
        SIX_TYPE_EXPECTED.forEach { (type, name) ->
            val pref = preferenceRepository.findAllByTypeAndNameIn(type, listOf(name)).single()
            userPreferenceRepository.save(UserPreference(user, pref))
        }
        user
    } ?: error("User seed failed")

    private fun seedPublishedPost(): Pair<User, Post> = tx.execute {
        val id = shortNickname()
        val host = userRepository.save(User(null, id, AuthProvider.KAKAO, "ext-$id"))
        val post = postRepository.save(Post(START, FINISH, "Seoul", 1, 4, "Trip"))
        companionMemberRepository.save(CompanionMember(post, host, CompanionRole.HOST))
        chatRoomRepository.save(ChatRoom(post))
        post.publish(host, "Trip", "Content", false)
        host to postRepository.save(post)
    } ?: error("Post seed failed")

    private fun seedHiddenCompanion(): Pair<User, Post> = tx.execute {
        val id = shortNickname()
        val host = userRepository.save(User(null, id, AuthProvider.KAKAO, "ext-$id"))
        val party = postRepository.save(Post(START, FINISH, "Seoul", 1, 4, "Draft"))
        companionMemberRepository.save(CompanionMember(party, host, CompanionRole.HOST))
        chatRoomRepository.save(ChatRoom(party))
        host to party
    } ?: error("Companion seed failed")

    private fun sixTypeSpec() = CompanionSpec(
        gender = listOf(Gender.M),
        age = listOf(Age.TWENTY),
        personalities = listOf(Personality.INTROVERTED),
        travelStyles = listOf(TravelStyle.FOOD),
        diet = listOf(Diet.ANYTHING),
        etc = listOf(Etc.DONT_CARE),
    )

    private fun fullRegistrationRequest() = RegistrationRequest(
        nickname = shortNickname(),
        bio = null,
        gender = Gender.M,
        age = Age.TWENTY,
        personalities = listOf(Personality.INTROVERTED),
        travelStyles = listOf(TravelStyle.FOOD),
        diet = listOf(Diet.ANYTHING),
        etc = listOf(Etc.DONT_CARE),
        authProvider = AuthProvider.KAKAO,
        idToken = "id-token",
        agreedTermsUuids = emptyList(),
    )

    private fun storedCompPrefs(postUuid: UUID): List<Pair<PreferenceType, String>> = tx.execute {
        val post = postRepository.findVisibleByUuid(postUuid) ?: error("Post missing")
        compPreferenceRepository.findAllByPost(post).map { it.preference.type to it.preference.name }
    }.orEmpty()

    private fun storedUserPrefs(userId: Long): List<Pair<PreferenceType, String>> = tx.execute {
        userPreferenceRepository.findAllByUser_IdIn(listOf(userId)).map { it.preference.type to it.preference.name }
    }.orEmpty()

    private fun runAs(uuid: UUID, action: () -> Unit) {
        currentUuid.set(uuid)
        try {
            tx.executeWithoutResult { action() }
        } finally {
            currentUuid.remove()
        }
    }

    private fun countPreferenceSelects(): Int {
        val matching = PreferenceSqlInspector.statements().filter { PREFERENCE_SELECT.containsMatchIn(it) }
        return withClue("preference SELECTs:\n${matching.joinToString("\n")}") { matching.size }
    }

    private fun countUserPreferenceDeletes(): Int {
        val matching = PreferenceSqlInspector.statements().filter { USER_PREFERENCE_DELETE.containsMatchIn(it) }
        return withClue("user_preference DELETEs:\n${matching.joinToString("\n")}") { matching.size }
    }

    private fun shortNickname(): String = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)

    private companion object {
        const val NICKNAME_LENGTH = 8
        val START: Instant = Instant.parse("2030-05-01T00:00:00Z")
        val FINISH: Instant = Instant.parse("2030-05-03T00:00:00Z")
        val PREFERENCE_SELECT = Regex("""^\s*select\b[\s\S]*\bfrom\s+[`"]?preference[`"]?(?:\s|$)""", RegexOption.IGNORE_CASE)
        val USER_PREFERENCE_DELETE = Regex("""^\s*delete\s+from\s+[`"]?user_preference[`"]?(?:\s|$)""", RegexOption.IGNORE_CASE)
        val SIX_TYPE_EXPECTED = listOf(
            PreferenceType.GENDER to "M",
            PreferenceType.AGE to "TWENTY",
            PreferenceType.PERSONALITY to "INTROVERTED",
            PreferenceType.TRAVEL_STYLE to "FOOD",
            PreferenceType.DIET to "ANYTHING",
            PreferenceType.ETC to "DONT_CARE",
        )
        val STANDARD_PREFERENCES = SIX_TYPE_EXPECTED + listOf(
            PreferenceType.GENDER to "F",
            PreferenceType.AGE to "THIRTY",
            PreferenceType.PERSONALITY to "BOLD",
            PreferenceType.TRAVEL_STYLE to "RELAX",
            PreferenceType.DIET to "VEGAN",
            PreferenceType.ETC to "NOT_SMOKE",
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/RepositoryCallsInLoopsAcceptanceTest.kt`
Cases: AC8
```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.RepositoryCallsInLoops
import com.dogGetDrunk.meetjyou.convention.SourceText
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.sets.shouldBeEmpty
import io.kotest.matchers.sets.shouldContainExactly

class RepositoryCallsInLoopsAcceptanceTest : BehaviorSpec({

    given("AC8 direct repository calls inside loop constructs") {
        `when`("a repository is called inside for, while, do-while, and repeat loops") {
            then("AC8 reports path:line for each loop body") {
                val source = SourceText(
                    "LoopSamples.kt",
                    """
                    package sample
                    class LoopSamples(private val userRepository: UserRepository) {
                        fun forLoop(ids: List<Long>) {
                            for (id in ids) {
                                userRepository.findById(id)
                            }
                        }
                        fun whileLoop(cond: Boolean, id: Long) {
                            while (cond) {
                                userRepository.findById(id)
                            }
                        }
                        fun doWhileLoop(cond: Boolean, id: Long) {
                            do {
                                userRepository.findById(id)
                            } while (cond)
                        }
                        fun repeatLoop(id: Long) {
                            repeat(3) {
                                userRepository.findById(id)
                            }
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    "LoopSamples.kt:5",
                    "LoopSamples.kt:10",
                    "LoopSamples.kt:15",
                    "LoopSamples.kt:20",
                )
            }
        }

        `when`("a repository is called inside collection operations and their variants") {
            listOf(
                "forEach" to "ids.forEach { userRepository.findById(it) }",
                "onEach" to "ids.onEach { userRepository.findById(it) }",
                "map" to "ids.map { userRepository.findById(it) }",
                "flatMap" to "ids.flatMap { userRepository.findAllById(listOf(it)) }",
                "filter" to "ids.filter { userRepository.existsById(it) }",
                "associate" to "ids.associate { it to userRepository.findById(it) }",
                "groupBy" to "ids.groupBy { userRepository.findById(it) }",
                "partition" to "ids.partition { userRepository.existsById(it) }",
                "any" to "ids.any { userRepository.existsById(it) }",
                "all" to "ids.all { userRepository.existsById(it) }",
                "none" to "ids.none { userRepository.existsById(it) }",
                "count" to "ids.count { userRepository.existsById(it) }",
                "find" to "ids.find { userRepository.existsById(it) }",
                "first" to "ids.first { userRepository.existsById(it) }",
                "last" to "ids.last { userRepository.existsById(it) }",
                "single" to "ids.single { userRepository.existsById(it) }",
                "fold" to "ids.fold(0) { acc, it -> acc + userRepository.countBy(it) }",
                "reduce" to "ids.reduce { acc, it -> userRepository.pick(acc, it) }",
                "sumOf" to "ids.sumOf { userRepository.countBy(it) }",
                "maxOf" to "ids.maxOf { userRepository.countBy(it) }",
                "minOf" to "ids.minOf { userRepository.countBy(it) }",
                "sortedBy" to "ids.sortedBy { userRepository.countBy(it) }",
                "distinctBy" to "ids.distinctBy { userRepository.findById(it) }",
                "takeWhile" to "ids.takeWhile { userRepository.existsById(it) }",
                "dropWhile" to "ids.dropWhile { userRepository.existsById(it) }",
                "removeIf" to "ids.toMutableList().removeIf { userRepository.existsById(it) }",
                "generateSequence" to "generateSequence { userRepository.findFirst() }",
                "forEachIndexed" to "ids.forEachIndexed { _, it -> userRepository.findById(it) }",
                "mapNotNull" to "ids.mapNotNull { userRepository.findById(it) }",
                "firstOrNull" to "ids.firstOrNull { userRepository.existsById(it) }",
                "associateBy" to "ids.associateBy { userRepository.findById(it) }",
                "associateWith" to "ids.associateWith { userRepository.findById(it) }",
                "mapTo" to "ids.mapTo(mutableListOf()) { userRepository.findById(it) }",
            ).forEach { (operation, body) ->
                then("AC8 flags $operation") {
                    val source = SourceText(
                        "Op.kt",
                        """
                        package sample
                        class Op(private val userRepository: UserRepository) {
                            fun run(ids: List<Long>) {
                                $body
                            }
                        }
                        """.trimIndent(),
                    )

                    RepositoryCallsInLoops.find(listOf(source)) shouldContainExactly listOf("Op.kt:4")
                }
            }
        }
    }

    given("AC8 non-loop and non-repository calls") {
        `when`("a repository call is in the for range expression, outside loops, or on a non-repository receiver") {
            then("AC8 reports nothing") {
                val source = SourceText(
                    "Allowed.kt",
                    """
                    package sample
                    class Allowed(private val userRepository: UserRepository, private val helper: Helper) {
                        fun run(ids: List<Long>) {
                            userRepository.findAll()
                            for (user in userRepository.findAll()) {
                                helper.process(user)
                            }
                            ids.forEach { helper.save(it) }
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)).shouldBeEmpty()
            }
        }
    }

    given("AC8 extension functions on a Repository receiver") {
        `when`("a loop makes an unqualified or explicit this call inside a Repository extension") {
            then("AC8 flags both calls") {
                val source = SourceText(
                    "RepoExt.kt",
                    """
                    package sample
                    fun UserRepository.loadAll(ids: List<Long>) {
                        ids.forEach { findById(it) }
                        ids.forEach { this.findById(it) }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    "RepoExt.kt:3",
                    "RepoExt.kt:4",
                )
            }
        }

        `when`("a loop inside a Repository extension calls only a scope function or a clean same-file helper") {
            then("AC8 reports nothing") {
                val source = SourceText(
                    "RepoExtClean.kt",
                    """
                    package sample
                    fun UserRepository.formatAll(ids: List<Long>): List<String> =
                        ids.map { id -> id.let { format(it) } }

                    private fun format(id: Long): String = id.toString()
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)).shouldBeEmpty()
            }
        }
    }

    given("AC8 same-file helper calls") {
        `when`("a loop calls a helper that directly or transitively calls a repository") {
            then("AC8 reports the call site in the loop") {
                val source = SourceText(
                    "Helpers.kt",
                    """
                    package sample
                    class Helpers(private val userRepository: UserRepository) {
                        fun run(ids: List<Long>) {
                            ids.forEach { directHelper(it) }
                            ids.forEach { outerHelper(it) }
                            ids.forEach { cleanHelper(it) }
                        }
                        private fun directHelper(id: Long) = userRepository.findById(id)
                        private fun outerHelper(id: Long) = directHelper(id)
                        private fun cleanHelper(id: Long) = id.toString()
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    "Helpers.kt:4",
                    "Helpers.kt:5",
                )
            }
        }

        `when`("same-file helpers recurse mutually and reach a repository") {
            then("AC8 terminates and reports the loop call site") {
                val source = SourceText(
                    "Recursive.kt",
                    """
                    package sample
                    class Recursive(private val userRepository: UserRepository) {
                        fun run(ids: List<Long>) {
                            ids.forEach { first(it) }
                        }
                        private fun first(id: Long) { second(id) }
                        private fun second(id: Long) {
                            userRepository.findById(id)
                            first(id)
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactly listOf("Recursive.kt:4")
            }
        }
    }

    given("AC8 exceptions and unusedExceptions") {
        val source = SourceText(
            "Batch.kt",
            """
            package sample
            class Batch(private val userRepository: UserRepository) {
                fun allowed(ids: List<Long>) {
                    ids.forEach { userRepository.findById(it) }
                }
                fun forbidden(ids: List<Long>) {
                    ids.forEach { userRepository.findById(it) }
                }
            }
            """.trimIndent(),
        )

        `when`("an exception matches a real violation and another matches nothing") {
            then("AC8 suppresses only the matched function and reports the unused exception") {
                val exceptions = setOf("Batch.allowed", "Batch.stale")

                RepositoryCallsInLoops.find(listOf(source), exceptions) shouldContainExactly listOf("Batch.kt:7")
                RepositoryCallsInLoops.unusedExceptions(listOf(source), exceptions) shouldContainExactly
                    setOf("Batch.stale")
            }
        }

        `when`("all exceptions match violations") {
            then("AC8 returns an empty unusedExceptions set") {
                RepositoryCallsInLoops.unusedExceptions(listOf(source), setOf("Batch.allowed")).shouldBeEmpty()
            }
        }

        `when`("sources are empty") {
            then("AC8 returns no findings and marks every exception unused") {
                RepositoryCallsInLoops.find(emptyList(), setOf("Batch.allowed")).shouldBeEmpty()
                RepositoryCallsInLoops.unusedExceptions(emptyList(), setOf("Batch.allowed")) shouldContainExactly
                    setOf("Batch.allowed")
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/KoreanCommentsAcceptanceTest.kt`
Cases: AC9, AC10
```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.KoreanComments
import com.dogGetDrunk.meetjyou.convention.SourceText
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder

class KoreanCommentsAcceptanceTest : BehaviorSpec({

    given("AC9 comments with two or more consecutive Hangul words outside quotes") {
        `when`("line comments separate Hangul words with space, slash, parentheses, or comma") {
            then("AC9 reports path:line for every offending line") {
                val source = SourceText(
                    "Sample.kt",
                    """
                    package sample
                    // 여행 동행
                    // 지역/장소
                    // 지역(시도)
                    // 지역, 장소
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    "Sample.kt:2",
                    "Sample.kt:3",
                    "Sample.kt:4",
                    "Sample.kt:5",
                )
            }
        }

        `when`("block comments and KDoc contain consecutive Hangul words") {
            then("AC9 reports the exact comment lines") {
                val source = SourceText(
                    "Docs.kt",
                    """
                    package sample
                    /* 여행 동행 설명 */
                    /**
                     * 동행 목록 조회
                     */
                    class Docs
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    "Docs.kt:2",
                    "Docs.kt:4",
                )
            }
        }

        `when`("an exception phrase shares a line with other Korean words") {
            then("AC9 blanks only the exception phrase and still flags the line") {
                val source = SourceText(
                    "RegionDoc.kt",
                    """
                    package sample
                    // 수원시 장안구 검색 결과
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source), setOf("수원시 장안구")) shouldContainExactly
                    listOf("RegionDoc.kt:2")
            }
        }

        `when`("a quoted Korean phrase shares a line with unquoted consecutive Hangul words") {
            then("AC9 still reports the line") {
                val source = SourceText(
                    "Mixed.kt",
                    """
                    package sample
                    // "예시" 실제 설명
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)) shouldContainExactly listOf("Mixed.kt:2")
            }
        }
    }

    given("AC10 allowed comments and code strings") {
        `when`("comments contain English only, a single Hangul word, quoted Korean, or English between Hangul words") {
            then("AC10 reports nothing") {
                val source = SourceText(
                    "Allowed.kt",
                    """
                    package sample
                    // English comment only
                    // returns 동행 list
                    // example: "여행 동행 찾기"
                    // label '여행 동행'
                    // field `여행 동행`
                    // 첫째 and 둘째
                    val label = "여행 동행 찾기"
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source)).shouldBeEmpty()
            }
        }

        `when`("a comment or KDoc contains only an exact exception phrase") {
            then("AC10 reports nothing") {
                val source = SourceText(
                    "ExceptionOnly.kt",
                    """
                    package sample
                    // 수원시 장안구
                    /**
                     * 수원시 장안구
                     */
                    class ExceptionOnly
                    """.trimIndent(),
                )

                KoreanComments.find(listOf(source), setOf("수원시 장안구")).shouldBeEmpty()
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/NullCheckErrorCodeAcceptanceTest.kt`
Cases: AC11
```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.place.PlaceSearchRepository
import com.dogGetDrunk.meetjyou.place.PlaceSearchService
import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.place.RegionLevel
import com.dogGetDrunk.meetjyou.place.RegionRepository
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import java.util.UUID

class NullCheckErrorCodeAcceptanceTest : BehaviorSpec({

    val regions = listOf(
        Region("00", "미지정", "미지정", RegionLevel.SIDO, null, false),
        Region("11", "서울특별시", "서울특별시", RegionLevel.SIDO, null, true),
    )

    fun regionCatalog() = RegionCatalog(mockk<RegionRepository> { every { findAll() } returns regions })

    given("AC11 PlaceSearchService region check") {
        listOf("99999" to "unknown", "00" to "unsearchable").forEach { (code, label) ->
            `when`("searching with an $label region code") {
                then("AC11 throws INVALID_INPUT_VALUE without calling PlaceSearchRepository") {
                    val repo = mockk<PlaceSearchRepository>(relaxed = true)
                    val service = PlaceSearchService(regionCatalog(), repo)

                    val error = shouldThrow<InvalidInputException> { service.search("카페", code, 10) }

                    error.errorCode shouldBe ErrorCode.INVALID_INPUT_VALUE
                    verify(exactly = 0) { repo.findExact(any(), any(), any()) }
                    verify(exactly = 0) { repo.searchFullText(any(), any(), any()) }
                    verify(exactly = 0) { repo.searchRegionIndex(any(), any(), any()) }
                }
            }
        }

        `when`("searching with a valid searchable region code") {
            then("AC11 succeeds") {
                val repo = mockk<PlaceSearchRepository>(relaxed = true)
                val service = PlaceSearchService(regionCatalog(), repo)

                val result = service.search("카페", "11", 10)

                result.places shouldBe emptyList()
            }
        }
    }

    given("AC11 TravelDestinationResolver region check") {
        listOf("99999" to "unknown", "00" to "unsearchable").forEach { (code, label) ->
            `when`("resolving an $label region code") {
                then("AC11 throws INVALID_INPUT_VALUE") {
                    val resolver = TravelDestinationResolver(regionCatalog(), mockk<PlaceRepository>(relaxed = true))

                    val error = shouldThrow<InvalidInputException> { resolver.resolve(code, null) }

                    error.errorCode shouldBe ErrorCode.INVALID_INPUT_VALUE
                }
            }
        }

        `when`("resolving a valid searchable region code") {
            then("AC11 returns the destination with that region") {
                val resolver = TravelDestinationResolver(regionCatalog(), mockk<PlaceRepository>(relaxed = true))

                resolver.resolve("11", null) shouldBe TravelDestination("11", null)
            }
        }
    }

    given("AC11 CompanionService member access check") {
        val partyUuid = UUID.randomUUID()
        val callerUuid = UUID.randomUUID()
        val post = Post(
            itinStart = Instant.parse("2030-05-01T00:00:00Z"),
            itinFinish = Instant.parse("2030-05-03T00:00:00Z"),
            destination = "Seoul",
            joined = 1,
            capacity = 4,
            title = "Trip",
        )
        val user = User(null, "tester", AuthProvider.KAKAO, "ext-1")

        fun buildService(
            memberRepo: CompanionMemberRepository,
            applicationRepo: CompanionApplicationRepository,
        ): CompanionService {
            val current = mockk<CurrentUserProvider> { every { uuid } returns callerUuid }
            return CompanionService(
                postRepository = mockk(relaxed = true),
                companionPlanReader = mockk(relaxed = true),
                chatRoomRepository = mockk(relaxed = true),
                chatParticipantService = mockk(relaxed = true),
                chatRoomEventBroadcaster = mockk(relaxed = true),
                companionMemberRepository = memberRepo,
                companionApplicationRepository = applicationRepo,
                applicationInboxRepository = mockk(relaxed = true),
                userRepository = mockk(relaxed = true),
                publisher = mockk(relaxed = true),
                currentUserProvider = current,
                regionCatalog = regionCatalog(),
            )
        }

        listOf(
            "no membership" to null,
            "LEFT membership" to CompanionMember(post, user, CompanionRole.MEMBER).also { it.leave() },
            "BANNED membership" to CompanionMember(post, user, CompanionRole.MEMBER).also { it.ban() },
        ).forEach { (label, membership) ->
            `when`("caller has $label") {
                then("AC11 throws ACCESS_DENIED on getCompanionMembers and does not query applications") {
                    val memberRepo = mockk<CompanionMemberRepository> {
                        every { findByPostLegacyPartyUuidAndUserUuid(partyUuid, callerUuid) } returns membership
                    }
                    val appRepo = mockk<CompanionApplicationRepository>(relaxed = true)
                    val service = buildService(memberRepo, appRepo)

                    val error = shouldThrow<PartyMemberAccessDeniedException> {
                        service.getCompanionMembers(partyUuid)
                    }

                    error.errorCode shouldBe ErrorCode.ACCESS_DENIED
                    verify(exactly = 0) { appRepo.findAllByPostIdInAndApplicantIdInAndStatus(any(), any(), any()) }
                }
            }
        }

        `when`("caller has no membership on getPartyMembers") {
            then("AC11 throws ACCESS_DENIED") {
                val memberRepo = mockk<CompanionMemberRepository> {
                    every { findByPostLegacyPartyUuidAndUserUuid(partyUuid, callerUuid) } returns null
                }
                val service = buildService(memberRepo, mockk(relaxed = true))

                val error = shouldThrow<PartyMemberAccessDeniedException> { service.getPartyMembers(partyUuid) }

                error.errorCode shouldBe ErrorCode.ACCESS_DENIED
            }
        }

        `when`("caller is a JOINED member") {
            then("AC11 returns the companion members") {
                val joined = CompanionMember(post, user, CompanionRole.HOST)
                val memberRepo = mockk<CompanionMemberRepository> {
                    every { findByPostLegacyPartyUuidAndUserUuid(partyUuid, callerUuid) } returns joined
                    every {
                        findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.JOINED)
                    } returns listOf(joined)
                }
                val appRepo = mockk<CompanionApplicationRepository>(relaxed = true)
                val service = buildService(memberRepo, appRepo)

                service.getCompanionMembers(partyUuid).shouldHaveSize(1)
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/AuthPrivacyLogAcceptanceTest.kt`
Cases: AC12
```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.dogGetDrunk.meetjyou.auth.social.SocialPrincipal
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifier
import com.dogGetDrunk.meetjyou.auth.social.SocialVerifierRegistry
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.DevUserAuthService
import com.dogGetDrunk.meetjyou.user.TokenPairIssuer
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserAuthService
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserService
import com.dogGetDrunk.meetjyou.user.dto.DevRegisterRequest
import com.dogGetDrunk.meetjyou.user.dto.LoginRequest
import com.dogGetDrunk.meetjyou.user.dto.RegistrationRequest
import com.dogGetDrunk.meetjyou.user.dto.TokenResponse
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.mockk.every
import io.mockk.mockk
import org.slf4j.LoggerFactory
import org.springframework.transaction.support.TransactionCallback
import org.springframework.transaction.support.TransactionTemplate

class AuthPrivacyLogAcceptanceTest : BehaviorSpec({

    fun captureLogs(target: Class<*>, action: () -> Unit): List<ILoggingEvent> {
        val logger = LoggerFactory.getLogger(target) as Logger
        val previousLevel = logger.level
        val appender = ListAppender<ILoggingEvent>()
        appender.start()
        logger.level = Level.INFO
        logger.addAppender(appender)
        return try {
            action()
            appender.list.toList()
        } finally {
            logger.detachAppender(appender)
            appender.stop()
            logger.level = previousLevel
        }
    }

    fun List<ILoggingEvent>.containsText(needle: String): Boolean = any { event ->
        event.formattedMessage.contains(needle) ||
            event.argumentArray.orEmpty().any { it?.toString()?.contains(needle) == true }
    }

    given("AC12 UserService.createUser sign-up log") {
        `when`("a user signs up with a verified email") {
            then("AC12 logs the user uuid and omits the email") {
                val email = "signup-private@secret-domain.test"
                val userRepository = mockk<UserRepository>(relaxed = true)
                val preferenceRepository = mockk<PreferenceRepository>(relaxed = true)
                every { userRepository.saveAndFlush(any<User>()) } answers { firstArg() }
                every { preferenceRepository.findAllByTypeAndNameIn(any(), any()) } answers {
                    secondArg<Collection<String>>().map { Preference(firstArg(), it) }
                }
                val service = UserService(
                    userRepository,
                    preferenceRepository,
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                )
                val request = RegistrationRequest(
                    nickname = "newuser",
                    bio = null,
                    gender = Gender.M,
                    age = Age.TWENTY,
                    personalities = emptyList(),
                    travelStyles = emptyList(),
                    diet = emptyList(),
                    etc = emptyList(),
                    authProvider = AuthProvider.GOOGLE,
                    idToken = "id-token-value",
                    agreedTermsUuids = emptyList(),
                )
                val principal = SocialPrincipal(AuthProvider.GOOGLE, "google-sub", email)
                var created: User? = null

                val logs = captureLogs(UserService::class.java) {
                    created = service.createUser(request, principal)
                }

                val uuid = created?.uuid ?: error("Created user missing")
                logs.containsText(uuid.toString()).shouldBeTrue()
                logs.containsText(email).shouldBeFalse()
            }
        }
    }

    given("AC12 UserAuthService.loginViaSocial logs") {
        listOf(
            "idToken" to LoginRequest(AuthProvider.KAKAO, idToken = "z9q7x-secret-id-token"),
            "accessToken" to LoginRequest(AuthProvider.KAKAO, accessToken = "z9q7x-secret-access-token"),
        ).forEach { (kind, request) ->
            `when`("logging in with $kind") {
                then("AC12 logs provider and uuid without any token prefix or email") {
                    val tokenPrefix = "z9q7x"
                    val email = "login-private@secret-domain.test"
                    val user = User(email, "loginuser", AuthProvider.KAKAO, "kakao-sub")
                    val verifier = mockk<SocialVerifier> {
                        every { verifyAndExtract(any(), any()) } returns
                            SocialPrincipal(AuthProvider.KAKAO, "kakao-sub", email)
                    }
                    val registry = mockk<SocialVerifierRegistry> {
                        every { get(AuthProvider.KAKAO) } returns verifier
                    }
                    val userRepository = mockk<UserRepository> {
                        every { findBySocialAccount(AuthProvider.KAKAO, "kakao-sub") } returns user
                    }
                    val issuer = mockk<TokenPairIssuer> {
                        every { issue(user) } returns TokenResponse(user.uuid, "access", "refresh")
                    }
                    val txTemplate = mockk<TransactionTemplate> {
                        every { execute(any<TransactionCallback<TokenResponse>>()) } answers {
                            firstArg<TransactionCallback<TokenResponse>>().doInTransaction(mockk(relaxed = true))
                        }
                    }
                    val service = UserAuthService(
                        socialVerifierRegistry = registry,
                        userRepository = userRepository,
                        jwtProvider = mockk(relaxed = true),
                        refreshTokenRepository = mockk(relaxed = true),
                        tokenPairIssuer = issuer,
                        transactionTemplate = txTemplate,
                        rotationOverlapSeconds = 30L,
                    )

                    val logs = captureLogs(UserAuthService::class.java) {
                        service.loginViaSocial(request)
                    }

                    logs.any {
                        it.formattedMessage.contains("request received", ignoreCase = true) &&
                            it.formattedMessage.contains(AuthProvider.KAKAO.name) &&
                            !it.formattedMessage.contains(tokenPrefix)
                    }.shouldBeTrue()
                    logs.containsText(tokenPrefix).shouldBeFalse()
                    logs.containsText(email).shouldBeFalse()
                    logs.containsText(user.uuid.toString()).shouldBeTrue()
                }
            }
        }
    }

    given("AC12 DevUserAuthService logs") {
        `when`("registerOrLogin creates or re-authenticates a dev user") {
            then("AC12 logs the user uuid and omits the email") {
                val email = "dev-login-private@secret-domain.test"
                val user = User(email, "devuser", AuthProvider.KAKAO, "dev-$email")
                val userRepository = mockk<UserRepository> {
                    every { findByEmail(email) } returns user
                }
                val issuer = mockk<TokenPairIssuer> {
                    every { issue(user) } returns TokenResponse(user.uuid, "access", "refresh")
                }
                val service = DevUserAuthService(userRepository, issuer)

                val logs = captureLogs(DevUserAuthService::class.java) {
                    service.registerOrLogin(DevRegisterRequest(email, "devuser"))
                }

                logs.containsText(user.uuid.toString()).shouldBeTrue()
                logs.containsText(email).shouldBeFalse()
            }
        }

        `when`("getTokenForUser issues a token for an existing user") {
            then("AC12 logs the user uuid and omits the email") {
                val email = "dev-token-private@secret-domain.test"
                val user = User(email, "devuser", AuthProvider.KAKAO, "dev-$email")
                val userRepository = mockk<UserRepository> {
                    every { findByUuid(user.uuid) } returns user
                }
                val issuer = mockk<TokenPairIssuer> {
                    every { issue(user) } returns TokenResponse(user.uuid, "access", "refresh")
                }
                val service = DevUserAuthService(userRepository, issuer)

                val logs = captureLogs(DevUserAuthService::class.java) {
                    service.getTokenForUser(user.uuid)
                }

                logs.containsText(user.uuid.toString()).shouldBeTrue()
                logs.containsText(email).shouldBeFalse()
            }
        }
    }
})
```

## Earlier tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/support/StoredRows.kt`
Contradicts: AC1
```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability.support

import com.dogGetDrunk.meetjyou.place.RegionRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import org.springframework.context.ApplicationContext
import java.util.UUID

/** Reads and writes the database one context uses, through that context's own repositories. */
class StoredRows(context: ApplicationContext) {
    private val preferences = context.getBean(PreferenceRepository::class.java)
    private val regions = context.getBean(RegionRepository::class.java)

    /** Saves one row under a name nothing else uses and returns the name. */
    fun save(): String {
        val name = "$NAME_PREFIX${UUID.randomUUID().toString().replace(DASH, "").take(NAME_SUFFIX_LENGTH)}"
        preferences.save(Preference(PreferenceType.ETC, name))
        return name
    }

    fun has(name: String): Boolean =
        preferences.findAllByTypeAndNameIn(PreferenceType.ETC, listOf(name)).isNotEmpty()

    fun regionCount(): Long = regions.count()

    fun regionNames(vararg codes: String): List<String> = regions.findAllById(codes.toList()).map { it.name }

    private companion object {
        const val NAME_PREFIX = "row-"
        const val DASH = "-"
        const val NAME_SUFFIX_LENGTH = 16
    }
}
```

## Questions

None.
