package com.dogGetDrunk.meetjyou.image.cleanup

import com.dogGetDrunk.meetjyou.post.Post
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param
import java.util.UUID

/**
 * Existence checks for [OrphanImageSweepScheduler], kept here instead of growing the post
 * repository. Scalar on purpose: the sweep only needs to know which uuids still have a row.
 */
interface ImageOwnerRepository : Repository<Post, Long> {
    // Hidden posts included: the old party image route may have uploaded for a post not published yet.
    @Query("SELECT p.uuid FROM Post p WHERE p.uuid IN :uuids")
    fun findExistingPostUuids(@Param("uuids") uuids: Collection<UUID>): List<UUID>
}
