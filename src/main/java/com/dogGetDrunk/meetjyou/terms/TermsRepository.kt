package com.dogGetDrunk.meetjyou.terms

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

@Repository
interface TermsRepository : JpaRepository<Terms, Long> {
    // The current version of each type: in force (effectiveAt <= now) with no later version also in
    // force; on equal effectiveAt the later-saved row (larger id) wins. Status is not read: a scheduled
    // publish still marks the previous row INACTIVE, which only a rolled-back image relies on.
    @Query(
        """
        SELECT t
        FROM Terms t
        WHERE t.effectiveAt <= :now
          AND NOT EXISTS (
              SELECT 1
              FROM Terms later
              WHERE later.type = t.type
                AND later.effectiveAt <= :now
                AND (later.effectiveAt > t.effectiveAt OR (later.effectiveAt = t.effectiveAt AND later.id > t.id))
          )
        ORDER BY t.required DESC, t.id ASC
        """,
    )
    fun findCurrentTerms(now: Instant): List<Terms>

    // Same rule as findCurrentTerms, for one type.
    fun findFirstByTypeAndEffectiveAtLessThanEqualOrderByEffectiveAtDescIdDesc(type: TermsType, now: Instant): Terms?

    fun findAllByUuidIn(uuids: Collection<UUID>): List<Terms>

    fun findByUuid(uuid: UUID): Terms?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Terms t WHERE t.uuid = :uuid")
    fun findByUuidForUpdate(uuid: UUID): Terms?

    // Publish only: finds the row it marks INACTIVE. Reads that decide the current version never filter by status.
    fun findByTypeAndStatus(type: TermsType, status: TermsStatus): Terms?

    fun existsByTypeAndVersion(type: TermsType, version: String): Boolean

    fun existsByTypeAndIdNotAndEffectiveAtLessThanEqual(type: TermsType, id: Long, effectiveAt: Instant): Boolean
}
