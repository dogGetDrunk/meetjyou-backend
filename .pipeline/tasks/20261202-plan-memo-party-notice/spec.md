# Spec

> 기준: 승인된 `intent.md`(사람 결정 포함).

## 확인한 사실 (spec 작성 중)

- 소유자가 아닌 사람에게 계획서가 나가는 경로는 전부 `PlanPartyWindow.cut` 를 거침
  - `PartyService.getPartyPlan`(소유자면 그대로, 아니면 `cut`), `PartyService.resolveSnapshotView`(관리자 파티 상세), `PostService.resolvePlanView`(`forViewer` → 소유자 아니면 `cut`)
  - 그 밖에 `GetPlanResponse` 를 만드는 곳: `PlanService.getPlanByUuid`(소유자 전용), `PlanService.getPlansByUserUuid`(관리자 전용 `GET /plans/user/{userUuid}`, 사람 결정으로 메모 유지), `PartyService.snapshotPlan`(저장, 저장 형태 그대로)
- 스냅샷은 `GetPlanResponse` JSON 그대로 저장되고 `readPlanSnapshot` 이 읽음. 이 태스크는 저장 형태를 바꾸지 않음
- `MarkerResponse.memo`(장소 메모)는 범위 밖, 그대로 둠
- 테스트 프로파일은 Flyway 꺼짐, `ddl-auto: create-drop` 으로 엔티티에서 스키마 생성(`application-test.yml`). 마이그레이션은 MySQL dockerTest(Flyway)에서만 실행됨
- `validatePartyWritable` 은 COMPLETED 파티를 `InvalidInputException`(400)으로 거절. 기존 쓰기 경로(`banMember`, `leaveParty`, `deleteParty`, `snapshot` 직전)와 같음
- 파티장 확인 헬퍼 `requireActiveHostMembership`(HOST이고 JOINED, 아니면 `PartyUpdateAccessDeniedException` 403), 파티원 확인은 `getPartyMembers` 의 `isActiveMember` + `PartyMemberAccessDeniedException`(403)
- `completeParty` 는 `partyRepository.lockByUuid` 로 파티 행을 잠그고 상태를 바꿈 → 공지 저장도 같은 잠금 아래에서 상태를 판정하면 둘이 직렬화됨

## 요구사항

### REQ-001 소유자가 아닌 사람에게 메모를 비움 (G8)

- 요구사항: `PlanPartyWindow.cut` 결과의 `memo = null`. `forViewer` 는 소유자에게 원본(메모 포함) 그대로. 다른 경로는 고치지 않음(모두 `cut` 을 거치므로)
  - 클래스 주석에 "non-owners never get the plan memo" 를 추가
- 수용 기준
  - `cut` 결과의 `memo` 는 항상 `null`(겹치는 날이 있을 때). 입력 `memo` 가 있어도 같음
  - 겹치는 날이 없으면 `cut` 은 지금처럼 `null`(응답 자체가 없음, 파티 경로는 404, 모집글은 `plan = null`)이라 메모가 나갈 응답이 없음 (C-r1-03)
  - `forViewer` 소유자 → `memo` 그대로, 소유자 아님 → `null`
- 수용 테스트 ID: AT-001
- 테스트: `plan/PlanPartyWindowTest.kt` 고침. 픽스처 계획서의 `memo` 를 `null` 에서 `"private memo"` 로 바꾸고, G7 예시 두 케이스(파티 a, 파티 b)에 `memo` `null` 확인 추가, `forViewer` 두 케이스에 소유자는 `"private memo"`, 소유자 아님은 `null` 확인 추가. 기존 확인은 그대로. "겹치는 날이 없는 파티 → null" 케이스는 고친 픽스처(메모 있음)로 그대로 돌아 메모가 있어도 `null` 임을 확인 (C-r1-03)

### REQ-002 파티 경로와 관리자 파티 상세 (G8)

- 요구사항: 코드 변경 없음(REQ-001로 충족). 경로별로 테스트에서 확인
- 수용 기준
  - `GET /parties/{partyUuid}/plan`: 진행 중 파티의 파티원은 `memo == null`, 소유자는 메모 그대로
  - 완료된 파티: 메모가 들어 있는 스냅샷(옛 형태 포함)을 파티원은 `memo == null` 로, 소유자는 그대로 받음
  - 관리자 파티 상세 `getPartyByUuid` 의 스냅샷: 권한자(파티원)는 `memo == null`, 소유자는 그대로
- 수용 테스트 ID: AT-002
- 테스트: `party/PartyPlanViewTest.kt` 고침. 픽스처 `Plan` 의 `memo` 와 옛 형태 스냅샷 문자열의 최상위 `"memo"` 를 `"private memo"` 로 바꾸고, 기존 케이스에 확인 추가
  - "파티 기간으로 잘리고 일차가 다시 매겨진다"(진행 중, 파티원) → `memo` `null`
  - "자르지 않은 전체를 받는다"(진행 중, 소유자) → `"private memo"`
  - "파티원은 현재 계획서가 아니라 스냅샷을 잘라 받는다"(완료) → `null`
  - "소유자는 스냅샷 전체를 받는다"(완료) → `"private memo"`
  - 파티 상세 "옛 형태 스냅샷도 파티 기간으로 잘린다" → `null`, "스냅샷 전체"(소유자) → `"private memo"`

