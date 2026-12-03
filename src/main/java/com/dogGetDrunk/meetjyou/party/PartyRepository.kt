package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.plan.Plan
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

    // Scalar on purpose: the orphan image sweep only needs to know which uuids still exist.
    @Query("SELECT p.uuid FROM Party p WHERE p.uuid IN :uuids")
    fun findExistingUuids(@Param("uuids") uuids: Collection<UUID>): List<UUID>

    // Last step of the party-exit bulk delete (PartyBulkDeleter): runs at once, after a flush.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Party p WHERE p.id IN :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    // Bulk on purpose, same as PostRepository.detachPlan: skips a party re-linked after the caller's snapshot (#201).
    @Modifying
    @Query("UPDATE Party p SET p.plan = null WHERE p.plan = :plan")
    fun detachPlan(@Param("plan") plan: Plan): Int

    // Scalar on purpose: resolves which party row to lock without loading the post or party into
    // the persistence context ahead of that lock.
    @Query("SELECT p.party.uuid FROM Post p WHERE p.uuid = :postUuid")
    fun findUuidByPostUuid(@Param("postUuid") postUuid: UUID): UUID?

    @Query(
        value = "SELECT p FROM Party p LEFT JOIN FETCH p.plan",
        countQuery = "SELECT COUNT(p) FROM Party p",
    )
    fun findAllWithPlan(pageable: Pageable): Page<Party>

    @Query(
        value = "SELECT p FROM Party p LEFT JOIN FETCH p.plan WHERE p.plan.uuid = :planUuid",
        countQuery = "SELECT COUNT(p) FROM Party p WHERE p.plan.uuid = :planUuid",
    )
    fun findAllByPlanUuidWithPlan(@Param("planUuid") planUuid: UUID, pageable: Pageable): Page<Party>
}
