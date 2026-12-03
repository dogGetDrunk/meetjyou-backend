package com.dogGetDrunk.meetjyou.userparty

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface UserPartyRepository : JpaRepository<UserParty, Long>, UserPartyRowLock {

    fun findByParty_UuidAndRole(partyUuid: UUID, role: PartyRole): UserParty?

    // Current host = HOST && JOINED (UserParty.isCurrentHost). Role and status are parameters so the
    // query stays free of enum literals; callers pass PartyRole.HOST and MemberStatus.JOINED.
    @Query("""
        select up from UserParty up
        join fetch up.user
        join fetch up.party
        where up.party.uuid in :partyUuids and up.role = :role and up.memberStatus = :memberStatus
    """)
    fun findAllWithUserByPartyUuidInAndRoleAndMemberStatus(
        @Param("partyUuids") partyUuids: Collection<UUID>,
        @Param("role") role: PartyRole,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<UserParty>

    @Query("""
        select up from UserParty up
        join fetch up.user
        where up.party.uuid = :partyUuid and up.memberStatus = :memberStatus
    """)
    fun findAllWithUserByPartyUuidAndMemberStatus(
        @Param("partyUuid") partyUuid: UUID,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<UserParty>
    fun findByParty_UuidAndUser_Uuid(
        partyUuid: UUID,
        userUuid: UUID
    ): UserParty?

    fun findAllByParty_UuidInAndUser_Uuid(
        partyUuids: List<UUID>,
        userUuid: UUID,
    ): List<UserParty>

    fun findAllByParty_UuidAndUser_UuidIn(
        partyUuid: UUID,
        userUuids: Collection<UUID>,
    ): List<UserParty>

    @Query(
        value = """
            select up
            from UserParty up
            join fetch up.party p
            left join fetch p.plan
            where up.user.uuid = :userUuid
        """,
        countQuery = """
            select count(up)
            from UserParty up
            where up.user.uuid = :userUuid
        """
    )
    fun findAllWithPartyByUserUuid(
        @Param("userUuid") userUuid: UUID,
        pageable: Pageable,
    ): Page<UserParty>

    @Query(
        """
        select up
        from UserParty up
        join fetch up.party
        where up.user.uuid = :userUuid
          and up.memberStatus = :memberStatus
        """
    )
    fun findAllWithPartyByUserUuidAndMemberStatus(
        @Param("userUuid") userUuid: UUID,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<UserParty>

    @Query(
        value = """
            select up
            from UserParty up
            join fetch up.party
            where up.user.uuid = :userUuid
              and up.memberStatus = :memberStatus
        """,
        countQuery = """
            select count(up)
            from UserParty up
            where up.user.uuid = :userUuid
              and up.memberStatus = :memberStatus
        """
    )
    fun findAllWithPartyByUserUuidAndMemberStatus(
        @Param("userUuid") userUuid: UUID,
        @Param("memberStatus") memberStatus: MemberStatus,
        pageable: Pageable,
    ): Page<UserParty>

    fun deleteAllByParty_Uuid(partyUuid: UUID): Int

    fun deleteByParty_UuidAndUser_Uuid(partyUuid: UUID, userUuid: UUID): Int

    // Scalar on purpose: the withdrawal reads party ids without loading parties or memberships, so
    // its party lock (PartyRowLock.lockAllByIdIn) is the first read of those rows.
    @Query("select up.party.id from UserParty up where up.user.id = :userId and up.memberStatus = :memberStatus")
    fun findPartyIdsByUserIdAndMemberStatus(
        @Param("userId") userId: Long,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<Long>

    // Bulk deletes run at once and flush pending changes first; no automatic clear, so the caller's
    // unflushed membership and party changes survive.
    @Modifying(flushAutomatically = true)
    @Query("delete from UserParty up where up.id in :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    @Modifying(flushAutomatically = true)
    @Query("delete from UserParty up where up.party.id in :partyIds")
    fun deleteAllByPartyIdIn(@Param("partyIds") partyIds: Collection<Long>): Int

    // Purge job: every remaining row of the purged users, whatever its status or role.
    @Modifying(flushAutomatically = true)
    @Query("delete from UserParty up where up.user.id in :userIds")
    fun deleteAllByUserIdIn(@Param("userIds") userIds: Collection<Long>): Int

    @Query("""
        select up from UserParty up
        join fetch up.user
        join fetch up.party
        where up.party in (
            select h.party from UserParty h
            where h.user.uuid = :hostUuid and h.role = 'HOST' and h.memberStatus = 'JOINED'
        )
        and up.memberStatus = 'PENDING'
        order by up.joinedAt desc
    """)
    fun findAllPendingRequestsForHost(@Param("hostUuid") hostUuid: UUID): List<UserParty>

    @Query(
        value = """
            select up from UserParty up
            join fetch up.user
            join fetch up.party
            where up.party in (
                select h.party from UserParty h
                where h.user.uuid = :hostUuid and h.role = 'HOST' and h.memberStatus = 'JOINED'
            )
            and up.memberStatus = 'PENDING'
            order by up.joinedAt desc
        """,
        countQuery = """
            select count(up) from UserParty up
            where up.party in (
                select h.party from UserParty h
                where h.user.uuid = :hostUuid and h.role = 'HOST' and h.memberStatus = 'JOINED'
            )
            and up.memberStatus = 'PENDING'
        """
    )
    fun findAllPendingRequestsForHost(@Param("hostUuid") hostUuid: UUID, pageable: Pageable): Page<UserParty>

    @Query("""
        select count(up) from UserParty up
        where up.party in (
            select h.party from UserParty h
            where h.user.uuid = :hostUuid and h.role = 'HOST' and h.memberStatus = 'JOINED'
        )
        and up.memberStatus = 'PENDING'
        and up.hostRead = false
    """)
    fun countUnreadPendingRequestsForHost(@Param("hostUuid") hostUuid: UUID): Long

    @Query("""
        select up from UserParty up
        join fetch up.party
        where up.user.uuid = :userUuid
        and up.role = 'MEMBER'
        and up.memberStatus in ('PENDING', 'JOINED', 'REJECTED')
        order by up.statusChangedAt desc
    """)
    fun findAllSentApplicationsByUserUuid(@Param("userUuid") userUuid: UUID): List<UserParty>

    @Query("""
        select count(up) from UserParty up
        where up.user.uuid = :userUuid
        and up.role = 'MEMBER'
        and up.memberStatus = 'PENDING'
    """)
    fun countPendingSentApplications(@Param("userUuid") userUuid: UUID): Long

    @Query("""
        select count(up) from UserParty up
        where up.user.uuid = :userUuid
        and up.role = 'MEMBER'
        and up.memberStatus in ('JOINED', 'REJECTED')
        and up.applicantRead = false
    """)
    fun countChangedUnreadSentApplications(@Param("userUuid") userUuid: UUID): Long

    @Query(
        value = """
            select up from UserParty up
            join fetch up.party
            where up.user.uuid = :userUuid
            and up.role = 'MEMBER'
            and up.memberStatus in ('PENDING', 'JOINED', 'REJECTED')
        """,
        countQuery = """
            select count(up) from UserParty up
            where up.user.uuid = :userUuid
            and up.role = 'MEMBER'
            and up.memberStatus in ('PENDING', 'JOINED', 'REJECTED')
        """
    )
    fun findAllSentApplicationsByUserUuid(
        @Param("userUuid") userUuid: UUID,
        pageable: Pageable,
    ): Page<UserParty>

}
