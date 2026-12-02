package com.dogGetDrunk.meetjyou.chat.participant

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevokedEvent
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class ChatParticipantService(
    private val chatParticipantRepository: ChatParticipantRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val userRepository: UserRepository,
    private val userPartyRepository: UserPartyRepository,
    private val eventPublisher: ApplicationEventPublisher,
) {

    private val log = LoggerFactory.getLogger(ChatParticipantService::class.java)

    @Transactional
    fun enterRoom(
        roomUuid: UUID,
        userUuid: UUID,
    ) {
        validateMembership(roomUuid, userUuid)

        val alreadyParticipant = chatParticipantRepository.findByUser_UuidAndRoom_Uuid(userUuid, roomUuid) != null
        if (alreadyParticipant) {
            return
        }

        val room = chatRoomRepository.findByUuid(roomUuid)
            ?: throw ChatRoomNotFoundException(roomUuid.toString())

        val user = userRepository.findByUuid(userUuid)
            ?: throw UserNotFoundException(userUuid)

        chatParticipantRepository.save(
            ChatParticipant(
                user = user,
                room = room,
            )
        )

        log.info("Chat room entry tracked. roomUuid={}, userUuid={}", roomUuid, userUuid)
    }

    @Transactional
    fun removeParticipant(
        roomUuid: UUID,
        userUuid: UUID,
        reason: ChatAccessRevocationReason,
    ) {
        chatParticipantRepository.deleteByUser_UuidAndRoom_Uuid(
            userUuid = userUuid,
            roomUuid = roomUuid,
        )
        // Presence and the open WebSocket are dropped after commit (ChatSessionRevocationListener).
        eventPublisher.publishEvent(ChatAccessRevokedEvent(roomUuid, userUuid, reason))

        log.info("Chat participant removed. roomUuid={}, userUuid={}", roomUuid, userUuid)
    }

    /**
     * Party exit for several rooms at once: deletes the user's participant rows now. The access
     * revocation is published separately ([revokeAccess]) so the caller can publish it after every
     * other write of its transaction.
     */
    @Transactional
    fun removeParticipantRows(userUuid: UUID, roomUuids: Collection<UUID>) {
        if (roomUuids.isEmpty()) return
        chatParticipantRepository.deleteByUserUuidAndRoomUuidIn(userUuid, roomUuids)
        log.info("Chat participant removed from rooms. userUuid={}, roomCount={}", userUuid, roomUuids.size)
    }

    /** Closes the user's open sessions to these rooms after commit, like [removeParticipant] does for one. */
    fun revokeAccess(userUuid: UUID, roomUuids: Collection<UUID>, reason: ChatAccessRevocationReason) {
        roomUuids.forEach { eventPublisher.publishEvent(ChatAccessRevokedEvent(it, userUuid, reason)) }
    }

    /** [purgeRoomData] for several rooms in two statements. */
    @Transactional
    fun purgeRoomsData(roomUuids: Collection<UUID>) {
        if (roomUuids.isEmpty()) return
        chatMessageRepository.deleteAllByRoomUuidIn(roomUuids)
        chatParticipantRepository.deleteAllByRoomUuidIn(roomUuids)
        log.info("Chat room data purged. roomCount={}", roomUuids.size)
    }

    @Transactional
    fun purgeRoomData(roomUuid: UUID) {
        chatMessageRepository.deleteAllByRoomUuid(roomUuid)
        chatParticipantRepository.deleteAllByRoomUuid(roomUuid)

        log.info("Chat room data purged. roomUuid={}", roomUuid)
    }

    private fun validateMembership(
        roomUuid: UUID,
        userUuid: UUID,
    ) {
        val partyUuid = chatRoomRepository.findPartyUuidByRoomUuid(roomUuid)
            ?: throw ChatRoomNotFoundException(roomUuid.toString())

        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)

        if (membership?.isActiveMember() != true) {
            log.warn(
                "Chat participant access denied because user does not belong to the party. roomUuid={}, userUuid={}",
                roomUuid,
                userUuid,
            )
            throw ChatRoomAccessDeniedException(userUuid.toString())
        }
    }
}
