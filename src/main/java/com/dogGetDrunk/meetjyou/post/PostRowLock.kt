package com.dogGetDrunk.meetjyou.post

import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

/**
 * The root lock of a companion: post → applications → memberships. Returns the committed row whether or
 * not the post is already loaded.
 */
interface PostRowLock {
    /**
     * Locks the visible post's row (`SELECT ... FOR UPDATE`) and returns it with its committed state, or
     * null when there is none or it was hidden meanwhile. Discards unflushed changes on that post, so call
     * it before modifying the post.
     */
    fun lockVisibleByUuid(uuid: UUID): Post?

    /** [lockVisibleByUuid] for the old party routes: by the legacy party uuid, hidden posts included. */
    fun lockByLegacyPartyUuid(legacyPartyUuid: UUID): Post?

    /**
     * Locks the posts of the given ids in one query, in id order. Does not refresh each row (that would be
     * one query per row), so call it before reading those posts in the transaction.
     */
    fun lockAllByIdIn(ids: Collection<Long>): List<Post>
}

class PostRowLockImpl(private val entityManager: EntityManager) : PostRowLock {

    override fun lockVisibleByUuid(uuid: UUID): Post? = lockOne(LOCK_BY_UUID_QUERY, uuid)?.takeUnless { it.hidden }

    override fun lockByLegacyPartyUuid(legacyPartyUuid: UUID): Post? =
        lockOne(LOCK_BY_LEGACY_PARTY_UUID_QUERY, legacyPartyUuid)

    private fun lockOne(query: String, uuid: UUID): Post? {
        val post = entityManager.createQuery(query, Post::class.java)
            .setParameter(UUID_PARAM, uuid)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
            .firstOrNull()
            ?: return null
        // An already-managed post comes back untouched from the locked query, so re-read it under the lock
        // to see the latest committed row. A plain refresh would re-read this transaction's old snapshot
        // under REPEATABLE READ, so the refresh is a locking read too.
        entityManager.refresh(post, LockModeType.PESSIMISTIC_WRITE)
        return post
    }

    override fun lockAllByIdIn(ids: Collection<Long>): List<Post> {
        if (ids.isEmpty()) return emptyList()
        return entityManager.createQuery(LOCK_ALL_QUERY, Post::class.java)
            .setParameter(IDS_PARAM, ids)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
    }

    private companion object {
        const val UUID_PARAM = "uuid"
        const val IDS_PARAM = "ids"
        const val LOCK_BY_UUID_QUERY = "SELECT p FROM Post p WHERE p.uuid = :$UUID_PARAM"
        const val LOCK_BY_LEGACY_PARTY_UUID_QUERY = "SELECT p FROM Post p WHERE p.legacyPartyUuid = :$UUID_PARAM"
        const val LOCK_ALL_QUERY = "SELECT p FROM Post p WHERE p.id IN :$IDS_PARAM ORDER BY p.id"
    }
}
