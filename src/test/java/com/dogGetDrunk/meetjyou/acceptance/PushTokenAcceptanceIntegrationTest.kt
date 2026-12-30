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
