# Spec

## 요구사항

### REQ-001 컨텍스트마다 다른 H2 DB (AC1, AC2, AC3)

- 요구사항: `src/test/resources/application-test.yml` 의 `spring.datasource.url` 을 `jdbc:h2:mem:${random.uuid};MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE` 로 바꿈. `ddl-auto: create-drop` 유지
- `${random.uuid}` 는 속성을 읽을 때마다 새 값이 됨. DB 이름은 항상 떠 있는 `DataSource` 의 연결 메타데이터에서 얻고, 속성에서 읽지 않음
- 수용 기준: `test` 프로필의 컨텍스트 2개가 서로 다른 DB를 쓰고, 하나를 닫아도 남은 쪽의 테이블과 행이 그대로. 새로 뜬 컨텍스트에는 `region` 초기 데이터가 있음
- 수용 테스트 ID: AT-001(닫아도 유지), AT-002(행이 안 보임), AT-003(다시 띄우면 채워짐)
- 테스트: 새로 만듦. 기존 테스트에는 컨텍스트 2개를 직접 띄우고 닫는 것이 없음

### REQ-002 평소 `test` 의 컨텍스트 캐시 상한 8 (AC4, AC5, AC6)

- 요구사항: `build.gradle.kts` 의 `test` 작업에만 시스템 속성 `spring.test.context.cache.maxSize=8`. `dockerTest` 와 `gatlingTest` 에는 걸지 않음(dockerTest는 스펙마다 MySQL DB가 따로이고 컨텍스트가 적음). 힙 `1g` 유지
- 수용 기준: 측정 설정이 없는 JVM에서 `ContextCacheUtils.retrieveMaxCacheSize()` 가 8. 측정 JVM(시스템 속성 `meetjyou.measurement` 가 있음)에서는 8 대신, 시스템 속성 `spring.test.context.cache.maxSize` 로 넘어온 값과 같은지만 봄(건너뛴 테스트는 빌드 실패이므로 skip은 쓰지 않음)
- 수용 테스트 ID: AT-004. AC5와 AC6은 `analysis/measure.sh` 전체 실행으로 확인. 최종 실행은 DB 주소와 상한을 밖에서 주지 않고 커밋된 설정만 씀. 기록할 것: 적용된 상한, 서로 다른 실제 DB 이름 2개 이상, 캐시 크기 8 이하, 전체 GC 1회 이상과 그 뒤 최댓값 512MB 이하, 메모리 부족 0, 실행 시간
- 테스트: 새로 만듦. 상한을 읽는 기존 테스트 없음

### REQ-003 측정 실행의 상한과 DB 초기화 유지 (AC10, AC12)

- 요구사항
  - `measurementSystemProperties` 가 상한을 항상 명시: `-PtestContextCacheMax` 가 있으면 그 값, 없으면(0) Spring 기본값 32. Kover에서 REQ-002의 8을 덮음. `-PmeasurementSettings=off` 는 평소와 같은 8
  - `ddl-auto` 를 `create` 로 바꾸던 우회와 `-PtestContextCacheDdl` 삭제: DB가 나뉘어 이유가 사라짐
  - `meetjyou.measurement.h2ResetUrl` 삭제. `MeasurementH2ResetListener` 는 `MeasurementContextRegistry.RESET_ENABLED` 일 때 켜지고, `h2DataSources()` 가 주는 DB만 비움. 표시 문구(`MEASUREMENT_H2_RESET_*`)는 그대로
  - 사라진 전제를 말하는 주석(공유 DB, 상한 없음, 31개)을 고침
- `h2DataSources()` 는 이미 닫힌 컨텍스트를 뺌(코드로 확인). 이 동작을 유지함
- 수용 기준: Kover에서 적용된 상한 32(캐시 통계 로그의 `maxSize`), PIT의 변이 없는 기준 실행 실패 0(PIT 로그의 기준 실행 결과 줄). 상한을 일부러 낮춘 Kover 실행(`-PtestContextCacheMax=2`, 설정 3개 이상)에서도 초기화 실패 표시 0. Kover로 H2 통합 테스트 클래스 2개 이상, PIT로 작은 대상 1개를 돌려 `MEASUREMENT_H2_RESET_DATABASE` 에 실제 DB 이름, `MEASUREMENT_H2_RESET_TABLES` 1 이상, `MEASUREMENT_H2_RESET_FAILED` 0
- 테스트: 자동 테스트 없음(측정 JVM에서만 켜짐). 실행 기록으로 확인

