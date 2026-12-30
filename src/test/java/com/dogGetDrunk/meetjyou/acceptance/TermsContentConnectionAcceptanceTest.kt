package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsContentKeys
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.web.client.RestTemplateBuilder
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Instant
import java.util.UUID
import java.util.function.Supplier
import javax.sql.DataSource

/**
 * AC6..AC8: terms content download and upload PAR endpoints hold no transaction or pooled DB
 * connection during the OCI call, and reject invalid/missing/superseded terms without calling OCI.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class TermsContentConnectionAcceptanceTest : BehaviorSpec() {
    @LocalServerPort private var port: Int = 0
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var termsRepository: TermsRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private data class OciCall(val objectName: String, val transactionActive: Boolean, val activeConnections: Int)

    private val calls = mutableListOf<OciCall>()
    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }

    // Avoid Apache HttpClient 5's automatic retry on HTTP 503 so each call hits the server once.
    private val noRetryRest by lazy {
        val factory = SimpleClientHttpRequestFactory()
        TestRestTemplate(
            RestTemplateBuilder()
                .rootUri("http://localhost:$port")
                .requestFactory(Supplier { factory }),
        ).also {
            it.restTemplate.requestFactory = factory
            it.restTemplate.messageConverters = rest.restTemplate.messageConverters
            it.restTemplate.errorHandler = rest.restTemplate.errorHandler
        }
    }

    private fun stubPar() {
        Mockito.doAnswer { invocation ->
            val req = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            calls += OciCall(
                req.createPreauthenticatedRequestDetails.objectName,
                TransactionSynchronizationManager.isActualTransactionActive(),
                pool.hikariPoolMXBean.activeConnections,
            )
            val par = PreauthenticatedRequest.builder().accessUri("/p/${UUID.randomUUID()}").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
    }

    private fun saveTerms(type: TermsType, status: TermsStatus, effectiveAt: Instant): Terms =
        termsRepository.saveAndFlush(
            Terms(
                type = type,
                version = UUID.randomUUID().toString().take(VERSION_LENGTH),
                displayText = "terms",
                required = false,
                contentObjectKey = TermsContentKeys.newPublished(),
                contentHash = "hash-${UUID.randomUUID()}",
                status = status,
                effectiveAt = effectiveAt,
            ),
        )

    private fun saveAdmin(): User {
        val tag = UUID.randomUUID().toString().take(NICKNAME_LENGTH)
        return userRepository.saveAndFlush(User(null, tag, AuthProvider.KAKAO, tag, Role.ADMIN))
    }

    private fun ResponseEntity<String>.errorCode(): String =
        objectMapper.readValue(body, ErrorResponse::class.java).errorCode

    private fun withTerms(vararg rows: Terms, block: () -> Unit) {
        try {
            block()
        } finally {
            termsRepository.deleteAllById(rows.map { it.id })
        }
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            calls.clear()
            stubPar()
        }

        given("AC6 시행 중인 약관의 본문 다운로드 주소를 요청하면") {
            then("AC6 OCI 호출 동안 트랜잭션과 DB 연결이 0개이고 200과 주소를 반환한다") {
                val now = Instant.now()
                val current = saveTerms(TermsType.AGE_OVER_14, TermsStatus.ACTIVE, now.minusSeconds(ONE_HOUR_SECONDS))
                withTerms(current) {
                    val response = noRetryRest.getForEntity(
                        "/api/v1/terms/${current.uuid}/content-url",
                        String::class.java,
                    )
                    response.statusCode shouldBe HttpStatus.OK
                    objectMapper.readTree(response.body)["downloadUrl"].asText().shouldNotBeBlank()
                    calls shouldHaveSize 1
                    calls.first().transactionActive shouldBe false
                    calls.first().activeConnections shouldBe 0
                }
            }
        }

        given("AC7 관리자가 약관 본문 업로드 주소를 요청하면") {
            then("AC7 OCI 호출 동안 트랜잭션과 DB 연결이 0개이고 200과 업로드 PAR을 반환한다") {
                val admin = saveAdmin()
                val headers = HttpHeaders().apply {
                    setBearerAuth(jwtProvider.generateAccessToken(admin.uuid, admin.role))
                }
                val version = UUID.randomUUID().toString().take(VERSION_LENGTH)
                val response = noRetryRest.exchange(
                    "/api/v1/terms/content/par/upload?type=TERMS_OF_SERVICE&version=$version",
                    HttpMethod.POST,
                    HttpEntity<Unit>(headers),
                    String::class.java,
                )
                response.statusCode shouldBe HttpStatus.OK
                calls shouldHaveSize 1
                calls.first().transactionActive shouldBe false
                calls.first().activeConnections shouldBe 0
            }
        }

        given("AC8 본문 주소를 요청할 수 없는 약관 입력이면") {
            then("AC8 없는 약관은 404 TERMS_NOT_FOUND이고 저장소를 부르지 않는다") {
                val response = noRetryRest.getForEntity(
                    "/api/v1/terms/${UUID.randomUUID()}/content-url",
                    String::class.java,
                )
                response.statusCode shouldBe HttpStatus.NOT_FOUND
                response.errorCode() shouldBe ErrorCode.TERMS_NOT_FOUND.name
                calls.shouldBeEmpty()
            }

            then("AC8 이전 버전(볼 수 없는 약관)은 409 INACTIVE_TERMS_ACCESS이고 저장소를 부르지 않는다") {
                val now = Instant.now()
                val superseded = saveTerms(
                    TermsType.PRIVACY_COLLECTION_USE, TermsStatus.INACTIVE, now.minusSeconds(TWO_HOURS_SECONDS),
                )
                val current = saveTerms(
                    TermsType.PRIVACY_COLLECTION_USE, TermsStatus.ACTIVE, now.minusSeconds(ONE_HOUR_SECONDS),
                )
                withTerms(superseded, current) {
                    val response = noRetryRest.getForEntity(
                        "/api/v1/terms/${superseded.uuid}/content-url",
                        String::class.java,
                    )
                    response.statusCode shouldBe HttpStatus.CONFLICT
                    response.errorCode() shouldBe ErrorCode.INACTIVE_TERMS_ACCESS.name
                    calls.shouldBeEmpty()
                }
            }

            then("AC8 형식이 틀린 uuid는 400 INVALID_TERMS_UUID이고 저장소를 부르지 않는다") {
                val response = noRetryRest.getForEntity(
                    "/api/v1/terms/not-a-uuid/content-url",
                    String::class.java,
                )
                response.statusCode shouldBe HttpStatus.BAD_REQUEST
                response.errorCode() shouldBe ErrorCode.INVALID_TERMS_UUID.name
                calls.shouldBeEmpty()
            }
        }
    }

    private companion object {
        const val NICKNAME_LENGTH = 10
        const val VERSION_LENGTH = 8
        const val ONE_HOUR_SECONDS = 3_600L
        const val TWO_HOURS_SECONDS = 7_200L
    }
}
