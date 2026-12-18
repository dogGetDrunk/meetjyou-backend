# 부하 테스트 가짜 데이터 적재와 정리

- 상태: 수동 실행. 운영 DB에서는 부하 측정 회차마다 사람 승인을 받거나 사람이 직접 실행
- 도구: Gradle 태스크 `loadtestData`, 코드 `src/loadtestData/` (JDBC만 사용, 앱 밖에서 실행). 보내는 SQL은 모두 `src/loadtestData/resources/loadtestdata/*.sql` 에 있음. `report.sql` 과 `analyze-tables` 는 틀이라 표 이름, 키 칸, `closure.sql` 의 조건만 채워 넣음. `(:list)` 는 값 개수만큼의 `?` 로 바뀜. 코드 안에서 SQL 문장을 만들지 않는 것은 `LoadtestDataSqlLocationTest` 가 지킴
- 작성: 2026-12-07. 출처 태스크 `20261207-loadtest-seed-cleanup`, 에픽 `20261207-loadtest-improvement-loop`
- 비밀값(DB 비밀번호, 서버 주소, 접속 키)은 이 문서에 쓰지 않음(공개 레포)

## 1. 무엇이 가짜 데이터인가

- 가짜 사용자: 소셜 계정 제공자가 KAKAO이고 외부 ID가 `loadtest-` 로 시작하는 계정. 실제 카카오 ID는 숫자라 겹치지 않음. 고정 부하 테스트 계정 `loadtest-synthetic`, 계정 묶음 발급 계정, 적재 도구가 만든 `loadtest-seed-<번호>` 가 모두 여기에 속함
- 가짜 데이터: 가짜 사용자가 소유한 행과, 그 행에 딸린 행 전부
  - 파티는 방장 칸이 없어서, HOST 멤버십이 가짜 사용자인 파티와 작성자가 가짜 사용자인 모집글의 파티를 가짜로 봄
  - 가짜 파티의 채팅방, 메시지, 참여자, 멤버십, 신청, 파티 계획서와 그 장소(파티가 가진 사본, `party_plan` 과 `party_plan_marker`), 모집글과 모집글에 딸린 행(동행 조건, 조회 수, 조회 기록)
  - 가짜 사용자의 계획서와 마커, 계정 행(소셜 계정, 선호도, 약관 동의, 알림 설정, 리프레시 토큰, 푸시 토큰, 알림, 알림 outbox, 멱등 키), 사용자 행 자체
  - 가짜 사용자가 실제 파티, 방, 글에 남긴 행(신청, 나간 멤버십, 메시지, 참여자, 조회 기록)
- 실제 사용자가 가짜 파티에 남긴 행(신청, 메시지 등)도 가짜 부모와 함께 지워짐. `plan` 과 `cleanup` 이 표별로 따로 세어 보여 줌(`real-owned` 칸). 0이 아니면 측정 중 팀 공지가 지켜지지 않은 것

## 2. 접속 정보와 권한

- 환경 변수로만 받음: `LOADTEST_DB_URL`(JDBC URL), `LOADTEST_DB_USER`, `LOADTEST_DB_PASSWORD`
- 필요한 권한: 대상 스키마의 SELECT, INSERT, UPDATE, DELETE, CREATE TEMPORARY TABLES. 적재 끝의 크기 측정은 `ANALYZE TABLE` 을 씀(SELECT와 INSERT 권한)
- `--confirm <DB 이름>` 이 접속한 DB 이름(`DATABASE()`)과 같아야 `seed` 와 `cleanup` 이 씀. 없거나 다르면 아무것도 쓰지 않고 종료 코드 1

```bash
export LOADTEST_DB_URL='jdbc:mysql://<host>:<port>/<db>'
export LOADTEST_DB_USER='<user>'
export LOADTEST_DB_PASSWORD='<password>'

./gradlew loadtestData --args="plan"
./gradlew loadtestData --args="seed --users 12000 --confirm <db>"
./gradlew loadtestData --args="cleanup --confirm <db>"
```

- 종료 코드: 0 성공, 1 거부나 확인 실패, 2 사용법이나 접속 설정 오류

