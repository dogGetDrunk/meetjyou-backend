package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notificationcenter.NotificationCenterService
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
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
                    received.first().requestedAt shouldBe reapplied
                    partyService.getPendingJoinRequests(scene.partyUuid).requests
                        .single { it.userUuid == scene.reapplicant.uuid }.requestedAt shouldBe reapplied

                    actAs(scene.reapplicant)
                    notificationCenterService.getSentApplications(sentPage()).applications
                        .single().appliedAt shouldBe reapplied
                    partyService.getMyApplications(sentPage()).content.single().appliedAt shouldBe reapplied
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

    private fun actAs(user: User) {
        Mockito.`when`(currentUserProvider.uuid).thenReturn(user.uuid)
    }

    // Same default sorts as the controllers.
    private fun receivedPage() = PageRequest.of(0, PAGE_SIZE, Sort.by(Sort.Direction.DESC, "joinedAt"))

    private fun sentPage() = PageRequest.of(0, PAGE_SIZE, Sort.by(Sort.Direction.DESC, "statusChangedAt"))

    private fun <T> inTransaction(block: () -> T): T =
        TransactionTemplate(transactionManager).execute { block() } ?: error("Empty transaction result")

    private fun cleanup() = inTransaction {
        notificationOutboxRepository.deleteAll()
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
    }
}
