package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component

/**
 * The end of a party exit: the last write (the leaver's chat participant rows), then every event.
 * Notifications go through the outbox and chat events after commit, so a rolled-back exit sends nothing.
 */
@Component
class CompanionExitEvents(
    private val chatParticipantService: ChatParticipantService,
    private val chatRoomEventBroadcaster: ChatRoomEventBroadcaster,
    private val publisher: ApplicationEventPublisher,
) {
    /**
     * [revokeChatAccess] closes the leaver's sessions to the rooms with MEMBER_LEFT; the withdrawal
     * passes false because it closes every session with USER_WITHDRAWN (UserSessionRevoker).
     */
    fun finish(leaver: User, outcome: CompanionExitProcessor.Outcome, revokeChatAccess: Boolean) {
        chatParticipantService.removeParticipantRows(leaver.uuid, outcome.leftRooms.map { it.uuid })
        outcome.delegations.forEach { (post, newHost) ->
            notify(newHost, post, NotificationType.PARTY_HOST_DELEGATED, DELEGATED_KEY)
        }
        outcome.deletionApplicants.forEach { (post, applicants) ->
            applicants.forEach { notify(it, post, NotificationType.PARTY_DELETED, DELETED_KEY) }
        }
        if (revokeChatAccess) {
            val rooms = (outcome.leftRooms + outcome.deletedRooms).map { it.uuid }
            chatParticipantService.revokeAccess(leaver.uuid, rooms, CompanionExitProcessor.LEAVE_REASON)
        }
        outcome.leftRooms.forEach {
            chatRoomEventBroadcaster.broadcastMemberLeft(
                roomUuid = it.uuid,
                partyUuid = it.post.legacyPartyUuid,
                targetUserUuid = leaver.uuid,
            )
        }
    }

    private fun notify(recipient: User, post: Post, type: NotificationType, keyPrefix: String) {
        publisher.publishEvent(
            NotificationEvent(
                userUuid = recipient.uuid,
                payload = NotificationPayload(
                    type = type,
                    bodyArgs = mapOf(PARTY_NAME to post.title),
                    data = mapOf(
                        TYPE to type.name, PARTY_UUID to post.legacyPartyUuid.toString(), PARTY_NAME to post.title,
                    ),
                    // One per (party, recipient): a member who left can't rejoin, so neither repeats.
                    dedupKey = "$keyPrefix:${post.legacyPartyUuid}:${recipient.uuid}",
                ),
            )
        )
    }

    private companion object {
        const val TYPE = "type"
        const val PARTY_UUID = "partyUuid"
        const val PARTY_NAME = "partyName"
        const val DELEGATED_KEY = "host_delegated"
        const val DELETED_KEY = "party_deleted"
    }
}
