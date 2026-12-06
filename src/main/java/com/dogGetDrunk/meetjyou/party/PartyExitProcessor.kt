package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationStatus
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplication
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import org.springframework.stereotype.Component

/**
 * The one implementation of "user X leaves these parties", for the leave API (one party) and for the
 * account withdrawal (every party). Per party, by state:
 * - completed, or the user is a member → leave only
 * - in progress, the user is host, other members → the first accepted member becomes host ([HostSuccession]),
 *   the plan is handed over ([PartyPlanHandover]), pending requests stay but turn unread for the new host
 * - in progress, the host is alone → the party is deleted ([PartyBulkDeleter]) and its applicants told
 *
 * Callers lock the parties, then their JOINED memberships (party → membership); the parties' pending
 * applications and then posts are locked here (party → membership → application → post). A fixed number of queries
 * whatever the party count; notifications and chat events go out after every write.
 */
@Component
class PartyExitProcessor(
    private val partyApplicationRepository: PartyApplicationRepository,
    private val postRepository: PostRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val userRepository: UserRepository,
    private val handover: PartyPlanHandover,
    private val deleter: PartyBulkDeleter,
) {
    private class Plan(
        val leaves: List<Pair<Party, UserParty>>,
        val delegations: Map<Party, UserParty>,
        val deletions: List<Party>,
    )

    class Outcome(
        val leftRooms: List<ChatRoom>,
        val deletedRooms: List<ChatRoom>,
        val delegations: Map<Party, User>,
        val deletionApplicants: Map<Party, List<User>>,
    )

    /**
     * [parties] are locked by the caller and [joined] holds their JOINED memberships, locked after
     * them; [leaver] is JOINED in each. Returns what happened so the caller publishes the events.
     */
    fun exit(leaver: User, parties: List<Party>, joined: List<UserParty>): Outcome {
        val plan = classify(leaver, parties, joined)
        val (pending, delegatedPending) = lockPending(plan)
        val users = loadUsers(plan.delegations.values.map { it.user.id } + pending.map { it.applicant.id })
        val posts = postRepository.lockAllByPartyUuidIn((plan.delegations.keys + plan.deletions).map { it.uuid })
            .associateBy { it.party.id }
        val rooms = chatRoomRepository.findAllWithPartyByPartyUuidIn(parties.map { it.uuid }).associateBy { it.id }

        applyLeaves(plan)
        // A new host has not seen the party's pending requests, whatever the old host read.
        delegatedPending.forEach { it.markHostUnread() }
        val newHosts = plan.delegations.mapValues { (_, successor) -> users.getValue(successor.user.id) }
        handover.handOver(
            leaver,
            newHosts.map { (party, host) -> PartyPlanHandover.Handover(party, host, posts[party.id]) },
        )
        val deletedRooms = plan.deletions.mapNotNull { rooms[it.id] }
        deleter.deleteAll(plan.deletions, deletedRooms, plan.deletions.mapNotNull { posts[it.id] })

        return Outcome(
            leftRooms = plan.leaves.mapNotNull { (party, _) -> rooms[party.id] },
            deletedRooms = deletedRooms,
            delegations = newHosts,
            deletionApplicants = plan.deletions.associateWith { party ->
                pending.filter { it.party.id == party.id }.map { users.getValue(it.applicant.id) }
            },
        )
    }

    private fun classify(leaver: User, parties: List<Party>, joined: List<UserParty>): Plan {
        val byParty = joined.groupBy { it.party.id }
        val leaves = mutableListOf<Pair<Party, UserParty>>()
        val delegations = mutableMapOf<Party, UserParty>()
        val deletions = mutableListOf<Party>()
        parties.forEach { party ->
            val members = byParty[party.id].orEmpty()
            val mine = members.firstOrNull { it.user.id == leaver.id } ?: return@forEach
            val handsOver = mine.role == PartyRole.HOST && party.progressStatus != PartyProgressStatus.COMPLETED
            val successor = if (handsOver) HostSuccession.pick(members - mine) else null
            when {
                !handsOver -> leaves += party to mine
                successor == null -> deletions += party
                else -> {
                    leaves += party to mine
                    delegations[party] = successor
                }
            }
        }
        return Plan(leaves, delegations, deletions)
    }

    // Pending applications of deleted parties (first: their applicants are told) and of delegated parties
    // (second: unread again for the new host), in one locked batch after the JOINED memberships.
    private fun lockPending(plan: Plan): Pair<List<PartyApplication>, List<PartyApplication>> {
        val deletedIds = plan.deletions.map { it.id }.toSet()
        return partyApplicationRepository.lockAllByPartyUuidInAndStatus(
            (plan.deletions + plan.delegations.keys).map { it.uuid },
            ApplicationStatus.PENDING,
        ).partition { it.party.id in deletedIds }
    }

    // Counter and roles under the party lock the caller holds (approve/ban/leave keep `joined` the same way).
    private fun applyLeaves(plan: Plan) {
        plan.leaves.forEach { (party, membership) ->
            membership.leave(successor = plan.delegations[party])
            party.joined--
        }
    }

    private fun loadUsers(ids: Collection<Long>): Map<Long, User> =
        if (ids.isEmpty()) emptyMap() else userRepository.findAllById(ids.toSet()).associateBy { it.id }

    companion object {
        /** Close reason for the leave API; the withdrawal closes every session with USER_WITHDRAWN instead. */
        val LEAVE_REASON = ChatAccessRevocationReason.MEMBER_LEFT
    }
}
