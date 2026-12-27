# 결과

## 결과 요약

- 채팅방 목록 응답만으로 앱이 진행 중 일정과 지난 일정을 나누고 모집글 제목과 여행 기간을 보여 줄 수 있음
- 보낸 신청 1건만 읽음 처리할 수 있고, 나머지 안내와 다른 사람의 신청은 그대로 남음
- 글자 수 제한은 엔티티의 상수 하나를 요청 DTO와 엔티티가 함께 씀. 제한 값은 그대로

## 변경 내용

- 채팅방 목록: 응답에 `title`, `status`, `itinStart`, `itinFinish` 추가. 이미 함께 읽는 모집글에서 꺼내 새 쿼리 없음
- `POST /notification-center/sent-applications/{postUuid}/read` 추가: 보낸 신청 목록과 같은 조건으로 로그인한 사용자의 신청만 찾음. 없으면 404 `SENT_APPLICATION_NOT_FOUND`
- 글자 수 상수: 계획서, 마커, 모집글, 신청 메모. 모집글 제목은 입력 20자와 DB 칸 50자를 이름이 다른 상수로 나눔
- `docs/spec/feature-gap.md`: 채팅방 목록과 보낸 신청 읽음은 완료로, 받은 신청 건별 읽음은 기획 확인 대기, 재신청 제한은 팀 결정 대기로 고침
- migration 없음, 없앤 응답 필드 없음
- 테스트 수(base와 비교): 추가 50(수용 47, 단위와 통합 3), 고침 7(잠긴 테스트 1 포함), 합침 0, 삭제 0. 코드에 적힌 테스트 블록 기준이고, 반복문으로 늘어나는 실행 수는 세지 않음
- 잠긴 수용 테스트: 새로 47. 구현 시작 뒤 바뀐 수용 테스트: 없음(이전 브릭의 `CompletedWriteRouteAcceptanceTest` 는 구현 전 2라운드에서 테스터가 고침)

## 비평 결정

- 4건 모두 수용: 규칙 문서의 상수 이름 갱신, 완료된 동행에서도 1건 읽음 허용 명시, MySQL 칸 너비 비교를 CI에서 확인, 닫을 이슈와 열어 둘 이슈를 PR 단계에 명시
- 비평, 테스트 작성, 검증이 모두 구현과 같은 모델(Claude Opus 5.6)로 배정됨

## 구현 후 검증

- 1라운드, 커밋 `4c6ac06`: No defects found.
- 2라운드, 커밋 `2f5657f`(사람이 적용한 규칙 문서 두 개 포함): No defects found.

## 미션 기준 결과

- 미션 20261227-sprint106-server-mission v1
- G1 (전체): 확인됨. 수용 테스트 `ChatRoomListAcceptanceTest`(AC1~AC5)가 응답 값, 옛 필드와 정렬, 방 수와 무관한 쿼리 수를 확인
- G2 (전체): 확인됨. `SentApplicationReadAcceptanceTest`(AC6~AC14, AC20, AC21)와 완료된 동행의 `CompletedPartyWriteIntegrationTest`
- G3 (전체): 확인됨. `TextLimitAcceptanceTest`(AC15~AC17), `TextLimitSourceAcceptanceTest`(AC18), 선언된 칸 너비는 `TextColumnWidthAcceptanceTest`(AC19의 뒤쪽 절반)
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16, AC17, AC18, AC20, AC21
- 확인되지 않은 사례: AC19 (MySQL과 비교하는 `EntityColumnWidthDockerTest` 는 Docker가 필요해 PR의 CI에서 실행. 머지 전에 확인하고 결과를 PR 댓글에 남김)

## gate 근거

- 수용 검사 `20261227T125401Z-fabfdb24`: 통과, 675.7초. 전체 테스트를 실제로 실행한 기록
- gate `20261227T130531Z-f0feb5be`, 커밋 `4c6ac06`: 테스트와 빌드 통과, 15.1초. `:test` 는 Gradle 빌드 캐시에서 가져온 결과(`FROM-CACHE`)
- 최종 gate `20261227T131439Z-19c906fb`, 커밋 `2b9050f`: 통과, 9.9초. 그 뒤 코드 변경이 없어 Gradle이 테스트를 다시 실행하지 않음(`:test UP-TO-DATE`)
- 구현 전 확인: 수용 케이스 21개가 빈 뼈대에서 모두 실패. 종료 코드로만 판정해 케이스별 실패 이유는 확인되지 않음

## 핵심 결정과 기각한 대안

- 에이전트 결정: 읽을 신청이 없으면 새 오류 코드 하나로 답함. `POST_NOT_FOUND` 는 모집글이 있을 때 틀린 안내이고, 경우를 나누면 다른 사람의 신청 여부가 드러남
- 에이전트 결정: 글자 수 상수는 엔티티에 두고 `Post.NAME_MAX_LENGTH` 는 `TITLE_MAX_LENGTH` 로 이름을 바꿈. 옛 파티 이름도 모집글 제목 칸에 저장됨
- 기각: 서버가 "지난 일정"을 계산해 주기, 신청 번호로 1건 가리키기, 모집글 제목 칸을 20자로 줄이기

## 남은 후속 작업

- 취소 뒤 재신청 제한(#406): 팀이 기간을 정한 뒤 진행
- 받은 신청의 건별 읽음: 기획이 읽음의 기준을 정한 뒤 진행
- 아직 모집글을 쓰지 않은 옛 방식의 동행은 전체 읽음으로만 지울 수 있음(승인된 위험, 옛 `/parties` 와 함께 사라짐)
- gate 경고, 수용 폴더 밖에서 고친 기존 테스트: `ChatUnreadAggregationTest`(가짜 모집글에 새로 읽는 값을 채우고 확인 추가), `ErrorCodeStatusTest`(새 코드 행), `CompletedPartyWriteIntegrationTest`(새 경로 분류와 완료 동행의 1건 읽음), `CreatePartyRequestValidationTest`(상수 이름), `NotificationCenterServiceTest`(1건 읽음 두 경우)
- 엔진 요청으로 사람에게 넘긴 일: 0건
- 규칙 문서 적용을 매번 사람이 해야 하는 문제: damiannlee/mortar#253 으로 등록
