package com.dogGetDrunk.meetjyou.companion.plan

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface CompanionPlanRepository : JpaRepository<CompanionPlan, Long> {
    fun findByPartyUuid(partyUuid: UUID): CompanionPlan?
    fun findByUuid(uuid: UUID): CompanionPlan?
    fun existsByPartyUuid(partyUuid: UUID): Boolean

    // Lists batch-load the plans of a page of parties in one query (never one per party).
    fun findAllByPartyIdIn(partyIds: Collection<Long>): List<CompanionPlan>

    // Locking read for marker replace, taken after the party row lock (party -> party plan). Make it the
    // plan's first read in the transaction: an entity already in the persistence context is returned as is.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM CompanionPlan p WHERE p.party.uuid = :partyUuid")
    fun findForUpdateByPartyUuid(@Param("partyUuid") partyUuid: UUID): CompanionPlan?

    // Party bulk delete only (no FK cascades): the parties are locked and about to go.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM CompanionPlan p WHERE p.party.id IN :partyIds")
    fun deleteAllByPartyIdIn(@Param("partyIds") partyIds: Collection<Long>): Int
}
