package com.dogGetDrunk.meetjyou.chat.room

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

@Repository
interface ChatRoomRepository : JpaRepository<ChatRoom, Long> {
    fun findByUuid(uuid: UUID): ChatRoom?
    fun findByPostLegacyPartyUuid(partyUuid: UUID): ChatRoom?

    /**
     * Locks the room row (`SELECT ... FOR UPDATE`) to serialize message sends in one room. The next
     * send's INSERT, and so its id, waits for this transaction's commit, so a room's messages become
     * visible in id order: the read cursor counts every id at or below it as seen, and a smaller id
     * committing after a larger one was read would never count as unread.
     *
     * Make it the transaction's first read of the room. The row lock is taken either way, but a room
     * already loaded in the transaction comes back as that managed instance, not re-read under the
     * lock; the send path only needs the lock, so no locked refresh as in PostRowLock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select cr from ChatRoom cr where cr.uuid = :uuid")
    fun lockByUuid(@Param("uuid") uuid: UUID): ChatRoom?

    @Query(
        """
        select p.legacyPartyUuid
        from ChatRoom cr
        join cr.post p
        where cr.uuid = :roomUuid
        """
    )
    fun findPartyUuidByRoomUuid(roomUuid: UUID): UUID?

    @Query(
        """
        select new com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion(p.legacyPartyUuid, p.uuid, p.hidden)
        from ChatRoom cr
        join cr.post p
        where cr.uuid = :roomUuid
        """
    )
    fun findCompanionByRoomUuid(roomUuid: UUID): ChatRoomCompanion?

    /**
     * The room, its companion and the user's membership in one round trip: no row means no room, null
     * membership columns mean the user never joined.
     */
    @Query(
        """
        select cr.id as roomId, p.legacyPartyUuid as partyUuid, p.uuid as postUuid, p.hidden as hidden, u.id as userId,
               up.id as membershipId, up.memberStatus as memberStatus
        from ChatRoom cr
        join cr.post p
        left join User u on u.uuid = :userUuid
        left join CompanionMember up on up.post = p and up.user = u
        where cr.uuid = :roomUuid
        """
    )
    fun findAccess(@Param("roomUuid") roomUuid: UUID, @Param("userUuid") userUuid: UUID): ChatRoomAccessRow?

    @Query(
        """
        select cr
        from ChatRoom cr
        join fetch cr.post
        where cr.post.legacyPartyUuid in :partyUuids
        """
    )
    fun findAllWithPostByPartyUuidIn(
        @Param("partyUuids") partyUuids: Collection<UUID>,
    ): List<ChatRoom>

    // Party-exit bulk delete: runs at once after a flush, after the rooms' messages and participants.
    @Modifying(flushAutomatically = true)
    @Query("delete from ChatRoom cr where cr.id in :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    // Null when the companion has no plan or the plan has no notice.
    @Query(
        "SELECT p.noticeUpdatedAt FROM CompanionPlan p JOIN ChatRoom r ON r.post = p.post WHERE r.uuid = :roomUuid",
    )
    fun findNoticeUpdatedAt(@Param("roomUuid") roomUuid: UUID): Instant?
}
