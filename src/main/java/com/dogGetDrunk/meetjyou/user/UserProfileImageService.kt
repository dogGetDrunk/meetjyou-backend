package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ProfileImageNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.UserImgService
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionSystemException
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

/**
 * Entry point of the profile image routes. Download PARs are issued only for users whose photo the
 * app shows, by the same rule as [UserDisplay]: a withdrawn user (from the withdrawal request on), an
 * unknown uuid and a user without a photo get none. Without this check anyone holding a uuid could
 * fetch a withdrawn user's photo until the purge job deletes it.
 *
 * Deliberately not @Transactional, like CompanionImageService: the DB reads finish in a short
 * read-only transaction that returns plain values, and the OCI calls run after it (the image routes
 * are excluded from open-in-view). Pinned by ImageParConnectionIntegrationTest.
 */
@Service
class UserProfileImageService(
    private val userProfileImageRepository: UserProfileImageRepository,
    private val userImgService: UserImgService,
    private val userService: UserService,
    private val currentUserProvider: CurrentUserProvider,
    transactionManager: PlatformTransactionManager,
) {
    private val readOnlyTransaction = TransactionTemplate(transactionManager).also { it.isReadOnly = true }

    fun createUploadPars(): List<ParResponse> = userImgService.createUserProfileImgUploadPars(currentUserProvider.uuid)

    fun resolveOriginal(userUuid: UUID): ParResponse {
        val shown = readOnlyTransaction.execute { shownUuidsOf(listOf(userUuid)) }.orEmpty()
        if (userUuid !in shown) throw ProfileImageNotFoundException(userUuid)
        return userImgService.createUserProfileOriginalImgDownloadPars(userUuid)
    }

    /** Same length and order as [userUuids]; null where the photo is not shown. */
    fun resolveThumbnails(userUuids: List<UUID>): List<ParResponse?> {
        val shown = readOnlyTransaction.execute { shownUuidsOf(userUuids) }
            ?: throw TransactionSystemException("Profile thumbnail transaction returned no result")
        return userUuids.map { uuid -> if (uuid in shown) createThumbnailPar(uuid) else null }
    }

    // The flag stays on until both files are gone, so a failed delete can be retried.
    fun delete() {
        val uuid = currentUserProvider.uuid
        if (!userImgService.deleteUserProfileImg(uuid)) {
            throw ExternalServiceException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE, uuid.toString())
        }
        userService.clearProfileImage()
    }

    private fun createThumbnailPar(uuid: UUID): ParResponse? =
        userImgService.createUserProfileThumbnailImgDownloadPars(listOf(uuid)).firstOrNull()

    private fun shownUuidsOf(userUuids: List<UUID>): Set<UUID> =
        userProfileImageRepository.findAllByUuidIn(userUuids)
            .filter { UserDisplay.of(it).hasProfileImage }
            .map { it.uuid }
            .toSet()
}
