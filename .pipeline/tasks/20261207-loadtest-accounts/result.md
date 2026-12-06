# 결과

## 결과 요약

- 운영 부하 테스트에서 가상 사용자마다 다른 가짜 계정을 쓸 수 있게, 한 번 호출로 번호 계정 1~N개(최대 2,000개)의 토큰을 주는 묶음 발급 API를 추가함
- 기존 보호 장치(기본 꺼짐, 32자 이상 비밀값, 상수 시간 비교, IP당 분당 5회 제한, 토큰 수명 설정)를 그대로 적용, 기존 단일 발급 API와 기존 Gatling 시나리오는 무변경
- 로컬 MySQL에서 계정 2,000개 첫 생성 약 15초(14.97s, dockerTest 로그), 두 번째 호출은 계정을 만들지 않음

## 변경 내용

- `POST /api/v1/internal/load-test-tokens`, 헤더 `X-Load-Test-Secret`, 본문 `{"count": N}` → `{"accounts": [{"userUuid", "accessToken"}], "expiresAt"}` (번호 순)
- 계정 i = 소셜 행 KAKAO `loadtest-%07d`, 닉네임 `lt-%07d`(10자). `-` 는 실제 가입, dev 가입, 프로필 수정 닉네임 패턴 모두 불허라 실제 사용자와 겹치지 않음
- 찾는 순서: 소셜 행으로 일괄 조회 → 못 찾은 번호는 `lt-` 닉네임으로 일괄 조회해 소셜 행 복구(정리 도구가 소셜 행만 지운 경우 대비) → 그래도 없으면 생성. 필수 선호도 3종은 빠진 것만 일괄 보정(단일 발급도 같은 헬퍼)
- 거부: 꺼짐, 비밀값 없음, 틀린 비밀값 → 401(기존 단일 발급과 같은 예외). 비밀값 통과 후 `count` 1 미만이나 2,000 초과 → 400. 어느 거부도 계정을 조회하거나 만들지 않음
- 구조: 가짜 계정 식별자 생성과 찾기, 만들기는 `LoadTestAccountProvisioner`, 이름 공간 묶음 조회는 `LoadTestAccountRepository`, 서비스는 검사와 선호도, 토큰만. detekt 함수 개수 상한(11) 때문에 나눴고 baseline은 늘리지 않음
- `SecurityConfig` 공개 경로, `AuthRateLimitFilter` 분당 5회, 시작 시 경고 로그에 새 경로 추가
- 규칙 문서: `.claude/rules/auth.md` 공개 경로 목록, `.claude/rules/user.md` 가짜 계정 설명

## 비평과 검증 결정

- 사람 결정: 성공 기준 3번의 "403"은 intent 작성 때의 오기(기존 거부는 401 `AUTHENTICATION_FAILED`). "기존 단일 발급과 같은 거부"로 읽고 401 유지(damiannlee, "401, 기존과 같게")
- 비평 1라운드 4건 전부 수용
  - 통합 테스트가 자기 경로의 분당 5회 제한에 걸림 → 요청마다 다른 클라이언트 주소, 제한 검사는 필터 단위 테스트만
  - MySQL 테스트의 전체 행 수 단언 → `lt-` 이름 공간 행 수로(스펙마다 새 database라 정리는 불필요)
  - 규칙 문서 두 곳 갱신 누락 → 반영
  - 소셜 행 없이 `lt-` 사용자 행만 남으면 매번 고유 제약 위반 → 닉네임으로 찾아 소셜 행 복구
- 비평은 다른 회사 모델을 쓸 수 없어 같은 모델(claude-opus-5-5)로 실행됨
- 구현 후 검증 1라운드 1건 수용: 격리 테스트가 기존 두 계정의 닉네임과 단일 가짜 계정의 소셜 행이 그대로인지 확인하지 않음 → 단언 추가. 2라운드에서 닫힘, 새 결함 없음

## 게이트 근거

