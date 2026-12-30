package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.companion.dto.CompanionJoinRequestsResponse
import com.dogGetDrunk.meetjyou.companion.dto.CompanionMemberResponse
import com.dogGetDrunk.meetjyou.companion.dto.CompanionNoticeResponse
import com.dogGetDrunk.meetjyou.companion.dto.JoinCompanionResponse
import com.dogGetDrunk.meetjyou.companion.dto.JoinPartyRequest
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyNoticeRequest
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
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import java.util.UUID

/**
 * A companion's routes under its post. Each one translates the post uuid and calls the service method the
 * old `/parties/{partyUuid}` route calls, so both answer with the same checks and side effects.
 */
@Suppress("TooManyFunctions") // one function per route of the companion
@RestControllerV1
@RequestMapping("/posts/{postUuid}")
@Tag(name = "동행 API", description = "모집글에 딸린 동행의 신청, 멤버, 계획서, 공지, 완료를 다룹니다. 없는 모집글은 모든 경로에서 404.")
class CompanionController(
    private val resolver: CompanionRouteResolver,
    private val companionService: CompanionService,
    private val companionExitService: CompanionExitService,
    private val companionPlanService: CompanionPlanService,
    private val companionPlanNoticeService: CompanionPlanNoticeService,
) {
    @Operation(
        summary = "동행 참여 신청",
        description = "현재 사용자가 동행 참여를 신청합니다. 호스트가 승인하면 멤버가 됩니다. " +
            "모집 마감, 정원 초과, 이미 멤버, 강퇴된 사용자는 409. " +
            "재신청 제한도 409: 직접 취소하고 30분 안이면 `PARTY_JOIN_CANCELLED_COOLDOWN`, " +
            "거절되고 3일 안이면 `PARTY_JOIN_REJECTED_COOLDOWN`, " +
            "거절 뒤에는 한 번만 더 신청할 수 있어 두 번 거절되면 `PARTY_JOIN_REAPPLY_EXHAUSTED`.",
    )
    @PostMapping("/join-requests")
    @ResponseStatus(HttpStatus.CREATED)
    fun requestJoin(
        @PathVariable postUuid: UUID,
        @Valid @RequestBody(required = false) request: JoinPartyRequest?,
    ): JoinCompanionResponse =
        companionService.requestJoinCompanion(resolver.legacyPartyUuidOf(postUuid), request?.applicationNote)

    @Operation(
        summary = "동행 참여 신청 취소",
        description = "현재 사용자가 대기 중인 자기 신청을 취소합니다. 대기 중인 신청이 없으면 404. " +
            "취소하고 30분이 지나면 다시 신청할 수 있습니다.",
    )
    @DeleteMapping("/join-requests/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun cancelJoinRequest(
        @PathVariable postUuid: UUID,
    ) {
        companionService.cancelJoinRequest(resolver.legacyPartyUuidOf(postUuid))
    }

    @Operation(
        summary = "대기 중인 참여 신청 조회",
        description = "호스트가 대기 중인 신청을 오래된 순으로 조회합니다. 호스트가 아니면 403.",
    )
    @GetMapping("/join-requests")
    fun getJoinRequests(
        @PathVariable postUuid: UUID,
    ): CompanionJoinRequestsResponse =
        companionService.getCompanionJoinRequests(resolver.legacyPartyUuidOf(postUuid))

    @Operation(
        summary = "참여 신청 승인",
        description = "호스트가 신청을 승인합니다. 신청자는 멤버가 되고 채팅방에 들어갑니다. 정원이 찼으면 409.",
    )
    @PostMapping("/join-requests/{applicantUuid}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun approveJoinRequest(
        @PathVariable postUuid: UUID,
        @PathVariable applicantUuid: UUID,
    ) {
        companionService.approveJoinRequest(resolver.legacyPartyUuidOf(postUuid), applicantUuid)
    }

    @Operation(
        summary = "참여 신청 거절",
        description = "호스트가 신청을 거절합니다. 신청자는 3일 뒤부터 한 번만 더 신청할 수 있고, " +
            "두 번째로 거절되면 이 동행에는 더 신청할 수 없습니다.",
    )
    @PostMapping("/join-requests/{applicantUuid}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun rejectJoinRequest(
        @PathVariable postUuid: UUID,
        @PathVariable applicantUuid: UUID,
    ) {
        companionService.rejectJoinRequest(resolver.legacyPartyUuidOf(postUuid), applicantUuid)
    }

    @Operation(
        summary = "동행 멤버 목록 조회",
        description = "동행 멤버만 조회할 수 있습니다. 멤버가 아니면 403.",
    )
    @GetMapping("/members")
    fun getMembers(
        @PathVariable postUuid: UUID,
    ): List<CompanionMemberResponse> =
        companionService.getCompanionMembers(resolver.legacyPartyUuidOf(postUuid))

    @Operation(
        summary = "동행 멤버 강퇴",
        description = "호스트가 멤버를 강퇴합니다. 강퇴된 사용자는 채팅방에서 나가고 다시 신청할 수 없습니다.",
    )
    @PostMapping("/members/{targetUserUuid}/ban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun banMember(
        @PathVariable postUuid: UUID,
        @PathVariable targetUserUuid: UUID,
    ) {
        companionService.banMember(resolver.legacyPartyUuidOf(postUuid), targetUserUuid)
    }

    @Operation(
        summary = "동행 나가기",
        description = "진행 중 동행의 호스트가 나가면 가장 먼저 합류한 멤버가 호스트가 되고, " +
            "혼자면 동행과 모집글이 삭제됩니다. 완료된 동행은 위임 없이 나가기만 합니다.",
    )
    @PostMapping("/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun leave(
        @PathVariable postUuid: UUID,
    ) {
        companionExitService.leaveParty(resolver.legacyPartyUuidOf(postUuid))
    }

    @Operation(
        summary = "동행 완료",
        description = "호스트가 동행을 완료합니다. 모집이 마감되고 대기 중인 신청은 자동으로 거절됩니다.",
    )
    @PostMapping("/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun complete(
        @PathVariable postUuid: UUID,
    ) {
        companionService.completeParty(resolver.legacyPartyUuidOf(postUuid))
    }

    @Operation(
        summary = "동행 계획서 조회",
        description = "동행의 계획서를 동행 일정 기간으로 보여 줍니다(첫날 = 1일차, 기간 밖 장소는 숨김). " +
            "멤버와 계획 공개 모집글의 열람자만 볼 수 있고 메모는 없습니다. 계획서가 없으면 404.",
    )
    @GetMapping("/plan")
    fun getPlan(
        @PathVariable postUuid: UUID,
    ): GetPlanResponse =
        companionService.getPartyPlan(resolver.legacyPartyUuidOf(postUuid))

    @Operation(
        summary = "동행 계획서 수정",
        description = "호스트가 계획서의 제목과 여행지를 수정합니다. 기간은 항상 동행 일정입니다. " +
            "호스트가 아니면 403, 완료된 동행은 409, 계획서가 없으면 404.",
    )
    @PutMapping("/plan")
    fun updatePlan(
        @PathVariable postUuid: UUID,
        @Valid @RequestBody request: UpdatePartyPlanRequest,
    ): GetPlanResponse =
        companionPlanService.updatePlan(resolver.legacyPartyUuidOf(postUuid), request)

    @Operation(
        summary = "동행 계획서 장소 교체",
        description = "호스트가 장소 목록을 보낸 목록 그대로 바꿉니다(동행 일정 밖이라 숨은 장소도 사라짐). memo는 무시합니다. " +
            "호스트가 아니면 403, 완료된 동행은 409, 계획서가 없으면 404.",
    )
    @PutMapping("/plan/markers")
    fun replacePlanMarkers(
        @PathVariable postUuid: UUID,
        @Valid @RequestBody request: ReplaceMarkersRequest,
    ): List<MarkerResponse> =
        companionPlanService.replaceMarkers(resolver.legacyPartyUuidOf(postUuid), request.markers)

    @Operation(
        summary = "동행 계획서 공지 조회",
        description = "멤버와 계획 공개 모집글의 열람자가 조회합니다(완료된 동행 포함). 공지가 없으면 content와 noticeUpdatedAt은 null입니다. " +
            "계획이 비공개면 멤버가 아닌 사람은 403. 계획서가 없으면 404.",
    )
    @GetMapping("/plan/notice")
    fun getPlanNotice(
        @PathVariable postUuid: UUID,
    ): CompanionNoticeResponse =
        companionPlanNoticeService.getCompanionNotice(resolver.legacyPartyUuidOf(postUuid))

    @Operation(
        summary = "동행 계획서 공지 저장",
        description = "호스트가 공지를 저장하거나 덮어씁니다. 빈 값이면 비웁니다. 알림은 보내지 않습니다. " +
            "noticeUpdatedAt은 내용이 바뀔 때만 바뀌고, 비우면 null입니다. " +
            "호스트가 아니면 403, 완료된 동행은 409, 계획서가 없으면 404. 계획서를 떼거나 바꾸면 공지도 사라집니다.",
    )
    @PutMapping("/plan/notice")
    fun updatePlanNotice(
        @PathVariable postUuid: UUID,
        @Valid @RequestBody request: UpdatePartyNoticeRequest,
    ): CompanionNoticeResponse =
        companionPlanNoticeService.updateCompanionNotice(resolver.legacyPartyUuidOf(postUuid), request)
}
