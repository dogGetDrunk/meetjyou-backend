package com.dogGetDrunk.meetjyou.companion.plan

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface CompanionPlanRepository : JpaRepository<CompanionPlan, Long> {
    fun findByPostLegacyPartyUuid(partyUuid: UUID): CompanionPlan?
    fun findByUuid(uuid: UUID): CompanionPlan?
    fun existsByPostLegacyPartyUuid(partyUuid: UUID): Boolean

    // Lists batch-load the plans of a page of parties in one query (never one per party).
    fun findAllByPostIdIn(postIds: Collection<Long>): List<CompanionPlan>

    // Locking read for marker replace, taken after the post row lock (post -> companion plan). Make it the
    // plan's first read in the transaction: an entity already in the persistence context is returned as is.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM CompanionPlan p WHERE p.post.legacyPartyUuid = :partyUuid")
    fun findForUpdateByPartyUuid(@Param("partyUuid") partyUuid: UUID): CompanionPlan?

    // Party bulk delete only (no FK cascades): the parties are locked and about to go.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM CompanionPlan p WHERE p.post.id IN :postIds")
    fun deleteAllByPostIdIn(@Param("postIds") postIds: Collection<Long>): Int
}
