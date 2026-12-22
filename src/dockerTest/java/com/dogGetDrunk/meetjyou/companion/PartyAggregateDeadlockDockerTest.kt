package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipant
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.PlanService
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.SqlPausePoint
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * A host links their personal plan to a party while deleting that same plan. Linking copies the plan
 * into the party's own plan with plain reads, so neither side takes a lock the other needs: whichever
 * order the two commit in, both succeed and the party keeps the copy it took. The personal plan and the
 * party plan share no row, so the plan-switch ↔ plan-delete deadlock that a shared link used to cause
 * (#165, #201) cannot happen. Each scenario stops one side right before one SQL statement
 * (SqlPausePoint) and runs the other to its commit, which makes that interleaving deterministic.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PartyAggregateDeadlockDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var partyRepository: PartyRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var planRepository: PlanRepository
    @Autowired private lateinit var markerRepository: MarkerRepository
    @Autowired private lateinit var placeRepository: PlaceRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var companionPlanMarkerRepository: CompanionPlanMarkerRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var chatParticipantRepository: ChatParticipantRepository
    @Autowired private lateinit var companionMemberRepository: CompanionMemberRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val log = LoggerFactory.getLogger(javaClass)
    private val currentUserUuid = ThreadLocal<UUID>()
    private val currentUserProvider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(transactionManager) }

    private val companionInfoService by lazy {
        CompanionInfoService(
            partyRepository, postRepository, planRepository,
            CompanionPlanReader(companionPlanRepository, companionPlanMarkerRepository, PlaceTestDoubles.regionCatalog()),
            CompanionPlanLinker(markerRepository, placeRepository, companionPlanRepository, companionPlanMarkerRepository),
            companionMemberRepository, userRepository, chatRoomRepository, currentUserProvider, mockk(relaxed = true),
            PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
        )
    }

    private val planService by lazy {
        PlanService(
            planRepository, markerRepository, userRepository,
            currentUserProvider, mockk(relaxed = true), PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
        )
    }

    // oldCompanionPlan = the party's plan before the switch; source = the host's personal plan it switches to.
    private class Seed(
        val host: User, val partyUuid: UUID, val postUuid: UUID,
        val oldCompanionPlan: UUID, val source: UUID, val sourceMarkerId: Long,
    )

    private fun seed(): Seed = tx.execute {
        val host = userRepository.save(buildUser())
        val member = userRepository.save(buildUser())
        val source = planRepository.save(buildPlan(host))
        val marker = markerRepository.save(Marker(0.0, 0.0, source.itinStart, 1, 0, "Marker", plan = source))
        val party = partyRepository.save(buildParty())
        val oldCompanionPlan = companionPlanRepository.save(CompanionPlan("Plan", LOCATION, 0.0, 0.0, party = party))
        companionMemberRepository.save(CompanionMember(party, host, CompanionRole.HOST))
        companionMemberRepository.save(CompanionMember(party, member, CompanionRole.MEMBER))
        val room = chatRoomRepository.save(ChatRoom(party = party))
        chatParticipantRepository.save(ChatParticipant(user = host, room = room))
        chatParticipantRepository.save(ChatParticipant(user = member, room = room))
        val post = postRepository.save(buildPost(party, host))
        Seed(host, party.uuid, post.uuid, oldCompanionPlan.uuid, source.uuid, marker.id)
    } ?: error("seed failed")

    private fun buildUser(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return User(email = "$tag@example.com", nickname = "u$tag", authProvider = AuthProvider.KAKAO, externalId = tag)
    }

    private fun buildPlan(owner: User): Plan {
        val now = Instant.now()
        return Plan(
            title = "Plan", itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
            destination = LOCATION, centerLat = 0.0, centerLng = 0.0, owner = owner,
        )
    }

    private fun buildParty(): Party {
        val now = Instant.now()
        return Party(
            itinStart = now.plus(1, ChronoUnit.DAYS), itinFinish = now.plus(TRIP_DAYS, ChronoUnit.DAYS),
            destination = LOCATION, joined = 2, capacity = CAPACITY, name = "Party",
        )
    }

    private fun buildPost(party: Party, author: User): Post {
        val post = Post(party = party, isInstant = false, title = "Title", content = "content")
        post.author = author
        post.isPlanPublic = true
        return post
    }

    private fun switchToSource(seed: Seed): () -> Unit {
        val party = partyRepository.findByUuid(seed.partyUuid) ?: error("party missing")
        val request = UpdatePartyInfoRequest(
            capacity = party.capacity, itinStart = party.itinStart, itinFinish = party.itinFinish,
            location = party.destination, planUuid = seed.source,
        )
        return { companionInfoService.updatePartyInfo(seed.partyUuid, request) }
    }

    /** Holder runs until right before [pauseBeforeSql]; intruder then runs to commit before the holder resumes. */
    private fun interleave(pauseBeforeSql: String, holder: Pair<User, () -> Unit>, intruder: Pair<User, () -> Unit>): Pair<Result<Unit>, Result<Unit>> {
        val point = SqlPausePoint.Point(pauseBeforeSql)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val holderDone = executor.submit<Result<Unit>> {
                SqlPausePoint.arm(point)
                try { runAs(holder.first, holder.second) } finally { SqlPausePoint.disarm() }
            }
            point.reached.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
            val intruderResult = runAs(intruder.first, intruder.second)
            point.release.countDown()
            return holderDone.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to intruderResult
        } finally {
            point.release.countDown()
            executor.shutdownNow()
        }
    }

    private fun runAs(user: User, block: () -> Unit): Result<Unit> = runCatching {
        currentUserUuid.set(user.uuid)
        tx.executeWithoutResult { block() }
    }

    private fun describe(result: Result<Unit>): String =
        result.exceptionOrNull()?.let { error -> generateSequence(error) { it.cause }.joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message}" } }
            ?: "success"

    // The party now holds one copy with the source's marker; the old party plan, the source and its marker are gone.
    private fun assertCopiedAndSourceDeleted(seed: Seed) {
        val companionPlan = tx.execute { companionPlanRepository.findByPartyUuid(seed.partyUuid) }.shouldNotBeNull()
        companionPlan.uuid shouldNotBe seed.oldCompanionPlan
        companionPlan.uuid shouldNotBe seed.source
        companionPlanRepository.findByUuid(seed.oldCompanionPlan).shouldBeNull()
        val copied = tx.execute {
            companionPlanMarkerRepository.findAllByCompanionPlanUuidOrderByDayNumAscIdxAsc(companionPlan.uuid).map { it.place }
        }
        copied shouldBe listOf("Marker")
        tx.execute { postRepository.findByUuid(seed.postUuid)?.isPlanPublic } shouldBe true
        planRepository.findByUuid(seed.source).shouldBeNull()
        markerRepository.existsById(seed.sourceMarkerId) shouldBe false
    }

    companion object {
        private val mysql = SharedMySql.newDatabase()

        @JvmStatic
        @DynamicPropertySource
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.datasource.hikari.minimum-idle") { POOL_SIZE }
            registry.add("spring.jpa.properties.hibernate.session_factory.statement_inspector") { SqlPausePoint::class.java.name }
        }

        private const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"
        private const val POOL_SIZE = 5
        private const val TAG_LENGTH = 8
        private const val CAPACITY = 4
        private const val TRIP_DAYS = 3L
        private const val LOCATION = "Busan"
        private const val TIMEOUT_SECONDS = 30L
        private const val INSERT_PARTY_PLAN = "insert into party_plan "
        private const val DELETE_PLAN = "delete from plan "
    }

    init {
        extensions(SpringExtension())

        beforeSpec {
            every { currentUserProvider.uuid } answers { currentUserUuid.get() }
            every { currentUserProvider.user } answers {
                userRepository.findByUuid(currentUserUuid.get()) ?: error("user missing")
            }
        }

        given("호스트가 파티 계획서를 자기 계획서로 바꾸는 중일 때") {
            `when`("사본을 저장하기 직전에 같은 호스트가 그 원본을 삭제해 커밋하면") {
                then("둘 다 성공하고 파티는 앞서 읽은 원본의 사본을 갖는다") {
                    val seed = seed()
                    // The switch has read the source and its markers but written no copy yet.
                    val (switchResult, deleteResult) = interleave(
                        pauseBeforeSql = INSERT_PARTY_PLAN,
                        holder = seed.host to switchToSource(seed),
                        intruder = seed.host to { planService.deletePlan(seed.source) },
                    )
                    log.info("switch={} / delete={}", describe(switchResult), describe(deleteResult))

                    switchResult.exceptionOrNull().shouldBeNull()
                    deleteResult.exceptionOrNull().shouldBeNull()
                    assertCopiedAndSourceDeleted(seed)
                }
            }
        }

        given("호스트가 자기 계획서를 삭제하는 중일 때") {
            `when`("원본 행을 지우기 직전에 같은 호스트가 그 계획서를 파티에 연결해 커밋하면") {
                then("연결은 삭제를 기다리지 않고 성공하며 삭제도 성공한다") {
                    val seed = seed()
                    // The delete holds the source's marker rows, already deleted but not committed; the copy
                    // reads the committed markers without a lock, so it neither waits nor misses them.
                    val (deleteResult, switchResult) = interleave(
                        pauseBeforeSql = DELETE_PLAN,
                        holder = seed.host to { planService.deletePlan(seed.source) },
                        intruder = seed.host to switchToSource(seed),
                    )
                    log.info("delete={} / switch={}", describe(deleteResult), describe(switchResult))

                    switchResult.exceptionOrNull().shouldBeNull()
                    deleteResult.exceptionOrNull().shouldBeNull()
                    assertCopiedAndSourceDeleted(seed)
                }
            }
        }
    }
}
