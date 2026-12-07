# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 운영 DB에 버퍼 풀보다 큰 가짜 데이터를 넣고, 측정 뒤 가짜 소유 행만 사용자 행까지 지우는 도구를 앱 밖 Kotlin 도구(`loadtestData` source set, Gradle 태스크 `loadtestData`)로 만듦
- 정리는 실제 행을 개수가 아니라 키로 비교해, 측정 중 들어온 실제 요청과 도구의 잘못된 삭제를 구분함
- 로컬 실측(Docker MySQL 8.0.41, 버퍼 풀 128MB): `seed --users 12000` → 932,779행, 286.0MB, 69.3초(13,453행/초). 버퍼 풀의 2.2배. 같은 데이터의 `cleanup` 85초(Gradle 시작 포함), `cleanup verified`(가짜 0건, 사라진 실제 행 0건)
- 운영 실행은 범위 밖(회차 태스크에서 사람 승인으로)

## 변경 내용

- 도구 `src/loadtestData/`
  - 명령 셋: `plan`(미리보기, 쓰기 없음), `seed --users N`, `cleanup`. `seed` 와 `cleanup` 은 `--confirm <DB 이름>` 이 접속 DB와 같을 때만 씀
  - 가짜 정의: KAKAO 외부 ID `loadtest-` 계정이 소유한 행과 그 행에 딸린 행(소유 기준 닫힘), 세션 임시 표로 계산
  - 정리: 파티 묶음(기본 50개)마다, 사용자 묶음(기본 200명)마다 한 트랜잭션. 끊겨도 다시 실행하면 이어서 지움
  - 스키마 가드: 정리 대상 표를 참조하는 외래키 28개를 따라감 또는 차단으로 선언, 선언 안 된 외래키가 생기면 `plan` 과 `cleanup` 모두 거부
  - 차단 조건 셋(아무것도 지우지 않고 알림): 가짜 사용자가 실제 파티의 JOINED 멤버, 실제 파티나 실제 글이 가짜 계획서를 가리킴
  - 적재 모양: 4명 1그룹(방장 1 + 멤버 3, 멤버마다 ACCEPTED 신청), 이전 그룹 사용자의 PENDING 신청, 그룹당 메시지(기본 200개), 이전 10그룹 글 조회 기록. 닉네임 접두는 기존 닉네임과 겹치지 않는 첫 후보
  - SQL은 모두 `src/loadtestData/resources/loadtestdata/*.sql`, 코드는 표 이름과 조건만 채움
- 운영 절차 문서 `docs/ops/loadtest-data.md`: 가짜 정의, 권한, 적재와 정리 순서(토큰 만료 대기 포함), 거부 대처, 버퍼 풀과 크기 확인 쿼리, 보고서 읽는 법, 감수 잔여 목록, 알려진 한계
- `build.gradle.kts`: source set, Gradle 태스크, detekt 대상, dockerTest 클래스패스에 도구 출력 추가
- `ConventionTest`: 사용자 표 일괄 쓰기 규칙 옆에 이 도구가 Konsist 검사 밖인 이유를 주석으로
- 테스트 수(base와 비교, 없으면 0): 추가 20, 고침 0, 합침 0, 삭제 0
  - dockerTest 19개: `LoadtestCleanupDockerTest` 8, `LoadtestSchemaGuardDockerTest` 5, `LoadtestSeedDockerTest` 6
  - test 1개: `LoadtestDataSqlLocationTest`
  - `ConventionTest` 는 주석만 바뀜

## 비평 결정

- 1라운드 7건 모두 수용(`decisions.md`)
  - 스키마 가드를 표 단위에서 외래키 단위로, `plan` 도 가드 실행
  - 적재는 이전 그룹만 참조(트랜잭션 경계에서 없는 행을 가리키지 않게), 사용자 수 4의 배수
  - 실제 행 확인을 개수 비교에서 키 스냅숏 비교로
  - 실제 방에 남은 가짜 참여자 행을 사용자 단계 삭제에 추가
  - 크기 통계를 `ANALYZE TABLE` 과 세션 `information_schema_stats_expiry = 0` 뒤에 읽기
  - 멤버마다 ACCEPTED 신청 적재
  - 닉네임 접두를 실행 때 겹치지 않게 고르기

## 구현 후 검증

- 1라운드(검증 커밋 `17da6bc`): 2건, 모두 수용
  - V-r1-01: 정리 후 보고서에 표별 실제 행 수가 없음 → `real before`, `real present` 칸 추가, MySQL 테스트가 모든 표의 줄을 검사
  - V-r1-02: 표별 집계와 `ANALYZE TABLE` 문장이 코드 안에 있음 → `report.sql`, `seed.sql` 틀로 옮김. 같은 종류를 막는 `LoadtestDataSqlLocationTest` 추가, 고치기 전 6건으로 실패 확인
- 2라운드(검증 커밋 `62fc354`): 두 항목 모두 닫힘, `No defects found.`
- 실행 실패와 재시도: 1라운드 대기 명령이 세션 재시작으로 종료 코드 -1로 끝났지만 보고서는 저장돼 있었음. 재실행 없음

## gate 근거

- `agent-pipeline gate`(`./gradlew test build`, base `ef41e2f` 병합 뒤 커밋 `da576d7`): 종료 코드 0, `BUILD SUCCESSFUL in 3m 13s`, 테스트 193.8초
  - 경고 1: 기준 95.2초의 2.0배. 데몬 없이(`org.gradle.daemon=false`) 돌린 탓이 큼 `[추정]`. 첫 gate는 다른 세션의 샌드박스 데몬에 붙어 `fileHashes.lock` 권한 오류로 실패해 데몬을 껐음. `gate_reference` 는 바꾸지 않음
  - 경고 2: 검증 2라운드 유효(62fc354 뒤로 base만 바뀌었고 태스크 diff는 같음)