### REQ-003 모집글 응답 (G8)

- 요구사항: 코드 변경 없음(REQ-001로 충족)
- 수용 기준: 소유자가 아닌 사람의 모집글 목록과 단건, 완료된 파티 모집글(스냅샷)의 `plan.memo == null`, 작성자(소유자)는 단건과 목록 모두 메모 그대로 (C-r1-04)
- 수용 테스트 ID: AT-003
- 테스트: `post/GetAllPostsPlanResolutionTest.kt` 고침. 픽스처 `Plan` 의 `memo` 를 `"private memo"` 로, 완료된 파티 케이스의 스냅샷에도 메모를 넣고, "다른 사용자 목록", "다른 사용자 단건", "완료된 파티 다른 사용자" 케이스에 `null`, "작성자 단건" 케이스에 `"private memo"` 확인 추가. 기존 "공개된 plan이 연결된 게시글 목록 조회 시"(작성자 본인이 `getAllPosts` 로 목록 조회) 케이스에 `plan.memo == "private memo"` 확인 추가 (C-r1-04)

### REQ-004 HTTP 끝까지와 저장된 행 (G8)

- 요구사항: 실제 컨텍스트에서 메모를 넣은 계획서와 스냅샷으로 확인
- 수용 기준
  - 메모 `"private memo"` 로 만든 계획서: 다른 사용자의 `GET /posts/{a}`, `GET /parties/{b}/plan` 은 `memo == null`
  - 소유자 `GET /plans/{uuid}` 는 메모 그대로
  - 관리자(`Role.ADMIN`) `GET /plans/user/{ownerUuid}` 는 메모 그대로(사람 결정)
  - 최상위 `"memo":"private memo"` 를 담은 옛 형태 스냅샷을 저장소로 넣은 완료된 파티: 파티원 `GET /parties/{uuid}/plan` 은 `memo == null`, 읽은 뒤 저장소의 `party.planSnapshot` 문자열은 넣은 그대로
- 수용 테스트 ID: AT-004
- 테스트: `plan/PlanPartyWindowIntegrationTest.kt` 고침. `createPlan` 의 `"memo"` 를 `"private memo"` 로, 첫 G7 시나리오에 다른 사용자 두 경로 `null` 과 소유자 메모 확인, 관리자 목록 확인 추가. 스냅샷 시나리오의 최상위 메모를 넣고 `null` 확인과 저장된 문자열 불변 확인 추가. 같은 시나리오가 이미 있어 새 파일 불필요

### REQ-005 파티 공지 저장 칸 (G9)

- 요구사항
  - `Party` 에 `@Column(columnDefinition = "TEXT") var notice: String? = null`, `companion` 에 `const val NOTICE_MAX_LENGTH = 1000`
  - Flyway `ALTER TABLE party ADD COLUMN notice TEXT NULL;`
  - 번호 규칙(하나, C-r1-01): 머지 직전 `origin/main` 의 최신 번호 + 1. 이 태스크가 열린 다른 태스크보다 먼저 머지되면 그 번호를 그대로 쓰고, 나중에 머지하는 태스크가 자기 번호를 다시 맞춤(에픽 공유 인터페이스 "번호는 각 태스크가 머지 직전 `origin/main` 기준으로 다시 맞춤"과 같음). 이 태스크가 나중이면 이 태스크가 다시 맞추고 dockerTest를 다시 돌림. 작성 시점 파일명은 `V52__add_party_notice.sql`(party-first-creation이 `V51` 을 쓰는 중이라 겹치지 않게 미리 띄움)
- 수용 테스트 ID: AT-008
- 테스트 (C-r1-02)
  - 새 `src/dockerTest/.../party/PartyNoticeColumnDockerTest.kt`: `SharedMySql` database에 Flyway 전체 적용 후(`@DataJpaTest` + 실제 MySQL, `PartyLockFreshReadDockerTest` 와 같은 구성) 다국어(한글, 이모지 포함) `NOTICE_MAX_LENGTH` 자 공지를 가진 `Party` 를 저장하고 새 트랜잭션에서 다시 읽어 같은 값 확인. H2 테스트는 엔티티로 스키마를 만들어 마이그레이션을 확인할 수 없음
  - gate(`./gradlew test build`)는 dockerTest를 돌리지 않으므로 완료 전 `./gradlew dockerTest` 를 로컬에서 실행하고 결과를 `result.md` 에 기록

### REQ-006 공지 조회 `GET /parties/{partyUuid}/notice` (G9)

- 요구사항: `PartyService.getPartyNotice(partyUuid): PartyNoticeResponse`, `@Transactional(readOnly = true)`
  1. `requireParty` → 없으면 `PartyNotFoundException`(404)
  2. 현재 사용자 멤버십(`findByParty_UuidAndUser_Uuid`)이 없거나 `isActiveMember()` 가 아니면 `PartyMemberAccessDeniedException`(403)
  3. `PartyNoticeResponse.of(party)` (공지 없으면 `content = null`). COMPLETED 파티도 조회 가능
