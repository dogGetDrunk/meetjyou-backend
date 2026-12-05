# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 같은 신청 시각(`user_party.joined_at`, 마지막 신청 시각)이 응답마다 `requestedAt`, `appliedAt`, `joinedAt` 으로 갈리던 것을 새 키 `appliedAt` 하나로 통일. 앱 전환 동안 옛 키도 같은 값으로 유지
- 멤버 목록과 내 파티 목록의 `joinedAt` 이 이름과 달리 신청 시각이던 문제는 새 키로 바로잡고, 옛 키는 deprecated 표시
- 파티별 대기 목록이 신청 시각 오래된순, 같은 시각은 행 id 순으로 정렬됨(이전에는 순서 미정)
- 가입 요청 푸시의 시각이 새 시계 값이 아니라 그 신청 행의 시각을 씀

## 변경 내용

- 응답 DTO: `PendingJoinRequest`, `ReceivedApplicationItem` 의 `requestedAt` → `appliedAt`(옛 키는 getter로 유지), `PartyMemberResponse`, `GetMyPartyResponse` 의 `joinedAt` → `appliedAt`(옛 키 유지). 옛 키는 Kotlin `@Deprecated` 와 OpenAPI `deprecated = true`. 멤버 목록과 내 파티 목록의 `appliedAt` 에 파티장 행 의미를 KDoc으로
- `PartyService.notifyHostOfJoinRequest`: 푸시 데이터에 `appliedAt` 추가, `requestedAt` 유지, 둘 다 `membership.joinedAt`
- `PartyService.getPendingJoinRequests`: 서비스에서 `PENDING_ORDER`(신청 시각, id 오름차순)로 정렬. 채팅과 멤버 목록도 쓰는 공용 쿼리는 그대로
- `NotificationOutbox.dataJson`: `@Column(length = 4000)`. 운영 칼럼은 `JSON` 이라 무영향, H2 테스트 스키마의 기본 255자 때문에 푸시 데이터가 길어지면 커밋 후 outbox 저장이 조용히 실패하던 것을 막음. 생성자 시그니처가 바뀌어 detekt 기준선의 같은 항목 문자열을 갱신(새 항목 추가 없음)
- `.claude/rules/party.md`: 신청 시각 규칙에 응답 이름, 파티장 행 값, 정렬 위치 추가
- 엔티티 필드, DB 칼럼, `sort=joinedAt`, 마이그레이션: 변경 없음
- 테스트 수(base와 비교, 없으면 0): 추가 4, 고침 1, 합침 0, 삭제 0
  - 추가: `RequestJoinPartyTest` 푸시 시각 케이스, `GetPendingJoinRequestsTest` 정렬 케이스, `ReapplicationTimeIntegrationTest` 푸시 데이터 키 케이스와 수락 뒤 멤버 목록, 내 파티 목록 케이스
  - 고침: `ReapplicationTimeIntegrationTest` 기존 재신청 케이스(앱의 `ObjectMapper` 로 직렬화해 JSON 키 확인, 대기 목록 순서 확인)
  - 옛 동작으로 되돌리면(푸시 `Instant.now()`, 정렬 제거) 새 단위 테스트 2개가 실패함을 실행으로 확인

## 비평 결정

- 1라운드 3건(같은 회사 모델로 실행, 다른 회사 모델 미가용)
  - 푸시 시각과 저장 시각의 1초 미만 차이: 기각-감수(사람 승인). 테스트는 행 시각을 고정된 과거 값으로 둔 단위 테스트로 옮겨 시계와 칼럼 정밀도에 무관하게 함. 운영에서 푸시 값(메모리 원본)과 목록 값(초 단위 반올림 저장)이 1초 미만 다를 수 있음은 감수
  - 수락 시각과 신청 시각 구분 못 하는 테스트: 수용, 수락 시각을 몇 시간 뒤로 두고 확인
  - `result.md` 프론트 안내 요구사항 누락: 수용, REQ-006 추가

## 구현 후 검증

- 1라운드(커밋 `68c4c14`): 1건. 파티장 행 설명이 KDoc이 아니라 `//` 주석 → 수용, 두 곳 수정(`44071fa`)
- 2라운드(커밋 `44071fa`): 1라운드 항목 종결, `No defects found.`
- 실행 실패와 재시도 없음

## gate 근거

