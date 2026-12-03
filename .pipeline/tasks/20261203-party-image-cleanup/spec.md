# Spec

> 근거: 승인된 `intent.md`. 경로 접두사 `M` = `src/main/java/com/dogGetDrunk/meetjyou`, `T` = `src/test/java/com/dogGetDrunk/meetjyou`.

## 요구사항

### REQ-001 삭제 경로 3곳이 지운 이미지 소유자를 커밋 후 이벤트로 알림

- 요구사항
  - 새 이벤트 `DeletedImageOwnersEvent(partyUuids: Set<UUID>, postUuids: Set<UUID>)` (`M/image/cleanup/`)
  - `PartyService.deleteParty`: 삭제한 파티 uuid와, 모집글이 있었으면 그 uuid를 발행(기존 `publisher` 사용). 404, 403, 409로 끝나면 발행 안 함
  - `PostService.deletePost`: 삭제한 모집글 uuid 발행. 발행기는 기존 `postReadTransaction` 과 같은 setter 주입(`@set:Autowired`)으로 받아 생성자 13곳의 테스트 생성 코드를 건드리지 않음
  - `PartyBulkDeleter.deleteAll`: 삭제한 파티 uuid 전부와 모집글 uuid 전부를 한 이벤트로 발행(생성자에 `ApplicationEventPublisher` 추가). 파티가 비면 발행 안 함
  - 파티 이미지 상태(`INHERITED`, `CUSTOM`, `NONE`)와 무관하게 항상 발행: 확정 API 없이 올라간 파일도 지우고, 없는 파일 삭제는 404 성공 처리
- 수용 기준
  - 위 세 경로의 정상 삭제마다 지운 uuid가 정확히 담긴 이벤트 1건, 실패 경로는 0건
- 수용 테스트 ID: AT-001
- 테스트
  - `T/party/DeletePartyTest` 고침: 기존 4개 케이스에 이벤트 검증 추가(모집글 있음 → 파티와 모집글, 레거시 → 파티만, 404와 409 → 발행 없음). 같은 동작의 기존 케이스라 새 테스트 불필요. 403(파티장 아님) 케이스는 기존 스펙에 없어 추가(C-r1-03)
  - `T/post/PostHostAuthorizationTest` 고침: 이미 `deletePost` 를 부르는 케이스에 성공 시 발행, 403 시 미발행 검증 추가
  - `PartyBulkDeleter` 는 AT-002의 나가기 API와 탈퇴 통합 케이스로 확인(단위 테스트가 없고 생성자만 바뀜). 여러 파티가 한 이벤트로 묶이는지, 지울 파티가 없으면 발행이 없는지 포함(C-r1-03). dockerTest 2곳(`PartyAggregateDeadlockDockerTest`, `WithdrawalPartyExitFreshReadDockerTest`)은 생성자 인자만 추가

### REQ-002 커밋 후 비동기 즉시 삭제

- 요구사항
  - `DeletedImageCleanupListener` (`M/image/cleanup/`): `@TransactionalEventListener(phase = AFTER_COMMIT)` 로 이벤트를 받아 전용 실행기에 작업 제출. `fallbackExecution` 은 끔(발행처 3곳 모두 트랜잭션 안, 트랜잭션 밖 발행은 실수)
  - 작업: 파티 uuid마다 `PartyImgService.deletePartyImg`, 모집글 uuid마다 `PostImgService.deletePostImg`(기존 메서드, 원본과 썸네일, 404 성공, 실패는 `OracleObjectStorageService` 가 error 로그). 작업 안 예외는 잡아서 warn 로그(실행기 스레드가 죽지 않게)
  - 실행기: 스레드 1개, 대기열 상한 상수(1000)의 `ThreadPoolExecutor`, 스레드 이름 접두사 `image-cleanup-`. Spring 빈으로 등록하지 않음(Executor 빈이 생기면 Boot 기본 `applicationTaskExecutor` 가 꺼짐, `PlaceImportService` 와 같은 이유). 대기열이 차면 제출을 버리고 warn 로그(일일 정리가 처리). `@PreDestroy` 에서 `shutdown`
  - 단일 스레드라 제출 순서대로 실행됨(AT-002의 롤백 검증이 이 순서에 기댐)
  - 테스트용 `internal fun awaitIdle(timeout: Duration): Boolean`: 실행기에 표지 작업을 넣고 끝날 때까지 대기(C-r1-05)
