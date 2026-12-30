### V-r1-01 `CLAUDE.md` omits `UserUniqueConstraints` and the full entity-constraint scope of `UniqueConstraintConflictsDockerTest`

- **Kind:** an acceptance criterion not met
- **Grounds:**
  - `CLAUDE.md` line 121 reads:
    > `- Unique constraint name (`ConventionTest`): every `UniqueConstraint` has a name, and every name in `UniqueConstraintConflicts` is declared on an entity, except those only MySQL can express (`MYSQL_ONLY_CONSTRAINTS`). That the name exists in the Flyway schema is checked by `UniqueConstraintConflictsDockerTest``
  - `src/test/java/com/dogGetDrunk/meetjyou/convention/ConventionTest.kt` actually checks both `UniqueConstraintConflicts.constraintNames` and `UserUniqueConstraints` (`NICKNAME`, `SOCIAL_IDENTITY`), and `src/dockerTest/java/com/dogGetDrunk/meetjyou/common/UniqueConstraintConflictsDockerTest.kt` checks every entity's `@Table(uniqueConstraints)` name (`declaredConstraintNames()`), not only `UniqueConstraintConflicts`.
  - Quoted decision text (`spec.md`, `REQ-004`):
    > "`UniqueConstraintNames` (below) in the `test` task reports an entity `@Table(uniqueConstraints)` entry without a name and a name mapped to a 409 (`UniqueConstraintConflicts` and `UserUniqueConstraints`) that no entity declares. ... In `UniqueConstraintConflictsDockerTest` every name of every entity's `@Table(uniqueConstraints)`, not only the mapped ones, must exist as a unique index in the migrated MySQL schema."
  - Quoted decision text (`decisions.md`, `C-r1-04`, accepted):
    > "회원 쪽 409 제약 이름도 넣고, MySQL 대조는 모든 엔티티의 이름을 본다고 적음"
  - Quoted decision text (`spec.md`, `REQ-008`):
    > "`CLAUDE.md`: the four checks, their exceptions and limits, the `+` exception for annotation descriptions, the corrected column length sentence, and \"a new rule names the check that enforces it, or says it has none\"."
- **Decision broken:** `C-r1-04`, `REQ-004`, `REQ-008`, `AC13`
- **Impact:** The single-source rules document understates what `ConventionTest` and `UniqueConstraintConflictsDockerTest` actually enforce, leaving `UserUniqueConstraints` and non-mapped entity `@Table(uniqueConstraints)` undocumented.

## Follow-ups

- Pre-merge milestones 5–7 are not yet recorded in `.mortar/bricks/20261229-convention-checks/result.md` (currently the empty template): `dockerTest` execution, the four `AC14` revert-and-fail runs, and the pre-merge report of changed login/sign-up log lines.
- `EntityColumnWidthDockerTest` queries `'tinytext'` in `MYSQL_STRING_COLUMNS_SQL`, but `UNBOUNDED_TYPES` contains only `text`, `mediumtext`, `longtext`, and `json` (pre-existing behavior); verify whether `tinytext` should be treated as bounded or unbounded if any column ever uses it.
- `UserServiceTest.kt` wraps `sut.updateUser(request)` in `runCatching` in the happy-path batch test (verifications still execute, though an unexpected failure after `saveAll` would be swallowed); the real integration path is covered by `PreferenceBatchAcceptanceTest`.
