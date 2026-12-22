package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.application.acceptedApplicationTimes
import com.dogGetDrunk.meetjyou.companion.dto.CompanionSummaryResponse
import com.dogGetDrunk.meetjyou.companion.dto.MyCompanionResponse
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Lists of companions by post, without hidden drafts. They sort by the same names as the old party lists
 * ([LegacyPartySort]), so the app keeps its sort parameters when it moves over.
 */
@Service
@Suppress("LongParameterList") // one repository per row kind a list item is made of
class CompanionListService(
    private val postRepository: PostRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val companionApplicationRepository: CompanionApplicationRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val companionPlanReader: CompanionPlanReader,
    private val currentUserProvider: CurrentUserProvider,
    private val regionCatalog: RegionCatalog,
) {
    @Transactional(readOnly = true)
    fun getAllCompanions(pageable: Pageable): Page<CompanionSummaryResponse> =
        toResponses(postRepository.findAllVisible(LegacyPartySort.ofPartyList(pageable)))

    @Transactional(readOnly = true)
    fun getCompanionsByPlanUuid(planUuid: UUID, pageable: Pageable): Page<CompanionSummaryResponse> =
        toResponses(
            postRepository.findAllVisibleByCompanionPlanUuid(planUuid, LegacyPartySort.ofPartyList(pageable)),
        )

    @Transactional(readOnly = true)
    fun getCompanionsByUserUuid(userUuid: UUID, pageable: Pageable): Page<CompanionSummaryResponse> =
        toResponses(
            companionMemberRepository
                .findAllWithVisiblePostByUserUuid(userUuid, LegacyPartySort.ofPartyChildList(pageable))
                .map { it.post },
        )

    @Transactional(readOnly = true)
    fun getMyCompanions(pageable: Pageable): Page<MyCompanionResponse> {
        val memberships = companionMemberRepository.findAllWithVisiblePostByUserUuidAndMemberStatus(
            currentUserProvider.uuid, MemberStatus.JOINED, LegacyPartySort.ofPartyChildList(pageable),
        )
        val posts = memberships.content.map { it.post }
        val rooms = chatRoomRepository.findAllWithPostByPartyUuidIn(posts.map { it.legacyPartyUuid })
            .associateBy { it.post.id }
        val appliedAt = companionApplicationRepository.acceptedApplicationTimes(memberships.content)
        val planUuids = companionPlanReader.planUuidsByPostId(posts)
        return memberships.map { member ->
            val post = member.post
            val room = rooms[post.id] ?: throw ChatRoomNotFoundException(post.uuid.toString())
            val applied = appliedAt[post.id to member.user.id] ?: member.joinedAt
            MyCompanionResponse.of(member, regionCatalog.response(post.regionCode), room, applied, planUuids[post.id])
        }
    }

    private fun toResponses(posts: Page<Post>): Page<CompanionSummaryResponse> {
        val planUuids = companionPlanReader.planUuidsByPostId(posts.content)
        return posts.map { CompanionSummaryResponse.of(it, regionCatalog.response(it.regionCode), planUuids[it.id]) }
    }
}
