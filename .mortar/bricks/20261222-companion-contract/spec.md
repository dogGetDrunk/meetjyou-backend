# Spec

## 요구사항

### REQ-001

- 요구사항: 매일 고아 이미지 정리(`OrphanImageSweepScheduler.sweep`)가 `image/party/` 를 조회하지도 지우지도 않음. `owners` 에서 파티 `SweepOwner` 를 빼고 클래스 KDoc의 파티 설명을 지움
- 수용 기준: intent AC1. 정리 한 번에 `listObjectNames` 가 받는 접두어는 `image/post/` 하나뿐이고, 스토리지에 `image/party/` 객체가 있어도 삭제 호출이 없음
- 수용 테스트 ID: AC1
- 테스트(기존 테스트와 방법):
  - `OrphanImageSweepSchedulerTest` "파티와 모집글 두 접두사만 조회한다" → 고침: 조회 접두어가 `image/post/` 하나뿐임을 확인
  - `DeletedImageCleanupIntegrationTest` AT-004(실제 DB 일일 정리) → 고침: `image/party/` 목록을 넣어도 그 객체는 지우지 않고, 행이 없는 모집글만 지움
  - data-move의 잠긴 수용 테스트 `LegacyPartyImageAcceptanceTest` "매일 이미지 정리" 케이스는 이 요구와 반대 동작을 고정함 → 고치지 않고 `decisions.md` 수용 테스트 이의(X-1)로 tester 판정

### REQ-002

- 요구사항: 모집글 이미지 정리 동작은 그대로(행이 없는 모집글의 원본과 썸네일 삭제, 공개와 숨은 모집글 이미지 유지, 형식이 다른 이름 건너뜀, 페이지마다 존재 확인 쿼리 1회, 삭제 실패와 목록 조회 실패와 존재 확인 실패 때 알림 1건, 다음 실행에서 다시 삭제)
- 수용 기준: intent AC2
- 수용 테스트 ID: AC2
- 테스트(기존 테스트와 방법): `OrphanImageSweepSchedulerTest` 의 나머지 케이스 → 고침. 파티 이미지를 표본으로 쓰던 곳(형식이 다른 이름, 삭제 실패와 재시도, 목록 조회 실패)을 같은 검사를 그대로 둔 채 모집글 이미지 표본으로 바꿈. 검사 수는 줄이지 않음. 파티 접두어 목록을 비워 두던 준비 줄은 쓸모가 없어져 지움

### REQ-003

- 요구사항: `ImageTarget` 에서 `PARTY_ORIGINAL`, `PARTY_THUMBNAIL` 제거. 옛 파티 이미지 경로(옛 파티 uuid로 모집글 이미지를 읽고 쓰고 지움)는 그대로
- 수용 기준: intent AC3, AC4
- 수용 테스트 ID: AC3, AC4
- 테스트(기존 테스트와 방법): AC3은 `LegacyPartyImageAcceptanceTest` 의 나머지 케이스 그대로. AC4는 컴파일과 `grep -rn "PARTY_ORIGINAL\|PARTY_THUMBNAIL\|image/party" src/main` 결과가 비어 있음을 result에 적음(사람 확인)

### REQ-004

- 요구사항: `.claude/rules/party.md` 의 이미지 정리 줄에서 `image/party/` 조회 설명을 지우고 `image/post/` 만 훑는다고 고침. result와 미션 결과에 배포 뒤 사람이 할 일(OCI에서 `image/party/` 접두어 일괄 삭제, 목록이 빈 것 확인)을 적음
- 수용 기준: intent AC5(운영 확인은 `확인 대기`)
- 수용 테스트 ID: AC5
- 테스트: 없음(사람 확인)

## 확정 인터페이스

### API 시그니처·DTO

- 바뀌지 않음. `ImageTarget` 은 내부 enum이라 API에 드러나지 않음(`PostImgService`, `UserImgService`, 정리 작업만 씀)

### DB 스키마

- 바뀌지 않음(migration 없음)
