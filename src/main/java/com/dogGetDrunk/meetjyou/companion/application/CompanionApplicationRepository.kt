package com.dogGetDrunk.meetjyou.companion.application

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface CompanionApplicationRepository : JpaRepository<CompanionApplication, Long>, CompanionApplicationRowLock {

    // Plain read on purpose: the request path decides under the party lock, and a locking read that
    // matches nothing would gap-lock the applicant index and deadlock first applications elsewhere.
    fun findFirstByPartyUuidAndApplicantUuidOrderByIdDesc(partyUuid: UUID, applicantUuid: UUID): CompanionApplication?

    @Query("""
        select pa from CompanionApplication pa
        join fetch pa.applicant
        where pa.party.uuid = :partyUuid and pa.status = :status
    """)
    fun findAllWithApplicantByPartyUuidAndStatus(
        @Param("partyUuid") partyUuid: UUID,
        @Param("status") status: ApplicationStatus,
    ): List<CompanionApplication>

    fun findAllByPartyIdInAndApplicantIdInAndStatus(
        partyIds: Collection<Long>,
        applicantIds: Collection<Long>,
        status: ApplicationStatus,
    ): List<CompanionApplication>

    // The viewer's latest application per party; older ones of the same party are history only.
    @Query("""
        select pa from CompanionApplication pa
        where pa.applicant.uuid = :applicantUuid
          and pa.party.uuid in :partyUuids
          and pa.id = (
            select max(pa2.id) from CompanionApplication pa2
            where pa2.party = pa.party and pa2.applicant = pa.applicant
          )
    """)
    fun findLatestByApplicantUuidAndPartyUuidIn(
        @Param("applicantUuid") applicantUuid: UUID,
        @Param("partyUuids") partyUuids: Collection<UUID>,
    ): List<CompanionApplication>

    // Bulk deletes run at once and flush pending changes first; no automatic clear.
    @Modifying(flushAutomatically = true)
    @Query("delete from CompanionApplication pa where pa.id in :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    @Modifying(flushAutomatically = true)
    @Query("delete from CompanionApplication pa where pa.party.id in :partyIds")
    fun deleteAllByPartyIdIn(@Param("partyIds") partyIds: Collection<Long>): Int

    @Modifying(flushAutomatically = true)
    @Query("delete from CompanionApplication pa where pa.applicant.id in :applicantIds")
    fun deleteAllByApplicantIdIn(@Param("applicantIds") applicantIds: Collection<Long>): Int
}
