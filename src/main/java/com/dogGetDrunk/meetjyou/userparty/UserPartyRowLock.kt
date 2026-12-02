package com.dogGetDrunk.meetjyou.userparty

import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

/** Membership row lock that returns the committed row whether or not it is already loaded (#222). */
interface UserPartyRowLock {
    /**
     * Locks the membership row (`SELECT ... FOR UPDATE`) and returns it with its committed state,
     * or null if the row no longer exists (e.g. a concurrent cancel deleted it).
     * Discards unflushed changes on that membership, so call it before modifying it.
     */
    fun lockByPartyUuidAndUserUuid(partyUuid: UUID, userUuid: UUID): UserParty?

    /**
     * Locks every membership of the party in the given status (`SELECT ... FOR UPDATE`) in one query.
     * Lock the party row first (party → membership, the order approve uses).
     *
     * Unlike the single-row lock this does not refresh each row (that would be one query per row),
     * so a membership of this party already loaded earlier in the transaction comes back with its
     * old state. Call it before reading those memberships. The user is not fetch-joined on purpose:
     * on MySQL `FOR UPDATE` would lock the joined user rows too.
     */
    fun lockAllByPartyUuidAndMemberStatus(partyUuid: UUID, memberStatus: MemberStatus): List<UserParty>
}

class UserPartyRowLockImpl(private val entityManager: EntityManager) : UserPartyRowLock {

    override fun lockByPartyUuidAndUserUuid(partyUuid: UUID, userUuid: UUID): UserParty? {
        val membership = entityManager.createQuery(LOCK_QUERY, UserParty::class.java)
            .setParameter(PARTY_UUID_PARAM, partyUuid)
            .setParameter(USER_UUID_PARAM, userUuid)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
            .firstOrNull()
            ?: return null
        // Same reason as PartyRowLockImpl: a locked query returns an already-managed instance as is,
        // and a plain refresh would re-read this transaction's REPEATABLE READ snapshot.
        entityManager.refresh(membership, LockModeType.PESSIMISTIC_WRITE)
        return membership
    }

    override fun lockAllByPartyUuidAndMemberStatus(partyUuid: UUID, memberStatus: MemberStatus): List<UserParty> =
        entityManager.createQuery(LOCK_ALL_BY_STATUS_QUERY, UserParty::class.java)
            .setParameter(PARTY_UUID_PARAM, partyUuid)
            .setParameter(MEMBER_STATUS_PARAM, memberStatus)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList

    companion object {
        private const val PARTY_UUID_PARAM = "partyUuid"
        private const val USER_UUID_PARAM = "userUuid"
        private const val MEMBER_STATUS_PARAM = "memberStatus"
        private const val LOCK_QUERY =
            "SELECT up FROM UserParty up WHERE up.party.uuid = :$PARTY_UUID_PARAM AND up.user.uuid = :$USER_UUID_PARAM"

        /** Public so the statement-count test can look up this query's statistics by its string. */
        const val LOCK_ALL_BY_STATUS_QUERY = """
            SELECT up FROM UserParty up
            WHERE up.party.uuid = :$PARTY_UUID_PARAM AND up.memberStatus = :$MEMBER_STATUS_PARAM
        """
    }
}
