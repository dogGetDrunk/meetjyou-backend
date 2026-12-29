package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.common.web.SortableBy
import com.dogGetDrunk.meetjyou.common.web.SortableList
import com.dogGetDrunk.meetjyou.companion.dto.CompanionSummaryResponse
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springdoc.core.annotations.ParameterObject
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.web.PageableDefault
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID

@RestControllerV1
@RequestMapping("/admin")
@Tag(name = "동행 관리자 API", description = "관리자가 동행(모집글과 그 멤버, 채팅방) 목록을 조회합니다.")
class CompanionAdminController(
    private val companionListService: CompanionListService,
) {
    @Operation(summary = "전체 동행 조회", description = "공개된 모집글의 동행 목록입니다. 아직 공개 전인 초안은 나오지 않습니다. (관리자 전용)")
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping("/companions")
    fun getAllCompanions(
        @ParameterObject @SortableBy(SortableList.PARTIES)
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable,
    ): Page<CompanionSummaryResponse> = companionListService.getAllCompanions(pageable)

    @Operation(summary = "유저의 동행 목록 조회", description = "특정 유저의 멤버십이 있는 동행 목록입니다(나갔거나 강퇴된 동행 포함). (관리자 전용)")
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping("/users/{userUuid}/companions")
    fun getCompanionsByUserUuid(
        @PathVariable userUuid: UUID,
        @ParameterObject @SortableBy(SortableList.MEMBERSHIPS)
        @PageableDefault(size = 10, sort = ["party.createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable,
    ): Page<CompanionSummaryResponse> = companionListService.getCompanionsByUserUuid(userUuid, pageable)

    @Operation(summary = "계획서 UUID로 동행 조회", description = "그 계획서를 가진 동행입니다. 개인 계획서의 UUID로는 나오지 않습니다. (관리자 전용)")
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping("/plans/{planUuid}/companions")
    fun getCompanionsByPlanUuid(
        @PathVariable planUuid: UUID,
        @ParameterObject @SortableBy(SortableList.PARTIES)
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable,
    ): Page<CompanionSummaryResponse> = companionListService.getCompanionsByPlanUuid(planUuid, pageable)
}
