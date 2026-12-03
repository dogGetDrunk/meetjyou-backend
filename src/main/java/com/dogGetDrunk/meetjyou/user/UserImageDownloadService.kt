package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ProfileImageNotFoundException
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.UserImgService
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionSystemException
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

/**
 * Issues profile image download PARs only for users whose photo the app shows, by the same rule as
 * [UserDisplay]: a withdrawn user (from the withdrawal request on), an unknown uuid and a user
 * without a photo get none. Without this check anyone holding a uuid could fetch a withdrawn
 * user's photo until the purge job deletes it.
 *
 * Deliberately not @Transactional, like PartyImageDownloadService: the DB reads finish in a short
 * read-only transaction that returns plain values, and the OCI calls run after it (the image routes
 * are excluded from open-in-view). Pinned by ImageParConnectionIntegrationTest.
 */
@Service
class UserImageDownloadService(
    private val userRepository: UserRepository,
    private val userImgService: UserImgService,
    transactionManager: PlatformTransactionManager,
) {
    private val readOnlyTransaction = TransactionTemplate(transactionManager).also { it.isReadOnly = true }

    fun resolveOriginal(userUuid: UUID): ParResponse {
        val shown = readOnlyTransaction.execute { showsPhoto(userRepository.findByUuid(userUuid)) } ?: false
        if (!shown) throw ProfileImageNotFoundException(userUuid)
        return userImgService.createUserProfileOriginalImgDownloadPars(userUuid)
    }

    /** Same length and order as [userUuids]; null where the photo is not shown. */
    fun resolveThumbnails(userUuids: List<UUID>): List<ParResponse?> {
        val shown = readOnlyTransaction.execute { shownUuidsOf(userUuids) }
            ?: throw TransactionSystemException("Profile thumbnail transaction returned no result")
        return userUuids.map { uuid -> if (uuid in shown) createThumbnailPar(uuid) else null }
    }

    private fun createThumbnailPar(uuid: UUID): ParResponse? =
        userImgService.createUserProfileThumbnailImgDownloadPars(listOf(uuid)).firstOrNull()

    private fun shownUuidsOf(userUuids: List<UUID>): Set<UUID> =
        userRepository.findAllByUuidIn(userUuids).filter(::showsPhoto).map { it.uuid }.toSet()

    private fun showsPhoto(user: User?): Boolean = user != null && UserDisplay.of(user).hasProfileImage
}
