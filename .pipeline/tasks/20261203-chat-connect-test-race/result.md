# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 채팅 통합 테스트가 CI에서 가끔 FK 위반으로 실패하던 문제를 테스트 쪽에서 해소, 운영 코드 변경 없음
- 원인: 테스트가 CONNECTED 수신을 연결 처리 완료로 가정. 서버는 CONNECTED를 보낸 뒤에도 `WebSocketEventListener.handleConnect` 가 `chat_participant` 를 INSERT할 수 있어, afterEach `cleanup()` 이 참가자를 지운 뒤 행이 다시 들어와 `chat_room` 삭제가 FK 위반
- 지연 재현 조건(리스너 0.3초, 정리 중 0.5초)에서 수정 전 6개 실패, 수정 후 19개 전부 통과

## 변경 내용

- `ChatTestDataHelper`
  - `awaitParticipant(roomUuid, userUuid)`: `chat_participant` 행이 보일 때까지 20ms 간격 확인, 5초 초과 시 실패. 트랜잭션 밖이라 확인마다 새 트랜잭션(MySQL REPEATABLE READ 스냅샷 회피)
  - `deleteParticipant(roomUuid, userUuid)`: 다음 연결의 INSERT를 완료 신호로 쓰기 위한 행 삭제
- `ChatStompFrameGuardIntegrationTest`: `connected()` 가 CONNECTED 뒤 등록 대기, command 인자 추가. AT-005-2가 이 헬퍼 사용
- `ChatAccessRevocationIntegrationTest`: `connect()`, `connectRaw()` 가 등록 대기. `connectRaw()` 는 같은 유저의 두 번째 연결이라 기존 행을 지운 뒤 대기
- `src/main` 변경 없음
- 테스트 수(base와 비교, 없으면 0): 추가 0, 고침 12, 합침 0, 삭제 0
  - 고침 12 = `ChatAccessRevocationIntegrationTest` 8개(공용 `connect` 가 beforeEach에서 쓰임, MEMBER_BANNED와 MEMBER_LEFT 2개는 `connectRaw` 도) + `ChatStompFrameGuardIntegrationTest` 4개(AT-005-2 본문, `connected()` 를 쓰는 AT-003-1~3)

## 지연 실험 근거(커밋하지 않은 로컬 변경)

- 지연 위치: `WebSocketEventListener.handleConnect` 의 `enterRoom` 앞 `Thread.sleep(300)`, `ChatTestDataHelper.cleanup()` 의 `chatParticipantRepository.deleteAll()` 바로 뒤 `Thread.sleep(500)`
- 명령: `./gradlew test --tests "com.dogGetDrunk.meetjyou.chat.ChatStompFrameGuardIntegrationTest" --tests "com.dogGetDrunk.meetjyou.chat.ChatAccessRevocationIntegrationTest" --tests "com.dogGetDrunk.meetjyou.chat.ChatIntegrationTest"`
- 수정 전: 19개 중 6개 실패(FrameGuard AT-005-2, AccessRevocation 5개). 근본 오류는 `Referential integrity constraint violation: FKSPOMX9TQGKD3YKUQKH7G14B90: PUBLIC.CHAT_PARTICIPANT`, 일부는 정리가 깨져 다음 beforeEach가 `UK_USER_NICKNAME` 위반으로 연쇄 실패. `ChatIntegrationTest` 3개는 통과
- 수정 후: 19개 전부 통과(AccessRevocation 8, FrameGuard 8, ChatIntegrationTest 3)
- `connectRaw` 의 행 삭제만 뺀 경우: AccessRevocation 8개 중 MEMBER_BANNED, MEMBER_LEFT 사유 테스트 2개 실패 → 행 삭제 단계가 필요함을 확인
- 실험 지연 코드를 되돌린 뒤 gate 실행(`src/main` diff 없음)

## 성공 기준 확인

1. 지연 실험에서 수정 전 실패, 수정 후 통과: 확인(위 실험)
2. 지연 없는 `./gradlew test` 전체 통과: 확인(gate)
3. 같은 지연 실험에서 `ChatIntegrationTest` 통과: 수정 전과 후 모두 3개 통과. "같은 세션의 다음 프레임 응답을 기다리는 테스트는 경합 없음" 전제와 일치
4. `src/main` 변경 없음: 확인(`git diff origin/main --stat` 에 `src/main` 없음)

## 비평 결정

- S 태스크라 headless 비평 생략(선택)

## 구현 후 검증

- S 태스크라 구현 후 검증 생략(선택)

## gate 근거

- run `20261203T124616Z-f6647541`, 2026-12-03T12:46:16Z 시작, 229.1초(테스트 226.8초), 커밋 `8b944a9b4b18000e9ce3326cac20fcb2e6c65536`, `./gradlew test build`, exit 0
- JUnit 결과 합계: 1058개, 실패 0, 오류 0, 건너뜀 0
- base `origin/main` `81046dcbddf33370dad03ba56225b7a93a309ec7` 포함
- 머지 직전 base 이동(#317 delegation-host-read-reset, party 모듈만) → `be33f74cc3cf2b88e7831777be0e09ec7ef60243` 머지(`796806f`) 후 재실행: run `20261203T130029Z-2b62daff`, 2026-12-03T13:00:29Z 시작, 125.2초, 커밋 `796806f62081fbca5c4fa5794bf69a7a7f0ee04b`, exit 0, 1058개 통과, 실패 0
- 다시 base 이동(#320 withdrawing-profile-image, user 모듈만) → `843c2c6b06f7c3c3aaa4175c080f22d5333000ec` 머지(`c88141b`) 후 재실행: run `20261203T131136Z-8e48bbf9`, 2026-12-03T13:11:36Z 시작, 119.8초, 커밋 `c88141b14646e552e7a85dc334ef8db9289606d9`, exit 0, 1070개 통과, 실패 0

## 핵심 결정과 기각한 대안

- 완료 신호 = `chat_participant` 행 존재(DB 폴링). 리스너의 나머지 단계 `markLatestMessageAsRead` 는 대상 테스트의 방에 메시지가 없어 바로 반환되므로 행 존재로 충분
- `connectRaw`: 기존 행을 지우고 이 연결의 INSERT를 기다림
  - 기각: 뒤 프레임 왕복(구독 + 빈 SEND → 오류 큐 응답)으로 리스너 완료 확인. 같은 세션 프레임 순차 처리 전제로 정확하지만, 무관한 빈 메시지 오류 경로에 테스트가 묶이고 코드가 길어짐
- 기각: `cleanup()` 재시도나 FK 위반 무시. 경합을 기다리지 않고 덮는 방식
- 기각(노션 단계): 정리 전 고정 sleep, 운영 리스너를 `SessionConnectedEvent` 로 이동(운영 문제 관측 없음)
- 기각: 지연 주입 테스트를 커밋(스파이 빈 등). 별도 Spring 컨텍스트 기동 비용에 비해 테스트 인프라 타이밍만 증명

## 남은 후속 작업

- 이후 새 채팅 통합 테스트가 CONNECTED만 받고 끝나면 같은 경합이 재발 가능. 연결 헬퍼에서 `awaitParticipant` 를 쓰는 것이 규칙(`.claude/rules/chat.md` Testing 항목 추가 여부는 사람 판단, 이 태스크에서는 추가하지 않음)
- CI에서 실제 재발 여부는 머지 뒤 main 실행으로만 관측 가능
