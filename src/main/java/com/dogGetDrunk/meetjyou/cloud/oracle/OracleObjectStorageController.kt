package com.dogGetDrunk.meetjyou.cloud.oracle

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.BulkRequest
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.PartyImgService
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.PostImgService
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.UserImgService
import com.dogGetDrunk.meetjyou.party.PartyImageDownloadService
import com.dogGetDrunk.meetjyou.party.PartyService
import com.dogGetDrunk.meetjyou.post.PostService
import com.dogGetDrunk.meetjyou.user.UserImageDownloadService
import com.dogGetDrunk.meetjyou.user.UserService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID

@RestControllerV1
@RequestMapping
@Tag(name = "이미지 API", description = "프로필, 모집글, 파티 이미지 관련 API를 제공합니다.")
class OracleObjectStorageController(
    private val userImgService: UserImgService,
    private val postImgService: PostImgService,
    private val partyImgService: PartyImgService,
    private val postService: PostService,
    private val partyService: PartyService,
    private val partyImageDownloadService: PartyImageDownloadService,
    private val userService: UserService,
    private val userImageDownloadService: UserImageDownloadService,
    private val currentUserProvider: CurrentUserProvider,
) {
    @Operation(
        summary = "유저 프로필 이미지 업로드 PAR URL 생성",
        description = "유저 프로필 이미지(원본 및 썸네일) 업로드를 위한 PAR URL을 생성합니다.",
    )
    @PostMapping("/users/me/img/profile/par/upload")
    fun createUserImgUploadPar(): ResponseEntity<List<ParResponse>> {
        val response = userImgService.createUserProfileImgUploadPars(currentUserProvider.uuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "유저 프로필 원본 이미지 다운로드 PAR URL 생성",
        description = "탈퇴 신청 이후 회원, 없는 회원, 사진 없는 회원은 구분 없이 404(PROFILE_IMAGE_NOT_FOUND)를 반환합니다.",
    )
    @PostMapping("/users/{userUuid}/img/profile/original/par/download")
    fun createUserOriginalImgDownloadPar(
        @PathVariable userUuid: UUID,
    ): ResponseEntity<ParResponse> {
        val response = userImageDownloadService.resolveOriginal(userUuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "유저 프로필 썸네일 이미지 다운로드 PAR URL 생성",
        description = "요청 순서대로 PAR URL을 생성합니다. 탈퇴 신청 이후 회원, 없는 회원, 사진 없는 회원 자리는 null입니다.",
    )
    @PostMapping("/users/img/profile/thumbnail/par/download")
    fun createUserThumbnailImgDownloadPar(
        @Valid @RequestBody request: BulkRequest,
    ): ResponseEntity<List<ParResponse?>> {
        val response = userImageDownloadService.resolveThumbnails(request.uuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "유저 프로필 이미지 삭제",
        description = "유저 프로필 이미지(원본 및 썸네일)를 삭제합니다.",
    )
    @DeleteMapping("/users/me/img/profile")
    fun deleteUserProfileImg(): ResponseEntity<Unit> {
        userImgService.deleteUserProfileImg(currentUserProvider.uuid)
        userService.clearProfileImage()
        return ResponseEntity.noContent().build()
    }

    @Operation(
        summary = "모집글 이미지 업로드 PAR URL 생성",
        description = "모집글 이미지(원본 및 썸네일) 업로드를 위한 PAR URL을 생성합니다.",
    )
    @PostMapping("/posts/{postUuid}/img/par/upload")
    fun createPostImgUploadPar(
        @PathVariable postUuid: UUID,
    ): ResponseEntity<List<ParResponse>> {
        postService.assertCurrentUserIsPostHost(postUuid)

        val response = postImgService.createPostImgUploadPars(postUuid)
        return ResponseEntity.ok(response)
    }

    @Operation(summary = "모집글 원본 이미지 다운로드 PAR URL 생성")
    @PostMapping("/posts/{postUuid}/img/original/par/download")
    fun createPostOriginalImgDownloadPar(
        @PathVariable postUuid: UUID,
    ): ResponseEntity<ParResponse> {
        val response = postImgService.createPostOriginalImgDownloadPars(postUuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "모집글 썸네일 이미지 다운로드 PAR URL 생성",
        description = "1개 이상의 모집글 썸네일 이미지 다운로드를 위한 PAR URL을 생성합니다.",
    )
    @PostMapping("/posts/img/thumbnail/par/download")
    fun createPostThumbnailImgDownloadPar(
        @Valid @RequestBody request: BulkRequest,
    ): ResponseEntity<List<ParResponse>> {
        val response = postImgService.createPostThumbnailImgDownloadPars(request.uuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "모집글 이미지 삭제",
        description = "모집글 이미지(원본 및 썸네일)를 삭제합니다.",
    )
    @DeleteMapping("/posts/{postUuid}/img")
    fun deletePostImg(
        @PathVariable postUuid: UUID,
    ): ResponseEntity<Unit> {
        postService.assertCurrentUserIsPostHost(postUuid)

        postImgService.deletePostImg(postUuid)
        return ResponseEntity.noContent().build()
    }

    @Operation(
        summary = "파티 이미지 업로드 PAR URL 생성",
        description = "파티 이미지(원본 및 썸네일) 업로드를 위한 PAR URL을 생성합니다.",
    )
    @PostMapping("/parties/{partyUuid}/img/par/upload")
    fun createPartyImgUploadPar(
        @PathVariable partyUuid: UUID,
    ): ResponseEntity<List<ParResponse>> {
        partyService.assertCurrentUserIsHost(partyUuid)

        val response = partyImgService.createPartyImgUploadPars(partyUuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "파티 원본 이미지 다운로드 PAR URL 생성",
        description = "파티가 자체 이미지를 보유하지 않은 경우 연결된 모집글의 이미지를 대신 반환하며, 호스트가 이미지를 삭제한 경우 204를 반환합니다.",
    )
    @PostMapping("/parties/{partyUuid}/img/original/par/download")
    fun createPartyOriginalImgDownloadPar(
        @PathVariable partyUuid: UUID,
    ): ResponseEntity<ParResponse> {
        val response = partyImageDownloadService.resolveOriginal(partyUuid)
            ?: return ResponseEntity.noContent().build()
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "파티 썸네일 이미지 다운로드 PAR URL 생성",
        description = "1개 이상의 파티 썸네일 이미지 다운로드를 위한 PAR URL을 생성합니다. 이미지가 없는 파티는 null로 반환됩니다.",
    )
    @PostMapping("/parties/img/thumbnail/par/download")
    fun createPartyThumbnailImgDownloadPar(
        @Valid @RequestBody request: BulkRequest,
    ): ResponseEntity<List<ParResponse?>> {
        val response = partyImageDownloadService.resolveThumbnails(request.uuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "파티 이미지 삭제",
        description = "파티 이미지(원본 및 썸네일)를 삭제합니다.",
    )
    @DeleteMapping("/parties/{partyUuid}/img")
    fun deletePartyImg(
        @PathVariable partyUuid: UUID,
    ): ResponseEntity<Unit> {
        partyService.assertCurrentUserIsHost(partyUuid)

        partyImgService.deletePartyImg(partyUuid)
        partyService.clearPartyImageState(partyUuid)
        return ResponseEntity.noContent().build()
    }
}
