package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.system.measureNanoTime
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/** One-off measurement, removed before merge. */
@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TmpKeywordTimingDockerTest : BehaviorSpec() {
    @SpringBootConfiguration
    @EntityScan(basePackages = ["com.dogGetDrunk.meetjyou"])
    @EnableJpaRepositories(basePackages = ["com.dogGetDrunk.meetjyou"])
    class Config

    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var jdbc: JdbcTemplate

    private fun median(conditions: PostListConditions, named: NamedPostSort?): String {
        val page = PageRequest.of(0, 10, Sort.by("createdAt", "id").descending())
        val runs = List(6) {
            measureNanoTime { posts.searchPageIds(conditions, named, Instant.now(), page) } / 1_000_000.0
        }.drop(1).sorted()
        return "%.1f ms".format(runs[2])
    }

    init {
        extensions(SpringExtension())
        given("20,000 posts") {
            then("measure") {
                val author = users.save(User(email = null, nickname = "tm", authProvider = AuthProvider.KAKAO, externalId = "tm"))
                val start = Instant.now().plus(9, ChronoUnit.DAYS)
                val first = Post(start, start, "제주 서귀포", 1, 4, "제주 한달살기 같이해요")
                first.publish(author, "제주 한달살기 같이해요", "가나다라마바사아자차".repeat(30), false)
                posts.save(first)
                val columns = jdbc.queryForList(
                    "SELECT column_name FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'post'",
                    String::class.java,
                ).filter { it !in setOf("id", "uuid", "legacy_party_uuid") }.joinToString()
                while (posts.count() < 20_000) {
                    jdbc.update(
                        "INSERT INTO post (uuid, legacy_party_uuid, $columns) SELECT UUID(), UUID(), $columns FROM post LIMIT ?",
                        20_000 - posts.count(),
                    )
                }
                jdbc.execute("ANALYZE TABLE post")
                val none = PostListConditions(keyword = PostKeyword("없는검색어", emptySet()))
                val filter = PostListConditions(preferences = mapOf(PreferenceType.GENDER to listOf("F")))
                println("KEYWORD_TIMING posts=${posts.count()} no-match=${median(none, null)} " +
                    "gender=${median(filter, null)} views=${median(PostListConditions(), NamedPostSort.VIEWS)} " +
                    "deadline=${median(PostListConditions(), NamedPostSort.DEADLINE)}")
                posts.count() shouldBe 20_000L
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
            registry.add("spring.datasource.hikari.maximum-pool-size") { 2 }
            registry.add("spring.datasource.hikari.minimum-idle") { 2 }
        }
    }
}
