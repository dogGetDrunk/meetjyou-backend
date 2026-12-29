# 결과

## 결과 요약

로그인 계열 요청 제한이 같은 처리로 가는 모든 요청과 소셜 계정 연결에 걸리고, 목록 20개는 정해 둔 정렬 이름만 받으며, 한 번에 100건까지만 답함. 수용 테스트와 전체 빌드는 통과했고, Docker가 필요한 `dockerTest` 는 PR의 CI가 실행함.

## 변경 내용

- 요청 제한: 요청 문자열을 그대로 비교하던 것을 컨트롤러 매핑과 같은 경로 패턴 비교로 바꾸고, 패턴별로 셈. `POST /api/v1/users/me/social-accounts` 를 IP당 분당 5회로 추가(목록 조회와 연결 해제는 대상 아님)
- 정렬: 목록 파라미터마다 받을 이름 묶음을 선언하고(`common/web/SortableBy.kt`), 조회 전에 검사(`common/web/SortAllowlistInterceptor.kt`). 선언이 없는 목록 파라미터는 클라이언트 정렬을 모두 거절. 나머지 이름과 `ignorecase` 는 400 `INVALID_INPUT_VALUE`
- 목록 크기: `spring.data.web.pageable.max-page-size: 100`. 테스트 설정(`src/test`, `src/dockerTest`)만 2000
- DB 마이그레이션, API 형식 변경 없음
- 테스트 수(base와 비교): 추가 46, 고침 3, 합침 0, 삭제 0
- 잠긴 수용 테스트: 44개(파일 5개)
- 구현 시작 뒤에 바뀐 수용 테스트: 없음

## 비평 결정

다른 회사 모델의 비평 1회, 7건. 5건 반영, 2건 기각(사실과 다름).

- 반영: 경로 해석 방법 명시, 필터가 인증보다 앞이라는 것, `dockerTest` 설정 파일이 다른 설정을 가리지 않는 것, 운영 값 100의 확인 방법, 기준별 테스트 대응
- 기각: 빈 정렬 조각이 오류를 가린다는 지적(`@SortDefault`, `@Qualifier` 를 쓰는 곳이 없음), 컨트롤러가 빠졌다는 지적(목록 파라미터 20개가 모두 적은 7개 파일에 있음)

## 구현 후 검증

- 1라운드, 커밋 `d7322a0`, 결과 `No defects found.`, 실행 실패와 재시도 없음
- 수용 테스트 작성 3회: 첫 두 벌은 고치기 전 코드의 확인에서 `tests-need-repair` 로 거부되어 테스터가 다시 씀
- 수용 테스트 실행: 3번 `gate-failed` 뒤 통과. 원인은 순서대로 줄 길이 검사, 컴파일 오류, 기존 테스트 하나가 새 연결 제한에 걸림. 모두 고침

## gate 근거

- 최종: `20261229T063503Z-971fedce`(2026-12-29T06:35:03Z, 1.5초, 커밋 `26d4fa8`), 아래 실행의 통과를 재사용
- 재사용한 실행: `20261229T063139Z-dc82a092`(2026-12-29T06:31:39Z, 49.5초, 커밋 `d7322a0`). 이 실행의 `test` 는 Gradle 캐시에서 복원됨
- 테스트를 실제로 실행한 것: 수용 테스트 실행 `20261229T055153Z-ff198f24`(2026-12-29T05:51:53Z, 2363초, 커밋 `d58258b`)
- 테스트 보고서: 2,267건, 실패 0, 건너뜀 0
- 밖에 맡긴 작업: 0건(사유 없음)

## 핵심 결정과 기각한 대안

- 목록마다 받을 정렬 이름을 선언하고 기본은 거절. 문제가 된 이름만 막기는 칸이 늘 때마다 다시 고쳐야 해서, 정렬을 enum 파라미터로 바꾸기는 앱의 `sort=createdAt,DESC` 가 깨져서 기각
- 검사는 컨트롤러 호출 전 한 곳에서. 컨트롤러마다 검사를 쓰면 새 목록이 빠뜨릴 수 있어 기각
- 검사할 정렬은 Spring Data의 파서로 해석해, 검사한 것과 실제 정렬이 같게 함

