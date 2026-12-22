package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import org.springframework.stereotype.Component

/**
 * The one implementation of "user X leaves these parties", for the leave API (one party) and for the
 * account withdrawal (every party). Per party, by state:
 * - completed, or the user is a member → leave only
 * - in progress, the user is host, other members → the first accepted member becomes host ([HostSuccession]),
 *   pending requests stay but turn unread for the new host; the party's plan is the party's own, so it stays
 * - in progress, the host is alone → the party is deleted ([CompanionBulkDeleter]) and its applicants told
 *
 * Callers lock the posts, then their JOINED memberships; the posts' pending applications are locked here
 * (post → membership → application). A fixed number of queries whatever the party count; notifications
 * and chat events go out after every write.
 */
@Component
class CompanionExitProcessor(
    private val companionApplicationRepository: CompanionApplicationRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val userRepository: UserRepository,
    private val deleter: CompanionBulkDeleter,
) {
    private class Plan(
        val leaves: List<Pair<Post, CompanionMember>>,
        val delegations: Map<Post, CompanionMember>,
        val deletions: List<Post>,
    )

    class Outcome(
        val leftRooms: List<ChatRoom>,
        val deletedRooms: List<ChatRoom>,
        val delegations: Map<Post, User>,
        val deletionApplicants: Map<Post, List<User>>,
    )

    /**
     * [parties] are locked by the caller and [joined] holds their JOINED memberships, locked after
     * them; [leaver] is JOINED in each. Returns what happened so the caller publishes the events.
     */
    fun exit(leaver: User, parties: List<Post>, joined: List<CompanionMember>): Outcome {
        val plan = classify(leaver, parties, joined)
        val (pending, delegatedPending) = lockPending(plan)
        val users = loadUsers(plan.delegations.values.map { it.user.id } + pending.map { it.applicant.id })
        val rooms = chatRoomRepository.findAllWithPostByPartyUuidIn(parties.map { it.legacyPartyUuid }).associateBy {
            it.post.id
        }

        applyLeaves(plan)
        // A new host has not seen the party's pending requests, whatever the old host read.
        delegatedPending.forEach { it.markHostUnread() }
        val newHosts = plan.delegations.mapValues { (_, successor) -> users.getValue(successor.user.id) }
        val deletedRooms = plan.deletions.mapNotNull { rooms[it.id] }
        deleter.deleteAll(plan.deletions, deletedRooms)

        return Outcome(
            leftRooms = plan.leaves.mapNotNull { (post, _) -> rooms[post.id] },
            deletedRooms = deletedRooms,
            delegations = newHosts,
            deletionApplicants = plan.deletions.associateWith { post ->
                pending.filter { it.post.id == post.id }.map { users.getValue(it.applicant.id) }
            },
        )
    }

    private fun classify(leaver: User, parties: List<Post>, joined: List<CompanionMember>): Plan {
        val byParty = joined.groupBy { it.post.id }
        val leaves = mutableListOf<Pair<Post, CompanionMember>>()
        val delegations = mutableMapOf<Post, CompanionMember>()
        val deletions = mutableListOf<Post>()
        parties.forEach { post ->
            val members = byParty[post.id].orEmpty()
            val mine = members.firstOrNull { it.user.id == leaver.id } ?: return@forEach
            val handsOver = mine.role == CompanionRole.HOST && post.progressStatus != CompanionProgressStatus.COMPLETED
            val successor = if (handsOver) HostSuccession.pick(members - mine) else null
            when {
                !handsOver -> leaves += post to mine
                successor == null -> deletions += post
                else -> {
                    leaves += post to mine
                    delegations[post] = successor
                }
            }
        }
        return Plan(leaves, delegations, deletions)
    }

    // Pending applications of deleted parties (first: their applicants are told) and of delegated parties
    // (second: unread again for the new host), in one locked batch after the JOINED memberships.
    private fun lockPending(plan: Plan): Pair<List<CompanionApplication>, List<CompanionApplication>> {
        val deletedIds = plan.deletions.map { it.id }.toSet()
        return companionApplicationRepository.lockAllByPartyUuidInAndStatus(
            (plan.deletions + plan.delegations.keys).map { it.legacyPartyUuid },
            ApplicationStatus.PENDING,
        ).partition { it.post.id in deletedIds }
    }

    // Counter and roles under the post lock the caller holds (approve/ban/leave keep `joined` the same way).
    private fun applyLeaves(plan: Plan) {
        plan.leaves.forEach { (post, membership) ->
            membership.leave(successor = plan.delegations[post])
            post.joined--
        }
    }

    private fun loadUsers(ids: Collection<Long>): Map<Long, User> =
        if (ids.isEmpty()) emptyMap() else userRepository.findAllById(ids.toSet()).associateBy { it.id }

    companion object {
        /** Close reason for the leave API; the withdrawal closes every session with USER_WITHDRAWN instead. */
        val LEAVE_REASON = ChatAccessRevocationReason.MEMBER_LEFT
    }
}
