# 소상공인 상가 데이터 분기 갱신 실행 절차

- 상태: 수동 실행(분기 1회, 자동 실행 없음). 이슈 #351
- 대상: 공공데이터포털 "소상공인시장진흥공단_상가(상권)정보"(데이터 번호 15083033) → `place` 의 `SBIZ` 행
- 작성: 2026-12-06. 표시 규칙: `[미확인]` = 레포 기록과 코드로 확인 못 한 사실, `[추정]` = 코드에서 추론했지만 실행으로 확인 안 한 동작
- 동작 규칙(반영 순서, 완전성 검사, 스테이징 비우기)의 정본은 `.claude/rules/place.md` 의 "SBIZ import" 절. 이 문서는 실행 순서만 다룸
- 비밀값(JWT 키, 토큰, Discord 웹훅 URL, 서버 접속 키)과 서버 주소는 이 문서에 쓰지 않음(공개 레포)

## 0. 일정

- 포털 갱신 주기: 분기. 파일 기준일은 분기 말일, 포털 등록은 그 뒤 약 한 달
  - 현재 파일 `소상공인시장진흥공단_상가(상권)정보_20260930`: 포털 등록 2026-10-30(2026-12-06 조회)
  - 다음 등록 예정일: **2027-01-31**(포털 필드 `nextRegistPrarnde`, 2026-12-06 조회)
- 예정일이 지켜지는지, 그 다음 예정일이 언제인지는 `[미확인]`: 매번 아래 1번 조회로 확인
- 실행 시각: 트래픽 저점 권장. 반영 중 `place` 행 잠금은 5,000행 단위로 짧게 끊기지만(`PlaceImportProperties.chunkSize`), 2026-11-10 실행 중 앱 CPU 최대 28%

## 1. 새 분기 파일이 나왔는지 확인

- 서버가 적재 때 쓰는 것과 같은 포털 조회를 호출. 로그인과 키 불필요, 파일을 내려받지 않아 다운로드 한도를 쓰지 않음(한도 확인은 별도 호출 `SbizFileClient.LIMIT_PATH`)
- 식별자: `PlaceImportProperties` 의 `publicDataPk`, `publicDataDetailPk`. 경로와 고정 값: `SbizFileClient` 의 `RESOLVE_PATH`, `PUBLIC_DATA_TYPE_CODE`

```bash
curl -sS -X POST 'https://www.data.go.kr/tcs/dss/selectFileDataDownload.do' \
  --data-urlencode 'publicDataPk=15083033' \
  --data-urlencode 'publicDataDetailPk=uddi:86f46f63-829a-46c1-abdd-d8e66846b6da' \
  --data-urlencode 'atchFileId=' \
  --data-urlencode 'fileDetailSn=1' \
  --data-urlencode 'publicDataTyCode=PR0051' \
  | python3 -c 'import sys, json; i = json.load(sys.stdin)["dataSetFileDetailInfo"]; print(i["dataNm"], i["registDt"], i["nextRegistPrarnde"])'
```

- 2026-12-06 출력: `소상공인시장진흥공단_상가(상권)정보_20260930 2026-10-30 09:00:56.000 2027-01-31`
- 판단: `dataNm` 끝 날짜가 아래 "실행 기록" 표의 마지막 파일보다 새로우면 실행. 같으면 아직 안 나온 것
- 사람이 볼 때는 포털 페이지 `https://www.data.go.kr/data/15083033/fileData.do` 의 파일명과 수정일
- 조회가 실패하거나 `status` 가 `true` 가 아니면 포털 내부 엔드포인트가 바뀐 것: 적재도 같은 조회로 시작하므로 실행해도 실패함(`place` 는 그대로). `SbizFileClient` 수정이 먼저

## 2. 관리자 토큰 준비

