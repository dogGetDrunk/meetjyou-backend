package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.user.User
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
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import java.util.Collections
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * A host leaving or withdrawing from an in-progress companion (AC20): with other members the earliest
 * joined takes over; alone, the whole companion goes (post visible or hidden, chat, applications,
 * members, plan copy) with PARTY_DELETED to pending applicants and the post images cleaned up.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionExitAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private val api by lazy { LegacyApi(context) }
    private val deleted: MutableList<String> = Collections.synchronizedList(mutableListOf())

    private val leave: (User, UUID) -> Reply = { user, party -> api.post(user, "/parties/$party/leave") }
    private val withdraw: (User, UUID) -> Reply = { user, _ -> api.delete(user, "/users/me") }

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

        given("AC20 다른 멤버가 있는 진행 중 동행의 호스트가") {
            then("AC20 나가면 가장 먼저 가입한 멤버가 호스트가 되고 PARTY_HOST_DELEGATED를 받는다") { handOver(leave) }
            then("AC20 탈퇴해도 가장 먼저 가입한 멤버가 호스트가 된다") { handOver(withdraw) }
        }
        given("AC20 혼자 남은 진행 중 동행의 호스트가") {
            then("AC20 나가면 공개 모집글과 채팅, 신청, 멤버십, 계획서 사본이 지워지고 PARTY_DELETED와 이미지 정리가 나간다") {
                loneHostDeletes(publish = true, exit = leave)
            }
            then("AC20 숨은 모집글이면 탈퇴해도 같게 지워지고 숨은 uuid의 이미지가 정리된다") {
                loneHostDeletes(publish = false, exit = withdraw)
            }
        }
    }

    private fun handOver(exit: (User, UUID) -> Reply) {
        val host = api.user()
        val first = api.user()
        val second = api.user()
        val party = api.newCompanion(host)
        api.ok(api.publish(host, party))
        api.join(host, party, first)
        Thread.sleep(PAUSE_MILLIS)
        api.join(host, party, second)

        api.ok(exit(host, party))

        val members = api.ok(api.get(first, "/parties/$party/members")).toList()
        members.single { it.path("userUuid").asText() == first.uuid.toString() }
            .path("role").asText() shouldBe "HOST"
        members.single { it.path("userUuid").asText() == second.uuid.toString() }
            .path("role").asText() shouldBe "MEMBER"
        api.outbox(first).map { it.type } shouldContain "PARTY_HOST_DELEGATED"
        api.postRow(party).shouldNotBeNull()
    }

    private suspend fun loneHostDeletes(publish: Boolean, exit: (User, UUID) -> Reply) {
        val host = api.user()
        val applicant = api.user()
        val party = api.newCompanion(host, planUuid = api.personalPlan(host))
        if (publish) api.ok(api.publish(host, party))
        api.ok(api.requestJoin(applicant, party))
        val row = api.postRow(party) ?: error("no post row for $party")
        val room = api.count("SELECT room_id FROM chat_room WHERE post_id = ?", row.id)
        val plan = api.count("SELECT id FROM companion_plan WHERE post_id = ?", row.id)

        api.ok(exit(host, party))

        api.postRow(party) shouldBe null
        CHILD_COUNTS_BY_POST.forEach { sql -> api.count(sql, row.id) shouldBe 0L }
        api.count("SELECT COUNT(*) FROM companion_plan_marker WHERE companion_plan_id = ?", plan) shouldBe 0L
        api.count("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", room) shouldBe 0L
        api.count("SELECT COUNT(*) FROM chat_participant WHERE room_id = ?", room) shouldBe 0L
        val deletedNotices = api.outbox(applicant).filter { it.type == "PARTY_DELETED" }
        deletedNotices.map { it.data.path("partyUuid").asText() } shouldContain party.toString()
        val images = listOf("image/post/${row.uuid}-original.jpg", "image/post/${row.uuid}-thumbnail.jpg")
        eventually(EVENT_WAIT) { deleted.toList() shouldContainAll images }
    }

    private companion object {
        const val PAUSE_MILLIS = 20L
        val EVENT_WAIT = 10.seconds
        val CHILD_COUNTS_BY_POST = listOf(
            "SELECT COUNT(*) FROM companion_member WHERE post_id = ?",
            "SELECT COUNT(*) FROM companion_application WHERE post_id = ?",
            "SELECT COUNT(*) FROM companion_plan WHERE post_id = ?",
            "SELECT COUNT(*) FROM chat_room WHERE post_id = ?",
            "SELECT COUNT(*) FROM comp_preference WHERE post_id = ?",
            "SELECT COUNT(*) FROM post_view_logs WHERE post_id = ?",
            "SELECT COUNT(*) FROM post_view_counts WHERE post_id = ?",
        )
    }
}
