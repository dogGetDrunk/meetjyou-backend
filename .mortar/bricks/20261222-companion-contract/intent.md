# Intent

> 메인 설계 에이전트가 사람과 대화로 작성. 승인 기록은 `approval.json`(`mortar approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 배경: 미션 `20261222-dongheng` 에서 파티 개념을 없애며 옛 파티 이미지도 폐지함. data-move 브릭(PR #391)이 옛 파티 이미지 경로를 모집글 이미지로 돌렸고, 운영 오브젝트 스토리지의 `image/party/` 객체는 주인이 없어짐
- 지금 동작: 매일 04:30 도는 고아 이미지 정리(`OrphanImageSweepScheduler`)가 `image/party/` 를 훑어 이름 형식이 맞는 객체를 전부 지우도록 data-move가 바꿔 둠. 그 정리 코드의 파티 부분과 `ImageTarget` 의 파티 항목 둘은 이 일 말고는 쓰이지 않음
- 문제: 미션 기준 G10은 객체가 없어지고 그것을 훑는 정리 작업도 없어지기를 요구함. 그런데 미션 브릭은 통합 브랜치에 모였다가 미션이 끝난 뒤 한 번에 운영 배포되므로, 정리 작업이 객체를 지운 것을 미션 안에서 볼 수 없음. 또 이름 형식이 다른 객체(예: `image/party/notes.txt`)는 정리가 건너뜀
- 피해: 확인된 피해는 없음. 남겨 두면 쓰이지 않는 코드와 매일 한 번의 불필요한 목록 조회, 주인 없는 객체가 스토리지에 남음

## 근본 원인과 구조적 선택지

- 근본 원인: 옛 파티 이미지를 지우는 일을 "매일 정리 작업"에 맡겼는데, 그 작업은 배포 뒤에만 돌고 이 브릭의 목표는 바로 그 작업을 없애는 것이라 두 요구가 같은 배포 안에서 부딪힘
- 고른 방향: 지우는 일을 정리 작업에서 떼어 배포 뒤 사람이 접두어로 한 번에 지우고, 정리 작업의 파티 부분은 이 브릭에서 바로 뺌(사람 답, 미션 미정 U4)
- 미션 미정 U4 해소: 미션 미정 U4(정리 코드를 먼저 뺄지, 이 브릭을 배포 뒤로 미룰지) → 정리 코드의 파티 부분을 이 브릭에서 지금 빼고, `image/party/` 객체는 통합 배포 뒤 사람이 한 번에 지움 (사람 답, 2026-12-22 민석 "전자로")

## 목표

### 목표 문장

- 미션 `20261222-dongheng` 3판의 기준 G10을 맡음: 옛 파티 이미지 객체(`image/party/`)가 운영 스토리지에 남지 않고, 그것을 훑는 정리 작업 코드가 없어짐. 옛 경로가 쓰는 옛 파티 uuid(`post.legacy_party_uuid`)는 남김 (요청에서 읽음)

### 성공 장면

- 코드: 매일 정리 작업이 `image/post/` 만 훑고 `image/party/` 는 조회도 삭제도 하지 않음. `ImageTarget` 에 파티 항목이 없으며, 규칙 문서의 이미지 정리 줄이 그에 맞음. 모집글 이미지 정리 동작은 그대로 (요청에서 읽음)
- 운영: 통합 배포 뒤 사람이 OCI에서 `image/party/` 접두어 객체를 한 번에 지우고, 그 접두어 목록이 비어 있음을 확인. 미션 안에서는 확인할 수 없으므로 result에 `확인 대기` 로 남김 (사람 답)

### 위험과 처리 방식

- 운영 스토리지 객체 삭제는 되돌릴 수 없음: 삭제 자체는 미션에서 사람이 동의함(2026-12-22, 민석 "동의"). 이 세션은 운영 스토리지 자격 증명에 접근하지 않으므로 실제 삭제와 확인은 통합 배포 뒤 사람이 함. 배포 전에 지우면 지금 운영 앱의 파티 이미지가 깨지므로 반드시 배포 뒤 (사람 답)
- 배포와 수동 삭제 사이, 또는 수동 삭제를 잊으면 객체가 남음: 정리 작업이 더는 지우지 않으므로 result의 남은 일과 미션 운영 배포 순서(G10 운영 확인)에 수동 삭제를 적어 둠 (요청에서 읽음)
- data-move 브릭의 잠긴 수용 테스트(`LegacyPartyImageAcceptanceTest` 의 "매일 이미지 정리" 케이스)가 정리 작업이 `image/party/` 객체를 지우는 것을 고정함. 파티 부분을 빼면 이 테스트가 깨짐: 수용 테스트 이의로 올리고 tester 판정을 따름 (코드에서 확인한 사실)

### 미정

없음

## 맡은 미션 기준

- 미션 `20261222-dongheng`, v3
- G10: "옛 파티 이미지 객체(image/party/)가 남아 있지 않고, 그것을 훑는 정리 작업이 없어짐. 옛 경로용 옛 파티 uuid는 남음" — 이 브릭의 몫: 전부(코드 부분은 이 브릭에서, 운영 스토리지 부분은 배포 뒤 확인)

## 요청 원문과 다른 점

- 요청의 "옛 테이블과 칸 삭제(#388 포함), 옛 칸 확인 테스트 정리"는 하지 않음: data-move 브릭이 V62에서 이미 지움(요청의 미션 3판 절과 같음). `brick.yaml` 제목도 그 때 이름이 남은 것
- 객체 삭제 방법: 미션 문서는 "매일 정리가 지우고 contract가 확인, 형식이 다른 객체만 따로 지움"이었으나, 정리 코드를 먼저 빼고 배포 뒤 사람이 접두어로 전부 지움(사람 답, U4)

## 확인한 전제

- 전제 1: 운영 코드에서 파티 이미지 이름을 쓰는 곳은 `ImageTarget` 의 파티 항목 둘과 정리 작업 한 줄뿐
  - 명령: `grep -rn "PARTY_ORIGINAL\|PARTY_THUMBNAIL\|image/party" src/main`
  - 결과: `image/ImageTarget.kt` 의 두 항목과 `image/cleanup/OrphanImageSweepScheduler.kt` 의 `SweepOwner` 한 줄뿐. 참
- 전제 2: 정리 작업이 조회하는 접두어는 `owners` 목록에서만 나오므로 파티 항목을 빼면 `image/party/` 는 조회되지 않음
  - 확인: `SweepOwner.prefix` 가 `targets.first().toObjectName(...)` 에서 만들어지고 `sweepAll` 은 `owners` 만 돎(코드 읽기). 참
- 전제 3: 바꿀 테스트가 지금 base에서 통과함(바꾼 뒤 실패가 내 변경 때문임을 가르기 위해)
  - 명령: `./gradlew test --tests "com.dogGetDrunk.meetjyou.image.cleanup.*" --tests "com.dogGetDrunk.meetjyou.acceptance.companion.LegacyPartyImageAcceptanceTest"`
  - 결과: BUILD SUCCESSFUL, `OrphanImageSweepSchedulerTest` 8개, `DeletedImageCleanupIntegrationTest` 6개, `LegacyPartyImageAcceptanceTest` 8개 모두 통과, 건너뜀 0

## 반박 결과

생략

## 포함 범위

- `OrphanImageSweepScheduler`: 파티 부분(`SweepOwner` 한 줄)과 클래스 주석의 파티 설명 제거
- `ImageTarget`: `PARTY_ORIGINAL`, `PARTY_THUMBNAIL` 제거
- 파티 이미지를 표본으로 쓰던 정리 테스트(`OrphanImageSweepSchedulerTest`, `DeletedImageCleanupIntegrationTest` 의 일일 정리 케이스)를 모집글 이미지 표본으로 바꾸고, `image/party/` 를 조회하지 않음을 확인
- data-move의 잠긴 수용 테스트 "매일 이미지 정리" 케이스: 수용 테스트 이의로 올려 tester 판정을 따름
- `.claude/rules/party.md` 의 이미지 정리 줄
- result와 미션 결과에 배포 뒤 사람이 할 일(접두어 일괄 삭제와 빈 목록 확인)

## 제외 범위

- 옛 `/parties` 경로와 옛 파티 uuid 제거(미션 밖) (요청에서 읽음)
- 운영 스토리지 객체를 지우는 일 자체(사람이 배포 뒤 함), 일회성 삭제 코드나 스크립트 추가 (사람 답)
- `OracleObjectStorageServiceTest` 가 접두어 예시로 쓰는 `image/party/` 문자열(목록 조회 함수 자체의 테스트라 파티 이미지와 무관)

## 성공 기준

| 케이스 | 상황과 입력 | 기대 결과 | 검사 | 출처 |
|---|---|---|---|---|
| AC1 | 매일 정리 실행, 스토리지에 `image/party/` 와 `image/post/` 객체가 있음 | `image/post/` 만 조회하고 `image/party/` 는 조회하지도 지우지도 않음 | 테스트 | 사람 말 G10 |
| AC2 | 매일 정리 실행, 행이 없는 모집글 이미지, 공개 모집글과 숨은 모집글 이미지, 형식이 다른 이름이 섞임 | 행이 없는 모집글의 원본과 썸네일만 지우고 나머지는 남김. 삭제 실패와 목록 조회 실패 때 알림 1건, 다음 실행에서 다시 지움(지금 동작 유지) | 테스트 | 문서 .claude/rules/party.md |
| AC3 | 옛 파티 uuid로 옛 파티 이미지 경로 호출 | 지금처럼 모집글 이미지를 읽고 쓰고 지움(옛 파티 uuid 유지) | 테스트 | 사람 말 G10 |
| AC4 | 운영 코드 전체 | 파티 이미지 이름(`image/party/`)과 `ImageTarget` 파티 항목이 없음 | 사람 확인 | 사람 말 G10 |
| AC5 | 통합 배포 뒤 사람이 OCI에서 `image/party/` 접두어 객체를 일괄 삭제 | 그 접두어 목록이 비어 있음. 미션 안에서는 `확인 대기` | 사람 확인 | 사람 답 G10 |

## 작업 크기

S — 정리 작업 한 군데와 enum 항목 둘, 규칙 문서 한 줄

## 출처

- 미션: `20261222-dongheng` v3, 기준 G10
- GitHub 이슈: dogGetDrunk/meetjyou-backend#388
