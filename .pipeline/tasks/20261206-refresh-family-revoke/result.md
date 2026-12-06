# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- refresh token 재사용 탐지와 로그아웃이 유저의 모든 기기 대신 그 토큰이 속한 로그인 세션 하나만 폐기함. 같은 유저의 다른 기기는 로그인 상태 유지
- 토큰 행에 세션 번호 칼럼(`refresh_token.session_id`)을 두고 로그인 때 새로 만들어 회전 때 물려주는 구조. Supabase Auth와 같은 방식
- 프론트 변경 없음(요청, 응답, 에러 코드, JWT 내용 그대로). 배포 전에 발급된 토큰(세션 번호 없음, 최대 30일)은 지금 동작 유지
- 성공 기준 9개 모두 테스트로 확인(H2 단위 테스트, MySQL Docker 테스트, Konsist 규칙). 기준 7(동시 재사용 탐지와 회전 뒤 유효 토큰 0개)과 8(기존 행 위 migration)은 MySQL에서 확인

## 변경 내용

- migration `V57__add_refresh_token_session_id.sql`: nullable `session_id CHAR(36)` 와 인덱스 `idx_refresh_token_session_id`, backfill 없음. 처음엔 V55였으나 병렬 태스크 `20261206-application-membership-split`(#359)이 V55, V56으로 먼저 머지돼 다음 빈 번호로 옮김(나중에 머지되는 쪽이 바꾸기로 한 출발 전 합의)
- `RefreshToken`: `sessionId` 추가(기본값 없음), 폐기 상태 칸 3개는 생성자 밖 본문 속성으로 이동(새 행은 항상 비어 있음, detekt 파라미터 수 상한)
- `RefreshTokenRepository.revokeAllBySessionId`: 같은 세션의 폐기 안 된 행만 폐기하고 `revoked_at` 기록, 이미 폐기된 행의 체인 연결과 시각은 그대로
- `TokenPairIssuer`: 회전 원본이 없거나 세션 번호가 없으면 새 번호, 있으면 상속. 개발용 토큰 발급(`DevUserAuthService`)도 이곳을 쓰도록 합쳐 행 생성 위치를 한 곳으로
- `UserAuthService`: 재사용 탐지는 `revokeSessionOf`(세션 번호 없으면 유저 전체), 로그아웃은 세션 번호가 있으면 한 번의 UPDATE, 없으면 기존 체인 추적
- `ConventionTest`: 프로덕션에서 `RefreshToken` 생성은 `TokenPairIssuer` 만(세션 번호 누락으로 조용히 전체 폐기로 후퇴하는 것 방지)
- `.claude/rules/auth.md`: 미해결 항목(#181) 제거, 세션 단위 폐기 규칙, 옛 토큰 처리, 허용한 교착 경우 기록
- 테스트 수(base와 비교): 추가 14, 고침 22, 합침 0, 삭제 0
  - 추가: `TokenPairIssuerTest` 3, `ConventionTest` 1, `UserAuthServiceTest` 2(옛 토큰 재사용, 옛 토큰 회전 후 로그아웃), `RefreshTokenRotationConcurrencyDockerTest` 6(옛 토큰 재사용, 재사용과 회전 경합 2순서, 옛 토큰 refresh와 logout 겹침, 로그아웃 토큰 재전송, 옛 토큰 회전 후 로그아웃), `RefreshTokenSessionIdMigrationDockerTest` 2
  - 고침: `UserAuthServiceTest` 11(직접 고친 8 + 공용 픽스처에 세션 번호가 생겨 경로가 바뀐 3), `DevUserAuthServiceTest` 4(생성자가 `TokenPairIssuer` 로 바뀜), `UserAuthServiceWithdrawalTest` 1, `RefreshTokenRotationConcurrencyDockerTest` 6(직접 고친 2 + 공용 발급 헬퍼가 세션 번호를 넣게 된 4)
- red 확인: 서비스를 base 코드로 되돌리면 세션 범위 단위 테스트 5건과 MySQL 테스트 5건이 실패, `DevUserAuthService` 에 직접 생성을 넣으면 Konsist 규칙이 실패. 옛 토큰 케이스는 예상대로 통과

## 비평 결정

- 1라운드, 4건 모두 수용(비평자는 같은 vendor Claude, 다른 vendor 없음)
  - 회전과 재사용 경합 분석이 인덱스 순서 전제에 기대는데 근거가 없음 → `BIGINT AUTO_INCREMENT` PK라 새 행이 항상 머리 뒤에 놓인다는 근거를 적고, 두 순서의 기대 결과와 "어느 쪽이 실패해도 세션 유효 토큰 0개"를 수용 기준에 명시
  - 옛 토큰 로그아웃(체인 추적 잠금)의 MySQL 검증이 사라짐 → 옛 토큰 변형 Docker 케이스 2개 유지
  - "새 행은 세션 번호 필수" 강제 수단이 없음 → Konsist 규칙. 생성자 non-null은 옛 토큰 픽스처를 못 만들어서, 저장 시점 검사는 누락을 로그인 실패로 바꿔서 기각
  - 허용한 교착이 재사용-재사용만 적혀 있음 → 세션 스캔끼리의 모든 쌍(재사용, 로그아웃 조합)을 기록하고, auth.md의 "체인 순서라 교착 없음" 문장을 옛 토큰 경로로 한정

## 구현 후 검증

- 1라운드, 검증 커밋 `dd2d6bf`, 결과 `No defects found.`, 실행 실패와 재시도 없음
- 2라운드(migration 번호 변경과 base 머지 뒤), 검증 커밋 `7ed0d00`, 결과 `No defects found.`, 실행 실패와 재시도 없음. 후속 메모 1건(`result.md` 의 V55 표기)은 이 문서에서 V57로 고침
- 1라운드 후속 메모 3건은 아래 "남은 후속 작업"으로

## gate 근거

- 최종 gate(base 머지와 migration 번호 변경 뒤): run `20261206T091133Z-ca64bfeb`(2026-12-06T09:11:33Z) exit 0, 테스트는 직전 통과 재사용
- 재사용한 원래 실행: run `20261206T090227Z-c1044b9d`(시작 2026-12-06T09:02:27Z, 144.0초, 커밋 `7ed0d0015106c910436028a772ba1b0862277ad2`), `./gradlew test build` 통과(검증 2라운드 전이라 그때는 exit 2)
- 이전 최종 gate(1라운드 뒤, base 머지 전): run `20261206T074018Z-ddf1129f` exit 0, 원래 실행 `20261206T073145Z-78ce97e6`(커밋 `dd2d6bf`)
- gate 밖 MySQL 확인: base 머지 뒤 `./gradlew dockerTest` 전체 42개 스펙 220건 통과(실패, 건너뜀 0). 그중 `RefreshTokenRotationConcurrencyDockerTest` 12, `RefreshTokenSessionIdMigrationDockerTest` 2(V56까지 적용 후 V57), `EntityColumnWidthDockerTest` 1. CI도 `dockerTest` 실행

## 핵심 결정과 기각한 대안

- 구조: 토큰 행에 세션 번호 칼럼(선택). 비교 기준은 폐기 범위 정확성 40%, 변경 크기 30%, 탐지 비용 15%, 확장 15%
  - 세션 테이블 신설: 기기 목록 기반이 되지만 요구가 없고 backfill, 탈퇴 정리, 잠금 순서 재설계가 필요해 기각. 같은 번호를 키로 나중에 붙일 수 있음
  - 스키마 변경 없는 체인 추적: 한 세션이 수십~수백 번 회전해 10칸 상한을 넘는 경우(유출 토큰을 정상 유저가 여러 번 회전한 뒤 공격자가 쓰는 경우)를 못 고쳐 기각
- 조사(2026-12-06): Supabase Auth(`session_id` 칼럼으로 UPDATE 한 번, 옛 토큰만 체인 추적), Auth0(토큰 family), Ory Hydra(동의 단위), RFC 9700(살아 있는 토큰 폐기) 모두 세션 하나만 폐기. "위험 감지 시 전체 로그아웃"(Microsoft Entra 세션 폐기)은 계정 단위 신호에 대한 대응이라 범위가 다르고, 계정 단위 전체 폐기인 탈퇴 경로는 그대로 둠
- 옛 토큰: 개선 없이 지금 동작 유지(최대 30일 경로에 체인 추적 코드를 더하는 비용 대비 이득 작음). 옛 토큰을 회전하면 새 세션이 시작돼 그 뒤로는 세션 단위
- 교착: 같은 세션의 서로 다른 토큰 둘로 재사용 탐지나 로그아웃이 동시에 오면 교착 가능. 프로젝트 규칙(드문 겹침은 사후 409)에 따라 구조 변경 없음. 살아남은 쪽이 세션 전체를 폐기해 결과는 안전

## 남은 후속 작업

- 머지 = 운영 배포와 Flyway(V57). `db/migration/` 포함 PR이라 머지 직전 사람 확인(2026-12-06 "수정해서 저 세션 끝나면 바로 머지해")
- 검증 후속(결정 행 없음)
  - `ConventionTest` 의 생성 허용 목록이 경로가 아니라 파일 이름(`RefreshToken`, `TokenPairIssuer`)이라, 다른 패키지에 같은 이름 파일이 생기면 그 파일은 검사에서 빠짐
  - 단위 테스트 "유효한 토큰이고 DB 레코드가 존재하면"(로그아웃)은 체인 조회가 없음을 따로 확인하지 않음(회전된 토큰 케이스와 12회 회전 MySQL 케이스가 확인)
  - 세션 번호 로그아웃 뒤 이미 폐기된 행의 `revoked_at` 유지는 mock 저장소로만 확인하고 MySQL에서 읽어 보지는 않음(`replaced_by_jti` 유지는 MySQL에서 확인)
- 운영 관측: 배포 후 `Refresh token reuse detected` 경고에 세션 번호가 찍힘. 30일 뒤 `session_id IS NULL` 행이 남지 않으면 옛 토큰 분기 제거 검토 가능(별도 태스크)
