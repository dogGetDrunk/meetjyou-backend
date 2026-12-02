# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 계획서 소유자가 아닌 사람에게 내려가는 계획서와 장소 목록을 파티 일정과 겹치는 날(KST 날짜)로 자르고 일차를 1부터 다시 매김
- 계획서 UUID 경로(`GET /plans/{uuid}`, `/markers`)는 소유자 전용, 소유자가 아닌 사람은 신규 `GET /parties/{partyUuid}/plan` 과 모집글 응답으로만 봄
- 완료된 파티는 현재 계획서 대신 종료 시점 스냅샷을 같은 규칙으로 잘라 보여줌, 이 변경 전 형태의 스냅샷도 읽을 때 자름(마이그레이션 없음)

## 변경 내용

- `plan/PlanPartyWindow` 신설: 계획서와 파티 기간의 교집합, 마커 `date` 의 KST 날짜로 거르고 `dayNum` 재계산, 같은 날 `idx` 순서 유지, 겹치는 날 없으면 `null`
- `PlanService.getPlanByUuid`, `MarkerService` 조회: 소유자가 아니면 `PlanReadAccessDeniedException`(403). `PlanAccessGuard` 와 전용 저장소 메서드 두 개 삭제
- `PartyService.getPartyPlan` + `PartyController` `GET /parties/{partyUuid}/plan`: 소유자 전체, JOINED 파티원 또는 그 파티 모집글이 계획 공개면 잘린 계획서, 그 밖 403, 파티 없음과 계획서 없음과 겹치는 날 없음은 404. 완료된 파티는 스냅샷만 사용(없거나 못 읽으면 404, 현재 계획서로 대체 안 함)
- `PartyService.getPartyByUuid`(관리자 전용) 스냅샷: 소유자 전체, 열람 권한자 잘림, 그 밖 `null`
- `PostService.resolvePlanView`: 단건과 목록의 계획서를 그 모집글 파티 기간으로 자름, 완료된 파티는 스냅샷. 목록은 기존 일괄 마커 조회 한 번과 `party` fetch join 그대로
- `PartyService` 생성자는 그대로(손으로 만드는 테스트 17개 영향 없음), `PlanService` 와 `MarkerService` 생성자에서 가드 제거
- detekt baseline의 `PlanService` 생성자 항목을 바뀐 시그니처로 갱신(위반 수 그대로, 파라미터 10 → 9)
- `.claude/rules/post-plan.md` 의 계획서 읽기 권한 규칙 교체
- 테스트 수(base와 비교, 없으면 0): 추가 33, 고침 2, 합침 2, 삭제 0
  - 추가: `PlanPartyWindowTest` 8, `PartyPlanViewTest` 17, `GetAllPostsPlanResolutionTest` 5, `PlanPartyWindowIntegrationTest` 3
  - 고침: `PlanServiceTest` 소유자 아님 케이스 1(파티원과 공개 모집글도 403), `MarkerServiceTest` 소유자 아님 케이스 1
  - 합침: `PlanServiceTest` 의 공개 모집글 허용, 파티원 허용 케이스 2개를 위 고친 케이스로 합침

## 비평 결정

- 1라운드, 항목 6개(C-r1-01~06) 전부 `수용`
  - C-r1-01 옛 형태 스냅샷은 실제 ObjectMapper와 문자열 리터럴로 검증, C-r1-02 목록 SQL 문 수 고정, C-r1-03 완료된 파티 모집글도 스냅샷("스냅샷으로 통일", 사람 승인), C-r1-04 모집글 삭제된 파티, C-r1-05 스냅샷 없음과 읽기 실패 404, C-r1-06 파티 a 일차 확인
- 2라운드 없음

## 구현 후 검증

- 1라운드: 검증 커밋 `aba46a0` + base merge, 항목 1개 V-r1-01(AT-006이 `GET /posts/author` 만 SQL 문 수를 셈) → `수용`, `GET /posts` 2건과 6건 비교 추가. Follow-up 1줄(삭제된 `PlanAccessGuard` 를 언급하는 주석)도 같은 커밋에서 고침
- 2라운드(종결 확인): V-r1-01 closed, `No defects found.`
- 3라운드(상한): PR CI에서 `compileDockerTestKotlin` 실패(dockerTest 두 곳이 삭제된 가드를 생성자에 넘김) → 생성자 호출만 고친 커밋 `f79b32f` 검증, `No defects found.`
- 검증 실행 실패와 재시도 없음

## gate 근거