## 3. 실행 순서

### 적재

1. 운영 DB 백업이 최신인지 확인(`docs/ops/db-backup-plan.md`). 백업은 재해 복구용이고, 정리를 백업 복원으로 대신하지 않음(그사이 실제 데이터가 사라짐)
2. 팀에 공지: 측정 기간과, 그동안 가짜 글과 파티를 건드리지 말 것
3. `plan` 으로 남은 가짜 데이터가 없는지 확인. 이전 회차 잔여가 있으면 먼저 `cleanup`
4. 버퍼 풀 크기와 현재 데이터 크기 확인(4절)으로 `--users` 를 정함
5. `seed --users N --confirm <db>` 실행. `N` 은 4의 배수
   - 거부되는 경우(아무것도 쓰지 않음): `loadtest-seed-` 계정이 이미 있음(먼저 `cleanup`), 닉네임 접두 후보 26개가 모두 기존 닉네임과 겹침
6. 출력의 적재 행 수, 걸린 시간, 늘어난 크기와 버퍼 풀 크기를 회차 기록에 남김

### 정리

1. 부하 발생기를 멈추고 채팅 연결(STOMP)을 모두 닫음
2. 마지막으로 발급한 가짜 토큰이 만료될 때까지 기다림. 부하 테스트 토큰 수명은 기본 5분(`LOAD_TEST_TOKEN_TTL_MILLIS`), 앱의 인증 사용자 캐시는 5초(`AuthenticatedUserCache.TTL`)
   - 이유: 도구는 앱 밖에서 사용자 행을 일괄 삭제해서 앱의 캐시 무효화를 거치지 않음. 토큰이 살아 있는 동안 지우면, 캐시에 남은 지워진 사용자가 잠깐 인증될 수 있음
3. `plan` 으로 지울 행 수와 `real-owned` 를 확인
4. `cleanup --confirm <db>` 실행
5. 출력이 `cleanup verified` 로 끝나는지 확인(5절에서 보고서 읽는 법)

### 정리가 거부될 때 (아무것도 지우지 않음)

- `schema guard: undeclared foreign key ...`: 정리 대상 표를 가리키는 외래키가 새로 생김. 도구의 `SchemaGuard` 에 선언하고 정리 순서와 테스트를 고친 뒤 다시 실행
- `blocker: ... synthetic user is a JOINED member of a real party`: 가짜 사용자가 실제 파티에 참여 중. 지우면 그 파티의 인원 수가 틀어지므로 사람이 처리 방법을 정함(예: 앱으로 탈퇴 처리)
- `blocker: ... real party links a synthetic plan`, `... real post links a synthetic plan`: 실제 파티나 글의 옛 연결 칸(`party.plan_id`, `post.plan_id`)이 가짜 계획서를 가리킴. 앱은 이제 이 칸을 쓰지 않으니(파티는 자기 사본을 가짐) 사본 전환 전의 잔여 행. 사람이 연결을 정리한 뒤 다시 실행. 옛 칸을 지우는 마이그레이션 때 이 두 검사도 같이 없앰

### 중간에 끊겼을 때

- 정리는 파티 묶음(기본 50개)과 사용자 묶음(기본 200명)마다 한 트랜잭션. 끊겨도 파티나 사용자 단위로 통째로 남으므로 같은 명령을 다시 실행하면 나머지를 찾아 지움
- 적재도 그룹 묶음(기본 25그룹, 100명)마다 한 트랜잭션. 끊기면 `cleanup` 으로 지우고 처음부터 다시 적재

## 4. 버퍼 풀과 데이터 크기 확인

