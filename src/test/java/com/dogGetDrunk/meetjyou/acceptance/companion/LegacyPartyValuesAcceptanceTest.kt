package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Old party values read from the post: the name slot is the post title (AC10), the times are the
 * post's and member count changes leave them alone (AC14), and old party sorts keep their order (AC16).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class LegacyPartyValuesAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val api by lazy { LegacyApi(context) }

    init {
        extensions(SpringExtension())

        given("AC10 옛 이름 변경(PATCH /parties/{uuid})") {
            then("AC10 20자는 모집글 제목과 옛 응답의 이름이 함께 바뀐다") { renameAtLimit() }
            then("AC10 21자와 빈 이름은 400이고 제목은 그대로다") { renameOverLimit() }
            then("AC10 숨은 모집글도 20자 이름 변경이 제목에 쓰인다") { renameHidden() }
        }
        given("AC14 옛 파티 응답의 시각") {
            then("AC14 createdAt과 lastEditedAt이 있고 모집글의 시각과 같다") { timesFromPost() }
            then("AC14 숨은 모집글도 옛 응답의 시각이 모집글 행의 시각이다") { hiddenTimesFromPost() }
            then("AC14 승인과 나가기는 인원 수만 바꾸고 수정 시각은 그대로다") { countChangesKeepEditTime() }
        }
        given("AC16 옛 정렬") {
            then("AC16 관리자 사용자별 목록은 sort 없이 생성 최신순이다") { defaultSortNewestFirst() }
            then("AC16 party.itinStart와 party.name 정렬이 사용자별, 내 파티, 작성자별, 관리자 전체에서 지금 순서다") {
                translatedSorts()
            }
            then("AC16 모집 상태 정렬은 오름차순에서 CLOSED가 OPEN보다 앞이다") { recruitmentStatusSort() }
            then("AC16 모르는 경로, 모집글 전용 속성, 멤버십 목록의 post 경로는 400이다") { unknownSorts() }
        }
    }

    private fun renameAtLimit() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party, title = ORIGINAL_TITLE)).path("uuid").asText()
        val name = "가".repeat(NAME_MAX)

        api.ok(api.patch(host, "/parties/$party", mapOf("name" to name))).path("name").asText() shouldBe name

        api.ok(api.get(host, "/posts/$post")).path("title").asText() shouldBe name
        api.ok(api.get(admin, "/parties/$party")).path("name").asText() shouldBe name
    }

    private fun renameOverLimit() {
        val host = api.user()
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party, title = ORIGINAL_TITLE)).path("uuid").asText()

        api.patch(host, "/parties/$party", mapOf("name" to "가".repeat(NAME_MAX + 1))).status shouldBe BAD_REQUEST
        api.patch(host, "/parties/$party", mapOf("name" to "")).status shouldBe BAD_REQUEST

        api.ok(api.get(host, "/posts/$post")).path("title").asText() shouldBe ORIGINAL_TITLE
    }

    private fun renameHidden() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val name = "나".repeat(NAME_MAX)

        api.ok(api.patch(host, "/parties/$party", mapOf("name" to name)))

        title(party) shouldBe name
        api.ok(api.get(admin, "/parties/$party")).path("name").asText() shouldBe name
    }

    private fun timesFromPost() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = api.createParty(host)
        created.has("createdAt") shouldBe true
        val party = api.uuidOf(created, "uuid")
        val post = api.ok(api.publish(host, party)).path("uuid").asText()

        val renamed = api.ok(api.patch(host, "/parties/$party", mapOf("name" to "바뀐이름")))

        renamed.has("createdAt") shouldBe true
        renamed.has("lastEditedAt") shouldBe true
        val shown = api.ok(api.get(admin, "/parties/$party"))
        val postView = api.ok(api.get(host, "/posts/$post"))
        api.instant(shown, "createdAt") shouldBe api.instant(postView, "createdAt")
        api.instant(shown, "lastEditedAt") shouldBe api.instant(postView, "lastEditedAt")
    }

    private fun hiddenTimesFromPost() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val shown = api.ok(api.get(admin, "/parties/$party"))

        val createdAt = api.epochOf(TIME_SQL.format("created_at"), party.toString())
        val lastEditedAt = api.epochOf(TIME_SQL.format("last_edited_at"), party.toString())

        api.sameInstant(createdAt, api.instant(shown, "createdAt")) shouldBe true
        api.sameInstant(lastEditedAt, api.instant(shown, "lastEditedAt")) shouldBe true
    }

    private fun countChangesKeepEditTime() {
        val host = api.user()
        val member = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        val before = api.ok(api.get(host, "/posts/$post"))
        val edited = api.instant(before, "lastEditedAt")
        api.ok(api.requestJoin(member, party))
        Thread.sleep(PAUSE_MILLIS)

        api.ok(api.approve(host, party, member))
        val approved = api.ok(api.get(host, "/posts/$post"))
        approved.path("joined").asInt() shouldBe before.path("joined").asInt() + 1
        api.instant(approved, "lastEditedAt") shouldBe edited
        api.instant(api.ok(api.get(admin, "/parties/$party")), "lastEditedAt") shouldBe edited

        Thread.sleep(PAUSE_MILLIS)
        api.ok(api.post(member, "/parties/$party/leave"))
        val left = api.ok(api.get(host, "/posts/$post"))
        left.path("joined").asInt() shouldBe before.path("joined").asInt()
        api.instant(left, "lastEditedAt") shouldBe edited
    }

    /** Three companions in creation order: start in 3, 1 and 2 days, names 다, 가, 나. */
    private fun threeCompanions(host: User, publish: Boolean): List<UUID> =
        DAYS_AHEAD.zip(NAMES).map { (days, name) ->
            Thread.sleep(PAUSE_MILLIS)
            val party = api.newCompanion(host, name = name, daysAhead = days)
            if (publish) api.ok(api.publish(host, party, title = name))
            party
        }

    private fun uuids(path: String, user: User, field: String): List<String> =
        api.texts(api.items(api.ok(api.get(user, path))), field)

    private fun defaultSortNewestFirst() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = threeCompanions(host, publish = false).map { it.toString() }

        uuids("/parties/user/${host.uuid}", admin, "uuid") shouldBe created.reversed()
    }

    private fun translatedSorts() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = threeCompanions(host, publish = true)
        val byStart = listOf(created[1], created[2], created[0]).map { it.toString() }

        uuids("/parties/user/${host.uuid}?sort=party.itinStart,asc", admin, "uuid") shouldBe byStart
        uuids("/users/me/parties?sort=party.itinStart,desc", host, "partyUuid") shouldBe byStart.reversed()
        uuids("/posts/author/${host.uuid}?sort=party.itinStart,asc", host, "partyUuid") shouldBe byStart
        uuids("/parties?sort=itinStart,asc&size=$BIG_PAGE", admin, "uuid").filter { it in byStart } shouldBe byStart
        uuids("/users/me/parties?sort=party.name,asc", host, "partyUuid") shouldBe byStart
    }

    private fun recruitmentStatusSort() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = threeCompanions(host, publish = true)
        val closed = created[1]
        val closedPost = api.postRow(closed)?.uuid ?: error("no post row for $closed")
        api.ok(api.patch(host, "/posts/$closedPost/status", mapOf("status" to "RECRUITMENT_COMPLETED")))

        val ascending = api.items(api.ok(api.get(admin, "/parties/user/${host.uuid}?sort=party.recruitmentStatus,asc")))
        api.texts(ascending, "recruitmentStatus") shouldBe listOf("CLOSED", "OPEN", "OPEN")
        ascending.first().path("uuid").asText() shouldBe closed.toString()
        val descending = api.items(api.ok(api.get(admin, "/parties/user/${host.uuid}?sort=party.recruitmentStatus,desc")))
        api.texts(descending, "recruitmentStatus") shouldBe listOf("OPEN", "OPEN", "CLOSED")
        val mine = created.map { it.toString() }
        val all = api.items(api.ok(api.get(admin, "/parties?sort=recruitmentStatus,asc&size=$BIG_PAGE")))
            .filter { it.path("uuid").asText() in mine }
        api.texts(all, "recruitmentStatus") shouldBe listOf("CLOSED", "OPEN", "OPEN")
    }

    private fun unknownSorts() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        api.newCompanion(host)

        listOf(
            api.get(admin, "/parties/user/${host.uuid}?sort=party.nope"),
            api.get(admin, "/parties?sort=nope"),
            api.get(admin, "/parties?sort=content"),
            api.get(host, "/posts/author/${host.uuid}?sort=party.nope"),
            api.get(host, "/users/me/parties?sort=post.itinStart"),
        ).forEach { api.shouldFail(it, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE") }
    }

    private fun title(party: UUID): String? = api.jdbc.queryForObject(
        "SELECT title FROM post WHERE legacy_party_uuid = ?", String::class.java, party.toString(),
    )

    private companion object {
        const val NAME_MAX = 20
        const val ORIGINAL_TITLE = "원래제목"
        const val PAUSE_MILLIS = 20L
        const val TIME_SQL = "SELECT EXTRACT(EPOCH FROM %s) FROM post WHERE legacy_party_uuid = ?"
        val BAD_REQUEST = HttpStatus.BAD_REQUEST.value()
        val DAYS_AHEAD = listOf(3L, 1L, 2L)
        val NAMES = listOf("다", "가", "나")
    }
}
