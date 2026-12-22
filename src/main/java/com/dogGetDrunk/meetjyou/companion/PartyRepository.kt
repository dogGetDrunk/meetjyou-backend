package com.dogGetDrunk.meetjyou.companion

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface PartyRepository : JpaRepository<Party, Long>, PartyRowLock {
    fun findByUuid(uuid: UUID): Party?
    fun findAllByUuidIn(uuids: List<UUID>): List<Party>

    // Last step of the party-exit bulk delete (CompanionBulkDeleter): runs at once, after a flush.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Party p WHERE p.id IN :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    // Scalar on purpose: resolves which party row to lock without loading the post or party into
    // the persistence context ahead of that lock.
    @Query("SELECT p.party.uuid FROM Post p WHERE p.uuid = :postUuid")
    fun findUuidByPostUuid(@Param("postUuid") postUuid: UUID): UUID?

    // Admin lookup: the party that owns this party plan.
    @Query(
        value = """
            SELECT p FROM Party p
            WHERE EXISTS (SELECT 1 FROM CompanionPlan pp WHERE pp.party = p AND pp.uuid = :planUuid)
        """,
        countQuery = """
            SELECT COUNT(p) FROM Party p
            WHERE EXISTS (SELECT 1 FROM CompanionPlan pp WHERE pp.party = p AND pp.uuid = :planUuid)
        """,
    )
    fun findAllByCompanionPlanUuid(@Param("planUuid") planUuid: UUID, pageable: Pageable): Page<Party>
}
