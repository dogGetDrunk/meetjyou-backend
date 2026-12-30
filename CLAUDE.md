# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

**Meetjyou (만나쥬)** — 여행 동행 찾기 서비스. Kotlin + Spring Boot + MySQL 기반. 앱 서버(nginx·certbot·alloy 포함)는 AWS EC2 `t4g.small`(arm64), MySQL과 이미지 스토리지(Object Storage)는 OCI — 배치 근거·재검토 조건은 `docs/adr/0003-multi-cloud-component-placement.md`.

## Git Workflow

### Before starting
`git branch --show-current`로 현재 브랜치를 확인하고 사용자에게 알릴 것. 예상 브랜치가 아니면 작업을 시작하지 말고 사용자에게 확인받을 것.

### Committing & PRs
- 작업(논리적 단위)이 끝나면 확인 없이 커밋·푸시까지 진행. 커밋 메시지·PR 본문도 사전 확인 불필요
- PR 생성·머지도 확인 없이 진행 — 푸시 후 PR 생성, CI 통과 시 머지. 사용자가 머지를 지시하면 재확인 없이 즉시 머지
- 커밋 메시지와 PR 본문은 한국어 + 개조식(불릿 위주 요약, 서술형 문장 지양)으로 작성.

### Branching
- 새 브랜치는 `git fetch` 후 `origin/main`에서 분기. 로컬 main pull 불필요(워크트리도 `origin/main`에서 분기)
- 공유 체크아웃의 사용자 브랜치·미커밋 변경은 건드리지 않음

### Next task
- "다음 할 일"의 출처 = 팀 노션 스프린트 보드의 내 태스크 → 연결된 GitHub 이슈. 대화 기억·세션 요약 기반 추천 금지
- 답할 때 출처(보드 태스크명 + 이슈 번호) 명시. 보드와 연결 안 된 열린 이슈는 "보드 미연결"로 따로 표시
- `/task` 후보 출처도 동일(보드 "내 할 일" 뷰 → 연결 이슈), 이슈 없는 보드 태스크도 시작 가능

## Commands

```bash
SPRING_PROFILES_ACTIVE=dev,db,secrets \
  GOOGLE_APPLICATION_CREDENTIALS="$(pwd)/src/main/resources/firebase/meetjyou-firebase-adminsdk.json" \
  ./gradlew bootRun                                      # run (dev profile, local)
./gradlew test                                           # all tests
./gradlew test --tests "FullyQualifiedClass.methodName"  # single test
./gradlew dockerTest                                     # src/dockerTest (Testcontainers MySQL); needs a running Docker daemon
```

## Code Style

