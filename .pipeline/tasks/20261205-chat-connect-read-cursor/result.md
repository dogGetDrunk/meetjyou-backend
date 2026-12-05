# 결과

## 결과 요약

- 연결 직후 처리(접속 등록, 참여 기록, 읽음 처리)를 CONNECT 검사 안으로 옮김. 실패하면 CONNECTED 대신 ERROR 프레임을 받고 연결이 닫힘. 전에는 Spring이 이벤트 리스너 예외를 로그만 남기고 삼켜, 접속 목록에 없는 반쯤 살아 있는 연결이 남았음(채팅방 안에서도 푸시 수신, 읽음 커서 정지)
- CONNECTED를 받은 시점에 참여 기록, 최신 메시지까지 읽음, 접속 등록이 끝나 있음. 전에는 CONNECTED 뒤에 처리가 돌아 그 사이 메시지가 안 읽음으로 남을 수 있었음
- 메시지 보내기가 채팅방 행 잠금을 먼저 잡아, 같은 방 메시지가 id 순서대로 커밋됨. 전에는 작은 id가 큰 id보다 늦게 커밋되면 이미 큰 id까지 읽은 사용자에게 그 메시지가 영원히 안 읽음 수에서 빠졌음
- 읽음 커서는 잠금 읽기 + 조건부 일괄 UPDATE로만 씀. 두 쓰기가 겹쳐도 커서가 되돌아가지 않고, 실제로 바뀐 사용자만 읽음 이벤트를 보냄

## 변경 내용

- 새 `ChatRoomEntry`: 접속 등록 → 참여 기록 → 최신 메시지 읽음. 참여 기록이나 읽음이 실패하면 접속 등록을 되돌리고 예외 전파. 같은 사용자 동시 연결의 참여 기록 유니크 경합은 기존처럼 흡수
- `ChatStompInterceptor` CONNECT 검사의 마지막 단계에서 `ChatRoomEntry.enter` 호출, `WebSocketEventListener` 의 연결 처리 제거(연결 종료 처리만 남음)
- `ChatRoomRepository.lockByUuid`(`SELECT ... FOR UPDATE`)를 `ChatService.handleChatMessage` 첫 읽기로
- 새 `ChatReadCursorStore`: `lockCursors`(멤버십 행 잠금, 스칼라 값 반환), `advance`(현재 값보다 클 때만 바꾸는 일괄 UPDATE). `ChatReadService` 의 두 커서 쓰기 경로(연결 시 읽음, 읽음 위치 갱신 API)가 같은 헬퍼 사용. 엔티티의 `updateLastReadMessageId` 제거, 세터 `protected`
- `.claude/rules/chat.md`(연결 입장 처리, 메시지 순서와 커서 규칙, CONNECTED 의미), `.claude/rules/party.md`(커서는 더 이상 무잠금 쓰기가 아님, `@DynamicUpdate` 유지 이유) 갱신
- 테스트 수(base와 비교, 없으면 0): 추가 11, 고침 21, 합침 3, 삭제 0
  - 추가: 입장 처리의 읽음 실패 되돌림 1, 실제 STOMP 연결 통합 2(실패 시 ERROR, CONNECTED 시점 상태), MySQL 2(같은 방 보내기 직렬화, 커서 단조), 인터셉터의 입장 실패 전파 1, 커서 배치의 빈 대상과 전진 없음 2, 커서 저장소 3케이스(값 없음, 큰 값, 작거나 같은 값)
  - 고침: 연결 리스너 테스트 2개를 `ChatRoomEntryTest` 로 옮김, 인터셉터 성공과 거절 6개에 입장 호출 여부 확인 7, 재CONNECT 거절 1, 커서 배치 1, 보내기 단위 테스트 7(방 잠금 조회로 스텁 변경), 안 읽은 수 통합 2(커서 헬퍼 변경), lost-update 케이스 1(저장소 쓰기 뒤 오래된 엔티티가 커서와 상태를 되돌리지 않음)
  - 합침: `UserPartyTest` 의 커서 3케이스 → `UserPartyLostUpdateIntegrationTest` 의 저장소 테스트(검사 동일, 엔티티 메서드 대신 실DB UPDATE 대상)
