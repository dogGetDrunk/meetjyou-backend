# Spec

## 요구사항

### REQ-001 발송 결과를 저장 실패 때도 씀

- 요구사항: 푸시를 보낸 뒤 결과 저장이 실패하면, 오류 처리 쪽이 발송 전에 읽은 옛 기록 대신 이번 발송 결과로 재시도를 적음. 지워진 기기 목록은 저장하기 전에 묶음에 모음
- 수용 기준: intent의 AC1, AC2(받은 기기 제외), AC3, AC4(지워진 기기의 토큰 끄기)
- 테스트: 새로 만듦 4건(`NotificationDispatcherRecordFailureTest`). 기존 테스트는 발송 전 오류나 저장이 계속 실패하는 경우만 만들어, 저장만 한 번 실패하고 재시도 기록은 성공하는 상황이 없음

### REQ-002 다른 푸시 동작 유지

- 요구사항: 보내기 전에 난 오류는 앞 시도까지의 기록 그대로 재시도. 결과 저장 실패는 푸시 서비스 장애로 세지 않음
- 수용 기준: AC5, AC6, AC7
- 테스트
  - AC5: 새로 만듦 1건(같은 파일). 내용을 읽지 못하는 기존 테스트는 장애 판정만 보고 앞 시도의 받은 기기 기록은 보지 않음
  - AC6: 기존 `NotificationDispatcherOutageTest` 의 "rows whose result cannot be saved" 그대로
  - AC7: `mortar gate` 의 전체 테스트, 기존 기대값 변경 없음

## 바꿀 파일

- `src/main/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcher.kt` 의 `dispatchRow`

## 확정 인터페이스

- API, DTO, DB 구조, 생성자 변경 없음

## 마일스톤

- 재현 테스트 → 실패 확인 → 수정 → 전체 검사
