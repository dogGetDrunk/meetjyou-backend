# 결과

## 결과 요약

- 알림 카테고리 여러 개를 바꿀 때 카테고리마다 DB를 조회하던 것을 한 번 조회로 바꿈
- 부하 테스트 토큰 발급이 가짜 계정을 이메일 대신 소셜 계정(카카오 `loadtest-synthetic`)으로 찾고, 발급할 때마다 빠진 필수 선호도(성별, 나이, 성격)만 채움. 가짜 계정이 관리자 회원 목록 전체를 404로 만들던 문제가 다음 부하 테스트 때 자동으로 해소되고, 앞으로 부하 테스트를 켤 때마다 같은 상태로 맞춰짐
- 관광공사 클라이언트에 설정한 읽기 타임아웃이 실제로 적용됨을 테스트로 고정

## 변경 내용

- `NotificationPreferenceService.updateSettings`: `findAllByUser` 1회 + `associateBy`, 없는 카테고리만 `saveAll`. 빈 맵과 null은 조회 없음
- `LoadTestTokenService`: `findBySocialAccount(KAKAO, loadtest-synthetic)` 로 조회, 없으면 소셜 계정과 함께 생성(이메일 없음, 역할 USER). 발급마다 사용자 선호도 1회와 빠진 종류의 카탈로그 1회만 읽어 빠진 것만 저장, 카탈로그에 시드 값이 없으면 `error()`
- `PreferenceRepository.findAllByTypeIn` 추가
- `ProdFullReadScenarioSimulation`: 가짜 계정의 선호도를 읽는 세 검사(내 프로필, basic-info, advanced-info)를 200만 받도록. 셋 다 "선호도가 없어 404도 정상"으로 받아 주고 있었음
- `.claude/rules/user.md`: 부하 테스트 계정이 소셜 계정을 갖고 발급마다 필수 선호도를 채운다는 사실로 갱신
- 테스트 수(base와 비교, 없으면 0): 추가 9, 고침 4, 합침 0, 삭제 0
  - 추가: `LoadTestTokenServiceTest` 4(선호도 없음, 성격만 있음, 모두 있음, 카탈로그 누락), `LoadTestTokenIntegrationTest` 3(첫 발급, 반복 발급 행 수 유지, 성격만 있는 기존 계정 보충), `TourApiClientTimeoutTest` 2(기본값, 응답 보류 시 읽기 타임아웃)
  - 고침: `NotificationPreferenceServiceTest` 3(조회 1회와 저장 대상 검증), `LoadTestTokenServiceTest` 1(소셜 계정 조회, 이메일 미조회, 역할 검증)

## 비평 결정

- S 태스크라 외부 비평 생략

## 구현 후 검증

- S 태스크라 생략

## gate 근거

- 최종: 실행 `20261205T052510Z-7db3a088`, 2026-12-05 05:25:10~05:27:43 UTC(약 2분 33초), 커밋 `020cd8d`(base `abb67cc` 머지 후), `./gradlew test build`, 테스트 1136개 실패 0 건너뜀 0, exit 0
- base 머지 전: 실행 `20261205T050851Z-6f88168d`, 2026-12-05 05:08:51~05:13:02 UTC(약 4분 11초), 테스트 1132개 실패 0 건너뜀 0
- 직전 실행 `20261205T050822Z-1fab3268` 은 detekt `UseCheckOrError` 로 실패 → `error()` 로 고쳐 재실행
- `./gradlew dockerTest`: 커밋 `71ec2e3`(base 머지 전) 기준 199개 실패 0 건너뜀 0, BUILD SUCCESSFUL in 11m 34s. base 머지는 다른 태스크의 장소 검색과 파티 변경만 들여옴

## 핵심 결정과 기각한 대안

- 가짜 계정 식별을 소셜 계정으로(사람 결정): 이메일 조회를 "내부 전용 주소라 실제 사용자와 겹칠 수 없다"는 이유로 예외로 남기는 안은 기각. 규칙 예외를 하나 더 만드는 대신 가입과 같은 불변식을 갖추게 함. 임의 소셜 id는 로그인 경로와 겹치지 않음(카카오 id는 숫자이고 검증된 토큰에서만 나옴)
- 일회성 데이터 보정 migration 대신 발급 때마다 맞춤(사람 결정): migration은 배포 즉시 운영 회원 목록을 고치지만 한 번뿐이고, 나중에 필수 데이터가 늘면 또 migration이 필요함. 발급 때 맞추면 부하 테스트를 켤 때마다 재사용되고 머지가 운영 데이터를 바꾸지 않음. 대가로 운영 관리자 회원 목록은 다음 토큰 발급 전까지 404(감수)
- 권한 USER 유지(사람 결정): ADMIN은 secret 유출 시 운영 관리자 기능 전체 노출. 관리자 API 부하는 로컬 재현(`FullApiScenarioSimulation`)으로 측정
- 도메인 데이터(파티, 계획서, 게시글, 채팅방) 시딩은 이번엔 안 함(사람 결정): 운영 쓰기가 생기고 계정이 2개 이상 필요
- 부하 테스트 시나리오 검사 정리 범위를 내 프로필 1개에서 3개로 넓힘: basic-info, advanced-info도 같은 선호도 읽기를 거쳐 같은 이유로 404를 받아 주고 있었음(spec-changelog)

## 남은 후속 작업

- 운영 관리자 회원 목록 404는 다음 부하 테스트 토큰 발급(또는 엔드포인트를 잠깐 켜고 한 번 발급) 때 해소됨. 그 전까지 관리자 회원 목록을 쓸 일이 있으면 한 번 발급 필요
- 운영 가짜 계정에 소셜 계정(카카오 `loadtest-synthetic`)이 없다면 첫 발급이 닉네임 `loadtest` 중복으로 실패함(intent에서 감수). V37이 2026-10 모든 유저를 복사했으므로 있을 것으로 추정, 미확인. 확인: `SELECT * FROM user_social_account WHERE external_id='loadtest-synthetic'`
- 개발용 로그인(`DevUserAuthService`)도 이메일로 계정을 찾음(dev 프로필 전용, 이번 범위 밖)
- gate 경고 그대로: `warning: the tests took 249.5s, 2.6 times the reference of 95.2s (the median of the first 5 passing runs of these gate commands); make them faster (for example, run them in parallel), or accept the new time by adding this to .pipeline/project.yaml`
