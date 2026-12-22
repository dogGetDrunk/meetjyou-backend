package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import org.springframework.stereotype.Repository

/**
 * The only writer of `companion_member.last_read_message_id`. A read cursor must only move forward, and
 * a plain load-compare-flush lets two overlapping writes land the smaller value last, so callers
 * lock the rows with [lockCursors], decide which ones move, then write them with [advance].
 */
@Repository
class ChatReadCursorStore(
    private val entityManager: EntityManager,
) {

    /**
     * Locks the memberships (`SELECT ... FOR UPDATE`, id order) and returns their committed cursor
     * by membership id; a missing key means the row is gone. Scalar columns, not entities: a locked
     * entity query hands back an already-managed instance with this transaction's old value.
     */
    fun lockCursors(membershipIds: Collection<Long>): Map<Long, Long?> {
        if (membershipIds.isEmpty()) return emptyMap()
        val rows = entityManager.createNativeQuery(LOCK_CURSORS_SQL)
            .setParameter(IDS_PARAM, membershipIds)
            .resultList
        return rows.associate { row ->
            val columns = row as Array<*>
            (columns[0] as Number).toLong() to (columns[1] as Number?)?.toLong()
        }
    }

    /**
     * Locks one membership row (`FOR UPDATE`) and returns its committed cursor and status, or null
     * when the row is gone. Reading the status under the lock lets the room entry recheck the
     * membership and read the cursor in one round trip; scalar columns for the same reason as
     * [lockCursors].
     */
    fun lockMembership(membershipId: Long): LockedMembership? {
        val rows = entityManager.createQuery(LOCK_MEMBERSHIP_JPQL, Array<Any?>::class.java)
            .setParameter(ID_PARAM, membershipId)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
        val columns = rows.firstOrNull() ?: return null
        return LockedMembership(cursor = columns[0] as Long?, memberStatus = columns[1] as MemberStatus)
    }

    data class LockedMembership(val cursor: Long?, val memberStatus: MemberStatus)

    /**
     * Sets the cursor to [messageId] where it is behind; the guard keeps it monotonic even without
     * the lock. Bypasses the persistence context: a managed [CompanionMember] keeps its old cursor, and
     * `@DynamicUpdate` keeps that stale value from being flushed back.
     */
    fun advance(membershipIds: Collection<Long>, messageId: Long): Int {
        if (membershipIds.isEmpty()) return 0
        return entityManager.createQuery(ADVANCE_JPQL)
            .setParameter(IDS_PARAM, membershipIds)
            .setParameter(MESSAGE_ID_PARAM, messageId)
            .executeUpdate()
    }

    private companion object {
        const val IDS_PARAM = "ids"
        const val MESSAGE_ID_PARAM = "messageId"
        const val ID_PARAM = "id"
        const val LOCK_MEMBERSHIP_JPQL =
            "SELECT up.lastReadMessageId, up.memberStatus FROM CompanionMember up WHERE up.id = :$ID_PARAM"
        const val LOCK_CURSORS_SQL =
            "SELECT id, last_read_message_id FROM companion_member WHERE id IN (:$IDS_PARAM) ORDER BY id FOR UPDATE"
        const val ADVANCE_JPQL = """
            UPDATE CompanionMember up SET up.lastReadMessageId = :$MESSAGE_ID_PARAM
            WHERE up.id IN :$IDS_PARAM
              AND (up.lastReadMessageId IS NULL OR up.lastReadMessageId < :$MESSAGE_ID_PARAM)
        """
    }
}
