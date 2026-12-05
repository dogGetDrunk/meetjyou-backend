package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.support.EXTERNAL_CALL_H2_URL
import com.dogGetDrunk.meetjyou.support.ExternalCallTestConfig
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.requests.GetObjectRequest
import com.oracle.bmc.objectstorage.requests.PutObjectRequest
import com.oracle.bmc.objectstorage.responses.GetObjectResponse
import com.oracle.bmc.objectstorage.responses.PutObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

/**
 * Publishing reads the staged content from OCI and writes the published copy before touching the DB,
 * so neither OCI call may run inside a transaction or with a pooled connection held (open-in-view keeps
 * a connection from the first DB access to the end of the request). Every OCI call is recorded and the
 * exact operations are checked first, so a run that never reaches OCI cannot pass.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$EXTERNAL_CALL_H2_URL"],
)
@ActiveProfiles("test")
@Import(ExternalCallTestConfig::class)
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class TermsPublishConnectionIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var terms: TermsRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private data class OciCall(
        val operation: String,
        val objectName: String,
        val transactionActive: Boolean,
        val activeConnections: Int,
    )

    private val calls = mutableListOf<OciCall>()
    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }
    private val content = "<html>이용약관 본문</html>".toByteArray()

    private fun record(operation: String, objectName: String) {
        calls += OciCall(
            operation,
            objectName,
            TransactionSynchronizationManager.isActualTransactionActive(),
            pool.hikariPoolMXBean.activeConnections,
        )
    }

    private fun stubObjectStorage() {
        Mockito.doAnswer { invocation ->
            record(GET, invocation.getArgument<GetObjectRequest>(0).objectName)
            GetObjectResponse.builder().inputStream(ByteArrayInputStream(content)).build()
        }.`when`(objectStorage).getObject(ArgumentMatchers.any())
        Mockito.doAnswer { invocation ->
            record(PUT, invocation.getArgument<PutObjectRequest>(0).objectName)
            PutObjectResponse.builder().build()
        }.`when`(objectStorage).putObject(ArgumentMatchers.any())
    }

    private fun admin(): User {
        val key = UUID.randomUUID().toString()
        return users.saveAndFlush(User(null, key.take(NICKNAME_LENGTH), AuthProvider.KAKAO, key, Role.ADMIN))
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            calls.clear()
            stubObjectStorage()
        }

        given("같은 타입의 활성 약관이 있을 때") {
            `when`("관리자가 새 버전을 게시하면") {
                then("OCI 읽기와 저장이 트랜잭션과 커넥션 없이 실행되고, 새 약관이 게시 경로를 가리킨다") {
                    val type = TermsType.MARKETING_EMAIL_EVENTS
                    val version = UUID.randomUUID().toString().take(VERSION_LENGTH)
                    terms.saveAndFlush(
                        Terms(
                            type, "prev-$version", "이메일 마케팅", false, "legacy", "hash",
                            TermsStatus.ACTIVE, Instant.now(),
                        ),
                    )
                    val actor = admin()

                    val response = rest.postForEntity(
                        "/api/v1/terms",
                        HttpEntity(
                            mapOf(
                                "type" to type.name,
                                "version" to version,
                                "displayText" to "이메일 마케팅",
                                "required" to false,
                                "contentHash" to sha256Hex(content),
                            ),
                            HttpHeaders().apply {
                                contentType = MediaType.APPLICATION_JSON
                                setBearerAuth(jwt.generateAccessToken(actor.uuid, actor.role))
                            },
                        ),
                        String::class.java,
                    )

                    response.statusCode shouldBe HttpStatus.OK
                    calls.map { it.operation } shouldContainExactly listOf(GET, PUT)
                    calls[0].objectName shouldBe TermsContentKeys.staging(type, version)
                    calls[1].objectName shouldStartWith TermsContentKeys.PUBLISHED_ROOT
                    calls.forEach {
                        it.transactionActive shouldBe false
                        it.activeConnections shouldBe 0
                    }
                    val active = terms.findByTypeAndStatus(type, TermsStatus.ACTIVE)
                    active?.version shouldBe version
                    active?.contentObjectKey shouldBe calls[1].objectName
                }
            }
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        private const val GET = "GET"
        private const val PUT = "PUT"
        private const val NICKNAME_LENGTH = 10
        private const val VERSION_LENGTH = 8
    }
}
