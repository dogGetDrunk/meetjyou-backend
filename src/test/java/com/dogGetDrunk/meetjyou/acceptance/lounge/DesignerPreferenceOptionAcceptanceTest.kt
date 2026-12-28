package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Listing
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.support.GoogleIdTokenStubs
import com.fasterxml.jackson.databind.JsonNode
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * The seven designer preference values (six personalities and NOT_DRINK) on sign-up, profile update,
 * post create, and post update (AC1, AC2), plus the max-3 personality limit on all write paths (AC5).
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
class DesignerPreferenceOptionAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }
    private val api get() = lounge.api
    private val addresses = AtomicInteger()

    init {
        extensions(SpringExtension())

        given("AC1 새 선호 값으로 가입") {
            then("AC1 새 성격 1개와 NOT_DRINK로 가입하면 프로필에 그대로 읽힌다") {
                signUpSaves(listOf("ACTIVE"), listOf(NOT_DRINK))
            }
            then("AC1 첫 번째 성격 3개와 NOT_DRINK로 가입하면 프로필에 그대로 읽힌다") {
                signUpSaves(FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC1 두 번째 성격 3개와 NOT_DRINK로 가입하면 프로필에 그대로 읽힌다") {
                signUpSaves(SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC1 기존 값과 새 값을 섞어 가입하면 프로필에 그대로 읽힌다") {
                signUpSaves(listOf("SOCIAL", "ACTIVE", "ORGANIZED"), listOf("NOT_SMOKE", NOT_DRINK))
            }
        }
        given("AC1 새 선호 값으로 프로필 수정") {
            then("AC1 두 묶음의 성격 3개씩과 NOT_DRINK로 바꾸고 옛 값으로 되돌리면 응답과 조회에 반영된다") {
                updateProfileBatches()
            }
            then("AC1 기존 값과 새 값을 섞어 프로필을 수정하면 응답과 조회에 그대로 읽힌다") { updateProfileMixed() }
        }
        given("AC2 새 선호 값으로 모집글 작성과 수정") {
            then("AC2 첫 번째 성격 3개와 NOT_DRINK로 쓴 글이 응답, 상세, 목록에 그대로 읽힌다") {
                createPostSaves(FIRST_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC2 두 번째 성격 3개와 NOT_DRINK로 쓴 글이 응답, 상세, 목록에 그대로 읽힌다") {
                createPostSaves(SECOND_NEW_PERSONALITIES, listOf(NOT_DRINK))
            }
            then("AC2 기존 값과 새 값을 섞어 쓴 글이 응답, 상세, 목록에 그대로 읽힌다") {
                createPostSaves(listOf("SOCIAL", "ACTIVE", "ORGANIZED"), listOf("NOT_SMOKE", NOT_DRINK))
            }
            then("AC2 글을 두 묶음의 성격 3개씩과 NOT_DRINK로 고치고 옛 값으로 되돌리면 응답, 상세, 목록에 반영된다") {
                updatePostBatches()
            }
        }
        given("AC5 새 값을 섞은 성격 4개 쓰기") {
            then("AC5 섞은 4개로 가입은 성격 개수 검증 400이고 회원이 생기지 않는다") {
                signUpRejectsFour(listOf("SOCIAL", "ACTIVE", "HUMOROUS", "SERIOUS"))
            }
            then("AC5 새 값만 4개로 가입은 성격 개수 검증 400이고 회원이 생기지 않는다") {
                signUpRejectsFour(ALL_NEW_FOUR)
            }
            then("AC5 프로필 수정은 성격 개수 검증 400이고 기존 닉네임, 성격, 기타 값이 남는다") { updateProfileRejectsFour() }
            then("AC5 모집글 작성은 성격 개수 검증 400이고 DB와 목록에 글이 생기지 않는다") { createPostRejectsFour() }
            then("AC5 모집글 수정은 성격 개수 검증 400이고 기존 제목, 내용, 성격, 기타 값이 남는다") { updatePostRejectsFour() }
        }
    }

    private fun profileBody(
        personalities: List<String>,
        etc: List<String>,
        nickname: String = lounge.tag(),
    ): Map<String, Any?> = mapOf(
        "nickname" to nickname, "bio" to null, "gender" to "F", "age" to "TWENTY",
        "personalities" to personalities, "travelStyles" to listOf("FOOD"),
        "diet" to listOf("VEGAN"), "etc" to etc,
    )

    private fun profile(token: String): JsonNode =
        api.ok(lounge.reply(lounge.send(HttpMethod.GET, "/users/me/profile", token)))

    private fun updateProfile(token: String, personalities: List<String>, etc: List<String>): Reply =
        lounge.reply(lounge.send(HttpMethod.PUT, "/users/me", token, profileBody(personalities, etc)))

    private fun values(node: JsonNode, field: String): List<String> = node.path(field).map { it.asText() }

    private fun assertSpec(node: JsonNode, personalities: List<String>, etc: List<String>) {
        values(node, "personalities") shouldContainExactlyInAnyOrder personalities
        values(node, "etc") shouldContainExactlyInAnyOrder etc
    }

    /** Fails if a 400 comes from JSON deserialization (empty values) instead of personalities validation. */
    private fun assertPersonalitiesLimitRejected(reply: Reply) {
        withClue("HTTP ${reply.status} ${reply.body}") {
            reply.status shouldBe HttpStatus.BAD_REQUEST.value()
            reply.errorCode shouldBe "INVALID_INPUT_VALUE"
            reply.json.path("values").map { it.asText() }.any { "personalities" in it } shouldBe true
        }
    }

    private fun register(
        personalities: List<String>,
        etc: List<String>,
        nickname: String = lounge.tag(),
    ): Reply {
        val address = mapOf("X-Forwarded-For" to "10.65.0.${addresses.incrementAndGet()}")
        val issued = lounge.send(HttpMethod.POST, "/auth/nonce", null, null, address)
        val cookie = issued.headers[HttpHeaders.SET_COOKIE].orEmpty()
            .first { it.startsWith("JSESSIONID") }.substringBefore(";")
        val nonce = lounge.reply(issued).json.path("nonce").asText()
        val subject = "designer-pref-${UUID.randomUUID()}"
        val verifier = context.getBean(GoogleIdTokenVerifier::class.java)
        val idToken = GoogleIdTokenStubs.acceptAs(verifier, subject, "$subject@gmail.com", nonce)
        val body = profileBody(personalities, etc, nickname) + mapOf(
            "authProvider" to "GOOGLE", "idToken" to idToken, "agreedTermsUuids" to emptyList<String>(),
        )
        val headers = address + (HttpHeaders.COOKIE to cookie)
        return lounge.reply(lounge.send(HttpMethod.POST, "/auth/registration", null, body, headers))
    }

    private fun signUpSaves(personalities: List<String>, etc: List<String>) {
        val token = api.ok(register(personalities, etc)).path("accessToken").asText()
        assertSpec(profile(token), personalities, etc)
    }

    private fun updateProfileBatches() {
        val token = api.token(api.profiledUser())
        val steps = listOf(
            FIRST_NEW_PERSONALITIES to listOf(NOT_DRINK),
            SECOND_NEW_PERSONALITIES to listOf(NOT_DRINK),
            listOf("SOCIAL") to listOf("DRINK"),
        )
        steps.forEach { (personalities, etc) ->
            assertSpec(api.ok(updateProfile(token, personalities, etc)), personalities, etc)
            assertSpec(profile(token), personalities, etc)
        }
    }

    private fun updateProfileMixed() {
        val token = api.token(api.profiledUser())
        val personalities = listOf("CAREFUL", "HUMOROUS", "SPONTANEOUS")
        val etc = listOf("SMOKE", NOT_DRINK)

        assertSpec(api.ok(updateProfile(token, personalities, etc)), personalities, etc)
        assertSpec(profile(token), personalities, etc)
    }

    private fun createPostBody(tag: String, personalities: List<String>, etc: List<String>): Map<String, Any?> {
        val start = api.startOf(Lounge.DEFAULT_DAYS_AHEAD)
        return mapOf(
            "title" to "동행 구함", "content" to tag, "isInstant" to false,
            "companionSpec" to mapOf("personalities" to personalities, "etc" to etc),
            "companion" to mapOf(
                "capacity" to CAPACITY, "itinStart" to start.toString(),
                "itinFinish" to start.plusSeconds(TRIP_SECONDS).toString(),
                "location" to "바다", "regionCode" to null,
            ),
        )
    }

    private fun createPostSaves(personalities: List<String>, etc: List<String>) {
        val tag = lounge.tag()
        val host = api.user()
        val created = api.ok(api.post(host, "/posts", createPostBody(tag, personalities, etc)))
        val detail = api.ok(api.get(host, "/posts/${created.path("uuid").asText()}"))
        val listed = api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).single()

        listOf(created, detail, listed).forEach { post ->
            assertSpec(post.path("companionSpec"), personalities, etc)
        }
    }

    private fun postUpdateBody(
        tag: String,
        personalities: List<String>,
        etc: List<String>,
    ): Map<String, Any?> = mapOf(
        "title" to "고친 글", "content" to tag, "isInstant" to false, "isPlanPublic" to null,
        "companionSpec" to mapOf("personalities" to personalities, "etc" to etc),
    )

    private fun assertPostSpecEverywhere(
        updated: JsonNode,
        listing: Listing,
        tag: String,
        personalities: List<String>,
        etc: List<String>,
    ) {
        val detail = api.ok(api.get(listing.host, "/posts/${listing.uuid}"))
        val listed = api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).single()
        listOf(updated, detail, listed).forEach { post ->
            assertSpec(post.path("companionSpec"), personalities, etc)
        }
    }

    private fun updatePostBatches() {
        val tag = lounge.tag()
        val initial = mapOf("personalities" to listOf("SOCIAL"), "etc" to listOf("SMOKE"))
        val listing = lounge.write(Draft(content = tag, wants = initial))

        val steps = listOf(
            FIRST_NEW_PERSONALITIES to listOf(NOT_DRINK),
            SECOND_NEW_PERSONALITIES to listOf(NOT_DRINK),
            listOf("SOCIAL") to listOf("DRINK"),
        )
        steps.forEach { (personalities, etc) ->
            val updated = api.ok(
                api.put(
                    listing.host,
                    "/posts/${listing.uuid}",
                    postUpdateBody(tag, personalities, etc),
                ),
            )
            assertPostSpecEverywhere(updated, listing, tag, personalities, etc)
        }
    }

    private fun signUpRejectsFour(four: List<String>) {
        val nickname = lounge.tag()

        assertPersonalitiesLimitRejected(register(four, listOf(NOT_DRINK), nickname))
        api.count("SELECT COUNT(*) FROM user WHERE nickname = ?", nickname) shouldBe 0L
    }

    private fun updateProfileRejectsFour() {
        val token = api.token(api.profiledUser())
        val before = profile(token)
        val beforeNickname = before.path("nickname").asText()
        val beforePersonalities = values(before, "personalities")
        val beforeEtc = values(before, "etc")
        val four = listOf("SOCIAL", "ACTIVE", "INDEPENDENT", "ORGANIZED")

        assertPersonalitiesLimitRejected(updateProfile(token, four, listOf(NOT_DRINK)))
        val after = profile(token)
        after.path("nickname").asText() shouldBe beforeNickname
        assertSpec(after, beforePersonalities, beforeEtc)
    }

    private fun createPostRejectsFour() {
        val tag = lounge.tag()
        val host = api.user()
        val four = listOf("ACTIVE", "HUMOROUS", "SPONTANEOUS", "SOCIAL")

        assertPersonalitiesLimitRejected(api.post(host, "/posts", createPostBody(tag, four, listOf(NOT_DRINK))))
        api.count("SELECT COUNT(*) FROM post WHERE content = ?", tag) shouldBe 0L
        api.items(lounge.page(listOf("keyword" to tag), FIRST_PAGE, PAGE_SIZE)).shouldBeEmpty()
    }

    private fun updatePostRejectsFour() {
        val tag = lounge.tag()
        val initial = mapOf("personalities" to listOf("SOCIAL"), "etc" to listOf("SMOKE"))
        val listing = lounge.write(Draft(title = "원래 글", content = tag, wants = initial))
        val four = listOf("SERIOUS", "INDEPENDENT", "ORGANIZED", "SPONTANEOUS")

        val reply = api.put(listing.host, "/posts/${listing.uuid}", postUpdateBody(tag, four, listOf(NOT_DRINK)))

        assertPersonalitiesLimitRejected(reply)
        val detail = lounge.detail(listing)
        detail.path("title").asText() shouldBe "원래 글"
        detail.path("content").asText() shouldBe tag
        assertSpec(detail.path("companionSpec"), listOf("SOCIAL"), listOf("SMOKE"))
    }

    companion object {
        private const val NOT_DRINK = "NOT_DRINK"
        private const val FIRST_PAGE = 0
        private const val PAGE_SIZE = 10
        private const val CAPACITY = 4
        private const val TRIP_SECONDS = 172_800L
        private val FIRST_NEW_PERSONALITIES = listOf("ACTIVE", "HUMOROUS", "SERIOUS")
        private val SECOND_NEW_PERSONALITIES = listOf("INDEPENDENT", "ORGANIZED", "SPONTANEOUS")
        private val ALL_NEW_FOUR = listOf("ACTIVE", "HUMOROUS", "SERIOUS", "INDEPENDENT")
    }
}
