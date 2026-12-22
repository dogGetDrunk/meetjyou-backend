package com.dogGetDrunk.meetjyou.cloud.oracle

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.image.ImageTarget
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.PartyImageState
import com.dogGetDrunk.meetjyou.companion.PartyRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.support.EXTERNAL_CALL_H2_URL
import com.dogGetDrunk.meetjyou.support.ExternalCallTestConfig
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

/**
 * AT-006: every OCI image route that reads the DB first makes each OCI call with no transaction and no
 * pooled connection held (open-in-view excluded, DB work finished first). Every OCI call is recorded,
 * and each case checks the exact operations and objects before asserting on them, so a case that never
 * reaches OCI cannot pass.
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
class ImageParConnectionIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PartyRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var objectMapper: ObjectMapper

    @Autowired private lateinit var objectStorage: ObjectStorageClient

    private data class OciCall(
        val operation: String,
        val objectName: String,
        val transactionActive: Boolean,
        val activeConnections: Int,
    )

    private data class Scene(val user: User, val party: Party, val post: Post)

    private val calls = mutableListOf<OciCall>()

    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }

    private fun record(operation: String, objectName: String) {
        calls += OciCall(
            operation,
            objectName,
            TransactionSynchronizationManager.isActualTransactionActive(),
            pool.hikariPoolMXBean.activeConnections,
        )
    }

    private fun stubObjectStorage() {
        Mockito.doAnswer { invocation ->
            val request = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            record(PAR, request.createPreauthenticatedRequestDetails.objectName)
            val par = PreauthenticatedRequest.builder().accessUri("/p/${UUID.randomUUID()}").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
        Mockito.doAnswer { invocation ->
            record(DELETE, invocation.getArgument<DeleteObjectRequest>(0).objectName)
            DeleteObjectResponse.builder().build()
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    // Fresh uuids per case keep the download PAR cache from answering instead of OCI.
    private fun scene(state: PartyImageState = PartyImageState.CUSTOM): Scene {
        val tag = UUID.randomUUID().toString().take(NICKNAME_LENGTH)
        val user = users.save(User(null, tag, AuthProvider.KAKAO, tag))
        val party = NotificationCenterFixtures.party()
        party.imageState = state
        parties.save(party)
        val post = posts.save(NotificationCenterFixtures.post(party, user))
        memberships.save(NotificationCenterFixtures.hostCompanionMember(party, user))
        return Scene(user, party, post)
    }

    private fun completedScene(): Scene {
        val s = scene()
        s.party.complete()
        parties.save(s.party)
        return s
    }

    // The writer stays a JOINED member and a new user becomes the host, as after a host change.
    private fun moveHost(s: Scene): User {
        val tag = UUID.randomUUID().toString().take(NICKNAME_LENGTH)
        val newHost = users.save(User(null, tag, AuthProvider.KAKAO, tag))
        memberships.findByParty_UuidAndUser_Uuid(s.party.uuid, s.user.uuid)?.let { memberships.delete(it) }
        memberships.save(CompanionMember(s.party, s.user, CompanionRole.MEMBER))
        memberships.save(CompanionMember(s.party, newHost, CompanionRole.HOST))
        return newHost
    }

    private fun profileUser(hasImage: Boolean = true, withdrawn: Boolean = false): User {
        val tag = UUID.randomUUID().toString().take(NICKNAME_LENGTH)
        val user = User(null, tag, AuthProvider.KAKAO, tag)
        user.hasProfileImage = hasImage
        if (withdrawn) user.withdraw(Instant.now())
        return users.save(user)
    }

    private fun ResponseEntity<String>.errorCode(): String =
        objectMapper.readValue(body, ErrorResponse::class.java).errorCode

    private fun ResponseEntity<String>.parUrls(): List<String?> =
        objectMapper.readValue(body, object : TypeReference<List<ParResponse?>>() {}).map { it?.url }

    private fun call(user: User, method: HttpMethod, path: String, body: Any? = null): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        headers.contentType = MediaType.APPLICATION_JSON
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun assertOciCalls(vararg expected: Pair<String, String>) {
        calls.map { it.operation to it.objectName } shouldContainExactly expected.toList()
        calls.forEach {
            it.transactionActive shouldBe false
            it.activeConnections shouldBe 0
        }
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            calls.clear()
            stubObjectStorage()
        }

        given("업로드 PAR") {
            then("모집글: 현재 파티장 확인 뒤 원본과 썸네일 PAR을 커넥션 없이 발급") {
                val s = scene()
                call(s.user, HttpMethod.POST, "/posts/${s.post.uuid}/img/par/upload").statusCode shouldBe HttpStatus.OK
                assertOciCalls(
                    PAR to ImageTarget.POST_ORIGINAL.toObjectName(s.post.uuid),
                    PAR to ImageTarget.POST_THUMBNAIL.toObjectName(s.post.uuid),
                )
            }
            then("파티: 호스트 확인 뒤 원본과 썸네일 PAR을 커넥션 없이 발급") {
                val s = scene()
                call(s.user, HttpMethod.POST, "/parties/${s.party.uuid}/img/par/upload")
                    .statusCode shouldBe HttpStatus.OK
                assertOciCalls(
                    PAR to ImageTarget.PARTY_ORIGINAL.toObjectName(s.party.uuid),
                    PAR to ImageTarget.PARTY_THUMBNAIL.toObjectName(s.party.uuid),
                )
            }
        }

        given("AT-004-3 모집글을 쓴 사람(A)과 현재 파티장(B)이 다를 때") {
            then("업로드 PAR과 삭제 모두 A는 403이고 OCI를 부르지 않으며, B는 통과한다") {
                val s = scene()
                val host = moveHost(s)
                call(s.user, HttpMethod.POST, "/posts/${s.post.uuid}/img/par/upload").statusCode shouldBe
                    HttpStatus.FORBIDDEN
                call(s.user, HttpMethod.DELETE, "/posts/${s.post.uuid}/img").statusCode shouldBe HttpStatus.FORBIDDEN
                assertOciCalls()

                call(host, HttpMethod.POST, "/posts/${s.post.uuid}/img/par/upload").statusCode shouldBe HttpStatus.OK
                call(host, HttpMethod.DELETE, "/posts/${s.post.uuid}/img").statusCode shouldBe HttpStatus.NO_CONTENT
            }
        }

        // A completed party is read-only: its post image writes are refused like every other write.
        given("완료된 파티의 모집글 이미지 쓰기") {
            then("현재 파티장은 업로드 PAR과 삭제 모두 409 PARTY_COMPLETED이고 OCI를 부르지 않는다") {
                val s = completedScene()
                val upload = call(s.user, HttpMethod.POST, "/posts/${s.post.uuid}/img/par/upload")
                val delete = call(s.user, HttpMethod.DELETE, "/posts/${s.post.uuid}/img")
                upload.statusCode shouldBe HttpStatus.CONFLICT
                upload.errorCode() shouldBe ErrorCode.PARTY_COMPLETED.name
                delete.statusCode shouldBe HttpStatus.CONFLICT
                delete.errorCode() shouldBe ErrorCode.PARTY_COMPLETED.name
                assertOciCalls()
            }
            then("파티장이 아니면 완료 여부보다 먼저 403이고 OCI를 부르지 않는다") {
                val s = completedScene()
                val stranger = profileUser()
                call(stranger, HttpMethod.POST, "/posts/${s.post.uuid}/img/par/upload").statusCode shouldBe
                    HttpStatus.FORBIDDEN
                call(stranger, HttpMethod.DELETE, "/posts/${s.post.uuid}/img").statusCode shouldBe
                    HttpStatus.FORBIDDEN
                assertOciCalls()
            }
        }

        given("파티 원본 다운로드 PAR") {
            then("CUSTOM이면 파티 원본 PAR") {
                val s = scene(PartyImageState.CUSTOM)
                call(s.user, HttpMethod.POST, "/parties/${s.party.uuid}/img/original/par/download")
                    .statusCode shouldBe HttpStatus.OK
                assertOciCalls(PAR to ImageTarget.PARTY_ORIGINAL.toObjectName(s.party.uuid))
            }
            then("INHERITED이면 모집글 원본 PAR") {
                val s = scene(PartyImageState.INHERITED)
                call(s.user, HttpMethod.POST, "/parties/${s.party.uuid}/img/original/par/download")
                    .statusCode shouldBe HttpStatus.OK
                assertOciCalls(PAR to ImageTarget.POST_ORIGINAL.toObjectName(s.post.uuid))
            }
        }

        given("파티 썸네일 일괄 다운로드 PAR") {
            then("CUSTOM과 INHERITED를 섞어도 호출마다 커넥션 없음") {
                val custom = scene(PartyImageState.CUSTOM)
                val inherited = scene(PartyImageState.INHERITED)
                val body = mapOf("uuid" to listOf(custom.party.uuid, inherited.party.uuid))
                call(custom.user, HttpMethod.POST, "/parties/img/thumbnail/par/download", body)
                    .statusCode shouldBe HttpStatus.OK
                assertOciCalls(
                    PAR to ImageTarget.PARTY_THUMBNAIL.toObjectName(custom.party.uuid),
                    PAR to ImageTarget.POST_THUMBNAIL.toObjectName(inherited.post.uuid),
                )
            }
        }

        given("AT-001 프로필 원본 다운로드 PAR") {
            then("사진 있는 정상 회원이면 원본 PAR을 커넥션 없이 발급") {
                val viewer = profileUser()
                val target = profileUser()
                call(viewer, HttpMethod.POST, "/users/${target.uuid}/img/profile/original/par/download")
                    .statusCode shouldBe HttpStatus.OK
                assertOciCalls(PAR to ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(target.uuid))
            }
            then("탈퇴 신청 회원이면 사진 플래그가 남아 있어도 404 PROFILE_IMAGE_NOT_FOUND, OCI 호출 없음") {
                val viewer = profileUser()
                val graced = profileUser(withdrawn = true)
                val response = call(viewer, HttpMethod.POST, "/users/${graced.uuid}/img/profile/original/par/download")
                response.statusCode shouldBe HttpStatus.NOT_FOUND
                response.errorCode() shouldBe ErrorCode.PROFILE_IMAGE_NOT_FOUND.name
                assertOciCalls()
            }
        }

        given("AT-002 프로필 썸네일 일괄 다운로드 PAR") {
            then("요청 순서대로, 보여주지 않을 회원 자리는 null이고 OCI는 보여줄 회원에만 커넥션 없이") {
                val viewer = profileUser()
                val shown = profileUser()
                val graced = profileUser(withdrawn = true)
                val photoLess = profileUser(hasImage = false)
                val body = mapOf("uuid" to listOf(graced.uuid, shown.uuid, photoLess.uuid, UUID.randomUUID()))
                val response = call(viewer, HttpMethod.POST, "/users/img/profile/thumbnail/par/download", body)

                response.statusCode shouldBe HttpStatus.OK
                response.parUrls().map { it != null } shouldContainExactly listOf(false, true, false, false)
                assertOciCalls(PAR to ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(shown.uuid))
            }
        }

        given("이미지 삭제") {
            then("모집글: 현재 파티장 확인 뒤 원본과 썸네일 삭제") {
                val s = scene()
                call(s.user, HttpMethod.DELETE, "/posts/${s.post.uuid}/img").statusCode shouldBe HttpStatus.NO_CONTENT
                assertOciCalls(
                    DELETE to ImageTarget.POST_ORIGINAL.toObjectName(s.post.uuid),
                    DELETE to ImageTarget.POST_THUMBNAIL.toObjectName(s.post.uuid),
                )
            }
            then("파티: 호스트 확인 뒤 원본과 썸네일 삭제") {
                val s = scene()
                call(s.user, HttpMethod.DELETE, "/parties/${s.party.uuid}/img")
                    .statusCode shouldBe HttpStatus.NO_CONTENT
                assertOciCalls(
                    DELETE to ImageTarget.PARTY_ORIGINAL.toObjectName(s.party.uuid),
                    DELETE to ImageTarget.PARTY_THUMBNAIL.toObjectName(s.party.uuid),
                )
            }
            then("프로필: 원본과 썸네일 삭제") {
                val s = scene()
                call(s.user, HttpMethod.DELETE, "/users/me/img/profile").statusCode shouldBe HttpStatus.NO_CONTENT
                assertOciCalls(
                    DELETE to ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(s.user.uuid),
                    DELETE to ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(s.user.uuid),
                )
            }
        }
    }

    private companion object {
        const val NICKNAME_LENGTH = 10
        const val PAR = "par"
        const val DELETE = "delete"
    }
}
