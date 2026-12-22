package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * A completed companion refuses writes through the old routes (AC18): the host gets 409
 * PARTY_COMPLETED, a non-host gets 403 first, a join request is 409 for anyone, and the completed
 * state is stored on the post row. The chat part is in CompanionChatAcceptanceTest.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompletedCompanionWriteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val api by lazy { LegacyApi(context) }

    private data class Done(val host: User, val member: User, val party: UUID, val post: String)

    init {
        extensions(SpringExtension())

        given("AC18 완료된 동행") {
            then("AC18 호스트의 모집글 수정, 상태 변경, 삭제, 이미지, 이름, 계획서 쓰기는 409 PARTY_COMPLETED") {
                val done = completed()
                refusals(hostOnlyWrites(done, done.host)) { it.status == CONFLICT && it.errorCode == COMPLETED }
                    .shouldBeEmpty()
            }
            then("AC18 비호스트 멤버에게는 같은 쓰기가 403") {
                val done = completed()
                refusals(hostOnlyWrites(done, done.member)) { it.status == FORBIDDEN }.shouldBeEmpty()
            }
            then("AC18 신청은 누구에게나 409 PARTY_COMPLETED") {
                val done = completed()
                api.shouldFail(api.requestJoin(api.user(), done.party), HttpStatus.CONFLICT, COMPLETED)
            }
            then("AC18 완료 상태가 모집글 행에 있다") {
                val done = completed()
                val row = api.jdbc.queryForMap(
                    "SELECT progress_status, status FROM post WHERE legacy_party_uuid = ?", done.party.toString(),
                )
                row["progress_status"] shouldBe "COMPLETED"
                row["status"] shouldBe "RECRUITMENT_COMPLETED"
            }
        }
    }

    private fun completed(): Done {
        val host = api.user()
        val member = api.user()
        val party = api.newCompanion(host, planUuid = api.personalPlan(host))
        api.join(host, party, member)
        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        api.complete(host, party)
        return Done(host, member, party, post)
    }

    private fun hostOnlyWrites(d: Done, user: User): List<Pair<String, Reply>> = listOf(
        "PUT post" to api.put(user, "/posts/${d.post}", api.editBody()),
        "PATCH post status" to api.patch(user, "/posts/${d.post}/status", mapOf("status" to "RECRUITING")),
        "POST post image PAR" to api.post(user, "/posts/${d.post}/img/par/upload"),
        "DELETE post image" to api.delete(user, "/posts/${d.post}/img"),
        "POST party image PAR" to api.post(user, "/parties/${d.party}/img/par/upload"),
        "PUT party image confirm" to api.put(user, "/parties/${d.party}/img/confirm"),
        "DELETE party image" to api.delete(user, "/parties/${d.party}/img"),
        "PATCH party name" to api.patch(user, "/parties/${d.party}", mapOf("name" to "새이름")),
        "PUT party plan" to api.put(user, "/parties/${d.party}/plan", PLAN_BODY),
        "PUT party plan markers" to api.put(user, "/parties/${d.party}/plan/markers", MARKERS_BODY),
        "PUT party plan notice" to api.put(user, "/parties/${d.party}/plan/notice", mapOf("content" to "공지")),
        "DELETE post" to api.delete(user, "/posts/${d.post}"),
    )

    private fun refusals(writes: List<Pair<String, Reply>>, expected: (Reply) -> Boolean): List<String> =
        writes.filterNot { expected(it.second) }.map { (route, reply) -> "$route -> ${reply.status} ${reply.body}" }

    private companion object {
        const val COMPLETED = "PARTY_COMPLETED"
        val CONFLICT = HttpStatus.CONFLICT.value()
        val FORBIDDEN = HttpStatus.FORBIDDEN.value()
        val PLAN_BODY = mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)
        val MARKERS_BODY = mapOf("markers" to emptyList<Any>())
    }
}
