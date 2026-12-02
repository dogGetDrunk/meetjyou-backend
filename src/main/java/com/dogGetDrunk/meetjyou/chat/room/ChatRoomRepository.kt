package com.dogGetDrunk.meetjyou.chat.room

import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface ChatRoomRepository : JpaRepository<ChatRoom, Long> {
    fun findByUuid(uuid: UUID): ChatRoom?
    fun findByParty_Uuid(partyUuid: UUID): ChatRoom?

    @Query(
        """
        select p.uuid
        from ChatRoom cr
        join cr.party p
        where cr.uuid = :roomUuid
        """
    )
    fun findPartyUuidByRoomUuid(roomUuid: UUID): UUID?

    @Query(
        """
        select cr
        from ChatRoom cr
        join fetch cr.party
        where cr.party.uuid in :partyUuids
        """
    )
    fun findAllWithPartyByPartyUuidIn(
        @Param("partyUuids") partyUuids: Collection<UUID>,
    ): List<ChatRoom>

    // Party-exit bulk delete: runs at once after a flush, after the rooms' messages and participants.
    @Modifying(flushAutomatically = true)
    @Query("delete from ChatRoom cr where cr.id in :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int
}
