package com.dogGetDrunk.meetjyou.image.cleanup

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder
import com.dogGetDrunk.meetjyou.image.ImageTarget
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.support.EXTERNAL_CALL_H2_URL
import com.dogGetDrunk.meetjyou.support.ExternalCallTestConfig
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.ListObjects
import com.oracle.bmc.objectstorage.model.ObjectSummary
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.requests.ListObjectsRequest
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.objectstorage.responses.ListObjectsResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ApplicationContext
import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.sql.DataSource
import kotlin.time.Duration.Companion.seconds

/**
 * AT-002, AT-004: images of deleted parties and posts are deleted after commit on the cleanup thread,
 * never on the request thread or inside a transaction, and the daily sweep deletes only orphans.
 * AT-001: there is no direct party delete API, so a DELETE on a party deletes neither rows nor
 * images; a party goes only when its lone host leaves or withdraws.
 * Same context annotations as ImageParConnectionIntegrationTest, so Spring reuses one context.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$EXTERNAL_CALL_H2_URL"],
)
@ActiveProfiles("test")
@Import(ExternalCallTestConfig::class)
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class DeletedImageCleanupIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var objectStorage: ObjectStorageClient
    @Autowired private lateinit var listener: DeletedImageCleanupListener
    @Autowired private lateinit var sweeper: OrphanImageSweepScheduler
    @Autowired private lateinit var publisher: ApplicationEventPublisher
    @Autowired private lateinit var transactionManager: PlatformTransactionManager
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var rooms: ChatRoomRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository

    private data class DeleteCall(val objectName: String, val thread: String, val transactionActive: Boolean)

    private val deletes: MutableList<DeleteCall> = Collections.synchronizedList(mutableListOf())
    private val seeder by lazy { CompanionExitSeeder(context) }
    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }

    // Set by the blocked-OCI case only: the delete stub waits on it, so a released latch is a no-op.
    @Volatile private var gate: CountDownLatch? = null
    private val entered = CountDownLatch(1)

    private fun stubDelete() {
        Mockito.doAnswer { invocation ->
            gate?.let {
                entered.countDown()
                it.await(GATE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            }
            deletes += DeleteCall(
                invocation.getArgument<DeleteObjectRequest>(0).objectName,
                Thread.currentThread().name,
                TransactionSynchronizationManager.isActualTransactionActive(),
            )
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    private fun stubListing(namesByPrefix: Map<String, List<String>>) {
        Mockito.doAnswer { invocation ->
            val prefix = invocation.getArgument<ListObjectsRequest>(0).prefix
            val summaries = namesByPrefix[prefix].orEmpty().map { ObjectSummary.builder().name(it).build() }
            ListObjectsResponse.builder().listObjects(ListObjects.builder().objects(summaries).build()).build()
        }.`when`(objectStorage).listObjects(ArgumentMatchers.any())
    }

    private fun drain() {
        listener.awaitIdle(Duration.ofSeconds(GATE_TIMEOUT_SECONDS)) shouldBe true
    }

    private fun call(user: User, method: HttpMethod, path: String): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        return rest.exchange("/api/v1$path", method, HttpEntity<Any>(headers), String::class.java)
    }

    /** A party whose host is alone, so leaving or withdrawing deletes it. */
    private fun loneParty(host: User, withPost: Boolean): Pair<Post, Post?> {
        val party = seeder.party(joinedCount = 1)
        seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
        return party to if (withPost) seeder.post(party, host) else null
    }

    private fun partyImages(uuid: UUID) =
        listOf(ImageTarget.PARTY_ORIGINAL.toObjectName(uuid), ImageTarget.PARTY_THUMBNAIL.toObjectName(uuid))

    private fun postImages(uuid: UUID) =
        listOf(ImageTarget.POST_ORIGINAL.toObjectName(uuid), ImageTarget.POST_THUMBNAIL.toObjectName(uuid))

    private fun assertDeletedAfterCommit(vararg expected: List<String>) {
        drain()
        deletes.map { it.objectName } shouldContainExactlyInAnyOrder expected.flatMap { it }
        deletes.forEach {
            it.thread shouldStartWith DeletedImageCleanupListener.THREAD_NAME_PREFIX
            it.transactionActive shouldBe false
        }
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            deletes.clear()
            gate = null
            stubDelete()
        }

        afterEach {
            gate?.countDown()
            drain()
        }

        given("AT-001 제거된 파티 삭제 API로 요청하면") {
            then("파티원이 있는 파티도 405이고 파티, 채팅방, 모집글, 멤버십과 이미지가 모두 남는다") {
                val host = seeder.user()
                val member = seeder.user()
                val party = seeder.party(joinedCount = 2)
                seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
                seeder.member(party, member, CompanionRole.MEMBER, MemberStatus.JOINED)
                seeder.room(party, listOf(host, member))
                val post = seeder.post(party, host)

                call(host, HttpMethod.DELETE, "/parties/${party.legacyPartyUuid}")
                    .statusCode shouldBe HttpStatus.METHOD_NOT_ALLOWED

                parties.findByLegacyPartyUuid(party.legacyPartyUuid).shouldNotBeNull()
                rooms.findByPostLegacyPartyUuid(party.legacyPartyUuid).shouldNotBeNull()
                posts.findVisibleByUuid(post.uuid).shouldNotBeNull()
                memberships.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, host.uuid).shouldNotBeNull()
                memberships.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, member.uuid).shouldNotBeNull()
                drain()
                deletes.shouldBeEmpty()
            }
        }

        given("AT-002 삭제 경로가 커밋되면") {
            then("모집글 삭제 API: 모집글의 원본, 썸네일만 지운다") {
                val host = seeder.user()
                val (_, post) = loneParty(host, withPost = true)
                val postUuid = post?.uuid ?: error("no post")
                call(host, HttpMethod.DELETE, "/posts/$postUuid").statusCode.is2xxSuccessful shouldBe true
                assertDeletedAfterCommit(postImages(postUuid))
            }
            then("나가기 API(혼자인 파티장): 삭제된 모집글의 이미지를 지운다") {
                val host = seeder.user()
                val (party, post) = loneParty(host, withPost = true)
                call(
                    host, HttpMethod.POST, "/parties/${party.legacyPartyUuid}/leave",
                ).statusCode.is2xxSuccessful shouldBe true
                assertDeletedAfterCommit(postImages(post?.uuid ?: error("no post")))
            }
            then("탈퇴(혼자인 파티 2개, 한쪽만 모집글): 숨은 것까지 두 모집글의 이미지 4개를 지운다") {
                val user = seeder.user()
                val (_, post) = loneParty(user, withPost = true)
                val (withoutPost, _) = loneParty(user, withPost = false)
                call(user, HttpMethod.DELETE, "/users/me").statusCode.is2xxSuccessful shouldBe true
                assertDeletedAfterCommit(
                        postImages(withoutPost.uuid),
                    postImages(post?.uuid ?: error("no post")),
                )
            }
            then("탈퇴(파티원으로만 속함): 파티가 남으므로 아무것도 지우지 않는다") {
                val host = seeder.user()
                val member = seeder.user()
                val party = seeder.party(joinedCount = 2)
                seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
                seeder.member(party, member, CompanionRole.MEMBER, MemberStatus.JOINED)
                seeder.post(party, host)
                call(member, HttpMethod.DELETE, "/users/me").statusCode.is2xxSuccessful shouldBe true
                drain()
                deletes.shouldBeEmpty()
            }
        }

        given("AT-002 롤백된 트랜잭션에서 낸 이벤트") {
            then("이미지를 지우지 않는다(뒤이어 커밋된 이벤트만 처리)") {
                val tx = TransactionTemplate(transactionManager)
                val rolledBack = UUID.randomUUID()
                val committed = UUID.randomUUID()
                tx.executeWithoutResult { status ->
                    publisher.publishEvent(DeletedImageOwnersEvent(setOf(rolledBack)))
                    status.setRollbackOnly()
                }
                tx.executeWithoutResult { publisher.publishEvent(DeletedImageOwnersEvent(setOf(committed))) }
                assertDeletedAfterCommit(postImages(committed))
            }
        }

        given("AT-002 OCI 삭제가 막혀 있을 때") {
            then("나가기 API(혼자인 파티장)는 기다리지 않고 성공하며, 막힌 동안 커넥션 풀에 쥔 커넥션이 없다") {
                val host = seeder.user()
                val (party, _) = loneParty(host, withPost = false)
                val latch = CountDownLatch(1)
                gate = latch
                try {
                    call(
                        host, HttpMethod.POST, "/parties/${party.legacyPartyUuid}/leave",
                    ).statusCode.is2xxSuccessful shouldBe true
                    entered.await(GATE_TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
                    eventually(2.seconds) { pool.hikariPoolMXBean.activeConnections shouldBe 0 }
                    deletes.shouldBeEmpty()
                } finally {
                    latch.countDown()
                }
                assertDeletedAfterCommit(postImages(party.uuid))
            }
        }

        given("AT-004 일일 고아 정리를 실제 DB로 돌리면") {
            then("행이 없는 모집글의 파일과 옛 파티 파일 전부를 지우고, 공개 모집글과 숨은 모집글의 파일은 남긴다") {
                val host = seeder.user()
                val (party, livePost) = loneParty(host, withPost = true)
                val (hidden, _) = loneParty(host, withPost = false)
                val gonePost = UUID.randomUUID()
                val livePostUuid = livePost?.uuid ?: error("no post")
                stubListing(
                    mapOf(
                        PARTY_PREFIX to partyImages(party.legacyPartyUuid),
                        POST_PREFIX to postImages(livePostUuid) + postImages(hidden.uuid) + postImages(gonePost),
                    ),
                )

                sweeper.sweep()

                val expected = partyImages(party.legacyPartyUuid) + postImages(gonePost)
                deletes.map { it.objectName } shouldContainExactlyInAnyOrder expected
            }
        }
    }

    private companion object {
        const val GATE_TIMEOUT_SECONDS = 10L
        const val PARTY_PREFIX = "image/party/"
        const val POST_PREFIX = "image/post/"
    }
}
