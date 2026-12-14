package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.place.PlaceSource
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * The completion snapshot of the largest plan the API accepts fits `party.plan_snapshot`: 200 markers,
 * each with a full-length name and memo and a store summary. MySQL only: H2 builds the column from the
 * entity and does not enforce MySQL's TEXT byte limit.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PlanSnapshotSizeDockerTest : BehaviorSpec() {

    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var partyRepository: PartyRepository
    @Autowired private lateinit var planRepository: PlanRepository
    @Autowired private lateinit var placeRepository: PlaceRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var markerRepository: MarkerRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var userPartyRepository: UserPartyRepository
    @Autowired private lateinit var partyApplications: PartyApplicationRepository
    @Autowired private lateinit var applicationInbox: ApplicationInboxRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager
    @Autowired private lateinit var jdbc: JdbcTemplate

    private val mapper = ObjectMapper().findAndRegisterModules()
    private val currentUserProvider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(transactionManager) }

    private val partyService by lazy {
        PartyService(
            partyRepository, postRepository, markerRepository, chatRoomRepository,
            mockk(relaxed = true), mockk(relaxed = true), userPartyRepository, partyApplications, applicationInbox,
            userRepository, mockk(relaxed = true), mapper, currentUserProvider, PlaceTestDoubles.regionCatalog(),
        )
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
        }

        private const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"

        // The app's pool keeps 50 idle connections per cached context, and every dockerTest context
        // shares one server with max_connections=500; this spec writes in one transaction at a time.
        private const val POOL_SIZE = 2
        private const val MAX_MARKERS = 200
        private const val MAX_PLACE = 100
        private const val MAX_MEMO = 500
        private const val STORE_COUNT = 10
        private const val TEXT_BYTES = 65_535
        private const val TRIP_DAYS = 3L

        // Korean: three bytes per character in utf8mb4, the worst case for the column's byte limit.
        private fun korean(length: Int) = "가".repeat(length)
    }

    private fun store(): Place = Place(
        source = PlaceSource.SBIZ, sourceKey = UUID.randomUUID().toString().take(20), name = korean(200),
        branchName = korean(100), searchName = "가게", categoryCode = "I21201", categoryName = korean(50),
        regionCode = "11", roadAddress = korean(200), lat = 37.5, lng = 127.0, active = true,
    )

    private fun seed(): Pair<User, UUID> = tx.execute {
        val tag = UUID.randomUUID().toString().take(8)
        val host = userRepository.save(User(null, "u$tag", AuthProvider.KAKAO, tag))
        val start = Instant.now().plus(1, ChronoUnit.DAYS)
        val finish = start.plus(TRIP_DAYS, ChronoUnit.DAYS)
        val plan = planRepository.save(Plan("계획", start, finish, "서울", 37.5, 127.0, owner = host))
        val stores = placeRepository.saveAll(List(STORE_COUNT) { store() })
        markerRepository.saveAll(
            List(MAX_MARKERS) { i ->
                val marker = Marker(37.5, 127.0, start, 1, i, korean(MAX_PLACE), korean(MAX_MEMO), plan)
                marker.pointAt(stores[i % STORE_COUNT], null)
                marker
            },
        )
        val party = Party(
            itinStart = start, itinFinish = finish, destination = "서울", joined = 1, capacity = 4, name = "Party",
        )
        party.plan = plan
        partyRepository.save(party)
        userPartyRepository.save(UserParty(party, host, PartyRole.HOST))
        host to party.uuid
    } ?: error("seed failed")

    init {
        extensions(SpringExtension())

        given("마커 200개마다 최대 길이 이름, 메모, 가게 요약이 붙은 계획서의 파티") {
            then("파티를 종료하면 스냅샷이 저장되고, 다시 읽으면 마커 200개와 가게 주소가 그대로다") {
                val (host, partyUuid) = seed()
                every { currentUserProvider.uuid } returns host.uuid

                tx.executeWithoutResult { partyService.completeParty(partyUuid) }

                val stored = tx.execute { partyRepository.findByUuid(partyUuid)?.planSnapshot } ?: error("no snapshot")
                stored.toByteArray().size shouldBeGreaterThan TEXT_BYTES
                val snapshot = mapper.readValue(stored, GetPlanResponse::class.java)
                snapshot.markers.size shouldBe MAX_MARKERS
                snapshot.markers.all { it.placeDetail?.roadAddress == korean(200) } shouldBe true
                jdbc.queryForObject(
                    """SELECT data_type FROM information_schema.columns
                       WHERE table_schema = DATABASE() AND table_name = 'party' AND column_name = 'plan_snapshot'""",
                    String::class.java,
                ) shouldBe "mediumtext"
            }
        }
    }
}
