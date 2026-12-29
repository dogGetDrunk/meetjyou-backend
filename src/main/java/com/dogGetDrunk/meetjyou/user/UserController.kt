package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.common.web.SortableBy
import com.dogGetDrunk.meetjyou.common.web.SortableList
import com.dogGetDrunk.meetjyou.companion.CompanionListService
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.dto.GetMyPartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.MyApplicationResponse
import com.dogGetDrunk.meetjyou.companion.dto.MyCompanionResponse
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import com.dogGetDrunk.meetjyou.notification.preference.NotificationPreferenceService
import com.dogGetDrunk.meetjyou.notification.preference.dto.NotificationSettingsResponse
import com.dogGetDrunk.meetjyou.notification.preference.dto.UpdateNotificationSettingsRequest
import com.dogGetDrunk.meetjyou.plan.PlanService
import com.dogGetDrunk.meetjyou.plan.dto.PlanSummaryResponse
import com.dogGetDrunk.meetjyou.post.POST_LIST_MARKERS_NOTE
import com.dogGetDrunk.meetjyou.post.PostService
import com.dogGetDrunk.meetjyou.post.dto.GetPostResponse
import com.dogGetDrunk.meetjyou.user.dto.AdvancedUserResponse
import com.dogGetDrunk.meetjyou.user.dto.BasicUserResponse
import com.dogGetDrunk.meetjyou.user.dto.PublicUserResponse
import com.dogGetDrunk.meetjyou.user.dto.UpdateMarketingConsentRequest
import com.dogGetDrunk.meetjyou.user.dto.UserUpdateRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.web.PageableDefault
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.ErrorResponse
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import java.util.UUID

