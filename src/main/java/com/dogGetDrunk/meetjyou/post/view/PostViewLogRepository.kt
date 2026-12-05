package com.dogGetDrunk.meetjyou.post.view

import org.springframework.data.repository.query.Param
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

@Repository
interface PostViewLogRepository : JpaRepository<PostViewLog, PostViewLogId> {

    @Modifying
    @Query(
        value = "INSERT INTO post_view_logs (user_id, post_id, viewed_at) VALUES (:userId, :postId, :viewedAt) ON DUPLICATE KEY UPDATE viewed_at = :viewedAt",
        nativeQuery = true,
    )
    fun upsertViewedAt(userId: Long, postId: Long, viewedAt: Instant)

    // Its own transaction per call, so each cleanup batch commits and releases its row locks
    // before the next one starts. Returns the number of rows deleted.
    @Transactional
    @Modifying
    @Query(
        value = "DELETE FROM post_view_logs WHERE viewed_at < :cutoff LIMIT :batchSize",
        nativeQuery = true,
    )
    fun deleteOldLogs(cutoff: Instant, batchSize: Int): Int

    // MySQL cascades this from post (V16); explicit so the bulk post delete works on any schema.
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM PostViewLog l WHERE l.id.postId IN :postIds")
    fun deleteAllByPostIdIn(@Param("postIds") postIds: Collection<Long>): Int
}
