package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.util.Collections
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * Hidden posts through the old routes: deleting a post hides it (AC9), republishing restarts it (AC9,
 * AC15), applications of a hidden post carry no post uuid (AC12) and a deleted plan-public post no
 * longer opens the plan to outsiders (AC13).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class HiddenPostAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private val api by lazy { LegacyApi(context) }
    private val deleted: MutableList<String> = Collections.synchronizedList(mutableListOf())

    private fun recordDeletes() {
        Mockito.doAnswer { invocation ->
            deleted += invocation.getArgument<DeleteObjectRequest>(0).objectName
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            deleted.clear()
            recordDeletes()
        }

        given("AC9 옛 DELETE /posts/{uuid}") {
            then("AC9 옛 uuid는 모든 모집글 경로에서 404이고 목록에서 빠지며 멤버와 채팅은 남고 조건, 조회 기록, 이미지가 정리된다") {
                hideKeepsCompanion()
            }
            then("AC9 다시 붙이면 새 uuid, 모집 중, 조회수 0, 작성자는 요청자, 계획서 공개는 요청값이다") { republish() }
        }
        given("AC12 숨은 모집글에 달린 신청") {
            then("AC12 대기 목록, 내 신청 목록, 받은 신청, 보낸 신청의 postUuid가 null이다") { applicationsOfHiddenPost() }
        }
        given("AC13 계획서를 공개한 모집글을 지운 뒤") {
            then("AC13 비멤버의 계획서 조회는 403이고 멤버는 계속 본다") { deletedPostClosesPlan() }
        }
        given("AC15 모집 상태와 신청은 모집글 상태를 따른다") {
            then("AC15 모집 중은 OPEN이고 신청되며 모집 완료는 CLOSED이고 PARTY_RECRUITMENT_CLOSED") { statusFollowsPost() }
            then("AC15 마감한 모집글을 지우고 다시 붙이면 OPEN이고 신청된다") { reopenAfterRepublish() }
        }
    }

    private suspend fun hideKeepsCompanion() {
        val host = api.user()
        val member = api.user()
        val party = api.newCompanion(host)
        api.join(host, party, member)
        val old = api.ok(api.publish(host, party)).path("uuid").asText()
        api.ok(api.get(api.user(), "/posts/$old"))
        val postId = api.postRow(party)?.id ?: error("no post row for $party")
        api.count(COMP_SQL, postId) shouldBeGreaterThan 0L
        api.count(VIEW_LOG_SQL, postId) shouldBeGreaterThan 0L
        val totalBefore = api.total(api.ok(api.get(host, "/posts?size=$BIG_PAGE")))

        api.ok(api.delete(host, "/posts/$old"))

        oldUuidStatuses(host, old).forEach { it shouldBe HttpStatus.NOT_FOUND.value() }
        val all = api.ok(api.get(host, "/posts?size=$BIG_PAGE"))
        api.total(all) shouldBe totalBefore - 1
        api.texts(api.items(all), "partyUuid") shouldNotContain party.toString()
        hiddenRowIsWiped(party, old)
        val members = api.texts(api.ok(api.get(member, "/parties/$party/members")).toList(), "userUuid")
        members shouldContainAll listOf(host, member).map { it.uuid.toString() }
        val rooms = api.ok(api.get(member, "/chat/rooms")).path("rooms").toList()
        api.texts(rooms, "partyUuid") shouldContain party.toString()
        eventually(EVENT_WAIT) { deleted.toList() shouldContainAll postImages(old) }
    }

    private fun oldUuidStatuses(host: User, old: String): List<Int> = listOf(
        api.get(host, "/posts/$old"),
        api.put(host, "/posts/$old", api.editBody()),
        api.patch(host, "/posts/$old/status", mapOf("status" to CLOSED)),
        api.delete(host, "/posts/$old"),
        api.post(host, "/posts/$old/img/par/upload"),
        api.delete(host, "/posts/$old/img"),
    ).map { it.status }

    private fun hiddenRowIsWiped(party: UUID, old: String) {
        val row = api.postRow(party) ?: error("the hidden post row of $party is gone")
        row.uuid.toString() shouldNotBe old
        row.hidden shouldBe true
        row.content shouldBe ""
        api.count(COMP_SQL, row.id) shouldBe 0L
        api.count(VIEW_LOG_SQL, row.id) shouldBe 0L
        api.count(VIEW_COUNT_ROWS_SQL, row.id) shouldBe 0L
    }

    private fun republish() {
        val writer = api.user()
        val successor = api.user()
        val party = api.newCompanion(writer, planUuid = api.personalPlan(writer))
        api.join(writer, party, successor)
        val first = api.ok(api.publish(writer, party, isPlanPublic = false)).path("uuid").asText()
        api.ok(api.post(writer, "/parties/$party/leave"))
        api.ok(api.delete(successor, "/posts/$first"))

        val start = Instant.now()
        val again = api.ok(api.publish(successor, party, isPlanPublic = true)).path("uuid").asText()
        val end = Instant.now()

        again shouldNotBe first
        republishedRow(party, again, successor, start, end)
        val shown = api.ok(api.get(successor, "/posts/$again"))
        shown.path("postStatus").asText() shouldBe "RECRUITING"
        shown.path("isPlanPublic").asBoolean() shouldBe true
        shown.path("authorUuid").asText() shouldBe successor.uuid.toString()
        api.get(successor, "/posts/$first").status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun republishedRow(party: UUID, again: String, requester: User, start: Instant, end: Instant) {
        val row = api.postRow(party) ?: error("no post row for $party")
        row.uuid.toString() shouldBe again
        row.hidden shouldBe false
        row.authorId shouldBe requester.id
        api.count(VIEW_LOG_SQL, row.id) shouldBe 0L
        api.count(VIEW_SUM_SQL, row.id) shouldBe 0L
        val createdAt = api.epochOf("SELECT EXTRACT(EPOCH FROM created_at) FROM post WHERE id = ?", row.id)
        (createdAt >= api.epochOf(start.minusMillis(DRIFT_MILLIS))) shouldBe true
        (createdAt <= api.epochOf(end.plusMillis(DRIFT_MILLIS))) shouldBe true
    }

    private fun applicationsOfHiddenPost() {
        val host = api.user()
        val applicant = api.user()
        val party = api.newCompanion(host)
        api.ok(api.requestJoin(applicant, party))

        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { null }

        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { post }
        api.ok(api.delete(host, "/posts/$post"))
        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { null }
    }

    /** postUuid of the pending list, my applications, the received and the sent notification center lists. */
    private fun postUuidsSeen(host: User, applicant: User, party: UUID): List<String?> {
        val pending = api.ok(api.get(host, "/parties/$party/join-requests"))
        val mine = ofParty(api.items(api.ok(api.get(applicant, "/users/me/applications"))), party)
        val received = api.ok(api.get(host, "/notification-center/received-applications")).path("applications")
        val sent = api.ok(api.get(applicant, "/notification-center/sent-applications")).path("applications")
        return listOf(pending, mine, ofParty(received.toList(), party), ofParty(sent.toList(), party))
            .map { it.path("postUuid").textValue() }
    }

    private fun ofParty(nodes: List<JsonNode>, party: UUID): JsonNode =
        nodes.single { it.path("partyUuid").asText() == party.toString() }

    private fun deletedPostClosesPlan() {
        val host = api.user()
        val outsider = api.user()
        val party = api.newCompanion(host, planUuid = api.personalPlan(host))
        val post = api.ok(api.publish(host, party, isPlanPublic = true)).path("uuid").asText()
        api.ok(api.get(outsider, "/parties/$party/plan"))

        api.ok(api.delete(host, "/posts/$post"))

        api.get(outsider, "/parties/$party/plan").status shouldBe HttpStatus.FORBIDDEN.value()
        api.ok(api.get(host, "/parties/$party/plan"))
    }

    private fun statusFollowsPost() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party)).path("uuid").asText()

        api.ok(api.get(admin, "/parties/$party")).path("recruitmentStatus").asText() shouldBe "OPEN"
        api.requestJoin(api.user(), party).status shouldBe HttpStatus.CREATED.value()

        api.ok(api.patch(host, "/posts/$post/status", mapOf("status" to CLOSED)))

        api.ok(api.get(admin, "/parties/$party")).path("recruitmentStatus").asText() shouldBe "CLOSED"
        api.shouldFail(api.requestJoin(api.user(), party), HttpStatus.CONFLICT, "PARTY_RECRUITMENT_CLOSED")
    }

    private fun reopenAfterRepublish() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host)
        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        api.ok(api.patch(host, "/posts/$post/status", mapOf("status" to CLOSED)))
        api.ok(api.delete(host, "/posts/$post"))

        val again = api.ok(api.publish(host, party)).path("uuid").asText()

        api.ok(api.get(admin, "/parties/$party")).path("recruitmentStatus").asText() shouldBe "OPEN"
        api.ok(api.get(host, "/posts/$again")).path("postStatus").asText() shouldBe "RECRUITING"
        api.requestJoin(api.user(), party).status shouldBe HttpStatus.CREATED.value()
    }

    private fun postImages(uuid: String) = listOf("image/post/$uuid-original.jpg", "image/post/$uuid-thumbnail.jpg")

    private companion object {
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val APPLICATION_VIEWS = 4
        const val DRIFT_MILLIS = 1L
        const val COMP_SQL = "SELECT COUNT(*) FROM comp_preference WHERE post_id = ?"
        const val VIEW_LOG_SQL = "SELECT COUNT(*) FROM post_view_logs WHERE post_id = ?"
        const val VIEW_COUNT_ROWS_SQL = "SELECT COUNT(*) FROM post_view_counts WHERE post_id = ?"
        const val VIEW_SUM_SQL = "SELECT COALESCE(SUM(views), 0) FROM post_view_counts WHERE post_id = ?"
        val EVENT_WAIT = 10.seconds
    }
}
