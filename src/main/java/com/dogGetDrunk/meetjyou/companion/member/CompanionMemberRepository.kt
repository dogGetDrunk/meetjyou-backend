package com.dogGetDrunk.meetjyou.companion.member

import com.dogGetDrunk.meetjyou.post.Post
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface CompanionMemberRepository : JpaRepository<CompanionMember, Long>, CompanionMemberRowLock {

    fun findByPostLegacyPartyUuidAndRole(partyUuid: UUID, role: CompanionRole): CompanionMember?

    // Current host = HOST && JOINED (CompanionMember.isCurrentHost). Role and status are parameters so the
    // query stays free of enum literals; callers pass CompanionRole.HOST and MemberStatus.JOINED.
    @Query("""
        select up from CompanionMember up
        join fetch up.user
        join fetch up.post
        where up.post.legacyPartyUuid in :partyUuids and up.role = :role and up.memberStatus = :memberStatus
    """)
    fun findAllWithUserByPartyUuidInAndRoleAndMemberStatus(
        @Param("partyUuids") partyUuids: Collection<UUID>,
        @Param("role") role: CompanionRole,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<CompanionMember>

    @Query("""
        select up from CompanionMember up
        join fetch up.user
        where up.post.legacyPartyUuid = :partyUuid and up.memberStatus = :memberStatus
    """)
    fun findAllWithUserByPartyUuidAndMemberStatus(
        @Param("partyUuid") partyUuid: UUID,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<CompanionMember>
    fun findByPostLegacyPartyUuidAndUserUuid(
        partyUuid: UUID,
        userUuid: UUID
    ): CompanionMember?

    fun findAllByPostLegacyPartyUuidInAndUserUuid(
        partyUuids: List<UUID>,
        userUuid: UUID,
    ): List<CompanionMember>

    // Takes the post, not its number: a chat room's number is also a Long and used to equal its post's,
    // so passing it by mistake compiled and read another post's members.
    @Query("""
        select up from CompanionMember up
        join fetch up.user
        join fetch up.post
        where up.post = :post and up.memberStatus = :memberStatus
    """)
    fun findAllWithUserAndPostByPostAndMemberStatus(
        @Param("post") post: Post,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<CompanionMember>

    @Query(
        value = """
            select up
            from CompanionMember up
            join fetch up.post p
            where up.user.uuid = :userUuid
        """,
        countQuery = """
            select count(up)
            from CompanionMember up
            where up.user.uuid = :userUuid
        """
    )
    fun findAllWithPostByUserUuid(
        @Param("userUuid") userUuid: UUID,
        pageable: Pageable,
    ): Page<CompanionMember>

    @Query(
        """
        select up
        from CompanionMember up
        join fetch up.post
        where up.user.uuid = :userUuid
          and up.memberStatus = :memberStatus
        """
    )
    fun findAllWithPostByUserUuidAndMemberStatus(
        @Param("userUuid") userUuid: UUID,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<CompanionMember>

    @Query(
        value = """
            select up
            from CompanionMember up
            join fetch up.post
            where up.user.uuid = :userUuid
              and up.memberStatus = :memberStatus
        """,
        countQuery = """
            select count(up)
            from CompanionMember up
            where up.user.uuid = :userUuid
              and up.memberStatus = :memberStatus
        """
    )
    fun findAllWithPostByUserUuidAndMemberStatus(
        @Param("userUuid") userUuid: UUID,
        @Param("memberStatus") memberStatus: MemberStatus,
        pageable: Pageable,
    ): Page<CompanionMember>

    // The next two leave out hidden drafts: the post routes list only companions with a visible post.
    @Query(
        value = """
            select up
            from CompanionMember up
            join fetch up.post p
            left join fetch p.place
            where up.user.uuid = :userUuid and p.hidden = false
        """,
        countQuery = """
            select count(up)
            from CompanionMember up
            where up.user.uuid = :userUuid and up.post.hidden = false
        """
    )
    fun findAllWithVisiblePostByUserUuid(
        @Param("userUuid") userUuid: UUID,
        pageable: Pageable,
    ): Page<CompanionMember>

    @Query(
        value = """
            select up
            from CompanionMember up
            join fetch up.post p
            left join fetch p.place
            where up.user.uuid = :userUuid
              and up.memberStatus = :memberStatus
              and p.hidden = false
        """,
        countQuery = """
            select count(up)
            from CompanionMember up
            where up.user.uuid = :userUuid
              and up.memberStatus = :memberStatus
              and up.post.hidden = false
        """
    )
    fun findAllWithVisiblePostByUserUuidAndMemberStatus(
        @Param("userUuid") userUuid: UUID,
        @Param("memberStatus") memberStatus: MemberStatus,
        pageable: Pageable,
    ): Page<CompanionMember>

    // Scalar on purpose: the withdrawal reads post ids without loading posts or memberships, so
    // its post lock (PostRowLock.lockAllByIdIn) is the first read of those rows.
    @Query("select up.post.id from CompanionMember up where up.user.id = :userId and up.memberStatus = :memberStatus")
    fun findPostIdsByUserIdAndMemberStatus(
        @Param("userId") userId: Long,
        @Param("memberStatus") memberStatus: MemberStatus,
    ): List<Long>

    // Bulk deletes run at once and flush pending changes first; no automatic clear, so the caller's
    // unflushed membership and party changes survive.
    @Modifying(flushAutomatically = true)
    @Query("delete from CompanionMember up where up.id in :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    @Modifying(flushAutomatically = true)
    @Query("delete from CompanionMember up where up.post.id in :postIds")
    fun deleteAllByPostIdIn(@Param("postIds") postIds: Collection<Long>): Int

    // Purge job: every remaining membership of the purged users, whatever its status or role.
    @Modifying(flushAutomatically = true)
    @Query("delete from CompanionMember up where up.user.id in :userIds")
    fun deleteAllByUserIdIn(@Param("userIds") userIds: Collection<Long>): Int
}
