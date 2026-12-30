package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.common.web.SortableBy
import com.dogGetDrunk.meetjyou.common.web.SortableList
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.GetPartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.GetPendingJoinRequestsResponse
import com.dogGetDrunk.meetjyou.companion.dto.JoinPartyRequest
import com.dogGetDrunk.meetjyou.companion.dto.JoinPartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.PartyMemberResponse
import com.dogGetDrunk.meetjyou.companion.dto.PartyNoticeResponse
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyNameRequest
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyNoticeRequest
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyResponse
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanNoticeService
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanService
import com.dogGetDrunk.meetjyou.companion.plan.UpdatePartyPlanRequest
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.MarkerResponse
import com.dogGetDrunk.meetjyou.plan.dto.ReplaceMarkersRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.web.PageableDefault
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import java.util.UUID

@RestControllerV1
@RequestMapping("/parties")
@Tag(name = "파티 API", description = "여행 파티 생성, 조회, 수정, 삭제 기능 제공")
class PartyController(
    private val companionService: CompanionService,
    private val companionInfoService: CompanionInfoService,
    private val companionExitService: CompanionExitService,
    private val companionPlanService: CompanionPlanService,
    private val companionPlanNoticeService: CompanionPlanNoticeService,
) {

    @Operation(
        summary = "파티 생성",
        description = "모집글 없이 파티를 만듭니다. 호출자가 파티장이 되고 채팅방이 함께 생깁니다. 모집글은 이후 선택으로 붙입니다.",
    )
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createParty(
        @Valid @RequestBody request: CreatePartyRequest,
        @RequestHeader("Idempotency-Key", required = false) idempotencyKey: String?,
    ): CreatePartyResponse =
        try {
            companionInfoService.createParty(request, idempotencyKey)
        } catch (e: DataIntegrityViolationException) {
            val key = idempotencyKey ?: throw e
            companionInfoService.resolveAfterConflict(request, key) ?: throw e
        }

    @Operation(
        summary = "파티 정보 수정",
        description = "현재 파티장이 정원, 일정, 지역, 계획서를 바꿉니다. 이 값들의 원본은 파티이며 모집글 수정으로는 바뀌지 않습니다. " +
            "정원은 현재 참여 인원보다 작을 수 없고(409), 완료된 파티는 수정할 수 없습니다.",
    )
    @PutMapping("/{partyUuid}")
    fun updatePartyInfo(
        @PathVariable partyUuid: UUID,
        @Valid @RequestBody request: UpdatePartyInfoRequest,
    ): UpdatePartyResponse {
        return companionInfoService.updatePartyInfo(partyUuid, request)
    }

    @Operation(summary = "파티 단건 조회", description = "파티 UUID로 특정 파티를 조회합니다. (관리자 전용)")
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping("/{partyUuid}")
    fun getPartyByUuid(@PathVariable partyUuid: UUID): GetPartyResponse {
        return companionService.getPartyByUuid(partyUuid)
    }

    @Operation(summary = "전체 파티 조회", description = "모든 파티 목록을 페이지네이션하여 조회합니다. (관리자 전용)")
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping
    fun getAllParties(
        @ParameterObject @SortableBy(SortableList.PARTIES)
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable,
    ): Page<GetPartyResponse> {
        return companionService.getAllParties(pageable)
    }

    @Operation(summary = "유저가 참여 중인 파티 목록 조회", description = "유저 UUID로 특정 유저가 참여 중인 모든 파티를 조회합니다. (관리자 전용)")
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping("/user/{userUuid}")
    fun getPartiesByUserUuid(
        @PathVariable userUuid: UUID,
        @ParameterObject @SortableBy(SortableList.MEMBERSHIPS)
        @PageableDefault(size = 10, sort = ["party.createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable,
    ): Page<GetPartyResponse> {
        return companionService.getPartiesByUserUuid(userUuid, pageable)
    }

    @Operation(summary = "여행 계획서 UUID 기반 파티 조회", description = "여행 계획서 UUID로 특정 여행 계획서와 연결된 모든 파티를 조회합니다. (관리자 전용)")
    @PreAuthorize("hasAuthority('ADMIN')")
    @GetMapping("/plan/{planUuid}")
    fun getPartiesByPlanUuid(
        @PathVariable planUuid: UUID,
        @ParameterObject @SortableBy(SortableList.PARTIES)
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable,
    ): Page<GetPartyResponse> {
        return companionService.getPartiesByPlanUuid(planUuid, pageable)
    }

    @Operation(
        summary = "파티 이름 변경",
        description = "HOST가 파티 이름을 변경합니다. 정원, 일정, 지역, 계획서는 파티 정보 수정(PUT), 이미지는 별도 API이며, 여행이 이미 시작된 파티도 변경할 수 있습니다.",
    )
    @PatchMapping("/{partyUuid}")
    fun updatePartyName(
        @PathVariable partyUuid: UUID,
        @Valid @RequestBody request: UpdatePartyNameRequest,
    ): UpdatePartyResponse {
        return companionService.updatePartyName(partyUuid, request)
    }

    @Operation(
        summary = "파티 가입 신청",
        description = "현재 로그인한 유저가 파티 가입을 신청합니다. 호스트 승인 후 참여가 확정됩니다. " +
            "재신청 제한은 409: 직접 취소하고 30분 안이면 `PARTY_JOIN_CANCELLED_COOLDOWN`, " +
            "거절되고 3일 안이면 `PARTY_JOIN_REJECTED_COOLDOWN`, " +
            "거절 뒤에는 한 번만 더 신청할 수 있어 두 번 거절되면 `PARTY_JOIN_REAPPLY_EXHAUSTED`.",
    )
    @PostMapping("/{partyUuid}/join-requests")
    fun requestJoinParty(
        @PathVariable partyUuid: UUID,
        @Valid @RequestBody(required = false) request: JoinPartyRequest?,
    ): ResponseEntity<JoinPartyResponse> {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(companionService.requestJoinParty(partyUuid, request?.applicationNote))
    }

    @Operation(summary = "파티 이미지 업로드 확인", description = "OCI에 파티 이미지 업로드를 마친 뒤 HOST가 호출하여 파티 전용 이미지로 전환합니다.")
    @PutMapping("/{partyUuid}/img/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun confirmPartyImage(@PathVariable partyUuid: UUID) {
        companionService.confirmPartyImage(partyUuid)
    }

    @Operation(
        summary = "파티 가입 신청 취소",
        description = "현재 로그인한 유저가 PENDING 상태인 자신의 파티 가입 신청을 취소합니다. " +
            "취소하고 30분이 지나면 다시 신청할 수 있습니다.",
    )
    @DeleteMapping("/{partyUuid}/join-requests/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun cancelJoinRequest(@PathVariable partyUuid: UUID) {
        companionService.cancelJoinRequest(partyUuid)
    }

    @Operation(summary = "파티 종료", description = "HOST가 파티를 종료하고 연결된 모집글을 마감 처리합니다.")
    @PostMapping("/{partyUuid}/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun completeParty(@PathVariable partyUuid: UUID) {
        companionService.completeParty(partyUuid)
    }

    @Operation(summary = "파티원 강퇴", description = "HOST가 특정 파티원을 강퇴합니다.")
    @PostMapping("/{partyUuid}/members/{targetUserUuid}/ban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun banMember(
        @PathVariable partyUuid: UUID,
        @PathVariable targetUserUuid: UUID,
    ) {
        companionService.banMember(partyUuid, targetUserUuid)
    }

    @Operation(
        summary = "파티 탈퇴",
        description = "현재 파티에서 탈퇴합니다. 진행 중 파티의 파티장이면 가장 먼저 수락된 파티원에게 파티장이 자동 위임되고, " +
            "혼자면 파티가 삭제됩니다. 종료된 파티는 위임 없이 탈퇴만 됩니다.",
    )
    @PostMapping("/{partyUuid}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun leaveParty(@PathVariable partyUuid: UUID) {
        companionExitService.leaveParty(partyUuid)
    }

    @Operation(
        summary = "파티 여행 계획서 조회",
        description = "파티 소유 계획서를 파티 일정 기간으로 보여 줍니다(첫날 = 1일차, 기간 밖 장소는 숨김). " +
            "파티원과 계획 공개 모집글 열람자만 볼 수 있고 메모는 없습니다.",
    )
    @GetMapping("/{partyUuid}/plan")
    fun getPartyPlan(@PathVariable partyUuid: UUID): GetPlanResponse {
        return companionService.getPartyPlan(partyUuid)
    }

    @Operation(
        summary = "파티 여행 계획서 수정",
        description = "현재 파티장이 파티 계획서의 제목과 여행지를 수정합니다. 기간은 항상 파티 일정입니다. " +
            "파티장이 아니면 403, 종료된 파티는 409, 계획서가 없으면 404.",
    )
    @PutMapping("/{partyUuid}/plan")
    fun updatePartyPlan(
        @PathVariable partyUuid: UUID,
        @Valid @RequestBody request: UpdatePartyPlanRequest,
    ): GetPlanResponse {
        return companionPlanService.updatePlan(partyUuid, request)
    }

    @Operation(
        summary = "파티 여행 계획서 장소 교체",
        description = "현재 파티장이 파티 계획서의 장소 목록을 보낸 목록 그대로 바꿉니다(파티 일정 밖이라 숨은 장소도 사라짐). " +
            "memo는 무시합니다. 파티장이 아니면 403, 종료된 파티는 409, 계획서가 없으면 404.",
    )
    @PutMapping("/{partyUuid}/plan/markers")
    fun replacePartyPlanMarkers(
        @PathVariable partyUuid: UUID,
        @Valid @RequestBody request: ReplaceMarkersRequest,
    ): List<MarkerResponse> {
        return companionPlanService.replaceMarkers(partyUuid, request.markers)
    }

    @Operation(
        summary = "파티 계획서 공지 조회",
        description = "파티원(파티장 포함, 종료된 파티 포함)이 파티 계획서의 공지를 조회합니다. 공지가 없으면 content는 null입니다. " +
            "계획을 공개한 모집글 열람자도 볼 수 있고, 비공개면 파티원이 아닌 사람은 403. 계획서가 없으면 404.",
    )
    @GetMapping("/{partyUuid}/plan/notice")
    fun getPartyPlanNotice(@PathVariable partyUuid: UUID): PartyNoticeResponse {
        return companionPlanNoticeService.getNotice(partyUuid)
    }

    @Operation(
        summary = "파티 계획서 공지 저장",
        description = "현재 파티장이 파티 계획서의 공지를 저장하거나 덮어씁니다. 빈 값이면 공지를 비웁니다. 알림은 보내지 않습니다. " +
            "파티장이 아니면 403, 종료된 파티는 409, 계획서가 없으면 404. 계획서를 떼거나 바꾸면 공지도 함께 사라집니다.",
    )
    @PutMapping("/{partyUuid}/plan/notice")
    fun updatePartyPlanNotice(
        @PathVariable partyUuid: UUID,
        @Valid @RequestBody request: UpdatePartyNoticeRequest,
    ): PartyNoticeResponse {
        return companionPlanNoticeService.updateNotice(partyUuid, request)
    }

    @Operation(summary = "파티 멤버 목록 조회", description = "현재 로그인한 유저가 가입되어 있는 파티의 멤버 목록을 조회합니다.")
    @GetMapping("/{partyUuid}/members")
    fun getPartyMembers(@PathVariable partyUuid: UUID): List<PartyMemberResponse> {
        return companionService.getPartyMembers(partyUuid)
    }

    @Operation(summary = "참여 신청 목록 조회", description = "HOST가 대기 중인 참여 신청 목록을 조회합니다.")
    @GetMapping("/{partyUuid}/join-requests")
    fun getPendingJoinRequests(@PathVariable partyUuid: UUID): GetPendingJoinRequestsResponse {
        return companionService.getPendingJoinRequests(partyUuid)
    }

    @Operation(summary = "참여 신청 승인", description = "HOST가 특정 유저의 참여 신청을 승인합니다.")
    @PostMapping("/{partyUuid}/join-requests/{applicantUuid}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun approveJoinRequest(
        @PathVariable partyUuid: UUID,
        @PathVariable applicantUuid: UUID,
    ) {
        companionService.approveJoinRequest(partyUuid, applicantUuid)
    }

    @Operation(
        summary = "참여 신청 거절",
        description = "HOST가 특정 유저의 참여 신청을 거절합니다. 신청자는 3일 뒤부터 한 번만 더 신청할 수 있고, " +
            "두 번째로 거절되면 이 파티에는 더 신청할 수 없습니다.",
    )
    @PostMapping("/{partyUuid}/join-requests/{applicantUuid}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun rejectJoinRequest(
        @PathVariable partyUuid: UUID,
        @PathVariable applicantUuid: UUID,
    ) {
        companionService.rejectJoinRequest(partyUuid, applicantUuid)
    }
}
