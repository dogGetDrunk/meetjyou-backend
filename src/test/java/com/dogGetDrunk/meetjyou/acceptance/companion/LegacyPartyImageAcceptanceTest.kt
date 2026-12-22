package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.image.cleanup.OrphanImageSweepScheduler
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.ListObjects
import com.oracle.bmc.objectstorage.model.ObjectSummary
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.requests.ListObjectsRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.objectstorage.responses.ListObjectsResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.Collections
import java.util.UUID

/**
 * Old party image routes work on the post's image objects (AC11): every storage call is recorded and
 * the cases check the object names, so a route that never reaches storage cannot pass.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class LegacyPartyImageAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient
    @Autowired private lateinit var sweeper: OrphanImageSweepScheduler

    private val api by lazy { LegacyApi(context) }
    private val calls: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())

    @Volatile private var listing: Map<String, List<String>> = emptyMap()

    private data class Scene(val host: User, val party: UUID, val post: UUID)

    private fun stubStorage() {
        Mockito.doAnswer { invocation ->
            val request = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            calls += PAR to request.createPreauthenticatedRequestDetails.objectName
            val par = PreauthenticatedRequest.builder().accessUri("/p/${UUID.randomUUID()}").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
        Mockito.doAnswer { invocation ->
            calls += DELETE to invocation.getArgument<DeleteObjectRequest>(0).objectName
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
        Mockito.doAnswer { invocation ->
            val prefix = invocation.getArgument<ListObjectsRequest>(0).prefix
            val summaries = listing[prefix].orEmpty().map { ObjectSummary.builder().name(it).build() }
            ListObjectsResponse.builder().listObjects(ListObjects.builder().objects(summaries).build()).build()
        }.`when`(objectStorage).listObjects(ArgumentMatchers.any())
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            calls.clear()
            listing = emptyMap()
            stubStorage()
        }

        given("AC11 옛 파티 이미지 업로드와 확정") {
            then("AC11 업로드 PAR은 모집글 이미지 객체로, 확정은 204이고 imageState는 INHERITED") { uploadToPost() }
            then("AC11 숨은 동행의 업로드는 숨은 uuid로 가고 공개 뒤 그 uuid가 모집글 uuid다") { uploadToHidden() }
        }
        given("AC11 옛 파티 이미지 읽기") {
            then("AC11 원본은 보이는 동행이면 모집글 이미지 PAR, 숨은 동행이면 204, 없는 파티면 404") { readOriginal() }
            then("AC11 썸네일 묶음은 보이는 동행만 모집글 썸네일이고 숨은 동행과 없는 파티는 null") { readThumbnails() }
        }
        given("AC11 옛 파티 이미지 삭제") {
            then("AC11 모집글 이미지 둘을 지우고 그 뒤 읽기는 모집글 이미지 읽기와 같은 응답이다") { deleteFromPost() }
        }
        given("AC11 권한과 완료 상태") {
            then("AC11 비호스트는 업로드, 확정, 삭제가 403") { nonHostForbidden() }
            then("AC11 완료된 동행은 업로드, 확정, 삭제가 409 PARTY_COMPLETED") { completedRefused() }
        }
        given("AC11 매일 이미지 정리") {
            then("AC11 image/party/ 객체와 있는 모집글(숨은 것 포함)의 이미지는 남기고 고아만 지운다") { dailySweep() }
        }
    }

    private fun visible(): Scene {
        val host = api.user()
        val party = api.newCompanion(host)
        val post = api.uuidOf(api.ok(api.publish(host, party)), "uuid")
        return Scene(host, party, post)
    }

    private fun hidden(): Scene {
        val host = api.user()
        val party = api.newCompanion(host)
        val post = api.postRow(party)?.uuid ?: error("no post row for $party")
        return Scene(host, party, post)
    }

    private fun touching(uuid: UUID): List<Pair<String, String>> =
        calls.toList().filter { it.second.contains(uuid.toString()) }

    private fun uploadToPost() {
        val (host, party, post) = visible()
        val admin = api.user(Role.ADMIN)

        api.ok(api.post(host, "/parties/$party/img/par/upload"))
        touching(post) shouldContainExactly listOf(PAR to original(post), PAR to thumbnail(post))
        touching(party).shouldBeEmpty()

        calls.clear()
        api.put(host, "/parties/$party/img/confirm").status shouldBe HttpStatus.NO_CONTENT.value()
        touching(post).shouldBeEmpty()
        api.ok(api.get(admin, "/parties/$party")).path("imageState").asText() shouldBe INHERITED
    }

    private fun uploadToHidden() {
        val (host, party, hiddenUuid) = hidden()

        api.ok(api.post(host, "/parties/$party/img/par/upload"))

        touching(hiddenUuid) shouldContainExactly listOf(PAR to original(hiddenUuid), PAR to thumbnail(hiddenUuid))
        api.ok(api.publish(host, party)).path("uuid").asText() shouldBe hiddenUuid.toString()
    }

    private fun readOriginal() {
        val (host, party, post) = visible()
        val hiddenScene = hidden()

        api.ok(api.post(host, "/parties/$party/img/original/par/download"))
        touching(post) shouldContainExactly listOf(PAR to original(post))
        val hiddenRead = api.post(hiddenScene.host, "/parties/${hiddenScene.party}/img/original/par/download")
        hiddenRead.status shouldBe HttpStatus.NO_CONTENT.value()
        touching(hiddenScene.post).shouldBeEmpty()
        val unknown = api.post(host, "/parties/${UUID.randomUUID()}/img/original/par/download")
        unknown.status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun readThumbnails() {
        val (host, party, post) = visible()
        val hiddenScene = hidden()
        val asked = listOf(party, hiddenScene.party, UUID.randomUUID()).map { it.toString() }

        val slots = api.ok(api.post(host, "/parties/img/thumbnail/par/download", mapOf("uuid" to asked))).toList()

        slots.map { it.isNull } shouldBe listOf(false, true, true)
        touching(post) shouldContainExactly listOf(PAR to thumbnail(post))
        touching(hiddenScene.post).shouldBeEmpty()
    }

    private fun deleteFromPost() {
        val (host, party, post) = visible()
        val admin = api.user(Role.ADMIN)

        api.delete(host, "/parties/$party/img").status shouldBe HttpStatus.NO_CONTENT.value()

        touching(post) shouldContainExactlyInAnyOrder listOf(DELETE to original(post), DELETE to thumbnail(post))
        touching(party).shouldBeEmpty()
        val viaParty = api.post(host, "/parties/$party/img/original/par/download")
        val viaPost = api.post(host, "/posts/$post/img/original/par/download")
        viaParty.status shouldBe viaPost.status
        viaParty.status shouldBe HttpStatus.OK.value()
        api.ok(api.get(admin, "/parties/$party")).path("imageState").asText() shouldBe INHERITED
    }

    private fun nonHostForbidden() {
        val (host, party, post) = visible()
        val member = api.user()
        api.join(host, party, member)

        for (user in listOf(member, api.user())) {
            api.post(user, "/parties/$party/img/par/upload").status shouldBe HttpStatus.FORBIDDEN.value()
            api.put(user, "/parties/$party/img/confirm").status shouldBe HttpStatus.FORBIDDEN.value()
            api.delete(user, "/parties/$party/img").status shouldBe HttpStatus.FORBIDDEN.value()
        }
        touching(post).shouldBeEmpty()
    }

    private fun completedRefused() {
        val (host, party, post) = visible()
        api.complete(host, party)

        api.shouldFail(api.post(host, "/parties/$party/img/par/upload"), HttpStatus.CONFLICT, COMPLETED)
        api.shouldFail(api.put(host, "/parties/$party/img/confirm"), HttpStatus.CONFLICT, COMPLETED)
        api.shouldFail(api.delete(host, "/parties/$party/img"), HttpStatus.CONFLICT, COMPLETED)
        touching(post).shouldBeEmpty()
    }

    // image/party/ objects are removed by hand once the release is out, so the sweep must leave them alone.
    private fun dailySweep() {
        val shown = visible()
        val hiddenScene = hidden()
        val goneParty = UUID.randomUUID()
        val gonePost = UUID.randomUUID()
        listing = mapOf(
            PARTY_PREFIX to partyImages(shown.party) + partyImages(goneParty),
            POST_PREFIX to postImages(shown.post) + postImages(hiddenScene.post) + postImages(gonePost),
        )
        val listed = listing.values.flatten().toSet()

        sweeper.sweep()

        val swept = calls.toList().filter { it.first == DELETE && it.second in listed }.map { it.second }
        swept shouldContainExactlyInAnyOrder postImages(gonePost)
        swept.filter { it in postImages(hiddenScene.post) }.shouldBeEmpty()
        listed shouldContain original(hiddenScene.post)
    }

    private fun original(post: UUID) = "image/post/$post-original.jpg"

    private fun thumbnail(post: UUID) = "image/post/$post-thumbnail.jpg"

    private fun postImages(post: UUID) = listOf(original(post), thumbnail(post))

    private fun partyImages(party: UUID) = listOf("image/party/$party-original.jpg", "image/party/$party-thumbnail.jpg")

    private companion object {
        const val PAR = "PAR"
        const val DELETE = "DELETE"
        const val INHERITED = "INHERITED"
        const val COMPLETED = "PARTY_COMPLETED"
        const val PARTY_PREFIX = "image/party/"
        const val POST_PREFIX = "image/post/"
    }
}
