package com.dogGetDrunk.meetjyou.acceptance.image

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.image.cleanup.ImageOwnerRepository
import com.dogGetDrunk.meetjyou.image.cleanup.OrphanImageSweepScheduler
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.model.BmcException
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
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.mockito.stubbing.Answer
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentSkipListSet

/**
 * The daily sweep works on image/post/ only (AC1, AC2), and the old party image routes still reach the
 * post's image objects (AC3). The storage client is backed by an in-memory set of object names, so the
 * cases check what is left in storage after a run.
 *
 * The sweeper is built from the context's own beans with a separate alert mock: scheduled jobs of the
 * shared context can then never add to the alert count.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class PartyImageRetirementAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var objectStorage: ObjectStorageClient
    @Autowired private lateinit var storageService: OracleObjectStorageService
    @Autowired private lateinit var imageOwners: ImageOwnerRepository

    private val api by lazy { LegacyApi(context) }
    private val stored = ConcurrentSkipListSet<String>()
    private val refused: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val prefixes: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val deleteCalls: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val parNames: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private lateinit var alerts: DiscordAlertService

    @Volatile private var listingDown = false

    @Volatile private var pageSize = FULL_PAGE

    private data class Scene(val host: User, val party: UUID, val post: UUID)

    init {
        extensions(SpringExtension())

        beforeEach {
            listOf(stored, refused, prefixes, deleteCalls, parNames).forEach { it.clear() }
            listingDown = false
            pageSize = FULL_PAGE
            alerts = Mockito.mock(DiscordAlertService::class.java)
            stubStorage()
        }

        given("AC1 image/party/ 객체가 스토리지에 남아 있을 때 매일 정리") {
            then("AC1 image/post/ 만 조회한다") { listsOnlyPosts() }
            then("AC1 image/party/ 객체는 이름과 상관없이 하나도 지우지 않는다") { keepsPartyObjects() }
            then("AC1 모집글 객체가 없어도 image/party/ 를 조회하거나 지우지 않는다") { partyObjectsOnly() }
        }
        given("AC2 모집글 이미지 매일 정리") {
            then("AC2 행이 없는 모집글의 이미지만 지우고 공개와 숨은 모집글의 이미지는 남긴다") { deletesOnlyOrphans() }
            then("AC2 형식이 다른 이름은 남긴다") { keepsOtherFormats() }
            then("AC2 고아가 없으면 아무것도 지우지 않고 알림도 없다") { quietWithoutOrphans() }
            then("AC2 목록이 여러 페이지여도 모든 페이지의 고아를 지운다") { sweepsEveryPage() }
        }
        given("AC2 정리 중 바깥 의존성이 실패할 때") {
            then("AC2 삭제가 실패하면 알림 1건을 보내고 다음 실행에서 다시 지운다") { retriesFailedDelete() }
            then("AC2 삭제가 여러 건 실패해도 한 실행의 알림은 1건이다") { alertsOncePerRun() }
            then("AC2 목록 조회가 실패하면 알림 1건만 보내고 다음 실행에서 지운다") { survivesListingFailure() }
            then("AC2 존재 확인이 실패하면 알림 1건을 보내고 아무것도 지우지 않는다") { survivesExistenceFailure() }
        }
        given("AC3 옛 파티 uuid로 부르는 옛 파티 이미지 경로") {
            then("AC3 업로드 PAR은 모집글 이미지 객체로 나간다") { uploadsToPost() }
            then("AC3 원본 읽기는 모집글 원본을 준다") { readsPostOriginal() }
            then("AC3 썸네일 읽기는 모집글 썸네일을 준다") { readsPostThumbnail() }
            then("AC3 삭제는 모집글 이미지 둘을 지우고 image/party/ 객체는 건드리지 않는다") { deletesPostImages() }
            then("AC3 모집글 uuid는 옛 파티 uuid가 아니므로 404다") { postUuidIsNoPartyUuid() }
        }
    }

    private fun listsOnlyPosts() {
        val shown = visible()
        stored.addAll(partyImages(shown.party) + postImages(shown.post) + postImages(UUID.randomUUID()))

        newSweeper().sweep()

        prefixes.toList().distinct() shouldContainExactly listOf(POST_PREFIX)
    }

    private fun keepsPartyObjects() {
        val shown = visible()
        val partyObjects = partyImages(shown.party) + partyImages(UUID.randomUUID()) + "${PARTY_PREFIX}notes.txt"
        stored.addAll(partyObjects + postImages(UUID.randomUUID()))

        newSweeper().sweep()

        stored.toList() shouldContainExactlyInAnyOrder partyObjects
        deleteCalls.toList().filter { it.startsWith(PARTY_PREFIX) }.shouldBeEmpty()
    }

    private fun partyObjectsOnly() {
        val partyObjects = partyImages(UUID.randomUUID())
        stored.addAll(partyObjects)

        newSweeper().sweep()

        prefixes.toList().distinct() shouldContainExactly listOf(POST_PREFIX)
        stored.toList() shouldContainExactlyInAnyOrder partyObjects
        alertsSent() shouldBe 0
    }

    private fun deletesOnlyOrphans() {
        val live = postImages(visible().post) + postImages(hiddenPost())
        stored.addAll(live + postImages(UUID.randomUUID()) + thumbnail(UUID.randomUUID()))

        newSweeper().sweep()

        stored.toList() shouldContainExactlyInAnyOrder live
        alertsSent() shouldBe 0
    }

    private fun keepsOtherFormats() {
        val gone = UUID.randomUUID()
        val otherFormats = listOf(
            "${POST_PREFIX}notes.txt",
            "$POST_PREFIX$gone-original.png",
            "${POST_PREFIX}1-2-3-4-5-original.jpg",
            "$POST_PREFIX$gone-other.jpg",
        )
        stored.addAll(otherFormats + postImages(gone))

        newSweeper().sweep()

        stored.toList() shouldContainExactlyInAnyOrder otherFormats
        alertsSent() shouldBe 0
    }

    private fun quietWithoutOrphans() {
        val live = postImages(visible().post)
        stored.addAll(live)

        newSweeper().sweep()

        stored.toList() shouldContainExactlyInAnyOrder live
        alertsSent() shouldBe 0
    }

    private fun sweepsEveryPage() {
        val live = postImages(visible().post)
        // An odd page size splits the two files of one post across pages.
        pageSize = SMALL_PAGE
        stored.addAll(live + orphans(SEVERAL))

        newSweeper().sweep()

        stored.toList() shouldContainExactlyInAnyOrder live
        alertsSent() shouldBe 0
    }

    private fun retriesFailedDelete() {
        val live = postImages(visible().post)
        val gone = UUID.randomUUID()
        stored.addAll(live + postImages(gone))
        refused.add(original(gone))
        val sweeper = newSweeper()

        sweeper.sweep()
        alertsSent() shouldBe 1
        stored.toList() shouldContainAll live + original(gone)

        refused.clear()
        sweeper.sweep()
        stored.toList() shouldContainExactlyInAnyOrder live
        alertsSent() shouldBe 1
    }

    private fun alertsOncePerRun() {
        val live = postImages(visible().post)
        val gone = orphans(SEVERAL)
        stored.addAll(live + gone)
        refused.addAll(gone)

        newSweeper().sweep()

        alertsSent() shouldBe 1
        stored.toList() shouldContainExactlyInAnyOrder live + gone
    }

    private fun survivesListingFailure() {
        val live = postImages(visible().post)
        val gone = postImages(UUID.randomUUID())
        stored.addAll(live + gone)
        listingDown = true
        val sweeper = newSweeper()

        sweeper.sweep()
        alertsSent() shouldBe 1
        stored.toList() shouldContainExactlyInAnyOrder live + gone

        listingDown = false
        sweeper.sweep()
        stored.toList() shouldContainExactlyInAnyOrder live
        alertsSent() shouldBe 1
    }

    private fun survivesExistenceFailure() {
        val all = postImages(visible().post) + postImages(UUID.randomUUID())
        stored.addAll(all)

        newSweeper(unreachableOwners()).sweep()

        alertsSent() shouldBe 1
        stored.toList() shouldContainExactlyInAnyOrder all
    }

    private fun uploadsToPost() {
        val (host, party, post) = visible()

        api.ok(api.post(host, "/parties/$party/img/par/upload"))

        parsTouching(post) shouldContainExactlyInAnyOrder postImages(post)
        parsTouching(party).shouldBeEmpty()
    }

    private fun readsPostOriginal() {
        val (host, party, post) = visible()

        api.ok(api.post(host, "/parties/$party/img/original/par/download"))

        parsTouching(post) shouldContainExactly listOf(original(post))
        parsTouching(party).shouldBeEmpty()
    }

    private fun readsPostThumbnail() {
        val (host, party, post) = visible()
        val body = mapOf("uuid" to listOf(party.toString()))

        val slots = api.ok(api.post(host, "/parties/img/thumbnail/par/download", body)).toList()

        slots.map { it.isNull } shouldBe listOf(false)
        parsTouching(post) shouldContainExactly listOf(thumbnail(post))
        parsTouching(party).shouldBeEmpty()
    }

    private fun deletesPostImages() {
        val (host, party, post) = visible()
        stored.addAll(postImages(post) + partyImages(party))

        api.delete(host, "/parties/$party/img").status shouldBe HttpStatus.NO_CONTENT.value()

        stored.toList() shouldContainExactlyInAnyOrder partyImages(party)
    }

    private fun postUuidIsNoPartyUuid() {
        val (host, _, post) = visible()

        val reply = api.post(host, "/parties/$post/img/original/par/download")

        reply.status shouldBe HttpStatus.NOT_FOUND.value()
        parsTouching(post).shouldBeEmpty()
    }

    private fun visible(): Scene {
        val host = api.user()
        val party = api.newCompanion(host)
        val post = api.uuidOf(api.ok(api.publish(host, party)), "uuid")
        return Scene(host, party, post)
    }

    private fun hiddenPost(): UUID {
        val party = api.newCompanion(api.user())
        val row = api.postRow(party) ?: error("no post row for $party")
        row.hidden shouldBe true
        return row.uuid
    }

    private fun newSweeper(owners: ImageOwnerRepository = imageOwners) =
        OrphanImageSweepScheduler(storageService, owners, alerts)

    /** Every call fails the way a lost database connection does. */
    private fun unreachableOwners(): ImageOwnerRepository = Mockito.mock(
        ImageOwnerRepository::class.java,
        Answer<Any?> { throw DataAccessResourceFailureException("down") },
    )

    private fun alertsSent(): Int = Mockito.mockingDetails(alerts).invocations.size

    private fun stubStorage() {
        Mockito.doAnswer { invocation -> listPage(invocation.getArgument<ListObjectsRequest>(0)) }
            .`when`(objectStorage).listObjects(ArgumentMatchers.any())
        Mockito.doAnswer { invocation -> remove(invocation.getArgument<DeleteObjectRequest>(0).objectName) }
            .`when`(objectStorage).deleteObject(ArgumentMatchers.any())
        Mockito.doAnswer { invocation -> issuePar(invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)) }
            .`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
    }

    private fun listPage(request: ListObjectsRequest): ListObjectsResponse {
        val prefix = request.prefix.orEmpty()
        val start = request.start.orEmpty()
        prefixes.add(prefix)
        if (listingDown) throw BmcException(503, "Service unavailable", "ServiceUnavailable", "req-id")
        val names = stored.filter { it.startsWith(prefix) && it >= start }
        val summaries = names.take(pageSize).map { ObjectSummary.builder().name(it).build() }
        val page = ListObjects.builder().objects(summaries).nextStartWith(names.getOrNull(pageSize)).build()
        return ListObjectsResponse.builder().listObjects(page).build()
    }

    private fun remove(name: String): DeleteObjectResponse {
        deleteCalls.add(name)
        if (name in refused) throw BmcException(500, "Internal error", "InternalError", "req-id")
        stored.remove(name)
        return DeleteObjectResponse.builder().build()
    }

    private fun issuePar(request: CreatePreauthenticatedRequestRequest): CreatePreauthenticatedRequestResponse {
        parNames.add(request.createPreauthenticatedRequestDetails.objectName)
        val par = PreauthenticatedRequest.builder().accessUri("/p/${UUID.randomUUID()}").build()
        return CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
    }

    private fun parsTouching(uuid: UUID): List<String> = parNames.toList().filter { it.contains(uuid.toString()) }

    private fun orphans(count: Int): List<String> = List(count) { postImages(UUID.randomUUID()) }.flatten()

    private fun original(post: UUID) = "$POST_PREFIX$post-original.jpg"

    private fun thumbnail(post: UUID) = "$POST_PREFIX$post-thumbnail.jpg"

    private fun postImages(post: UUID) = listOf(original(post), thumbnail(post))

    private fun partyImages(party: UUID) =
        listOf("$PARTY_PREFIX$party-original.jpg", "$PARTY_PREFIX$party-thumbnail.jpg")

    private companion object {
        const val PARTY_PREFIX = "image/party/"
        const val POST_PREFIX = "image/post/"
        const val FULL_PAGE = 1000
        const val SMALL_PAGE = 3
        const val SEVERAL = 3
    }
}