- 수용 기준: JOINED 파티원(파티장 포함) 조회, 대기, 거절, 탈퇴, 강퇴, 비멤버 403, 없는 파티 404, 완료된 파티 조회 가능
- 수용 테스트 ID: AT-005
- 테스트: 새 `party/GetPartyNoticeTest.kt` (`BehaviorSpec`, 파티 규칙대로 relaxed mockk로 `PartyService` 생성, 유스케이스당 spec 하나라 저장은 `UpdatePartyNoticeTest.kt`). 새 기능이라 기존 테스트 없음. 상태 네 가지(PENDING, REJECTED, LEFT, BANNED)와 멤버십 없음을 각각 확인

### REQ-007 공지 저장과 수정 `PUT /parties/{partyUuid}/notice` (G9)

- 요구사항: `PartyService.updatePartyNotice(partyUuid, request: UpdatePartyNoticeRequest): PartyNoticeResponse`, `@Transactional`
  1. `partyRepository.lockByUuid(partyUuid)` → 없으면 404 (잠금 아래 새로 읽은 행으로 이후 판정)
  2. `requireActiveHostMembership(partyUuid, userUuid)` → 파티장 아니면 403
  3. `validatePartyWritable(party)` → COMPLETED면 400 (기존 읽기 전용 규칙, intent 포함 범위 그대로)
  4. `party.notice = request.content?.takeIf { it.isNotBlank() }` (빈 문자열이나 공백만이면 비움, 그 밖은 그대로 저장)
  5. `PartyNoticeResponse.of(party)`, 로그 `Party notice updated. partyUuid={}, userUuid={}, length={}`(내용은 로그에 안 남김)
  - 요청 DTO `UpdatePartyNoticeRequest(@field:Size(max = Party.NOTICE_MAX_LENGTH) val content: String?)`, 컨트롤러 `@Valid` → 초과 시 400
- 수용 기준
  - 파티장 저장 → 조회 결과 반영, 다시 저장하면 덮어씀, 빈 값이면 `content = null`
  - 파티원(HOST 아님), 비멤버 → 403, 저장 안 됨
  - COMPLETED 파티 → 거절(400), 저장 안 됨
  - 잠금으로 읽은 행이 COMPLETED면 이 트랜잭션에서 먼저 읽힌 값과 무관하게 거절(완료와 겹치는 경우)
  - 1001자 → 400, 1000자 → 저장
  - 계획서 하나를 두 파티에 연결해도 한 파티의 공지 저장이 다른 파티 공지를 바꾸지 않음
- 수용 테스트 ID: AT-006(서비스), AT-007(HTTP)
- 테스트
  - AT-006: 새 `party/UpdatePartyNoticeTest.kt` 에 저장 케이스. 잠금 판정은 `lockByUuid` 가 COMPLETED 파티를, `findByUuid` 가 진행 중 파티를 돌려주게 두고 거절과 `notice` 불변 확인(잠금 행으로 판정함을 고정). 실제 잠금 신선도는 기존 `PartyLockFreshReadDockerTest` 가 확인
  - AT-007: 새 `party/PartyNoticeIntegrationTest.kt` (HTTP, `PlanPartyWindowIntegrationTest` 와 같은 컨텍스트 설정). 파티장 저장 후 파티원 조회, 같은 계획서의 두 파티 공지 독립, 파티원 저장 403, 비멤버 조회 403, 1000자 성공과 1001자 400, 빈 값으로 비움, 완료된 파티 저장 400과 조회 성공. 검증 애너테이션과 보안 필터는 HTTP로만 확인 가능

### REQ-008 규칙 문서

- 요구사항
  - `.claude/rules/post-plan.md` 의 계획서 읽기 규칙 줄에 "`PlanPartyWindow.cut` also drops the plan memo (owner-private); a new non-owner path must go through it" 추가. 관리자 `GET /plans/user/{userUuid}` 는 메모 포함임을 한 줄로
  - `.claude/rules/party.md` 에 "Party notice (`party.notice`): host-only write under the party row lock, JOINED members read, COMPLETED party read-only, no notification" 추가
- 수용 테스트 ID: 없음(문서)

## 확정 인터페이스

### API 시그니처, DTO

- `GET /api/v1/parties/{partyUuid}/notice` → `PartyNoticeResponse { partyUuid: UUID, content: String? }`
- `PUT /api/v1/parties/{partyUuid}/notice` body `UpdatePartyNoticeRequest { content: String? }` → `PartyNoticeResponse`
- 둘 다 인증 필요(기본 `authenticated`)
- `GetPlanResponse` 형태 그대로, 소유자가 아닌 사람에게 `memo` 값만 `null`

### DB 스키마

- `party.notice TEXT NULL` (Flyway 번호는 REQ-005의 규칙 하나를 따름)

## 마일스톤

1. REQ-001 + AT-001~AT-004 (메모)
2. REQ-005~REQ-007 + AT-005~AT-008 (공지)
3. REQ-008 규칙 문서
