package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitProbe
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpMethod
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles

/** The companion lists load rooms, plans and application times per page, not per companion. */
// Same context settings as TravelDestinationApiIntegrationTest on purpose: one cached context.
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=$TRAVEL_DESTINATION_H2_URL", "spring.jpa.properties.hibernate.generate_statistics=true",
    ],
)
@ActiveProfiles("test")
@Import(CountingTourConfig::class)
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionListQueryCountIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var context: ConfigurableApplicationContext
    @Autowired private lateinit var companionListService: CompanionListService
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory

    private val seeder by lazy { CompanionExitSeeder(context) }
    private val probe by lazy { CompanionExitProbe(rest, jwt, jdbc, context) }

    /** A user hosting [count] listed companions, each with its own chat room and plan copy. */
    private fun hostOf(count: Int): User {
        val host = seeder.user()
        repeat(count) {
            val party = seeder.party(joinedCount = 1)
            seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
            seeder.room(party, listOf(host))
            seeder.linkPlan(party, seeder.plan(host, START, FINISH, emptyList()))
            seeder.post(party, host)
        }
        return host
    }

    // The counter covers the whole context, so a scheduled job can add to one run but not to every run.
    private fun statements(block: () -> Unit): Long {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        return (1..RUNS).minOf {
            val before = statistics.prepareStatementCount
            block()
            statistics.prepareStatementCount - before
        }
    }

    init {
        extensions(SpringExtension())

        given("동행이 1개인 호스트와 4개인 호스트") {
            val one = hostOf(1)
            val many = hostOf(MANY)

            then("내 동행 목록의 SQL 문 수가 같다") {
                fun myList(user: User) = probe.ok(probe.call(HttpMethod.GET, "/users/me/companions", user))

                statements { myList(many) } shouldBe statements { myList(one) }
            }
            then("관리자용 유저별 목록의 SQL 문 수가 같다") {
                fun userList(user: User, size: Int) {
                    companionListService.getCompanionsByUserUuid(user.uuid, PageRequest.of(0, PAGE_SIZE))
                        .content.size shouldBe size
                }

                statements { userList(many, MANY) } shouldBe statements { userList(one, 1) }
            }
            then("관리자용 전체 목록의 SQL 문 수가 쪽 크기와 상관없이 같다") {
                fun fullList(size: Int) {
                    companionListService.getAllCompanions(PageRequest.of(0, size)).content.size shouldBe size
                }

                statements { fullList(MANY) } shouldBe statements { fullList(1) }
            }
        }
    }

    private companion object {
        const val MANY = 4
        const val RUNS = 3
        const val PAGE_SIZE = 20
        val START = CompanionExitSeeder.kst(11, 14)
        val FINISH = CompanionExitSeeder.kst(11, 16)
    }
}