- 적재 API는 `ADMIN` 권한(`PlaceImportController` 의 `@PreAuthorize`). 권한은 토큰의 값이 아니라 DB `user.role` 로 판단(`.claude/rules/auth.md`)
- 지난 두 번의 실행(2026-11-09, 2026-11-10)은 운영 관리자 계정 `opsadmin`(user id 15, 로그인 불가 계정)의 access token을 앱 서버(EC2) 안에서 운영 JWT 키로 발급해 씀. 부하 테스트용 토큰 API는 운영에서 꺼져 있어 쓸 수 없음
- 발급에 쓴 구체 명령과 도구: `[미확인]`(레포와 기록에 없음). 첫 실행자가 쓴 방법을 이 절에 비밀값 없이 추가
- 토큰은 화면과 셸 히스토리에 남기지 않고 파일로 다루고, 실행 확인이 끝나면 삭제(2026-11-10 실행 때 방식)

## 3. 실행

- 시작: `POST /api/v1/admin/places/imports`(본문 없음)
  - `202 Accepted` + 상태 `RUNNING`. 적재는 서버 안 백그라운드 스레드에서 계속됨(`PlaceImportService.start`)
  - 이미 실행 중이면 `409`, 코드 `PLACE_IMPORT_IN_PROGRESS`. 실행 중 여부는 앱 프로세스 메모리 기준(앱 인스턴스 1대 전제)

```bash
curl -sS -X POST "${API}/api/v1/admin/places/imports" -H "Authorization: Bearer $(cat "${TOKEN_FILE}")"
```

- 진행 확인: `GET /api/v1/admin/places/imports/latest`. 1~2분 간격이면 충분

```bash
curl -sS "${API}/api/v1/admin/places/imports/latest" -H "Authorization: Bearer $(cat "${TOKEN_FILE}")"
```

- `${API}` 는 운영 API 주소, `${TOKEN_FILE}` 은 2번의 토큰 파일. 지난 실행에서 어느 주소로 호출했는지는 `[미확인]`
- 실행 중 앱을 재배포하거나 재시작하지 않음: 백그라운드 스레드가 끊기고 상태 조회도 `IDLE` 로 돌아감. 반영 순서상 비활성화가 마지막이라 영업 중 가게가 숨겨지지는 않음. 다시 실행하면 처음부터 진행

## 4. 소요 시간

| 실행 | 파일 | 다운로드+스테이징 | 반영 | 전체 |
|---|---|---|---|---|
| 2026-11-10 (태스크 `20261110-place-import-speed`) | `…_20260930` 재적재, 변경 0건 | 3분 53초 | 6분 33초 | **10분 26초** |
| 2026-11-09 (태스크 `20261109-place-search`) | `…_20260930` 첫 적재, 신규 1,023,599건 | 2시간 34분(배치 옵션 적용 전) | 23분 | 2시간 57분 |

- 실제 변경이 있는 분기 파일의 반영 시간은 아직 측정 전: 변경 0건인 10분 26초보다 길고, 전부 신규였던 반영 23분을 상한 참고값으로 봄 `[추정]`
- 스테이징이 다시 시간 단위로 느려지면 `application.yml` 드라이버 옵션 `rewriteBatchedStatements` 가 빠진 것(`.claude/rules/place.md`)
- 단계별 시각은 앱 로그로 봄: `Place import started` → `Place import staged … rows from <파일명>` → `Place import succeeded` 또는 `Place import failed`

## 5. 실행 뒤 확인

### 성공(`state` = `SUCCEEDED`)

- `dataName` 이 1번에서 본 새 파일명인지
- 건수(필드 정의: `PlaceImportStatusResponse`)
  - `read`: 파일 전체 행. `staged`: 여행 업종이고 알려진 시군구인 행. `skipped` = `read` - `staged`
  - `updated`(같은 가게 번호 갱신), `rematched`(가게 번호가 바뀐 같은 가게), `inserted`(신규), `deactivated`(새 파일에 없는 가게 → 비활성화, 행은 삭제 안 함)
