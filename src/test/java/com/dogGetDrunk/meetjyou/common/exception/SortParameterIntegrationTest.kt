package com.dogGetDrunk.meetjyou.common.exception

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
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
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * An unknown `sort` property on a paged endpoint answers 400 instead of the 500 catch-all, through the
 * real query: JPQL @Query (Hibernate rejects the appended path) and derived queries
 * (PropertyReferenceException) fail differently, so each kind has its own case.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class SortParameterIntegrationTest : BehaviorSpec() {

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var userRepository: UserRepository

    @Value("\${local.server.port}")
    private var port: Int = 0

    private fun get(path: String): ResponseEntity<String> {
        val suffix = UUID.randomUUID().toString().take(UNIQUE_SUFFIX_LENGTH)
        val user = userRepository.save(
            User(
                email = null,
                nickname = "sort$suffix",
                authProvider = AuthProvider.KAKAO,
                externalId = "sort-$suffix",
            ),
        )
        val headers = HttpHeaders().apply { setBearerAuth(jwtProvider.generateAccessToken(user.uuid, Role.USER)) }
        return restTemplate.exchange(
            "http://localhost:$port/api/v1$path", HttpMethod.GET, HttpEntity<Void>(headers), String::class.java,
        )
    }

    private fun errorCodeOf(response: ResponseEntity<String>): String? =
        objectMapper.readTree(response.body).get("errorCode")?.asText()

    init {
        extensions(SpringExtension())

        mapOf(
            "JPQL @Query 목록(GET /posts), 없는 필드" to "/posts?sort=nope,desc",
            "JPQL @Query 목록(GET /posts), 연관 엔티티의 없는 필드" to "/posts?sort=party.nope",
            "메서드 이름 쿼리 목록(GET /notices), 없는 필드" to "/notices?sort=nope",
        ).forEach { (case, path) ->
            given("$case 로 정렬을 요청하면") {
                `when`("목록을 조회할 때") {
                    then("500이 아니라 400 INVALID_INPUT_VALUE를 받는다") {
                        val response = get(path)

                        response.statusCode.value() shouldBe BAD_REQUEST
                        errorCodeOf(response) shouldBe ErrorCode.INVALID_INPUT_VALUE.name
                    }
                }
            }
        }

        listOf("/posts", "/posts?sort=createdAt,desc", "/notices", "/notices?sort=createdAt").forEach { path ->
            given("기본 정렬이나 있는 필드로 $path 를 조회하면") {
                `when`("목록을 조회할 때") {
                    then("200을 받는다") {
                        get(path).statusCode.value() shouldBe OK
                    }
                }
            }
        }
    }

    private companion object {
        const val UNIQUE_SUFFIX_LENGTH = 8
        const val OK = 200
        const val BAD_REQUEST = 400
    }
}
