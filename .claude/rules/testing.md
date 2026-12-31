---
description: Test databases (dockerTest, H2) and the scope of the convention checks — loaded only when working in src/test/ or src/dockerTest/
paths:
  - "src/test/**"
  - "src/dockerTest/**"
---

# Tests

## Test databases
- dockerTest runs one MySQL container per test JVM (`SharedMySql`) and gives each spec its own new database: a spec takes a database, not a container (only `LoadtestSeedDockerTest` starts its own, for its small buffer pool), and never shares a database with another spec
- H2 tests: every Spring context gets its own database (`application-test.yml`), so the `test` task's context cache cap of 8 can close contexts safely. Don't name an H2 database in a test; a name that two live contexts share fails at start-up (`H2DatabaseOwnership`)

## Scope of the convention checks
- Repository call in a loop (`ConventionTest`): follows functions of the same file by name, so two overloads count as one. Not caught: a call that goes through another file, and a method reference (`ids.map(repository::find)`). Deliberate calls are listed with their reason in `LOOP_CALL_REASONS`; an entry that matches nothing fails
- Korean comment (`ConventionTest`): two or more Korean words in a row outside quotes, production Kotlin only. Not caught: a single Korean word. Official names are listed in `OFFICIAL_KOREAN_NAMES`
- Unique constraint name (`ConventionTest`): every `UniqueConstraint` on an entity has a name, and every name mapped to a 409 (`UniqueConstraintConflicts`, `UserUniqueConstraints`) is declared on an entity, except those only MySQL can express (`MYSQL_ONLY_CONSTRAINTS`). `UniqueConstraintConflictsDockerTest` (`dockerTest`) checks that every name declared on an entity, mapped or not, is a unique index in the Flyway schema
