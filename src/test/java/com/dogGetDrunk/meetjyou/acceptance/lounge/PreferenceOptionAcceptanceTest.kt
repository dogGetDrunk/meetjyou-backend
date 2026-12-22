package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.NOT_SMOKE
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.OTHER_DIET
import com.dogGetDrunk.meetjyou.support.GoogleIdTokenStubs
import com.fasterxml.jackson.databind.JsonNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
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
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.test.context.ActiveProfiles
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * The new values, diet "기타" and etc "비흡연자", are saved and read back through sign-up, profile update and
 * a post's companion spec (AC7), also next to "흡연" (AC22).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class PreferenceOptionAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }
    private val api get() = lounge.api
    private val addresses = AtomicInteger()

    init {
        extensions(SpringExtension())

        given("AC7 가입") {
            then("AC7 새 값으로 가입하면 내 프로필에서 그대로 읽힌다") { signUp() }
        }
        given("AC7 프로필 수정") {
            then("AC7 새 값으로 바꾸면 그대로 읽히고, 옛 값으로 되돌리면 새 값이 없어진다") { updateProfile() }
            then("AC7 옛 값과 새 값을 함께 저장할 수 있다") { mixedProfile() }
        }
        given("AC7 모집글 동행자 조건") {
            then("AC7 새 값으로 쓴 글이 상세와 목록에서 그대로 읽힌다") { createPost() }
            then("AC7 글을 새 값으로 고치면 그대로 읽힌다") { updatePost() }
        }
        given("AC22 '흡연'과 '비흡연자'를 함께 저장") {
            then("AC22 프로필에 막지 않고 저장된다") { bothOnProfile() }
        }
    }

    private fun profileBody(diet: List<String>, etc: List<String>): Map<String, Any?> = mapOf(
        "nickname" to lounge.tag(), "bio" to null, "gender" to "F", "age" to "TWENTY",
        "personalities" to listOf("SOCIAL"), "travelStyles" to listOf("FOOD"), "diet" to diet, "etc" to etc,
    )

    private fun profile(token: String): JsonNode =
        api.ok(lounge.reply(lounge.send(HttpMethod.GET, "/users/me/profile", token)))

    private fun update(token: String, diet: List<String>, etc: List<String>) {
        api.ok(lounge.reply(lounge.send(HttpMethod.PUT, "/users/me", token, profileBody(diet, etc))))
    }

    private fun values(node: JsonNode, field: String): List<String> = node.path(field).map { it.asText() }

    /** Signs up with Google, whose token check is the only mocked step, and returns the access token. */
    private fun register(diet: List<String>, etc: List<String>): String {
        // Auth routes are limited per address, so every sign-up comes from its own.
        val address = mapOf("X-Forwarded-For" to "10.64.0.${addresses.incrementAndGet()}")
        val issued = lounge.send(HttpMethod.POST, "/auth/nonce", null, null, address)
        val cookie = issued.headers[HttpHeaders.SET_COOKIE].orEmpty()
            .first { it.startsWith("JSESSIONID") }.substringBefore(";")
        val nonce = lounge.reply(issued).json.path("nonce").asText()
        val subject = "lounge-${UUID.randomUUID()}"
        val verifier = context.getBean(GoogleIdTokenVerifier::class.java)
        val idToken = GoogleIdTokenStubs.acceptAs(verifier, subject, "$subject@gmail.com", nonce)
        val body = profileBody(diet, etc) + mapOf(
            "authProvider" to "GOOGLE", "idToken" to idToken, "agreedTermsUuids" to emptyList<String>(),
        )
        val headers = address + (HttpHeaders.COOKIE to cookie)
        val joined = lounge.reply(lounge.send(HttpMethod.POST, "/auth/registration", null, body, headers))
        return api.ok(joined).path("accessToken").asText()
    }

    private fun signUp() {
        val saved = profile(register(listOf(OTHER_DIET), listOf(NOT_SMOKE)))

        values(saved, "diet") shouldBe listOf(OTHER_DIET)
        values(saved, "etc") shouldBe listOf(NOT_SMOKE)
    }

    private fun updateProfile() {
        val token = api.token(api.profiledUser())

        update(token, listOf(OTHER_DIET), listOf(NOT_SMOKE))
        values(profile(token), "diet") shouldBe listOf(OTHER_DIET)
        values(profile(token), "etc") shouldBe listOf(NOT_SMOKE)

        update(token, listOf("VEGAN"), listOf("DRINK"))
        values(profile(token), "diet") shouldBe listOf("VEGAN")
        values(profile(token), "etc") shouldBe listOf("DRINK")
    }

    private fun mixedProfile() {
        val token = api.token(api.profiledUser())

        update(token, listOf("VEGAN", OTHER_DIET), listOf("DRINK", NOT_SMOKE))

        values(profile(token), "diet") shouldContainExactlyInAnyOrder listOf("VEGAN", OTHER_DIET)
        values(profile(token), "etc") shouldContainExactlyInAnyOrder listOf("DRINK", NOT_SMOKE)
    }

    private fun createPost() {
        val tag = lounge.tag()
        val wants = mapOf("diet" to listOf(OTHER_DIET), "etc" to listOf(NOT_SMOKE))
        val listing = lounge.write(Draft(content = tag, wants = wants))

        val listed = api.items(lounge.page(listOf("keyword" to tag), 0, 10)).single()

        listOf(lounge.detail(listing), listed).forEach { post ->
            values(post.path("companionSpec"), "diet") shouldBe listOf(OTHER_DIET)
            values(post.path("companionSpec"), "etc") shouldBe listOf(NOT_SMOKE)
        }
    }

    private fun updatePost() {
        val listing = lounge.write(Draft(wants = mapOf("diet" to listOf("VEGAN"), "etc" to listOf("SMOKE"))))
        val body = mapOf(
            "title" to "고친 글", "content" to "고친 내용", "isInstant" to false, "isPlanPublic" to null,
            "companionSpec" to mapOf("diet" to listOf(OTHER_DIET), "etc" to listOf(NOT_SMOKE)),
        )

        api.ok(api.put(listing.host, "/posts/${listing.uuid}", body))

        val spec = lounge.detail(listing).path("companionSpec")
        values(spec, "diet") shouldBe listOf(OTHER_DIET)
        values(spec, "etc") shouldBe listOf(NOT_SMOKE)
    }

    private fun bothOnProfile() {
        val token = api.token(api.profiledUser())

        update(token, emptyList(), listOf("SMOKE", NOT_SMOKE))

        values(profile(token), "etc") shouldContainExactlyInAnyOrder listOf("SMOKE", NOT_SMOKE)
    }
}
