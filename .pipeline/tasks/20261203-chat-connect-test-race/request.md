# 노션 작업 266: 채팅 통합 테스트가 CI에서 가끔 실패하는 문제 (연결 처리와 테스트 정리의 경합)

사용자 요청(2026-12-03): "새로 확인한 것들 중에 수정이 필요한 사안은 보드 태스크로 만들어줘. 50자를 넘는 가게는 없다고 봐도 무방하니 추후에 이슈가 발생하면 그때 수정하는 걸로 하자. 병렬 작업 준비해줘" — 노션 스프린트 보드의 아래 작업을 병렬 레인으로 진행
- 노션: https://app.notion.com/p/42b56d9a97d981c592a3d75b5480fd80

## 노션 작업 내용
- 실패 기록: 11/10 main, 12/2 PR(#312) 2회, 12/3 main(81046dc)
- 대상: ChatStompFrameGuardIntegrationTest AT-005-2, ChatAccessRevocationIntegrationTest
- 원인(12/3 실험으로 확정): Spring 6.2.1 StompSubProtocolHandler가 CONNECT를 inbound 채널로 보낸 뒤 SessionConnectEvent를 발행 → CONNECTED가 WebSocketEventListener.handleConnect의 enterRoom보다 먼저 클라이언트에 도달 → CONNECTED만 기다리고 끝나는 테스트의 afterEach ChatTestDataHelper.cleanup()이 참가자를 지운 뒤 리스너가 chat_participant를 넣어 chat_room 삭제가 FK 위반. 리스너 0.3초 지연 + 정리 중 0.5초 지연으로 2회 연속 재현
- TODO: 테스트가 연결 성공 뒤 참가자 등록까지 끝난 것을 확인하고 정리하도록 수정(운영 코드는 그대로), 지연을 넣은 재현 조건에서도 통과 확인
- 기각: 정리 전 고정 sleep, 운영 코드에서 리스너를 SessionConnectedEvent로 옮기기(운영 문제 관측 없음)

## Agreed before launch
- 레인 1의 첫 작업. 후속: 20261203-deploy-env-secrets(파일 겹침 없음, main CI 안정화를 먼저 하려는 순서)
