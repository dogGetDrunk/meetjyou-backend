package com.dogGetDrunk.meetjyou.companion

import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

/** Party row lock that returns the committed row whether or not the party is already loaded (#172). */
interface PartyRowLock {
    /**
     * Locks the party row (`SELECT ... FOR UPDATE`) and returns it with its committed state.
     * Discards unflushed changes on that party, so call it before modifying the party.
     */
    fun lockByUuid(uuid: UUID): Party?

    /**
     * Locks the given parties (`SELECT ... FOR UPDATE`) in one query, in id order. Unlike [lockByUuid]
     * it does not refresh each row (that would be one query per row), so a party already loaded in
     * this transaction comes back with its old state: make this the transaction's first read of them.
     */
    fun lockAllByIdIn(ids: Collection<Long>): List<Party>
}

class PartyRowLockImpl(private val entityManager: EntityManager) : PartyRowLock {

    override fun lockByUuid(uuid: UUID): Party? {
        val party = entityManager.createQuery(LOCK_QUERY, Party::class.java)
            .setParameter(UUID_PARAM, uuid)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
            .firstOrNull()
            ?: return null
        // A locked query hands back the already-managed instance untouched if the party was loaded
        // earlier in this transaction. Re-read it under the lock: a locking read sees the latest
        // committed row, while a plain refresh would still see this transaction's old snapshot.
        entityManager.refresh(party, LockModeType.PESSIMISTIC_WRITE)
        return party
    }

    override fun lockAllByIdIn(ids: Collection<Long>): List<Party> {
        if (ids.isEmpty()) return emptyList()
        return entityManager.createQuery(LOCK_ALL_BY_ID_QUERY, Party::class.java)
            .setParameter(IDS_PARAM, ids)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
    }

    private companion object {
        const val UUID_PARAM = "uuid"
        const val IDS_PARAM = "ids"
        const val LOCK_QUERY = "SELECT p FROM Party p WHERE p.uuid = :$UUID_PARAM"
        const val LOCK_ALL_BY_ID_QUERY = "SELECT p FROM Party p WHERE p.id IN :$IDS_PARAM ORDER BY p.id"
    }
}
