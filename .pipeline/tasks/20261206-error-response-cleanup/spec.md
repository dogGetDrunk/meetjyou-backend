# Spec

## 요구사항

### REQ-001 정렬 400 경로는 알림 함수를 부르지 않음 (intent 성공 기준 1, G3)

- 요구사항: `GlobalExceptionHandler.handleSortFailure` 가 요청에 `sort` 가 있을 때 `discordAlertService.sendAlert` 를 부르지 않음. 응답(400 `INVALID_INPUT_VALUE`, value `sort`)과 info 로그는 그대로
- 수용 기준: 메서드 이름 쿼리 오류(`PropertyReferenceException`)와 JPQL 경로 오류(`InvalidDataAccessApiUsageException` + `PathElementException`) 둘 다 400이고 `sendAlert` 0회
- 수용 테스트 ID: AT-001
- 테스트: 고침. `GlobalExceptionHandlerTest` "정렬 경로를 해석하지 못한 예외가 발생하면 / 요청에 sort 파라미터가 있으면"에 `clearMocks(discordAlertService)` 와 `verify(exactly = 0) { sendAlert(...) }` 추가. 수정 전 코드는 `sendAlert` 를 2회 불러 실패함

### REQ-002 sort 없는 같은 오류는 500 알림 유지 (intent 성공 기준 2, G3)

- 요구사항: 요청에 `sort` 가 없으면 기존처럼 `handleUnexpectedException` 으로 넘겨 500과 500 상태 알림
- 수용 기준: 두 예외 모두 500이고 `sendAlert` 가 상태 500으로 정확히 2회(예외당 1회), 다른 상태로는 0회
- 수용 테스트 ID: AT-002
- 테스트: 고침. 같은 테스트의 "요청에 sort 파라미터가 없으면"에 `clearMocks` 와 상태 500 `sendAlert` 2회 검증 추가. 결함 재현 테스트가 아니라 유지할 동작의 고정이므로 수정 전에도 통과

### REQ-003 밀려난 약관 본문 요청은 409 (intent 성공 기준 3, G4)

- 요구사항: `ErrorCode.INACTIVE_TERMS_ACCESS` 상태를 `HttpStatus.CONFLICT` 로. `InactiveTermsAccessException` 부모를 `BusinessException` 으로(값 문자열 유지). 응답 상태는 공통 처리기 `handleBusinessException` 이 오류 코드의 상태를 그대로 씀
- 수용 기준: 밀려난 버전 요청이 던지는 예외의 오류 코드가 `INACTIVE_TERMS_ACCESS` 이고 그 상태가 409. 상태 고정 표가 409
- 수용 테스트 ID: AT-003
- 테스트: 고침 두 개
  - `ErrorCodeStatusTest` 표의 `INACTIVE_TERMS_ACCESS` 를 400 묶음에서 409 묶음으로 옮김(표 변경은 의도된 상태 변경의 기록)
  - `TermsServiceTest` "더 늦은 버전에 밀려난 버전이면"에서 던진 예외의 `errorCode` 가 `INACTIVE_TERMS_ACCESS` 이고 `errorCode.status` 가 `CONFLICT` 임을 검증. 수정 전 코드에서 실패
  - 새 컨트롤러 테스트를 만들지 않는 이유: 오류 코드 상태가 응답 상태가 되는 경로는 공통 처리기 하나이고 그 동작은 `GlobalExceptionHandlerTest` 가 이미 고정함

### REQ-004 현재와 시행 예정 버전은 그대로 발급 (intent 성공 기준 4, G4)

- 요구사항: 본문 URL 발급 규칙(`TermsService.validateContentAccessible`) 비변경
- 수용 기준: 현재 버전과 시행 예정 버전은 다운로드 URL 발급
- 수용 테스트 ID: AT-004
- 테스트: 그대로. `TermsServiceTest` "현재 버전이면", "시행 예정 버전이면"

### REQ-005 문서 반영 (intent 포함 범위)

- `.claude/rules/terms.md` 의 Content URL 줄: 400 → 409 `INACTIVE_TERMS_ACCESS`
- `TermsController.getTermsContentUrl` 의 `@Operation` 설명에 현재와 시행 예정 버전만 발급, 밀려난 버전 409(`INACTIVE_TERMS_ACCESS`), 없는 약관 404(`TERMS_NOT_FOUND`) 추가
- 테스트: 문서라 없음

## 확정 인터페이스

### API 시그니처·DTO

- `GET /terms/{termsUuid}/content-url`: 밀려난 버전 응답 400 → 409, 본문 `errorCode` 는 `INACTIVE_TERMS_ACCESS` 그대로. 다른 응답 비변경
- 목록 API의 잘못된 `sort` 응답 비변경(400 `INVALID_INPUT_VALUE`)

### DB 스키마

- 변경 없음

## 마일스톤

1. 코드와 테스트 변경, `./gradlew build`
2. 게이트, 결과 문서, PR
