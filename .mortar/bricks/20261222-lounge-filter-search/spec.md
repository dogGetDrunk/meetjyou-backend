# Spec

Lounge list filters, keyword search and sorts on `GET /posts`, plus two preference values. Case ids (AC) are those of `intent.md`.

## 요구사항

### REQ-001 One list endpoint with optional conditions (AC1, AC3, AC14, AC16, AC18)

- `GET /posts` takes the optional query parameters below next to `page`, `size`, `sort`. Absent = no condition. Every condition is ANDed; `totalElements` counts the filtered posts. Hidden posts never appear.
- With no condition and no named sort the existing id query (`PostListQueries.findPageIds` / `findPageIdsSortedByAssociation`) is still used, so the default order keeps reading the `(hidden, created_at)` index.
- Every property order ends with the post id, in the direction of the last requested order (descending when unsorted; the named sorts of REQ-004 fix their own), so equal sort values never repeat or skip a post across pages. This applies to the existing path too.
- Tests: AT-001. New: no existing test sends conditions. Existing `PostListRowsExaminedDockerTest` as is proves the default path keeps its row count with the id tie-break.

### REQ-002 Preference filters (AC4, AC5, AC6, AC10, AC15, AC21, AC22)

- Matched against the post's companion spec (`CompPreference`), never the author's preferences.
- Per category: the post passes when it has no value of that type, or has at least one requested value. Different categories are ANDed.
- ETC: a post holding `DONT_CARE` passes every ETC filter. A requested `DONT_CARE` is dropped; if nothing is left there is no ETC filter.
- `isInstant=true` → instant posts only, `false` → non-instant only.
- `Diet.ANYTHING` has no special meaning. `SMOKE` with `NOT_SMOKE` on one post is allowed.
- An unknown value → 400.
- Tests: AT-002. New: nothing filters today.

### REQ-003 Keyword (AC2, AC9, AC17)

- `keyword` is trimmed; blank = absent; over 50 characters after the trim → 400.
- Contains-match, case-insensitive, on title, content, `destination`, or the post's `regionCode` being a region whose name matches. `%`, `_` and the escape character are literal.
- Region match: every searchable region whose name or full name contains the keyword (whitespace ignored) and all regions below it, from `RegionCatalog` in memory. '00' (unspecified) never matches. Place names are not looked up.
- Tests: AT-003, on MySQL too (collation, escape). New.

### REQ-004 Sorts (AC11, AC12, AC13, AC20)

- Newest (default) `createdAt,desc`, oldest `createdAt,asc`, participants `joined,desc`: existing property sorts.
- Named sorts, new, requested as `sort=views` and `sort=deadline`. Both have one fixed order and end with the post id descending; a direction sent with them is ignored (Spring reads a bare name as ascending, so it cannot be told from an explicit one).
- `views`: most viewed first; a post without a count row counts as 0.
- `deadline`: first the open group = `status = RECRUITING` and `itinStart` >= the start of today in KST, by `itinStart` ascending; then every other post by `itinStart` descending.
- A named sort must be the only order; combined with another → 400 `INVALID_INPUT_VALUE`. Unknown properties stay 400 as today. `party.X` paths keep working (`LegacyPartySort.ofPostList`), with and without conditions.
- Tests: AT-004, `views` and `deadline` on MySQL too. New; `SortParameterIntegrationTest` as is covers unknown fields.

### REQ-005 New preference values (AC7, AC8, AC19)

- `Diet.OTHER` (식사습관 '기타'), `Etc.NOT_SMOKE` ('비흡연자'). `V64__add_preference_options.sql` inserts both rows with `INSERT IGNORE` and touches nothing else.
- They save and read back through registration, profile update and post create/update.
- Tests: AT-005. `PreferenceSeedDockerTest` as is proves enum and seed match; new container test: rows that use old values survive V64.

## 확정 인터페이스

### API 시그니처·DTO

`GET /api/v1/posts` (existing path, response `Page<GetPostResponse>` unchanged)

| parameter | type | note |
|---|---|---|
| `keyword` | string | max 50 |
| `isInstant` | boolean | |
| `gender` | `Gender` list | repeated or comma-separated, like every list |
| `age` | `Age` list | |
| `personalities` | `Personality` list | |
| `travelStyles` | `TravelStyle` list | |
| `diet` | `Diet` list | |
| `etc` | `Etc` list | |
| `sort` | Spring `sort` | plus `sort=views` (most viewed first) and `sort=deadline` |

- `post/dto/PostListFilter` (`@Valid @ParameterObject`), names equal to `CompanionSpec`'s fields. Failure → 400 through the existing handler.
- `PostService.getAllPosts(pageable: Pageable, filter: PostListFilter = PostListFilter())`.

### 바꿀 파일

- `post/PostListSearch.kt` (fragment interface) and `post/PostListSearchImpl.kt` (Criteria API over `EntityManager`; client sorts through `QueryUtils.toOrders`, never concatenated text); `PostRepository` extends it. It returns `Page<Long>`; the page is then loaded by the existing `findAllWithAuthorByIdIn`.
- `post/PostService.kt`, `post/PostController.kt` (Swagger text names the sorts and the "blank = anyone" rule).
- `common/util/LikePattern.kt`: the escape helper moved out of `PlaceSearchQuery`, used by both.
- `place/RegionCatalog.kt`: `codesMatching(keyword): Set<String>`.
- `preference/Diet.kt`, `preference/Etc.kt`, `V64__add_preference_options.sql`.

### DB 스키마

- No table or index change. Two rows in `preference`.

## 마일스톤

1. Preference values and V64
2. Filter, keyword, sorts
3. MySQL container tests: `./gradlew dockerTest` must run and pass on the final code (locally or as the PR's CI step) and its output goes in `result.md`
4. Keyword timing on the MySQL container: 20,000 visible posts with 300-character content, a keyword that matches nothing, page query plus count query, median of 5 after one warm-up. Over 300 ms → `result.md` records a full-text search follow-up; the search itself does not change in this brick
