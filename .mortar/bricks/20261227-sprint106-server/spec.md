# Spec

`B/` = `src/main/java/com/dogGetDrunk/meetjyou/`, `T/` = `src/test/java/com/dogGetDrunk/meetjyou/`, `D/` = `src/dockerTest/java/com/dogGetDrunk/meetjyou/`. "Hidden draft" = a post with `hidden = true`, made by the old `POST /parties` and not published yet. "Shown sent application" = what the applicant's sent list shows (`SHOWN_SENT` in `B/companion/application/ApplicationInboxRepository.kt`): the latest application per post, an accepted one only while the applicant is a joined plain member.

No migration, no changed limit value, no removed or renamed response field.

## 요구사항

### REQ-001 Chat room list fields (AC1, AC2, AC3, AC4, AC5)

- 요구사항: `ChatRoomSummaryResponse` gains `title`, `status`, `itinStart`, `itinFinish`, filled in `ChatReadService.getChatRooms` from `room.post`, which `findAllWithPostByPartyUuidIn` already fetches: no new query, no new repository call. `title` equals `partyName`, also for a hidden draft (whose `postUuid` stays null). `status` is the stored `PostStatus`, not a computed "past" flag. Existing fields, their values and the sort stay
- 수용 기준: AC1 to AC5
- 수용 테스트 ID: AT-001
- 테스트: tester's acceptance tests for the HTTP response and the query count. Existing `T/chat/ChatReadServiceQueryOptimizationTest.kt` stays as it is (membership read once); it asserts no response field, so it cannot prove AC1

### REQ-002 Read one sent application (AC6 to AC14, AC20, AC21)

- 요구사항: `POST /notification-center/sent-applications/{postUuid}/read`, 204 without a body
  - `NotificationCenterService.markSentApplicationRead(postUuid)`, `@Transactional`: loads the caller's own shown sent application on that post and calls `markApplicantRead()`. The applicant is always `currentUserProvider.uuid`; the request carries no user
  - New query `ApplicationInboxRepository.findSentByApplicantUuidAndPostUuid(applicantUuid, postUuid): CompanionApplication?`: applicant, `post.uuid = :postUuid`, `post.hidden = false` and the same `SHOWN_SENT` condition as the list, so list and read can never disagree about which row is meant
  - No row (unknown post, never applied, only others applied, hidden draft, accepted then left, banned or became host) → 404 `SENT_APPLICATION_NOT_FOUND`, one code for all of them, so the answer does not tell whether the post or someone else's application exists
  - Already read → 204, no change. Pending → 204, no change: its `applicantRead` is already true, and `accept()`/`reject()` set it to false later, so the result still shows as unread
  - No row lock, like the bulk read: `@DynamicUpdate` writes only `applicant_read`. A result decided between the load and the commit: the loaded pending row was already read, so nothing is written over it
  - A COMPLETED companion allows it: it is the caller's own read state, like the bulk read (`.claude/rules/party.md`, `ApiErrorDocs` already lists "알림 센터 읽음 표시", so no text change there). No `requireNotCompleted()`. Completion rejects pending applications, so an unread rejection on a completed companion is a normal case: 204 and read
  - The bulk `POST /notification-center/sent-applications/read` stays as it is and still covers a hidden draft's application
  - A malformed uuid → 400 (existing path type handling), no login → 401 (`anyRequest().authenticated()`, no whitelist entry)
- 수용 기준: AC6 to AC14, AC20, AC21
- 수용 테스트 ID: AT-002
- 테스트: tester's acceptance tests on the real query. Changed: `T/notificationcenter/NotificationCenterServiceTest.kt` gains the found and not-found cases of the service; `T/common/exception/ErrorCodeStatusTest.kt` gains the new code's row (it pins every code); `T/companion/CompletedPartyWriteIntegrationTest.kt` classifies the new route as allowed (it scans every non-GET route with `{postUuid}`) and proves the completed case: pending application, completion, single read, then `applicantRead` is true

### REQ-003 One constant per text limit (AC15, AC16, AC17, AC18, AC19)

