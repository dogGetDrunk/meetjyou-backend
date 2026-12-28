# Spec

Seven more preference values, in the server enums and in the `preference` table. Case ids (AC) are those of `intent.md`. No endpoint, DTO field, validation or filter rule changes.

## 요구사항

### REQ-001 New values on every write and read path (AC1, AC2, AC5)

- 요구사항: `Personality` gains `ACTIVE`, `HUMOROUS`, `SERIOUS`, `INDEPENDENT`, `ORGANIZED`, `SPONTANEOUS`; `Etc` gains `NOT_DRINK`. Registration, profile update and post create/update accept them because they already take these enums.
- 수용 기준: a saved value reads back unchanged from the profile and the post. More than 3 personalities → 400 on all these paths (existing `@Size(max = 3)`, unchanged).
- 수용 테스트 ID: AT-001
- 테스트: new, written by the tester. The existing `PreferenceOptionAcceptanceTest` proves only the two values of its own brick.

### REQ-002 Lounge filter (AC3, AC4, AC6)

- 요구사항: `GET /posts` takes the new values in `personalities` and `etc` under the existing rules: a post passes when it holds one of the requested values or no value of that type; for `etc` a post holding `DONT_CARE` passes too.
- 수용 기준: the filter does not limit how many personalities are requested; four values are answered with 200.
- 수용 테스트 ID: AT-002
- 테스트: new, written by the tester. The existing `LoungeFilterAcceptanceTest` does not name the new values.

### REQ-003 Migration (AC7, AC8)

- 요구사항: V66 inserts exactly the seven rows with `INSERT IGNORE` on the unique key `(type, name)` and touches no other row or table.
- 수용 기준: rows of `user`, `post`, `user_preference`, `comp_preference` and the old `preference` rows are unchanged; a value that is already there keeps its row; the stored values equal the server enums at the latest migration.
- 수용 테스트 ID: AT-003
- 테스트: new for V66, written by the tester. `PreferenceSeedDockerTest` as it is proves that the enums and a fully migrated database agree.
- Earlier locked test `PreferenceOptionMigrationAcceptanceDockerTest`: only its check that server and database values are equal changes, to compare after the latest migration instead of V64. The comparison stays an exact match and its other checks stay as they are.

### REQ-004 iOS issue (AC9)

- Done by the orchestrator session after the merge, not in this PR.

## 확정 인터페이스

### API 시그니처·DTO

- `com.dogGetDrunk.meetjyou.preference.Personality`: the 8 old constants, then `ACTIVE`, `HUMOROUS`, `SERIOUS`, `INDEPENDENT`, `ORGANIZED`, `SPONTANEOUS`
- `com.dogGetDrunk.meetjyou.preference.Etc`: `SMOKE`, `NOT_SMOKE`, `DRINK`, `NOT_DRINK`, `DONT_CARE`

### Existing HTTP shapes the cases go through (unchanged by this brick)

- `POST /posts` → 200. Body: `title`, `content` (not blank), `isInstant`, `companionSpec`, and exactly one of `companion` or `partyUuid` (both or neither → 400). `companion`: `capacity` (at least 1), `itinStart`, `itinFinish` (ISO instants, finish after start), `location` (not blank); the rest is optional
- `PUT /posts/{postUuid}` → 200, by the author. Body: `title`, `content`, `isInstant`, `companionSpec`; `companion` is optional, and its fields next to `title` → 400
- `companionSpec`: lists `gender`, `age` (at most 1 each), `personalities`, `travelStyles` (at most 3 each), `diet`, `etc`; no repeated element in the last four. A left-out list is empty. So a post never holds more than 3 personalities: a filter case with 4 needs its values spread over several posts
- `GET /posts/{postUuid}` and each element of `content` of `GET /posts` hold `companionSpec` in the same shape. Compare its lists without order
- `GET /posts` filter: query parameters `personalities` and `etc`, repeated once per value, with no limit on how many. The page size is 10 unless `size` is sent, and posts other tests left in the database can be in the result

### DB 스키마

- `src/main/resources/db/migration/V66__add_designer_preference_values.sql`. No schema change. The name must not end with `add_preference_options`, which an earlier acceptance test looks up as a single file

## 마일스톤

1. Acceptance tests (tester)
2. Enums and V66
3. Gate, PR, human confirmation right before the merge (the merge deploys to production)
