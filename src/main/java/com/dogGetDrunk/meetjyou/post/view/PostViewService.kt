package com.dogGetDrunk.meetjyou.post.view

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.temporal.ChronoUnit

@Service
class PostViewService(
    private val postViewCountRepository: PostViewCountRepository,
    private val postViewLogRepository: PostViewLogRepository,
) {
    private val log = LoggerFactory.getLogger(PostViewService::class.java)

    // Default propagation: the only caller (PostService.getPostByUuid) has no outer transaction,
    // so this commits or rolls back on its own without holding a second connection.
    // Known limit, accepted: the log check and the upsert are not atomic, so two concurrent views
    // by the same user (a double tap) can both pass the check and count twice. The harm is one
    // extra view on a low-precision metric; making it atomic needs insert-or-lock ordering to
    // avoid gap-lock deadlocks, which was judged not worth it.
    @Transactional
    fun incrementIfEligible(postId: Long, userId: Long) {
        val tenMinutesAgo = Instant.now().minus(10, ChronoUnit.MINUTES)
        val existingLog = postViewLogRepository.findById(PostViewLogId(userId, postId))

        if (existingLog.isPresent && existingLog.get().viewedAt.isAfter(tenMinutesAgo)) {
            return
        }

        postViewLogRepository.upsertViewedAt(userId, postId, Instant.now())
        postViewCountRepository.upsertIncrement(postId)
        log.debug("View count incremented. postId={}, userId={}", postId, userId)
    }

    @Transactional(readOnly = true)
    fun getViewCount(postId: Long): Long {
        return postViewCountRepository.findById(postId).map { it.views }.orElse(0L)
    }

    @Transactional(readOnly = true)
    fun getViewCounts(postIds: List<Long>): Map<Long, Long> {
        return postViewCountRepository.findAllByPostIdIn(postIds).associate { it.postId to it.views }
    }

    /** A post that leaves the public lists starts over: published again, it counts from zero. */
    @Transactional
    fun deleteViews(postId: Long) {
        postViewCountRepository.deleteAllByPostIdIn(listOf(postId))
        postViewLogRepository.deleteAllByPostIdIn(listOf(postId))
    }

    // Not @Transactional: every batch commits on its own (deleteOldLogs has its own transaction),
    // so a large backlog never holds one long transaction with all its deleted rows locked.
    // Repeats until a batch comes back short, so a backlog over one batch is drained in one run.
    @Scheduled(fixedDelay = 600_000L)
    fun cleanupOldViewLogs() {
        val cutoff = Instant.now().minus(10, ChronoUnit.MINUTES)
        var total = 0
        do {
            val deleted = postViewLogRepository.deleteOldLogs(cutoff, CLEANUP_BATCH_SIZE)
            total += deleted
        } while (deleted == CLEANUP_BATCH_SIZE)
        log.debug("Cleaned up {} post_view_logs older than {}", total, cutoff)
    }

    private companion object {
        const val CLEANUP_BATCH_SIZE = 1000
    }
}
