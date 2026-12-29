package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.common.web.SortableBy
import com.dogGetDrunk.meetjyou.common.web.SortableList
import com.dogGetDrunk.meetjyou.companion.CompanionExitService
import com.dogGetDrunk.meetjyou.companion.CompanionRouteResolver
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.CreatePostResponse
import com.dogGetDrunk.meetjyou.post.dto.GetPostResponse
import com.dogGetDrunk.meetjyou.post.dto.PostListFilter
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostResponse
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostStatusRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostStatusResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.web.PageableDefault
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID


private const val POST_VISIBILITY_NOTE =
    "isPublic이 false면 모집글이 라운지 목록과 검색, 다른 사람이 보는 호스트의 모집글 목록에서만 빠집니다. " +
        "접근을 막는 값이 아니라서 uuid를 아는 사용자는 상세를 볼 수 있습니다. " +
        "비공개 모집글은 계획서도 비공개가 되고, isPlanPublic을 true로 보내면 400입니다. 다시 공개해도 계획서는 비공개로 남습니다."

private const val POST_LIST_FILTER_NOTE =
    "조건은 모두 선택이며 함께 보내면 모두 맞는 글만 나옵니다. 한 항목에 값을 여러 개 보내면 하나만 맞아도 되고, " +
        "글이 비워 둔 동행자 조건은 상관없음으로 봅니다. 정렬(sort)은 createdAt,desc(기본), createdAt,asc, joined,desc, " +
        "views(조회 많은 순), deadline(여행 시작일이 가까운 순, 출발했거나 모집 완료된 글은 뒤)입니다."

// Post lists leave the plan's markers out (each carries a store summary); the post detail and the
// party plan read give them.
internal const val POST_LIST_MARKERS_NOTE = "목록의 plan.markers는 항상 빈 배열입니다(마커는 모집글 단건 조회와 파티 계획서 조회에서)."

