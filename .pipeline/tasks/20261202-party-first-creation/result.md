# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 파티를 정원, 일정, 지역, 계획서의 유일한 원본으로 바꿈. 모집글 없이 `POST /parties` 로 파티(파티장 멤버십 `joined = 1`, 채팅방 포함)를 만들고, 모집글은 이미 있는 파티에 현재 파티장만 붙임(파티당 1개, DB unique)
- 모집글의 모든 쓰기 권한(수정, 삭제, 모집 상태, 이미지 업로드와 삭제)과 응답의 대표자(`author`, `authorUuid`)를 `post.author` 대신 "현재 파티장"(`UserParty.isCurrentHost`: HOST + JOINED) 하나로 판정
- 파티 값은 `PUT /parties/{uuid}`(`PartyInfoService.updatePartyInfo`)만 바꿈. 모집글 수정은 제목, 내용, 즉시 여부, 동행 조건, 계획서 공개 여부만
- `Post` 의 중복 칸 7개를 V51 한 `ALTER` 로 삭제하고 `uk_post_party` 추가
- 테스트: `./gradlew test` 998개 통과(실패 0, 건너뜀 0), `./gradlew dockerTest` 184개 통과(검증 수정 뒤 바뀐 `UniqueConstraintConflictsDockerTest` 는 따로 재실행 통과), `./gradlew build` 통과(detekt baseline 항목 수 329 그대로)

## 변경 내용

- 테스트 수(base와 비교, 없으면 0): 추가 6, 고침 49, 합침 0, 삭제 0
  - 추가(파일): `CreatePartyTest`, `CreatePartyIdempotencyTest`, `CreatePartyIntegrationTest`, `CreatePostOnPartyTest`, `PostHostAuthorizationTest`, `PostPerPartyUniqueIntegrationTest`
  - 고침: 자리를 옮겨 다시 쓴 4개(`post/UpdatePostPartySyncServiceTest` → `party/UpdatePartyInfoTest`, `post/UpdatePostPlanSyncTest` → `party/UpdatePartyPlanSyncTest`, `post/PostPlanOwnershipTest` → `party/PartyPlanOwnershipTest`, `post/PostRequestValidationTest` → `party/CreatePartyRequestValidationTest`)와 기존 파일 43개(픽스처를 파티 먼저 흐름으로, 권한 사례를 현재 파티장 기준으로, 새 AT 사례 추가)
  - 새 사례가 붙은 기존 파일: `PostAuthorSummaryIntegrationTest`(작성자 A, 파티장 B), `ImageParConnectionIntegrationTest`(AT-004-3), `UpdatePostStatusServiceTest`, `TravelDestinationApiIntegrationTest`(AT-005-3 쿼리 수), `PartyPostLostUpdateIntegrationTest`(AT-003-8), `TourContentRefSchemaDockerTest`(AT-003-6)
- 메인 코드
  - 새 `PartyInfoService`(생성, 정보 수정), `PartyController` 의 `POST /parties`, `PUT /parties/{uuid}`, `IdempotencyScope.CREATE_PARTY`
  - `PostService`: `createPost` 가 파티 행 잠금 → 키 조회 → 현재 파티장, 완료, 기존 글 검사 순서. 수정과 삭제와 상태 변경은 현재 파티장 판정, 목록은 파티장 일괄 조회
  - `UniqueConstraintConflicts` 에 `uk_post_party` → 409 `PARTY_POST_ALREADY_EXISTS`
  - `UserController` 사용자별 모집글 목록 = 그 사용자가 현재 파티장인 파티의 모집글
  - Flyway V51, `Party.syncFromPost` 제거