- 수용 기준
  - 파티 삭제 API, 모집글 삭제 API, 나가기 API(혼자인 파티장)의 커밋 후 해당 원본과 썸네일 삭제가 요청 스레드가 아닌 `image-cleanup-` 스레드에서, 트랜잭션 없이 호출됨
  - 롤백된 트랜잭션에서 발행된 이벤트는 삭제를 일으키지 않음
  - OCI 삭제 호출이 막혀 있는 동안에도 삭제 API는 성공 응답을 돌려주고, 그 시점 커넥션 풀의 활성 커넥션은 0
- 수용 테스트 ID: AT-002
- 테스트: 새 `T/image/cleanup/DeletedImageCleanupIntegrationTest`. 기존 테스트로 못 하는 이유: 커밋 후 다른 스레드에서의 OCI 호출과 커넥션 점유를 실제 Spring 트랜잭션, Hikari 풀과 함께 보는 테스트가 없음(`ImageParConnectionIntegrationTest` 는 요청 스레드의 동기 호출만 봄). 컨텍스트 캐시 공유를 위해 `ImageParConnectionIntegrationTest` 와 같은 어노테이션(`EXTERNAL_CALL_H2_URL`, `ExternalCallTestConfig`, 같은 `@MockBean` 목록) 사용
  - 파티 삭제 API: 파티와 모집글 원본, 썸네일 4건 삭제, 스레드 이름, 트랜잭션 없음. 이 케이스의 모집글은 자식 행 없이 저장(H2 스키마에는 MySQL `V14`, `V16` 의 `ON DELETE CASCADE` 가 없음)
  - 모집글 삭제 API: 모집글 원본, 썸네일 2건
  - 나가기 API(혼자인 파티장, 파티 삭제): 파티와 모집글 4건
  - 탈퇴(혼자인 파티 2개, 한쪽만 모집글): 파티 2개와 모집글 1개의 6건 삭제(C-r1-03). 한 이벤트로 묶이는지는 `PartyBulkDeleter.deleteAll` 의 발행 1회로 코드에서 확인
  - 탈퇴(멤버로만 속한 파티): 삭제 호출 0건(C-r1-03)
  - 매 케이스 끝에 `awaitIdle` 로 실행기를 비우고, latch는 `finally` 에서 해제(C-r1-05)
  - 롤백: `TransactionTemplate` 안에서 uuid X 이벤트 발행 후 rollback-only, 이어서 커밋되는 트랜잭션에서 uuid Y 발행 → Y 삭제가 보인 뒤 X 삭제가 없음을 확인
  - 막힌 OCI: 삭제 stub이 latch로 대기하는 동안 HTTP 응답 204(또는 기존 성공 코드) 수신, 그 시점 `activeConnections == 0`, latch 해제 후 삭제 호출 확인

### REQ-003 OCI 객체 목록 조회

- 요구사항
  - `OracleObjectStorageService.listObjectNames(prefix: String, start: String?): ObjectNamePage(names: List<String>, nextStart: String?)`
  - `ListObjectsRequest` 에 namespace, bucket, prefix, start, limit(상수 1000), fields `name` 만
  - 예외는 감싸지 않고 그대로 던짐(호출부인 정리 작업이 잡아 알림)
- 수용 기준: 요청 인자(prefix, start, limit)가 그대로 전달되고 응답의 이름 목록과 `nextStartWith` 가 그대로 돌아옴
- 수용 테스트 ID: AT-003
- 테스트: `T/cloud/oracle/OracleObjectStorageServiceTest` 고침(같은 클래스의 새 동작이라 기존 스펙에 케이스 추가)

### REQ-004 일일 고아 정리

