# Spec

## 요구사항

### REQ-001 로그인 계열 요청 제한

- 요구사항: `AuthRateLimitFilter` 가 요청 문자열의 일치가 아니라 컨트롤러 매핑과 같은 방식으로 대상을 고르고(`RequestPath.parse(requestURI, contextPath)` 의 애플리케이션 내부 경로를 `PathPatternParser.defaultInstance` 패턴으로 매칭, 끝 슬래시는 MVC처럼 다른 경로), 한도는 `IP + 매칭된 패턴` 으로 셈. 필터는 지금처럼 `JwtAuthFilter` 앞에 있어 로그인하지 않은 요청도 셈. `POST /api/v1/users/me/social-accounts` 를 분당 5회 대상에 추가(같은 경로의 GET, 하위 경로의 DELETE는 대상 아님). 기존 6개 경로와 한도는 그대로이며 메서드를 가리지 않음
- 수용 기준: AC1~AC5
- 수용 테스트 ID: AT-001~AT-005
- 테스트(기존 테스트와 방법): `AuthRateLimitFilterTest`, `XffTrustBoundaryTest` 는 그대로 통과해야 함. AC2, AC3, AC4는 새 테스트(기존 테스트는 연결 경로와 실제 처리 경로를 실행하지 않음). AC1은 `AuthRateLimitFilterTest` 가 일부 경로만 확인하므로 새 테스트가 6개 경로의 한도를 모두 확인. AC5(시간이 지나면 다시 받음)는 지금의 `Refill.greedy` 를 바꾸지 않으며 새 테스트가 nonce 경로로 확인

### REQ-002 정렬 허용 목록

- 요구사항: `Pageable` 을 받는 컨트롤러 파라미터마다 받을 정렬 이름 묶음을 애너테이션으로 선언하고, `HandlerInterceptor` 가 요청에 `sort` 가 있을 때 조회 전에 검사함. 해석은 Spring Data의 `SortHandlerMethodArgumentResolver` 를 그대로 씀. 빈 조각은 지금처럼 무시함. 묶음에 없는 이름이나 `ignorecase` 는 `InvalidInputException(value = "sort")` → 400 `INVALID_INPUT_VALUE`, `values=["sort"]`. 애너테이션이 없는 `Pageable` 파라미터는 모든 클라이언트 정렬을 거절함(기본 거절). `sort` 가 없으면 검사하지 않아 서버 기본 정렬의 결함은 지금처럼 500
- 이름 묶음: intent의 "포함 범위" 표 그대로. 옛 파티 이름은 `party.` 접두 여부까지 표를 따름(`/parties`, `/parties/plan/{uuid}`, `/admin/companions`, `/admin/plans/{uuid}/companions` 는 접두 없음, 나머지는 `party.` 접두). `views`, `deadline` 은 `GET /posts` 에만 있고, 함께 보낼 수 없는 규칙은 `NamedPostSort` 가 지금처럼 처리
- 수용 기준: AC6~AC13
- 수용 테스트 ID: AT-006~AT-013
- 테스트(기존 테스트와 방법): `SortParameterIntegrationTest`, `LegacyPartySortTest`, `GlobalExceptionHandlerTest`(AC13), 정렬 수용 테스트들은 그대로 통과. AC9, AC11은 새 테스트(기존 테스트는 거절해야 하는 실제 칸 이름을 보내지 않음). AC6, AC8(20개 목록 × 허용 이름 × 오름차순과 내림차순이 200), AC10, AC12도 새 테스트가 목록 전체를 돌며 확인하고, 순서의 동일성은 기존 정렬 테스트가 맡음. AC7은 기존 라운지 정렬 테스트와 새 테스트의 `createdAt,DESC`

### REQ-003 목록 크기 상한

- 요구사항: `application.yml` 에 `spring.data.web.pageable.max-page-size: 100`. 테스트 설정(`src/test/resources/application-test.yml`, 새 `src/dockerTest/resources/application-test.yml`)은 2000으로 덮어 기존 수용 테스트를 고치지 않음. `dockerTest` 소스 세트는 `src/test/resources` 를 포함하지 않으므로 새 파일은 이 키 하나만 두며 가리는 설정이 없음. 운영 값은 `application.yml` 기본 문서에 둠
- 수용 기준: AC14~AC17
- 수용 테스트 ID: AT-014~AT-017
- 테스트(기존 테스트와 방법): 새 테스트(상한을 실행하는 테스트가 없음). 운영 동작을 확인하는 테스트는 `@SpringBootTest(properties = ["spring.data.web.pageable.max-page-size=100"])` 로 지정하고, 별도 케이스 하나가 `application.yml` 기본 문서의 값이 100이고 다른 문서와 프로필 파일(시크릿 파일 제외)에 같은 키가 없음을 확인함. AC16도 새 테스트. AC17은 기존 테스트 그대로

## 확정 인터페이스

### API 시그니처·DTO

- HTTP 형식 변경 없음. 오류 응답은 `ErrorResponse(INVALID_INPUT_VALUE, "sort")`, 제한 초과는 `RATE_LIMIT_EXCEEDED`(429)
- 설정 속성: `spring.data.web.pageable.max-page-size`(운영 100, 테스트 설정 2000)
- 새 공개 타입은 테스트가 쓰지 않음. 테스트는 HTTP 요청으로만 확인함

### DB 스키마

변경 없음

## 구현 파일

- `common/filter/AuthRateLimitFilter.kt`
- `common/web/SortableBy.kt`(애너테이션과 이름 묶음 enum), `common/web/SortAllowlistInterceptor.kt`(등록은 `config/SortAllowlistConfig.kt`)
- 컨트롤러 7개(`post`, `plan`, `notice`, `notificationcenter`, `user/UserController.kt`, `companion/PartyController.kt`, `companion/CompanionAdminController.kt`)의 파라미터에 애너테이션
- `application.yml`, 두 테스트 설정 파일

## 마일스톤

1. 요청 제한 2. 정렬 허용 목록 3. 목록 상한