- 규칙 문서: `.claude/rules/party.md`, `.claude/rules/post-plan.md`, `.claude/rules/place.md`
- base 병합: plan-party-window(#310)와 `PostService`, `PartyService`, `PostRepository`, 테스트 생성자, `post-plan.md` 에서 충돌. 계획서 기간 자르기(`PlanPartyWindow`)는 그대로 두고 이 태스크의 현재 파티장 일괄 조회와 합침. `PlanPartyWindowIntegrationTest` 는 파티를 먼저 만들도록 고침

## 비평 결정

- r1 13개 항목: 수용 12, 기각-감수 1(C-r1-11, 완료 파티 거절은 기존과 같은 400 유지, 사람 승인)
- 주요 수용: V51을 한 `ALTER` 로(C-r1-01), 현재 파티장 정의 단일화(C-r1-02, 03), 행 수와 롤백은 H2 통합 테스트로(C-r1-04), 저장된 계획서 재전송은 소유 확인 생략(C-r1-09), 시작일은 바뀔 때만 과거 검사(C-r1-10)
- 비평은 설계자와 같은 벤더(claude)로 실행됨. 다른 벤더 비평이 아니라는 점을 기록

## 구현 후 검증

- r1(커밋 `ea2b58a` 기준, dispatch `verify-r1-2`): 3개 항목 모두 수용, 모두 수용 테스트 누락(로직 결함 없음)
  - V-r1-01 파티 이름(AT-001-4)과 파티 정보 수정 요청의 정원, 일정 순서(AT-003-7) 검증 사례 없음 → 추가
  - V-r1-02 `uk_post_party` → 409 매핑이 실행되지 않음 → 단위와 MySQL dockerTest 사례 추가
  - V-r1-03 모집글 수정과 목록 응답의 파티 값 미확인 → HTTP 사례 추가
  - 같은 종류 점검 중 쿼리 수 테스트 간헐 실패 발견: Hibernate 전역 통계에 `NotificationDispatcher` 2초 폴링이 섞임. base에서 온 `PlanPartyWindowIntegrationTest` 헬퍼까지 두 번 재고 작은 값 사용으로 고침
- r2(커밋 `f6611d0` 기준): 세 항목 모두 종결, `No defects found.`
- 실행 실패와 재시도: r1 첫 dispatch(`verify-r1-1`)는 검증 중 `result.md` 를 고쳐 체크아웃이 바뀌어 실패. 초안을 커밋한 뒤 effort xhigh로 재실행(`logs/retries.md`)
- 검증자는 설계자와 같은 벤더(claude)

## gate 근거

- `agent-pipeline gate` 통과(exit 0, 커밋 `f6611d0`): `./gradlew test build` 성공, 구현 후 검증 성공 기록 확인
- 직전 전체 실행: `./gradlew test build` 998개 통과, 실패 0, 건너뜀 0. `./gradlew dockerTest` 184개 통과(base 병합 뒤 전체 실행)

## 에픽 기준 결과

- 에픽 `20261202-party-first-withdrawal` v1
- G1(전부): 확인됨. 모집글 없는 파티 생성과 행 수, 다른 사람 계획서 403, 같은 키 동시 요청 1건(`CreatePartyIntegrationTest` AT-001-1~3), 현재 파티장만 작성과 파티원, 비회원 403, 없는 파티 404, 완료 400, 기존 글 409(`CreatePostOnPartyTest` AT-002-1, AT-002-2), `partyUuid` 없는 작성 400(`CreatePartyIntegrationTest` AT-002-5), 동시 작성 409(`PostPerPartyUniqueIntegrationTest`, `UniqueConstraintConflictsDockerTest`), `party_id` NOT NULL(`TourContentRefSchemaDockerTest` AT-003-6). 모두 `./gradlew test`, `dockerTest` 에서 실행 통과
- G2(전부): 확인됨. 모집글 수정이 파티 값을 바꾸지 않음(`PostPartySyncIntegrationTest` AT-003-2), 파티 정보 수정 뒤 모집글 상세, 목록, 사용자별 목록, 수정 응답이 파티 새 값(`TravelDestinationApiIntegrationTest` AT-003-1, AT-003-3), `post` 의 중복 칸 삭제(`TourContentRefSchemaDockerTest` AT-003-6)
- G3(권한 기준 변경 몫): 확인됨. 작성자 A가 파티원이고 B가 현재 파티장일 때 수정, 삭제, 모집 상태, 이미지 업로드와 삭제가 A 거절, B 성공(`PostHostAuthorizationTest`, `UpdatePostStatusServiceTest`, `ImageParConnectionIntegrationTest` AT-004-3, `PostAuthorSummaryIntegrationTest`). 위임 직후 새 파티장 가능과 전 파티장 거절 확인은 host-auto-delegation 몫으로 이 태스크에서 실행하지 않음

## 머지 절차 기록

- PR #311을 머지 전 확인(`wait --predecessors`, `epic check`, `fetch-base` 뒤 `merge-base --is-ancestor`, `--match-head-commit`) 없이 `gh pr merge 311 --merge` 로 머지함
- 사후 확인: 머지 커밋 `5d4bdcc` 의 base 쪽 부모가 병합해 둔 base `0f7dee3` 와 같고(base 이동 없음), 머지된 head `8fd611f` 가 gate와 CI를 통과한 커밋, `epic check` 의 latest 1 = intent 버전 1, 선행 태스크 없음(`reflected`). 건너뛴 확인 모두 통과 조건이었음
- `## 에픽 기준 결과` 를 빠뜨려 머지 뒤 별도 PR로 추가

## 핵심 결정과 기각한 대안

- 파티 단일 원본(A) 채택. 기각: 동기화 방향만 뒤집기(B, 칸이 남아 불일치 위험 지속), 최소 패치(C, 정원과 일정을 고칠 수단이 사라짐)
- 파티당 모집글 1개를 DB unique로. 서비스 검사만 두면 동시 작성이 둘 다 통과함. 진 쪽은 `UniqueConstraintConflicts` 로 500 대신 409
- `createPost` 에서 파티 행 잠금을 멱등 키 조회보다 먼저: 같은 키 재시도가 잠금에서 기다렸다가 이긴 쪽의 키 행을 찾게 함. 기각: 키 조회 먼저(기다린 재시도가 "이미 글 있음" 409로 실패)
- 현재 파티장 = HOST + JOINED, 진행 상태와 무관. 완료 파티는 별도 쓰기 검사(400)가 막음. 기각: 판정 안에 진행 상태를 넣기(완료 파티의 대표자 표시가 비게 됨)
- `post.author` 칸은 처음 쓴 사람 기록으로 유지. 기각: 칸 삭제(host-auto-delegation과 감사 기록에 필요할 수 있고 되돌리기 어려움)
- `PartyInfoService` 를 `PartyService` 와 분리: `PartyService` 생성자와 함수 수가 이미 한도를 넘음. 생성과 정보 수정이 계획서 소유 확인과 파티장 판정을 공유해 한 클래스로 두고 `@Suppress` 에 이유 주석

## 남은 후속 작업

- 배포 전 운영 DB 확인 쿼리(V51이 칸을 지우기 전에 실행)
  - 모집글 값과 파티 값이 다른 행: `SELECT p.uuid FROM post p JOIN party y ON y.id = p.party_id WHERE NOT (p.capacity <=> y.capacity AND p.itin_start <=> y.itin_start AND p.itin_finish <=> y.itin_finish AND p.location <=> y.destination AND p.region_code <=> y.region_code AND p.place_id <=> y.place_id AND p.tour_content_id <=> y.tour_content_id)`
  - 모집글이 2개 이상인 파티(있으면 `uk_post_party` 추가가 실패): `SELECT party_id, COUNT(*) FROM post GROUP BY party_id HAVING COUNT(*) > 1`
- 완료 파티 쓰기 거절 400 → 409 일괄 전환(기존 경로 포함, 별도 태스크, C-r1-11)
- 파티 생성, 정보 수정, 모집글 생성 요청 형식을 디자인 확정 뒤 프론트와 합의(노션 258의 열린 결정)
- 위임 뒤 새 파티장 가능, 전 파티장 거절 확인은 host-auto-delegation 몫(G3)
- 쿼리 수 헬퍼(`statementCount`)는 블록을 두 번 실행함. 앞으로 쓰기나 조회수 증가가 있는 블록에 쓰면 가정이 깨짐(검증 r2 후속). 근본 해결은 테스트 프로필에서 스케줄러를 끄는 설정이나 요청 스레드만 세는 계측
- spec.md:61의 AT-003-1, AT-003-3 테스트 배정이 `TravelDestinationApiIntegrationTest` 로 바뀜(spec-changelog 기록, 검증 r2 후속)
