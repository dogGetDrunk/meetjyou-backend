# Spec

## 요구사항

### REQ-001 공지 수정 시각 기록과 공지 응답

- 요구사항: 공지 내용이 실제로 바뀔 때만 수정 시각을 기록하고, 새 경로 공지 응답에 내려줌
- 수용 기준: AC1, AC3, AC4, AC5, AC7, AC8
- 수용 테스트 ID: AT-001
- 테스트: 수용 테스트(테스터). `CompanionPlanServiceTest` 에 같은 내용 재저장과 비움 단위 검사 추가(고침)

### REQ-002 메시지 내역 응답

- 요구사항: 채팅방을 열 때 부르는 메시지 내역 응답에 같은 수정 시각을 내려줌. 이전 메시지 페이지에도 같은 값(빈 값이면 "공지 없음"으로 읽히므로)
- 수용 기준: AC2, AC5, AC6
- 수용 테스트 ID: AT-002
- 테스트: 수용 테스트(테스터). 새로 만드는 이유: 메시지 내역 응답을 공지와 함께 HTTP로 확인하는 기존 테스트가 없음

### REQ-003 정밀도

- 요구사항: 저장 직후 응답과 이후 조회의 시각이 마이크로초까지 같음
- 수용 기준: AC9
- 수용 테스트 ID: AT-003
- 테스트: `PartyNoticeColumnDockerTest` 고침(MySQL 칸 정밀도는 H2 테스트로 확인할 수 없음)

## 확정 인터페이스

### API 시그니처·DTO

- `GET`, `PUT /api/v1/posts/{postUuid}/plan/notice` → `CompanionNoticeResponse(postUuid, content, noticeUpdatedAt: Instant?)`
- `GET /api/v1/chat/rooms/{roomUuid}/messages` → `GetChatMessagesResponse(messages, nextCursor, noticeUpdatedAt: Instant?)`
- 두 응답 모두 키는 항상 있고, 공지가 없으면 값이 null
- 공지 내용이 있으면 `noticeUpdatedAt` 도 있고, 비우면 둘 다 null
- 비교는 저장되는 값 기준: null, 빈 문자열, 공백은 모두 null. 저장된 값과 같으면 시각 유지
- `GET`, `PUT /api/v1/parties/{partyUuid}/plan/notice` → 키 그대로(`partyUuid`, `content`). 저장은 같은 서비스라 시각은 기록됨
- 권한, 잠금, 오류 코드 변경 없음. 채팅방 목록, 계획서, 모집글 응답 변경 없음

### DB 스키마

- `V63__companion_plan_notice_updated_at.sql`: `companion_plan.notice_updated_at TIMESTAMP(6) NULL`
- 라운지 브릭이 먼저 V63을 쓰면 base 합칠 때 번호를 올림
- `CompanionPlan.changeNotice(content, now)` 가 내용과 시각을 함께 바꾸는 유일한 자리. 시각은 마이크로초로 자름

## 마일스톤

1. 테스터: 수용 테스트와 기존 공지 키 테스트의 이의 판정
2. 구현, 단위 테스트와 MySQL 테스트, 규칙 문서, API 설명
