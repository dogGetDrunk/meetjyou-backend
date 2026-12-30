package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.util.UUID

/**
 * Reads by post uuid see visible posts only: a hidden post is a companion without a post for everyone
 * who looks for a post. Reads by the legacy party uuid see both.
 */
@Repository
interface PostRepository : JpaRepository<Post, Long>, PostRowLock, PostListQueries, PostListSearch {
    @Query("SELECT p FROM Post p WHERE p.uuid = :uuid AND p.hidden = false")
    fun findVisibleByUuid(@Param("uuid") uuid: UUID): Post?

    @Query("SELECT p.uuid FROM Post p WHERE p.uuid IN :uuids AND p.hidden = false")
    fun findVisibleUuidsIn(@Param("uuids") uuids: Collection<UUID>): List<UUID>

    // Scalar on purpose: the post routes translate their uuid before the service's own transaction, whose
    // first read of the post must be its row lock. The value never changes, so it cannot go stale.
    @Query("SELECT p.legacyPartyUuid FROM Post p WHERE p.uuid = :uuid AND p.hidden = false")
    fun findLegacyPartyUuidByVisibleUuid(@Param("uuid") uuid: UUID): UUID?

    @Query(
        value = "SELECT p FROM Post p LEFT JOIN FETCH p.place WHERE p.hidden = false",
        countQuery = "SELECT COUNT(p) FROM Post p WHERE p.hidden = false",
    )
    fun findAllVisible(pageable: Pageable): Page<Post>

    fun findByLegacyPartyUuid(legacyPartyUuid: UUID): Post?
    fun findAllByLegacyPartyUuidIn(legacyPartyUuids: Collection<UUID>): List<Post>

    // Last step of the companion bulk delete (CompanionBulkDeleter): runs at once, after a flush.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Post p WHERE p.id IN :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    // Visible posts of the companions [hostUuid] currently hosts (HOST && JOINED). Private ones only for the
    // host: [includePrivate].
    @Query(
        value = """
            SELECT p FROM Post p LEFT JOIN FETCH p.place
            LEFT JOIN FETCH p.author
            WHERE p.hidden = false AND (:includePrivate = true OR p.isPublic = true) AND EXISTS (
                SELECT 1 FROM CompanionMember up WHERE up.post = p AND up.user.uuid = :hostUuid
                AND up.role = :role AND up.memberStatus = :memberStatus
            )
        """,
        countQuery = """
            SELECT COUNT(p) FROM Post p
            WHERE p.hidden = false AND (:includePrivate = true OR p.isPublic = true) AND EXISTS (
                SELECT 1 FROM CompanionMember up WHERE up.post = p AND up.user.uuid = :hostUuid
                AND up.role = :role AND up.memberStatus = :memberStatus
            )
        """,
    )
    fun findAllByHost(
        @Param("hostUuid") hostUuid: UUID,
        @Param("role") role: CompanionRole,
        @Param("memberStatus") memberStatus: MemberStatus,
        @Param("includePrivate") includePrivate: Boolean,
        pageable: Pageable,
    ): Page<Post>

    // Admin lookup: the companion that owns this plan copy.
    @Query(
        value = """
            SELECT p FROM Post p
            WHERE EXISTS (SELECT 1 FROM CompanionPlan pp WHERE pp.post = p AND pp.uuid = :planUuid)
        """,
        countQuery = """
            SELECT COUNT(p) FROM Post p
            WHERE EXISTS (SELECT 1 FROM CompanionPlan pp WHERE pp.post = p AND pp.uuid = :planUuid)
        """,
    )
    fun findAllByCompanionPlanUuid(@Param("planUuid") planUuid: UUID, pageable: Pageable): Page<Post>

    /** [findAllByCompanionPlanUuid] for the post routes: a hidden draft is left out. */
    @Query(
        value = """
            SELECT p FROM Post p LEFT JOIN FETCH p.place
            WHERE p.hidden = false
            AND EXISTS (SELECT 1 FROM CompanionPlan pp WHERE pp.post = p AND pp.uuid = :planUuid)
        """,
        countQuery = """
            SELECT COUNT(p) FROM Post p
            WHERE p.hidden = false
            AND EXISTS (SELECT 1 FROM CompanionPlan pp WHERE pp.post = p AND pp.uuid = :planUuid)
        """,
    )
    fun findAllVisibleByCompanionPlanUuid(@Param("planUuid") planUuid: UUID, pageable: Pageable): Page<Post>
}
