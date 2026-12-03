package com.dogGetDrunk.meetjyou.image.cleanup

import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.PartyImgService
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.PostImgService
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import java.time.Duration
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Deletes the images of deleted parties and posts right after the deleting transaction commits.
 *
 * The OCI calls run on a dedicated thread, not the request thread: an AFTER_COMMIT listener and
 * open-in-view both run before the request's connection is released, so a synchronous OCI call would
 * hold a pooled connection while it waits. Best effort: a failure is only logged, and anything missed
 * (failure, full queue, shutdown) is picked up by [OrphanImageSweepScheduler] the next day.
 *
 * The executor is not a Spring bean on purpose: any Executor bean switches off Boot's
 * applicationTaskExecutor. One thread keeps deletions in submission order.
 */
@Component
class DeletedImageCleanupListener(
    private val partyImgService: PartyImgService,
    private val postImgService: PostImgService,
) {
    private val log = LoggerFactory.getLogger(DeletedImageCleanupListener::class.java)

    private val executor = ThreadPoolExecutor(
        THREADS,
        THREADS,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(QUEUE_CAPACITY),
        namedThreads(),
    )

    // No fallbackExecution: every publisher deletes rows inside a transaction, so an event outside
    // one is a bug, and deleting images of rows that may still exist would be worse than skipping.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun on(event: DeletedImageOwnersEvent) {
        if (event.partyUuids.isEmpty() && event.postUuids.isEmpty()) return
        try {
            executor.execute { deleteImages(event) }
        } catch (e: RejectedExecutionException) {
            log.warn(
                "Image cleanup queue rejected a task; the daily sweep will delete them. parties={}, posts={}",
                event.partyUuids,
                event.postUuids,
                e,
            )
        }
    }

    /** Test hook: waits until every task submitted before this call has finished. */
    internal fun awaitIdle(timeout: Duration): Boolean {
        val done = CountDownLatch(1)
        executor.execute { done.countDown() }
        return done.await(timeout.toMillis(), TimeUnit.MILLISECONDS)
    }

    @PreDestroy
    fun shutdown() {
        executor.shutdown()
    }

    // Never lets an exception kill the only worker thread; OracleObjectStorageService already logs
    // each failed object.
    @Suppress("TooGenericExceptionCaught")
    private fun deleteImages(event: DeletedImageOwnersEvent) {
        try {
            event.partyUuids.forEach { partyImgService.deletePartyImg(it) }
            event.postUuids.forEach { postImgService.deletePostImg(it) }
            log.info("Deleted images of deleted rows. parties={}, posts={}", event.partyUuids, event.postUuids)
        } catch (e: Exception) {
            log.warn(
                "Image cleanup after commit failed; the daily sweep will retry. parties={}, posts={}",
                event.partyUuids,
                event.postUuids,
                e,
            )
        }
    }

    private fun namedThreads(): ThreadFactory {
        val counter = AtomicInteger()
        return ThreadFactory { runnable ->
            val thread = Thread(runnable, "$THREAD_NAME_PREFIX${counter.incrementAndGet()}")
            thread.isDaemon = true
            thread
        }
    }

    companion object {
        const val THREAD_NAME_PREFIX = "image-cleanup-"
        private const val THREADS = 1
        private const val QUEUE_CAPACITY = 1000
    }
}
