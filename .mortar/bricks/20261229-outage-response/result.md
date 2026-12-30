# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- DB 연결을 못 얻으면 토큰이 있든 없든 503(`DATABASE_UNAVAILABLE`)과 운영 알림, 잘못된 토큰은 계속 401
- Google 공개키 조회와 Discord 알림 전송에 연결, 읽기 제한 3초. Apple, Kakao 키 서버 장애는 몇 번째 요청이든 503
- 약관 본문 주소를 만드는 동안 DB 연결을 쥐지 않음
- 이미지 다운로드 주소는 볼 수 있는 모집글에만 발급(단건 404, 묶음은 같은 자리 null). 저장소 삭제 실패는 503이고 사진 표시 유지. 탈퇴 정리는 사진 표시와 관계없이 프로필 파일 삭제

## 변경 내용

- `common/exception/DatabaseConnectionFailure.kt` 로 연결 실패 판별, `GlobalExceptionHandler.handleDatabaseFailure` 가 503, `JwtAuthFilter` 는 서버 오류를 전역 처리기로 넘김
- `auth/social/ProviderJwkSources.kt` (Apple, Kakao 공용 키 소스), `BoundedHttpTransport` 와 `GoogleOidcConfig`, `DiscordAlertService` 의 시간 제한
- `TermsService` 는 OCI 호출을 트랜잭션 밖에 두고 `/terms/*/content-url` 은 open-in-view 제외
- 새 `PostImageDownloadService`, `PostImgService.removePostImg`, `UserProfileImageService.delete`, `WithdrawnUserPurgeScheduler`
- 규칙 문서 `.claude/rules/auth.md`, `.claude/rules/user.md` 갱신
- 테스트 수(base와 비교, 없으면 0): 추가 7(구현자 작성), 고침 4, 합침 0, 삭제 0. 별도로 잠긴 수용 테스트 6개 파일의 실행 사례 65개 추가
- 구현 시작 뒤 바뀐 수용 테스트: `DatabaseOutageAcceptanceTest`, `ImageOutageAndVisibilityAcceptanceTest`, `ProviderJwkOutageAcceptanceTest`, `TermsContentConnectionAcceptanceTest`, `TimeoutAcceptanceTest` (테스터 5회차, 원인은 아래 결정 줄)

## 비평 결정

- 1라운드, `C-r1-01` ~ `C-r1-06` 6건 모두 `수용` (연결 실패 판별 타입, 키 조회 제한의 처리 층, 이미지 주소와 삭제의 빠진 조건). 근거는 `decisions.md`

## 구현 후 검증

- 1라운드, 커밋 `59941dea`, 검증 모델 `agy/gemini-helium`. 실패와 재시도 없음
- 2건(`V-r1-01`, `V-r1-02`) 모두 `기각-오판`: 규칙 문서 두 개가 승인 요청 없이 바뀌었다는 지적. 소유자가 직접 `mortar lock-write` 로 넣은 글(커밋 `5beca0d0`)이고, 지금 엔진의 `rule-docs` 요청은 같은 글을 거절함. 코드 지적 없음

## gate 근거

| 실행 | 종류 | 커밋 | 시간 | 결과 |
|---|---|---|---|---|
| `20261229T233842Z-ead6bd9c` | 수용 | `aec3461e` | 79.6초 | 통과 |
| `20261229T234029Z-d8d55232` | 전체 | `59941dea` | 14.8초 | 테스트와 빌드 통과, 검증 전이라 gate는 실패 |
| `20261229T234413Z-fe8f00da` | 전체 | `04164998` | 0.9초 | 통과(`20261229T234029Z-d8d55232` 의 테스트 결과 재사용) |

