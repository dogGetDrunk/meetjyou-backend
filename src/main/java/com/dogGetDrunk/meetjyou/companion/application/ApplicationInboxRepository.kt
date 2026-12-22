package com.dogGetDrunk.meetjyou.companion.application

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param
import java.util.UUID

/**
 * The notification center's and the applicant's views of applications: the host's received
 * applications and the applicant's sent ones. Read-only; read flags change on the loaded entities.
 */
interface ApplicationInboxRepository : Repository<CompanionApplication, Long> {

    @Query("""
        select pa from CompanionApplication pa
        join fetch pa.applicant
        join fetch pa.party
        where pa.party in ($HOSTED_PARTIES)
          and pa.status = 'PENDING'
    """)
    fun findAllPendingForHost(@Param("hostUuid") hostUuid: UUID): List<CompanionApplication>

    @Query(
        value = """
            select pa from CompanionApplication pa
            join fetch pa.applicant
            join fetch pa.party
            where pa.party in ($HOSTED_PARTIES)
              and pa.status = 'PENDING'
        """,
        countQuery = """
            select count(pa) from CompanionApplication pa
            where pa.party in ($HOSTED_PARTIES)
              and pa.status = 'PENDING'
        """,
    )
    fun findAllPendingForHost(@Param("hostUuid") hostUuid: UUID, pageable: Pageable): Page<CompanionApplication>

    @Query("""
        select count(pa) from CompanionApplication pa
        where pa.party in ($HOSTED_PARTIES)
          and pa.status = 'PENDING'
          and pa.hostRead = false
    """)
    fun countUnreadPendingForHost(@Param("hostUuid") hostUuid: UUID): Long

    @Query("""
        select pa from CompanionApplication pa
        join fetch pa.party
        where pa.applicant.uuid = :applicantUuid and $SHOWN_SENT
        order by pa.statusChangedAt desc
    """)
    fun findAllSentByApplicantUuid(@Param("applicantUuid") applicantUuid: UUID): List<CompanionApplication>

    @Query(
        value = """
            select pa from CompanionApplication pa
            join fetch pa.party
            where pa.applicant.uuid = :applicantUuid and $SHOWN_SENT
        """,
        countQuery = """
            select count(pa) from CompanionApplication pa
            where pa.applicant.uuid = :applicantUuid and $SHOWN_SENT
        """,
    )
    fun findAllSentByApplicantUuid(
        @Param("applicantUuid") applicantUuid: UUID,
        pageable: Pageable,
    ): Page<CompanionApplication>

    // Only the latest application of a pair can be PENDING, so no "latest" filter is needed here.
    @Query("""
        select count(pa) from CompanionApplication pa
        where pa.applicant.uuid = :applicantUuid and pa.status = 'PENDING'
    """)
    fun countPendingSent(@Param("applicantUuid") applicantUuid: UUID): Long

    @Query("""
        select count(pa) from CompanionApplication pa
        where pa.applicant.uuid = :applicantUuid and $SHOWN_SENT
          and pa.status <> 'PENDING'
          and pa.applicantRead = false
    """)
    fun countChangedUnreadSent(@Param("applicantUuid") applicantUuid: UUID): Long

    companion object {
        // Parties the user currently hosts (HOST + JOINED, CompanionMember.isCurrentHost).
        private const val HOSTED_PARTIES = """
            select h.party from CompanionMember h
            where h.user.uuid = :hostUuid and h.role = 'HOST' and h.memberStatus = 'JOINED'
        """

        // What the applicant's sent lists show, the same set the single membership row used to give:
        // the latest application per party, and an accepted one only while the applicant is still a
        // plain member (a left or banned member's row, and a delegated host's, used to drop out).
        private const val SHOWN_SENT = """
            pa.id = (
                select max(pa2.id) from CompanionApplication pa2
                where pa2.party = pa.party and pa2.applicant = pa.applicant
            )
            and (
                pa.status <> 'ACCEPTED'
                or exists (
                    select 1 from CompanionMember m
                    where m.party = pa.party and m.user = pa.applicant
                      and m.role = 'MEMBER' and m.memberStatus = 'JOINED'
                )
            )
        """
    }
}
