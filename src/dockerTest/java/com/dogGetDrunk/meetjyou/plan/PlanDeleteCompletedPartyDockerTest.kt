package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.MeetjyouApplication
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.party.PartyService
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostService
import com.dogGetDrunk.meetjyou.support.SharedMySql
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
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

/**
 * AT-005: deleting a plan detaches it from its party and post with one bulk UPDATE. A completed
 * party's post keeps isPlanPublic, so outsiders still see the completion snapshot in the party
 * detail, the party plan and the post; an in-progress party's post loses it as before. MySQL only:
 * the change is a JPQL bulk UPDATE with a correlated subquery, which H2 passing does not prove.
 */
// The application class by name: this package also holds a DataJpaTest's nested configuration,
// which a plain @SpringBootTest would pick up instead.
@SpringBootTest(
    classes = [MeetjyouApplication::class],
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    SimpMessagingTemplate::class,
    CurrentUserProvider::class,
)
class PlanDeleteCompletedPartyDockerTest : BehaviorSpec() {
    @Autowired private lateinit var planService: PlanService
    @Autowired private lateinit var partyService: PartyService
    @Autowired private lateinit var postService: PostService
    @Autowired private lateinit var currentUserProvider: CurrentUserProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PartyRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var plans: PlanRepository
    @Autowired private lateinit var markers: MarkerRepository
    @Autowired private lateinit var memberships: UserPartyRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

    private class Seed(val host: UUID, val outsider: UUID, val party: UUID, val post: UUID, val plan: UUID)

    private fun user(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return users.save(
            User(email = "$tag@example.com", nickname = "u$tag", authProvider = AuthProvider.KAKAO, externalId = tag),
        )
    }

    // A host-owned plan with one marker, linked to the party and to its public post.
    private fun seed(): Seed = tx.execute {
        val host = user()
        val outsider = user()
        val plan = plans.save(Plan("Plan", START, FINISH, LOCATION, 0.0, 0.0, owner = host))
        markers.save(Marker(0.0, 0.0, START, 1, 0, "Marker", plan = plan))
        val party = Party(
            itinStart = START, itinFinish = FINISH, destination = LOCATION,
            joined = 1, capacity = CAPACITY, name = "Party",
        )
        party.plan = plan
        parties.save(party)
        memberships.save(UserParty(party, host, PartyRole.HOST))
        val post = Post(party, false, "Title", "content")
        post.author = host
        post.plan = plan
        post.isPlanPublic = true
        posts.save(post)
        Seed(host.uuid, outsider.uuid, party.uuid, post.uuid, plan.uuid)
    } ?: error("seed failed")

    private fun <T> asUser(userUuid: UUID, block: () -> T): T {
        Mockito.`when`(currentUserProvider.uuid).thenReturn(userUuid)
        return block()
    }

    private data class OutsiderView(val detailSnapshot: Any?, val partyPlan: Any?, val postPlan: Any?)

    private fun outsiderView(seed: Seed): OutsiderView = asUser(seed.outsider) {
        OutsiderView(
            detailSnapshot = partyService.getPartyByUuid(seed.party).planSnapshot,
            partyPlan = partyService.getPartyPlan(seed.party),
            postPlan = postService.getPostByUuid(seed.post).plan,
        )
    }

    private fun postFlag(seed: Seed): Boolean? = tx.execute { posts.findByUuid(seed.post)?.isPlanPublic }

    init {
        extensions(SpringExtension())

        Given("종료된 파티의 모집글이 계획서를 공개하고 있을 때") {
            When("계획서 주인이 계획서를 지우면") {
                Then("파티원이 아닌 사용자는 파티 상세, 파티 계획서, 모집글에서 스냅샷을 그대로 본다") {
                    val seed = seed()
                    asUser(seed.host) { partyService.completeParty(seed.party) }
                    val before = outsiderView(seed)
                    before.detailSnapshot.shouldNotBeNull()
                    before.postPlan.shouldNotBeNull()

                    asUser(seed.host) { planService.deletePlan(seed.plan) }

                    outsiderView(seed) shouldBe before
                    postFlag(seed) shouldBe true
                }
            }
        }

        Given("진행 중인 파티의 모집글이 계획서를 공개하고 있을 때") {
            When("계획서 주인이 계획서를 지우면") {
                Then("모집글의 공개 설정이 지워지고 모집글에 계획서가 보이지 않는다") {
                    val seed = seed()

                    asUser(seed.host) { planService.deletePlan(seed.plan) }

                    postFlag(seed).shouldBeNull()
                    asUser(seed.outsider) { postService.getPostByUuid(seed.post).plan }.shouldBeNull()
                }
            }
        }
    }

    companion object {
        private const val TAG_LENGTH = 8
        private const val CAPACITY = 4
        private const val LOCATION = "Busan"
        private val START = Instant.parse("2030-05-01T00:00:00Z")
        private val FINISH = Instant.parse("2030-05-03T00:00:00Z")
        private val mysql = SharedMySql.newDatabase()

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
        }
    }
}
