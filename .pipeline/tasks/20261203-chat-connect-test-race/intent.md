# Intent

> 메인 설계 에이전트가 사람과 대화로 작성. 작성을 마치면 첫 줄의 template 표시 삭제.
> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 채팅 통합 테스트가 CI에서 가끔 실패(11/10 main, 12/2 PR #312 2회, 12/3 main `81046dc`)
- 대상: `ChatStompFrameGuardIntegrationTest` AT-005-2, `ChatAccessRevocationIntegrationTest`
- 증상: afterEach `ChatTestDataHelper.cleanup()` 의 `chat_room` 삭제가 FK 위반(뒤늦게 들어온 `chat_participant` 행)

## 근본 원인과 구조적 선택지

- 근본 원인: 테스트가 "CONNECTED 수신 = 서버 연결 처리 완료"로 가정. 실제로는 Spring 6.2.1 `StompSubProtocolHandler` 가 CONNECT를 inbound 채널(비동기)로 넘긴 뒤 같은 WebSocket 스레드에서 `SessionConnectEvent` 를 발행하므로, `WebSocketEventListener.handleConnect` 의 `enterRoom`(참가자 INSERT)이 CONNECTED 도착보다 늦을 수 있음. CONNECTED 뒤 다른 프레임의 응답을 기다리지 않고 끝나는 테스트만 정리와 경합
- S 크기: 선택지 비교 생략. 요청에 적힌 방향(테스트가 참가자 등록까지 확인한 뒤 정리, 운영 코드 그대로)을 따름

## 의도

- 테스트의 "연결됨" 판단을 서버의 참가자 등록 완료까지로 맞춰, 정리가 연결 후처리와 경합하지 않게 함
- 운영 코드(`src/main`)는 바꾸지 않음

## 포함 범위

- `ChatTestDataHelper` 에 참가자 등록을 기다리는 테스트 헬퍼 추가(제한 시간 안에 `chat_participant` 행이 보일 때까지 확인, 시간 초과 시 실패)
- `ChatStompFrameGuardIntegrationTest`: CONNECTED만 기다리고 끝나는 연결 경로(AT-005-2와 공용 연결 헬퍼)가 위 헬퍼로 등록 완료까지 기다리게 수정
- `ChatAccessRevocationIntegrationTest`: 연결 헬퍼(`connect`, `connectRaw`)가 등록 완료까지 기다리게 수정
- 리스너 지연을 넣은 재현 조건(커밋하지 않는 로컬 실험)에서 수정 전 실패와 수정 후 통과를 확인하고 `result.md` 에 기록

## 제외 범위

- 운영 코드 변경(리스너를 `SessionConnectedEvent` 로 옮기기 등): 운영 문제 관측 없음
- 정리 전 고정 sleep
- 다른 채팅 테스트(`ChatIntegrationTest`, `ChatBroadcastAfterCommitIntegrationTest`, `ChatPushRecipientIntegrationTest`): 연결 뒤 다른 프레임의 응답(브로드캐스트, 오류 큐, 오류 프레임)을 기다리고 끝나거나 연결 자체가 거절되는 경로라 같은 경합 경로가 아님. 같은 세션의 다음 프레임은 리스너가 끝난 뒤 처리된다는 전제(아래 성공 기준 3에서 확인)
- `cleanup()` 재시도나 FK 위반 무시로 정리를 관대하게 만들기: 경합을 기다리지 않고 덮는 방식이라 요청 방향과 다름

## 성공 기준

1. 리스너 `enterRoom` 앞에 0.3초 지연, `cleanup()` 앞에 0.5초 지연을 넣은 로컬 실험에서 두 대상 클래스가 수정 전 실패(FK 위반), 수정 후 통과. 실험 코드는 커밋하지 않고 명령과 결과를 `result.md` 에 기록
2. 지연 없는 상태에서 `./gradlew test` 전체 통과(gate)
3. 같은 지연 실험에서 `ChatIntegrationTest` 도 통과해, 제외 범위의 "다음 프레임 응답 = 리스너 완료" 전제를 확인. 실패하면 범위 변경으로 사람에게 다시 물음
4. `src/main` 변경 없음

## 요청 원문과 다른 점

- 없음. 요청의 대상 두 클래스 안에서 AT-005-2 하나가 아니라 같은 경합에 노출된 연결 헬퍼 전부를 고침(요청의 "테스트가 연결 성공 뒤 참가자 등록까지 끝난 것을 확인하고 정리" 범위 안)

## 작업 크기

S — 테스트 코드 3개 파일, 운영 코드 변경 없음

## 출처

- 노션 태스크: https://app.notion.com/p/42b56d9a97d981c592a3d75b5480fd80 (작업 266)
- GitHub 이슈: 없음