@RestControllerV1
@RequestMapping("/posts")
@Tag(name = "모집글 API", description = "모집글 생성, 조회, 수정, 삭제 등의 기능을 제공합니다.")
class PostController(
    private val postService: PostService,
    private val companionExitService: CompanionExitService,
    private val companionRouteResolver: CompanionRouteResolver,
) {

    @Operation(
        summary = "모집글 생성",
        description = "모집글과 동행(호스트 멤버십, 채팅방, 계획서 사본)을 한 번에 만듭니다. companion에 정원, 일정, 여행지, 계획서를 보냅니다. " +
            "옛 방식으로 `POST /parties` 뒤에 partyUuid를 보내면 그 파티의 모집글을 공개합니다. " +
            "companion과 partyUuid는 정확히 하나만 보냅니다(둘 다 있거나 없으면 400). $POST_VISIBILITY_NOTE " +
            "isPublic을 안 보내면 공개입니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "모집글 생성 성공",
                content = [Content(schema = Schema(implementation = CreatePostResponse::class))]
            ),
            ApiResponse(
                responseCode = "400",
                description = "잘못된 요청 형식, 과거의 일정 시작, partyUuid와 companion을 둘 다 보내거나 둘 다 안 보냄",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "403",
                description = "남의 계획서를 연결하거나, partyUuid 방식에서 현재 호스트가 아님",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "계획서, 지역, 장소 또는 파티를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "409",
                description = "같은 Idempotency-Key로 다른 본문을 보냄, partyUuid 방식에서 이미 모집글이 있거나 완료된 파티",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @PostMapping
    fun createPost(
        @Valid @RequestBody createPostRequest: CreatePostRequest,
        @RequestHeader("Idempotency-Key", required = false) idempotencyKey: String?,
    ): CreatePostResponse =
        try {
            postService.createPost(createPostRequest, idempotencyKey)
        } catch (e: DataIntegrityViolationException) {
            val key = idempotencyKey ?: throw e
            postService.resolveAfterConflict(createPostRequest, key) ?: throw e
        }

    @Operation(
        summary = "모든 모집글 조회하기",
        description = "공개된 모든 모집글을 페이지네이션하여 조회합니다. $POST_LIST_FILTER_NOTE $POST_LIST_MARKERS_NOTE",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "모든 모집글 조회 성공",
                content = [Content(schema = Schema(implementation = GetPostResponse::class))]
            )
        ]
    )
    @GetMapping
    fun getAllPosts(
        @ParameterObject
        @SortableBy(SortableList.LOUNGE_POSTS)
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable,
        @Valid
        @ParameterObject
        filter: PostListFilter,
    ): Page<GetPostResponse> {
        return postService.getAllPosts(pageable, filter)
    }

    @Operation(
        summary = "파티장 기준 모집글 조회",
        description = "특정 사용자가 현재 파티장인 파티의 모집글 목록을 조회합니다. 모집글은 작성자가 아니라 파티 소유입니다. " +
            "비공개 모집글은 본인이 조회할 때만 나옵니다. $POST_LIST_MARKERS_NOTE",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "작성자 모집글 조회 성공",
                content = [Content(schema = Schema(implementation = GetPostResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "작성자 ID에 해당하는 유저를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @GetMapping("/author/{authorUuid}")
    fun getPostsByAuthorId(
        @PathVariable authorUuid: UUID,
        @ParameterObject
        @SortableBy(SortableList.HOST_POSTS)
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable
    ): Page<GetPostResponse> {
        return postService.getPostsByHostUuid(authorUuid, pageable)
    }

    @Operation(summary = "모집글 단건 조회", description = "uuid를 통해 특정 모집글을 조회합니다.")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "모집글 조회 성공",
                content = [Content(schema = Schema(implementation = GetPostResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "해당 postId를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @GetMapping("/{postUuid}")
    fun getPostByUuid(@PathVariable postUuid: UUID): GetPostResponse {
        return postService.getPostByUuid(postUuid)
    }

    @Operation(
        summary = "모집글 수정",
        description = "현재 호스트가 모집글을 수정합니다. companion을 보내면 정원, 일정, 여행지, 계획서를 통째로 바꾸고, " +
            "안 보내면 그대로 둡니다. companion에 planUuid가 없으면 계획서를 뗍니다. " +
            "이 값들을 companion 밖에 보내면 400입니다. $POST_VISIBILITY_NOTE isPublic을 안 보내면 그대로 둡니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "모집글 수정 성공",
                content = [Content(schema = Schema(implementation = UpdatePostResponse::class))]
            ),
            ApiResponse(
                responseCode = "400",
                description = "잘못된 요청 형식, 일부만 채운 companion, companion 밖의 동행 값, 과거로 바꾼 일정 시작",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "403",
                description = "현재 호스트가 아님, 남의 계획서",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "모집글, 계획서, 지역 또는 장소를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "409",
                description = "완료된 동행(PARTY_COMPLETED), 현재 인원보다 적은 정원(PARTY_CAPACITY_BELOW_JOINED)",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @PutMapping("/{postUuid}")
    fun updatePost(
        @PathVariable postUuid: UUID,
        @Valid @RequestBody updatePostRequest: UpdatePostRequest
    ): UpdatePostResponse {
        return postService.updatePost(postUuid, updatePostRequest)
    }

    @Operation(
        summary = "모집글 진행 상태 변경",
        description = "모집글의 진행 상태(RECRUITING 모집 중, RECRUITMENT_COMPLETED 모집 마감, COMPLETED 완료)를 변경합니다. " +
            "현재 호스트만 변경할 수 있습니다. 완료하면 대기 중인 신청이 자동으로 거절되고 되돌릴 수 없습니다. " +
            "완료된 모집글에 다른 상태를 보내면 409, 완료를 다시 보내면 200입니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "상태 변경 성공",
                content = [Content(schema = Schema(implementation = UpdatePostStatusResponse::class))]
            ),
            ApiResponse(
                responseCode = "400",
                description = "잘못된 요청 형식",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "403",
                description = "작성자가 아닌 사용자의 요청",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "postUuid에 해당하는 모집글을 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @PatchMapping("/{postUuid}/status")
    fun updatePostStatus(
        @PathVariable postUuid: UUID,
        @Valid @RequestBody request: UpdatePostStatusRequest,
    ): UpdatePostStatusResponse {
        return postService.updatePostStatus(postUuid, request)
    }

    @Operation(
        summary = "모집글 삭제",
        description = "모집글과 함께 동행 전체(멤버십, 신청, 계획서, 채팅방과 메시지)를 지웁니다. 되돌릴 수 없습니다. " +
            "현재 호스트가 혼자일 때만 되고, 대기 중인 신청자에게는 삭제 알림이 갑니다. 다른 멤버가 있으면 나가기를 쓰세요.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "삭제 성공(본문 없음)"),
            ApiResponse(
                responseCode = "403",
                description = "현재 호스트가 아님",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "모집글을 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "409",
                description = "다른 멤버가 있음(COMPANION_HAS_MEMBERS), 완료된 동행(PARTY_COMPLETED)",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @DeleteMapping("/{postUuid}")
    fun deletePost(@PathVariable postUuid: UUID) {
        companionExitService.deleteCompanion(companionRouteResolver.legacyPartyUuidOf(postUuid))
    }
}
