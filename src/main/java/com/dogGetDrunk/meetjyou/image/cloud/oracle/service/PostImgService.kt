package com.dogGetDrunk.meetjyou.image.cloud.oracle.service

import com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.image.ImageTarget
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class PostImgService(
    private val oracleObjectStorageService: OracleObjectStorageService,
) {
    fun createPostImgUploadPars(uuid: UUID): List<ParResponse> =
        listOf(
            oracleObjectStorageService.createUploadPar(ImageTarget.POST_ORIGINAL.toObjectName(uuid)),
            oracleObjectStorageService.createUploadPar(ImageTarget.POST_THUMBNAIL.toObjectName(uuid)),
        )

    fun createPostOriginalImgDownloadPars(uuid: UUID): ParResponse =
        oracleObjectStorageService.createDownloadPar(ImageTarget.POST_ORIGINAL.toObjectName(uuid))

    fun createPostThumbnailImgDownloadPars(uuids: List<UUID>): List<ParResponse> =
        uuids.map {
            oracleObjectStorageService.createDownloadPar(ImageTarget.POST_THUMBNAIL.toObjectName(it))
        }

    /** Both objects are always attempted; true only when neither is left in storage. */
    fun deletePostImg(uuid: UUID): Boolean {
        val originalDeleted = oracleObjectStorageService.deleteObject(ImageTarget.POST_ORIGINAL.toObjectName(uuid))
        val thumbnailDeleted = oracleObjectStorageService.deleteObject(ImageTarget.POST_THUMBNAIL.toObjectName(uuid))
        return originalDeleted && thumbnailDeleted
    }

    /** For a user's delete request: a file left in storage is reported, not answered as success. */
    fun removePostImg(uuid: UUID) {
        if (!deletePostImg(uuid)) {
            throw ExternalServiceException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE, uuid.toString())
        }
    }
}
