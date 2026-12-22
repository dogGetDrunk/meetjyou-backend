package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRequest
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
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
import org.springframework.boot.test.mock.mockito.MockBean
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The read cursor counts every message id at or below it as seen, so within a room messages must
 * become visible in id order. Without a per-room lock a send that got a smaller id could commit
 * after a larger one was already read, and it would never count as unread. Real MySQL only: H2 runs
 * READ COMMITTED and its lock waits are not observable through performance_schema.
 */
@SpringBootTest(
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
)
class ChatMessageOrderDockerTest : BehaviorSpec() {
    @Autowired private lateinit var chatService: ChatService
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var rooms: ChatRoomRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(transactionManager) }

    private data class Room(val uuid: UUID, val id: Long, val senders: List<UUID>)

    // Each sender is a different user and no one is tracked as connected, so the only row a second
    // send in the room can wait for is the room itself.
    private fun seedRoom(senderCount: Int): Room = tx.execute {
        val writerTag = UUID.randomUUID().toString().take(TAG_LENGTH)
        val writer = users.save(User("$writerTag@example.com", "w$writerTag", AuthProvider.KAKAO, "ext-$writerTag"))
        val post = parties.save(
            Post(
                itinStart = Instant.now(), itinFinish = Instant.now().plusSeconds(TRIP_SECONDS),
                destination = "Seoul", joined = senderCount, capacity = CAPACITY, title = "Chat Party",
            ).also { it.author = writer }
        )
        val room = rooms.save(ChatRoom(post = post))
        val senders = List(senderCount) {
            val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
            val user = users.save(User("$tag@example.com", "m$tag", AuthProvider.KAKAO, "ext-$tag"))
            memberships.save(CompanionMember(post = post, user = user, role = CompanionRole.MEMBER))
            user.uuid
        }
        Room(room.uuid, room.id, senders)
    } ?: error("seed failed")

    private fun send(room: Room, sender: UUID, body: String) =
        chatService.handleChatMessage(ChatMessageRequest(roomUuid = room.uuid, message = body), sender)

    private fun sendAsync(room: Room, sender: UUID, body: String): CompletableFuture<Unit> =
        CompletableFuture.supplyAsync { tx.executeWithoutResult { send(room, sender, body) } }

    // Committed rows only: the JdbcTemplate runs outside every test transaction.
    private fun committedBodies(room: Room): List<String> =
        jdbc.queryForList(COMMITTED_BODIES_SQL, String::class.java, room.id)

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

        given("AT-003-1 같은 방에서 보내기 A가 메시지를 저장하고 아직 커밋하지 않았을 때") {
            `when`("같은 방 보내기 B와 다른 방 보내기 C가 들어오면") {
                then("B는 채팅방 행에서 기다렸다가 A 커밋 뒤 저장되고, C는 기다리지 않는다") {
                    val room = seedRoom(senderCount = 2)
                    val otherRoom = seedRoom(senderCount = 1)
                    val aSaved = CountDownLatch(1)
                    val releaseA = CountDownLatch(1)

                    val sendA = CompletableFuture.supplyAsync {
                        tx.executeWithoutResult {
                            send(room, room.senders[0], BODY_A)
                            aSaved.countDown()
                            releaseA.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        }
                    }
                    aSaved.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true

                    val sendB = sendAsync(room, room.senders[1], BODY_B)
                    awaitLockWaitOn(CHAT_ROOM_TABLE) shouldBe true
                    sendB.isDone shouldBe false
                    committedBodies(room) shouldBe emptyList()

                    sendAsync(otherRoom, otherRoom.senders[0], BODY_C).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    committedBodies(otherRoom) shouldContainExactly listOf(BODY_C)

                    releaseA.countDown()
                    sendA.get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    sendB.get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)

                    // Ordered by id: the message committed first also holds the smaller id.
                    committedBodies(room) shouldContainExactly listOf(BODY_A, BODY_B)
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val CAPACITY = 4
        private const val TRIP_SECONDS = 86_400L
        private const val TAG_LENGTH = 8
        private const val BODY_A = "first"
        private const val BODY_B = "second"
        private const val BODY_C = "other room"
        private const val CHAT_ROOM_TABLE = "chat_room"

        // The app's pool keeps 50 idle connections per cached context, and every dockerTest context
        // shares one server with max_connections=500; a handful of concurrent transactions needs far fewer.
        private const val POOL_SIZE = 5
        private const val LOCK_WAIT_TIMEOUT_MILLIS = 5_000L
        private const val POLL_INTERVAL_MILLIS = 50L
        private const val HOLD_TIMEOUT_SECONDS = 10L
        private const val SEND_TIMEOUT_SECONDS = 10L
        private const val COMMITTED_BODIES_SQL = "SELECT body FROM chat_message WHERE room_id = ? ORDER BY id"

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
