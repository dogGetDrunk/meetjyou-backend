package com.dogGetDrunk.meetjyou.chat.support

import com.dogGetDrunk.meetjyou.chat.message.ChatMessage
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceContext
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Component
class ChatTestDataHelper(
    private val userRepository: UserRepository,
    private val planRepository: PlanRepository,
    private val postRepository: PostRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val chatParticipantRepository: ChatParticipantRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val notificationOutboxRepository: NotificationOutboxRepository,
) {
    @PersistenceContext
    private lateinit var entityManager: EntityManager

    data class TestData(val userUuid: UUID, val roomUuid: UUID)

    @Transactional
    fun createTestData(): TestData {
        val user = userRepository.save(
            User(
                email = "chat-test@example.com",
                nickname = "chatTester",
                authProvider = AuthProvider.KAKAO,
                externalId = "ext-chat-test",
            )
        )
        val post = postRepository.save(
            Post(
                itinStart = Instant.now(),
                itinFinish = Instant.now().plusSeconds(86400),
                destination = "Seoul",
                joined = 1,
                capacity = 4,
                title = "Test Party",
            )
        )
        val chatRoom = chatRoomRepository.save(ChatRoom(post = post))
        companionMemberRepository.save(CompanionMember(post = post, user = user, role = CompanionRole.MEMBER))
        return TestData(userUuid = user.uuid, roomUuid = chatRoom.uuid)
    }

    /** Adds a user to the room's companion, then moves the membership to [status] through its own transitions. */
    @Transactional
    fun addMember(roomUuid: UUID, nickname: String, status: MemberStatus): UUID {
        val post = chatRoomRepository.findByUuid(roomUuid)?.post ?: error("Room not found: $roomUuid")
        val user = userRepository.save(
            User(
                email = "$nickname@example.com",
                nickname = nickname,
                authProvider = AuthProvider.KAKAO,
                externalId = "ext-$nickname",
            )
        )
        val membership = CompanionMember(post = post, user = user, role = CompanionRole.MEMBER)
        applyStatus(membership, status)
        companionMemberRepository.save(membership)
        return user.uuid
    }

    /** Creates another party + chat room where [userUuid] is an active member. */
    @Transactional
    fun addRoomFor(userUuid: UUID): UUID {
        val user = userRepository.findByUuid(userUuid) ?: error("User not found: $userUuid")
        val post = postRepository.save(
            Post(
                itinStart = Instant.now(),
                itinFinish = Instant.now().plusSeconds(86400),
                destination = "Busan",
                joined = 1,
                capacity = 4,
                title = "Other Party",
            )
        )
        val chatRoom = chatRoomRepository.save(ChatRoom(post = post))
        companionMemberRepository.save(CompanionMember(post = post, user = user, role = CompanionRole.MEMBER))
        return chatRoom.uuid
    }

    /** Creates a new user and another companion + chat room where only that user is a member. */
    @Transactional
    fun addRoomWithMember(nickname: String): TestData {
        val user = userRepository.save(
            User(
                email = "$nickname@example.com",
                nickname = nickname,
                authProvider = AuthProvider.KAKAO,
                externalId = "ext-$nickname",
            )
        )
        return TestData(userUuid = user.uuid, roomUuid = addRoomFor(user.uuid))
    }

    /** Gives the room the number of another room's post, the state a room reaches once the two counters drift. */
    @Transactional
    fun overlapRoomIdWithPostOf(roomUuid: UUID, otherRoomUuid: UUID) {
        // The other room may hold that number itself, so it moves away first.
        moveRoomIdPastPosts(otherRoomUuid)
        changeRoomId(roomUuid, postId(otherRoomUuid))
    }

    /** Gives the room a number that no post has. */
    @Transactional
    fun moveRoomIdPastPosts(roomUuid: UUID) {
        changeRoomId(roomUuid, postRepository.findAll().maxOf { it.id } + ROOM_ID_OFFSET)
    }

    @Transactional(readOnly = true)
    fun roomId(roomUuid: UUID): Long =
        chatRoomRepository.findByUuid(roomUuid)?.id ?: error("Room not found: $roomUuid")

    @Transactional(readOnly = true)
    fun postId(roomUuid: UUID): Long =
        chatRoomRepository.findByUuid(roomUuid)?.post?.id ?: error("Room not found: $roomUuid")

    @Transactional(readOnly = true)
    fun postIds(): Set<Long> = postRepository.findAll().map { it.id }.toSet()

    // Only for a room nothing points at yet. Clearing drops the managed copy that still has the old id.
    private fun changeRoomId(roomUuid: UUID, roomId: Long) {
        entityManager.flush()
        entityManager.createNativeQuery("update chat_room set room_id = :roomId where uuid = :uuid")
            .setParameter("roomId", roomId)
            .setParameter("uuid", roomUuid.toString())
            .executeUpdate()
        entityManager.clear()
    }

    private fun applyStatus(membership: CompanionMember, status: MemberStatus) {
        when (status) {
            MemberStatus.JOINED -> Unit
            MemberStatus.BANNED -> membership.ban()
            MemberStatus.LEFT -> membership.leave()
        }
    }

    @Transactional(readOnly = true)
    fun outboxRecipientUuids(): Set<UUID> =
        notificationOutboxRepository.findAll().map { it.user.uuid }.toSet()

    @Transactional(readOnly = true)
    fun outboxDedupKeys(): List<String?> = notificationOutboxRepository.findAll().map { it.dedupKey }

    @Transactional(readOnly = true)
    fun messageUuids(): List<UUID> = chatMessageRepository.findAll().map { it.uuid }

    @Transactional(readOnly = true)
    fun messageIdsByRoom(): List<Pair<UUID, Long>> = chatMessageRepository.findAll().map { it.room.uuid to it.id }

    /** Drops [userUuid]'s participant row so the next connect's own insert can be awaited. */
    @Transactional
    fun deleteParticipant(roomUuid: UUID, userUuid: UUID) {
        chatParticipantRepository.deleteByUser_UuidAndRoom_Uuid(userUuid = userUuid, roomUuid = roomUuid)
    }

    /**
     * Blocks until [userUuid]'s participant row exists. CONNECTED now follows the room entry
     * (ChatRoomEntry runs in the CONNECT interceptor), so this returns at once after a connect; it
     * stays as a cheap guard in tests written when the entry ran after CONNECTED. Not transactional:
     * each lookup runs in its own transaction, so a REPEATABLE READ snapshot can't hide the row.
     */
    fun awaitParticipant(roomUuid: UUID, userUuid: UUID) {
        val deadline = System.currentTimeMillis() + PARTICIPANT_TIMEOUT_MILLIS
        while (chatParticipantRepository.findByUser_UuidAndRoom_Uuid(userUuid, roomUuid) == null) {
            if (System.currentTimeMillis() > deadline) {
                error("Participant never registered. roomUuid=$roomUuid, userUuid=$userUuid")
            }
            Thread.sleep(PARTICIPANT_POLL_MILLIS)
        }
    }

    /** Saves a message from [senderUuid] in the room and returns its id. */
    @Transactional
    fun addMessage(roomUuid: UUID, senderUuid: UUID): Long {
        val room = chatRoomRepository.findByUuid(roomUuid) ?: error("Room not found: $roomUuid")
        val sender = userRepository.findByUuid(senderUuid) ?: error("User not found: $senderUuid")
        return chatMessageRepository.save(ChatMessage(room = room, sender = sender, body = "message")).id
    }

    /** Moves a saved message to [createdAt]; the entity itself always takes the insert time. */
    @Transactional
    fun setMessageCreatedAt(messageId: Long, createdAt: Instant) {
        entityManager.createQuery("update ChatMessage m set m.createdAt = :createdAt where m.id = :id")
            .setParameter("createdAt", createdAt)
            .setParameter("id", messageId)
            .executeUpdate()
    }

    @Transactional(readOnly = true)
    fun readCursor(roomUuid: UUID, userUuid: UUID): Long? {
        val partyUuid = chatRoomRepository.findPartyUuidByRoomUuid(roomUuid) ?: error("Room not found: $roomUuid")
        return companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)?.lastReadMessageId
    }

    @Transactional(readOnly = true)
    fun hasParticipant(roomUuid: UUID, userUuid: UUID): Boolean =
        chatParticipantRepository.findByUser_UuidAndRoom_Uuid(userUuid, roomUuid) != null

    @Transactional
    fun cleanup() {
        companionMemberRepository.deleteAll()
        chatMessageRepository.deleteAll()
        chatParticipantRepository.deleteAll()
        chatRoomRepository.deleteAll()
        postRepository.deleteAll()
        planRepository.deleteAll()
        notificationOutboxRepository.deleteAll()
        userRepository.deleteAll()
    }

    companion object {
        private const val ROOM_ID_OFFSET = 1_000_000L
        private const val PARTICIPANT_TIMEOUT_MILLIS = 5000L
        private const val PARTICIPANT_POLL_MILLIS = 20L
    }
}
