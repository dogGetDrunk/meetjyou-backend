# Spec

## 설계

- `ErrorCode.PARTY_COMPLETED(HttpStatus.CONFLICT, "Completed party is read-only")`
- `PartyCompletedException(partyUuid: UUID) : InvalidInputException(ErrorCode.PARTY_COMPLETED, partyUuid.toString())` (`common/exception/business/party/`, `PartyFullException` 과 같은 형태)
- 완료 판정 한 곳: `Party.requireNotCompleted()` — COMPLETED면 `PartyCompletedException(uuid)`
  - 기각 대안: 별도 Spring bean(판정 하나에 주입 비용, 과설계), private 복사본은 두고 예외만 교체(근본 원인인 복사본 다섯 개가 그대로 남음)
- 교체 위치
  - `PartyService.validatePartyWritable` 삭제 → `updatePartyNotice`, `banMember`, `deleteParty` 가 `party.requireNotCompleted()`
  - `PartyInfoService.validateWritable` 삭제 → `updatePartyInfo`
  - `PostService.validatePostWritable`, `validatePartyNotCompleted` 삭제 → `post.party.requireNotCompleted()`, `party.requireNotCompleted()`
  - `PartyService.verifyPartyHost`: COMPLETED 판정 제거, 멤버십만 조회(파티가 없으면 멤버십도 없어 false, 기존 403 유지)
  - `verifyPartyHost` 호출부: `updatePartyName`(잠근 party), `deleteParty`(조회한 party), `confirmPartyImage`(`requireParty`), `assertCurrentUserIsHost`(`requireParty`)가 호스트 확인 뒤 `requireNotCompleted()`
  - `banMember`: `requireActiveHostMembership` → `requireNotCompleted()` 순서
- 판정 순서: 404(파티 조회) → 403(호스트) → 409(완료). 기존 404/403 결정 순서는 바꾸지 않음

## 요구사항

### REQ-001 완료 파티 쓰기 거부 = 409 `PARTY_COMPLETED`

- 수용 기준: 완료 파티에 현재 호스트가 보낸 12개 쓰기 요청이 `PartyCompletedException`(409)으로 거부되고 상태가 바뀌지 않음. HTTP 응답은 409
- 수용 테스트 ID: AT-001
- 테스트
  - 고침: `CreatePostOnPartyTest`(게시글 작성), `PostHostAuthorizationTest`(게시글 수정), `UpdatePostStatusServiceTest`(모집 상태 변경), `PostPartySyncIntegrationTest`(모집 상태 변경 통합), `UpdatePartyNoticeTest` 2건(공지 수정, 잠금 행 판정), `UpdatePartyInfoTest`(파티 정보), `UpdatePartyNameTest`(이름), `DeletePartyTest`(파티 삭제), `PostUpdatePartyCompleteDeadlockDockerTest`(경합 후 거부 예외 타입) — `InvalidInputException`/`PartyUpdateAccessDeniedException` 기대를 `PartyCompletedException` 으로
  - 고침: `PartyNoticeIntegrationTest` 완료 공지 수정 HTTP 400 → 409(GlobalExceptionHandler 경유 상태 코드 확인)
  - 새로: `PostHostAuthorizationTest` 게시글 삭제 완료 케이스(기존 테스트 없음), `BanMemberTest` 호스트 강퇴 완료 케이스(기존 없음), `PartyImageAndPlanTest` `confirmPartyImage` 와 `assertCurrentUserIsHost` 완료 케이스(기존 없음, 이미지 업로드 URL과 이미지 삭제는 컨트롤러가 `assertCurrentUserIsHost` 만 호출하므로 이것으로 확인)

### REQ-002 비호스트는 완료 파티에서도 403

- 수용 기준: 완료 파티에 비호스트가 강퇴, `assertCurrentUserIsHost`, 이름 변경을 요청하면 403(`PartyUpdateAccessDeniedException`)
- 수용 테스트 ID: AT-002
- 테스트(새로, 판정 순서가 바뀌거나 새로 생기는 경로만): `BanMemberTest` 비호스트 완료 케이스(순서 변경 대상), `PartyImageAndPlanTest` `assertCurrentUserIsHost` 비호스트 완료 케이스, `UpdatePartyNameTest` 비호스트 완료 케이스(`verifyPartyHost` 에서 완료 판정이 빠지므로). 나머지 경로는 호스트 확인이 이미 완료 판정 앞이고 그 순서를 건드리지 않음

### REQ-003 `ErrorCodeStatusTest` 고정

- 수용 기준: `PARTY_COMPLETED` → 409 행
- 수용 테스트 ID: AT-003
- 테스트: `ErrorCodeStatusTest` 표에 행 추가(고침)

### REQ-004 완료 판정 한 곳, 기존 동작 유지

- 수용 기준: `src/main` 에 완료 상태 때문에 `InvalidInputException` 또는 `PartyUpdateAccessDeniedException` 을 던지는 코드 없음(`grep` 으로 확인해 `result.md` 에 기록), 완료 파티 탈퇴와 조회 테스트 그대로 통과
- 수용 테스트 ID: AT-004
- 테스트: 그대로 `PartyExitIntegrationTest`, `GetPartyNoticeTest`, `PartyPlanViewTest` 등 기존 테스트 전체(gate)

## 확정 인터페이스

### API 시그니처·DTO

- 엔드포인트와 DTO 변경 없음. 응답 상태와 에러 코드만 변경
- `ErrorCode.PARTY_COMPLETED` (409), `PartyCompletedException(partyUuid: UUID)`, `Party.requireNotCompleted()`
