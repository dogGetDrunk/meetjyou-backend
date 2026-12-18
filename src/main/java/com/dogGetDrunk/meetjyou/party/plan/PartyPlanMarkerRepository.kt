package com.dogGetDrunk.meetjyou.party.plan

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface PartyPlanMarkerRepository : JpaRepository<PartyPlanMarker, Long> {
    // Store summaries load batched by default_batch_fetch_size, as for personal markers.
    fun findAllByPartyPlan_UuidOrderByDayNumAscIdxAsc(partyPlanUuid: UUID): List<PartyPlanMarker>

    // Row by row on purpose, like MarkerRepository.deleteAllByPlan: a bulk delete followed by inserts on the
    // same plan id range deadlocked under load on the personal route.
    fun deleteAllByPartyPlan(partyPlan: PartyPlan)

    // Party bulk delete only: the parties are locked and no insert can race it.
    @Modifying(flushAutomatically = true)
    @Query("""
        DELETE FROM PartyPlanMarker m
        WHERE m.partyPlan.id IN (SELECT p.id FROM PartyPlan p WHERE p.party.id IN :partyIds)
    """)
    fun deleteAllByPartyIdIn(@Param("partyIds") partyIds: Collection<Long>): Int
}