- 실행 ID `20261202T111539Z-b707d8c5`, 2026-12-02T11:15:39Z 시작, 테스트 105.8초, 커밋 `82e3b7edca75a934e45cb71cea9c9c7d5f68a6c3`, exit 0 (재사용 아님)
- `./gradlew test build`: 테스트 946개, 실패 0, 오류 0, 스킵 0. detekt, Konsist 포함 `BUILD SUCCESSFUL`
- base `origin/main` `e71e075` 포함 확인
- dockerTest 수정 뒤: 실행 ID `20261202T112249Z-e44a7125`, exit 0, 커밋 `f79b32f54e333d999bcbe9c48a5e346cffa88414`. `20261202T112200Z-4ae55a61`(2026-12-02T11:22:00Z 시작, 3.6초, 같은 커밋, 테스트 통과)의 통과를 재사용. 바뀐 코드가 dockerTest뿐이라 Gradle `test` 는 up-to-date
- gate는 dockerTest를 돌리지 않음: 고친 두 클래스는 로컬 MySQL(Docker)에서 `./gradlew dockerTest --tests PartyAggregateDeadlockDockerTest --tests MarkerReplaceLockDockerTest` 로 5개 통과, 전체는 PR CI가 확인

## 핵심 결정과 기각한 대안

- 구조 A, 파티 경로 신설(사람 결정): 계획서 UUID 경로는 소유자 전용, 소유자가 아닌 사람은 파티 단위로만 접근
  - 기각: 계획서 UUID 경로에 `partyUuid` 쿼리 파라미터를 받아 자르기. 파라미터를 빼면 전체가 나가는 우회로가 남아 G7 "우회 경로 없음"을 못 지킴
- 날짜 판정은 마커 `date` 의 KST 날짜, `dayNum` 은 창 시작일부터 1(사람 결정)
  - 기각: 저장된 `dayNum` 으로 거르기. 계획서 기준 번호라 파티 기간과 비교하려면 계획서 시작일에서 다시 날짜를 계산해야 하고, 장소의 실제 날짜는 `date` 가 가짐
- 스냅샷은 저장 형태 그대로 두고 읽을 때 자름(사람 결정)
  - 기각: 저장 시점에 잘라 저장. 이미 저장된 스냅샷은 마이그레이션이 필요하고, 소유자는 전체를 봐야 해서 원본도 남겨야 함
- 완료된 파티는 스냅샷만, 없으면 404(기능 정의서 파티 종료 정책 해석, 사람 결정)
  - 기각: 스냅샷 없을 때 현재 계획서로 대체. 종료 뒤 소유자가 고친 내용이 파티원에게 새어 나감
- 접근 판정을 `PartyService` 안 private 함수로 둠(`canViewPartyPlan`)
  - 기각: `PlanAccessGuard` 를 파티 기준으로 고쳐 재사용. 계획서 단위 판정 자체가 원인이라 남기면 다시 계획서 UUID로 판정하는 길이 생김, 생성자를 바꾸면 손으로 만드는 테스트 17개 수정

## 남은 후속 작업

- 프론트: 소유자가 아닌 사람의 계획서 조회를 `GET /plans/{uuid}`, `/markers` 에서 `GET /parties/{partyUuid}/plan` 으로 바꿔야 함(이번 배포 후 기존 호출은 403). 모집글 응답의 `plan` 은 이제 잘린 기간과 다시 매긴 `dayNum` 으로 내려감
- 기능 정의서 메모 탭 문구가 12/2 결정과 충돌, `plan-memo-party-notice` 태스크 몫
- 파티 상세(`GET /parties/{uuid}`)는 관리자 전용이라 파티원이 아닌 관리자는 스냅샷 `null`. 관리자 화면이 스냅샷을 보여줘야 하면 별도 결정 필요
- 다음 태스크부터: 생성자를 바꾸면 `src/dockerTest` 도 함께 grep(이번 CI 실패 원인, gate에 dockerTest 컴파일이 없음)
- 검증 2라운드 Follow-up: `GET /posts` SQL 비교는 같은 데이터에서 페이지 크기 2와 6을 비교함. 두 페이지의 모든 행이 계획 공개 모집글이라 REQ-006의 2건과 6건 비교와 같음

## 에픽 기준 결과

- 에픽 `20261202-party-first-withdrawal` v1
- G7, 몫: 전부(단독), 결과: 확인됨
  - 근거: G7 예시(파티 a 11/1~11/3, 파티 b 11/15~11/17, 일차 재계산), 계획서 UUID 경로 403, 소유자 전체는 `PlanPartyWindowIntegrationTest` 가 HTTP로 재현. 장소 목록과 모집글 응답(단건, 목록, SQL 문 수), 파티 경로, 완료 스냅샷(옛 형태 포함)은 `PartyPlanViewTest`, `GetAllPostsPlanResolutionTest`, `PlanPartyWindowIntegrationTest` 가 확인. KST 경계는 `PlanPartyWindowTest`. 모두 위 gate 실행에서 통과
