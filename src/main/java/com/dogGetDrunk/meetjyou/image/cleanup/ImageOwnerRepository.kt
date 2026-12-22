package com.dogGetDrunk.meetjyou.image.cleanup

import com.dogGetDrunk.meetjyou.companion.Party
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param
import java.util.UUID

/**
 * Existence checks for [OrphanImageSweepScheduler], kept here instead of growing the party and post
 * repositories. Scalar on purpose: the sweep only needs to know which uuids still have a row.
 */
interface ImageOwnerRepository : Repository<Party, Long> {
    @Query("SELECT p.uuid FROM Party p WHERE p.uuid IN :uuids")
    fun findExistingPartyUuids(@Param("uuids") uuids: Collection<UUID>): List<UUID>

    @Query("SELECT p.uuid FROM Post p WHERE p.uuid IN :uuids")
    fun findExistingPostUuids(@Param("uuids") uuids: Collection<UUID>): List<UUID>
}
