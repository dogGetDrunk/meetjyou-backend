package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEvent
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventType
import com.dogGetDrunk.meetjyou.chat.message.ChatMessage
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.event.EventListener
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A read cursor only moves forward. Two overlapping cursor writes used to load the row, compare and
 * flush: the one committing last won even with the smaller value, and both sent a read event.
 */
@SpringBootTest(
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@Import(ReadCursorMonotonicDockerTest.ReadEventRecorderConfig::class)
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    SimpMessagingTemplate::class,
)
class ReadCursorMonotonicDockerTest : BehaviorSpec() {
    @Autowired private lateinit var chatReadService: ChatReadService
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var rooms: ChatRoomRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository
    @Autowired private lateinit var messages: ChatMessageRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var transactionManager: PlatformTransactionManager
    @Autowired private lateinit var readEvents: ReadEventRecorder

    private val tx by lazy { TransactionTemplate(transactionManager) }

    /** Read events as published inside the writing transaction (before any commit). */
    class ReadEventRecorder {
        val events = ConcurrentLinkedQueue<ChatRoomEvent>()

        @EventListener
        fun on(event: ChatRoomEvent) {
            if (event.type == ChatRoomEventType.CHAT_READ_UPDATED) events.add(event)
        }
    }

    @TestConfiguration
    class ReadEventRecorderConfig {
        @Bean
        fun readEventRecorder() = ReadEventRecorder()
    }

    private data class Fixture(
        val roomUuid: UUID,
        val partyUuid: UUID,
        val readerUuid: UUID,
        val readerMembershipId: Long,
        val olderId: Long,
        val newerId: Long,
    )

    private fun seed(): Fixture = tx.execute {
        val writerTag = UUID.randomUUID().toString().take(TAG_LENGTH)
        val writer = users.save(User("$writerTag@example.com", "w$writerTag", AuthProvider.KAKAO, "ext-$writerTag"))
        val post = parties.save(
            Post(
                itinStart = Instant.now(), itinFinish = Instant.now().plusSeconds(TRIP_SECONDS),
                destination = "Seoul", joined = MEMBER_COUNT, capacity = CAPACITY, title = "Chat Party",
            ).also { it.author = writer }
        )
        val room = rooms.save(ChatRoom(post = post))
        val (reader, sender) = List(MEMBER_COUNT) {
            val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
            val user = users.save(User("$tag@example.com", "m$tag", AuthProvider.KAKAO, "ext-$tag"))
            memberships.save(CompanionMember(post = post, user = user, role = CompanionRole.MEMBER))
        }
        val older = messages.save(ChatMessage(room = room, sender = sender.user, body = "older"))
        val newer = messages.save(ChatMessage(room = room, sender = sender.user, body = "newer"))
        Fixture(room.uuid, post.legacyPartyUuid, reader.user.uuid, reader.id, older.id, newer.id)
    } ?: error("seed failed")

    private fun markRead(fixture: Fixture, messageId: Long) =
        chatReadService.markMessageAsReadForMembers(
            fixture.roomUuid,
            ChatRoomCompanion(fixture.partyUuid, postUuid = null),
            mapOf(fixture.readerMembershipId to fixture.readerUuid),
            messageId,
        )

    private fun storedCursor(fixture: Fixture): Long? =
        jdbc.queryForObject(CURSOR_SQL, Long::class.javaObjectType, fixture.readerUuid.toString())

    // data_lock_waits, not innodb_trx.trx_state: the latter is a cached view that can miss a wait.
    private fun awaitLockWaitOn(table: String): Boolean {
        val deadline = System.currentTimeMillis() + LOCK_WAIT_TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            if (mysql.countLockWaitsOn(table) >= 1) return true
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
        return false
    }

    init {
        extensions(SpringExtension())

        given("AT-004-1 한 트랜잭션이 커서를 더 큰 메시지로 옮기고 아직 커밋하지 않았을 때") {
            `when`("다른 트랜잭션이 같은 사용자의 커서를 더 작은 메시지로 옮기려 하면") {
                then("뒤 트랜잭션은 멤버십 행에서 기다렸다가 아무것도 바꾸지 않고 읽음 이벤트도 보내지 않는다") {
                    val fixture = seed()
                    readEvents.events.clear()
                    val newerWritten = CountDownLatch(1)
                    val releaseNewer = CountDownLatch(1)

                    val newerWrite = CompletableFuture.supplyAsync {
                        tx.executeWithoutResult {
                            markRead(fixture, fixture.newerId)
                            newerWritten.countDown()
                            releaseNewer.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        }
                    }
                    newerWritten.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true

                    val olderWrite = CompletableFuture.supplyAsync {
                        tx.executeWithoutResult { markRead(fixture, fixture.olderId) }
                    }
                    awaitLockWaitOn(USER_PARTY_TABLE) shouldBe true

                    releaseNewer.countDown()
                    newerWrite.get(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    olderWrite.get(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)

                    storedCursor(fixture) shouldBe fixture.newerId
                    readEvents.events.map { it.currentLastReadMessageId } shouldContainExactly listOf(fixture.newerId)
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val MEMBER_COUNT = 2
        private const val CAPACITY = 4
        private const val TRIP_SECONDS = 86_400L
        private const val TAG_LENGTH = 8
        private const val USER_PARTY_TABLE = "companion_member"

        // The app's pool keeps 50 idle connections per cached context, and every dockerTest context
        // shares one server with max_connections=500; a handful of concurrent transactions needs far fewer.
        private const val POOL_SIZE = 5
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 5_000L
        private const val POLL_INTERVAL_MILLIS = 50L
        private const val HOLD_TIMEOUT_SECONDS = 10L
        private const val WRITE_TIMEOUT_SECONDS = 10L
        private const val CURSOR_SQL = """
            SELECT up.last_read_message_id FROM companion_member up JOIN `user` u ON u.id = up.user_id WHERE u.uuid = ?
        """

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
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.datasource.hikari.minimum-idle") { POOL_SIZE }
        }
    }
}
