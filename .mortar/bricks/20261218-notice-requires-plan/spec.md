# Spec

Brick 20261218-notice-requires-plan. Direction approved in intent: the notice moves from `party` onto the party's own plan copy (`party_plan`), the endpoints move under `/parties/{partyUuid}/plan/notice`, the old `party.notice` column is unmapped and kept (expand step).

## 요구사항

### REQ-001 저장 위치

- 요구사항: the notice is a field of `PartyPlan` only (not `PlanFields`, which personal `Plan` shares; not `Party`). Migration `V61__party_plan_notice.sql` adds `party_plan.notice TEXT NULL`. `Party.notice` and its mapping are removed from the entity; the `party.notice` column stays in the database, unread and unwritten, until a contract migration drops it (tracked by a GitHub issue; see REQ-007). `NOTICE_MAX_LENGTH` (1000) moves from `Party` to `PartyPlan`
- 수용 기준: intent 성공 기준 1. The H2 schema built from the entities has `party_plan.notice` and no `party.notice`; on Flyway-migrated MySQL a full-length multibyte notice saved on a party plan reads back the same
- 수용 테스트 ID: AT-001 (H2), AT-002 (MySQL)
- 테스트:
  - AT-001: `PartyOwnedPlanIntegrationTest` given "엔티티로 만든 H2 스키마" — changed: add a second `then` that reads `INFORMATION_SCHEMA.COLUMNS` and checks `PARTY_PLAN.NOTICE` exists and `PARTY.NOTICE` does not. Same fixture (the H2 schema check), separate `then` so the CHECK test stays unrelated
  - AT-002: `PartyNoticeColumnDockerTest` (dockerTest) — changed: seed a party and its `PartyPlan` with `notice = FULL_NOTICE`, read back in a new transaction through `PartyPlanRepository`. It already exists to prove the Flyway column holds a full-length multibyte notice; only the owner entity changes. Also checks the old `party.notice` column still exists in MySQL (expand step: a rolled-back image still maps it) via `information_schema.columns`

### REQ-002 쓰기 `PUT /parties/{partyUuid}/plan/notice`

