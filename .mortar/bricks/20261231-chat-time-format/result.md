# 결과

## 결과 요약

- 채팅 메시지의 보낸 시각(`createdAt`)이 지난 메시지 조회와 실시간 메시지 모두 항상 UTC, 소수 초 3자리로 나감. 소수 초가 0이어도 `2026-12-31T01:02:03.000Z`
- 앱 업데이트 없이 지난 메시지의 시각을 읽을 수 있는 모양. 앱 화면에서 직접 확인하지는 않음

## 변경 내용

- `ChatMessageResponse.createdAt` 에 JSON 표기 고정과 API 문서 설명, 예시 추가. DB와 저장되는 시각은 그대로
- 테스트 수(base와 비교): 추가 4, 고침 1, 합침 0, 삭제 0. 잠긴 수용 테스트 0
  - 추가: 자릿수 경계(0, 0.120, 0.789123, 0.999999), 다른 필드와 시각의 표기 유지, 지난 메시지 조회의 시각, API 문서의 형식
  - 고침: `ChatIntegrationTest` 의 실시간 수신 테스트. 본문 확인은 그대로 두고 시각이 3자리인지도 확인
  - 도우미 `ChatTestDataHelper` 에 저장된 메시지의 시각을 옮기는 함수 추가
- 구현 시작 뒤 바뀐 수용 테스트: 없음

## 비평 결정

- 돌리지 않음(S, 선택 사항)

## 구현 후 검증

- 돌리지 않음(S, 선택 사항)

## gate 근거

- 고치기 전(`20261231T104628Z-ef48b270`, 428.6초): 2,774건 중 4건 실패. 새로 넣거나 고친 확인만 실패했고 이유도 예상대로(`...03Z` 와 6자리로 나감, 문서 설명 없음)
- `20261231T105355Z-d7f27d9b`: 테스트 도우미의 생성자 인자 수가 정적 검사 한도를 넘어 실패, 필드 주입으로 고침
- `20261231T105440Z-eb9f4919`: 2,774건 중 2건 실패. API 문서 예시(고침)와 `ChatLimitsAcceptanceTest` AC10(아래 후속 작업)
- 최종(`20261231T110408Z-ba0ef629`, 2026-12-31 20:04 시작, 567.1초, 커밋 `3aa0f198`): 통과. 2,774건, 실패 0, 건너뜀 0

## 핵심 결정과 기각한 대안

- 응답 한 필드에만 표기를 고정. 전역 JSON 설정 변경은 다른 시각 필드의 모양까지 바꿔 기각
- 에이전트 결정: 선택 사항인 비평, 숨긴 수용 테스트, 구현 후 검증은 돌리지 않음(한 필드의 표기만 바꾸는 S 크기)
- 에이전트 결정: API 문서의 예시는 `.789Z`. 문서 생성기가 예시의 `.000` 을 지움

## 미션 기준 결과

- 미션 20261231-chat-time-format-mission v1
- G1 (전체): 확인됨. 지난 메시지 조회(HTTP)와 실시간 수신(STOMP) 통합 테스트가 3자리와 `Z` 를 확인
- G2 (전체): 확인됨. 소수 초 0을 조회 통합 테스트와 응답 단위 테스트가 확인, 고치기 전 코드에서 실패
- G3 (전체): 확인됨. 생성된 `/v3/api-docs` 의 설명과 예시를 테스트가 확인
- G4 (전체): 확인됨. 필드 목록, 공지 수정 시각, 채팅방 목록의 마지막 메시지 시각의 표기 테스트와 전체 테스트 통과
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7
- 확인되지 않은 사례: 없음

## 남은 후속 작업

- 사람에게 넘긴 요청: 0건
- 사람이 확인할 것: 배포 뒤 앱에서 예전 메시지가 있는 방을 열어 시각과 순서 확인
- `ChatLimitsAcceptanceTest` AC10(1초 쉰 뒤 초당 전송 제한)이 한 번 실패하고 같은 테스트가 다른 두 번의 전체 실행에서는 통과. 추정 원인: 먼저 보낸 10건을 받는 동안 느려지면 한도가 다시 차서, 이어 보낸 5건이 거절되지 않음. 이 변경과 무관해 고치지 않음
- 게이트 경고: the tests took 565.8s, 3.6 times the reference of 155.3s (the median of the latest 5 passing runs of these gate commands that started 14 days or more earlier); make them faster (for example, run them in parallel), or accept the new time by adding this to .mortar/project.yaml: gate_reference: seconds: 565.8, gate: [./gradlew, test, build]
- 게이트 경고: existing tests changed outside the acceptance folder: `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/message/ChatMessageResponseTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/support/ChatTestDataHelper.kt` (modified); name each in result.md and tell the human why it changed
