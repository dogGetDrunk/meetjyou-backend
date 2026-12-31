# Spec

## 요구사항

### REQ-001 채팅 메시지의 보낸 시각을 소수 초 3자리로 고정

- 요구사항: `ChatMessageResponse.createdAt` 을 JSON으로 바꿀 때 UTC, 소수 초 3자리, 끝에 `Z` 로 고정. 넘치는 자리는 버림. 지난 메시지 조회와 실시간 전송이 이 응답을 함께 쓰므로 한 곳만 고침
- 수용 기준: intent의 AC1, AC2, AC3, AC4
- 테스트
  - AC1: `ChatIntegrationTest` 에 1건 추가. 지난 메시지를 HTTP로 받아 시각의 글자 모양을 보는 테스트가 없음
  - AC2: `ChatIntegrationTest` 의 실시간 수신 테스트를 고침. 본문만 보던 것을 시각의 모양까지 확인
  - AC3, AC4: `ChatMessageResponseTest` 에 1건 추가. 실시간 메시지의 시각은 테스트에서 고를 수 없어 응답을 직접 JSON으로 바꿔 확인

### REQ-002 API 문서에 형식 표기

- 요구사항: 생성된 API 문서의 `ChatMessageResponse.createdAt` 에 형식 설명과 예시
- 수용 기준: AC5
- 테스트: `ChatIntegrationTest` 에 1건 추가. 기존 문서 테스트는 첫 화면 설명만 봄

### REQ-003 다른 필드와 동작 유지

- 요구사항: 같은 응답의 다른 필드, 채팅방 목록의 마지막 메시지 시각, 공지 수정 시각의 표기는 그대로
- 수용 기준: AC6, AC7
- 테스트
  - AC6: `ChatMessageResponseTest` 에 1건 추가. 기존 테스트는 두 시각을 값으로만 비교해 표기가 바뀌어도 통과함
  - AC7: `mortar gate` 의 전체 테스트, 기존 기대값 변경 없음

## 바꿀 파일

- `src/main/java/com/dogGetDrunk/meetjyou/chat/message/ChatMessageResponse.kt`
- 테스트: `ChatMessageResponseTest.kt`, `ChatIntegrationTest.kt`, `support/ChatTestDataHelper.kt`

## 확정 인터페이스

- `createdAt` 의 타입은 `Instant` 그대로, JSON 표기만 `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`
- API 경로, DB 구조, 생성자 변경 없음

## 마일스톤

- 실패하는 테스트 확인 → 표기 고정과 문서 → 전체 게이트
