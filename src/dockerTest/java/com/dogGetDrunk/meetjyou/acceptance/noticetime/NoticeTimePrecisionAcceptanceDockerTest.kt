package com.dogGetDrunk.meetjyou.acceptance.noticetime

import com.dogGetDrunk.meetjyou.MeetjyouApplication
import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The notice's modification time on a Flyway-migrated MySQL (AC9). The app compares the time it got from
 * saving with the one it reads later, so both must match to the last digit; H2 builds its columns from the
 * entities and cannot show what the migrated column keeps.
 */
@SpringBootTest(
    classes = [MeetjyouApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@MockBean(FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class)
class NoticeTimePrecisionAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var mapper: ObjectMapper

    private data class Scene(val host: User, val post: String, val room: String)

    init {
        extensions(SpringExtension())

        given("AC9 MySQL에 저장한 공지") {
            then("AC9 저장 응답, 공지 조회, 메시지 내역의 시각이 소수 초까지 같다") { sameToTheLastDigit() }
            then("AC9 시각에 마이크로초보다 작은 자리가 없다") { noDigitBelowMicros() }
            then("AC9 같은 내용을 다시 저장한 응답도 처음 시각과 소수 초까지 같다") { sameAfterSavingAgain() }
        }
    }

    private fun sameToTheLastDigit() {
        val scene = scene()
        // Several saves: a column that drops digits could match once by chance.
        repeat(ROUNDS) { round ->
            val saved = save(scene, "공지 $round")

            withClue("round $round") {
                timeIn(call(scene.host, HttpMethod.GET, noticePath(scene))) shouldBe saved
                timeIn(call(scene.host, HttpMethod.GET, "/chat/rooms/${scene.room}/messages")) shouldBe saved
            }
        }
    }

    private fun noDigitBelowMicros() {
        val scene = scene()
        repeat(ROUNDS) { round ->
            val saved = Instant.parse(save(scene, "공지 $round"))

            saved shouldBe saved.truncatedTo(ChronoUnit.MICROS)
        }
    }

    private fun sameAfterSavingAgain() {
        val scene = scene()
        val saved = save(scene, "집합은 10시")

        save(scene, "집합은 10시") shouldBe saved

        timeIn(call(scene.host, HttpMethod.GET, noticePath(scene))) shouldBe saved
    }

    private fun noticePath(scene: Scene): String = "/posts/${scene.post}/plan/notice"

    private fun save(scene: Scene, content: String): String =
        timeIn(call(scene.host, HttpMethod.PUT, noticePath(scene), mapOf("content" to content)))

    /** The time exactly as the app receives it. */
    private fun timeIn(answer: JsonNode): String =
        answer.path("noticeUpdatedAt").textValue() ?: error("no modification time in $answer")

    private fun scene(): Scene {
        val tag = UUID.randomUUID().toString().replace("-", "").take(NICKNAME_LENGTH)
        val host = users.save(User(null, tag, AuthProvider.KAKAO, tag))
        val start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val trip = mapOf(
            "itinStart" to start.toString(), "itinFinish" to start.plus(2, ChronoUnit.DAYS).toString(),
            "location" to "Seoul",
        )
        val planBody = trip + PLAN_FIELDS
        val plan = call(host, HttpMethod.POST, "/plans", planBody).path("uuid").asText()
        val partyBody = trip + mapOf("name" to "초안", "capacity" to CAPACITY, "planUuid" to plan)
        val party = call(host, HttpMethod.POST, "/parties", partyBody).path("uuid").asText()
        val post = call(host, HttpMethod.POST, "/posts", POST_FIELDS + ("partyUuid" to party)).path("uuid").asText()
        val room = call(host, HttpMethod.GET, "/chat/rooms").path("rooms").single().path("roomUuid").asText()
        return Scene(host, post, room)
    }

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null): JsonNode {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        val response = rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
        withClue("$method $path: ${response.statusCode} ${response.body}") {
            response.statusCode.is2xxSuccessful shouldBe true
        }
        return mapper.readTree(response.body.orEmpty())
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val ROUNDS = 5
        private const val CAPACITY = 4
        private const val NICKNAME_LENGTH = 10
        private val PLAN_FIELDS = mapOf(
            "title" to "계획", "centerLat" to 37.5, "centerLng" to 127.0, "memo" to null,
            "markers" to emptyList<Any>(),
        )
        private val POST_FIELDS = mapOf<String, Any>("title" to "제주 한 바퀴", "content" to "본문", "isInstant" to false)

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
        }
    }
}
