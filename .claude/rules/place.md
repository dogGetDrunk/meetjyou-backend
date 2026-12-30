---
description: Travel destination rules (region, place, SBIZ import, search) — loaded only when working in place/ or on plan markers
paths:
  - "**/place/**"
  - "**/plan/Marker*.kt"
  - "**/db/migration/V4[4-6]__*"
  - "**/db/migration/V4[89]__*"
  - "**/db/migration/V5[01]__*"
---

# Place Module

Travel destination = region (required, '00' 미지정 when none) + place (optional), on post / plan. Plan markers point at a place too, without a region (see "Plan markers").

## Scope (decided 2026-11-06)
- Regions stop at 시·군·구. No 읍·면·동: it needs a table linking 법정동 to 행정동, and no demand for it was confirmed. No destinations abroad: every data source is domestic
- A place missing from the list may be typed in by hand. Today that is only the free-text name, with no `place` row. **Not built yet**, but decided: the writer can use a typed-in place at once, other users find it in search only after an admin approves it, and it never counts in statistics or recommendations
- **Not built yet**, but decided: recommendation counts use only the main destination of a post, never plan markers

## Region
- `region` changes only through Flyway (seed `V45`, built from the SBIZ file by `.pipeline/tasks/20261109-place-search/scripts/seed.py`); `RegionCatalog` loads it once per process and every response reads it from memory — no region joins
- 일반구 hang under their city (`41111` → `41110` → `41`); a city/시·도 filter covers all descendants (`selfAndDescendants`)
- '00' is `searchable=false`: never a search result, rejected as an explicit `regionCode` (400)
- H2 tests get the same rows through `hibernate.hbm2ddl.import_files` = `V45` (application-test.yml) — a new region migration must stay loadable by that multi-line extractor or get its own entry