### REQ-004 테스트 서버는 `127.0.0.1` 에만 (AC7, AC8, AC9)

- 요구사항: `application-test.yml` 에 `server.address: 127.0.0.1`, `management.server.address: 127.0.0.1`. 이 파일을 읽는 dockerTest에도 적용됨. 운영 설정은 그대로
- 수용 기준: 무작위 포트로 뜬 앱 서버와 관리 서버의 소켓 주소가 루프백. `127.0.0.1` 의 쓰는 중인 포트를 지정하면 `PortInUseException` 으로 기동 실패. `application.yml` 과 `application-release.yml` 에는 두 속성이 없음
- 수용 테스트 ID: AT-007, AT-008, AT-009
- 테스트: 새로 만듦. 기존 `ActuatorSecurityIntegrationTest` 는 관리 서버의 응답만 보고 주소는 보지 않음

### REQ-005 이름을 정한 H2 DB를 서로 다른 컨텍스트가 함께 쓰면 기동 실패 (AC13)

- 요구사항: `src/test/java/com/dogGetDrunk/meetjyou/support/H2DatabaseOwnership.kt` 에 `ApplicationContextInitializer` 를 두고 `src/test/resources/META-INF/spring.factories` 로 등록. 컨텍스트가 뜰 때 `spring.datasource.url` 이 `jdbc:h2:mem:` 이면 DB 이름과 컨텍스트를 기록하고, 아직 살아 있는 다른 컨텍스트가 같은 이름을 쓰면 `IllegalStateException`. 순서는 검사 먼저, 기록은 그다음이고 거절한 컨텍스트는 기록하지 않음. 닫혔거나 기동에 실패한 컨텍스트는 이름을 놓음. 무작위 이름(`${random.`)과 이름 없는 주소(`jdbc:h2:mem:`)는 검사하지 않음
- 이름 비교: `;` 앞까지, 대소문자 구분(H2 2.3.232에서 `abc` 와 `ABC` 가 다른 DB임을 실행으로 확인)
- 수용 기준: 두 번째 기동이 DB 이름이 든 메시지로 실패. 첫 번째를 닫으면 뜸. 이름을 정한 컨텍스트가 다른 이유로 기동에 실패한 뒤에도 같은 이름의 새 컨텍스트가 뜸
- 수용 테스트 ID: AT-013
- 테스트: 새로 만듦. 기존 테스트에는 이 검사가 없음

## 확정 인터페이스

### 테스트가 쓰는 표면

- 컨텍스트 띄우기: `SpringApplicationBuilder(<앱 클래스>)` + `test` 프로필 + 외부 서비스 가짜 빈, 또는 `@SpringBootTest`. 두 방법 모두 `spring.factories` 의 initializer가 적용됨. `SpringApplicationBuilder` 는 포트를 정해 주지 않으므로 `server.port=0`, `management.server.port=0` 을 줌(AT-008은 검사할 포트만 고정하고 다른 쪽은 0)
- 상한: 시스템 속성 `spring.test.context.cache.maxSize`
- 측정 JVM 표시: 시스템 속성 `meetjyou.measurement`(값이 있으면 측정 실행)
- 충돌 오류: `IllegalStateException`, 메시지에 `jdbc:h2:mem:<이름>` 포함

### API 시그니처·DTO, DB 스키마

- 변경 없음

## 마일스톤

1. 수용 테스트 작성(별도 세션), 빨간불 확인
2. REQ-001, 002, 004, 005
3. REQ-003과 `CLAUDE.md` 테스트 규칙 한 줄(H2 DB 이름을 직접 정하지 않음, 상한 8의 이유)
4. 전체 측정(AC5, AC6), Kover와 PIT 확인(AC10, AC12), 게이트
5. `result.md` 에 실제 실행 시간. PR로 #376과 #375를 닫고, #375에는 12-10 실패의 원인이 추정이라는 댓글을 남김
