package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notificationcenter.NotificationCenterService
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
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
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * A rejected applicant re-applies on the same membership row, so the application time must move to
 * the re-application: every list that shows or sorts by it reads the stored row.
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
    private lateinit var partyService: PartyService

    @Autowired
    private lateinit var notificationCenterService: NotificationCenterService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var partyRepository: PartyRepository

    @Autowired
    private lateinit var userPartyRepository: UserPartyRepository

    @Autowired
    private lateinit var notificationOutboxRepository: NotificationOutboxRepository

    @Autowired
    private lateinit var chatRoomRepository: ChatRoomRepository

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

                    partyService.requestJoinParty(scene.partyUuid, "again")

                    val reapplied = storedApplicationTime(scene, scene.reapplicant)
                    (reapplied > storedApplicationTime(scene, scene.other)) shouldBe true

                    actAs(scene.host)
                    val received = notificationCenterService.getReceivedApplications(receivedPage()).applications
                    received.map { it.userUuid } shouldBe listOf(scene.reapplicant.uuid, scene.other.uuid)
                    json(received.first()).shouldCarryApplicationTime(reapplied, OLD_REQUESTED_AT)
                    val pending = partyService.getPendingJoinRequests(scene.partyUuid).requests
                    pending.map { it.userUuid } shouldBe listOf(scene.other.uuid, scene.reapplicant.uuid)
                    json(pending.last()).shouldCarryApplicationTime(reapplied, OLD_REQUESTED_AT)

                    actAs(scene.reapplicant)
                    json(notificationCenterService.getSentApplications(sentPage()).applications.single())
                        .shouldCarryApplicationTime(reapplied)
                    json(partyService.getMyApplications(sentPage()).content.single())
                        .shouldCarryApplicationTime(reapplied)
                }

                // The column keeps whole seconds while the push carries the in-memory value, so only the
                // keys and closeness are checked here; the exact source is pinned in RequestJoinPartyTest.
                then("가입 요청 알림 데이터가 appliedAt과 같은 값의 옛 키 requestedAt을 담는다") {
                    val scene = seedRejectedThenOtherPending()
                    actAs(scene.reapplicant)

                    partyService.requestJoinParty(scene.partyUuid, "again")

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
                    partyService.requestJoinParty(scene.partyUuid, "again")
                    val reapplied = storedApplicationTime(scene, scene.reapplicant)
                    val approvedAt = approveHoursLater(scene, reapplied)

                    val member = partyService.getPartyMembers(scene.partyUuid)
                        .single { it.userUuid == scene.reapplicant.uuid }
                    val myParty = partyService.getMyParties(myPartiesPage()).content.single()

                    for (node in listOf(json(member), json(myParty))) {
                        node.shouldCarryApplicationTime(reapplied, OLD_JOINED_AT)
                        node.path(APPLIED_AT).asText() shouldNotBe approvedAt.toString()
                    }
                }
            }
        }
    }

    // The re-applicant applied first and was rejected over a day ago; the other applicant came in between.
    private fun seedRejectedThenOtherPending(): Scene {
        val host = createUser("host")
        val reapplicant = createUser("reapplicant")
        val other = createUser("other")
        val partyUuid = inTransaction {
            val now = Instant.now()
            val party = saveHostedParty(host, now)
            val rejected = UserParty(party, reapplicant, PartyRole.MEMBER).also { it.pending() }
            rejected.reject()
            rejected.statusChangedAt = now.minus(REJECTED_HOURS_AGO, ChronoUnit.HOURS)
            ReflectionTestUtils.setField(rejected, "joinedAt", now.minus(FIRST_APPLIED_HOURS_AGO, ChronoUnit.HOURS))
            userPartyRepository.save(rejected)
            val pending = UserParty(party, other, PartyRole.MEMBER).also { it.pending() }
            ReflectionTestUtils.setField(pending, "joinedAt", now.minus(OTHER_APPLIED_HOURS_AGO, ChronoUnit.HOURS))
            userPartyRepository.save(pending)
            party.uuid
        }
        return Scene(partyUuid, host, reapplicant, other)
    }

    // Party with its host membership and chat room, as createParty leaves it (my parties needs the room).
    private fun saveHostedParty(host: User, now: Instant): Party {
        val party = partyRepository.save(
            Party(
                itinStart = now.plus(1, ChronoUnit.DAYS),
                itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                destination = "Busan",
                joined = 1,
                capacity = CAPACITY,
                name = "Party",
            )
        )
        userPartyRepository.save(UserParty(party, host, PartyRole.HOST))
        chatRoomRepository.save(ChatRoom(party = party))
        return party
    }

    private fun createUser(prefix: String): User {
        val email = "$prefix-${System.nanoTime()}@example.com"
        return userRepository.save(
            User(
                email = email,
                nickname = email.substringBefore("@"),
                authProvider = AuthProvider.KAKAO,
                externalId = email,
            )
        )
    }

    private fun storedApplicationTime(scene: Scene, user: User): Instant =
        userPartyRepository.findByParty_UuidAndUser_Uuid(scene.partyUuid, user.uuid)?.joinedAt
            ?: error("membership missing")

    // Approval lands hours after the application, so a surface sourcing the approval time shows up.
    private fun approveHoursLater(scene: Scene, appliedAt: Instant): Instant = inTransaction {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(scene.partyUuid, scene.reapplicant.uuid)
            ?: error("membership missing")
        membership.approve()
        val approvedAt = appliedAt.plus(APPROVED_HOURS_LATER, ChronoUnit.HOURS)
        membership.statusChangedAt = approvedAt
        approvedAt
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
        chatRoomRepository.deleteAll()
        userPartyRepository.deleteAll()
        partyRepository.deleteAll()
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
    }
}
