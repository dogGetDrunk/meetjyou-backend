package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanMarkerRepository
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageOwnersEvent
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewCountRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewLogRepository
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component

/**
 * Deletes whole parties in a fixed number of statements, in FK order because no FK to party
 * cascades: chat data → chat rooms → post children → posts → memberships → party plan markers →
 * party plans → parties. It is the only
 * code that hard-deletes a party (a lone host leaving or withdrawing). Every step is a bulk JPQL
 * delete that flushes first and clears nothing, so the caller's pending changes on other rows
 * survive. The caller must not have modified the deleted rows (a later flush would update rows that
 * are gone). Party and post images in Object Storage are deleted after commit: one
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
    private val partyRepository: PartyRepository,
    private val publisher: ApplicationEventPublisher,
) {
    private val log = LoggerFactory.getLogger(CompanionBulkDeleter::class.java)

    fun deleteAll(parties: Collection<Party>, rooms: Collection<ChatRoom>, posts: Collection<Post>) {
        if (parties.isEmpty()) return
        if (rooms.isNotEmpty()) {
            chatParticipantService.purgeRoomsData(rooms.map { it.uuid })
            chatRoomRepository.deleteAllByIdIn(rooms.map { it.id })
        }
        deletePosts(posts.map { it.id })
        val partyIds = parties.map { it.id }
        companionApplicationRepository.deleteAllByPartyIdIn(partyIds)
        companionMemberRepository.deleteAllByPartyIdIn(partyIds)
        companionPlanMarkerRepository.deleteAllByPartyIdIn(partyIds)
        companionPlanRepository.deleteAllByPartyIdIn(partyIds)
        partyRepository.deleteAllByIdIn(partyIds)
        publisher.publishEvent(
            DeletedImageOwnersEvent(parties.map { it.uuid }.toSet(), posts.map { it.uuid }.toSet()),
        )
        log.info("Parties deleted. partyUuids={}", parties.map { it.uuid })
    }

    private fun deletePosts(postIds: List<Long>) {
        if (postIds.isEmpty()) return
        compPreferenceRepository.deleteAllByPostIdIn(postIds)
        postViewCountRepository.deleteAllByPostIdIn(postIds)
        postViewLogRepository.deleteAllByPostIdIn(postIds)
        postRepository.deleteAllByIdIn(postIds)
    }
}
