package com.dogGetDrunk.meetjyou.plan

import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface PlanRepository : JpaRepository<Plan, Long> {
    fun findByUuid(uuid: UUID): Plan?
    fun findAllByOwner_Uuid(ownerUuid: UUID, pageable: Pageable): Page<Plan>
    fun existsByUuid(uuid: UUID): Boolean

    // One query for the plans a host hands over; place is read by the plan response.
    @Query("SELECT p FROM Plan p LEFT JOIN FETCH p.place WHERE p.id IN :ids")
    fun findAllWithPlaceByIdIn(@Param("ids") ids: Collection<Long>): List<Plan>

    // Purge job: plans of these owners that no party and no post links to (linked ones are kept).
    @Query("""
        SELECT p.id FROM Plan p
        WHERE p.owner.id IN :ownerIds
          AND NOT EXISTS (SELECT 1 FROM Party pa WHERE pa.plan = p)
          AND NOT EXISTS (SELECT 1 FROM Post po WHERE po.plan = p)
    """)
    fun findUnlinkedIdsByOwnerIdIn(@Param("ownerIds") ownerIds: Collection<Long>): List<Long>

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Plan p WHERE p.id IN :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    // Locking read (SELECT ... FOR UPDATE): concurrent marker replacements of the same plan wait
    // here. Make it the first read of the transaction: an entity already in the persistence context
    // is returned as is, and an earlier plain read would pin the REPEATABLE READ snapshot.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Plan p WHERE p.uuid = :uuid")
    fun findForUpdateByUuid(@Param("uuid") uuid: UUID): Plan?
}