- 요구사항: the constant lives on the entity (existing pattern: `CompanionApplication.NOTE_MAX_LENGTH`); every request DTO and `@Column(length)` of the field names it. Values stay

  | Field | Constant | Value | Column | Request DTOs |
  |---|---|---|---|---|
  | plan title (personal and companion) | `PlanFields.TITLE_MAX_LENGTH` | 20 | `PlanFields.title` | `CreatePlanRequest`, `UpdatePlanRequest`, `UpdatePartyPlanRequest` |
  | plan destination | `TravelDestination.NAME_MAX_LENGTH` (exists) | 50 | `PlanFields.destination` (had no length) | already use it |
  | plan memo | `Plan.MEMO_MAX_LENGTH` | 500 | `Plan.memo` | `CreatePlanRequest`, `UpdatePlanRequest` |
  | marker place name | `MarkerFields.PLACE_MAX_LENGTH` | 100 | `MarkerFields.place` | `CreateMarkerRequest` |
  | marker memo | `Marker.MEMO_MAX_LENGTH` | 500 | `Marker.memo` | `CreateMarkerRequest` |
  | post title, input | `Post.TITLE_MAX_LENGTH` (renamed from `NAME_MAX_LENGTH`) | 20 | none | `CreatePostRequest`, `UpdatePostRequest`, `CreatePartyRequest.name`, `UpdatePartyNameRequest.name` |
  | post title, column | `Post.TITLE_COLUMN_LENGTH` | 50 | `Post.title` (had no length) | none |
  | post content | `Post.CONTENT_MAX_LENGTH` | 500 | `Post.content` | `CreatePostRequest`, `UpdatePostRequest` |
  | post destination | `TravelDestination.NAME_MAX_LENGTH` (exists) | 50 | `Post.destination` | already use it |
  | application note | `CompanionApplication.NOTE_MAX_LENGTH` (exists) | 500 | already uses it | `JoinPartyRequest` |

  - `CreateMarkerRequest.MAX_PLACE_LENGTH` and `MAX_MEMO_LENGTH` are removed, not kept as aliases: AC18 compares constant names. `MAX_MARKERS` (a count) stays
  - The old party name is written into `post.title`, so it shares the title's constant instead of keeping a second name for the same 20
  - Left alone: `CompanionSpec` counts (out of scope), `CompanionMember` and status columns (enum names, not user text), `Region.CODE_MAX_LENGTH` and `TOUR_CONTENT_ID_MAX_LENGTH` (constants already)
- 수용 기준: AC15 to AC19
- 수용 테스트 ID: AT-003
- 테스트: AC19 "no narrower column": existing `D/schema/EntityColumnWidthDockerTest.kt` as it is; the gate does not run it, so the evidence is the PR's CI job `build-and-test` (`./gradlew build dockerTest`), or a local `./gradlew dockerTest` where Docker is reachable, recorded in `result.md`. The declared 50 of the two columns, the source check (AC18) and the limits (AC15 to AC17): tester's acceptance tests. Existing `T/plan/MarkerRequestValidationTest.kt` as it is keeps the marker values as literal numbers. `T/companion/CreatePartyRequestValidationTest.kt` changes only the constant's name

### REQ-004 Gap document

- 요구사항: `docs/spec/feature-gap.md`: 1-7 moves to appendix A as done (field name `status`, `ChatReadService.getChatRooms`) and the header's list of moved numbers gains it; 1-8 keeps only the received applications' single read, waiting for planning to define what counts as read, and says the sent side is done; 1-1 says the 7 days wait for a team decision. `.claude/rules/post-plan.md`, input limits sentence: the new constant names, no #399 remark, and why the post title has two constants. `.claude/rules/party.md`, sent list sentence: the single read uses the same condition. The rule files are write-locked for this session: the new texts are prepared in the brick folder (`rules/`) and the human applies them
- 수용 기준: intent, 포함 범위
- 수용 테스트 ID: none
- 테스트: no behaviour; `LineReferenceConventionTest` as it is checks the references

## 확정 인터페이스

### API 시그니처·DTO

- `GET /chat/rooms` route and wrapper unchanged; each room: `roomUuid`, `partyUuid`, `postUuid` (nullable), `partyName`, `title: String`, `status: PostStatus` (`RECRUITING`, `RECRUITMENT_COMPLETED`, `COMPLETED`), `itinStart: Instant`, `itinFinish: Instant`, `lastMessage`, `lastMessageAt`, `unreadCount`
- `POST /notification-center/sent-applications/{postUuid}/read` → 204 | 400 | 401 | 404 `SENT_APPLICATION_NOT_FOUND`
- `ErrorCode.SENT_APPLICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Sent application not found")`, thrown by `SentApplicationNotFoundException(postUuid: UUID)` in `B/common/exception/business/notFound/`
- Constants: the table in REQ-003

### DB 스키마

- Unchanged. Only entity annotations change, which widen or narrow H2's generated columns to the MySQL widths

## 마일스톤

1. Constants (REQ-003)
2. Chat room list fields (REQ-001)
3. Single read (REQ-002)
4. Documents (REQ-004)
5. PR: the body carries `Closes #399` and `Closes #405`, and names #406 without a closing keyword, saying the re-application limit remains. Before the merge, `EntityColumnWidthDockerTest` has passed (CI). After it, check that #399 and #405 are closed and #406 is open
