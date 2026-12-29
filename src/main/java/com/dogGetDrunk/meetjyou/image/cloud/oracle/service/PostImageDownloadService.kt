package com.dogGetDrunk.meetjyou.image.cloud.oracle.service

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.post.PostRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionSystemException
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

/**
 * Download PARs of post images, issued only for posts that exist and are not hidden. A private post is
 * reachable by its link, so it counts; whether an image was uploaded is not checked.
 *
 * Deliberately not @Transactional: the visibility read ends before the OCI calls (the image routes are
 * excluded from open-in-view).
 */
@Service
class PostImageDownloadService(
    private val postRepository: PostRepository,
    private val postImgService: PostImgService,
    transactionManager: PlatformTransactionManager,
) {
    private val readOnlyTransaction = TransactionTemplate(transactionManager).also { it.isReadOnly = true }

    fun resolveOriginal(postUuid: UUID): ParResponse {
        if (postUuid !in visibleAmong(listOf(postUuid))) throw PostNotFoundException(postUuid)
        return postImgService.createPostOriginalImgDownloadPars(postUuid)
    }

    /** Same length and order as [postUuids]; null where there is no visible post. */
    fun resolveThumbnails(postUuids: List<UUID>): List<ParResponse?> {
        val visible = visibleAmong(postUuids)
        val shown = postUuids.filter { it in visible }.distinct()
        return if (shown.isEmpty()) {
            postUuids.map { null }
        } else {
            val pars = shown.zip(postImgService.createPostThumbnailImgDownloadPars(shown)).toMap()
            postUuids.map { pars[it] }
        }
    }

    private fun visibleAmong(postUuids: List<UUID>): Set<UUID> =
        readOnlyTransaction.execute { postRepository.findVisibleUuidsIn(postUuids).toSet() }
            ?: throw TransactionSystemException("Post visibility transaction returned no result")
}
