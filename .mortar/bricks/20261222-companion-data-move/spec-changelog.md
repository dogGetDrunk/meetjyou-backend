# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-22 | REQ-001 | 외래 키가 없거나 여러 개여도 migration이 도는 방식으로 바꾸고, 이름이 다르거나 없는 스키마의 테스트를 더함 | 비평 C-r1-01 수용 | claude-opus-5-6 |
| 2026-12-22 | REQ-002, REQ-004 | `uuid` 와 `createdAt` 을 고칠 수 있는 칸으로 명시하고 `@CreationTimestamp` 를 뺌. DB에서 다시 읽어 확인 | 비평 C-r1-02 수용 | claude-opus-5-6 |
| 2026-12-22 | REQ-004 | 불변식을 다시 씀: 숨은 동안 `uuid` 와 `postUuid` 칸에 없고 어떤 모집글 경로로도 찾을 수 없음. 업로드 주소의 객체 이름에만 보임 | 비평 C-r1-03 수용 | claude-opus-5-6 |
| 2026-12-22 | REQ-004 | 숨은 모집글 테스트가 볼 화면과 순서를 모두 적음(마감 → 삭제 → 다시 붙이기 → 신청 포함) | 비평 C-r1-04 수용 | claude-opus-5-6 |
| 2026-12-22 | REQ-005 | 기본 정렬도 같은 번역을 거치게 하고 정렬 테스트의 대상을 적음 | 비평 C-r1-05 수용 | claude-opus-5-6 |
| 2026-12-22 | REQ-005 | 실제 질의로 도는 정리 테스트에 숨은 모집글과 `image/party/` 경우를 더함 | 비평 C-r1-06 수용 | claude-opus-5-6 |
| 2026-12-22 | REQ-009 | 기대값이 바뀐 테스트 목록을 base와의 diff에서 만드는 방법을 적음 | 비평 C-r1-07 수용 | claude-opus-5-6 |
| 2026-12-22 | 확정 인터페이스 | 지금 매핑된 제약 이름과 새 제약 이름을 모두 적음 | 비평 C-r1-08 수용 | claude-opus-5-6 |
| 2026-12-22 | REQ-001 | 장소 스키마 테스트 둘의 파티 검사를 모집글과 동행 계획서로 옮기고, migration 테스트가 새 CHECK, 외래 키, 유니크 키를 MySQL에서 확인 | 비평 C-r1-09 수용 | claude-opus-5-6 |
| 2026-12-22 | REQ-001, REQ-003 | 새 migration 테스트(V61에서 최신, 외래 키 이름 변형 포함)와 MySQL 동시 발행 테스트를 만들지 않고, 잠긴 `CompanionMigrationAcceptanceDockerTest` 와 `CompanionConcurrencyAcceptanceDockerTest` 로 확인 | 수용 테스트가 같은 검사를 이미 가짐. 테스트 선택 순서상 있는 테스트가 먼저 | claude-opus-5-6 |
| 2026-12-22 | REQ-005 | HTTP 정렬 순서 테스트는 잠긴 `LegacyPartyValuesAcceptanceTest` 로 확인하고, 옛 필드 이름표 전체를 대조하는 단위 테스트 `LegacyPartySortTest` 만 더함 | 수용 테스트가 네 목록의 순서, 뒤집힌 모집 상태, 400을 확인하지만 이름표의 나머지 필드는 보지 않음 | claude-opus-5-6 |
| 2026-12-22 | REQ-001 | `RegionSchemaDockerTest` 는 V61까지만 올려 옛 `party` 와 `post` 행을 그대로 확인. 새 테이블의 지역과 여행지 칸은 `TourContentRefSchemaDockerTest` 가 확인 | 최신까지 올리면 행이 지워져 V46이 기존 행에 넣은 기본값을 볼 수 없음 | claude-opus-5-6 |
