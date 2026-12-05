# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 거절 후 재신청한 신청이 처음 신청 시각으로 보이고 정렬되던 문제 수정: 신청 상태로 들어갈 때 신청 시각을 갱신해 신청 목록 네 곳(파티장 대기 목록, 알림센터 받은 신청과 그 정렬, 보낸 신청, 내 신청)이 모두 재신청 시각을 보여줌
- 여행지 검색에서 지역 필터를 걸면 그 지역 후보가 다른 지역 후보에 밀려 빠지던 문제 수정: 필터를 먼저 걸고 10개로 자름
- 내 파티 목록의 채팅방 누락(#231)은 코드 변경 없이 종결(아래 근거)

## 변경 내용

- `UserParty.joinedAt`: `@CreationTimestamp val` → `var`(외부 쓰기 막음), `pending()` 이 `statusChangedAt` 과 같은 시각으로 갱신. 마이그레이션 없음(`joined_at` 은 원래 갱신 가능한 칼럼)
- `RegionCatalog.search` 에 허용 코드 집합 인자 추가, `PlaceSearchService` 가 자른 뒤 거르던 필터를 그 인자로 옮김
- `.claude/rules/party.md`: `pending()` 이 신청 시각도 옮긴다는 규칙 한 줄 추가
- API와 DTO 형태 변경 없음. `requestedAt`, `appliedAt`, 파티원 `joinedAt` 값의 의미가 "처음 신청 시각" → "마지막 신청 시각"
- 테스트 수(base와 비교, 없으면 0): 추가 4, 고침 1, 합침 0, 삭제 0
  - 추가: `RequestJoinPartyTest` "거절된 지 24시간이 지난 신청자가 다시 신청하면", `ReapplicationTimeIntegrationTest` 1개, `PlaceSearchRegionFilterTest` 2개
  - 고침: `RequestJoinPartyTest` "이미 PENDING 상태인 신청을 다시 제출하면" 에 신청 시각 불변 확인 추가
  - 수정 전 코드로 되돌려 돌리면 새 테스트 3개(재신청 단위, 재신청 통합, 지역 필터)가 실패하고 나머지는 통과함을 확인(동작 유지 확인용인 PENDING 재전송과 필터 없는 검색은 수정 전에도 통과가 맞음)

## 채팅방 누락 종결 근거

- 파티 생성이 같은 트랜잭션에서 채팅방을 만듦(`PartyInfoService.createParty`)
- 파티 삭제와 일괄 삭제가 채팅방을 함께 지움(`PartyService.deleteParty`, `PartyBulkDeleter`)
- 옛 누락분(2026-05-18 이전 파티)은 `V29__backfill_missing_chat_rooms.sql` 이 채움
- 지금 404 예외는 500 대신 깨진 데이터를 드러내려고 넣은 것(커밋 cbc43e0, `GetMyPartiesTest`). 건너뛰기나 `roomUuid` null은 깨진 데이터를 숨기거나 앱 응답 계약을 바꾸므로 기각(사람 결정)

## 비평 결정

- S 태스크라 spec 비평 생략

## 구현 후 검증

- S 태스크라 구현 후 검증 생략

## gate 근거

- 최종: run `20261205T050404Z-d9b6a1a3`, 2026-12-05 05:04:04Z 시작, 10.7초, 커밋 14093e8, exit 0. 앞 run 뒤로 바뀐 건 `.claude/rules/party.md` 문서뿐이라 Gradle이 테스트를 최신 상태로 보고 결과를 재사용(엔진 재사용 아님, 엔진은 코드 차이로 새로 실행)
- 구현 커밋 기준 통과: run `20261205T045742Z-cc832226`, 2026-12-05 04:57:42Z 시작, 332.7초, 커밋 54e1982, exit 0
- 그 직전 run `20261205T045714Z-5bba4ca4` 는 detekt 줄 길이(테스트 한 줄)로 실패 후 고침

## 핵심 결정과 기각한 대안

- 재신청 시각은 읽는 쪽 네 곳을 고치지 않고 원인 자리(신청 행 재사용 + 생성 시각만 기록)에서 고침
  - 기각: 파티장 쪽 대기 목록만 `statusChangedAt` 기준으로 바꾸기(신청자 쪽 `appliedAt` 은 계속 틀림)
  - 기각: 신청 시각 칼럼 신설(머지가 곧 운영 DB 변경, 결과는 갱신 안과 같음)
  - 감수한 변화: 거절 후 재신청해 승인된 파티원의 `joinedAt` 과 파티원 목록 순서도 재신청 시각 기준(처음 거절된 신청보다 의미상 맞음)
- 지역 후보 필터는 `RegionCatalog.search` 안에서 자르기 전에 적용(호출부에서 limit을 키우는 안은 필터 지역이 크면 여전히 빠질 수 있어 기각)

## 남은 후속 작업

- 이슈 #304의 "재신청 시각", "지역 검색" 항목과 #231의 `getMyParties` 항목 체크 표시(머지 후 사람)
- 앱 쪽 확인: 받은 신청, 보낸 신청 화면의 신청 시각이 재신청 시각으로 바뀜(필드는 그대로)
- gate가 남긴 경고 그대로: `warning: the tests took 330.5s, 3.5 times the reference of 95.2s (the median of the first 5 passing runs of these gate commands); make them faster (for example, run them in parallel), or accept the new time by adding this to .pipeline/project.yaml: gate_reference: seconds: 330.5`
