package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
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
import io.kotest.matchers.string.shouldStartWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class HttpFrameworkErrorAcceptanceTest : BehaviorSpec() {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val httpClient: HttpClient = HttpClient.newHttpClient()
    private val createdUsers = mutableListOf<User>()

    init {
        extensions(SpringExtension())

        afterEach {
            createdUsers.forEach { userRepository.delete(it) }
            createdUsers.clear()
        }

        given("AC14 framework-rejected HTTP requests over real embedded Tomcat") {
            `when`("an authenticated request hits an unknown path") {
                then("it returns 404 NOT_FOUND with the full pre-upgrade ErrorResponse body") {
                    val response = send("GET", UNKNOWN_PATH, token = createActiveUserToken())
                    assertErrorResponse(response, ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.message)
                }
            }

            `when`("an authenticated request uses an unsupported HTTP method on an existing path") {
                then("it returns 405 METHOD_NOT_ALLOWED with the full pre-upgrade ErrorResponse body") {
                    val response = send("PATCH", POSTS_PATH, token = createActiveUserToken())
                    assertErrorResponse(
                        response,
                        ErrorCode.METHOD_NOT_ALLOWED,
                        HttpStatus.METHOD_NOT_ALLOWED.reasonPhrase,
                    )
                }
            }

            `when`("a public POST sends broken JSON") {
                then("it returns 400 INVALID_INPUT_VALUE with the full pre-upgrade ErrorResponse body") {
                    val response = send("POST", PUBLIC_LOGOUT_PATH, body = BROKEN_JSON, token = null)
                    assertErrorResponse(
                        response,
                        ErrorCode.INVALID_INPUT_VALUE,
                        HttpStatus.BAD_REQUEST.reasonPhrase,
                    )
                }
            }

            `when`("an authenticated request passes a malformed UUID in a path variable") {
                then("it returns 400 INVALID_INPUT_VALUE with the full pre-upgrade ErrorResponse body") {
                    val response = send("GET", MALFORMED_UUID_PATH, token = createActiveUserToken())
                    assertErrorResponse(
                        response,
                        ErrorCode.INVALID_INPUT_VALUE,
                        HttpStatus.BAD_REQUEST.reasonPhrase,
                    )
                }
            }

            `when`("an unauthenticated request hits a private path without a token") {
                then("it returns 401 MISSING_AUTHORIZATION_HEADER with the full pre-upgrade ErrorResponse body") {
                    val response = send("GET", POSTS_PATH, token = null)
                    assertErrorResponse(
                        response,
                        ErrorCode.MISSING_AUTHORIZATION_HEADER,
                        ErrorCode.MISSING_AUTHORIZATION_HEADER.message,
                    )
                }
            }
        }
    }

    private fun createActiveUserToken(): String {
        val suffix = UUID.randomUUID().toString().take(NICKNAME_SUFFIX_LENGTH)
        val user = userRepository.save(
            User(
                email = "ht-$suffix@example.com",
                nickname = "ht$suffix",
                authProvider = AuthProvider.KAKAO,
                externalId = "ext-ht-$suffix",
            ),
        )
        createdUsers.add(user)
        return jwtProvider.generateAccessToken(user.uuid, Role.USER)
    }

    private fun send(
        method: String,
        path: String,
        token: String?,
        body: String? = null,
    ): HttpResponse<String> {
        val builder = HttpRequest.newBuilder().uri(URI.create("http://localhost:$port$path"))
        if (token != null) builder.header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        if (body != null) {
            builder.header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            builder.method(method, HttpRequest.BodyPublishers.ofString(body))
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody())
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
    }

    private fun assertErrorResponse(
        response: HttpResponse<String>,
        errorCode: ErrorCode,
        expectedMessage: String,
    ) {
        response.statusCode() shouldBe errorCode.status.value()
        response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElse("") shouldStartWith
            MediaType.APPLICATION_JSON_VALUE
        val parsed = objectMapper.readValue(response.body(), Map::class.java)
        parsed["status"] shouldBe errorCode.status.value()
        parsed["errorCode"] shouldBe errorCode.name
        parsed["message"] shouldBe expectedMessage
        parsed.containsKey("values") shouldBe true
        parsed["values"] shouldBe emptyList<String?>()
    }

    private companion object {
        const val UNKNOWN_PATH = "/api/v1/nonexistent-ac14"
        const val POSTS_PATH = "/api/v1/posts"
        const val MALFORMED_UUID_PATH = "/api/v1/posts/not-a-uuid"
        const val PUBLIC_LOGOUT_PATH = "/api/v1/auth/logout"
        const val BROKEN_JSON = "{broken"
        const val NICKNAME_SUFFIX_LENGTH = 8
    }
}
