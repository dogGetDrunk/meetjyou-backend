package com.dogGetDrunk.meetjyou.companion.member

import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

/** Membership row locks taken when a member leaves or withdraws (post → membership order). */
interface CompanionMemberRowLock {
    /**
     * Locks every membership of the parties in the given status (`SELECT ... FOR UPDATE`) in one query.
     * Lock the post rows first (post → membership). Empty in, empty out.
     *
     * Does not refresh each row (that would be one query per row), so a membership of these parties
     * already loaded earlier in the transaction comes back with its old state. Call it before reading
     * those memberships. The user is not fetch-joined on purpose: on MySQL `FOR UPDATE` would lock the
     * joined user rows too.
     */
    fun lockAllByPartyUuidInAndMemberStatus(
        partyUuids: Collection<UUID>,
        memberStatus: MemberStatus,
    ): List<CompanionMember>

    /**
     * Locks one user's memberships in the given statuses (`SELECT ... FOR UPDATE`), latest committed
     * state. Lock the parties first where the caller will write them (post → membership).
     */
    fun lockAllByUserIdAndMemberStatusIn(userId: Long, memberStatuses: Collection<MemberStatus>): List<CompanionMember>
}

class CompanionMemberRowLockImpl(private val entityManager: EntityManager) : CompanionMemberRowLock {

    override fun lockAllByPartyUuidInAndMemberStatus(
        partyUuids: Collection<UUID>,
        memberStatus: MemberStatus,
    ): List<CompanionMember> {
        if (partyUuids.isEmpty()) return emptyList()
        return entityManager.createQuery(LOCK_ALL_BY_PARTIES_QUERY, CompanionMember::class.java)
            .setParameter(PARTY_UUIDS_PARAM, partyUuids)
            .setParameter(MEMBER_STATUS_PARAM, memberStatus)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
    }

    override fun lockAllByUserIdAndMemberStatusIn(
        userId: Long,
        memberStatuses: Collection<MemberStatus>,
    ): List<CompanionMember> =
        entityManager.createQuery(LOCK_ALL_BY_USER_QUERY, CompanionMember::class.java)
            .setParameter(USER_ID_PARAM, userId)
            .setParameter(MEMBER_STATUSES_PARAM, memberStatuses)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList

    companion object {
        private const val PARTY_UUIDS_PARAM = "partyUuids"
        private const val USER_ID_PARAM = "userId"
        private const val MEMBER_STATUSES_PARAM = "memberStatuses"
        private const val MEMBER_STATUS_PARAM = "memberStatus"
        private const val LOCK_ALL_BY_PARTIES_QUERY = """
            SELECT up FROM CompanionMember up
            WHERE up.post.legacyPartyUuid IN :$PARTY_UUIDS_PARAM AND up.memberStatus = :$MEMBER_STATUS_PARAM
        """
        private const val LOCK_ALL_BY_USER_QUERY = """
            SELECT up FROM CompanionMember up
            WHERE up.user.id = :$USER_ID_PARAM AND up.memberStatus IN :$MEMBER_STATUSES_PARAM
        """
    }
}