- 회귀 확인: 새 테스트 4개(연결 2, MySQL 2)는 수정을 임시로 되돌린 코드에서 실패함을 확인. 방 잠금 제거 시 보내기 B가 잠금 대기 없이 진행, 커서 잠금 제거 시 이벤트 `[2, 1]`(작은 값 쓰기도 이벤트 발행), 연결 처리를 리스너로 되돌리면 첫 프레임이 `CONNECTED`, CONNECTED 시점 접속 미등록

## 비평 결정

- 1라운드, 7건: 수용 6, 기각-오판 1
  - 수용: MySQL 순서 테스트를 id 비교 대신 잠금 대기 관측으로(C-r1-01), 입장 처리 트랜잭션 경계와 실패 시 남는 참여 행 명시(C-r1-02), 커서를 "조건부 UPDATE 1회"에서 "잠금 읽기 + 일괄 UPDATE"로(C-r1-03, 사람 승인: 바뀐 행과 이전 값을 알아야 이벤트를 정확히 보냄), 작성 경로 전수 확인(C-r1-05), 빈 대상과 전진 없음 처리(C-r1-06), `party.md` 갱신(C-r1-07, 사람 승인)
  - 기각-오판: 일괄 UPDATE 뒤 관리 엔티티의 오래된 커서를 읽는 곳이 있다는 지적(C-r1-04). 같은 트랜잭션에서 그 값을 읽는 호출이 없음

## 구현 후 검증

- 1라운드(커밋 `b41e81e` 이전 구현 커밋 대상): 2건, 모두 수용
  - 거절 케이스 중 만료 토큰과 헤더 없음에 입장 미호출 확인 누락(V-r1-01) → 추가, 거절 6개 전부 확인
  - 방 잠금 메서드 KDoc에 "트랜잭션의 첫 방 읽기, locked refresh 불필요" 누락(V-r1-02) → 추가
- 2라운드: 두 항목 모두 닫힘, `No defects found.`
- 3라운드: PR CI 실패 수정(아래) 뒤 코드가 바뀌어 실행, `No defects found.`
- 3라운드 뒤 base 머지 2회(`38dc6d0`, `abb67cc`)가 이 태스크가 고친 `UserParty.kt`, `party.md` 에 다른 태스크 변경(재신청 시각, 삭제 시 파티 잠금)을 자동 병합. 커서와 연결 처리와 무관, gate 통과 확인 후 검증 상한 사람 승인(damiannlee, 커밋 `d6e522e`)
- 실행 실패와 재시도: 3라운드 첫 실행이 실행 중 `result.md` 수정으로 실패(`checkout changed during verification`), 커밋 후 재실행 성공

## gate 근거

- PR #333 첫 CI 실패: MySQL 테스트 21개가 `Too many connections`. 원인은 앱 설정(커넥션 풀 50, 유휴 50 유지)을 그대로 쓰는 dockerTest 컨텍스트가 `max_connections=500` 서버 하나를 공유하는데, 새 테스트 2개의 컨텍스트가 100개를 더해 상한을 넘김. 로컬 전체 실행으로 같은 21개 실패를 재현하고, 실행 중 DB별 연결 수를 찍어 컨텍스트당 50개 확인. 새 테스트 2개의 풀을 기존 동시성 MySQL 테스트처럼 5로 고정해 전체 dockerTest 통과(로컬)

