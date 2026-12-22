package com.dogGetDrunk.meetjyou.companion.plan

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface CompanionPlanMarkerRepository : JpaRepository<CompanionPlanMarker, Long> {
    // Store summaries load batched by default_batch_fetch_size, as for personal markers.
    fun findAllByCompanionPlanUuidOrderByDayNumAscIdxAsc(companionPlanUuid: UUID): List<CompanionPlanMarker>

    // Row by row on purpose, like MarkerRepository.deleteAllByPlan: a bulk delete followed by inserts on the
    // same plan id range deadlocked under load on the personal route.
    fun deleteAllByCompanionPlan(companionPlan: CompanionPlan)

    // Party bulk delete only: the parties are locked and no insert can race it.
    @Modifying(flushAutomatically = true)
    @Query("""
        DELETE FROM CompanionPlanMarker m
        WHERE m.companionPlan.id IN (SELECT p.id FROM CompanionPlan p WHERE p.party.id IN :partyIds)
    """)
    fun deleteAllByPartyIdIn(@Param("partyIds") partyIds: Collection<Long>): Int
}
