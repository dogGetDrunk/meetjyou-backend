# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 매일 도는 고아 이미지 정리가 모집글 이미지(`image/post/`)만 훑음. 옛 파티 이미지(`image/party/`)는 조회도 삭제도 하지 않음
- 운영 스토리지의 옛 파티 이미지 객체는 아직 남아 있음. 통합 배포 뒤 사람이 접두어로 한 번에 지움(아래 남은 후속 작업)

## 변경 내용

- `OrphanImageSweepScheduler`: 파티 이미지를 훑던 부분과 그 설명 제거
- `ImageTarget`: 쓰는 곳이 없어진 `PARTY_ORIGINAL`, `PARTY_THUMBNAIL` 제거. `grep -rn "PARTY_ORIGINAL\|PARTY_THUMBNAIL\|image/party" src/main` 결과 없음
- `.claude/rules/party.md`: 이미지 정리 줄에서 `image/party/` 설명 제거(이 세션은 쓸 수 없는 경로라 사람이 `mortar lock-write` 로 반영)
- 테스트 수(base와 비교, 없으면 0): 추가 16, 고침 7, 합침 0, 삭제 0
  - 추가 16은 전부 테스터가 쓴 `PartyImageRetirementAcceptanceTest`
  - 고침 7: `OrphanImageSweepSchedulerTest` 의 6개 중 5개는 표본을 파티 이미지에서 모집글 이미지로 바꾸거나 파티 접두어 준비 줄을 지움(검사는 유지), 1개는 조회 접두어 기대값을 모집글 하나로 바꿈. `DeletedImageCleanupIntegrationTest` 의 일일 정리 1개는 옛 파티 파일이 남는다로 바꿈
  - 이 밖에 테스터가 이의 판정에 따라 data-move 브릭의 수용 테스트 1개의 기대값을 바꿈
- 잠긴 수용 테스트: 새 파일 16개, 고친 파일 `LegacyPartyImageAcceptanceTest` 8개(그중 1개만 변경)
- 구현 시작 뒤 바뀐 수용 테스트: 없음

## 비평 결정

- 생략. S 크기이고 바뀌는 운영 코드가 작음

## 구현 후 검증

- 생략. S 크기라 선택 사항
- 테스터 실행 4회, 앞의 3회 실패: 1회는 보고서 절 이름 형식 오류, 2회는 이의 행의 테스트 칸에 경로 말고 케이스 이름까지 적은 탓(행을 고침), 3회는 종료 코드 1에 로그가 비어 원인 확인 못 함. 4회에서 `test-defect` 판정

## 미션 기준 결과

- 미션 `20261222-dongheng`, v3

| 기준 | 이 브릭의 몫 | 결과 | 근거 |
|---|---|---|---|
| G10 코드 부분 | 옛 파티 이미지를 훑는 정리 작업 제거, 옛 파티 uuid 유지 | 확인됨 | `PartyImageRetirementAcceptanceTest` 의 정리 케이스와 옛 파티 경로 케이스 통과, 위 grep 결과 없음 |
| G10 운영 부분 | 운영 스토리지에 `image/party/` 객체가 없음 | 확인 대기 | 통합 배포 뒤 사람이 지우고 목록이 빈 것을 확인해야 함 |

## gate 근거

- 구현 전(빨간불 확인): `20261222T080421Z-74e37f9c`, 152초. 1389개 중 4개 실패, 전부 옛 파티 이미지를 건드리지 않는다는 수용 테스트
- 구현 후 1차: `20261222T080818Z-ea06feb4`, 160초. 1389개 중 2개 실패(`NoticeBroadcastApiIntegrationTest`, HTTP 응답 코드 불일치)
- 구현 후 2차: `20261222T081207Z-b78cbf63`, 171초. 1389개 전부 통과, 건너뜀 0. 1차와 같은 코드
- 최종(규칙 문서 반영 뒤, 커밋 `3280c52`): `20261222T083349Z-3ef22bde`, 6초, 통과. 바뀐 것이 `.claude/rules/party.md` 한 줄뿐이라 Gradle이 테스트를 다시 돌리지 않고 2차 결과를 씀(UP-TO-DATE). 문서를 읽는 `LineReferenceConventionTest` 만 따로 강제 실행해 통과 확인

## 핵심 결정과 기각한 대안

- 정리 코드를 지금 빼고 객체는 배포 뒤 사람이 한 번에 지움(민석 결정, "전자로"). 이유: 정리 작업은 이름 형식이 다른 객체를 건너뛰어 사람이 지우는 단계가 어차피 필요하고, 접두어 삭제 한 번이면 그것까지 지워짐
  - 기각: 이 브릭을 배포와 정리 확인 뒤로 미룸. 브릭이 배포까지 열려 있어야 하고 PR이 통합 브랜치가 아닌 main으로 가야 하는데, 사람이 지우는 단계는 그대로 남음
- 에이전트 결정: spec 비평 생략. S 크기이고 바뀌는 운영 코드가 정리 작업 한 줄과 enum 항목 둘이라 비평으로 얻을 것이 적음
- 에이전트 결정: 구현 후 검증 생략. 같은 이유이고, 바뀐 동작은 테스터가 따로 쓴 수용 테스트가 확인함

## 남은 후속 작업

- **통합 배포 뒤 사람이 할 일**: OCI에서 `image/party/` 접두어 객체를 한 번에 지우고 그 접두어 목록이 비었는지 확인(G10 운영 부분). 되돌릴 수 없음. 배포 전에 지우면 지금 운영 앱의 파티 이미지가 깨짐
- 잊으면 객체가 계속 남음. 이제 정리 작업이 지우지 않음
- `NoticeBroadcastApiIntegrationTest` 의 1회 실패 원인 미확정. 같은 코드의 재실행과 단독 실행은 통과. 로컬 포트 충돌(2026-12-11 확인 사례)과 증상이 비슷하나 이번에 대조하지는 못함
- 게이트 경고: existing tests changed outside the acceptance folder: `src/test/java/com/dogGetDrunk/meetjyou/image/cleanup/DeletedImageCleanupIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/image/cleanup/OrphanImageSweepSchedulerTest.kt` (modified). 이유: 없앤 `ImageTarget` 파티 항목을 쓰고 있었고, 정리 작업이 파티 이미지를 지운다는 옛 동작을 기대했음
