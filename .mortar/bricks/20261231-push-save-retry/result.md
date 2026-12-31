# 결과

## 결과 요약

- 푸시를 보낸 뒤 결과를 DB에 저장하는 일이 실패해도, 이미 받은 기기에 같은 푸시를 다시 보내지 않음
- 앱이 지워진 기기의 토큰은 결과 저장과 재시도 기록이 모두 실패해도 꺼짐

## 변경 내용

- 대기 중인 푸시를 한 건씩 보내는 함수(`NotificationDispatcher.dispatchRow`)가 발송 결과를 오류 처리에서도 쓰게 함. 재시도 기록에 이번에 받은 기기를 넣고, 지워진 기기 목록은 저장 전에 모음
- DB 구조, API, 설정, 재시도 횟수와 간격은 그대로
- 테스트 수(base와 비교): 추가 5, 고침 0, 합침 0, 삭제 0. 잠긴 수용 테스트 0
- 구현 시작 뒤 바뀐 수용 테스트: 없음
- 규칙 문서 변경 요청 등 사람에게 넘긴 일: 0건

## 비평 결정

- 생략(S 크기라 선택)

## 구현 후 검증

- 생략(S 크기라 선택). 바뀐 코드와 AC1~AC7을 직접 대조함

## gate 근거

- 실행 `20261231T075953Z-6d88a22a`, 2026-12-31 16:59~17:06(KST), 410.1초, 커밋 `a7c99786`, 통과(exit 0). 전체 테스트 2,817개, 실패 0, 건너뜀 0
- 고치기 전 코드에서 새 테스트를 먼저 돌려 재현 4건의 실패를 확인(받은 기기가 기록에서 빠짐 3건, 토큰 끄기 호출 없음 1건). 나머지 1건은 유지되는 동작을 확인하는 테스트라 수정 전에도 통과

## 핵심 결정과 기각한 대안

- 의도에 정한 방향 그대로 구현, 새로 내린 설계 결정 없음

## 미션 기준 결과

- 미션 20261231-push-save-retry-mission v1
- G1 (전부): 확인됨. 기기 1대, 3대 상황에서 다음 시도까지 돌려 받은 기기에는 0회, 실패한 기기에만 다시 보냄을 테스트로 확인
- G2 (전부): 확인됨. 재시도 기록이 성공할 때와 실패할 때 모두 지워진 기기의 토큰만 꺼짐을 테스트로 확인
- G3 (전부): 확인됨. 재현 테스트가 있고, 기존 테스트의 기대값 변경 없이 전체 통과
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7
- 확인되지 않은 사례: 없음

## 남은 후속 작업

- 재시도 기록까지 실패하거나 발송 직후 서버가 죽으면 같은 푸시가 다시 갈 수 있음(이슈에서 제외한 범위)
- gate 경고(기존 테스트 파일 변경): `src/test/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcherRecordFailureTest.kt` (modified). 테스트 5개와 보조 함수를 더했고 기존 테스트 3개의 검사는 그대로
- gate 경고(느린 테스트), 원문:

```
warning: the tests took 408.9s, 2.6 times the reference of 155.3s (the median of the latest 5 passing runs of these gate commands that started 14 days or more earlier); make them faster (for example, run them in parallel), or accept the new time by adding this to .mortar/project.yaml:
gate_reference:
  seconds: 408.9
  gate:
  - [./gradlew, test, build]
```
