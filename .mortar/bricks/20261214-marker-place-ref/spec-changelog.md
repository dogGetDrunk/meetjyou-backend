# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-14 | REQ-002, REQ-003 | 쓰기와 위임, 종료의 쿼리 측정을 "문 수 차이 = 마커 행 쓰기 수 차이"로, SC9 시험 데이터를 마커마다 다른 가게와 계획서 2개로 | 비평 C-r1-01, C-r1-02 수용 | claude-opus-5-5 |
| 2026-12-14 | REQ-003 | 엔티티 그래프 조회와 잠금 쿼리의 관계 명시 | 비평 C-r1-04 기각-오판의 근거 기록 | claude-opus-5-5 |
| 2026-12-14 | REQ-004a | `party.plan_snapshot` 을 MEDIUMTEXT로 넓히는 V59와 200개 마커 종료 dockerTest 추가 | 비평 C-r1-03 수용, 사람 결정(민석 "그렇게 진행해") | claude-opus-5-5 |
| 2026-12-14 | REQ-007 | ADR-0004 테이블 목록 등 바꿀 문장 체크리스트 | 비평 C-r1-06 수용 | claude-opus-5-5 |
| 2026-12-14 | REQ-008 | 알림 3건(iOS 이슈 1, 노션 안건 2) 요구사항 추가 | 비평 C-r1-05 수용 | claude-opus-5-5 |
| 2026-12-14 | REQ-002 | 새 `MarkerPlaceResolver` 대신 `TravelDestinationResolver.resolveRefs` + `MarkerFactory`(object) | `PlanService` 생성자에 의존성을 더하면 detekt baseline의 `LongParameterList` 항목 서명이 바뀌어 새 위반이 됨(baseline 추가 금지). 검증 규칙이 이미 `TravelDestinationResolver` 안에 있어 상수 공유도 필요 없음 | claude-opus-5-5 |
| 2026-12-14 | REQ-006 | 고칠 테스트에 `PlanPartyWindowIntegrationTest` 의 목록 SQL 문 수 테스트 추가(목록 마커 단언을 "잘린 기간 + 빈 마커"로) | 목록에서 마커를 빼면 기존 단언이 깨짐. 문 수 비교는 그대로 유지 | claude-opus-5-5 |
| 2026-12-14 | REQ-003 | 엔티티 그래프는 쿼리 1개를 줄이는 장치이고, N+1 방지는 `default_batch_fetch_size: 100` 도 함께 함을 명시 | 그래프를 빼는 변형으로 시험하니 SC9 문 수 테스트가 통과(가게가 IN 쿼리 하나로 묶임). SC9 기준(마커 수에 따라 늘지 않음)은 그대로 증명됨 | claude-opus-5-5 |
| 2026-12-14 | REQ-003, REQ-006 | 새 통합 테스트가 `advanced-info` 경로를 위해 가입 필수 선호도(성별, 나이, 성격)를 찾거나 만들어 붙임 | 그 경로는 필수 선호도가 없으면 404(깨진 데이터 취급) | claude-opus-5-5 |
| 2026-12-14 | REQ-001, REQ-003 | `Marker.placeRef`, `tourContentId` 를 생성자 인자가 아닌 본문 속성(`protected set`, `pointAt(place, tourContentId)`)으로. 마커 읽기 메서드의 `@EntityGraph` 를 빼고 전역 배치 페치에 맡김 | gate의 detekt가 실패: 두 변경 모두 baseline에 얼린 항목(`Marker` 생성자 `LongParameterList`, 밑줄 메서드 이름 `FunctionNaming`)의 서명을 바꿔 새 위반이 됨(baseline 추가 금지). 이름을 바꾸면 호출 29곳(15개 파일)이 바뀌어 기각. 그래프 없이도 SC9 문 수 테스트가 통과함을 앞선 변형 시험으로 확인, 비용은 가게 100개당 쿼리 1개 | claude-opus-5-5 |
| 2026-12-14 | REQ-004, REQ-005 | 엔티티 그래프를 전제로 쓴 문장을 배치 페치 기준으로, 사본 마커의 장소 설정을 `pointAt` 기준으로 고침. 위임 코드는 spec대로 `placeRepository::getReferenceById` 로 되돌림 | 구현 후 검증 V-r1-01: 위임 코드가 기록 없이 spec과 다른 방식(읽은 마커에서 만든 맵)을 씀. 같은 종류(spec 문장과 코드가 기록 없이 어긋남)를 전부 찾아 REQ-004, REQ-005의 낡은 문장도 함께 정리 | claude-opus-5-5 |