- 최종 gate: 실행 `20261205T053122Z-ad71dd03`(2026-12-05 05:31:22 UTC, 1.2초, 커밋 `48c2b41`)이 실행 `20261205T052152Z-350fe83d`(2026-12-05 05:21:53 UTC, 215.0초, 커밋 `d6e522e`, `./gradlew test build` 통과)의 통과를 재사용, exit 0
- gate 경고: `code changed after the last verification round is unverified (commits after 7d4e46bd9b26 change code outside the task folder); accepted by the human`
- 이전 gate: 실행 `20261205T042627Z-7b6f1fc1`(커밋 `953dde7`, 123.4초) 통과
- gate 밖 MySQL 테스트: 풀 수정 뒤 로컬 `./gradlew detekt dockerTest` 전체 통과, PR CI(`build dockerTest`)에서 다시 확인

## 핵심 결정과 기각한 대안

- 연결 처리 위치: CONNECT 인터셉터 안. 기각: 실패 시 서버가 세션을 닫음(리스너 유지, 클라이언트는 errorCode 없는 close만 받고 CONNECTED가 처리 완료를 뜻하지 않는 문제가 남음), 다시 던지기만 제거(반쯤 살아 있는 연결이 그대로 남음)
- 읽음 누락: 채팅방 행 잠금(A). 기준과 가중치는 누락 방지 40, 변경 비용과 앱 계약 25, 운영 복잡도와 서버 여러 대 안전성 20, 처리량 15. 기각: 방별 순번 칼럼(B, 같은 잠금이 필요해 효과는 같고 마이그레이션과 이벤트 필드 변경만 늘어남, A 위에 나중에 얹을 수 있음), 워터마크(C, 저장 중 id를 서버 메모리에 들어 서버 2대부터 깨짐), 감수(D, 자동 복구 없음). 다시 볼 조건: 한 방에 초당 수십 건이 몰리는 기능이 생겨 보내기 지연이 관측될 때
- 커서 쓰기: 잠금 읽기 + 조건부 일괄 UPDATE(대상 수와 무관하게 쿼리 2회). intent의 "조건부 UPDATE 한 번"에서 바뀜: MySQL 다중 행 UPDATE는 바뀐 행과 이전 값을 돌려주지 않아, 바뀐 사용자에게만 정확한 이전 값으로 이벤트를 보낸다는 성공 기준 4를 못 채움(비평 C-r1-03, 사람 승인)
- 커서 저장소 위치: `UserPartyRepository` 대신 `chat/ChatReadCursorStore`. 같은 날 진행 중인 다른 태스크(`20261205-list-display-errors`)가 같은 파일을 고쳐 충돌 회피, 커서 쓰기는 채팅 규칙이라 채팅 패키지 소유
- 감수한 위험: 보내기(방 → 멤버십 잠금)와 파티 삭제(멤버십 → 방 삭제)가 겹치면 교착 가능. 드묾, 기존 규칙대로 409 `CONCURRENT_REQUEST_CONFLICT` 와 알림으로 빈도 측정

## 남은 후속 작업

- dockerTest 커넥션 상한: Spring 컨텍스트를 쓰는 MySQL 테스트가 풀 크기를 직접 줄이지 않으면 컨텍스트마다 50개를 잡음. 지금 남은 여유는 몇 컨텍스트뿐이라 다음 새 MySQL 테스트도 같은 실패를 낼 수 있음. 테스트 공통 설정에서 dockerTest 풀 크기를 한 번에 낮추는 정리가 필요(이 태스크 범위 밖)

- 앱 팀 공유: 연결 시 처리 실패가 이제 ERROR 프레임(실패 원인 errorCode)과 연결 종료로 옴. 기존 CONNECT 거절과 같은 처리 경로라 앱 변경은 필요 없을 것으로 보지만 확인 필요
- 기존 채팅 통합 테스트의 `awaitParticipant` 호출은 이제 즉시 반환. 남겨 둠(무해), 정리는 별도
- 채팅 통합 테스트 afterEach FK 위반 간헐 실패(원인 확정, 미수정)는 이 변경으로 연결 처리가 CONNECTED 앞으로 와 원인 일부가 사라졌을 수 있음. 재발 관측 필요