- 요구사항: new `PartyPlanNoticeService.updateNotice(partyUuid, request)` (`@Transactional`) takes `PartyPlanWriteLock.acquire(partyUuid)` — party row lock, current host (HOST + JOINED) else 403 `PartyUpdateAccessDeniedException`, completed → 409 `PARTY_COMPLETED`, no plan → 404 `PlanNotFoundException` (party missing → 404 `PartyNotFoundException`) — then sets `partyPlan.notice = content?.takeIf { it.isNotBlank() }`. Request body `UpdatePartyNoticeRequest(content: String?)` with `@Size(max = PartyPlan.NOTICE_MAX_LENGTH)` (over → 400). Response `PartyNoticeResponse(partyUuid, content)` built by `PartyNoticeResponse.of(party, partyPlan)` in the service. Log in English with length only (never the content)
- 수용 기준: intent 성공 기준 2, 3(쓰기), 7(쓰기)
- 수용 테스트 ID: AT-003 (HTTP), AT-004 (unit)
- 테스트:
  - AT-003: `PartyNoticeIntegrationTest` — changed: paths move to `/plan/notice`. Given "계획서 하나를 붙인 파티 두 개" keeps its checks (each party's copy has its own notice; host writes, member reads, outsider and other-party member 403, member write 403). Given "공지 길이와 빈 값" and "완료된 파티" keep their checks. New given "계획서가 없는 파티" (new because no existing test has a plan-less party with a notice route): host PUT → 404 `PLAN_NOT_FOUND`, member GET → 404
  - AT-004: `UpdatePartyNoticeTest` merged into `PartyPlanServiceTest` (which builds the real `PartyPlanWriteLock` over mocked repositories). Its failure checks join the existing per-request table (`given("$name 요청")`: non-host member 403, outsider on a completed party 403 before 409, host on a completed party 409, no plan 404, no party 404, each leaving nothing changed) as a third request kind "공지"; its success checks (save returns the content, blank variants null, "", "  ", "\n" clear it) become a `when` under "현재 파티장이". The old stale-read case ("party read before the lock is in progress, locked row is completed") checked that the decision uses the locked row; the write lock reads the party only through `lockByUuid`, so the table's completed case with `lockByUuid` returning a completed party is the same check. `UpdatePartyNoticeTest` is removed (merged)

### REQ-003 읽기 `GET /parties/{partyUuid}/plan/notice`

- 요구사항: `PartyPlanNoticeService.getNotice(partyUuid)` (`@Transactional(readOnly = true)`). Order the same as `PartyService.getPartyPlan`: party missing → 404, no plan → 404 `PlanNotFoundException`, caller not a JOINED member (host included) → 403 `PartyMemberAccessDeniedException`. A completed party's notice is readable. No notice → `content: null`. A plan-public post does not grant read access
- 수용 기준: intent 성공 기준 2(읽기), 3(읽기), 6(403), 7(읽기)
- 수용 테스트 ID: AT-003, AT-005 (unit), AT-006
- 테스트:
  - AT-005: `GetPartyNoticeTest` — changed: built against `PartyPlanNoticeService`; keeps member, host, completed-party member, empty notice, no membership, PENDING/LEFT/BANNED statuses, no party; adds "계획서가 없으면 404" for a member and "파티원이 아닌 사람이 계획서 없는 파티를 읽으면 404" (plan existence is decided before access, as in `PartyService.getPartyPlan`: party → plan → access; C-r1-01). These are the only new cases, the plan read is new
  - AT-006: `PartyNoticeIntegrationTest` new given "계획을 공개한 모집글의 파티" (new: no existing test combines a notice with a plan-public post): a non-member reads `GET /parties/{uuid}/plan` successfully (proves the post is plan-public) but gets 403 on `/plan/notice`; the JSON of `GET /parties/{uuid}/plan` and of `GET /posts/{postUuid}` has no `notice` key anywhere (recursive key search), with a notice saved

### REQ-004 공지 수명은 계획서를 따름

- 요구사항: the lifetime follows from REQ-001 (the field exists only on `PartyPlan`, AT-001). The only code that assigns `PartyPlan.notice` is `PartyPlanNoticeService.updateNotice`; the self-review greps `src/main` for assignments to `notice` and records the result in `result.md` (C-r1-02). The notice lives on the `party_plan` row, so `PartyPlanLinker.remove` deleting the row removes it, `PlanCopy.toParty` building a new copy starts it null, a kept copy and a hand-over keep the same row, and `PartyPlanService.updatePlan` / `replaceMarkers` never touch the field
- 수용 기준: intent 성공 기준 4, 5
- 수용 테스트 ID: AT-007, AT-008, AT-009
- 테스트:
  - AT-007: `PartyOwnedPlanIntegrationTest` given "파티 정보 수정의 planUuid" — changed: each of its three `then`s first saves a notice through `/plan/notice`; replace → new copy's notice reads `content: null`; keep (same uuid) → notice unchanged; null → `/plan/notice` 404. Same behavior (what happens to the copy), the notice is one more property of it
  - AT-008: `PartyOwnedPlanIntegrationTest` given "파티 계획서 쓰기" — changed: save a notice before the host's plan update and marker replace, then the member reads the same notice after both
  - AT-009: `PartyExitIntegrationTest` then "파티 계획서는 그대로 남고 사본을 새로 만들지 않으며 새 파티장이 바로 고칠 수 있다" — changed: the old host saves a notice before leaving; after the hand-over the successor reads the same notice and can overwrite it

### REQ-005 옛 경로 삭제

- 요구사항: remove `GET`/`PUT /parties/{partyUuid}/notice` from `PartyController`, `PartyService.getPartyNotice` / `updatePartyNotice`. No other route matches the path, so a call falls through to `NoResourceFoundException` → 404
- 수용 기준: intent 성공 기준 8
- 수용 테스트 ID: AT-010
- 테스트: AT-010: `PartyNoticeIntegrationTest` new `then` under "계획서 하나를 붙인 파티 두 개" would mix behaviors, so a separate given "옛 공지 경로": host `PUT` and member `GET` on `/parties/{uuid}/notice` → 404 (new: removal of a route has no existing test)

### REQ-006 종료된 파티 쓰기 분류와 문서

- 요구사항: `CompletedPartyWriteIntegrationTest` route table — the key `PUT /api/v1/parties/{partyUuid}/notice` becomes `PUT /api/v1/parties/{partyUuid}/plan/notice` (Blocked, host). `ApiErrorDocs` line listing the party plan writes blocked on a completed party adds `PUT /parties/{partyUuid}/plan/notice`. Controller `@Operation` texts for the two new routes state: members only (post viewers excluded), no plan → 404, non-host → 403, completed → 409, blank clears, no notification. `.claude/rules/party.md`: rewrite the party notice line for the new model (one notice per party plan, lives and dies with the copy, members only, write path = party plan write lock); add a line that `party.notice` is unmapped and kept until the contract migration of the tracking issue, with the instruction to delete that line once the column is dropped (human decision in decisions.md). Add `PUT /parties/{uuid}/plan/notice` and `PartyPlanNoticeService` where the rules list the party plan's writers and lock users: `.claude/rules/post-plan.md` (party plan write routes), `party.md` COMPLETED paragraph (party plan routes blocked) and `party.md` "Locked today" list (`PartyPlanWriteLock` users) (C-r1-03)
- 수용 기준: supports intent 포함 범위 (문서, 규칙, 분류 테스트); no own success criterion
- 수용 테스트 ID: AT-011
- 테스트: AT-011: `CompletedPartyWriteIntegrationTest` — changed (route key only; it already fails for an unclassified route, so the new route must be classified). `ApiErrorDocsIntegrationTest` as it is: its `COMPLETED_PARTY_TERMS` pins "계획서 수정" and no route text, and the `ApiErrorDocs` sentence about party plan writes keeps that phrase while adding the notice route

### REQ-007 외부 기록

- 요구사항: after the code is merged-ready and before the PR merge, with the human's confirmation right before each write: (a) a team-decision item on the Notion task page "파티 여행 계획서를 파티 전용 사본으로 바꾸기" — "모집글 열람자에게 파티 계획서 공지를 보일지"; (b) an iOS repo issue (`dogGetDrunk/Meetjyou_iOS`) stating the endpoint change (old `GET`/`PUT /parties/{partyUuid}/notice` removed, new `/parties/{partyUuid}/plan/notice`, 404 when no plan, members only); (c) a backend GitHub issue for the contract migration dropping `party.notice` only (C-r1-04), linked to a Notion board task chosen with the human at write time (board convention: tasks and issues link both ways), whose body says to delete the `party.notice` line in `.claude/rules/party.md` when done
- 수용 기준: intent 성공 기준 9
- 수용 테스트 ID: AT-012
- 테스트: AT-012: manual — `result.md` lists the Notion block link, the iOS issue number and the backend issue number. No automated test (outside systems)

## 확정 인터페이스

### API 시그니처·DTO

- `GET /api/v1/parties/{partyUuid}/plan/notice` → 200 `PartyNoticeResponse { partyUuid: UUID, content: String? }`; 404 `PARTY_NOT_FOUND` / `PLAN_NOT_FOUND`; 403 (non-JOINED caller)
- `PUT /api/v1/parties/{partyUuid}/plan/notice` body `UpdatePartyNoticeRequest { content: String? }` (`@Size(max = 1000)`) → 200 `PartyNoticeResponse`; 400 over length; 403 non-host; 404 no party / no plan; 409 `PARTY_COMPLETED`
- Removed: `GET`/`PUT /api/v1/parties/{partyUuid}/notice`
- `GetPlanResponse` and `GetPostResponse` unchanged (no `notice`)
- `PartyPlanNoticeService` (new, `party/plan/`): deps `PartyPlanWriteLock`, `PartyRepository`, `PartyPlanReader`, `UserPartyRepository`, `CurrentUserProvider`. Controller methods stay in `PartyController` (route prefix `/parties`), calling this service

### DB 스키마

- `V61__party_plan_notice.sql`: `ALTER TABLE party_plan ADD COLUMN notice TEXT NULL;` with a comment that `party.notice` (V52) stays unmapped until a contract migration drops it, so a rolled-back image still finds its column
- No data move (production had 0 notices, intent 확인한 전제)

## 마일스톤

1. Migration + entity move (REQ-001), service and routes (REQ-002, 003, 005), tests AT-001..AT-011
2. Docs and rules (REQ-006)
3. Gate, verification rounds
4. External records with confirmation (REQ-007), `result.md`, PR; merge only after the human confirms (db/migration = production deploy + Flyway)
