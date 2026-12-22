package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.PostImgService
import com.dogGetDrunk.meetjyou.post.PostRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionSystemException
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

/**
 * Download PARs for the old party image routes: a companion shows its visible post's image, or none.
 *
 * Deliberately not @Transactional: the DB reads finish in a short read-only transaction that returns
 * plain values, and the OCI calls run after it. This only keeps the pooled connection free because the
 * image routes are excluded from open-in-view (OpenInViewConfig); under open-in-view the request would
 * keep the connection it used for the reads until it ends. Pinned by ImageParConnectionIntegrationTest.
 */
@Service
class CompanionImageService(
    private val postRepository: PostRepository,
    private val postImgService: PostImgService,
    transactionManager: PlatformTransactionManager,
) {
    private val readOnlyTransaction = TransactionTemplate(transactionManager).also { it.isReadOnly = true }

    fun resolveOriginal(partyUuid: UUID): ParResponse? {
        val postUuid = readOnlyTransaction.execute { visiblePostUuidOf(partyUuid) } ?: return null
        return postImgService.createPostOriginalImgDownloadPars(postUuid)
    }

    /** Same length and order as [partyUuids]; null for an unknown party or one without a visible post. */
    fun resolveThumbnails(partyUuids: List<UUID>): List<ParResponse?> {
        val postUuids = readOnlyTransaction.execute { visiblePostUuidsOf(partyUuids) }
            ?: throw TransactionSystemException("Thumbnail source transaction returned no result")
        return partyUuids.map { partyUuid ->
            postUuids[partyUuid]?.let { postImgService.createPostThumbnailImgDownloadPars(listOf(it)).firstOrNull() }
        }
    }

    private fun visiblePostUuidOf(partyUuid: UUID): UUID? {
        val post = postRepository.findByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        return post.publicUuid
    }

    private fun visiblePostUuidsOf(partyUuids: List<UUID>): Map<UUID, UUID?> =
        postRepository.findAllByLegacyPartyUuidIn(partyUuids).associate { it.legacyPartyUuid to it.publicUuid }
}