에이전트 결정:

- 빈 뼈대 필요 없음: 확정 인터페이스에 새 공개 타입이 없고 테스트는 HTTP 요청과 설정 값으로만 확인해, 새 코드 없이 로드됨
- `SocialAuthConnectionIntegrationTest` 는 케이스마다 다른 클라이언트 IP로 소셜 계정을 연결하게 고침. 같은 IP에서 1분에 6번 연결해 새 한도에 걸리며, 확인하는 내용은 그대로임

## 남은 후속 작업

- gate 경고(그대로 옮김): `warning: existing tests changed outside the acceptance folder: `src/test/java/com/dogGetDrunk/meetjyou/common/filter/AuthRateLimitFilterTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/SocialAuthConnectionIntegrationTest.kt` (modified); name each in result.md and tell the human why it changed`
  - `AuthRateLimitFilterTest`: 소셜 계정 연결(POST)은 5회까지, 목록 조회(GET)는 제한 없음, 두 경우를 더함
  - `SocialAuthConnectionIntegrationTest`: 케이스마다 다른 IP를 쓰게 함. 확인 항목은 같음
- 검증의 Follow-ups(원문): "The five committed acceptance test files match `logs/acceptance-tests-r1.md` in every case, input, and assertion, with only compilation, line-length, and helper-extraction adjustments (`object : SocialVerifier` in `AuthRateLimitHttpAcceptanceTest.kt` because `SocialVerifier` is not a `fun interface`, `FilterHarness` in `AuthRateLimitFilterAcceptanceTest.kt`, `SortListCatalog`/seed helpers in `SortAllowlistAcceptanceTest.kt`, and line wrapping in `PageSizeLimitAcceptanceTest.kt` and `ServerDefaultSortErrorAcceptanceTest.kt`)."
- 검증의 Follow-ups(원문): "`SortAllowlistAcceptanceTest.kt` checks exact UUID lists for `GET /posts` (AC7, AC10) and `GET /notices` (AC8) without a scoping filter; it is isolated today by its `@MockBean` `discordAlertService` context, but would become sensitive if another test sharing that context seeded posts or notices."
- `dockerTest`(MySQL 정렬 테스트와 큰 목록 테스트 포함)는 로컬에 Docker가 없어 PR의 CI에서 실행
- 관리자 목록에 관리자가 아닌 사용자가 허용되지 않은 정렬을 보내면 403이 아니라 400(정렬 검사가 권한 검사보다 먼저). 허용된 정렬이나 정렬 없이는 지금처럼 403
- 규칙 문서 반영(convention-checks 브릭 몫): 새 목록 파라미터에는 `@SortableBy` 를 선언해야 클라이언트 정렬을 받음

## 미션 기준 결과

- 미션 20261229-security-perf-convention-mission v1 (머지 전 확인 때 2판. 2판은 푸시 발송 기준만 바꿔 이 브릭의 기준은 같음)
- G3 (전부): 확인됨. 6개 경로의 한도, 같은 처리로 가는 요청의 합산, 소셜 계정 연결 6번째 429, 다른 경로와 IP는 영향 없음, 시간이 지나면 다시 받음을 수용 테스트로 실행
- G4 (전부): 확인됨. 목록 20개의 허용 이름은 200, 그 밖의 이름과 형식 오류는 400, 서버가 정한 정렬의 결함은 500과 알림임을 수용 테스트로 실행
- G5 (전부): 확인됨. 운영 값 100에서 101건 이상 요청은 100건으로 줄고 다음 페이지에 나머지가 나옴을 수용 테스트로 실행
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16
- 확인되지 않은 사례: AC17 (500건 이상을 받는 기존 수용 테스트 중 `dockerTest` 쪽은 로컬에 Docker가 없어 PR의 CI에서 실행)