```sql
-- 버퍼 풀 크기(MB)
SELECT @@innodb_buffer_pool_size / 1024 / 1024 AS buffer_pool_mb;

-- MySQL 8은 information_schema.TABLES 의 크기 통계를 기본 하루(information_schema_stats_expiry) 캐시함.
-- 새로 읽으려면 같은 세션에서 아래 두 줄을 먼저 실행. ANALYZE TABLE 은 표 정의 캐시를 비우므로 트래픽이 낮을 때 실행
SET SESSION information_schema_stats_expiry = 0;
ANALYZE TABLE chat_message, post_view_logs, user_preference, marker, `user`, plan, party, post;

-- 표별 데이터 + 인덱스 크기(MB)
SELECT table_name, ROUND((data_length + index_length) / 1024 / 1024, 1) AS mb
FROM information_schema.TABLES
WHERE table_schema = DATABASE()
ORDER BY mb DESC;

-- 버퍼 풀 적중률: 측정 전후 두 번 읽어 차이로 계산. 적중률 = 1 - (reads 증가분 / read_requests 증가분)
SHOW GLOBAL STATUS LIKE 'Innodb_buffer_pool_read%';
```

- `Innodb_buffer_pool_read_requests` 는 논리 읽기, `Innodb_buffer_pool_reads` 는 버퍼 풀에 없어서 디스크에서 읽은 횟수
- 로컬 측정(2026-12-07, Mac의 Docker MySQL 8.0.41, 버퍼 풀 128MB): `--users 12000` (기본 메시지 200개) → 932,779행, 286.0MB, 69.3초(13,453행/초, 4.12MB/초). 같은 데이터의 `cleanup` 은 Gradle 시작을 포함해 85초, `plan` 은 19초. 운영은 네트워크를 거치므로 더 느릴 것 `[추정]`

## 5. 정리 보고서 읽는 법

- 정리 전 표: 표별 가짜 행(`synthetic`), 실제 사용자가 만든 가짜 행(`real-owned`), 실제 행(`real`)
- 정리 후 표: 표별 남은 가짜 행(`synthetic`, 0이어야 함), 정리 시작 때의 실제 행(`real before`), 그중 지금도 있는 행(`real present`, `real before` 와 같아야 함), 사라진 행(`real missing`, 0이어야 함), 정리 중 새로 생긴 실제 행(`real new`, 참고)
- 실제 행은 개수가 아니라 키로 비교함. 운영에서는 정리 중에도 실제 요청이 들어오므로, 개수로 비교하면 실제 사용자의 새 행이 잘못 지운 행을 가리거나 정상 실행을 실패로 만듦
- `real missing` 이 0이 아니면 종료 코드 1과 함께 그 행의 키(최대 20개)를 출력함. 정리 중 실제 사용자가 직접 지운 행일 수도 있으니, 키로 앱 로그와 대조해 사람이 판단

## 6. 지울 수 없는 잔여 (감수)

- AUTO_INCREMENT 번호 건너뜀: 지운 행의 ID는 다시 쓰이지 않음
- DB 파일 크기: InnoDB는 행을 지워도 파일을 줄이지 않음(빈 페이지는 재사용됨)
- binlog와 백업: 적재와 정리 기록이 보관 기간 동안 남음
- 이미지 PAR: 측정 중 발급된 OCI PAR은 만료될 때까지 남음. 적재 데이터에는 이미지가 없음
- Discord 알림: 측정 중 발생한 운영 알림
- 실제 글의 조회 수: 가짜 사용자가 실제 글을 조회해 오른 값은 원래 값을 알 수 없어 되돌리지 않음(조회 기록 행은 지워짐)
- 실제 멤버의 `user_party.last_read_message_id`: 지워진 가짜 메시지 번호를 가리킬 수 있음(외래키 없음)
- 실제 사용자에게 간 알림: 가짜 사용자의 행동이 만든 알림과 알림 outbox 행은 받는 실제 사용자의 행이라 지우지 않음(`notification.reference_id`, `notification_outbox.data_json` 은 외래키가 아님)

## 7. 알려진 한계

- 스키마 가드는 외래키만 봄. 외래키 없이 사용자나 가짜 행을 가리키는 칸(위 잔여의 칸들, `idempotency_key.resource_uuid`)은 새로 생겨도 잡지 못함
- 정리 시작 때 실제 행의 키를 메모리에 모두 읽음. 실제 데이터가 아주 커지면 메모리 사용량을 다시 봐야 함
- 규칙 검사(`ConventionTest`)는 이 도구를 검사하지 않음: Konsist가 이름에 "test"가 들어간 source set을 테스트 코드로 봄. detekt는 검사함
