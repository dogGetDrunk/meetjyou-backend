package com.dogGetDrunk.meetjyou.chat.participant

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevokedEvent
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccess
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.repository.findByIdOrNull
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

    /** Party approval's entry point: resolves the access, then records the entry like a CONNECT. */
    @Transactional
    fun enterRoom(
        roomUuid: UUID,
        userUuid: UUID,
    ) {
        enterRoom(resolveAccess(roomUuid, userUuid))
    }

    /**
     * Records the user's first entry into the room. An existing row means nothing to write, so it
     * returns before any other lookup; the membership is checked again right before the insert,
     * since it may have ended after [access] was resolved.
     */
    @Transactional
    fun enterRoom(access: ChatRoomAccess) {
        if (chatParticipantRepository.existsByUser_IdAndRoom_Id(access.userId, access.roomId)) {
            return
        }
        validateStillMember(access)

        chatParticipantRepository.save(
            ChatParticipant(
                user = userRepository.getReferenceById(access.userId),
                room = chatRoomRepository.getReferenceById(access.roomId),
            )
        )
        log.info("Chat room entry tracked. roomUuid={}, userUuid={}", access.roomUuid, access.userUuid)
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

    /** Deletes the messages and participants of these rooms in two statements, before the rooms themselves go. */
    @Transactional
    fun purgeRoomsData(roomUuids: Collection<UUID>) {
        if (roomUuids.isEmpty()) return
        chatMessageRepository.deleteAllByRoomUuidIn(roomUuids)
        chatParticipantRepository.deleteAllByRoomUuidIn(roomUuids)
        log.info("Chat room data purged. roomCount={}", roomUuids.size)
    }

    private fun resolveAccess(roomUuid: UUID, userUuid: UUID): ChatRoomAccess {
        val row = chatRoomRepository.findAccess(roomUuid, userUuid)
            ?: throw ChatRoomNotFoundException(roomUuid.toString())
        val membershipId = row.membershipId?.takeIf { row.memberStatus == MemberStatus.JOINED }
        val userId = row.userId
        if (membershipId == null || userId == null) {
            logAccessDenied(roomUuid, userUuid)
            throw ChatRoomAccessDeniedException(userUuid.toString())
        }
        return ChatRoomAccess(roomUuid, row.roomId, row.partyUuid, membershipId, userUuid, userId)
    }

    private fun validateStillMember(access: ChatRoomAccess) {
        userPartyRepository.findByIdOrNull(access.membershipId)
            ?.takeIf { it.isActiveMember() }
            ?: run {
                logAccessDenied(access.roomUuid, access.userUuid)
                throw ChatRoomAccessDeniedException(access.userUuid.toString())
            }
    }

    private fun logAccessDenied(roomUuid: UUID, userUuid: UUID) {
        log.warn(
            "Chat participant access denied because user does not belong to the party. roomUuid={}, userUuid={}",
            roomUuid,
            userUuid,
        )
    }
}
