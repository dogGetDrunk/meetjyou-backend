## Technique tables

### Repair: state shared between specs

| Spec | Database | What it leaves behind | Correction |
|---|---|---|---|
| `PushTokenAcceptanceIntegrationTest` | H2 of a Spring context that other specs share | `push_token`, `user` and `app_version` rows | `afterEach` deletes them in foreign key order. Users and the version go through their repositories. The version is deleted only when this spec created it |
| `BroadcastResendAcceptanceIntegrationTest` | H2 of a context only it uses today, but any spec with the same mocks would share it | `notification_outbox`, `user_terms`, `user_notification_preference`, `notice`, `terms` and `user` rows | `afterEach` deletes them in foreign key order. Users go through the repository |
| `BroadcastResendConcurrencyDockerTest`, `PushDeliveryMySqlAcceptanceDockerTest` | A new MySQL database per spec, never shared | Nothing another spec can see | None needed, unchanged |
| `PushDispatcherOutageAcceptanceTest`, `PushExpiryAndDeadAlertAcceptanceTest` | None: mocks rebuilt before each test | Nothing | None needed, unchanged |
| `PushOutageSignalAcceptanceTest` | None: the static mock is removed in `afterSpec` | Nothing | None needed, unchanged |

No case or assertion is removed or changed.

### Equivalence partitioning

| Value | Valid partitions | Invalid or rejected partitions | Cases |
|---|---|---|---|
| Outcome of a sent row | success, rejection of the device | service does not answer or quota exceeded; ignored credential error; server-side error outside the send | AC1, AC4, AC5, AC6, AC7 |
| Age of a claimed row | within the validity period, type without a period | past the period: nothing delivered, partly delivered, no active token | AC11, AC12, AC27, AC28 |
| Earlier rows of a resend recipient | `DEAD` with nothing delivered; no row for the whole broadcast | `SENT`, `PENDING`, `SENDING`, `DEAD` with a delivery, joined after the broadcast | AC14, AC15, AC16, AC17, AC18 |
| Current eligibility of a resend recipient | active, notified, preference on, consent held | withdrawn, not notified, preference off, consent withdrawn | AC14, AC15 |
| Token being registered | new, active, inactive, owned by another user | none stated | AC21, AC22, AC23 |
| Registration time of a token | `last_updated_at` set | `last_updated_at` NULL, falls back to `created_at` | AC23 |
| Device name | up to 64 units | longer than 64 units, surrogate pair across the cut | AC26 |

### Boundary value analysis

| Value | Just inside | On the boundary | Just outside | Cases |
|---|---|---|---|---|
| Consecutive failures in a batch | 19 | 20 | 21 rejections never count | AC1, AC3, AC4 |
| Failures across batches | 2 | 3 | - | AC2 |
| Seconds since the first failure | 59 | 60 | 75 | AC2 |
| Seconds since the last probe | 59 | 60 | - | AC8 |
| Age of a chat push in seconds | 3600 | 3600.9 (3600 whole seconds) | 3601 | AC11 |
| Age of another push in seconds | - | 86400 | 86401 | AC12 |
| Active tokens after registration | 10 (9 + 1) | 11 (10 + 1) | 13 (12 + 1) | AC21, AC22 |
| Device name in UTF-16 units | 64 | 65 | 62 + emoji fits, 63 + emoji is cut to 63 | AC26 |

### Decision table: admin resend

| Rows for the broadcast | Eligible recipient with `DEAD` and nothing delivered | Outcome | Cases |
|---|---|---|---|
| None | - | Every current recipient is queued | AC18 |
| Some | Yes | Only those recipients are queued, old rows stay | AC14, AC16, AC28 |
| Some | No | 409, outbox unchanged | AC15, AC17 |
| Some, automatic event | Either | Nothing is queued | AC19 |
| Some, two requests at once | Yes | One is queued, the other gets 409 | AC20 |

### Decision table: active token cap

