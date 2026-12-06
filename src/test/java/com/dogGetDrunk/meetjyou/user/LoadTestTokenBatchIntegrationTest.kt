package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Batch issue of numbered load-test accounts over the real HTTP path (security whitelist, rate-limit
 * filter, exception handler, JWT auth filter) against real JPA queries on H2.
 *
 * Every request comes from its own client address: the endpoint is limited to 5 per minute per IP,
 * and the limit itself is pinned by AuthRateLimitFilterTest, not here. Every case starts without
 * numbered accounts, so it passes alone and in any order.
 */
@SpringBootTest(properties = ["load-test-token.enabled=true", "load-test-token.secret=$SECRET"])
@AutoConfigureMockMvc
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class LoadTestTokenBatchIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var mvc: MockMvc
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var userPreferences: UserPreferenceRepository
    @Autowired private lateinit var preferences: PreferenceRepository
    @Autowired private lateinit var manager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(manager) }
    private val clientAddress = AtomicInteger()

    private fun issue(count: Int, secret: String = SECRET): MockHttpServletResponse =
        mvc.perform(
            post(BATCH_PATH)
                .header(SECRET_HEADER, secret)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"count":$count}""")
                .with { request ->
                    val n = clientAddress.getAndIncrement()
                    request.remoteAddr = "10.0.${n / OCTET}.${n % OCTET}"
                    request
                },
        ).andReturn().response

    private fun issuedAccounts(count: Int): List<IssuedAccount> {
        val response = issue(count)
        response.status shouldBe 200
        val body = mapper.readTree(response.contentAsString)
        body.get("expiresAt").shouldNotBeNull()
        return body.get("accounts").map { it.toIssuedAccount() }
    }

    private fun JsonNode.toIssuedAccount() =
        IssuedAccount(UUID.fromString(get("userUuid").asText()), get("accessToken").asText())

    // H2 has no preference seed: add the catalog rows this test needs unless another test already did.
    private fun seedCatalog(): Map<Pair<PreferenceType, String>, Preference> = tx.execute {
        CATALOG.associateWith { (type, name) ->
            preferences.findAllByTypeAndNameIn(type, listOf(name)).firstOrNull()
                ?: preferences.save(Preference(type, name))
        }
    }.shouldNotBeNull()

    private fun removeNumberedAccounts() {
        tx.executeWithoutResult {
            val numbered = users.findAll().filter { it.nickname.startsWith(NICKNAME_PREFIX) }
            userPreferences.deleteAllByUserIdIn(numbered.map { it.id })
            users.deleteAll(numbered)
        }
    }

    private fun numberedUserCount(): Int = users.findAll().count { it.nickname.startsWith(NICKNAME_PREFIX) }

    private fun preferencesOf(uuid: UUID): List<Pair<PreferenceType, String>> = tx.execute {
        val user = users.findByUuid(uuid).shouldNotBeNull()
        userPreferences.findAllByUser_IdIn(listOf(user.id)).map { it.preference.type to it.preference.name }
    }.shouldNotBeNull()

    private fun nicknameOf(uuid: UUID): String = users.findByUuid(uuid).shouldNotBeNull().nickname

    private fun socialAccountsOf(uuid: UUID): List<Pair<AuthProvider, String>> = tx.execute {
        users.findByUuid(uuid).shouldNotBeNull().socialAccounts.map { it.provider to it.externalId }
    }.shouldNotBeNull()

    private fun saveUser(nickname: String, externalId: String?, preference: Preference?): User = tx.execute {
        val user = User(email = null, nickname = nickname, authProvider = AuthProvider.KAKAO, externalId = "x")
        if (externalId != null) user.addSocialAccount(AuthProvider.KAKAO, externalId, null)
        users.save(user)
        if (preference != null) userPreferences.save(UserPreference(user, preference))
        user
    }.shouldNotBeNull()

    private fun prepare(): Map<Pair<PreferenceType, String>, Preference> {
        val catalog = seedCatalog()
        removeNumberedAccounts()
        return catalog
    }

    init {
        extensions(SpringExtension())

        given("켜짐과 올바른 비밀값으로") {
            then("서로 다른 계정 N개의 토큰을 번호 순으로 주고, 각 토큰이 그 계정으로 인증된다") {
                prepare()

                val accounts = issuedAccounts(3)

                accounts.map { it.userUuid }.toSet().size shouldBe 3
                accounts.forEach { account ->
                    val profile = mvc.perform(
                        get("/api/v1/users/me/profile").header("Authorization", "Bearer ${account.accessToken}"),
                    ).andReturn().response
                    profile.status shouldBe 200
                    mapper.readTree(profile.contentAsString).get("uuid").asText() shouldBe account.userUuid.toString()
                }
                accounts.map { socialAccountsOf(it.userUuid) } shouldContainExactly
                    (1..3).map { listOf(AuthProvider.KAKAO to "loadtest-%07d".format(it)) }
            }

            then("같은 N으로 다시 부르면 같은 계정을 주고, 더 큰 N이면 모자란 만큼만 만든다") {
                prepare()
                val first = issuedAccounts(2).map { it.userUuid }

                val again = issuedAccounts(2).map { it.userUuid }
                numberedUserCount() shouldBe 2
                val larger = issuedAccounts(4).map { it.userUuid }

                again shouldContainExactly first
                larger.take(2) shouldContainExactly first
                numberedUserCount() shouldBe 4
            }
        }

        given("비밀값이 틀리면") {
            then("기존 발급과 같은 401로 거부하고 계정을 만들지 않는다") {
                prepare()

                issue(3, secret = "wrong-secret-0123456789-0123456789").status shouldBe 401

                numberedUserCount() shouldBe 0
            }
        }

        given("상한을 넘는 개수면") {
            then("400으로 거부하고 계정을 만들지 않는다") {
                prepare()

                issue(MAX_BATCH_ACCOUNTS + 1).status shouldBe 400

                numberedUserCount() shouldBe 0
            }
        }

        given("실제 카카오 계정과 기존 단일 가짜 계정이 있을 때") {
            then("묶음 발급은 둘 중 누구에게도 토큰을 주지 않고 둘 다 그대로 둔다") {
                val catalog = prepare()
                val bold = catalog.getValue(PreferenceType.PERSONALITY to "BOLD")
                val real = saveUser("real${UUID.randomUUID().toString().take(6)}", "9876543210", bold)
                val single = users.findBySocialAccount(AuthProvider.KAKAO, "loadtest-synthetic")
                    ?: saveUser("loadtest", "loadtest-synthetic", null)
                val singlePreferences = preferencesOf(single.uuid)
                val singleSocialAccounts = socialAccountsOf(single.uuid)

                val issued = issuedAccounts(3).map { it.userUuid }

                issued shouldNotContain real.uuid
                issued shouldNotContain single.uuid
                preferencesOf(real.uuid) shouldContainExactly listOf(PreferenceType.PERSONALITY to "BOLD")
                preferencesOf(single.uuid) shouldContainExactlyInAnyOrder singlePreferences
                socialAccountsOf(real.uuid) shouldContainExactly listOf(AuthProvider.KAKAO to "9876543210")
                socialAccountsOf(single.uuid) shouldContainExactly singleSocialAccounts
                nicknameOf(real.uuid) shouldBe real.nickname
                nicknameOf(single.uuid) shouldBe single.nickname
            }

            then("소셜 행을 잃은 번호 계정은 닉네임으로 찾아 소셜 행을 되붙이고 재사용한다") {
                prepare()
                val orphan = saveUser("lt-0000002", null, null)

                val issued = issuedAccounts(3).map { it.userUuid }

                issued[1] shouldBe orphan.uuid
                socialAccountsOf(orphan.uuid) shouldContainExactly listOf(AuthProvider.KAKAO to "loadtest-0000002")
                numberedUserCount() shouldBe 3
            }
        }

        given("필수 선호도") {
            then("새 계정은 세 종류를 갖고, 성격만 있던 기존 계정은 빠진 것만 채우고 성격을 유지한다") {
                val catalog = prepare()
                val bold = catalog.getValue(PreferenceType.PERSONALITY to "BOLD")
                val existing = saveUser("lt-0000001", "loadtest-0000001", bold)

                val issued = issuedAccounts(2).map { it.userUuid }

                issued.first() shouldBe existing.uuid
                preferencesOf(existing.uuid) shouldContainExactlyInAnyOrder listOf(
                    PreferenceType.GENDER to "O",
                    PreferenceType.AGE to "TWENTY",
                    PreferenceType.PERSONALITY to "BOLD",
                )
                preferencesOf(issued[1]) shouldContainExactlyInAnyOrder REQUIRED
            }
        }
    }

    private data class IssuedAccount(val userUuid: UUID, val accessToken: String)

    private companion object {
        const val BATCH_PATH = "/api/v1/internal/load-test-tokens"
        const val SECRET_HEADER = "X-Load-Test-Secret"
        const val NICKNAME_PREFIX = "lt-"
        const val OCTET = 250
        val REQUIRED = listOf(
            PreferenceType.GENDER to "O",
            PreferenceType.AGE to "TWENTY",
            PreferenceType.PERSONALITY to "INTROVERTED",
        )
        val CATALOG = REQUIRED + (PreferenceType.PERSONALITY to "BOLD")
    }
}

private const val SECRET = "batch-integration-test-secret-0123456789"
