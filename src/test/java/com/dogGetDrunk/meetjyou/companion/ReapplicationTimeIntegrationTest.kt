package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notificationcenter.NotificationCenterService
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * A rejected applicant re-applies as a new application, so every list that shows or sorts by the
 * application time must read the latest application, and a member's `appliedAt` stays the time of the
 * application that was accepted, not the acceptance.
 */
@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ReapplicationTimeIntegrationTest : BehaviorSpec() {

    @MockBean
    private lateinit var currentUserProvider: CurrentUserProvider

    @Autowired
    private lateinit var companionService: CompanionService

    @Autowired
    private lateinit var notificationCenterService: NotificationCenterService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var companionMemberRepository: CompanionMemberRepository

    @Autowired
    private lateinit var companionApplicationRepository: CompanionApplicationRepository

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var notificationOutboxRepository: NotificationOutboxRepository

    @Autowired
    private lateinit var chatRoomRepository: ChatRoomRepository

    @Autowired
    private lateinit var chatParticipantRepository: ChatParticipantRepository

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    private data class Scene(val partyUuid: UUID, val host: User, val reapplicant: User, val other: User)

    init {
        extensions(SpringExtension())

        afterEach { cleanup() }

        given("먼저 신청했다가 거절된 신청자와 나중에 신청한 대기자가 있을 때") {
            `when`("거절된 신청자가 24시간 뒤 다시 신청하면") {
                then("모든 신청 목록이 재신청 시각을 보여주고 받은 신청은 재신청이 맨 위로 온다") {
                    val scene = seedRejectedThenOtherPending()
                    actAs(scene.reapplicant)

                    companionService.requestJoinParty(scene.partyUuid, "again")

                    val reapplied = storedApplicationTime(scene, scene.reapplicant)
                    (reapplied > storedApplicationTime(scene, scene.other)) shouldBe true
                    // History is kept: the rejected application stays as it was next to the new one.
                    applicationsOf(scene, scene.reapplicant) shouldBe listOf(
                        Triple(ApplicationStatus.REJECTED, FIRST_NOTE, firstAppliedAt(scene)),
                        Triple(ApplicationStatus.PENDING, "again", reapplied),
                    )

                    actAs(scene.host)
                    val received = notificationCenterService.getReceivedApplications(receivedPage()).applications
                    received.map { it.userUuid } shouldBe listOf(scene.reapplicant.uuid, scene.other.uuid)
                    json(received.first()).shouldCarryApplicationTime(reapplied, OLD_REQUESTED_AT)
                    val pending = companionService.getPendingJoinRequests(scene.partyUuid).requests
                    pending.map { it.userUuid } shouldBe listOf(scene.other.uuid, scene.reapplicant.uuid)
                    json(pending.last()).shouldCarryApplicationTime(reapplied, OLD_REQUESTED_AT)

                    actAs(scene.reapplicant)
                    json(notificationCenterService.getSentApplications(sentPage()).applications.single())
                        .shouldCarryApplicationTime(reapplied)
                    json(companionService.getMyApplications(sentPage()).content.single())
                        .shouldCarryApplicationTime(reapplied)
                }

                // The column keeps whole seconds while the push carries the in-memory value, so only the
                // keys and closeness are checked here; the exact source is pinned in RequestJoinPartyTest.
                then("가입 요청 알림 데이터가 appliedAt과 같은 값의 옛 키 requestedAt을 담는다") {
                    val scene = seedRejectedThenOtherPending()
                    actAs(scene.reapplicant)

                    companionService.requestJoinParty(scene.partyUuid, "again")

                    val reapplied = storedApplicationTime(scene, scene.reapplicant)
                    val data = objectMapper.readTree(joinRequestOutboxData(scene))
                    val pushed = Instant.parse(data.path(APPLIED_AT).asText())
                    Duration.between(pushed, reapplied).abs() shouldBeLessThanOrEqualTo Duration.ofSeconds(1)
                    data.path(OLD_REQUESTED_AT).asText() shouldBe data.path(APPLIED_AT).asText()
                }
            }

            `when`("재신청자가 재신청 몇 시간 뒤 수락되면") {
                then("멤버 목록과 내 파티 목록이 수락 시각이 아니라 신청 시각을 appliedAt과 옛 키 joinedAt으로 보여준다") {
                    val scene = seedRejectedThenOtherPending()
                    actAs(scene.reapplicant)
                    companionService.requestJoinParty(scene.partyUuid, "again")
                    val (reapplied, approvedAt) = approveHoursLater(scene)
                    actAs(scene.reapplicant)

                    val member = companionService.getPartyMembers(scene.partyUuid)
                        .single { it.userUuid == scene.reapplicant.uuid }
                    val myParty = companionService.getMyParties(myPartiesPage()).content.single()

                    for (node in listOf(json(member), json(myParty))) {
                        node.shouldCarryApplicationTime(reapplied, OLD_JOINED_AT)
                        node.path(APPLIED_AT).asText() shouldNotBe approvedAt.toString()
                    }
                }

                // Human decision for this task: the members list follows join order, while each item
                // keeps its own application time.
                then("먼저 신청했지만 나중에 수락된 대기자는 멤버 목록에서 재신청자 뒤에 온다") {
                    val scene = seedRejectedThenOtherPending()
                    actAs(scene.reapplicant)
                    companionService.requestJoinParty(scene.partyUuid, "again")
                    val (reapplied, _) = approveHoursLater(scene)
                    approve(scene, scene.other)
                    val otherApplied = storedApplicationTime(scene, scene.other)

                    actAs(scene.host)
                    val members = companionService.getPartyMembers(scene.partyUuid)

                    members.map { it.userUuid } shouldBe
                        listOf(scene.host.uuid, scene.reapplicant.uuid, scene.other.uuid)
                    members.drop(1).map { it.appliedAt } shouldBe listOf(reapplied, otherApplied)
                    (otherApplied < reapplied) shouldBe true
                }
            }

            `when`("수락된 재신청자가 그 뒤 파티를 나가면") {
                then("보낸 신청과 내 신청 목록에서 사라진다(나가기 전과 같은 결과)") {
                    val scene = seedRejectedThenOtherPending()
                    actAs(scene.reapplicant)
                    companionService.requestJoinParty(scene.partyUuid, "again")
                    approve(scene, scene.reapplicant)
                    actAs(scene.reapplicant)
                    notificationCenterService.getSentApplications(sentPage()).applications
                        .map { it.status.name } shouldBe
                        listOf("ACCEPTED")

                    inTransaction {
                        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(
                            scene.partyUuid, scene.reapplicant.uuid,
                        )
                            ?.leave()
                            ?: error("membership missing")
                    }

                    notificationCenterService.getSentApplications(sentPage()).applications shouldBe emptyList()
                    companionService.getMyApplications(sentPage()).content shouldBe emptyList()
                }
            }
        }

        given("한 사용자가 파티 A에 먼저, 파티 B에 나중에 신청했고 파티 C는 대기, 파티 D는 거절일 때") {
            `when`("B가 먼저 수락되고 A가 나중에 수락되면") {
                // Human decision for this task: my parties follow the real join time (newest first by
                // default), not the application time, while each item keeps its own application time.
                then("내 파티 목록은 합류 순서대로 A가 B보다 위에 오고 각 항목은 신청 시각을 보여준다") {
                    val scene = seedJoinOrderAgainstApplicationOrder()
                    actAs(scene.user)

                    val myParties = companionService.getMyParties(myPartiesPage()).content

                    myParties.map { it.partyUuid } shouldBe
                        listOf(scene.first.legacyPartyUuid, scene.second.legacyPartyUuid)
                    myParties.map { it.appliedAt } shouldBe listOf(scene.firstApplied, scene.secondApplied)
                }

                then("관리자용 사용자 파티 목록에는 멤버십인 A와 B만 있고 대기, 거절 신청 파티는 없다") {
                    val scene = seedJoinOrderAgainstApplicationOrder()

                    val listed = companionService.getPartiesByUserUuid(scene.user.uuid, myPartiesPage()).content

                    listed.map { it.uuid }.toSet() shouldBe
                        setOf(scene.first.legacyPartyUuid, scene.second.legacyPartyUuid)
                }
            }
        }
    }

    private class JoinOrderScene(
        val user: User,
        val first: Post,
        val second: Post,
        val firstApplied: Instant,
        val secondApplied: Instant,
    )

    // A applied before B, but B's membership is an hour older: application order and join order disagree.
    private fun seedJoinOrderAgainstApplicationOrder(): JoinOrderScene {
        val host = createUser("host")
        val user = createUser("member")
        val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        val firstApplied = now.minus(FIRST_APPLIED_HOURS_AGO, ChronoUnit.HOURS)
        val secondApplied = now.minus(OTHER_APPLIED_HOURS_AGO, ChronoUnit.HOURS)
        val (first, second) = inTransaction {
            val parties = List(PARTIES_IN_JOIN_ORDER_SCENE) { saveHostedParty(host, now) }
            companionApplicationRepository.save(CompanionApplication.submit(parties[0], user, null, firstApplied))
            companionApplicationRepository.save(CompanionApplication.submit(parties[1], user, null, secondApplied))
            companionApplicationRepository.save(CompanionApplication.submit(parties[2], user, null, now))
            val rejected = CompanionApplication.submit(parties[3], user, null, now)
            rejected.reject(now)
            companionApplicationRepository.save(rejected)
            parties[0] to parties[1]
        }
        actAs(host)
        companionService.approveJoinRequest(first.legacyPartyUuid, user.uuid)
        companionService.approveJoinRequest(second.legacyPartyUuid, user.uuid)
        jdbc.update(
            "UPDATE companion_member SET joined_at = ? WHERE post_id = ? AND user_id = ?",
            Timestamp.from(now.minus(1, ChronoUnit.HOURS)), second.id, user.id,
        )
        return JoinOrderScene(user, first, second, firstApplied, secondApplied)
    }

    // The re-applicant applied first and was rejected over a day ago; the other applicant came in between.
    private fun seedRejectedThenOtherPending(): Scene {
        val host = createUser("host")
        val reapplicant = createUser("reapplicant")
        val other = createUser("other")
        val partyUuid = inTransaction {
            val now = Instant.now()
            val post = saveHostedParty(host, now)
            val rejected = CompanionApplication.submit(
                post, reapplicant, FIRST_NOTE, now.minus(FIRST_APPLIED_HOURS_AGO, ChronoUnit.HOURS),
            )
            rejected.reject(now.minus(REJECTED_HOURS_AGO, ChronoUnit.HOURS))
            companionApplicationRepository.save(rejected)
            companionApplicationRepository.save(
                CompanionApplication.submit(post, other, null, now.minus(OTHER_APPLIED_HOURS_AGO, ChronoUnit.HOURS)),
            )
            post.legacyPartyUuid
        }
        return Scene(partyUuid, host, reapplicant, other)
    }

    // Party with its host membership and chat room, as createParty leaves it (my parties needs the room).
    private fun saveHostedParty(host: User, now: Instant): Post {
        val post = postRepository.save(
            Post(
                itinStart = now.plus(1, ChronoUnit.DAYS),
                itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                destination = "Busan",
                joined = 1,
                capacity = CAPACITY,
                title = "Party",
            )
        )
        companionMemberRepository.save(CompanionMember(post, host, CompanionRole.HOST))
        chatRoomRepository.save(ChatRoom(post = post))
        return post
    }

    private fun createUser(prefix: String): User {
        val email = "$prefix-${System.nanoTime()}@example.com"
        return userRepository.save(
            User(
                email = email,
                nickname = UUID.randomUUID().toString().take(NICKNAME_LENGTH),
                authProvider = AuthProvider.KAKAO,
                externalId = email,
            )
        )
    }

    private fun applicationsOf(scene: Scene, user: User): List<Triple<ApplicationStatus, String?, Instant>> =
        inTransaction {
            companionApplicationRepository.findAll()
                .filter { it.post.legacyPartyUuid == scene.partyUuid && it.applicant.id == user.id }
                .sortedBy { it.id }
                .map { Triple(it.status, it.note, it.appliedAt) }
        }

    private fun firstAppliedAt(scene: Scene): Instant =
        applicationsOf(scene, scene.reapplicant).first().third

    private fun approve(scene: Scene, applicant: User) {
        actAs(scene.host)
        companionService.approveJoinRequest(scene.partyUuid, applicant.uuid)
    }

    private fun storedApplicationTime(scene: Scene, user: User): Instant =
        companionApplicationRepository.findFirstByPostLegacyPartyUuidAndApplicantUuidOrderByIdDesc(
            scene.partyUuid, user.uuid,
        )
            ?.appliedAt
            ?: error("application missing")

    // Moves the application hours into the past, then the host approves it now, so a surface that
    // sourced the acceptance (join) time instead of the application time shows up.
    private fun approveHoursLater(scene: Scene): Pair<Instant, Instant> {
        jdbc.update(
            "UPDATE companion_application SET applied_at = ? WHERE applicant_id = ? AND status = 'PENDING'",
            Timestamp.from(Instant.now().minus(APPROVED_HOURS_LATER, ChronoUnit.HOURS)), scene.reapplicant.id,
        )
        val appliedAt = storedApplicationTime(scene, scene.reapplicant)
        actAs(scene.host)
        companionService.approveJoinRequest(scene.partyUuid, scene.reapplicant.uuid)
        val joinedAt =
            companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(scene.partyUuid, scene.reapplicant.uuid)
            ?.joinedAt
            ?: error("membership missing")
        return appliedAt to joinedAt
    }

    // Scoped to this scene's party, so rows another test left behind cannot match.
    private fun joinRequestOutboxData(scene: Scene): String =
        notificationOutboxRepository.findAll()
            .filter { it.type == NotificationType.PARTY_JOIN_REQUEST }
            .map { it.dataJson }
            .single { objectMapper.readTree(it).path("partyUuid").asText() == scene.partyUuid.toString() }

    // Serialised with the application's ObjectMapper, so the keys are the ones the app reads.
    private fun json(response: Any): JsonNode = objectMapper.readTree(objectMapper.writeValueAsString(response))

    private fun JsonNode.shouldCarryApplicationTime(expected: Instant, oldKey: String? = null) {
        Instant.parse(path(APPLIED_AT).asText()) shouldBe expected
        if (oldKey != null) {
            path(oldKey).asText() shouldBe path(APPLIED_AT).asText()
        }
    }

    private fun actAs(user: User) {
        Mockito.`when`(currentUserProvider.uuid).thenReturn(user.uuid)
    }

    // Same default sorts as the controllers.
    private fun receivedPage() = PageRequest.of(0, PAGE_SIZE, Sort.by(Sort.Direction.DESC, "joinedAt"))

    private fun myPartiesPage() = PageRequest.of(0, PAGE_SIZE, Sort.by(Sort.Direction.DESC, "joinedAt"))

    private fun sentPage() = PageRequest.of(0, PAGE_SIZE, Sort.by(Sort.Direction.DESC, "statusChangedAt"))

    private fun <T> inTransaction(block: () -> T): T =
        TransactionTemplate(transactionManager).execute { block() } ?: error("Empty transaction result")

    private fun cleanup() = inTransaction {
        notificationOutboxRepository.deleteAll()
        chatParticipantRepository.deleteAll()
        chatRoomRepository.deleteAll()
        companionApplicationRepository.deleteAll()
        companionMemberRepository.deleteAll()
        postRepository.deleteAll()
        userRepository.deleteAll()
    }

    private companion object {
        const val TRIP_DAYS = 3L
        const val CAPACITY = 4
        const val PAGE_SIZE = 20
        const val FIRST_APPLIED_HOURS_AGO = 72L
        const val OTHER_APPLIED_HOURS_AGO = 48L
        const val REJECTED_HOURS_AGO = 25L
        const val APPROVED_HOURS_LATER = 5L
        const val APPLIED_AT = "appliedAt"
        const val OLD_REQUESTED_AT = "requestedAt"
        const val OLD_JOINED_AT = "joinedAt"
        const val FIRST_NOTE = "first"
        const val PARTIES_IN_JOIN_ORDER_SCENE = 4
    }
}

private const val NICKNAME_LENGTH = 10