- 요구사항
  - `OrphanImageSweepScheduler` (`M/image/cleanup/`): `@Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")`(탈퇴 정리 04:00 다음). 비`@Transactional`
  - 대상: 파티(`image/party/`, 존재 확인 `ImageOwnerRepository.findExistingPartyUuids`), 모집글(`image/post/`, `ImageOwnerRepository.findExistingPostUuids`). 접두사는 `ImageTarget` 에서 얻은 상수로, 다른 접두사는 조회하지 않음
  - 페이지마다: 이름 → uuid 파싱. 파싱은 이름에서 접두사와 마지막 `-` 사이를 UUID로 읽고, 그 uuid로 해당 소유자의 `ImageTarget`(원본, 썸네일) 이름을 다시 만들어 원래 이름과 같을 때만 인정. 다르면 건너뜀(skipped)
  - 페이지당 존재 확인 쿼리 1회: `@Query("SELECT p.uuid FROM Party p WHERE p.uuid IN :uuids")`, 모집글도 같은 형식. 빈 목록이면 쿼리 안 함
  - 존재하지 않는 uuid의 이름만 `deleteObject`(404 성공), 결과 false면 실패 목록에 추가
  - 실행 중 예외(목록 조회, DB 조회): 잡아서 그 실행 중단, 그때까지 한 삭제는 유지
  - 알림: 실행 끝에 실패가 있거나 중단됐으면 `DiscordAlertService.sendOperationalAlert` 1건(source `OrphanImageSweepScheduler`, 실패 수, 중단 원인 예외 클래스, 실패 객체 이름 앞 20개). 둘 다 없으면 알림 없음
  - 로그: 실행 끝에 읽은 수, 고아 수, 삭제 수, 실패 수, 건너뛴 수 info
  - 한 메서드 30줄 상한: 페이지 처리, 소유자별 처리, 알림을 private 헬퍼나 작은 값 객체로 분리
- 수용 기준
  - DB에 없는 파티와 모집글 uuid의 원본, 썸네일만 삭제, 있는 uuid는 이미지 상태와 무관하게 유지
  - 형식이 다른 이름은 삭제 안 함, 대상 접두사 밖은 조회조차 안 함
  - 존재 확인 쿼리 수 = 비어 있지 않은 페이지 수
  - 실패 있음 → 알림 1건, 없음 → 0건, 실패한 이름은 다음 실행에서 다시 삭제 시도
  - 목록 조회나 DB 조회 예외가 메서드 밖으로 나가지 않고 알림 1건
- 수용 테스트 ID: AT-004
- 테스트
  - 새 `T/image/cleanup/OrphanImageSweepSchedulerTest`(단위, mockk). 기존 테스트로 못 하는 이유: 새 클래스. 케이스: 고아 삭제와 존재 유지, 형식 오류 건너뜀, 조회 접두사가 두 개뿐, 두 페이지 → 쿼리 2회, 삭제 실패 → 알림 1건과 다음 실행 재시도, 실패 없음 → 알림 0건, 목록 조회 예외 → 알림 1건과 예외 미전파, `findExistingPartyUuids` 예외 → 알림 1건, 예외 미전파, 그 페이지 삭제 없음(C-r1-04)
  - `DeletedImageCleanupIntegrationTest` 에 실제 H2 저장소로 정리 1회 실행 케이스 추가: 존재하는 파티와 모집글, 삭제된 uuid가 섞인 목록 stub → 고아만 삭제(`@JdbcTypeCode` VARCHAR uuid 바인딩까지 확인)

### REQ-005 문서

- 요구사항: `PartyBulkDeleter` KDoc 의 "not deleted here ... (open follow-up)" 문구와 `.claude/rules/party.md` 의 "Open follow-up: a deleted party's and post's images stay in Object Storage" 를 즉시 삭제(커밋 후, 비동기)와 일일 정리 설명으로 교체. `party.md` 의 Testing 줄에 새 테스트 이름 추가
- 수용 기준: 남은 "open follow-up" 문구 없음
- 수용 테스트 ID: AT-005
- 테스트: 해당 없음(문서), 리뷰로 확인

## 확정 인터페이스

### API 시그니처와 DTO

- HTTP API 변경 없음
- `data class DeletedImageOwnersEvent(val partyUuids: Set<UUID>, val postUuids: Set<UUID>)`
- `data class ObjectNamePage(val names: List<String>, val nextStart: String?)`
- `fun OracleObjectStorageService.listObjectNames(prefix: String, start: String?): ObjectNamePage`
- `interface ImageOwnerRepository : Repository<Party, Long>`(`M/image/cleanup/`): `findExistingPartyUuids(uuids: Collection<UUID>): List<UUID>`, `findExistingPostUuids(uuids: Collection<UUID>): List<UUID>`
- `fun OrphanImageSweepScheduler.sweep()` (스케줄 진입점)

### DB 스키마

- 변경 없음

## 마일스톤

1. REQ-003 목록 조회와 저장소 조회
2. REQ-001 이벤트 발행, REQ-002 리스너와 실행기
3. REQ-004 일일 정리
4. REQ-005 문서, 전체 gate