## Destinations on post / plan
- Transition period (decided 2026-11-09): `location`/`destination` strings stay required; `regionCode`/`placeId`/`tourContentId` are optional extras. Dropping the strings is a separate task after the app ships
- `TravelDestinationResolver`: re-sending the stored pair is accepted without the hierarchy check — an import may move a place to another district, and the post keeps the region the host chose (never bulk-synced)
- 관광공사 place = `tour_content_id` only (ADR-0004, 2026-11-26 revision): no name, address or coordinates stored, no 관광공사 call on write or read. The resolver checks the shape (`^[0-9]{1,20}$`) and nothing else, so a nonexistent id or one outside `regionCode` can be saved (accepted). No region given → 미지정 '00'
  - Exclusive with `place_id`: resolver 400 first, MySQL CHECK `chk_<table>_single_place` behind it (H2 has no CHECK — `TourContentRefSchemaDockerTest`)
  - Responses carry `tourContentId` only; the name shown is the free-text field: post and plan `destination` (a post response's `location` is the same column). No question goes to 공사 about storing the name (human decision, 2026-12-06): its policy bans keeping API results on our own server, which read literally already covers the stored `tourContentId`, so a name-only question settles nothing; the app already sends the name in the free-text field. Decide a separate name column again when the `location`/`destination` strings stop being required, or when 공사 asks during the production-account review
  - Each table got its own migration (`V48` post, `V49` party, `V50` plan), one `ALTER` each: InnoDB atomic DDL, so a failed one leaves nothing behind and `flyway repair` + redeploy resumes there. `V51` (one `ALTER`, same reason) drops the post's copy (columns, CHECK, FKs) and added `uk_post_party`; `V62` put the destination back on the post and dropped the `party` table with that key
- Destinations live on post and plan only (markers reference a place but are not destinations). The post gets it at creation (`CompanionInfoService.createParty`) and from the party-info update (`updatePartyInfo`, `Post.applyInfo` under the post row lock)

## Plan markers (`Marker.placeRef`, `Marker.tourContentId`)
- A marker points at a store (`place_id`, entity field `placeRef` since `place` is the free-text name that stays required) or a 관광공사 id, never both (`TravelDestinationResolver.resolveRefs` 400, CHECK `chk_marker_single_place` in `V58`). Same checks as a destination minus the region: a marker may lie outside its plan's region (decided 2026-11-06)
- The stores of a marker list are read in one query (`resolveRefs`), and the lazy `Marker.placeRef` loads of a marker read come batched by `default_batch_fetch_size` (one IN query per 100 stores), so store reads never grow with the marker count. An `@EntityGraph` on the `MarkerRepository` reads would save that query, but it changes their frozen detekt baseline signatures (underscore names)
- Responses carry `placeDetail` (store summary with `roadAddress` and `active`) and `tourContentId`; a 관광공사 marker has no address (ADR-0004, 2026-12-14 revision; how to show one is a team question)

## SBIZ import (`place/importer`)
- Run by hand once a quarter (no `@Scheduled`): new-file check, call, timing, post-run checks and the run log are in `docs/ops/sbiz-quarterly-import.md`
- One run per process (`AtomicBoolean`); the executor is private to `PlaceImportService` — registering any `Executor` bean switches off Boot's `applicationTaskExecutor`
- Apply order in `PlaceImportWriter.apply`: same-key update → 1:1 rematch → insert → deactivate. Deactivation runs only after the rest succeeded, so a failed run never hides open stores. Each step commits per `chunkSize` rows (short X locks; post and plan writes FK-check `place`)
- Rematch candidates are the leftovers on both sides after key matching (inactive places included), compared on full `(region_code, search_name, road_address)`; anything but exactly one-to-one is insert + deactivate
- Completeness gate before applying: every 시·도 with active places must stage ≥ 50% of them; empty staging fails. Never drop it to "save" a partial file
- `place` rows are never deleted (parties, plans and markers point at them); `place_import_staging` is emptied with TRUNCATE at the start and end of every run, success or failure (needs DROP privilege). A failed end cleanup only logs — the run's outcome stays
- Staging speed depends on `rewriteBatchedStatements` (application.yml driver properties): without it each staged row is its own round trip (prod 2h34m for 1M rows). `PlaceDb` connects with the same properties
- Portal endpoints are data.go.kr internals: a portal change fails the run (Discord alert, `place` untouched)

## Search (`PlaceSearchService`, `PlaceSearchRepository`)
- No `ORDER BY` in place queries: a sort reads every match first ('카페' = 2.5만 rows > the 128MB buffer pool → 9 s in prod). Order past exact names is not a contract
- Paths: exact name (region index) → then full-text (no region filter, or the words match ≤ `FULL_TEXT_MAX_MATCHES` places nationwide) or region-index `LIKE` scan (region filter + common words). Both paths must return the same places: `PlaceSearchQuery` only requires tokens the ngram parser surely indexed (no stopword tokens, no one-char words, punctuation splits words), so full-text candidates ⊇ `LIKE` matches
- Region-index queries keep `NO_MRR` (several region codes → MRR collects every match, no early stop) and `FORCE INDEX` (> 200 IN values → statistics estimate → full scan seen)
- Path choice uses the nationwide match count, not region size: ids follow the import file's 시·도 order, so full-text with a region filter late in the file walks every earlier match (prod 서울 '카페' 0.56 s). The count query must keep MATCH as its only condition — then it is answered from the full-text index alone
- Cost guard: `PlaceSearchCostDockerTest` (rows read per search must not grow with matches; rows inserted region by region like prod); measurements in `.pipeline/tasks/20261109-place-search-perf/spec.md`

## 관광공사 live search (`place/tour`, ADR-0004)
- 관광공사 places are never stored: no table, no cache. A search calls `searchKeyword2` live; only stores (SBIZ) live in `place`
- `PlaceSearchFacade` is deliberately non-transactional: DB search first (validates input, own read-only tx), then the tour call. The search path is excluded from open-in-view (`OpenInViewConfig`) — under OSIV Spring holds the connection until the request ends, so any new outside call after DB work needs the same exclusion
- A tour failure never fails the search: `tourStatus=FAILED`, empty `tourPlaces`, one warn log with reason and elapsed ms. No Discord alert (a quota hit would flood it)
- Never log or wrap Spring client exception messages: they hold the request URI with the service key. `TourApiProperties.toString` masks the key
- Key: `PLACE_TOUR_SERVICE_KEY` (mapped explicitly in application.yml; relaxed binding would want `PLACE_TOUR_SERVICEKEY`). Blank = `DISABLED`, no call. Dev account = 1,000 calls/day
- Checked live 2026-11-22 (prod key, "경주") and 2026-12-06 (서울 and 경기, general-gu included): region = `lDongRegnCd + lDongSignguCd` matches our 법정동 code (`47`+`130` = `47130` 경주시, `41`+`111` = `41111` 장안구); unknown districts still fall back to the 시·도
- `searchKeyword2` does take `contentTypeId` (missing from the portal Swagger), but only one type per call. Types 12/14/28 stay one unfiltered call filtered afterwards — three filtered calls would triple quota use; the cost is a page partly dropped (2 of 15 for "경주")
- Read timeout bounds each wait, not the whole call (accepted, C-r1-02 of task 20261122-tour-api-realtime)
- Quota hit (data.go.kr code 22, XML gateway answer or JSON `resultCode`) = `QUOTA_EXCEEDED`: `TourPlaceSearch` stops calling until min(next KST midnight, +1 h) — in memory, one instance, no answer kept (ADR-0004 holds). The 1 h cap is there because the midnight reset is unconfirmed: a later reset must not cost a whole day. Paused searches answer `FAILED` without a log; the pause itself logs one warn with `resumeAt`
- Region filter → API: a 시·군·구 with no general-gu below (plain districts and general-gu alike) sends `lDongSignguCd` (last 3 digits) with the 시·도; a city with general-gu, a 시·도 or no filter send the 시·도 only. Checked live 2026-12-06 (issue #350, real service key): 경기 + 장안구 `111` → only `41111`; 경기 + 수원시 `110` → 0 rows, the API files a city's places under its general-gu. Only 장안구 was checked among the 39 general-gu; one whose code differs from ours loses nothing against sending the 시·도, since its items would be dropped by the re-filter either way. Results are always re-filtered with `isWithin`

**Testing:** writer SQL and search (ngram FULLTEXT) are MySQL-only → `PlaceImportDockerTest`, `PlaceSearchDockerTest`, `PlaceSearchPathDockerTest`, `PlaceSearchCostDockerTest`, `RegionSchemaDockerTest`. Services built by hand use `PlaceTestDoubles` (real catalog over a 미지정-only list, not mockk — `clearAllMocks()` would wipe stubs).
