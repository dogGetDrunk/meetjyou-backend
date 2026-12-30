# Spec

> Public repository: this file describes the behaviour after the change only.

## Background facts (checked 2026-12-30)

- H2 schemas are built from the entity annotations; production and `dockerTest` use Flyway on MySQL.
- `AC` ids are those of `intent.md`. No app response, no migration and no error code changes.
- `PushToken.deviceModel` already declares its length. Eight string columns are left.
- With all lengths and constraints added, 13 test classes fail on H2 because their data is longer than MySQL allows (nickname over 10, preference name over 20). No failure came from a new unique constraint.
- H2 reports a violated unique constraint as `PUBLIC.<NAME>_INDEX_<hex>` in upper case, MySQL as `table.name`.
- `kotlin-compiler-embeddable` is already on the test runtime classpath through Konsist; the scans below need it at compile time too.
- Every user preference insert is one statement (`IDENTITY`), so AC5 and AC6 count SELECTs on `preference` and DELETEs on `user_preference`, never all statements.

## 요구사항

### REQ-001 Column lengths

- 요구사항: `@Column(length = ...)` on `Notice.title` 50, `Preference.name` 20, `Terms.version` 20, `Terms.contentHash` 64, `User.nickname` 10, `User.externalId` 100, `User.bio` 50, `AppVersion.version` 20. Numbers are named constants where the project already has one, otherwise a literal inside `@Column(length = ...)`, as every other entity writes it: the annotation argument names the number.
- 수용 기준: AC1. On H2 a value of exactly the width is stored and one character more is rejected by the database.
- 수용 테스트 ID: AT-001
- 테스트: new; no test stores boundary values into these columns. Test data of the 11 unlocked classes is shortened, their assertions stay. The locked helper `acceptance/stability/support/StoredRows.kt` writes a 40-character preference name: dispute X-1 has the tester shorten it to at most 20 unique characters, nothing else. Any other locked test that fails goes to the human.

### REQ-002 Column width check in both directions

- 요구사항: `EntityColumnWidthDockerTest` fails when a bounded string column is mapped narrower or wider than its MySQL column and names `table.column` with both widths. Skipped: enum and UUID attributes. A `columnDefinition` with a width (`VARCHAR(n)`, `CHAR(n)`) is compared by that width; `TEXT` counts as unbounded. TEXT and JSON columns keep the present rule (mapped at least 4000).
- 수용 기준: AC2, AC14.
- 수용 테스트 ID: AT-002
- 테스트: changed: `EntityColumnWidthDockerTest`. The comparison moves into `ColumnWidths` (below), whose spec needs no Docker.

### REQ-003 Unique constraints on entities

- 요구사항: named `UniqueConstraint`s: `UserPreference` (`user_id`, `preference_id`) `uq_user_preference`; `UserNotificationPreference` (`user_id`, `notification_type`) `uk_unp_user_type`; `AppVersion` (`version`, `platform`) `uk_version_platform`; `Terms` (`type`, `version`) `uk_terms_type_version`. Each name is a constant on its entity and `UniqueConstraintConflicts` uses that constant. `violatedConstraintName()` also reads the H2 form: the name without schema and `_INDEX_<hex>` suffix, in lower case. MySQL names come out as today.
- 수용 기준: AC3. A second identical row is rejected on H2 and `UniqueConstraintConflicts.errorCodeFor` returns the code it has today (409 conflict for the first two, duplicate version, duplicate terms version).
- 수용 테스트 ID: AT-003
- 테스트: new for H2, passing the exception the repository really threw to `errorCodeFor`, never a hand-made name; `UniqueConstraintConflictsDockerTest` stays as the MySQL proof.

### REQ-004 Constraint name check

- 요구사항: `UniqueConstraintNames` (below) in the `test` task reports an entity `@Table(uniqueConstraints)` entry without a name and a name mapped to a 409 (`UniqueConstraintConflicts` and `UserUniqueConstraints`) that no entity declares. `uk_terms_active_type` is the one MySQL-only name (generated column). `unique = true` columns are out. In `UniqueConstraintConflictsDockerTest` every name of every entity's `@Table(uniqueConstraints)`, not only the mapped ones, must exist as a unique index in the migrated MySQL schema.
- 수용 기준: AC4, AC14.
- 수용 테스트 ID: AT-004
- 테스트: new scan spec plus one changed docker test.

### REQ-005 Preferences saved in one read

- 요구사항: `PostService.saveCompPreference` and `UserService.createUser` / `updateUser` read all needed `preference` rows with one query and match them by (type, name): the same name under another type is not a match. `updateUser` deletes the old rows of the six types with one bulk delete (`deleteByUserIdAndTypeIn`: `@Modifying` with a JPQL `DELETE`, never a derived delete) before the inserts. No managed `UserPreference` is read before it in that transaction, so no clear is needed. A missing row keeps today's errors: `PreferenceNotFoundException` for a post, `IllegalStateException` for a user, thrown before any preference is written or deleted. An empty selection writes nothing, and on update still clears that type. Nothing selected at all: no read.
- 수용 기준: AC5, AC6, AC7.
- 수용 테스트 ID: AT-005
- 테스트: new integration tests that count statements; existing `UserServiceTest` cases for the per-type helpers move to the new batch behaviour without losing a check. AC7 for both paths: a preference row is missing, the call fails with today's error and the rows stored before are unchanged after the rollback.

### REQ-006 Repository call in a loop check