- 비활성화 수 점검: 지난 기록과 비교해 `deactivated` 가 크게 튀면 원인 확인
  - 정상 범위 `[미확인]`: 실제 변경이 있는 분기 실행 기록이 아직 없음. 첫 실행 값을 기준선으로 아래 표에 남김
  - 완전성 검사가 막는 것은 시도 단위 절반 이상 누락뿐(아래 실패 절). 그보다 작은 누락은 성공으로 끝남
- `skipped` 비율 점검: 지난 파일은 2,753,778행 중 1,730,179행 제외. 크게 늘면 두 가지를 의심(`SbizZipReader` 가 업종이 여행 업종이 아니거나 시군구 코드가 `region` 에 없는 행을 제외함)
  - 업종 분류 체계 변경: `SbizCategoryPolicy` 의 업종 코드가 새 파일에서 안 쓰임
  - 행정구역 개편: 새 시군구 코드가 `region` 에 없음. 그 지역 가게는 제외되고 기존 가게는 비활성화됨 `[추정]`. `region` 은 Flyway로만 바뀜(`.claude/rules/place.md`)
- Discord 운영 알림 채널에 `place-import` 성공 알림(상태 전체가 본문)이 왔는지

### 실패(`state` = `FAILED`)

- `failure` 에 예외 종류와 메시지, Discord에 `place-import` 실패 알림, 앱 로그에 `Place import failed` 와 스택
- 단계별 의미(`PlaceImportService.runImport`)
  - 다운로드나 포털 조회 실패(`File lookup was refused`, `Download needs a captcha` 등): 반영 전이라 `place` 무변경. 한도나 포털 문제가 풀린 뒤 재실행
  - 완전성 검사 실패(`No store passed the filter`, `Staged rows under half of the active places in 시·도 [..]`): 반영 전이라 `place` 무변경. 파일이 잘렸거나 지역 CSV가 빠진 것. 검사를 낮춰서 통과시키지 않음(`.claude/rules/place.md`)
  - 반영 중 실패: 앞 단계(갱신, 재매칭, 신규)는 5,000행 단위로 이미 커밋됐을 수 있으나 비활성화는 마지막이라 영업 중 가게를 숨기지 않음. 갱신은 값이 다른 행만, 신규는 없는 가게 번호만 쓰는 조건이라(`PlaceImportWriter` 의 `UPDATE_SAME_KEY_SQL`, `INSERT_NEW_SQL`) 같은 파일 재실행이 남은 부분만 반영함 `[추정]`
- 스테이징 테이블은 성공과 실패 모두 끝에 비움. 비우기 실패는 경고 로그만 남기고 다음 실행 시작 때 다시 비움

### 공통

- 상태 조회는 앱 프로세스 메모리라 재시작하면 `IDLE`. 결과는 끝나는 대로 아래 표에 옮김
- 알림은 같은 종류가 60초 안에 반복되면 한 번만 감(`DiscordProperties.deduplicationWindowSeconds`). 1분 안에 재실행해 같은 실패가 나면 두 번째 알림은 오지 않음

## 6. 실행 기록

- 실행할 때마다 한 줄 추가. 비밀값과 토큰은 적지 않음

| 실행일 | 파일 기준일 | read | staged | skipped | updated | rematched | inserted | deactivated | 전체 소요 | 비고 |
|---|---|---|---|---|---|---|---|---|---|---|
| 2026-11-09 | 20260930 | 2,753,778 | 1,023,599 | 1,730,179 | 0 | 0 | 1,023,599 | 0 | 2시간 57분 | 첫 적재(태스크 `20261109-place-search`) |
| 2026-11-10 | 20260930 | 2,753,778 | 1,023,599 | 1,730,179 | 0 | 0 | 0 | 0 | 10분 26초 | 같은 파일 재적재, 속도 개선 실측(태스크 `20261110-place-import-speed`) |
