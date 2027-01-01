# Spec

## 요구사항

### REQ-001 전송의 멤버 조회가 모집글 객체를 받음

- 요구사항: `ChatService.handleChatMessage` 가 방의 모집글(`room.post`)로 JOINED 멤버를 읽음. 조회는 번호(`Long`) 대신 `Post` 를 받아, 채팅방이나 번호를 넘기면 컴파일이 안 됨
- 수용 기준: AC1, AC2, AC3(권한), AC4(푸시 수신자), AC5(안 읽은 수와 읽음 위치)
- 테스트: 새 파일 `ChatRoomPostIdMismatchIntegrationTest`. 기존 채팅 테스트는 방과 모집글을 나란히 만들어 두 번호가 같으므로 이 결함을 잡지 못함. 방 번호를 바꾸는 도우미는 기존 `ChatTestDataHelper` 에 더함

### REQ-002 두 번호가 같은 방의 동작과 조회 수 유지

- 수용 기준: AC6, AC7
- 테스트: 기존 `ChatStompQueryCountIntegrationTest` (전송 SQL 6개 고정)와 `ChatPushRecipientIntegrationTest` 그대로. `ChatServiceTest` 는 바뀐 조회 이름만 맞춤

AC8(운영의 어긋난 방 수를 이슈에 기록)은 intent "확인한 전제"대로 오케스트레이터와 사용자가 맡음.

## 확정 인터페이스

- `CompanionMemberRepository.findAllWithUserAndPostByPostAndMemberStatus(post: Post, memberStatus: MemberStatus): List<CompanionMember>` (옛 `findAllWithUserAndPostByPostIdAndMemberStatus` 를 대체, 호출처 1곳)
- API, DTO, DB 스키마 변경 없음

## 선택 단계

- 비평, 독립 테스터, 구현 후 검증은 S라서 생략
