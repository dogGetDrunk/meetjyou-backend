package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.ChatReadCursorStore
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Guards issue #222: membership state must survive concurrent writers.
 * - An unlocked writer (read cursor) must not revert member_status it never changed (@DynamicUpdate).
 * - approve must decide on the committed application, not a copy read before the lock: a
 *   double-clicked approve, a racing reject, or a racing cancel must not double-count party.joined
 *   or resurrect the request.
 *
 * Races are reproduced deterministically: the "concurrent" write runs in a REQUIRES_NEW transaction
 * (its own persistence context and connection) after the outer transaction already loaded the row.
 */
@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class CompanionMemberLostUpdateIntegrationTest : BehaviorSpec() {

    @MockBean
    private lateinit var currentUserProvider: CurrentUserProvider

    @Autowired
    private lateinit var companionService: CompanionService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var companionMemberRepository: CompanionMemberRepository

    @Autowired
    private lateinit var companionApplicationRepository: CompanionApplicationRepository

    @Autowired
    private lateinit var notificationOutboxRepository: NotificationOutboxRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var chatReadCursorStore: ChatReadCursorStore

    private data class Fixture(val partyUuid: UUID, val host: User, val applicant: User)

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

    private fun createPartyWithApplicant(asMember: Boolean): Fixture {
        val host = createUser("host")
        val applicant = createUser("applicant")
        val partyUuid = inTransaction {
            val now = Instant.now()
            val post = postRepository.save(
                Post(
                    itinStart = now.plus(1, ChronoUnit.DAYS),
                    itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
                    destination = "Busan",
                    joined = INITIAL_JOINED,
                    capacity = CAPACITY,
                    title = "Party",
                )
            )
            companionMemberRepository.save(CompanionMember(post, host, CompanionRole.HOST))
            if (asMember) {
                companionMemberRepository.save(CompanionMember(post, applicant, CompanionRole.MEMBER))
            } else {
                companionApplicationRepository.save(CompanionApplication.submit(post, applicant, null))
            }
            post.legacyPartyUuid
        }
        return Fixture(partyUuid, host, applicant)
    }

    private fun actAs(user: User) {
        Mockito.`when`(currentUserProvider.uuid).thenReturn(user.uuid)
    }

    private fun preload(fixture: Fixture): CompanionMember =
        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(fixture.partyUuid, fixture.applicant.uuid)
            ?: error("membership missing")

    private fun preloadApplication(fixture: Fixture): CompanionApplication =
        storedApplication(fixture) ?: error("application missing")

    private fun storedStatuses(fixture: Fixture): List<ApplicationStatus> =
        companionApplicationRepository
            .findAllByPostLegacyPartyUuidAndApplicantUuid(fixture.partyUuid, fixture.applicant.uuid)
            .map { it.status }

    private fun storedApplication(fixture: Fixture): CompanionApplication? =
        companionApplicationRepository.findLatestNotCancelled(
            fixture.partyUuid, fixture.applicant.uuid,
        )

    private fun storedMembership(fixture: Fixture): CompanionMember? =
        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(fixture.partyUuid, fixture.applicant.uuid)

    private fun storedJoined(fixture: Fixture): Int =
        postRepository.findByLegacyPartyUuid(fixture.partyUuid)?.joined ?: error("party missing")

    private fun <T> inTransaction(block: () -> T): T =
        TransactionTemplate(transactionManager).execute { block() } ?: error("Empty transaction result")

    private fun inNewTransaction(block: () -> Unit) {
        val template = TransactionTemplate(transactionManager).apply {
            propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
        }
        template.executeWithoutResult { block() }
    }

    private fun cleanup() = inTransaction {
        notificationOutboxRepository.deleteAll()
        companionApplicationRepository.deleteAll()
        companionMemberRepository.deleteAll()
        postRepository.deleteAll()
        userRepository.deleteAll()
    }

    init {
        extensions(SpringExtension())

        afterEach { cleanup() }

        given("잠금 없이 멤버십을 읽어 둔 트랜잭션이 있을 때") {
            `when`("그 사이 다른 트랜잭션이 강퇴를 커밋하고, 원 트랜잭션은 읽음 커서와 다른 칸 하나를 바꿔 커밋하면") {
                then("강퇴 상태와 읽음 커서 모두 이전 값으로 덮어써지지 않는다") {
                    val fixture = createPartyWithApplicant(asMember = true)

                    // The bulk cursor UPDATE leaves the managed row holding the old cursor; only a
                    // partial UPDATE keeps the unrelated write from flushing it (and the old status) back.
                    inTransaction {
                        val stale = preload(fixture)
                        inNewTransaction { preload(fixture).ban() }
                        chatReadCursorStore.advance(listOf(stale.id), LAST_READ_MESSAGE_ID)
                        // Any dirty column makes the stale instance flush; this one is the only other
                        // writable one, and as the same column it is the stale write that lands.
                        stale.statusChangedAt = UNRELATED_TIME
                    }

                    val stored = storedMembership(fixture) ?: error("membership missing")
                    stored.memberStatus shouldBe MemberStatus.BANNED
                    stored.lastReadMessageId shouldBe LAST_READ_MESSAGE_ID
                    stored.statusChangedAt shouldBe UNRELATED_TIME
                }
            }
        }

        given("AT-004-2 커서 저장소로 읽음 위치를 옮길 때") {
            fun advance(fixture: Fixture, messageId: Long): Int =
                inTransaction { chatReadCursorStore.advance(listOf(preload(fixture).id), messageId) }

            fun storedCursor(fixture: Fixture): Long? = storedMembership(fixture)?.lastReadMessageId

            `when`("아직 값이 없으면") {
                then("전달된 값으로 설정된다") {
                    val fixture = createPartyWithApplicant(asMember = true)

                    advance(fixture, LOWER_CURSOR) shouldBe 1
                    storedCursor(fixture) shouldBe LOWER_CURSOR
                }
            }

            `when`("더 큰 값이 들어오면") {
                then("갱신된다") {
                    val fixture = createPartyWithApplicant(asMember = true)
                    advance(fixture, LOWER_CURSOR)

                    advance(fixture, HIGHER_CURSOR) shouldBe 1
                    storedCursor(fixture) shouldBe HIGHER_CURSOR
                }
            }

            `when`("더 작거나 같은 값이 들어오면") {
                then("무시하고 기존 값을 유지한다") {
                    val fixture = createPartyWithApplicant(asMember = true)
                    advance(fixture, HIGHER_CURSOR)

                    advance(fixture, LOWER_CURSOR) shouldBe 0
                    advance(fixture, HIGHER_CURSOR) shouldBe 0
                    storedCursor(fixture) shouldBe HIGHER_CURSOR
                }
            }
        }

        given("승인 요청이 신청 행을 먼저 읽어 둔 상태일 때") {
            `when`("그 사이 같은 신청의 승인이 먼저 커밋되면(승인 연타)") {
                then("두 번째 승인은 재시도로 보고 인원 수를 한 번만 올린다") {
                    val fixture = createPartyWithApplicant(asMember = false)
                    actAs(fixture.host)
                    storedMembership(fixture) shouldBe null

                    inTransaction {
                        preloadApplication(fixture)
                        inNewTransaction {
                            companionService.approveJoinRequest(fixture.partyUuid, fixture.applicant.uuid)
                        }
                        companionService.approveJoinRequest(fixture.partyUuid, fixture.applicant.uuid)
                    }

                    storedMembership(fixture)?.memberStatus shouldBe MemberStatus.JOINED
                    storedApplication(fixture)?.status shouldBe ApplicationStatus.ACCEPTED
                    // The membership is born at the approval: its join time is the decision time.
                    storedMembership(fixture)?.joinedAt shouldBe storedApplication(fixture)?.statusChangedAt
                    storedJoined(fixture) shouldBe INITIAL_JOINED + 1
                }
            }

            `when`("그 사이 거절이 먼저 커밋되면") {
                then("승인은 신청 없음으로 거절되고 거절 상태와 인원 수가 그대로 남는다") {
                    val fixture = createPartyWithApplicant(asMember = false)
                    actAs(fixture.host)

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        inTransaction {
                            preloadApplication(fixture)
                            inNewTransaction {
                                companionService.rejectJoinRequest(fixture.partyUuid, fixture.applicant.uuid)
                            }
                            companionService.approveJoinRequest(fixture.partyUuid, fixture.applicant.uuid)
                        }
                    }

                    storedApplication(fixture)?.status shouldBe ApplicationStatus.REJECTED
                    storedMembership(fixture) shouldBe null
                    storedJoined(fixture) shouldBe INITIAL_JOINED
                }
            }

            `when`("그 사이 신청자가 신청 취소를 먼저 커밋하면") {
                then("승인은 신청 없음으로 거절되고 멤버십이 되살아나지 않는다") {
                    // Pins behavior only: H2's READ COMMITTED already shows the cancelled row to a
                    // plain re-query. The REPEATABLE READ case is CompanionMemberLockFreshReadDockerTest.
                    val fixture = createPartyWithApplicant(asMember = false)

                    shouldThrow<PartyJoinRequestNotFoundException> {
                        inTransaction {
                            preloadApplication(fixture)
                            actAs(fixture.applicant)
                            inNewTransaction { companionService.cancelJoinRequest(fixture.partyUuid) }
                            actAs(fixture.host)
                            companionService.approveJoinRequest(fixture.partyUuid, fixture.applicant.uuid)
                        }
                    }

                    storedStatuses(fixture) shouldBe listOf(ApplicationStatus.CANCELLED)
                    storedMembership(fixture) shouldBe null
                    storedJoined(fixture) shouldBe INITIAL_JOINED
                }
            }
        }
    }

    companion object {
        private const val INITIAL_JOINED = 1
        private const val CAPACITY = 4
        private const val TRIP_DAYS = 3L
        private const val LAST_READ_MESSAGE_ID = 42L
        private const val LOWER_CURSOR = 5L
        private const val HIGHER_CURSOR = 10L
        private val UNRELATED_TIME: Instant = Instant.parse("2026-01-01T00:00:00Z")
    }
}

private const val NICKNAME_LENGTH = 10
