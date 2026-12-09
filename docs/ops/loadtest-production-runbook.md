# 운영 부하 측정 실행 절차 (실사용 패턴)

> 회차 태스크가 운영에서 한 번의 측정(데이터 규모 하나 × 반복 5회)을 하는 순서. 측정 방식과 숫자의 근거는 `docs/loadtest/measurement-protocol.md` . 운영 서버 접속(SSH), 배포 설정 변경, 운영 DB 쓰기는 매번 사람 승인 뒤에만.
>
> 아래 `<app-host>` 는 앱 EC2, `<db-host>` 는 DB가 도는 OCI VM. `<rate>...` 는 규약의 단계 높이.

## 1. 준비

**1-1 → 공지와 머지 중지.** 팀에 측정 시간과 "가짜 글(`loadtest` 계정의 글)을 건드리지 말 것", "측정 동안 main 머지 중지"를 알림. 측정 중 main 머지는 운영 배포라 그 반복이 무효가 됨.

**1-2 → 배포 커밋 기록.** 측정 대상 서버 커밋을 남김. 반복 끝에 다시 확인해 다르면 그 반복을 다시 함.

```bash
gh api repos/dogGetDrunk/meetjyou-backend/commits/main --jq .sha   # 직전 배포 = main 머리, deploy 워크플로가 성공했는지 Actions에서 확인
export SERVER_COMMIT=<위 커밋>
```

**1-3 → 토큰 발급 켜기.** 앱 호스트의 `.env` 에 `LOAD_TEST_TOKEN_ENABLED=true` , 32자 이상 `LOAD_TEST_TOKEN_SECRET` , 토큰 수명 `LOAD_TEST_TOKEN_TTL_MILLIS` 를 넣고 앱을 재시작(계정 발급 태스크 `20261207-loadtest-accounts` 결정: 수명은 서버 변경 없이 회차마다 환경변수로 늘림). 시작 로그 `[LOAD-TEST-TOKEN] enabled=true` 확인. 수명은 반복 하나(단계 11개 × 최대 약 8분 + 픽스처 준비, 실제로는 첫 FAIL에서 멈춰 약 40분)보다 길게, 예: `7200000` (2시간). 기본값 5분이면 단계 시작 전 만료 검사에서 멈춤. 수명을 길게 둔 동안 토큰이 새면 그만큼 유효하므로 끝나면 바로 끔(6-2). 켜기 전에 `.env` 를 백업 파일로 복사해 두면, 끌 때 백업으로 되돌리는 것만으로 켜짐 값과 수명 값이 함께 사라짐(마무리 측정에서 쓴 방법).

**1-3a → 측정 DB 계정 비밀번호.** 적재와 정리 도구, 반복 전 DB 안정 확인이 측정 DB 계정으로 접속함. 그 비밀번호는 측정 뒤 지우는 로컬 비밀값 파일에만 두므로 다음 회차에 남아 있지 않을 수 있음. 가진 값으로 접속이 거부되면 사람이 DB 관리자 계정으로 측정 계정의 비밀번호를 새로 만들고, 새 값은 화면에 띄우지 않고 로컬 비밀값 파일(권한 600)로만 옮김. 측정 전에 이 계정으로 접속해 확인(마무리 측정에서 겪음).

**1-4 → 계정 파일 발급.** 묶음 발급 API로 `ceil(가장 높은 단계 × 120 × 1.2)` 개를 받고 계정 파일(UTF-8 CSV, 머리줄 `userUuid,accessToken,expiresAt` )로 바꿈. 상한은 **2,000개** (규약의 가장 높은 단계 13이면 1,872개). 처음 만들 때 프록시 시간 초과가 나면 `count` 를 500씩 늘려 여러 번 부름(이미 있는 계정은 다시 만들지 않음, IP당 분당 5회 제한). 응답과 계정 파일은 토큰이 들어 있어 커밋하지 않고 측정 뒤 지움.

```bash
curl -s -X POST https://<운영 도메인>/api/v1/internal/load-test-tokens \
  -H "X-Load-Test-Secret: $LOAD_TEST_TOKEN_SECRET" -H 'Content-Type: application/json' \
  -d '{"count":1872}' > build/loadtest/tokens.json
scripts/loadtest/to-account-file.py build/loadtest/tokens.json build/loadtest/accounts.csv
```

**1-5 → 큰 데이터 단계 적재.** 버퍼 풀을 넘는 규모를 잴 때만, 적재와 정리 태스크(`20261207-loadtest-seed-cleanup`)의 적재 도구로. 그 도구가 만든 가짜 작성자 uuid 목록을 파일로 받아 `FAKE_AUTHORS_FILE` 로 넘김(이 목록의 글만 상세 조회, 신청 대상이 됨).

