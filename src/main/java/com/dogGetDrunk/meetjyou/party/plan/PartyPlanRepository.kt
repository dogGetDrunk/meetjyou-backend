package com.dogGetDrunk.meetjyou.party.plan

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface PartyPlanRepository : JpaRepository<PartyPlan, Long> {
    fun findByParty_Uuid(partyUuid: UUID): PartyPlan?
    fun findByUuid(uuid: UUID): PartyPlan?
    fun existsByParty_Uuid(partyUuid: UUID): Boolean

    // Lists batch-load the plans of a page of parties in one query (never one per party).
    fun findAllByParty_IdIn(partyIds: Collection<Long>): List<PartyPlan>

    // Locking read for marker replace, taken after the party row lock (party -> party plan). Make it the
    // plan's first read in the transaction: an entity already in the persistence context is returned as is.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PartyPlan p WHERE p.party.uuid = :partyUuid")
    fun findForUpdateByParty_Uuid(@Param("partyUuid") partyUuid: UUID): PartyPlan?

    // Party bulk delete only (no FK cascades): the parties are locked and about to go.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM PartyPlan p WHERE p.party.id IN :partyIds")
    fun deleteAllByPartyIdIn(@Param("partyIds") partyIds: Collection<Long>): Int
}