| Active tokens before | Registered token | Outcome | Cases |
|---|---|---|---|
| 9 | new | All 10 stay active | AC21 |
| 10 | new, inactive, or owned by another user | The oldest is deactivated, the registered one stays | AC22 |
| 12 | new | The 3 oldest are deactivated | AC22 |
| 10 | the oldest one again, then a new one | The second oldest is deactivated | AC23 |
| 10 with equal times | new | The smallest id is deactivated | AC24 |
| 0 | 15 at the same time | Every request succeeds, 10 stay active | AC25 |

### State transition testing: outage state

| From | Event | To | Cases |
|---|---|---|---|
| Normal | 20 failures in a batch, or 3 failures over 60 seconds | Outage, one alert | AC1, AC2, AC7 |
| Normal | Device rejection, ignored error, server-side error | Normal | AC4, AC5, AC6 |
| Outage | Failed probe | Outage, no further alert | AC8 |
| Outage | Answered probe | Normal, the rest of the batch is sent | AC9, AC10 |
| Outage | Batch without a sendable row | Outage, not counted as a probe | AC8 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushTokenAcceptanceIntegrationTest.kt`
Cases: AC21, AC22, AC23, AC24, AC26

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.notification.push.PushToken
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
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
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

// Other specs with the same configuration share this Spring context and its database, so every
// test removes the rows it created.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class PushTokenAcceptanceIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var appVersions: AppVersionRepository
    @Autowired private lateinit var pushTokens: PushTokenRepository

    private val createdUserIds = mutableListOf<Long>()
    private val createdVersionIds = mutableListOf<Long>()

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString()
        val user = users.saveAndFlush(User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag))
        createdUserIds.add(user.id)
        return user
    }

    private fun androidVersion(): AppVersion =
        appVersions.findByVersionAndPlatform(APP_VERSION, Platform.ANDROID) ?: createAndroidVersion()

    private fun createAndroidVersion(): AppVersion {
        val version = appVersions.saveAndFlush(AppVersion(Platform.ANDROID, APP_VERSION, false))
        createdVersionIds.add(version.id)
        return version
    }

    /** Push tokens reference both other tables, so they go first. */
    private fun removeCreatedRows() {
        jdbc.update("DELETE FROM push_token")
        users.deleteAllById(createdUserIds)
        createdUserIds.clear()
        appVersions.deleteAllById(createdVersionIds)
        createdVersionIds.clear()
    }

    private fun seedToken(
        user: User,
        token: String,
        createdAt: Instant,
        lastUpdatedAt: Instant?,
        active: Boolean = true,
    ): PushToken {
        val saved = pushTokens.saveAndFlush(
            PushToken(
                token = token,
                platform = PushToken.PushPlatform.ANDROID,
                deviceModel = "seed",
                active = active,
                user = user,
                appVersion = androidVersion(),
            ),
        )
        jdbc.update(
            "UPDATE push_token SET created_at = ?, last_updated_at = ? WHERE id = ?",
            Timestamp.from(createdAt),
            lastUpdatedAt?.let(Timestamp::from),
            saved.id,
        )
        return saved
    }

    /** Active tokens `t-<index>`, each registered one second after the one before it. */
    private fun seedTokens(user: User, indexes: IntRange, base: Instant): List<String> =
        indexes.map { index ->
            val registeredAt = base.plusSeconds(index.toLong())
            seedToken(user, "t-$index", registeredAt, registeredAt).token
        }

    private fun anHourAgo(): Instant = Instant.now().minusSeconds(HOUR_SECONDS)

    private fun register(user: User, token: String, deviceModel: String = DEFAULT_DEVICE) {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        val body = mapOf(
            "token" to token,
            "platform" to "ANDROID",
            "appVersion" to APP_VERSION,
            "deviceModel" to deviceModel,
        )
        val entity = HttpEntity(body, headers)
        val response = rest.postForEntity("/api/v1/push-tokens", entity, String::class.java)
        response.statusCode shouldBe HttpStatus.OK
    }

    private fun activeTokensOf(user: User): List<String> =
        pushTokens.findAllByUserIdInAndActiveTrue(listOf(user.id)).map { it.token }

    private fun deviceModelOf(token: String): String? = pushTokens.findByToken(token)?.deviceModel

    init {
        extensions(SpringExtension())

        beforeEach {
            jdbc.update("DELETE FROM push_token")
            androidVersion()
        }

        afterEach { removeCreatedRows() }

        given("AC21 registering within the active token cap") {
            `when`("a user with 9 active tokens registers a 10th token") {
                then("keeps all 10 tokens active") {
                    val user = newUser()
                    val initial = seedTokens(user, 1..NINE, anHourAgo())

                    register(user, "t-10")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial + "t-10")
                }
            }
        }

        given("AC22 active token cap overflow") {
            `when`("a user with 10 active tokens registers an 11th new token") {
                then("deactivates the oldest token and keeps 10 active including the new one") {
                    val user = newUser()
                    val initial = seedTokens(user, 1..TEN, anHourAgo())

                    register(user, "t-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "t-11")
                }
            }
            `when`("a user with 12 active tokens registers a 13th new token") {
                then("deactivates the 3 oldest tokens and leaves 10 active") {
                    val user = newUser()
                    val initial = seedTokens(user, 1..TWELVE, anHourAgo())

                    register(user, "t-13")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(THREE) + "t-13")
                }
            }
            `when`("a user with 10 active tokens re-registers an inactive token") {
                then("reactivates it and deactivates the oldest active token") {
                    val user = newUser()
                    val base = anHourAgo()
                    val older = base.minusSeconds(TEN_SECONDS)
                    val initial = seedTokens(user, 1..TEN, base)
                    seedToken(user, "t-old-off", older, older, active = false)

                    register(user, "t-old-off")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "t-old-off")
                }
            }
            `when`("a user with 10 active tokens registers a token previously owned by another user") {
                then("reassigns the token active and deactivates the caller's oldest active token") {
                    val other = newUser()
                    val user = newUser()
                    val base = anHourAgo()
                    val older = base.minusSeconds(TEN_SECONDS)
                    seedToken(other, "shared", older, older)
                    val initial = seedTokens(user, 1..TEN, base)

                    register(user, "shared")

                    activeTokensOf(other) shouldBe emptyList()
                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "shared")
                }
            }
        }

        given("AC23 re-registering updates recency and NULL last_updated_at falls back to created_at") {
            `when`("the oldest active token is re-registered before adding a new token") {
                then("keeps the re-registered token and deactivates the second-oldest") {
                    val user = newUser()
                    val initial = seedTokens(user, 1..TEN, anHourAgo())

                    register(user, "t-1")
                    register(user, "t-11")

                    val expected = listOf("t-1") + initial.drop(2) + "t-11"
                    activeTokensOf(user) shouldContainExactlyInAnyOrder expected
                }
            }
            `when`("a legacy token has NULL last_updated_at and the oldest created_at") {
                then("treats its created_at as lastRegisteredAt and deactivates it first") {
                    val user = newUser()
                    val base = anHourAgo()
                    seedToken(user, "legacy-oldest", base, null)
                    val newer = seedTokens(user, 2..TEN, base)

                    register(user, "t-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (newer + "t-11")
                }
            }
        }

        given("AC24 multiple tokens registered in the same second") {
            `when`("10 active tokens share the exact same created_at and last_updated_at") {
                then("deactivates the smallest id first and keeps the newly registered token") {
                    val user = newUser()
                    val sameSecond = anHourAgo()
                    val seeded = (1..TEN)
                        .map { seedToken(user, "same-$it", sameSecond, sameSecond) }
                        .sortedBy { it.id }
                        .map { it.token }

                    register(user, "same-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (seeded.drop(1) + "same-11")
                }
            }
        }

        given("AC26 deviceModel length and UTF-16 surrogate pair boundary") {
            `when`("deviceModel is 64 ASCII, 65 ASCII, 62 ASCII + emoji, or 63 ASCII + emoji") {
                then("keeps up to 64 units and never stores half of a surrogate pair") {
                    val user = newUser()
                    val ascii64 = "a".repeat(MAX_DEVICE_LEN)
                    val ascii65 = "b".repeat(OVER_DEVICE_LEN)
                    val emojiFits = "${"c".repeat(FIT_EMOJI_PREFIX)}$EMOJI"
                    val emojiStraddles = "${"d".repeat(STRADDLE_EMOJI_PREFIX)}$EMOJI"

                    register(user, "d-64", ascii64)
                    register(user, "d-65", ascii65)
                    register(user, "d-emoji-fit", emojiFits)
                    register(user, "d-emoji-cut", emojiStraddles)
                    register(user, "d-ko-65", "가".repeat(OVER_DEVICE_LEN))

                    deviceModelOf("d-64") shouldBe ascii64
                    deviceModelOf("d-65") shouldBe "b".repeat(MAX_DEVICE_LEN)
                    deviceModelOf("d-emoji-fit") shouldBe emojiFits
                    val cut = deviceModelOf("d-emoji-cut")
                    cut shouldBe "d".repeat(STRADDLE_EMOJI_PREFIX)
                    cut?.last()?.let { Character.isHighSurrogate(it) } shouldBe false
                    deviceModelOf("d-ko-65") shouldBe "가".repeat(MAX_DEVICE_LEN)
                }
            }
            `when`("an existing token is re-registered with a 65-character deviceModel") {
                then("cuts the new name to 64 as well") {
                    val user = newUser()
                    register(user, "d-again", "a".repeat(MAX_DEVICE_LEN))

                    register(user, "d-again", "b".repeat(OVER_DEVICE_LEN))

                    deviceModelOf("d-again") shouldBe "b".repeat(MAX_DEVICE_LEN)
                }
            }
        }
    }

    private companion object {
        const val APP_VERSION = "1.0.0"
        const val DEFAULT_DEVICE = "Pixel 9"
        const val EMOJI = "😀"
        const val NICK_LEN = 10
        const val HOUR_SECONDS = 3600L
        const val TEN_SECONDS = 10L
        const val THREE = 3
        const val NINE = 9
        const val TEN = 10
        const val TWELVE = 12
        const val MAX_DEVICE_LEN = 64
        const val OVER_DEVICE_LEN = 65
        const val FIT_EMOJI_PREFIX = 62
        const val STRADDLE_EMOJI_PREFIX = 63
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/BroadcastResendAcceptanceIntegrationTest.kt`
Cases: AC14, AC15, AC16, AC17, AC18, AC19, AC28

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.event.NoticeBroadcastEvent
import com.dogGetDrunk.meetjyou.notification.event.NoticeBroadcastEventHandler
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEvent
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEventHandler
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreference
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreferenceRepository
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsAgreementAction
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.terms.UserTerms
import com.dogGetDrunk.meetjyou.terms.UserTermsRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