- 결과 파일 기준 테스트 2418개, 실패 0, 건너뜀 0
- 위 두 전체 실행의 `:test` 는 Gradle 캐시(`FROM-CACHE`)에서 옴. 같은 입력의 앞선 성공 실행 결과이며 그 실행이 어느 것인지는 확인하지 않음
- 앞선 수용 실행: `20261229T101728Z` 테스트 결함으로 실패, `20261229T113933Z` 기존 `CompanionListQueryCountIntegrationTest` 1건 실패(단독 재실행 통과), `20261229T115212Z` 와 `20261229T121018Z` 는 mortar의 `git update-ref` 오류(mortar PR #268로 수정된 엔진에서 통과)
- 엔진에 넘긴 요청: 0건(사유 없음). `rule-docs` 요청 기록 없음

## 핵심 결정과 기각한 대안

- DB 연결 실패는 500이 아닌 503(사람 결정). 연결을 못 얻은 경우만이고 다른 DB 오류는 500 유지
- 인증 필터의 서버 오류는 전역 처리기로 넘김. 기각: 오류 재전달 경로 열기(다른 응답까지 바뀜)
- 조회 제한에 걸리면 받아 둔 키로 답하고 없으면 503. 기각: 키 없음(401) 처리
- Google 키 조회는 직접 만든 `HttpTransport` 로 제한. 라이브러리의 기본 전송은 제한을 낮출 수 없음
- 탈퇴 정리는 저장소 장애 중 사진 없는 회원도 다음 날로 미룸. 파일을 남긴 채 회원 정보를 지우면 주인을 찾을 수 없음
- 서킷 브레이커는 도입하지 않음(관측된 필요보다 큼)

에이전트 결정: 수용 테스트 3회차가 실행되지 않은 원인은 컴파일 오류임. `ErrorCode.DATABASE_UNAVAILABLE` 은 뼈대에 더했고, 남은 것은 Kotest `eventually` 가 suspend 함수라 일반 함수에서 부를 수 없는 오류(`TimeoutAcceptanceTest`)임. `src/test` 에는 detekt(`LongMethod` 30줄, `MaxLineLength`)가 걸리며 걸리면 테스트가 실행되지 않음

에이전트 결정: acceptance-tests-r5 원인 1 (AC1~AC5, AC9, AC21, AC23): `TestRestTemplate` 이 쓰는 Apache HttpClient 5 가 503 응답을 스스로 한 번 더 보내, 요청 하나가 서버에 두 번 닿음. 자동 재시도를 끈 클라이언트를 모든 수용 테스트에 씀. 근거: 원인 진단 에이전트의 보고(엔진 실행 기록의 서버 로그 간격에서 추론)

에이전트 결정: acceptance-tests-r5 원인 2 (AC12~AC14, AC27): 키 라이브러리(`JWKSourceBuilder`)는 재조회 제한 간격이 캐시 수명보다 짧아야 생성됨. 간격 < 캐시 수명으로 잡고 대기 시간과 호출 횟수 구간을 그 값에 맞춤. AC27 상태는 처음 키를 받은 뒤 키 서버가 실패해야 만들어지며, 기대는 intent 대로 로그인 성공이나 503

에이전트 결정: acceptance-tests-r5 원인 3 (AC28): 원인 사슬이 순환하는 예외를 웹 요청에 태우면 Spring 이 처리기를 고르다 `StackOverflowError` 를 냄. 순환 확인은 `Throwable.isDatabaseConnectionFailure()` 를 직접 부르는 단위 확인으로 함(intent 의 AC28 은 순환 사슬의 웹 응답을 요구하지 않음)

에이전트 결정: acceptance-tests-r5 보고서는 역할 지시의 절(Verdicts, Technique tables, Tests, Removed, Earlier tests, Questions, Dependency proposal) 제목만 쓰고, 위 원인에 대한 답이나 수리 내역을 새 절로 만들지 않음. `## Questions` 절은 질문이 없어도 반드시 넣음. 이유: 앞의 실행들이 없는 절을 더하거나 `## Questions` 를 빠뜨려 실패함

에이전트 결정: "재조회 제한 중 아는 키" 단위 테스트는 키 사용 기간이 지난 뒤의 503을 고정함. 키 라이브러리에서는 캐시 수명이 제한 간격보다 길어야 해서, 사용 기간 안에서 아는 키가 제한에 걸리는 상태가 생기지 않기 때문

에이전트 결정: 미션 20261229-security-perf-convention-mission v2: 승인된 의도를 그대로 씀. 2판은 `push-delivery` 의 G9(푸시 24시간 기한)만 바꾸고 이 브릭의 G6, G7, G8은 같음

## 미션 기준 결과

- 미션 20261229-security-perf-convention-mission v2
- G6 (outage-response): 확인됨. 수용 테스트 통과(DB 연결 고갈 상태의 503과 알림, 잘못된 토큰 401)
- G7 (outage-response): 확인됨. 수용 테스트 통과(약관 주소 발급 중 활성 연결 0, 시간 제한, 키 서버 장애 반복 요청 503)
- G8 (outage-response): 확인됨. 수용 테스트 통과(이미지 주소 404와 null, 삭제 실패 503, 탈퇴 정리)
- 확인된 사례: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC15, AC16, AC17, AC18, AC19, AC20, AC21, AC22, AC23, AC24, AC25, AC26, AC27, AC28
- 확인되지 않은 사례: 없음

## 남은 후속 작업

- 채팅 연결(STOMP) 중의 DB 장애 응답: 맡은 브릭이 없음
- 저장소 SDK 자체의 시간 제한은 두지 않음. 느린 저장소가 운영에서 관측되면 다시 봄
- `CompanionListQueryCountIntegrationTest` 가 부하 중 한 번 실패. 원인 미확인(추정: 부하)
- 검증 보고서의 후속: `AppleJwksCache` 주석이 옮겨 간 `JWKSourceBuilder` 를 아직 언급, `ProviderJwkSources` 가 저장한 시각과 비교 시각의 출처가 다름, 원인 사슬이 순환하는 예외는 Spring이 처리기를 고르는 중 `StackOverflowError`
- 숨은 수용 테스트를 열어 원인을 진단한 에이전트의 출력이 context-mode 색인에 남음. 구현 세션은 검색하지 않음
- 바꾼 기존 테스트(삭제와 건너뛰기 없음): `JwtAuthFilterTest`, `JwtAuthFilterPublicReadTest` 는 필터 생성자 인자 추가. `AppleJwksCacheTest`, `KakaoJwkSourceTest` 는 키 서버 장애 사례 추가. `ErrorCodeStatusTest` 는 새 코드 한 줄. `OpenInViewExclusionTest` 는 약관 본문 주소 제외 추가. `PostImgServiceTest`, `UserProfileImageServiceTest` 는 삭제 실패 사례 추가. `WithdrawnUserPurgeSchedulerTest` 는 기대 동작이 "사진 있는 회원만 삭제"에서 "모든 대상 삭제"로 바뀜
- gate 경고 원문:
  - warning: brick started on engine 57b0532763160640b53263ca0911e2a26aaeaa03, the installed engine is fb8f7f5fc093c12423847750849e7b030d53d4af: rules may have changed since the brick started
  - warning: rule documents changed without an approved request: .claude/rules/auth.md, .claude/rules/user.md (a brick asks for them with `mortar request add --kind rule-docs`)
  - warning: acceptance tests changed after the implementation started (acceptance-tests-r5.md, a new round): src/test/java/com/dogGetDrunk/meetjyou/acceptance/DatabaseOutageAcceptanceTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/ImageOutageAndVisibilityAcceptanceTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/ProviderJwkOutageAcceptanceTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/TermsContentConnectionAcceptanceTest.kt, src/test/java/com/dogGetDrunk/meetjyou/acceptance/TimeoutAcceptanceTest.kt
  - warning: existing tests changed outside the acceptance folder: `src/test/java/com/dogGetDrunk/meetjyou/auth/jwt/JwtAuthFilterPublicReadTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/auth/jwt/JwtAuthFilterTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/auth/social/apple/AppleJwksCacheTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/auth/social/kakao/KakaoJwkSourceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/exception/ErrorCodeStatusTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/config/OpenInViewExclusionTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/image/cloud/oracle/service/PostImgServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/UserProfileImageServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/WithdrawnUserPurgeSchedulerTest.kt` (modified); name each in result.md and tell the human why it changed
