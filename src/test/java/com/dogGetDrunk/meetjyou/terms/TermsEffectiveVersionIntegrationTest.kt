package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.business.terms.InvalidTermsAgreementException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.MissingRequiredTermsAgreementException
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

private const val H2_URL = "jdbc:h2:mem:terms_effective_version;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

/**
 * The current terms version is decided by effectiveAt alone (20261205-terms-effective-consent): a
 * version published with a future effectiveAt leaves the previous one current until then, although
 * the publish already marked the previous row INACTIVE and the new one ACTIVE.
 */
@SpringBootTest(
    webEnvironment = RANDOM_PORT,
    properties = ["spring.datasource.url=$H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class TermsEffectiveVersionIntegrationTest : FunSpec() {
    @Autowired private lateinit var http: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var terms: TermsRepository
    @Autowired private lateinit var consents: UserTermsRepository
    @Autowired private lateinit var outbox: NotificationOutboxRepository
    @Autowired private lateinit var termsService: TermsService
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var tx: TransactionTemplate
    @MockBean private lateinit var contentGenerator: TermsContentUrlGenerator

    private data class Versions(val previous: Terms, val next: Terms)

    private fun user(role: Role = Role.USER): User {
        val key = UUID.randomUUID().toString()
        return users.saveAndFlush(User(null, key.take(NICKNAME_LENGTH), AuthProvider.KAKAO, key, role))
    }

    private fun headers(actor: User) = HttpHeaders().apply {
        contentType = MediaType.APPLICATION_JSON
        setBearerAuth(jwt.generateAccessToken(actor.uuid, actor.role))
    }

    private fun seed(type: TermsType, required: Boolean, effectiveAt: Instant): Terms {
        val version = "v-${UUID.randomUUID().toString().take(VERSION_LENGTH)}"
        return terms.saveAndFlush(
            Terms(type, version, "$type", required, "key", "hash", TermsStatus.ACTIVE, effectiveAt),
        )
    }

    // Publishes through the admin API, so the rows carry the statuses a real publish writes.
    private fun publish(previous: Terms, effectiveAt: Instant): Versions {
        val response = http.exchange(
            "/api/v1/terms",
            HttpMethod.POST,
            HttpEntity(
                mapOf(
                    "type" to previous.type.name,
                    "version" to "n-${UUID.randomUUID().toString().take(VERSION_LENGTH)}",
                    "displayText" to "${previous.type}",
                    "required" to previous.required,
                    "contentHash" to "hash",
                    "effectiveAt" to effectiveAt.toString(),
                ),
                headers(user(Role.ADMIN)),
            ),
            String::class.java,
        )
        response.statusCode shouldBe HttpStatus.OK
        val next = UUID.fromString(mapper.readTree(response.body).path("termsUuid").asText())
        return Versions(reload(previous), terms.findByUuid(next) ?: error("published terms not found"))
    }

    private fun reload(terms: Terms): Terms = this.terms.findByUuid(terms.uuid) ?: error("terms not found")

    private fun listedUuids(): List<String> {
        val response = http.exchange(
            "/api/v1/terms/active",
            HttpMethod.GET,
            HttpEntity<Void>(headers(user())),
            String::class.java,
        )
        response.statusCode shouldBe HttpStatus.OK
        return mapper.readTree(response.body).map { it.path("termsUuid").asText() }
    }

    private fun recordedTermsId(type: TermsType): Long? {
        val actor = user()
        termsService.recordConsentChange(actor, type, true)
        return tx.execute { consents.findTopByUser_IdAndTerms_TypeOrderByIdDesc(actor.id, type)?.terms?.id }
    }

    // Moves effectiveAt into the past, as if the scheduled time had come.
    private fun takeEffect(scheduled: Terms) {
        scheduled.effectiveAt = Instant.now().minusSeconds(1).truncatedTo(ChronoUnit.SECONDS)
        terms.saveAndFlush(scheduled)
    }

    init {
        extensions(SpringExtension())

        beforeTest {
            `when`(contentGenerator.publishContent(anyType(), anyString(), anyString()))
                .thenAnswer { TermsContentKeys.newPublished() }
            tx.executeWithoutResult {
                outbox.deleteAllInBatch()
                consents.deleteAllInBatch()
                terms.deleteAllInBatch()
            }
        }

        test("AT-001 before a scheduled version takes effect, the previous version stays current") {
            val past = Instant.now().minusSeconds(HOUR).truncatedTo(ChronoUnit.SECONDS)
            val future = Instant.now().plusSeconds(HOUR).truncatedTo(ChronoUnit.SECONDS)
            val service = publish(seed(TermsType.TERMS_OF_SERVICE, true, past), future)
            val marketing = publish(seed(TermsType.MARKETING_SNS_EVENTS, false, past), future)

            service.previous.status shouldBe TermsStatus.INACTIVE
            service.next.status shouldBe TermsStatus.ACTIVE
            listedUuids() shouldContainExactlyInAnyOrder
                listOf(service.previous.uuid.toString(), marketing.previous.uuid.toString())
            termsService.validateRequiredTermsAgreement(listOf(service.previous.uuid))
                .map { it.id } shouldBe listOf(service.previous.id)
            shouldThrow<InvalidTermsAgreementException> {
                termsService.validateRequiredTermsAgreement(listOf(service.next.uuid))
            }
            shouldThrow<MissingRequiredTermsAgreementException> {
                termsService.validateRequiredTermsAgreement(listOf(marketing.previous.uuid))
            }
            recordedTermsId(TermsType.MARKETING_SNS_EVENTS) shouldBe marketing.previous.id
        }

        test("AT-002 once the scheduled time passes, the new version is current without any job") {
            val past = Instant.now().minusSeconds(HOUR).truncatedTo(ChronoUnit.SECONDS)
            val future = Instant.now().plusSeconds(HOUR).truncatedTo(ChronoUnit.SECONDS)
            val service = publish(seed(TermsType.TERMS_OF_SERVICE, true, past), future)
            val marketing = publish(seed(TermsType.MARKETING_SNS_EVENTS, false, past), future)

            takeEffect(service.next)
            takeEffect(marketing.next)

            listedUuids() shouldContainExactlyInAnyOrder
                listOf(service.next.uuid.toString(), marketing.next.uuid.toString())
            termsService.validateRequiredTermsAgreement(listOf(service.next.uuid))
                .map { it.id } shouldBe listOf(service.next.id)
            shouldThrow<InvalidTermsAgreementException> {
                termsService.validateRequiredTermsAgreement(listOf(service.previous.uuid))
            }
            recordedTermsId(TermsType.MARKETING_SNS_EVENTS) shouldBe marketing.next.id
        }

        test("AT-001 on an equal effectiveAt the later-saved version is the only current one") {
            val same = Instant.now().minusSeconds(HOUR).truncatedTo(ChronoUnit.SECONDS)
            val serviceEarlier = seed(TermsType.TERMS_OF_SERVICE, true, same)
            val serviceLater = seed(TermsType.TERMS_OF_SERVICE, true, same)
            seed(TermsType.MARKETING_SNS_EVENTS, false, same)
            val marketingLater = seed(TermsType.MARKETING_SNS_EVENTS, false, same)

            listedUuids() shouldContainExactlyInAnyOrder
                listOf(serviceLater.uuid.toString(), marketingLater.uuid.toString())
            termsService.validateRequiredTermsAgreement(listOf(serviceLater.uuid))
                .map { it.id } shouldBe listOf(serviceLater.id)
            shouldThrow<InvalidTermsAgreementException> {
                termsService.validateRequiredTermsAgreement(listOf(serviceEarlier.uuid))
            }
            recordedTermsId(TermsType.MARKETING_SNS_EVENTS) shouldBe marketingLater.id
        }
    }

    // Mockito's any() returns null, which a Kotlin non-null parameter rejects; the elvis keeps the matcher.
    private fun anyType(): TermsType = any(TermsType::class.java) ?: TermsType.TERMS_OF_SERVICE

    private companion object {
        const val HOUR = 3600L
        const val NICKNAME_LENGTH = 10
        const val VERSION_LENGTH = 8
    }
}
