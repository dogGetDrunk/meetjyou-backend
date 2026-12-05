# Spec

## 요구사항

### REQ-001

- 요구사항: `CreatePostResponse` 에 `partyName: String` (= `post.party.name`) 추가. 새 생성과 `Idempotency-Key` 재요청(`buildCreatePostResponse`) 모두 `CreatePostResponse.of` 를 거치므로 팩토리 한 곳에서 채움
- 수용 기준: intent 성공 기준 1, 3
- 수용 테스트 ID: AT-002-1
- 테스트: 기존 `CreatePostOnPartyTest` AT-002-1 고침(`response.partyName shouldBe party.name` 추가). 같은 키 재요청 경로는 같은 팩토리를 쓰므로 별도 테스트 없이 팩토리 확인으로 충분(팩토리 밖에서 값을 만드는 경로가 없음)

### REQ-002

- 요구사항: `UpdatePostResponse` 에 `partyName: String` (= `post.party.name`) 추가
- 수용 기준: intent 성공 기준 2, 3
- 수용 테스트 ID: AT-004-1
- 테스트: 기존 `PostHostAuthorizationTest` AT-004-1 "B가 수정하면" 고침(`response.partyName shouldBe party.name` 추가)

## 확정 인터페이스

### API 시그니처·DTO

- `POST /posts`, `PUT /posts/{postUuid}` 응답 JSON에 `partyName` (string, non-null) 추가. 위치는 `companionSpec` 뒤(조회 응답과 같은 순서). 기존 필드 변경 없음

### DB 스키마

- 변경 없음

## 마일스톤

1. DTO 두 개에 필드 추가, 테스트 두 곳 고침, gate