// The scheduled dispatcher is replaced by a mock: it polls every two seconds and would change the
// status of the rows between a resend and the checks that follow it.
// A spec with the same configuration would share this Spring context and its database, so every
// test removes the rows it created.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    NotificationDispatcher::class,
)
class BroadcastResendAcceptanceIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var notices: NoticeRepository
    @Autowired private lateinit var termsRepo: TermsRepository
    @Autowired private lateinit var userTermsRepo: UserTermsRepository
    @Autowired private lateinit var preferences: UserNotificationPreferenceRepository
    @Autowired private lateinit var outbox: NotificationOutboxRepository
    @Autowired private lateinit var noticeEventHandler: NoticeBroadcastEventHandler
    @Autowired private lateinit var termsEventHandler: TermsReconsentEventHandler

    private val createdUserIds = mutableListOf<Long>()

    private fun newUser(role: Role = Role.USER, notified: Boolean = true): User {
        val tag = UUID.randomUUID().toString()
        val user = User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag, role)
        user.notified = notified
        val saved = users.saveAndFlush(user)
        createdUserIds.add(saved.id)
        return saved
    }

    private fun newAdmin(): User = newUser(Role.ADMIN, notified = false)

    /** Rows that reference a user, a notice or a terms version go before the row they point at. */
    private fun clearBroadcastRows() {
        jdbc.update("DELETE FROM notification_outbox")
        jdbc.update("DELETE FROM user_terms")
        jdbc.update("DELETE FROM user_notification_preference")
        jdbc.update("DELETE FROM notice")
        jdbc.update("DELETE FROM terms")
    }

    private fun removeCreatedRows() {
        clearBroadcastRows()
        users.deleteAllById(createdUserIds)
        createdUserIds.clear()
    }

    private fun newNotice(): Notice = notices.saveAndFlush(Notice("title", "body"))

    private fun saveTerms(status: TermsStatus, ageSeconds: Long): Terms = termsRepo.saveAndFlush(
        Terms(
            TermsType.TERMS_OF_SERVICE,
            UUID.randomUUID().toString().take(VERSION_LEN),
            "terms",
            true,
            "terms/key",
            "hash",
            status,
            Instant.now().minusSeconds(ageSeconds),
        ),
    )

    private fun publishPair(): Terms {
        saveTerms(TermsStatus.INACTIVE, TWO_HOURS)
        return saveTerms(TermsStatus.ACTIVE, ONE_HOUR)
    }

    private fun turnOff(user: User, type: NotificationType) {
        preferences.saveAndFlush(UserNotificationPreference(user, type, false))
    }

    private fun prefixOf(notice: Notice) = "notice:${notice.uuid}:"

    private fun prefixOf(terms: Terms) = "terms_reconsent:${terms.uuid}:"

    private fun saveRow(
        user: User,
        type: NotificationType,
        key: String,
        status: DeliveryStatus,
        delivered: String?,
    ): NotificationOutbox {
        val row = NotificationOutbox(
            user = user,
            type = type,
            title = "t",
            body = "b",
            dataJson = "{}",
            dedupKey = key,
            status = status,
        )
        row.deliveredTokenIds = delivered
        return outbox.saveAndFlush(row)
    }

    private fun saveNoticeRow(
        notice: Notice,
        user: User,
        status: DeliveryStatus,
        delivered: String? = null,
    ) = saveRow(user, NotificationType.NOTICE, "${prefixOf(notice)}${user.uuid}", status, delivered)

    private fun saveTermsRow(
        terms: Terms,
        user: User,
        status: DeliveryStatus,
        delivered: String? = null,
    ) = saveRow(user, NotificationType.TERMS_RECONSENT, "${prefixOf(terms)}${user.uuid}", status, delivered)

    private fun rowsFor(prefix: String): List<NotificationOutbox> =
        outbox.findAll().filter { it.dedupKey?.startsWith(prefix) == true }.sortedBy { it.id }

    private fun snapshot(rows: List<NotificationOutbox>) = rows.map { it.id to it.status }

    private fun post(path: String, admin: User, body: String): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(admin.uuid, admin.role))
        return rest.postForEntity(path, HttpEntity(body, headers), String::class.java)
    }

    private fun resend(notice: Notice, admin: User, body: String = "{}") =
        post("/api/v1/notices/${notice.uuid}/broadcast", admin, body)

    private fun resend(terms: Terms, admin: User) =
        post("/api/v1/terms/${terms.uuid}/reconsent-broadcast", admin, "{}")

    private fun assertQueued(response: ResponseEntity<String>, recipients: Int) {
        response.statusCode shouldBe HttpStatus.OK
        mapper.readTree(response.body).path("recipientCount").asInt() shouldBe recipients
    }

    private fun assertConflict(response: ResponseEntity<String>) {
        response.statusCode shouldBe HttpStatus.CONFLICT
        mapper.readTree(response.body).path("errorCode").asText() shouldBe ERROR_ALREADY_SENT
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            clearBroadcastRows()
            jdbc.update("UPDATE user SET notified = false")
        }

        afterEach { removeCreatedRows() }

        given("AC14 and AC28 notice broadcast resend with partial permanent failures") {
            `when`("admin resends with critical=false and critical=true") {
                then("queues only eligible undelivered DEAD recipients as new rows and keeps the old rows") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val deadEligible = newUser()
                    val deadPrefOff = newUser()
                    turnOff(deadPrefOff, NotificationType.NOTICE)
                    val deadWithdrawn = newUser()
                    deadWithdrawn.withdraw(Instant.now())
                    users.saveAndFlush(deadWithdrawn)

                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    val expiredRow = saveNoticeRow(notice, deadEligible, DeliveryStatus.DEAD)
                    jdbc.update(
                        "UPDATE notification_outbox SET created_at = ? WHERE id = ?",
                        Timestamp.from(Instant.now().minusSeconds(EXPIRED_AGE)),
                        expiredRow.id,
                    )
                    saveNoticeRow(notice, newUser(), DeliveryStatus.DEAD, delivered = "[1]")
                    saveNoticeRow(notice, deadPrefOff, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, newUser(notified = false), DeliveryStatus.DEAD)
                    saveNoticeRow(notice, deadWithdrawn, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.PENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENDING)
                    val before = snapshot(rowsFor(prefix))
                    val resendStart = Instant.now().minusSeconds(CLOCK_LEEWAY)

                    assertQueued(resend(notice, admin, """{"critical":false}"""), recipients = 1)
                    val afterFirst = rowsFor(prefix)
                    snapshot(afterFirst.dropLast(1)) shouldBe before
                    val newRow = afterFirst.last()
                    newRow.dedupKey shouldBe "$prefix${deadEligible.uuid}"
                    newRow.status shouldBe DeliveryStatus.PENDING
                    newRow.attempts shouldBe 0
                    newRow.createdAt shouldBeGreaterThanOrEqualTo resendStart

                    assertQueued(resend(notice, admin, """{"critical":true}"""), recipients = 1)
                    rowsFor(prefix).last().dedupKey shouldBe "$prefix${deadPrefOff.uuid}"
                }
            }
        }

        given("AC14 and AC28 terms reconsent resend with partial permanent failures") {
            `when`("admin resends terms reconsent") {
                then("queues only currently eligible undelivered DEAD recipients and keeps the old rows") {
                    val admin = newAdmin()
                    val current = publishPair()
                    val prefix = prefixOf(current)
                    val eligible = newUser()
                    val partial = newUser()
                    val consentOff = newUser()
                    val prefOff = newUser()
                    listOf(eligible, partial, prefOff).forEach {
                        userTermsRepo.saveAndFlush(UserTerms(current, it, TermsAgreementAction.AGREED))
                    }
                    userTermsRepo.saveAndFlush(UserTerms(current, consentOff, TermsAgreementAction.WITHDRAWN))
                    turnOff(prefOff, NotificationType.TERMS_RECONSENT)
                    saveTermsRow(current, eligible, DeliveryStatus.DEAD)
                    saveTermsRow(current, partial, DeliveryStatus.DEAD, delivered = "[1]")
                    saveTermsRow(current, consentOff, DeliveryStatus.DEAD)
                    saveTermsRow(current, prefOff, DeliveryStatus.DEAD)
                    val before = snapshot(rowsFor(prefix))

                    assertQueued(resend(current, admin), recipients = 1)

                    val rows = rowsFor(prefix)
                    snapshot(rows.dropLast(1)) shouldBe before
                    rows.last().dedupKey shouldBe "$prefix${eligible.uuid}"
                }
            }
        }

        given("AC15 resend with no eligible recipients") {
            `when`("only SENT, PENDING, SENDING, partial DEAD, or ineligible DEAD rows exist") {
                then("returns 409 BROADCAST_ALREADY_SENT without changing the outbox") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.PENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENDING)
                    saveNoticeRow(notice, newUser(), DeliveryStatus.DEAD, delivered = "[1]")
                    saveNoticeRow(notice, newUser(notified = false), DeliveryStatus.DEAD)
                    val before = snapshot(rowsFor(prefixOf(notice)))

                    assertConflict(resend(notice, admin))
                    snapshot(rowsFor(prefixOf(notice))) shouldBe before
                }
            }
        }

        given("AC16 repeated resend after a first resend") {
            `when`("first resend succeeded for one user and failed DEAD again for another") {
                then("second resend queues only the user whose resend ended DEAD, then rejects once queued") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val userA = newUser()
                    val userB = newUser()
                    saveNoticeRow(notice, userA, DeliveryStatus.DEAD)
                    saveNoticeRow(notice, userB, DeliveryStatus.DEAD)

                    assertQueued(resend(notice, admin), recipients = 2)
                    val resent = rowsFor(prefix).drop(2)
                    val resentA = resent.first { it.dedupKey == "$prefix${userA.uuid}" }
                    val resentB = resent.first { it.dedupKey == "$prefix${userB.uuid}" }
                    resentA.status = DeliveryStatus.SENT
                    resentB.status = DeliveryStatus.DEAD
                    outbox.saveAllAndFlush(listOf(resentA, resentB))

                    assertQueued(resend(notice, admin), recipients = 1)
                    rowsFor(prefix).last().dedupKey shouldBe "$prefix${userB.uuid}"

                    assertConflict(resend(notice, admin))
                }
            }
        }

        given("AC17 user who joined after the initial broadcast") {
            `when`("only SENT rows exist for earlier users and a new user exists") {
                then("does not queue the new user and returns 409") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    saveNoticeRow(notice, newUser(), DeliveryStatus.SENT)
                    newUser()

                    assertConflict(resend(notice, admin))
                    rowsFor(prefixOf(notice)).size shouldBe 1
                }
            }
        }

        given("AC18 broadcast with no existing outbox rows") {
            `when`("admin resends a notice with zero rows") {
                then("queues every current eligible recipient") {
                    val admin = newAdmin()
                    val notice = newNotice()
                    val prefix = prefixOf(notice)
                    val u1 = newUser()
                    val u2 = newUser()

                    assertQueued(resend(notice, admin), recipients = 2)
                    rowsFor(prefix).map { it.dedupKey } shouldContainExactlyInAnyOrder
                        listOf("$prefix${u1.uuid}", "$prefix${u2.uuid}")
                }
            }
        }

        given("AC19 automatic broadcast events when DEAD rows exist") {
            `when`("NoticeBroadcastEvent and TermsReconsentEvent arrive again") {
                then("skips without inserting any new outbox row") {
                    val notice = newNotice()
                    val current = publishPair()
                    val user = newUser()
                    userTermsRepo.saveAndFlush(UserTerms(current, user))
                    saveNoticeRow(notice, user, DeliveryStatus.DEAD)
                    saveTermsRow(current, user, DeliveryStatus.DEAD)

                    noticeEventHandler.on(NoticeBroadcastEvent(notice.uuid, notice.title, notice.body, false))
                    termsEventHandler.on(TermsReconsentEvent(current.uuid, current.type, current.displayText))

                    rowsFor(prefixOf(notice)).size shouldBe 1
                    rowsFor(prefixOf(current)).size shouldBe 1
                }
            }
        }
    }

    private companion object {
        const val ERROR_ALREADY_SENT = "BROADCAST_ALREADY_SENT"
        const val NICK_LEN = 10
        const val VERSION_LEN = 20
        const val ONE_HOUR = 3600L
        const val TWO_HOURS = 7200L
        const val EXPIRED_AGE = 90000L
        const val CLOCK_LEEWAY = 5L
    }
}
```

## Questions

None.