- 최종 gate: `20261205T175636Z-f918f36f`, 2026-12-05T17:56:36Z 시작, 155.5초, 커밋 `07448a5c8617de0f25dd998879b94d0a9e131c57`, `./gradlew test build` exit 0(재사용 아님)

## 핵심 결정과 기각한 대안

- 응답 DTO 이름만 통일(사람 결정): 엔티티 필드까지 `appliedAt` 으로 바꾸면 원천이 바로잡히지만 앱이 보내는 정렬 키 `sort=joinedAt` 이 깨지고 에픽 기준이 금지해 기각
- 이름 `appliedAt`(사람 결정): `requestedAt` 은 "요청 시각"으로 넓게 읽혀 기각, `appliedAt` 은 보낸 신청 두 곳이 이미 사용
- 옛 키 병행(사람 결정): 한 번에 교체는 깔끔하지만 머지가 앱 배포를 기다려야 해 기각. 여행지 API 전환 때와 같은 방식
- 대기 목록 오래된순(사람 결정): 알림센터 받은 신청(최신순)과 순서가 반대지만 먼저 신청한 사람부터 검토하는 흐름을 택함
- 정렬은 서비스에서: 공용 쿼리에 `ORDER BY` 를 넣으면 채팅과 멤버 목록 순서도 바뀌어 기각, 대기 목록은 파티 정원 이하라 메모리 정렬로 충분해 전용 쿼리도 만들지 않음
- 푸시 정밀도는 감수(사람 결정): 신청 시각을 초 단위로 잘라 저장하는 안은 엔티티 동작 변경과 같은 초 재신청의 푸시 중복 제거를 낳아 기각

## 프론트 공유 문서에 적을 내용

1. 신청 시각 키는 이제 `appliedAt`: 파티별 대기 목록, 알림센터 받은 신청, 알림센터 보낸 신청, `/users/me/applications`, 파티 멤버 목록, `/users/me/parties`, 가입 요청 푸시 데이터
2. 옛 키(대기 목록, 받은 신청, 푸시 데이터의 `requestedAt`, 멤버 목록과 내 파티 목록의 `joinedAt`)는 당분간 같은 값으로 함께 나가고, 앱이 `appliedAt` 으로 옮긴 뒤 제거 예정. 멤버 목록과 내 파티 목록의 `joinedAt` 은 합류 시각이 아니라 신청 시각이었음
3. 파티장 본인 행(멤버 목록, 내 파티 목록)의 `appliedAt` 은 파티 생성 시각(파티장은 신청하지 않음)
4. 파티별 대기 목록은 신청 시각 오래된순, 같은 시각은 먼저 생긴 행 순
5. 가입 요청 푸시의 `appliedAt` 은 목록의 값과 1초 미만 다를 수 있음(DB가 초 단위로 저장)
6. 실제 합류 시각은 저장하지 않음. 정렬 키 `sort=joinedAt` 은 그대로

## 에픽 기준 결과

- 에픽 `20261206-sprint103-fe-feedback` v1
- G7(이 태스크 전부): 확인됨. 일곱 응답 표면의 `appliedAt` 키와 값, 옛 키 동일 값은 `ReapplicationTimeIntegrationTest` 가 앱의 `ObjectMapper` 직렬화로, 푸시 값 출처는 `RequestJoinPartyTest` 가, 대기 목록 순서는 `GetPendingJoinRequestsTest` 와 통합 테스트가 실행으로 확인. 엔티티 필드, 칼럼, `sort=joinedAt` 은 diff에 변경 없음(통합 테스트의 받은 신청 `joinedAt` 정렬 그대로 통과), 공용 쿼리 무변경

## 남은 후속 작업

- 옛 키(`requestedAt`, `joinedAt`) 제거: 앱이 `appliedAt` 으로 옮긴 뒤 별도 태스크(미등록)
- 가입 신청을 멤버십과 분리한 별도 엔티티 검토: GitHub 이슈 #344(사용자 결정으로 기록만)
- detekt 기준선 `LongParameterList:NotificationOutbox` 항목 문자열 갱신이 "기준선에 추가하지 말 것" 규칙에 맞는지 사람 확인(같은 지적의 시그니처만 바뀜)
- H2 테스트 스키마의 255자 함정이 다른 문자열 칼럼에도 있을 수 있음(이번엔 `data_json` 만 확인)
