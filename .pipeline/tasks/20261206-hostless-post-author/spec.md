# Spec

## 요구사항

### REQ-001 Hostless post read responses carry no representative

- 요구사항: When the post's party has no current host (no HOST + JOINED row, e.g. a COMPLETED party whose host left), `GET /posts` and `GET /posts/{postUuid}` return the post with `authorUuid = null` and `author = null`, status 200. No fallback to `post.author`, no warn log (the fallback path is removed).
- 수용 기준:
  - List: the hostless post's `author` and `authorUuid` are JSON `null`; a post with a current host on the same page still shows that host
  - Single: 200, `author` and `authorUuid` are JSON `null`
  - The writer's uuid appears in neither response
- 수용 테스트 ID: AT-001
- 테스트: new scenario in `PostAuthorSummaryIntegrationTest` (existing spec, new `given`). No existing scenario builds a hostless party; the class already holds the representative scenarios (moved host, withdrawn host) over real HTTP + H2, so the new case joins them. Fails on the pre-fix code (author = writer, non-null).

### REQ-002 Per-author list keeps excluding hostless posts

- 요구사항: unchanged behaviour: the hostless post appears in no user's per-author list.
- 수용 기준: `GET /posts/author/{writerUuid}` returns no content for the writer of the hostless post.
- 수용 테스트 ID: AT-002
- 테스트: same new scenario as AT-001 (one more assertion on the same fixture; it pins existing behaviour, so it passes before and after).

### REQ-003 Hosted posts unchanged

- 요구사항: posts with a current host show that host in read, create and update responses as today.
- 수용 기준: existing tests pass.
- 수용 테스트 ID: AT-003
- 테스트: existing tests as they are: `PostAuthorSummaryIntegrationTest` (moved host, withdrawn host), `CreatePostOnPartyTest`, `PostHostAuthorizationTest`; `PostDetailConnectionIntegrationTest` changed: reads the now-nullable fields (`author?.uuid`) with the same checks, and its fixture saves the party's HOST row (the fixture had none and passed only through the removed writer fallback; every real party is created with its HOST row by `PartyInfoService.createParty`).

### REQ-004 Rule document

- 요구사항: `.claude/rules/post-plan.md` says a party without a current host shows `authorUuid`/`author` as `null` (no fallback, no log).
- 수용 기준: the fallback sentence is replaced.
- 수용 테스트 ID: AT-004 (document review, no test)

## 확정 인터페이스

### API 시그니처·DTO

- `GetPostResponse.authorUuid: UUID?`, `GetPostResponse.author: PostAuthorSummary?`; `GetPostResponse.of(post, host: User?, ...)`. Jackson writes `null` (no NON_NULL inclusion configured).
- `PostService`:
  - `findCurrentHost(post): User?` replaces `resolveDisplayHost`; `fallbackToAuthor` and its wrong comment removed
  - `buildGetPostResponse(post, views)` uses `findCurrentHost(post)`; the batch variant uses `ctx.hostMap[post.party.uuid]` as is
  - `buildCreatePostResponse(postUuid, requester)`: `findCurrentHost(post) ?: requester`. Create replay (same Idempotency-Key) and `resolveAfterConflict` are the requester's own create, so the requester is the non-null value `CreatePostResponse` needs; with a current host the value is the same as today
- `CreatePostResponse`, `UpdatePostResponse`: unchanged

### DB 스키마

- No change, no migration.

## 마일스톤

1. DTO + service change, rule doc
2. Tests (AT-001, AT-002, test compile fix), `agent-pipeline gate`