- 최종 게이트 `20261206T184948Z-31bc374d`(2026-12-06T18:49:48Z): 테스트 미실행, 아래 실행의 통과 재사용
- 원 실행 `20261206T184643Z-2f9ca2ae`(2026-12-06T18:46:43Z, 135.8s, 커밋 `38149b4d183b26ee0b1f53b2969da04008c20253`): `./gradlew test build` 통과(detekt, Konsist 포함)
- 로컬 `./gradlew test` 1,255개 통과, `./gradlew dockerTest` 221개 통과(분리 리팩터링 전 커밋 `016dbf7` 기준. 분리 뒤 dockerTest는 다시 돌리지 않았고, 리팩터링은 같은 쿼리와 로직의 이동이라 H2 통합 테스트로 확인)
- 결함 재현 확인: 제한 경로 누락, 개수 하한 0 허용, 공개 경로 누락, 닉네임 복구 제거를 각각 넣었을 때 해당 테스트가 실패함을 확인한 뒤 되돌림

## 테스트 수 (base 대비)

- 추가 14: `LoadTestTokenBatchIntegrationTest` 7, `LoadTestTokenBatchDockerTest` 1, `LoadTestTokenServiceTest` 5, `AuthRateLimitFilterTest` 1
- 변경 11: `LoadTestTokenServiceTest` 기존 8, `LoadTestTokenIntegrationTest` 3 (단언은 그대로, 서비스 생성자에 `LoadTestAccountProvisioner` 를 넘기도록 공용 생성 코드만 바뀜)
- 합침 0, 삭제 0

## 에픽 기준 결과

- 에픽 `20261207-loadtest-improvement-loop` v1
- G1 (몫: 가상 사용자별 가짜 계정, 운영용 묶음 발급이 로컬 H2와 MySQL에서 동작 확인): 확인됨. 근거는 `LoadTestTokenBatchIntegrationTest`(HTTP 발급, 각 토큰으로 `/users/me/profile` 200, 재사용, 격리, 선호도)와 `LoadTestTokenBatchDockerTest`(MySQL 2,000개)

## 핵심 결정과 기각한 대안

- 묶음 발급 API(채택) 대 기존 API에 계정 번호 + 발급 제한 완화(기각: 비밀값 하나로 지키는 경로의 대입 시도 제한을 풂). 서명 키를 부하 발생기에 넘기기, refresh token 발급도 기각(비밀 유출, 갱신 요청이 측정 부하에 섞임)
- 토큰 수명: 서버 변경 없이 측정 회차마다 운영 환경변수 `LOAD_TEST_TOKEN_TTL_MILLIS` 로 늘림(사람 결정). 주기 재발급안은 기각
- 상한 2,000개(사람 결정)
- 소셜 행을 잃은 계정: 정리 태스크와의 문서화 안 된 약속에 기대는 대신 닉네임으로 찾아 복구

## 남은 후속 작업

- 사람: 측정 회차마다 운영에서 `LOAD_TEST_TOKEN_ENABLED=true`, 32자 이상 `LOAD_TEST_TOKEN_SECRET`, 측정보다 긴 `LOAD_TEST_TOKEN_TTL_MILLIS` 설정 후 재시작, 측정 뒤 다시 끔. 수명을 길게 둔 동안 토큰이 새면 그 시간만큼 유효
- scenario와 회차 태스크: 운영 첫 생성은 계정 2,000개면 약 1만 행 삽입이고 DB가 다른 클라우드(OCI)라 로컬 15초보다 길 수 있음. 프록시 타임아웃이 걸리면 `count` 를 500씩 늘려 나눠 만듦(생성은 모자란 만큼만)
- 같은 번호로 처음 발급을 동시에 두 번 부르면 하나는 고유 제약 위반 500으로 롤백됨(다시 부르면 정상). 측정 전 한 번만 부르는 운영자 도구라 매핑 추가 안 함
- 탈퇴 처리된 가짜 계정도 토큰은 받지만 인증 필터가 거부함. 계획된 시나리오는 가짜 계정을 탈퇴시키지 않음
- 검증 후속: MySQL 테스트의 소셜 행 수 조건이 spec의 `loadtest-0______` 대신 `loadtest-0%`. 스펙 전용 database라 결과는 같지만 조건이 더 넓음
- 로컬 도구: Gradle `--tests` 와 `-Dkotest.filter.specs` 둘 다 스펙 하나만 골라 돌리지 못해 매번 전체가 돔(test 약 4분, dockerTest 약 30분)
