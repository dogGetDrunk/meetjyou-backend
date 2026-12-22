package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageOwnersEvent
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewCountRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewLogRepository
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component

/**
 * Deletes whole companions in a fixed number of statements, children first because the FKs of the
 * companion tables and the chat room to the post do not cascade: chat data → chat rooms → companion
 * preferences, view counts and view logs → applications → memberships → plan markers → plans → posts.
 * It is the only code that hard-deletes a companion (a lone host leaving,
 * withdrawing or deleting the post). Every step is a bulk JPQL
 * delete that flushes first and clears nothing, so the caller's pending changes on other rows
 * survive. The caller must not have modified the deleted rows (a later flush would update rows that
 * are gone). The posts' images in Object Storage are deleted after commit: one
 * [DeletedImageOwnersEvent] for the whole batch.
 */
@Suppress("LongParameterList") // one repository per table of the delete chain
@Component
class CompanionBulkDeleter(
    private val chatParticipantService: ChatParticipantService,
    private val chatRoomRepository: ChatRoomRepository,
    private val compPreferenceRepository: CompPreferenceRepository,
    private val postViewCountRepository: PostViewCountRepository,
    private val postViewLogRepository: PostViewLogRepository,
    private val postRepository: PostRepository,
    private val companionApplicationRepository: CompanionApplicationRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val companionPlanMarkerRepository: CompanionPlanMarkerRepository,
    private val companionPlanRepository: CompanionPlanRepository,
    private val publisher: ApplicationEventPublisher,
) {
    private val log = LoggerFactory.getLogger(CompanionBulkDeleter::class.java)

    fun deleteAll(posts: Collection<Post>, rooms: Collection<ChatRoom>) {
        if (posts.isEmpty()) return
        if (rooms.isNotEmpty()) {
            chatParticipantService.purgeRoomsData(rooms.map { it.uuid })
            chatRoomRepository.deleteAllByIdIn(rooms.map { it.id })
        }
        val postIds = posts.map { it.id }
        compPreferenceRepository.deleteAllByPostIdIn(postIds)
        postViewCountRepository.deleteAllByPostIdIn(postIds)
        postViewLogRepository.deleteAllByPostIdIn(postIds)
        companionApplicationRepository.deleteAllByPostIdIn(postIds)
        companionMemberRepository.deleteAllByPostIdIn(postIds)
        companionPlanMarkerRepository.deleteAllByPostIdIn(postIds)
        companionPlanRepository.deleteAllByPostIdIn(postIds)
        postRepository.deleteAllByIdIn(postIds)
        publisher.publishEvent(DeletedImageOwnersEvent(posts.map { it.uuid }.toSet()))
        log.info("Parties deleted. partyUuids={}", posts.map { it.legacyPartyUuid })
    }
}