- Kotlin coding conventions
- No wildcard imports
- Logs & comments in English (docs/commits in Korean)
- Magic numbers / repeated strings → constants
- Enforced in `./gradlew build`: detekt (`config/detekt/detekt.yml`, existing findings frozen in `baseline.xml` — don't add to it), Konsist `ConventionTest` (`!!`, `requireNotNull`, controller DTO `.of()`, service `SecurityUtil`, SQL that sets autocommit/isolation/read-only and stored routines — the driver caches session state via `useLocalSessionState`; bulk UPDATE/DELETE of the user table — it skips the auth-cache eviction listener; repository calls in loops, Korean comments and unique constraint names — limits in "Checks and their limits"), `LineReferenceConventionTest` (a line-number reference — file name, colon and number; a GitHub `#L` line anchor; Korean "N번째 줄" — in any file kept with the code — point by path and symbol instead; task and brick folders (`.pipeline/tasks/`, `.mortar/bricks/`), `docs/adr/` and `docs/agent-process/gap-log.md` are exempt as point-in-time records), and a skipped-test guard (a skipped test fails the build)

## Testing

- New features ship with unit + integration tests
- Run full `./gradlew test` before finalizing any change; report actual output
- dockerTest lock-wait detection: poll `performance_schema.data_lock_waits`, never `information_schema.innodb_trx.trx_state` (cached view, misses real waits → flaky CI)
- dockerTest runs one MySQL container per test JVM (`SharedMySql`) and gives each spec its own new database: a spec takes a database, not a container (only `LoadtestSeedDockerTest` starts its own, for its small buffer pool), and never shares a database with another spec
- H2 tests: every Spring context gets its own database (`application-test.yml`), so the `test` task's context cache cap of 8 can close contexts safely. Don't name an H2 database in a test; a name that two live contexts share fails at start-up (`H2DatabaseOwnership`)
- CI (`.github/workflows/ci.yml`): merged code is checked before the merge, so a push to main runs only when a Gradle cache key file or `ci.yml` changed, to save the cache. The merge queue run skips the Gradle steps only when `scripts/ci-queue-skip.py` confirms that the same content already passed them in the PR run: the PR branch contains the commit it is merged onto, the PR changes neither `.github/` nor that script, the Gradle step passed in the latest PR run, and no queue run of the same content went wrong. Anything it cannot confirm runs the full check. Renaming the job or the Gradle step means changing the script's constants too. Docs-only PRs (`scripts/ci-docs-only.sh`) skip the Gradle steps but still run the required `build-and-test` job. Rejected: `paths-ignore`, since a required check that never starts blocks the PR forever

## Verification Workflow

No hook-enforced gate — the vgate plugin was retired here on 2026-10-13. The Testing rules above and the `./gradlew build` checks are the gate.

- Past gap records and project-side static checks: `docs/agent-process/` (history, no longer enforced by hooks)
- Pre-plugin in-repo version: tag `agent-process-inrepo-final`

## Conventions

### Current user
Use `CurrentUserProvider` (`common/util/CurrentUserProvider.kt`) — never call `SecurityUtil` directly in service methods.
```kotlin
val user = currentUserProvider.user   // throws UserNotFoundException if not found
val uuid = currentUserProvider.uuid   // UUID only, no DB hit
```

### Null safety & exceptions
`?: throw` Elvis operator exclusively. No `requireNotNull()`, no `if (x == null) throw`, no `!!`.
```kotlin
val post = postRepository.findVisibleByUuid(uuid) ?: throw PostNotFoundException(uuid)
```

### Error responses
- HTTP status lives on `ErrorCode(status, message)`, one handler for every `BusinessException` — never pick a base class for its status. `ErrorCodeStatusTest` pins every code's status: a change edits that table on purpose
- Rejected for the current state (full, closed, already member) → 409, malformed input → 400, outside dependency down → `ExternalServiceException` (503)
- Malformed input is turned into a 4xx where that input is parsed (path type, DTO, token parser). Rejected: a global `IllegalArgumentException` → 400 handler, which would report server bugs as client errors
- An unknown sort property is a 400 only when the request carries `sort`; without it the bad path came from server code and stays a 500 (`GlobalExceptionHandler.handleSortFailure`)

### DTO conversion
Service returns DTOs via companion `.of()` factory. Controllers never call `.of()` themselves.
```kotlin
return GetPostResponse.of(post)   // in service
```

### Method length
30-line hard cap on function bodies. Extract private helpers (`validateXxx` / `buildXxx` / `resolveXxx`).

### N+1 prevention
Never call a repository inside a loop. Batch-load with `findAllByXxxIn(ids)`, then `groupBy` or `associateBy`.

### Scope functions
No 3-chain scope functions (`.apply{}.also{}.let{}`). Use explicit statements instead.
String concatenation via template literals only — no `+` operator. Exception: a long description string inside an annotation, which needs a compile-time constant.

### @Transactional
Read-only methods require `@Transactional(readOnly = true)`. Write methods use `@Transactional`.

### Concurrency bugs
- Rare races from unnatural request overlaps (e.g. lock-order deadlocks) → handle after the fact, don't restructure locking: full rollback + 409 `CONCURRENT_REQUEST_CONFLICT` (`PessimisticLockingFailureException` in `GlobalExceptionHandler`), Discord alert kept to measure frequency
- Structural prevention (e.g. post-row-first lock) only once alerts show it actually happens — #199, accepted cases in `.claude/rules/party.md`
- Lost unique-index races on paths without their own translation → `UniqueConstraintConflicts` (constraint name → `ErrorCode`, 409 + observation alert); an unmapped name stays a 500. A new unique index on such a path needs an entry
  - Name the unique constraint on the entity, same name as in Flyway: H2 builds its schema from the annotations, and the mapping goes by name
  - Rejected for these paths: native upsert (`INSERT IGNORE`, `ON DUPLICATE KEY`), which answers a lost race as a success and, with `INSERT IGNORE`, also hides foreign key errors. View counts and the place import use `ON DUPLICATE KEY` on purpose: they have no conflict to report
- Not covered by this: races that corrupt data without an error (lost update, stale-snapshot overwrite) — a 409 never fires for them, so judge those separately

### UUID columns
Every entity UUID column (business key or FK) carries `@JdbcTypeCode(Types.VARCHAR)`. H2 tests don't catch a missing one — the column type silently diverges from MySQL.

### Column length
A column with a length limit carries `@Column(length = ...)`. Without it H2 creates 255 characters, so a value too long for a narrower MySQL column passes the tests. `EntityColumnWidthDockerTest` (`dockerTest`) fails when a mapped width differs from MySQL in either direction.

### Checks and their limits
A new rule here names the check that enforces it, or says "no automatic check".
- Repository call in a loop (`ConventionTest`): follows functions of the same file by name, so two overloads count as one. Not caught: a call that goes through another file, and a method reference (`ids.map(repository::find)`). Deliberate calls are listed with their reason in `LOOP_CALL_REASONS`; an entry that matches nothing fails
- Korean comment (`ConventionTest`): two or more Korean words in a row outside quotes, production Kotlin only. Not caught: a single Korean word. Official names are listed in `OFFICIAL_KOREAN_NAMES`
- Unique constraint name (`ConventionTest`): every `UniqueConstraint` on an entity has a name, and every name mapped to a 409 (`UniqueConstraintConflicts`, `UserUniqueConstraints`) is declared on an entity, except those only MySQL can express (`MYSQL_ONLY_CONSTRAINTS`). `UniqueConstraintConflictsDockerTest` (`dockerTest`) checks that every name declared on an entity, mapped or not, is a unique index in the Flyway schema
- Column length: `EntityColumnWidthDockerTest`, see "Column length"

### Replacing a collection
Delete the old rows with a `@Modifying` JPQL bulk delete before inserting the new ones. A derived delete waits for the flush while `IDENTITY` inserts run at once, so a kept row hits its unique index. Exception: plan markers, deleted row by row (`.claude/rules/post-plan.md`).

## Architecture

**Profiles:** `dev` (JWT bypass + debug logging) / `db,secrets,release` (production)

**Packages:**
```
com.dogGetDrunk.meetjyou/
├── auth/               # JWT, social login (Kakao/Google/Apple), dev bypass filter
├── user/               # accounts, profiles
├── companion/          # 동행: members, applications, plan copy, exit; also the old /parties API shell
├── post/               # listings, the root of a 동행 (itinerary, capacity, progress); hidden ones back /parties
├── plan/               # trip planning + markers
├── chat/               # WebSocket chat (room, message, participant, connection, event)
├── notification/       # push notifications, transactional outbox
├── notificationcenter/ # in-app notification center (notices, sent/received applications)
├── notice/             # admin notices
├── terms/              # terms versions + agreements
├── version/            # app version check / forced update
├── preference/         # user preferences + compatibility matching
├── image/, cloud/      # OCI Object Storage PAR URLs (thumbnails are made client-side)
├── config/             # Spring config + @ConfigurationProperties
└── common/             # exceptions, utilities, idempotency
```

**Key patterns:**
- Notification outbox — publish `NotificationEvent`, never send push directly; full pattern in `.claude/rules/notification.md`
- Schema managed via Flyway (`db/migration/V*.sql`); `ddl-auto: none`
- `SecurityConfig` defaults to `.anyRequest().authenticated()` — new endpoints are private unless whitelisted there (public paths: `.claude/rules/auth.md`). Admin actions use `@PreAuthorize("hasAuthority('ADMIN')")`.

### Module context
- Module-only, non-obvious invariants (locking, state machines, delete order, open issues) live in `.claude/rules/<module>.md` with `paths:` frontmatter — loaded only when matching files are touched
- Don't write what the code shows at a glance (class lists, endpoint lists); keep this file to cross-cutting rules
- No registry of rule files here — rules are discovered by glob

## Compact Instructions

Context-compaction preserve/drop rules → global CLAUDE.md §9 (pure meta, not a project spec).

## Pipeline guardrails

- 파이프라인 공통 계약: 전역 `mortar guide` 및 설치본 `defaults/prompts/roles/`, 프로젝트 설정 `.mortar/project.yaml`
- 브릭 시작: `/mission`, 또는 명령 없는 구현 요청 시 수정 전 1회 확인("브릭으로 진행 / S 예외로 바로 수정") — 이 확인이 스펙 카드 대체
- 브릭 문서: `.mortar/bricks/<YYYYMMDD-slug>/`(옛 `.pipeline/tasks/` 는 지난 기록), 승인 = intent PR 머지(M·L) 또는 `brick/<키>` push(S) — 엔진이 base ref 반영 여부 검사
- 운영 배포·운영/공유 DB migration·force push·보호 브랜치 직접 push·시크릿 접근 금지
- 승인된 intent 수정 금지, 변경 필요 시 사람 결정 게이트
- 구현 에이전트의 수용 테스트 수정 금지, 오류 의심 시 escalation
- task/dispatch ID는 Orca live preamble 기준, 실패 포함 worker_done 정확히 1회
- timeout/heartbeat 부재만으로 중복 워커 시작 금지, 종료 확인 후 재분배
