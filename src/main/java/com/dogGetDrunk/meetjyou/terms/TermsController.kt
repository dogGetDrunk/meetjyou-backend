package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.notification.broadcast.dto.BroadcastResultResponse
import com.dogGetDrunk.meetjyou.terms.dto.GetTermsContentUrlResponse
import com.dogGetDrunk.meetjyou.terms.dto.GetTermsResponse
import com.dogGetDrunk.meetjyou.terms.dto.PublishTermsRequest
import com.dogGetDrunk.meetjyou.terms.dto.TermsUploadPar
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID

@RestControllerV1
@RequestMapping("/terms")
@Tag(name = "약관 API", description = "약관 조회 및 약관 본문 다운로드 URL 관련 API를 제공합니다.")
class TermsController(
    private val termsService: TermsService,
) {
    @Operation(
        summary = "활성 약관 목록 조회",
        description = "회원가입 화면에 노출할 활성 약관 목록을 조회합니다.",
    )
    @GetMapping("/active")
    fun getAllActiveTerms(): List<GetTermsResponse> {
        return termsService.getAllActiveTerms()
    }

    @Operation(
        summary = "약관 본문 다운로드 PAR URL 조회",
        description = "특정 약관의 본문 파일 다운로드를 위한 OCI PAR URL을 발급합니다. " +
            "현재 시행 중인 버전과 시행 예정 버전만 발급하며, 새 버전에 밀려난 버전은 409(INACTIVE_TERMS_ACCESS), " +
            "없는 약관은 404(TERMS_NOT_FOUND)를 반환합니다.",
    )
    @GetMapping("/{termsUuid}/content-url")
    fun getTermsContentUrl(
        @PathVariable termsUuid: String,
    ): GetTermsContentUrlResponse {
        return termsService.getTermsContentUrl(termsUuid)
    }

    @Operation(
        summary = "[admin] 약관 본문 업로드 PAR URL 발급",
        description = "약관 본문 파일을 OCI 임시(staging) 경로에 업로드하기 위한 오브젝트 키와 PAR URL을 발급합니다. " +
            "오브젝트 키는 타입과 버전으로 결정되며, 업로드 완료 후 동일한 타입·버전으로 약관 게시를 요청해야 합니다. " +
            "게시 전까지는 다시 발급받아 덮어쓸 수 있고, 게시된 본문은 서버가 별도 경로에 복사해 보관하므로 이 URL로 바꿀 수 없습니다.",
    )
    @PreAuthorize("hasAuthority('ADMIN')")
    @PostMapping("/content/par/upload")
    fun createTermsContentUploadPar(
        @RequestParam type: TermsType,
        @RequestParam version: String,
    ): TermsUploadPar {
        return termsService.createContentUploadPar(type, version)
    }

    @Operation(
        summary = "[admin] 약관 게시",
        description = "새로운 약관 버전을 게시합니다. 타입·버전으로 결정되는 본문 오브젝트가 OCI에 실제로 업로드되었는지와 " +
            "해시가 일치하는지 검증하며, 동일 타입의 기존 활성 약관을 대체하고 이전 약관에 동의했던 사용자에게 재동의 알림을 발송합니다. " +
            "검증한 본문은 덮어쓸 수 없는 게시 경로에 복사되어 약관이 그 경로를 가리킵니다. " +
            "시행일(effectiveAt, 생략 시 즉시)이 미래면 그 시각부터 별도 작업 없이 현재 약관이 되고, 그 전까지는 이전 버전이 계속 시행됩니다. " +
            "현재 시행 중인 버전보다 이른 시행일은 본문 복사 전에 400(TERMS_EFFECTIVE_AT_BEFORE_CURRENT)을 반환합니다. " +
            "동일한 타입·버전으로 이미 게시된 약관이 있으면 409(DUPLICATE_TERMS_VERSION), " +
            "같은 타입의 다른 게시와 동시에 실행되어 경합에서 지면 409(CONCURRENT_REQUEST_CONFLICT)를 반환하며, " +
            "이 경우 새 약관 저장이나 재동의 알림 발송은 일어나지 않습니다.",
    )
    @PreAuthorize("hasAuthority('ADMIN')")
    @PostMapping
    fun publishTerms(
        @RequestBody @Valid request: PublishTermsRequest,
    ): GetTermsResponse {
        return termsService.publishTerms(request)
    }

    @Operation(
        summary = "[admin] 약관 재동의 알림 재발송",
        description = "현재 시행 중인 약관(ACTIVE, 시행 시각 도래, 같은 타입의 이전 버전 존재)의 재동의 알림을 " +
            "현재 수신 설정 기준으로 발송합니다. 대상이 아니면 409(TERMS_RECONSENT_NOT_APPLICABLE), " +
            "이미 발송됐으면 409(BROADCAST_ALREADY_SENT)를 반환합니다.",
    )
    @PreAuthorize("hasAuthority('ADMIN')")
    @PostMapping("/{termsUuid}/reconsent-broadcast")
    fun resendReconsentBroadcast(
        @PathVariable termsUuid: UUID,
    ): BroadcastResultResponse {
        return termsService.resendReconsentBroadcast(termsUuid)
    }
}
