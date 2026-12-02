# Spec

## 요구사항

### REQ-001 판정 변경 (성공 기준 1)

- 요구사항: `UserDisplay.of` 가 `status != NORMAL`(DELETED, PURGED) 회원을 `nickname = WITHDRAWN_NICKNAME`, `hasProfileImage = false`, `isWithdrawn = true` 로 만든다. `NORMAL` 은 실제 닉네임과 `hasProfileImage` 그대로
- 판정식: `user.status != UserStatus.NORMAL`. `User.isActive()` 는 인증 진입 판정이라 쓰지 않음(표시와 인증은 다른 개념, 값은 지금 같음)
- 수용 기준: DELETED 회원(사진 있음)의 표시가 가려진 값과 같음. NORMAL, PURGED 결과는 변하지 않음
- 수용 테스트 ID: AT-001
- 테스트: `UserDisplayTest` 의 DELETED 케이스를 고침(기대값을 가려진 값으로). 같은 규칙을 단위로 고정한 `ChatMessageResponseTest`, `GetPartyMembersTest`, `GetPendingJoinRequestsTest`, `NotificationCenterServiceTest` 의 유예 중 회원 기대값도 고침

### REQ-002 모든 HTTP 응답에 같은 규칙 (성공 기준 2)

- 요구사항: 채팅 메시지 이력, 파티 멤버 목록, 대기 가입 신청 목록, 받은 신청, 모집글 작성자(목록, 작성자별 목록, 상세)에서 유예 중 회원이 가려짐
- 수용 테스트 ID: AT-002
- 테스트: `WithdrawnUserDisplayIntegrationTest.assertTrio` 를 고침(유예 중 회원을 가려진 쪽으로 옮김, 4개 응답). `PostAuthorSummaryIntegrationTest` 의 유예 중 작성자 두 케이스를 고침(목록, 작성자별 목록, 상세)

### REQ-003 철회 시 원래 표시 복귀 (성공 기준 3)

- 요구사항: `restore()` 후 같은 회원이 원래 닉네임과 `hasProfileImage` 로 표시됨(표시만 가리고 데이터는 보존)
- 수용 테스트 ID: AT-003
- 테스트: `UserDisplayTest` 에 새 케이스. 철회 후 표시를 확인하는 기존 테스트가 없음(기존 케이스는 NORMAL, DELETED, PURGED 각 상태만 봄). 고친 DELETED 케이스에 합치면 한 테스트가 두 동작을 보게 되어 따로 둠

### REQ-004 규칙 문서와 주석 (성공 기준 4)

- 요구사항: `UserDisplay` KDoc과 `.claude/rules/user.md` 의 Display 줄을 "탈퇴 신청(DELETED)부터 가림, 사진도 숨김, 데이터 보존, 11/24 결정이 #207 대체"로 개정. 테스트 주석의 "masked only once purged" 문구도 정정
- 수용 테스트 ID: AT-004
- 테스트: 문서라 자동 테스트 없음. PR 전 `grep -rn "only once purged\|DELETED still shows\|아직 가리지"` 결과 0건으로 확인

### REQ-005 gate (성공 기준 5)

- 수용 테스트 ID: AT-005
- 테스트: `agent-pipeline gate`

## 확정 인터페이스

### API 시그니처·DTO

- 변경 없음. `UserDisplay(nickname, hasProfileImage, isWithdrawn)` 와 각 응답 필드 그대로, 값만 바뀜

### DB 스키마

- 변경 없음

## 마일스톤

1. `UserDisplay.of` 와 KDoc
2. 단위, 통합 테스트 기대값 변경과 철회 케이스 추가
3. `.claude/rules/user.md`
4. gate