**1-6 → 픽스처 준비(계정 파일 모드).** 계정마다 파티와 모집글을 하나씩 만들고 옆 계정 파티에 신청과 수락을 해 채팅방 멤버를 만듦. 끝나면 서버 조회로 파티장 1개, 참여 1개를 확인하고 실패하면 멈춤.

```bash
./gradlew loadtestFixture -PTOKEN_MODE=file -PBASE_URL=https://<운영 도메인> \
  -PACCOUNT_FILE=$PWD/build/loadtest/accounts.csv -PFIXTURE_FILE=$PWD/build/loadtest/fixture.json
```

**1-7 → OCI 남은 양 확인.** OCI 콘솔에서 이번 달 Object Storage 요청 수를 보고, 이번 측정 최대치(규약의 PAR 정책 계산)보다 남은 양이 적으면 `PAR_SESSIONS` 를 줄이고 결과에 적음.

## 2. 반복 전 DB 안정 확인

60초 동안 10초 간격으로 `Threads_running` 을 봄. 6번 모두 2 이하일 때 시작(이 조회 자신과 늘 떠 있는 `event_scheduler` 가 1씩이라 2 이하 = 다른 문장이 돌지 않음). 측정 계정 `lt_data` 는 `PROCESS` 권한이 없어 processlist에 자기 연결만 보이므로, "1초 넘게 도는 쿼리 수"는 볼 수 없고 `Threads_running` 만으로 판단함(2·3회차).

```bash
for i in 1 2 3 4 5 6; do
  MYSQL_PWD="$(cat <비밀번호 파일>)" mysql -h127.0.0.1 -P<터널 포트> -ult_data -N -e "SHOW GLOBAL STATUS LIKE 'Threads_running'"
  sleep 10; done
```

선택: root로 접속할 수 있으면 아래처럼 1초 넘게 도는 쿼리 수도 함께 봄. `event_scheduler` 는 `Daemon` 이라 빼야 함(빼지 않으면 확인이 끝나지 않음, 1회차 기준선 측정에서 확인).

```bash
ssh <db-host> 'for i in 1 2 3 4 5 6; do
  docker exec <mysql-container> mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N -e \
    "SELECT COUNT(*) FROM information_schema.processlist WHERE command NOT IN (\"Sleep\", \"Daemon\") AND time >= 1;
     SHOW GLOBAL STATUS LIKE \"Threads_running\";"
  sleep 10; done'
```

## 3. 실행

**3-1 → 반복 하나 = `run-stages.sh` 한 번.** 낮은 단계부터 한 단계씩 따로 Gatling을 돌리고, 단계가 끝날 때마다 판정함. FAIL이나 INVALID에서 멈추고 요약표를 출력.

```bash
SERVER_COMMIT=$SERVER_COMMIT \
LOADTEST_OPTS="-DBASE_URL=https://<운영 도메인> -DTOKEN_MODE=file -DPAR_SESSIONS=30 -DPAR_BUDGET=600 -DFAKE_AUTHORS_FILE=$PWD/build/loadtest/fake-authors.txt" \
  scripts/loadtest/run-stages.sh build/loadtest/accounts.csv build/loadtest/fixture.json R1 1 2 2.5 3 3.5 4 5 6 8 10 13
```

- 결과: `build/loadtest-results/R1-<rate>.json` , `R1-<rate>.console.log` , `summary-R1.md`
- 반복 사이: 4장 정리(그 반복 계정이 소유한 데이터) → 계정 파일 다시 발급(1-4, 같은 번호 계정에 새 토큰) → 1-6 픽스처 다시 준비 → 2장 확인 → 다음 반복(`R2`~`R5`)

**3-2 → 토큰 만료로 멈췄을 때.** 단계 시작 전 검사(`before()` 의 만료 검사)가 걸리면 결과 JSON 없이 INVALID("no result")로 멈춤. 계정 파일을 다시 발급하고, 멈춘 단계부터 같은 반복 이름으로 이어서 실행(이미 끝난 단계의 JSON은 남아 요약표에 함께 나옴).

```bash
scripts/loadtest/run-stages.sh build/loadtest/accounts.csv build/loadtest/fixture.json R1 8 10 13
```

## 4. 단계마다 서버 자원 기록

