# Spec

## 요구사항

### REQ-001 알림 설정 변경을 한 번의 조회로

- 요구사항: `NotificationPreferenceService.updateSettings` 가 카테고리가 하나 이상 오면 `findAllByUser(user)` 1회로 기존 행을 읽어 `notificationType` 기준 `associateBy`, 있는 행은 `enabled` 만 바꾸고 없는 카테고리만 모아 `saveAll` 1회. 카테고리가 없거나(null) 빈 맵이면 조회하지 않음. 응답, 기본값(true), 동시 토글 409(`UniqueConstraintConflicts` 의 `uk_unp_user_type`)는 그대로
- 수용 기준:
  - 카테고리 2개(기존 1, 신규 1) 변경 → `findAllByUser` 1회, `findByUserAndNotificationType` 0회, 기존 행 값 변경, 신규 1개만 저장
  - 기존 카테고리만 변경 → 새 행 저장 없음
  - `globalEnabled` 만 → 카테고리 조회 0회
- 수용 테스트 ID: AT-001
- 테스트: 기존 `NotificationPreferenceServiceTest` 의 `updateSettings` 세 케이스를 고침(단건 조회 stub을 `findAllByUser` stub으로, 조회 횟수와 저장 대상 검증 추가). 동작 검증은 같고 조회 방식만 바뀌므로 새 테스트 불필요. 409 경합은 기존 `UniqueConstraintConflictsDockerTest` 를 그대로 사용(dockerTest 실행)

### REQ-002 부하 테스트 계정을 발급 때마다 완전한 상태로

- 요구사항: `LoadTestTokenService.issueToken`
  - 접근 검사(기존 그대로) 뒤 `userRepository.findBySocialAccount(KAKAO, "loadtest-synthetic")` 로 조회, 이메일 조회 제거
  - 없으면 생성: `User(email = null, nickname = "loadtest", authProvider = KAKAO, externalId = "loadtest-synthetic")` + `addSocialAccount(KAKAO, "loadtest-synthetic", null)` 후 `save`(소셜 계정은 cascade). 역할은 기본 USER
  - 있든 없든 필수 선호도 맞춤: `userPreferenceRepository.findAllByUser_IdIn(listOf(user.id))` 로 가진 종류를 읽고, 필수 세 종류(GENDER `O`, AGE `TWENTY`, PERSONALITY `INTROVERTED`) 중 빠진 종류만 카탈로그에서 한 번에 읽어(`PreferenceRepository.findAllByTypeIn`, 새 메서드) `saveAll`. 빠진 것이 없으면 카탈로그 조회와 저장 없음. 카탈로그에 값이 없으면 `IllegalStateException`(가입 경로 `UserService.requirePreferences` 와 같은 취급)
  - 반복문 안 조회 없음(카탈로그 1회, 사용자 선호도 1회)
- 수용 기준:
  - 첫 발급: 계정 1개 생성, 소셜 계정(KAKAO, `loadtest-synthetic`)으로 다시 찾힘, 역할 USER, 필수 선호도 세 종류 보유 → `UserPreferenceData.from` 성공
  - 두 번째 발급: 계정과 선호도 행 수 그대로
  - 성격만 가진 기존 계정: 발급 후 성별과 나이가 채워지고 기존 성격 값은 그대로
  - `findByEmail` 호출 없음
- 수용 테스트 ID: AT-002
- 테스트:
  - 기존 `LoadTestTokenServiceTest` 를 고침: 생성자에 두 저장소 추가, "최초 1회만 계정 생성" 케이스를 `findBySocialAccount` stub으로 바꾸고 `findByEmail` 미호출 검증, 필수 선호도가 다 있으면 저장하지 않는 것과 빠진 종류만 저장하는 것을 검증. 접근 거부 세 케이스는 그대로
  - 새 `LoadTestTokenIntegrationTest`(H2, `@SpringBootTest`): 소셜 계정 cascade 저장, JPQL `findBySocialAccount`, 실제 선호도 행 수는 mock으로 증명할 수 없어 새로 만듦. 세 케이스(첫 발급, 반복 발급 행 수 유지, 성격만 있는 계정 보충)는 각자 가짜 계정 상태를 지우고 시작해 단독, 임의 순서로 통과. H2엔 선호도 카탈로그 시드가 없어 테스트가 없을 때만 넣음

### REQ-003 운영 읽기 부하 테스트의 프로필 검사

- 요구사항: `ProdFullReadScenarioSimulation` 에서 가짜 계정의 선호도를 읽는 세 검사(`GET /users/me/profile`, `GET /users/{uuid}/basic-info`, `GET /users/{uuid}/advanced-info`, 셋 다 `getPublicUserProfile` 또는 같은 선호도 읽기를 거침)를 200만 받도록, "선호도가 없어 404가 정상" 주석을 이유에 맞게 교체
- 수용 기준: 세 검사가 `status().is(200)`
- 수용 테스트 ID: AT-003
- 테스트: Gatling 시뮬레이션은 운영 대상 수동 실행이라 자동 테스트 없음. `./gradlew build` 의 gatling 소스 컴파일로 깨지지 않음만 확인

### REQ-004 관광공사 클라이언트 타임아웃

- 요구사항: `TourApiConfig.tourPlaceSource` 로 만든 클라이언트의 타임아웃 적용을 테스트로 고정. 운영 코드 변경 없음
- 수용 기준:
  - 응답을 보류하는 로컬 서버(`HeldResponseServer`)에 읽기 타임아웃 200ms 설정으로 `searchKeyword` → 서버가 요청을 받았고 `TourApiException(UNREACHABLE)`, 1초 안에 실패
  - `TourApiProperties()` 기본값: 연결 1초, 읽기 2초
- 수용 테스트 ID: AT-004
- 테스트: 새 `TourApiClientTimeoutTest`. 기존 `TourApiClientTest` 는 `MockRestServiceServer.bindTo` 가 요청 팩토리를 갈아 끼워 설정 빈의 타임아웃을 거치지 않으므로 기존 테스트로 증명 불가. `KakaoRestClientTimeoutTest` 와 같은 구조

## 확정 인터페이스

### API 시그니처·DTO

- 변경 없음(엔드포인트, 응답 동일)
- `PreferenceRepository.findAllByTypeIn(types: Collection<PreferenceType>): List<Preference>` 추가
- `LoadTestTokenService` 생성자에 `UserPreferenceRepository`, `PreferenceRepository` 추가

### DB 스키마

- 변경 없음

## 마일스톤

1. REQ-001 + 테스트
2. REQ-002 + 단위, 통합 테스트, REQ-003
3. REQ-004 테스트
4. `./gradlew build`, `dockerTest`, gate