- 전체 dockerTest(1라운드 수정 뒤, base 병합 전): 45개 스위트, 테스트 239개, 건너뜀 0, 실패 0, 오류 0, `BUILD SUCCESSFUL in 7m 18s`
- 일부러 깨뜨린 확인: 사용자 단계에서 `chat_participant` 삭제를 빼면 정리 테스트가 외래키 오류로 실패, 원복. 스키마 가드는 DDL 네 가지(새 표에서 user, party, chat_room 참조, 기존 표에 새 칸)마다 거부. 도구 코드에 `!!` 를 넣어도 `ConventionTest` 는 통과(Konsist 범위 밖 확인, detekt는 검사)

## 핵심 결정과 기각한 대안

- 도구 형태: 앱 밖 Kotlin 단독 도구, SQL은 파일로 분리(사람 결정). 기각: SQL 파일과 셸 스크립트(실행할 SQL이 곧 승인한 SQL이라는 장점은 있으나 조각 반복과 안전 확인이 셸에 있어 CI 검증 밖), 앱 안 관리자 API(배포 필요, 관리자 권한 방식은 2026-12-05 기각). SQL 파일 분리의 장점은 `LoadtestDataSqlLocationTest` 로 지킴
- 가짜 사용자 행도 물리 삭제(사람 결정). 대가: 앱의 인증 캐시 무효화를 거치지 않으므로 마지막 가짜 토큰 만료 뒤에 실행해야 함(문서 정리 순서 2단계). 기각: 사용자 행만 남기기(정리 약속 "가짜 소유 행 0건"과 어긋남)
- 실제 행 확인은 키 스냅숏. 기각: 표별 개수 비교(측정 중 실제 사용자의 새 행이 잘못 지운 행을 가리거나, 정상 실행을 실패로 만듦)
- 정리 트랜잭션은 파티 묶음, 사용자 묶음 단위. 기각: 한 트랜잭션(수십만 행 삭제의 잠금과 undo가 운영 DB에 김), 표 단위 삭제(끊기면 부모 없는 반쪽 상태)
- 스키마 가드는 외래키 단위 선언. 기각: 표 단위 분류(기존 표에 새 외래키 칸이 생기면 못 잡음, 비평 C-r1-01)

## 에픽 기준 결과

- 에픽 `20261207-loadtest-improvement-loop` v1
- G1 (몫: 큰 데이터 단계 적재 도구, 소유 기준 정리 도구(가짜 소유 행 0건, 실제 행 불변 확인), 감수 잔여 목록, 운영 버퍼 풀 크기 확인 방법): 확인됨. 근거
  - 적재: `LoadtestSeedDockerTest` 가 버퍼 풀 8MB MySQL에 사용자 800명을 적재해 데이터 크기가 버퍼 풀보다 큼을 확인, 실제 키 불변, 늘어난 행 = 가짜 행. 로컬 12,000명 실측(버퍼 풀 128MB의 2.2배)
  - 정리: `LoadtestCleanupDockerTest` 가 모든 정리 대상 표 22개에 가짜, 실제, 섞인 행을 두고 청크 크기 1로 정리, 표별 가짜 0과 실제 키 불변 확인. 정리 중 실제 행 삭제를 트리거로 흉내 내 실패로 보고함을 확인
  - 감수 잔여 목록과 버퍼 풀, 크기 확인 쿼리: `docs/ops/loadtest-data.md` 4절, 6절
  - 운영 실행은 이 기준의 몫이 아님(로컬 확인). 운영 적재와 정리는 round-1에서 사람 승인으로

## 남은 후속 작업

- round-1(사람 승인): 운영 적재와 정리 첫 실행. 운영은 DB가 다른 클라우드(OCI)라 로컬 수치보다 느릴 것 `[추정]`. 첫 실행 시간과 `real-owned` 값을 회차 기록에 남김
- 도구 Kotlin 코드는 Konsist 규칙(`ConventionTest`) 밖: 이름에 "test"가 든 source set을 테스트 코드로 봄. detekt와 `LoadtestDataSqlLocationTest` 만 검사
- 검증 후속(1라운드): 작은 버퍼 풀 컨테이너가 마지막 `Then` 에서만 멈춤. 앞선 확인이 실패하면 JVM 종료까지 남음
- 검증 후속(1라운드): 고정물이 모든 정리 대상 표를 덮었는지 확인을 정리 뒤 `Then` 에서 함(AT-002는 "정리 전"). 기록 키는 삽입 때 고정이라 의미는 같고 위치만 다름
- 검증 후속(2라운드): `LoadtestDataSqlLocationTest` 는 줄 단위라 여러 줄 raw string 안에서 다음 줄에 키워드가 오는 SQL은 못 잡음
- 검증 후속(2라운드): 두 수정을 고정하는 MySQL 테스트는 `src/dockerTest` 에 있어 태스크 gate(`./gradlew test build`)가 돌리지 않음. CI의 dockerTest와 이 태스크의 전체 dockerTest 실행이 대신함
- 형제 태스크와의 이름: 계정 묶음 발급은 닉네임 `lt-` + 숫자 7자리, 적재는 `lt` + 소문자 + 숫자 7자리라 겹치지 않음(`-` 는 앱 닉네임 패턴 밖). 외부 ID도 `loadtest-<번호>` 와 `loadtest-seed-<번호>` 로 갈림
