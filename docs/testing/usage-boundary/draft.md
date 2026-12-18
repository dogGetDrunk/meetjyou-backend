# 테스트 작성 지시 두 칸 초안 (확인 실험 전, 고정본)

> 2026-12-18 작성. 근거: `docs/testing/oracle-separation-experiment.md` 의 중립 지침 대조 실험(결함을 잡은 파일 7/8 → 1/9).
> 이 파일은 확인 실험이 끝날 때까지 고치지 않음. 실험은 아래 "지시 본문"을 그대로 씀.

## 무엇을 확인하려는가

- 대조 실험에서 테스트가 결함을 놓친 방식은 두 가지였음: 단위의 출력이 실제로 쓰이는 방향(요청 DTO가 다시 직렬화되어 해시됨)을 검사하지 않음, 저장을 실제 DB가 아닌 H2에서 검사함
- 두 칸은 그 두 방식을 일반화한 것: ① 출력이 어디로 가는가 ② 저장이 있으면 운영과 같은 DB
- 이 초안을 쓴 세션은 확인 실험에 쓸 결함을 보지 않았음. 본 실험의 경계 문구는 결함을 알고 썼다는 한계가 있었고, 이번에는 그 한계를 없애려고 작성자와 실험자를 나눔

## mortar에 들어갈 자리 (실험에서 효과가 확인되면)

- `mortar-spec.md` 의 `spec.md` 필수 항목("각 기준을 증명하는 테스트")에 두 칸 추가: 출력의 소비처 목록, 실제 DB 테스트 위치
- 실제 DB 테스트 위치는 프로젝트마다 다르므로 `.mortar/project.yaml` 에서 채움(이 레포는 `dockerTest`)
- 지금은 반영하지 않음

## 지시 본문 (에이전트용, 그대로 사용)

```text
Two required parts of the tests for this unit:

1. Where the unit's output goes.
   Before writing tests, list every consumer of the unit: each caller, and what it does with what the
   unit gives it (returns it in an HTTP response, serializes it for hashing, caching, messaging or
   logging, stores it, sends it to another service, compares it). For each consumer, write at least one
   test that uses the unit the way that consumer does, through the same real mechanism (the same
   serializer and its configuration, the same repository, the same framework entry point), and asserts
   what that consumer relies on. A type that the code reads from one format may be written back to it by
   a consumer: test every direction a consumer uses, not only the one the unit's own code shows.

2. The real database, when the unit persists or reads data.
   At least one test runs against the same database engine and schema as production
   ({REAL_DB_TEST_LOCATION}), not only against an in-memory database whose schema is generated from the
   entity mappings. Differences between an entity mapping and the real column (type, length,
   nullability, constraint names, generated values) show only there. Write and then read back every
   mapped field at least once.
```

- `{REAL_DB_TEST_LOCATION}` 의 이 레포 값: `the dockerTest source set: MySQL 8.0 through Testcontainers, schema from the Flyway migrations, SharedMySql.newDatabase()`