단계 시작 직전에 켜고 끝나면 끔. 출력은 결과 폴더에 `<반복>-<rate>.app.txt` , `.db.txt` 로 저장.

```bash
# 앱 CPU와 메모리
ssh <app-host> 'vmstat 5' > build/loadtest-results/R1-8.app.txt &
ssh <app-host> 'docker stats --no-stream --format "{{.Name}} {{.CPUPerc}} {{.MemUsage}}"'   # 단계 중간에 몇 번
# DB CPU와 steal(vmstat의 st 칸)
ssh <db-host> 'vmstat 5' > build/loadtest-results/R1-8.db.txt &
# 버퍼 풀 적중률: 단계 전후 두 번 읽어 차이로 계산 (reads 차이 ÷ read_requests 차이 = 디스크로 간 비율)
ssh <db-host> 'docker exec <mysql-container> mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N -e \
  "SHOW GLOBAL STATUS WHERE Variable_name IN (\"Innodb_buffer_pool_reads\",\"Innodb_buffer_pool_read_requests\")"'
```

- 첫 회차는 한 번 `SELECT @@innodb_buffer_pool_size` 로 버퍼 풀 크기를 읽어 결과에 적음(규약 문서의 128 MiB는 설정에서 추정한 값)

## 5. PAR 호출 집계

서버는 PAR 생성마다 `Creating OCI PAR.` 를 info 로그로 남김. **반복이 끝날 때마다 바로** 그 반복의 시작과 끝 시각 사이 앱 로그를 로컬 파일로 저장하고 셈. 컨테이너를 다시 만들면(토큰 발급 끄기, 배포) 그 전 로그가 사라짐(2회차에 PAR 생성 수, 풀 대기 초과, 500 원자료를 이렇게 잃음). 원본 로그는 공개 레포라 커밋하지 않고 건수만 결과에 적음. 3회차 회차 스크립트의 `save_app_log` 가 이 방식(`.pipeline/tasks/20261207-loadtest-round-3/measurement/run-all.sh`).

```bash
ssh <app-host> "docker logs --since <시작 시각> --until <끝 시각> spring_boot" > build/loadtest-results/R1.app.log 2>&1
grep -c "Creating OCI PAR." build/loadtest-results/R1.app.log                                   # PAR 생성
grep -c "Connection is not available, request timed out" build/loadtest-results/R1.app.log      # 커넥션 풀 대기 초과
grep -c "Handling unexpected Exception." build/loadtest-results/R1.app.log                      # 예상 못 한 예외(500)
```

아래는 같은 셈을 서버에서 바로 하는 방법(컨테이너가 그대로일 때만).

```bash
ssh <app-host> 'docker compose -p meetjyou logs --since <시작 시각> --until <끝 시각> spring_boot' \
  | grep -c "Creating OCI PAR."
ssh <app-host> 'docker compose -p meetjyou logs --since <시작 시각> --until <끝 시각> spring_boot' \
  | grep -E "ERROR|WARN" | grep -i "oci\|par" | head
```

- 시뮬레이션 쪽 수(결과 JSON의 PAR 사용과 건너뜀)와 비교해 결과에 함께 적음

## 6. 정리와 마무리

**6-1 → 데이터 정리.** 적재와 정리 태스크의 정리 도구로 이번 측정 계정이 소유한 행을 지우고, 그 도구의 테이블별 0건 확인 쿼리와 실제 행 불변 확인 결과를 결과에 붙임. 지울 수 없는 잔여(ID 번호 건너뜀, DB 파일 크기, binlog, 백업, PAR, Discord 알림)는 그 도구 문서의 감수 목록대로.

**6-2 → 토큰 발급 끄기.** 끄려면 앱 컨테이너를 다시 만들어야 하고 그때 컨테이너 로그가 지워지므로, 먼저 5장대로 모든 반복의 앱 로그가 로컬에 저장됐는지 확인. 그다음 앱 호스트 `.env` 의 `LOAD_TEST_TOKEN_ENABLED=false` 로 돌리고(수명 값도 지움. 1-3에서 백업했으면 백업으로 되돌리고 백업 파일을 지움) 재시작, 시작 로그에 `[LOAD-TEST-TOKEN] enabled=true` 가 없는지 확인. 다음 배포가 `.env` 를 GitHub secret으로 다시 쓰므로 secret `LOAD_TEST_TOKEN_ENABLED` 도 꺼져 있는지 확인. 로컬의 `build/loadtest/tokens.json` 과 `accounts.csv` 를 지움.

**6-3 → 머지 재개 공지.** 측정 끝과 결과 위치를 팀에 알림.
