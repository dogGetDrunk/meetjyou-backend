package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
 * Hidden posts through the old routes: applications of a companion not published yet carry no post uuid
 * (AC12), and recruitment follows the post status (AC15). A post is hidden only before its first
 * publication: deleting one deletes the companion, which the post-based API specs cover.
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

    private val api by lazy { LegacyApi(context) }

    init {
        extensions(SpringExtension())

        given("AC12 숨은 모집글에 달린 신청") {
            then("AC12 대기 목록, 내 신청 목록, 받은 신청, 보낸 신청의 postUuid가 null이고 공개하면 생긴다") {
                applicationsOfHiddenPost()
            }
        }
        given("AC15 모집 상태와 신청은 모집글 상태를 따른다") {
            then("AC15 모집 중은 OPEN이고 신청되며 모집 완료는 CLOSED이고 PARTY_RECRUITMENT_CLOSED") { statusFollowsPost() }
        }
    }

    private fun applicationsOfHiddenPost() {
        val host = api.user()
        val applicant = api.user()
        val party = api.newCompanion(host)
        api.ok(api.requestJoin(applicant, party))

        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { null }

        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        postUuidsSeen(host, applicant, party) shouldBe List(APPLICATION_VIEWS) { post }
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

    private companion object {
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val APPLICATION_VIEWS = 4
    }
}