- 요구사항: `RepositoryCallsInLoops` (below), run over production Kotlin by `ConventionTest`. A loop is `for`, `while`, `do`, `repeat` and a lambda given to a collection operation: `forEach`, `onEach`, `map`, `flatMap`, `filter`, `associate`, `groupBy`, `partition`, `any`, `all`, `none`, `count`, `find`, `first`, `last`, `single`, `fold`, `reduce`, `sumOf`, `maxOf`, `minOf`, `sortedBy`, `distinctBy`, `takeWhile`, `dropWhile`, `removeIf`, `generateSequence`, and their `Indexed`, `NotNull`, `OrNull`, `By`, `With`, `To` variants; the range of a `for` is not inside it. A repository call is a call on a receiver whose name ends in `Repository`, or a call without receiver or on `this` inside an extension function of a `...Repository` type that is not a function of that file or a scope function. A call in a loop to a function of the same file that reaches a repository call, directly or through other functions of that file, counts too. Reported as `path:line`. Exceptions are a list of `File.function` entries, each with its reason; an entry that matches nothing fails the check (`unusedExceptions`). Starting entries: `PostViewService.cleanupOldViewLogs` (each batch commits on its own) and `RefreshTokenChain.findChainHeadForUpdate` (rows are locked one by one in chain order, at most 10). Another entry is added only when a comment or rule already gives the reason, and is recorded in `decisions.md`; otherwise the call is fixed.
- 수용 기준: AC8, AC14. Known limits (other files, method references) are written in `CLAUDE.md`.
- 수용 테스트 ID: AT-006
- 테스트: new; the existing Konsist checks read lines and cannot see nesting.

### REQ-007 Korean comment check

- 요구사항: `KoreanComments` (below), run over production Kotlin by `ConventionTest`. Quoted text (`"…"`, `'…'`, backticks) is dropped from each comment line; the line is reported when two or more Hangul words follow each other with only spaces or `/ ( ) ,` between them. An exception is an exact phrase: it is blanked out before the check, so other Korean on the same line is still found. Starting entries: the SBIZ category labels in `SbizCategoryPolicy`, the official names of the SBIZ and tourism data sets, the tour content types, and one region example (`수원시 장안구`). Every reported comment is rewritten in English, or deleted when it only asks a question.
- 수용 기준: AC9, AC10, AC14.
- 수용 테스트 ID: AT-007
- 테스트: new, with an exception phrase beside other Korean on one line.

### REQ-008 Null checks, logs, comments, rules

- 요구사항:
  - The two region checks and the companion member check use `?.takeIf { … } ?: throw` with today's exceptions.
  - The sign-up log keeps only the uuid, the social login log only the provider, the two dev login logs only the uuid.
  - `CompanionPlanNoticeService` KDoc: a JOINED member reads the notice, and so does anyone while the post shows its plan (`canViewPlan`). `AccountExitService` KDoc: the DB change commits first, but the request may still hold its connection (open-in-view) while Apple is called.
  - `CLAUDE.md`: the four checks, their exceptions and limits, the `+` exception for annotation descriptions, the corrected column length sentence, and "a new rule names the check that enforces it, or says it has none".
- 수용 기준: AC11, AC12, AC13.
- 수용 테스트 ID: AT-008
- 테스트: existing API tests for the null checks where they cover both unknown and unsearchable regions, otherwise new cases; the companion member check by a caller who is not a JOINED member (today's error code); new log capture tests. AC13 is read by a person.

## 확정 인터페이스

### API 시그니처·DTO

Production:

- `UserPreferenceRepository.deleteByUserIdAndTypeIn(userId: Long, types: Collection<PreferenceType>)`
- `UniqueConstraintConflicts.constraintNames: Set<String>` (the mapped names)
- `PreferenceRepository.findAllByTypeAndNameIn` stays (test helpers use it)

Test support, `src/test/java/com/dogGetDrunk/meetjyou/convention`, package `com.dogGetDrunk.meetjyou.convention`:

- `data class SourceText(val path: String, val text: String)`
- `object RepositoryCallsInLoops { fun find(sources: List<SourceText>, exceptions: Set<String> = emptySet()): List<String>; fun unusedExceptions(sources: List<SourceText>, exceptions: Set<String>): Set<String> }`: `find` returns `path:line` of each call; an exception is `FileNameWithoutExtension.functionName`
- `object KoreanComments { fun find(sources: List<SourceText>, exceptions: Set<String> = emptySet()): List<String> }`: `path:line`
- `object UniqueConstraintNames { fun unnamed(entities: Collection<Class<*>>): List<String>; fun undeclared(names: Set<String>, entities: Collection<Class<*>>, mySqlOnly: Set<String> = emptySet()): List<String> }`: `unnamed` returns entity simple names, `undeclared` the constraint names

Docker test support, `src/dockerTest/java/com/dogGetDrunk/meetjyou/schema`:

- `data class ColumnWidth(val key: String, val width: Long)` and `object ColumnWidths { fun mismatches(mapped: List<ColumnWidth>, mySqlBounded: Map<String, Long>, mySqlUnbounded: Set<String>): List<String> }`: each entry starts with `table.column`

### DB 스키마

No migration.

## 마일스톤

1. Lengths, constraints, test data
2. Preference batch read
3. The scans and the comment, null check and log fixes
4. `CLAUDE.md`
5. Checks: `build.gradle.kts` gains `testImplementation("org.jetbrains.kotlin:kotlin-compiler-embeddable")` without a version (the project's Kotlin version manages it) before milestone 3. `dockerTest` runs in the PR's CI or by a `mortar request`, since this session has no Docker; it must pass before the merge
6. AC14: revert one fixed violation per check, record the failing output in `result.md`, restore
7. Before the merge the session reads the changed lines of the login and sign-up log files and reports them to the human
