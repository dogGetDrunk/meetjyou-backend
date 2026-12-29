package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.common.web.SortableBy
import com.dogGetDrunk.meetjyou.common.web.SortableList
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import com.dogGetDrunk.meetjyou.plan.dto.CreatePlanRequest
import com.dogGetDrunk.meetjyou.plan.dto.CreatePlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.UpdatePlanRequest
import com.dogGetDrunk.meetjyou.plan.dto.UpdatePlanResponse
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
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID

@RestControllerV1
@RequestMapping("/plans")
@Tag(name = "여행 계획 API", description = "여행 계획 생성, 조회, 수정, 삭제 기능을 제공합니다.")
class PlanController(
    private val planService: PlanService,
) {

    @Operation(summary = "여행 계획 생성", description = "새로운 여행 계획을 생성합니다.")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "201",
                description = "생성 성공",
                content = [Content(schema = Schema(implementation = CreatePlanResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "사용자를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @PostMapping
    fun createPlan(
        @Valid @RequestBody request: CreatePlanRequest,
        @RequestHeader("Idempotency-Key", required = false) idempotencyKey: String?,
    ): CreatePlanResponse =
        try {
            planService.createPlan(request, idempotencyKey)
        } catch (e: DataIntegrityViolationException) {
            val key = idempotencyKey ?: throw e
            planService.resolveAfterConflict(request, key) ?: throw e
        }

    @Operation(summary = "단건 조회", description = "UUID로 여행 계획을 조회합니다.")
    @GetMapping("/{planUuid}")
    fun getPlanByUuid(@PathVariable planUuid: UUID): GetPlanResponse {
        return planService.getPlanByUuid(planUuid)
    }

    @Operation(summary = "작성자 기준 조회 (관리자 전용)", description = "작성자 UUID로 여행 계획을 조회합니다. 접근 제어 없이 비공개 계획서까지 노출되므로 관리자만 호출할 수 있습니다.")
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping("/user/{userUuid}")
    fun getPlansByUser(
        @PathVariable userUuid: UUID,
        @ParameterObject
        @SortableBy(SortableList.PLANS_OF_USER)
        @PageableDefault(size = 10, sort = ["itinStart"], direction = Sort.Direction.DESC)
        pageable: Pageable,
    ): Page<GetPlanResponse> {
        return planService.getPlansByUserUuid(userUuid, pageable)
    }

    @Operation(summary = "여행 계획 수정", description = "여행 계획을 수정합니다.")
    @PutMapping("/{planUuid}")
    fun updatePlan(@PathVariable planUuid: UUID, @Valid @RequestBody request: UpdatePlanRequest): UpdatePlanResponse {
        return planService.updatePlan(planUuid, request)
    }

    @Operation(summary = "여행 계획 삭제", description = "UUID로 여행 계획을 삭제합니다.")
    @DeleteMapping("/{planUuid}")
    fun deletePlan(@PathVariable planUuid: UUID) {
        planService.deletePlan(planUuid)
    }
}
