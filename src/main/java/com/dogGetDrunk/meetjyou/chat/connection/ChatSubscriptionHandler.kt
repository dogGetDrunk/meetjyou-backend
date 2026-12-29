package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.chat.ChatController
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import org.slf4j.LoggerFactory
import org.springframework.messaging.simp.stomp.StompHeaderAccessor
import org.springframework.stereotype.Component
import java.util.UUID

/** The SUBSCRIBE and UNSUBSCRIBE checks of a connected session. */
@Component
class ChatSubscriptionHandler(
    private val chatRoomRepository: ChatRoomRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val chatSessionLimits: ChatSessionLimits,
) {

    private val log = LoggerFactory.getLogger(ChatSubscriptionHandler::class.java)

    fun subscribe(accessor: StompHeaderAccessor, attributes: MutableMap<String, Any>) {
        // A SUBSCRIBE without an id can't be counted, and the broker would never deliver to it.
        val subscriptionId = accessor.subscriptionId?.takeIf { it.isNotBlank() }
            ?: throw InvalidInputException(value = SUBSCRIPTION_ID_HEADER, message = "Subscription id is missing")
        // Before the database: an over-limit SUBSCRIBE must not cost a query.
        chatSessionLimits.validateSubscriptionSlot(attributes, subscriptionId)
        validateDestination(accessor, attributes[ChatSessionAttributes.USER_UUID] as UUID)
        chatSessionLimits.addSubscription(attributes, subscriptionId)
    }

    fun unsubscribe(accessor: StompHeaderAccessor, attributes: MutableMap<String, Any>) {
        accessor.subscriptionId?.let { chatSessionLimits.removeSubscription(attributes, it) }
    }

    private fun validateDestination(accessor: StompHeaderAccessor, userUuid: UUID) {
        val destination = accessor.destination
            ?: throw InvalidInputException(value = "destination", message = "STOMP destination is missing")

        if (destination == ERROR_QUEUE_SUBSCRIPTION) return

        val roomUuid = extractRoomUuidFromDestination(destination)
            ?: throw InvalidInputException(value = destination, message = "Unsupported subscription destination")

        validateConnectedRoom(accessor, roomUuid, userUuid)
        validateMembership(roomUuid, userUuid)

        log.info(
            "STOMP SUBSCRIBE authorized. destination={}, roomUuid={}, userUuid={}",
            destination,
            roomUuid,
            userUuid,
        )
    }

    private fun validateMembership(
        roomUuid: UUID,
        userUuid: UUID,
    ) {
        val partyUuid = chatRoomRepository.findPartyUuidByRoomUuid(roomUuid)
            ?: throw ChatRoomNotFoundException(roomUuid.toString())
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)

        if (membership?.isActiveMember() != true) {
            log.warn(
                "Chat access denied because user does not belong to the party. roomUuid={}, partyUuid={}, userUuid={}",
                roomUuid,
                partyUuid,
                userUuid,
            )
            throw ChatRoomAccessDeniedException(roomUuid.toString())
        }
    }

    // A connection is bound to the room it was authorized for on CONNECT; closing sessions on removal
    // relies on that, so a session subscribed to another room would survive a kick from it.
    private fun validateConnectedRoom(accessor: StompHeaderAccessor, roomUuid: UUID, userUuid: UUID) {
        val connectedRoomUuid = accessor.sessionAttributes?.get(ChatSessionAttributes.ROOM_UUID) as? UUID
        if (connectedRoomUuid != roomUuid) {
            log.warn(
                "STOMP SUBSCRIBE rejected for another room. roomUuid={}, connectedRoomUuid={}, userUuid={}",
                roomUuid,
                connectedRoomUuid,
                userUuid,
            )
            throw ChatRoomAccessDeniedException(roomUuid.toString())
        }
    }

    /**
     * Allowlist: only `/sub/chat/room/{uuid}` and `/sub/chat/room/{uuid}/events` pass. The simple broker
     * treats a subscription destination as an Ant pattern, so anything looser (a `**` wildcard) would
     * receive every room's broadcasts. The UUID must be in canonical form: a broadcast destination is
     * matched as an exact string.
     */
    private fun extractRoomUuidFromDestination(destination: String): UUID? {
        val match = ROOM_SUBSCRIPTION_PATTERN.matchEntire(destination) ?: return null
        val rawRoomUuid = match.groupValues[1]
        return runCatching { UUID.fromString(rawRoomUuid) }.getOrNull()
            ?.takeIf { it.toString() == rawRoomUuid }
    }

    private companion object {
        val ROOM_SUBSCRIPTION_PATTERN = Regex("^/sub/chat/room/([^/]+)(/events)?$")
        const val ERROR_QUEUE_SUBSCRIPTION = "/user${ChatController.ERROR_QUEUE}"
        const val SUBSCRIPTION_ID_HEADER = "id"
    }
}
