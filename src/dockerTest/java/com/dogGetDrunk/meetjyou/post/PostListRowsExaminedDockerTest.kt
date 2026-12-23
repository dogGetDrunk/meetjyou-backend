package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.dto.GetPostResponse
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.support.MySqlDatabase
import com.dogGetDrunk.meetjyou.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The post lists show one page, so the rows MySQL examines for them must follow the page size, not the
 * table size. With an empty plan table MySQL 8.0 joins plan by hash join and then reads and sorts every
 * post to find the newest page (measured: about five rows examined per post in the table, every call).
 * Rows examined come from performance_schema's per-digest totals of this spec's own database, so other
 * specs on the shared server do not count.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PostListRowsExaminedDockerTest : BehaviorSpec() {
    @SpringBootConfiguration
    @EntityScan(basePackages = [BASE_PACKAGE])
    @EnableJpaRepositories(basePackages = [BASE_PACKAGE])
    class Config

    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var companionPlanMarkerRepository: CompanionPlanMarkerRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var rooms: ChatRoomRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository
    @Autowired private lateinit var companionApplications: CompanionApplicationRepository
    @Autowired private lateinit var applicationInbox: ApplicationInboxRepository
    @Autowired private lateinit var compPreferences: CompPreferenceRepository
    @Autowired private lateinit var preferences: PreferenceRepository
    @Autowired private lateinit var manager: PlatformTransactionManager
    @Autowired private lateinit var jdbc: JdbcTemplate
    private val provider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(manager) }
    private val companionPlanReader by lazy {
        CompanionPlanReader(companionPlanRepository, companionPlanMarkerRepository, PlaceTestDoubles.regionCatalog())
    }
    private val companionService by lazy {
        CompanionService(parties, companionPlanReader, rooms, mockk(relaxed = true), mockk(relaxed = true),
            memberships, companionApplications, applicationInbox, users, mockk(relaxed = true),
            provider, PlaceTestDoubles.regionCatalog())
    }
    private val service by lazy {
        PostService(posts, users, compPreferences, preferences, companionService, companionPlanReader, memberships,
            mockk(relaxed = true), provider, rooms, mockk(relaxed = true), PlaceTestDoubles.regionCatalog())
    }
    private lateinit var viewer: UUID
    private lateinit var busyHost: UUID
    // Post ids, newest first (created_at is rewritten to one distinct second per post, newest = highest id).
    private lateinit var newestFirst: List<Long>
    private lateinit var busyNewestFirst: List<Long>

    private fun user(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return users.save(User(email = null, nickname = "r$tag", authProvider = AuthProvider.KAKAO, externalId = tag))
    }

    private fun hostedPost(host: User): Long {
        val party = Post(
            itinStart = START, itinFinish = FINISH, destination = LOCATION,
            joined = 1, capacity = CAPACITY, title = "Party",
        )
        party.author = host
        parties.save(party)
        memberships.save(CompanionMember(party, host, CompanionRole.HOST))
        val post = party.also { it.publish(host, "title", "content", isInstant = false) }
        return posts.save(post).id
    }

    private fun seed() {
        tx.executeWithoutResult {
            viewer = user().uuid
            val busy = user()
            busyHost = busy.uuid
            // The busy host's posts are written first, so they are the oldest: a plan that walks the
            // created_at index and probes each post's host would have to pass every other post first.
            busyNewestFirst = List(BUSY_HOST_POSTS) { hostedPost(busy) }.reversed()
            repeat(OTHER_POSTS) { hostedPost(user()) }
        }
        // One distinct second per post, newest = highest id, so the expected order is known.
        jdbc.update("UPDATE post SET created_at = TIMESTAMPADD(SECOND, id, ?)", BASE_TIME)
        // Private posts among the newest: the page must not read past them one by one.
        jdbc.update("UPDATE post SET is_public = FALSE ORDER BY id DESC LIMIT ?", PRIVATE_POSTS)
        jdbc.execute("ANALYZE TABLE post, plan, user, place, companion_member")
        newestFirst = jdbc.queryForList(
            "SELECT id FROM post WHERE is_public = TRUE ORDER BY created_at DESC, id DESC", Long::class.java,
        )
    }

    private fun page(number: Int, sort: Sort = NEWEST) = PageRequest.of(number, PAGE_SIZE, sort)

    private fun ids(result: Page<GetPostResponse>): List<UUID> = result.content.map { it.uuid }

    // The service is built by hand (no proxy), so its read-only transaction is opened here.
    private fun <T : Any> read(block: () -> T): T = tx.execute { block() } ?: error("no result")

    private fun uuidsOf(postIds: List<Long>): List<UUID> {
        val byId = posts.findAllById(postIds).associate { it.id to it.uuid }
        return postIds.map { byId.getValue(it) }
    }

    init {
        extensions(SpringExtension())
        beforeSpec {
            seed()
            every { provider.uuid } answers { viewer }
        }

        given("AT-001 계획 테이블이 비어 있고 글이 페이지보다 훨씬 많을 때") {
            `when`("전체 모집글 목록 한 페이지를 읽으면") {
                then("글 쿼리가 읽는 행이 페이지 크기만큼으로 묶인다") {
                    val examined = rowsExamined(mysql) { read { service.getAllPosts(page(0)) } }
                    examined.page shouldBeLessThanOrEqual MAX_ROWS_ALL_POSTS
                    examined.count shouldBeLessThanOrEqual newestFirst.size.toLong()
                }
            }
        }

        given("AT-002 다른 글이 많고 파티장 한 명이 파티 몇 개를 이끌 때") {
            `when`("그 파티장의 모집글 목록 한 페이지를 읽으면") {
                then("글 쿼리가 읽는 행이 페이지 크기만큼으로 묶인다") {
                    val examined = rowsExamined(mysql) { read { service.getPostsByHostUuid(busyHost, page(0)) } }
                    (examined.page + examined.count) shouldBeLessThanOrEqual MAX_ROWS_HOST_LIST
                }
            }
        }

        given("AT-003 전체 모집글 목록을 페이지로 읽을 때") {
            `when`("기본 정렬(작성 시각 내림차순)로 첫 두 페이지와 끝 너머 페이지를 읽으면") {
                then("최신 순서대로 겹침 없이 이어지고, 전체 개수가 유지되며, 끝 너머는 비어 있다") {
                    val first = read { service.getAllPosts(page(0)) }
                    val second = read { service.getAllPosts(page(1)) }
                    val beyond = read { service.getAllPosts(page(newestFirst.size / PAGE_SIZE + 1)) }
                    ids(first) shouldContainExactly uuidsOf(newestFirst.take(PAGE_SIZE))
                    ids(second) shouldContainExactly uuidsOf(newestFirst.drop(PAGE_SIZE).take(PAGE_SIZE))
                    first.totalElements shouldBe newestFirst.size.toLong()
                    beyond.content.shouldBeEmpty()
                    beyond.totalElements shouldBe newestFirst.size.toLong()
                }
            }
            `when`("장소가 없는 파티의 글들을 파티 장소 이름으로 정렬해 읽으면") {
                then("장소 없는 파티의 글도 빠지지 않고 한 페이지가 찬다") {
                    val result = read { service.getAllPosts(page(0, Sort.by("party.place.name"))) }
                    result.content shouldHaveSize PAGE_SIZE
                    result.totalElements shouldBe newestFirst.size.toLong()
                }
            }
        }

        given("AT-003 파티장 모집글 목록을 읽을 때") {
            `when`("파티장이 이끄는 파티가 페이지보다 많으면") {
                then("그 파티장의 글만 최신 순으로 나오고 전체 개수는 그 파티장의 글 수다") {
                    val result = read { service.getPostsByHostUuid(busyHost, page(0)) }
                    result.totalElements shouldBe BUSY_HOST_POSTS.toLong()
                    ids(result) shouldContainExactly uuidsOf(busyNewestFirst.take(PAGE_SIZE))
                }
            }
            `when`("장소가 없는 파티의 글들을 파티 장소 이름으로 정렬해 읽으면") {
                then("그 파티장의 글로 한 페이지가 찬다") {
                    val result = read { service.getPostsByHostUuid(busyHost, page(0, Sort.by("party.place.name"))) }
                    result.content shouldHaveSize PAGE_SIZE
                    result.totalElements shouldBe BUSY_HOST_POSTS.toLong()
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newDatabase()

        @JvmStatic @DynamicPropertySource
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.datasource.hikari.minimum-idle") { POOL_SIZE }
        }

        private const val BASE_PACKAGE = "com.dogGetDrunk.meetjyou"

        // The app's pool keeps 50 idle connections per cached context, and every dockerTest context
        // shares one server with max_connections=500; this spec reads in one transaction at a time.
        private const val POOL_SIZE = 2
        private const val TAG_LENGTH = 8
        private const val OTHER_POSTS = 300
        private const val BUSY_HOST_POSTS = 15
        private const val PRIVATE_POSTS = 100
        private const val PAGE_SIZE = 10
        // Per statement: id page <= page size + 1 index entries, fetch <= 5 rows per item (post, party,
        // author, place, party plan). The all-posts count has its own limit, one index entry per post: it
        // filters on hidden and is_public, so MySQL reports the entries it reads (an unfiltered COUNT reports none).
        private const val MAX_ROWS_ALL_POSTS = 6L * 10
        // Id page <= 1 user + k memberships + k posts, fetch <= 5 per item, count <= 1 + 2k (k = 15 parties).
        private const val MAX_ROWS_HOST_LIST = 5L * 10 + 4 * 15 + 2
        private const val CAPACITY = 4
        private const val LOCATION = "Seoul"
        private const val BASE_TIME = "2026-01-01 00:00:00"
        private val START: Instant = Instant.now().plus(30, ChronoUnit.DAYS)
        private val FINISH: Instant = START.plus(3, ChronoUnit.DAYS)
        private val NEWEST: Sort = Sort.by(Sort.Direction.DESC, "createdAt")
    }
}

private const val POST_STATEMENT_TOTALS = """
    SELECT COALESCE(SUM(COUNT_STAR), 0),
        COALESCE(SUM(IF(DIGEST_TEXT LIKE 'SELECT COUNT %', 0, SUM_ROWS_EXAMINED)), 0),
        COALESCE(SUM(IF(DIGEST_TEXT LIKE 'SELECT COUNT %', SUM_ROWS_EXAMINED, 0)), 0)
    FROM performance_schema.events_statements_summary_by_digest
    WHERE SCHEMA_NAME = ? AND DIGEST_TEXT LIKE '%FROM `post` %'
"""

private const val RESET_DIGESTS = "TRUNCATE performance_schema.events_statements_summary_by_digest"

private data class StatementTotals(val statements: Long, val examined: RowsExamined)

private data class RowsExamined(val page: Long, val count: Long)

// Rows examined by statements reading the post table in this spec's database while [block] runs.
// Fails when no such statement was counted, so a filter that stops matching can't pass by measuring 0.
// The digest table holds a fixed number of digests for the whole server and every spec's database adds
// its own, so late in a full run it is full and new digests are not counted: it is emptied first. Specs
// run one at a time, and the only other reader (JdbcSessionStateRoundTripDockerTest) empties it too.
private fun rowsExamined(mysql: MySqlDatabase, block: () -> Unit): RowsExamined {
    mysql.rootConnection().use { connection -> connection.createStatement().use { it.execute(RESET_DIGESTS) } }
    val before = postStatementTotals(mysql)
    block()
    val after = postStatementTotals(mysql)
    (after.statements - before.statements) shouldBeGreaterThan 0L
    return RowsExamined(
        page = after.examined.page - before.examined.page,
        count = after.examined.count - before.examined.count,
    )
}

private fun postStatementTotals(mysql: MySqlDatabase): StatementTotals =
    mysql.rootConnection().use { connection ->
        connection.prepareStatement(POST_STATEMENT_TOTALS).use { statement ->
            statement.setString(1, mysql.name)
            statement.executeQuery().use { rows ->
                rows.next()
                StatementTotals(rows.getLong(1), RowsExamined(rows.getLong(2), rows.getLong(3)))
            }
        }
    }
