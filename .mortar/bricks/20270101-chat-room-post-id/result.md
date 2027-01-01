# 결과

## 결과 요약

- 채팅방 번호와 모집글 번호가 다른 방에서도 그 방의 멤버가 메시지를 보낼 수 있고, 푸시 수신자, 안 읽은 수, 읽음 위치가 그 방의 멤버를 따름 (이슈 #436)
- 번호가 겹친 다른 모집글의 멤버이기만 한 사람은 거절됨. 수정 전에는 이 사람의 메시지가 남의 방에 저장됐음(테스트로 재현)
- 운영에는 채팅방이 0개라 영향을 받은 방이 없음 (이슈 #436 댓글, 2027-01-01)

## 변경 내용

- 메시지를 보낼 때 멤버를 읽는 조회가 번호 대신 모집글 객체를 받음 (`CompanionMemberRepository.findAllWithUserAndPostByPostAndMemberStatus`, 호출처 `ChatService.handleChatMessage`)
- 테스트 수(base와 비교): 추가 4, 고침 8, 합침 0, 삭제 0
  - 추가: `ChatRoomPostIdMismatchIntegrationTest`
  - 고침: `ChatServiceTest` 의 8개가 함께 쓰는 가짜 조회의 이름과 인자만 맞춤, 검사 내용은 그대로
- 테스트 도우미 `ChatTestDataHelper` 에 방 번호를 바꾸는 기능 추가, 기존 기능은 그대로
- 잠긴 수용 테스트 0개, 구현 시작 뒤 바뀐 수용 테스트 없음
- 결함의 출처: `20261222-companion-data-move` (커밋 719583b7). 2026-12-31 코드 점검에서 발견

## 비평 결정

생략 (크기 S)

## 구현 후 검증

생략 (크기 S)

## gate 근거

- `mortar gate` 통과: 실행 `20270101T041604Z-505f4289`, 2027-01-01 13:16 시작, 420.2초, 커밋 d1d5ee20
- 전체 테스트 2778개, 실패 0, 건너뜀 0
- 수정 전 코드에서 새 테스트 4개가 모두 실패함을 따로 실행해 확인: 전송 거절 2, 거절되지 않음 1, 다른 모집글의 멤버에게 푸시 1
- 전송 한 번의 SQL 수는 6개 그대로 (`ChatStompQueryCountIntegrationTest` 12개 통과)

## 미션 기준 결과

- 미션 20270101-chat-room-post-id-mission v1
- G1 (전송 허용과 거절): 확인됨. 번호가 다른 방의 전송 2건 저장, 겹친 모집글의 멤버 1건 거절을 통합 테스트로 확인
- G2 (푸시, 안 읽은 수, 읽음 위치): 확인됨. 양쪽 모두의 멤버가 보낸 전송 한 번에서 셋을 함께 확인
- G3 (통합 테스트): 확인됨. `ChatRoomPostIdMismatchIntegrationTest` 4개
- G4 (번호가 같은 방의 동작과 조회 수): 확인됨. 기존 테스트 전체 통과, 전송 SQL 6개 유지
- G5 (운영 확인 기록): 확인됨. 이슈 #436 댓글에 방 0개, 어긋난 방 0개로 적혀 있음. 조회는 이 브릭 밖에서 실행됐고 이 세션은 댓글만 확인
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8
- 확인되지 않은 사례: 없음

## 임의로 정한 것과 승인 생략

- 의도 승인은 생략하지 않음 (2027-01-01 damiannlee 승인)
- intent: 번호를 다시 같게 맞추지 않고 조회에 넘기는 값을 고침, 이미 잘못 처리된 데이터는 고치지 않음
- 에이전트 결정: 스펙 비평, 독립 테스터, 구현 후 검증을 생략 (크기 S, 수정 전 실패와 수정 후 통과로 확인)
- 에이전트 결정: 테스트에서 채팅방 행의 번호를 SQL로 바꿈 (자동 증가 순서에 기대면 실행 순서에 따라 번호가 같아질 수 있음)

## 핵심 결정과 기각한 대안

- 모집글 객체를 받음: 채팅방이나 번호를 잘못 넘기면 컴파일이 안 되고 조회 수도 그대로
- 기각: 모집글 번호(같은 실수를 컴파일러가 못 잡음), 채팅방 uuid(채팅방 테이블을 거침), 모집글 uuid(조회 1번 추가)

## 남은 후속 작업

- 사람이 할 일 없음. 사람에게 넘긴 요청 0건 (`handed_over` 0, 사유 없음), 규칙 문서 변경 없음
- gate 경고 원문 (시간 경고는 이 수정과 무관하게 전체 테스트 시간에 대한 것, 작업을 막지 않음)

```
warning: the tests took 418.9s, 119.7 times the reference of 3.5s (the median of the latest 5 passing runs of these gate commands that started 14 days or more earlier); make them faster (for example, run them in parallel), or accept the new time by adding this to .mortar/project.yaml:
gate_reference:
  seconds: 418.9
  gate:
  - [./gradlew, test, build]
warning: existing tests changed outside the acceptance folder: `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/support/ChatTestDataHelper.kt` (modified); name each in result.md and tell the human why it changed

[exited with code 0]
```
