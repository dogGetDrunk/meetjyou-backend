package com.dogGetDrunk.meetjyou.post

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import com.dogGetDrunk.meetjyou.plan.Plan
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import java.util.UUID

@Repository
interface PostRepository : JpaRepository<Post, Long>, PostRowLock {
    fun findByUuid(uuid: UUID): Post?
    fun findByParty_Uuid(partyUuid: UUID): Post?

    // Scalar on purpose: the orphan image sweep only needs to know which uuids still exist.
    @Query("SELECT p.uuid FROM Post p WHERE p.uuid IN :uuids")
    fun findExistingUuids(@Param("uuids") uuids: Collection<UUID>): List<UUID>
    fun findAllByParty_UuidIn(partyUuids: Collection<UUID>): List<Post>
    override fun findAll(pageable: Pageable): Page<Post>
    fun findAllByPlan_UuidIn(planUuids: Collection<UUID>): List<Post>

    // Party-exit bulk delete: after the posts' child rows, before the party.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Post p WHERE p.id IN :ids")
    fun deleteAllByIdIn(@Param("ids") ids: Collection<Long>): Int

    // Bulk on purpose: an UPDATE reads the latest committed row, so a post re-linked to another
    // plan after the caller's snapshot is skipped instead of being overwritten (#201).
    @Modifying
    @Query("UPDATE Post p SET p.plan = null, p.isPlanPublic = null WHERE p.plan = :plan")
    fun detachPlan(@Param("plan") plan: Plan): Int

    @Query("SELECT p.uuid FROM Post p WHERE p.party.uuid = :partyUuid")
    fun findUuidByPartyUuid(@Param("partyUuid") partyUuid: UUID): UUID?

    // Posts of the parties [hostUuid] currently hosts (HOST && JOINED). The party and its place are
    // fetched because the response's capacity, itinerary and destination come from the party.
    @Query(
        value = """
            SELECT p FROM Post p JOIN FETCH p.party pa LEFT JOIN FETCH pa.place
            LEFT JOIN FETCH p.author LEFT JOIN FETCH p.plan
            WHERE EXISTS (
                SELECT 1 FROM UserParty up WHERE up.party = pa AND up.user.uuid = :hostUuid
                AND up.role = :role AND up.memberStatus = :memberStatus
            )
        """,
        countQuery = """
            SELECT COUNT(p) FROM Post p WHERE EXISTS (
                SELECT 1 FROM UserParty up WHERE up.party = p.party AND up.user.uuid = :hostUuid
                AND up.role = :role AND up.memberStatus = :memberStatus
            )
        """,
    )
    fun findAllByHost(
        @Param("hostUuid") hostUuid: UUID,
        @Param("role") role: PartyRole,
        @Param("memberStatus") memberStatus: MemberStatus,
        pageable: Pageable,
    ): Page<Post>

    @Query(
        value = """
            SELECT p FROM Post p JOIN FETCH p.party pa LEFT JOIN FETCH pa.place
            LEFT JOIN FETCH p.author LEFT JOIN FETCH p.plan
        """,
        countQuery = "SELECT COUNT(p) FROM Post p",
    )
    fun findAllWithAuthor(pageable: Pageable): Page<Post>
}
