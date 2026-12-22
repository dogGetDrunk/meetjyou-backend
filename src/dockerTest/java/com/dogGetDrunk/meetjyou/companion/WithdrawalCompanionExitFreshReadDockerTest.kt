package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.ConcurrentRequestConflictException
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewCountRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewLogRepository
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.UserStatus
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * AT-006-D: the withdrawal's batch post locks take no refresh, so they must read the committed rows
 * even after the withdrawal transaction has its REPEATABLE READ snapshot (it reads the user first).
 * (1) An approval committed after the snapshot into a party the user hosts alone turns the exit into a
 * hand-over, not a delete; (2) the user's own request approved after the snapshot sits in a party the
 * withdrawal did not lock, so it fails with 409 and rolls back. H2 is READ COMMITTED and cannot show either.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WithdrawalCompanionExitFreshReadDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var companionPlanMarkerRepository: CompanionPlanMarkerRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var chatParticipantRepository: ChatParticipantRepository
    @Autowired private lateinit var companionMemberRepository: CompanionMemberRepository
    @Autowired private lateinit var companionApplicationRepository: CompanionApplicationRepository
    @Autowired private lateinit var compPreferenceRepository: CompPreferenceRepository
    @Autowired private lateinit var postViewCountRepository: PostViewCountRepository
    @Autowired private lateinit var postViewLogRepository: PostViewLogRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }
    private val newTx by lazy {
        TransactionTemplate(transactionManager).also { it.propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW }
    }

    private val companionExitService by lazy {
        val chat = ChatParticipantService(
            chatParticipantRepository, chatMessageRepository, chatRoomRepository, userRepository,
            companionMemberRepository, mockk(relaxed = true),
        )
        val deleter = CompanionBulkDeleter(
            chat, chatRoomRepository, compPreferenceRepository, postViewCountRepository,
            postViewLogRepository, postRepository, companionApplicationRepository, companionMemberRepository,
            companionPlanMarkerRepository, companionPlanRepository, mockk(relaxed = true),
        )
        val processor = CompanionExitProcessor(
            companionApplicationRepository, chatRoomRepository, userRepository, deleter,
        )
        CompanionExitService(
            postRepository, companionMemberRepository, companionApplicationRepository, processor,
            CompanionExitEvents(chat, mockk(relaxed = true), mockk(relaxed = true)), mockk(relaxed = true),
        )
    }

    private class Seed(val leaver: User, val other: User, val party: Post)

    /** A party with [hostIsLeaver] deciding who hosts it; the other user has a pending request. */
    private fun seed(hostIsLeaver: Boolean): Seed = tx.execute {
        val leaver = userRepository.save(buildUser())
        val other = userRepository.save(buildUser())
        val (host, applicant) = if (hostIsLeaver) leaver to other else other to leaver
        val party = postRepository.save(buildParty(host))
        companionMemberRepository.save(CompanionMember(party, host, CompanionRole.HOST))
        companionApplicationRepository.save(CompanionApplication.submit(party, applicant, null))
        Seed(leaver, other, party)
    } ?: error("seed failed")

    /** What a concurrent approve commits: the application is accepted, a JOINED row appears, joined goes up. */
    private fun approveInAnotherTransaction(party: Post, applicant: User) = newTx.executeWithoutResult {
        val application = companionApplicationRepository
            .findFirstByPostLegacyPartyUuidAndApplicantUuidOrderByIdDesc(party.legacyPartyUuid, applicant.uuid)
            ?: error("application missing")
        application.accept()
        val locked = postRepository.findByLegacyPartyUuid(party.legacyPartyUuid) ?: error("party missing")
        companionMemberRepository.save(CompanionMember.acceptedMember(locked, applicant, Instant.now()))
        locked.joined += 1
    }

    private fun membership(party: Post, user: User): Pair<CompanionRole, MemberStatus>? =
        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, user.uuid)?.let { it.role to it.memberStatus }

    private fun buildUser(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return User(email = "$tag@example.com", nickname = "u$tag", authProvider = AuthProvider.KAKAO, externalId = tag)
    }

    private fun buildParty(host: User): Post {
        val now = Instant.now()
        return Post(
            itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
            destination = "Busan", joined = 1, capacity = CAPACITY, title = "Party",
        ).also { it.author = host }
    }

    companion object {
        private val mysql = SharedMySql.newDatabase()

        @JvmStatic
        @DynamicPropertySource
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
        }

        private const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"
        private const val TAG_LENGTH = 8
        private const val CAPACITY = 4
        private const val TRIP_DAYS = 3L
    }

    init {
        extensions(SpringExtension())

        given("회원 탈퇴 트랜잭션이 스냅샷을 만든 뒤, 혼자 파티장인 파티에 다른 신청자 승인이 커밋되면") {
            `when`("그 트랜잭션이 모든 파티에서 나가면") {
                then("승인을 반영해 파티는 남고 그 신청자가 HOST, joined는 1이다") {
                    val seed = seed(hostIsLeaver = true)

                    tx.executeWithoutResult {
                        val user = userRepository.findById(seed.leaver.id).orElseThrow()
                        approveInAnotherTransaction(seed.party, seed.other)
                        companionExitService.exitAllParties(user)
                    }

                    val party = postRepository.findByLegacyPartyUuid(seed.party.legacyPartyUuid) ?: error("party deleted from a stale read")
                    party.joined shouldBe 1
                    membership(seed.party, seed.other) shouldBe (CompanionRole.HOST to MemberStatus.JOINED)
                    membership(seed.party, seed.leaver) shouldBe (CompanionRole.MEMBER to MemberStatus.LEFT)
                }
            }
        }

        given("회원 탈퇴 트랜잭션이 스냅샷을 만든 뒤, 회원 본인의 대기 신청이 승인 커밋되면") {
            `when`("그 트랜잭션이 탈퇴 처리와 함께 모든 파티에서 나가면") {
                then("409 예외로 전체가 롤백되어 계정은 NORMAL, 승인된 멤버십은 JOINED 그대로다") {
                    val seed = seed(hostIsLeaver = false)

                    shouldThrow<ConcurrentRequestConflictException> {
                        tx.executeWithoutResult {
                            val user = userRepository.findById(seed.leaver.id).orElseThrow()
                            approveInAnotherTransaction(seed.party, seed.leaver)
                            companionExitService.exitAllParties(user)
                            user.withdraw(Instant.now())
                        }
                    }

                    userRepository.findById(seed.leaver.id).orElseThrow().status shouldBe UserStatus.NORMAL
                    membership(seed.party, seed.leaver) shouldBe (CompanionRole.MEMBER to MemberStatus.JOINED)
                    postRepository.findByLegacyPartyUuid(seed.party.legacyPartyUuid)?.joined shouldBe 2
                }
            }
        }
    }
}