@RestControllerV1
@RequestMapping("/users")
@Suppress("LongParameterList") // one service per kind of data the user owns
@Tag(name = "유저 정보 API")
class UserController(
    private val userService: UserService,
    private val postService: PostService,
    private val planService: PlanService,
    private val companionService: CompanionService,
    private val companionListService: CompanionListService,
    private val notificationPreferenceService: NotificationPreferenceService,
    private val currentUserProvider: CurrentUserProvider,
) {
    @Operation(
        summary = "유저의 기본 정보 조회",
        description = "유저의 기본 정보(닉네임, 한 줄 소개, 프사 썸네일, 성별, 나이) 및 라이프스타일(성격, 여행 스타일, 식단, 기타)을 조회합니다."
    )
    @ApiResponses(
        value = [ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            content = arrayOf(
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = BasicUserResponse::class)
                )
            )
        ), ApiResponse(
            responseCode = "404",
            description = "유저를 찾을 수 없음",
            content = arrayOf(
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class)
                )
            )
        )]
    )
    @GetMapping("/{uuid}/basic-info")
    fun getBasicUserProfile(@PathVariable uuid: UUID): ResponseEntity<PublicUserResponse> {
        return ResponseEntity.ok(userService.getPublicUserProfile(uuid))
    }

    @Operation(
        summary = "유저의 모든 정보 조회",
        description = "유저의 기본 정보, 라이프스타일 및 작성한 모집글을 조회합니다. $POST_LIST_MARKERS_NOTE",
    )
    @ApiResponses(
        value = [ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            content = arrayOf(
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = AdvancedUserResponse::class)
                )
            )
        ), ApiResponse(
            responseCode = "404",
            description = "유저를 찾을 수 없음",
            content = arrayOf(
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class)
                )
            )
        )]
    )
    @GetMapping("/{uuid}/advanced-info")
    fun getAdvancedUserProfile(
        @PathVariable uuid: UUID,
        @SortableBy(SortableList.HOST_POSTS)
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC) pageable: Pageable,
    ): ResponseEntity<AdvancedUserResponse> {
        val publicUserResponse: PublicUserResponse = userService.getPublicUserProfile(uuid)
        val posts: Page<GetPostResponse> = postService.getPostsByHostUuid(uuid, pageable)
        return ResponseEntity.ok(AdvancedUserResponse(publicUserResponse, posts))
    }

    @Operation(summary = "내 프로필 조회", description = "현재 로그인한 사용자의 전체 프로필(authProvider, 마케팅 동의 여부 포함)을 조회합니다.")
    @ApiResponses(
        value = [ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            content = arrayOf(Content(mediaType = "application/json", schema = Schema(implementation = BasicUserResponse::class)))
        )]
    )
    @GetMapping("/me/profile")
    fun getMyProfile(): ResponseEntity<BasicUserResponse> {
        val uuid = currentUserProvider.uuid
        return ResponseEntity.ok(userService.getUserProfile(uuid))
    }

    @Operation(summary = "유저 정보 수정", description = "유저의 닉네임, 한 줄 소개, 성별, 나이 및 라이프스타일을 수정합니다.")
    @ApiResponses(
        value = [ApiResponse(
            responseCode = "200",
            description = "수정 성공",
            content = arrayOf(
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = BasicUserResponse::class)
                )
            )
        ), ApiResponse(
            responseCode = "400",
            description = "잘못된 요청 데이터",
            content = arrayOf(
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class)
                )
            )
        ), ApiResponse(
            responseCode = "404",
            description = "유저를 찾을 수 없음",
            content = arrayOf(
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = ErrorResponse::class)
                )
            )
        )]
    )
    @PutMapping("/me")
    fun updateUser(
        @Valid @RequestBody request: UserUpdateRequest
    ): ResponseEntity<BasicUserResponse> {
        val updatedUser: BasicUserResponse = userService.updateUser(request)
        return ResponseEntity.ok(updatedUser)
    }

    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping
    @ApiResponses(
        value = [ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            content = arrayOf(
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = BasicUserResponse::class)
                )
            )
        )]
    )
    @Operation(summary = "[admin] 모든 유저 프로필 조회")
    fun allUsersProfile(
        @ParameterObject
        @SortableBy(SortableList.USERS)
        @PageableDefault(size = 20, sort = ["id"])
        pageable: Pageable,
    ): ResponseEntity<Page<BasicUserResponse>> {
        return ResponseEntity.ok(userService.getAllUsersProfile(pageable))
    }

    @Operation(summary = "유저 닉네임 중복 확인")
    @ApiResponses(
        value = [ApiResponse(
            responseCode = "200",
            description = "complete",
            content = arrayOf(Content(schema = Schema(example = "{ \"isDuplicate\": true }")))
        )]
    )
    @GetMapping("/is-duplicate-nickname")
    fun checkNicknameDuplication(@RequestParam nickname: String): ResponseEntity<Map<String, Boolean>> {
        val response: MutableMap<String, Boolean> = HashMap()
        response["isDuplicate"] = userService.isDuplicateNickname(nickname)

        return ResponseEntity.ok(response)
    }

    @Operation(summary = "내 여행 계획 목록 조회", description = "현재 로그인한 사용자의 여행 계획 목록을 조회합니다.")
    @ApiResponses(
        value = [ApiResponse(
            responseCode = "200",
            description = "조회 성공"
        )]
    )
    @GetMapping("/me/plans")
    fun getMyPlans(
        @ParameterObject
        @SortableBy(SortableList.MY_PLANS)
        @PageableDefault(size = 10, sort = ["updatedAt"], direction = Sort.Direction.DESC) pageable: Pageable,
    ): Page<PlanSummaryResponse> {
        return planService.getMyPlans(pageable)
    }

    @Operation(summary = "내 파티 목록 조회", description = "현재 로그인한 사용자가 참여 중인 파티 목록을 채팅방 정보와 함께 조회합니다.")
    @ApiResponses(value = [ApiResponse(responseCode = "200", description = "조회 성공")])
    @GetMapping("/me/parties")
    fun getMyParties(
        @ParameterObject
        @SortableBy(SortableList.MEMBERSHIPS)
        @PageableDefault(size = 20, sort = ["joinedAt"], direction = Sort.Direction.DESC) pageable: Pageable,
    ): Page<GetMyPartyResponse> {
        return companionService.getMyParties(pageable)
    }

    @Operation(
        summary = "내 동행 목록 조회",
        description = "현재 로그인한 사용자가 참여 중인 동행을 모집글과 채팅방 UUID와 함께 조회합니다. 공개 전 초안은 나오지 않습니다.",
    )
    @GetMapping("/me/companions")
    fun getMyCompanions(
        @ParameterObject
        @SortableBy(SortableList.MEMBERSHIPS)
        @PageableDefault(size = 20, sort = ["joinedAt"], direction = Sort.Direction.DESC) pageable: Pageable,
    ): Page<MyCompanionResponse> {
        return companionListService.getMyCompanions(pageable)
    }

    @Operation(summary = "내 파티 신청 목록 조회", description = "현재 로그인한 사용자가 신청한 파티 신청 목록을 상태와 함께 조회합니다.")
    @ApiResponses(value = [ApiResponse(responseCode = "200", description = "조회 성공")])
    @GetMapping("/me/applications")
    fun getMyApplications(
        @ParameterObject
        @SortableBy(SortableList.APPLICATIONS)
        @PageableDefault(size = 20, sort = ["statusChangedAt"], direction = Sort.Direction.DESC) pageable: Pageable,
    ): Page<MyApplicationResponse> {
        return companionService.getMyApplications(pageable)
    }

    @Operation(
        summary = "내 모집글 목록 조회",
        description = "현재 로그인한 사용자가 현재 파티장인 파티의 모집글 목록을 조회합니다. 모집글은 작성자가 아니라 파티 소유입니다. $POST_LIST_MARKERS_NOTE",
    )
    @ApiResponses(value = [ApiResponse(responseCode = "200", description = "조회 성공")])
    @GetMapping("/me/posts")
    fun getMyPosts(
        @ParameterObject
        @SortableBy(SortableList.HOST_POSTS)
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC) pageable: Pageable,
    ): Page<GetPostResponse> {
        val uuid = currentUserProvider.uuid
        return postService.getPostsByHostUuid(uuid, pageable)
    }

    @Operation(summary = "프로필 이미지 업로드 확정", description = "OCI에 이미지 업로드 완료 후 호출하여 DB에 이미지 경로를 저장합니다.")
    @ApiResponses(value = [ApiResponse(responseCode = "200", description = "확정 성공")])
    @PutMapping("/me/profile-image")
    fun confirmProfileImage(): ResponseEntity<BasicUserResponse> {
        userService.confirmProfileImage()
        val uuid = currentUserProvider.uuid
        return ResponseEntity.ok(userService.getUserProfile(uuid))
    }

    @Operation(summary = "마케팅 정보 수신 동의 변경")
    @ApiResponses(value = [ApiResponse(responseCode = "204", description = "변경 성공")])
    @PatchMapping("/me/marketing-consent")
    fun updateMarketingConsent(@Valid @RequestBody request: UpdateMarketingConsentRequest): ResponseEntity<Unit> {
        userService.updateMarketingConsent(request.snsConsented, request.emailConsented)
        return ResponseEntity.noContent().build()
    }

    @Operation(summary = "푸시 알림 설정 조회", description = "전체 알림 토글 및 카테고리별 알림 설정을 조회합니다.")
    @ApiResponses(value = [ApiResponse(responseCode = "200", description = "조회 성공")])
    @GetMapping("/me/notification-settings")
    fun getNotificationSettings(): ResponseEntity<NotificationSettingsResponse> {
        return ResponseEntity.ok(notificationPreferenceService.getSettings())
    }

    @Operation(summary = "푸시 알림 설정 변경", description = "전체 알림 토글 및 카테고리별 알림 설정을 변경합니다. 각 필드는 optional — 전달한 항목만 변경됩니다.")
    @ApiResponses(value = [ApiResponse(responseCode = "204", description = "변경 성공")])
    @PutMapping("/me/notification-settings")
    fun updateNotificationSettings(@Valid @RequestBody request: UpdateNotificationSettingsRequest): ResponseEntity<Unit> {
        notificationPreferenceService.updateSettings(request)
        return ResponseEntity.noContent().build()
    }
}
