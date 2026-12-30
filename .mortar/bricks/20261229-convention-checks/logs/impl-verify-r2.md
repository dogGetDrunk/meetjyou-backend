## Closure

- V-r1-01: closed — `CLAUDE.md:121` now specifies that `ConventionTest` checks every entity `UniqueConstraint` has a name and every 409-mapped name in `UniqueConstraintConflicts` and `UserUniqueConstraints` is declared on an entity (excluding `MYSQL_ONLY_CONSTRAINTS`), matching `src/test/java/com/dogGetDrunk/meetjyou/convention/ConventionTest.kt:125` (`ConventionTest.kt:121-128`), and that `UniqueConstraintConflictsDockerTest` (`dockerTest`) verifies every name declared on an entity, mapped or not, is a unique index in the Flyway schema, matching `src/dockerTest/java/com/dogGetDrunk/meetjyou/common/UniqueConstraintConflictsDockerTest.kt:101` (`UniqueConstraintConflictsDockerTest.kt:101-106`, `UniqueConstraintConflictsDockerTest.kt:164-168`).

No defects found.
