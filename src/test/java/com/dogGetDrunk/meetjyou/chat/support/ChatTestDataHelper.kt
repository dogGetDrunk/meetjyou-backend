package com.dogGetDrunk.meetjyou.chat.support

import com.dogGetDrunk.meetjyou.chat.message.ChatMessage
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Component
class ChatTestDataHelper(
    private val userRepository: UserRepository,
    private val planRepository: PlanRepository,
    private val partyRepository: PartyRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val userPartyRepository: UserPartyRepository,
    private val chatParticipantRepository: ChatParticipantRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val notificationOutboxRepository: NotificationOutboxRepository,
) {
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
        val plan = planRepository.save(
            Plan(
                title = "Seoul Trip",
                itinStart = Instant.now(),
                itinFinish = Instant.now().plusSeconds(86400),
                destination = "Seoul",
                centerLat = 37.5665,
                centerLng = 126.9780,
                owner = user,
            )
        )
        val party = partyRepository.save(
            Party(
                itinStart = Instant.now(),
                itinFinish = Instant.now().plusSeconds(86400),
                destination = "Seoul",
                joined = 1,
                capacity = 4,
                name = "Test Party",
            ).also { it.plan = plan }
        )
        val chatRoom = chatRoomRepository.save(ChatRoom(party = party))
        userPartyRepository.save(UserParty(party = party, user = user, role = PartyRole.MEMBER))
        return TestData(userUuid = user.uuid, roomUuid = chatRoom.uuid)
    }

    /** Adds a user to the room's party, then moves the membership to [status] through UserParty's own transitions. */
    @Transactional
    fun addMember(roomUuid: UUID, nickname: String, status: MemberStatus): UUID {
        val party = chatRoomRepository.findByUuid(roomUuid)?.party ?: error("Room not found: $roomUuid")
        val user = userRepository.save(
            User(
                email = "$nickname@example.com",
                nickname = nickname,
                authProvider = AuthProvider.KAKAO,
                externalId = "ext-$nickname",
            )
        )
        val membership = UserParty(party = party, user = user, role = PartyRole.MEMBER)
        applyStatus(membership, status)
        userPartyRepository.save(membership)
        return user.uuid
    }

    /** Creates another party + chat room where [userUuid] is an active member. */
    @Transactional
    fun addRoomFor(userUuid: UUID): UUID {
        val user = userRepository.findByUuid(userUuid) ?: error("User not found: $userUuid")
        val party = partyRepository.save(
            Party(
                itinStart = Instant.now(),
                itinFinish = Instant.now().plusSeconds(86400),
                destination = "Busan",
                joined = 1,
                capacity = 4,
                name = "Other Party",
            )
        )
        val chatRoom = chatRoomRepository.save(ChatRoom(party = party))
        userPartyRepository.save(UserParty(party = party, user = user, role = PartyRole.MEMBER))
        return chatRoom.uuid
    }

    private fun applyStatus(membership: UserParty, status: MemberStatus) {
        when (status) {
            MemberStatus.JOINED -> Unit
            MemberStatus.PENDING -> membership.pending()
            MemberStatus.REJECTED -> membership.reject()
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

    @Transactional(readOnly = true)
    fun readCursor(roomUuid: UUID, userUuid: UUID): Long? {
        val partyUuid = chatRoomRepository.findPartyUuidByRoomUuid(roomUuid) ?: error("Room not found: $roomUuid")
        return userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)?.lastReadMessageId
    }

    @Transactional(readOnly = true)
    fun hasParticipant(roomUuid: UUID, userUuid: UUID): Boolean =
        chatParticipantRepository.findByUser_UuidAndRoom_Uuid(userUuid, roomUuid) != null

    @Transactional
    fun cleanup() {
        userPartyRepository.deleteAll()
        chatMessageRepository.deleteAll()
        chatParticipantRepository.deleteAll()
        chatRoomRepository.deleteAll()
        partyRepository.deleteAll()
        planRepository.deleteAll()
        notificationOutboxRepository.deleteAll()
        userRepository.deleteAll()
    }

    companion object {
        private const val PARTICIPANT_TIMEOUT_MILLIS = 5000L
        private const val PARTICIPANT_POLL_MILLIS = 20L
    }
}
