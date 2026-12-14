package com.dogGetDrunk.meetjyou.plan

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface MarkerRepository : JpaRepository<Marker, Long> {
    fun findByUuid(uuid: UUID): Marker?

    // Every marker read that builds a response goes through these two, with the store joined in: the
    // response carries each marker's store summary. Without the join, default_batch_fetch_size would
    // still load the stores in batched IN queries, one more query per 100 stores.
    // Plain (non-locking) reads; the only lock on the marker paths is the plan row (PlanRepository).
    @EntityGraph(attributePaths = ["placeRef"])
    fun findAllByPlan_UuidOrderByDayNumAscIdxAsc(planUuid: UUID): List<Marker>

    @EntityGraph(attributePaths = ["placeRef"])
    fun findAllByPlan_UuidInOrderByDayNumAscIdxAsc(planUuids: List<UUID>): List<Marker>

    // NOTE: tried a bulk `@Modifying @Query("DELETE ... WHERE m.plan = :plan")` here to avoid the
    // row-by-row derived delete, but under concurrent load it caused InnoDB gap-lock deadlocks
    // against the immediately-following saveAll() insert on the same plan_id range (confirmed via
    // k6 load test: 19 "Deadlock found when trying to get lock" 500s on PUT .../markers). Reverted
    // — marker counts per plan are small, so the row-by-row delete's extra statements are cheap
    // compared to the deadlock risk of a bulk delete sharing a transaction with a same-key insert.
    fun deleteAllByPlan(plan: Plan)

    // Purge job only. Safe as a bulk delete, unlike the replace path above: only the owner edits a
    // plan's markers, and a purged owner is withdrawn with every token revoked, so no insert races it.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Marker m WHERE m.plan.id IN :planIds")
    fun deleteAllByPlanIdIn(@Param("planIds") planIds: Collection<Long>): Int
}
