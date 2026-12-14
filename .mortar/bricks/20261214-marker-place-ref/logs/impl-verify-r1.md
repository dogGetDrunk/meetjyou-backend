### V-r1-01 Handover copy looks up stores differently from the spec, and the change was never recorded

- **Kind:** decision implemented differently (REQ-005 requirement text), with no entry in `spec-changelog.md`.
- **Grounds:**
  - REQ-005 says: "`PartyPlanHandover` 는 `placeOf = placeRepository::getReferenceById`(프록시, 쿼리 없음. 같은 영속성 컨텍스트에 엔티티 그래프로 이미 읽힌 가게는 그 엔티티)".
  - The code passes `placesById::getValue` instead (`src/main/java/com/dogGetDrunk/meetjyou/party/PartyPlanHandover.kt:43` and `:48`). That map is built from `markers.mapNotNull { it.placeRef }.associateBy { it.id }`, the batch-loaded `placeRef` of the source markers.
  - `spec-changelog.md` lists other changes forced by the frozen detekt baseline: the dropped `@EntityGraph` and `placeRef` moving to a body property. It has no row for replacing `placeRepository::getReferenceById` with a map built from the loaded markers.
  - The `PlanCopy.forNewHost(source, cut, newOwner, placeOf: (Long) -> Place)` signature does match the spec.
- **Decision broken:** REQ-005 requirement text (AT-005 / SC8).
- **Impact:** no behaviour change found.
  - SC8 still holds: the copy points at the same stores. `PlanCopyTest` checks this, and so does the handover case in `MarkerPlaceRefIntegrationTest`, which compares `placeDetail.id`.
  - The SC9 handover statement-count test passes as written.
  - The cut is built from these same markers, so `getValue` cannot miss.
  - The only problem is that the spec now describes a mechanism the code does not use. The main designer should either record the change in `spec-changelog.md` or follow the spec.
