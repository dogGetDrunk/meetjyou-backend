# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- "응답마다 새 JSESSIONID" 는 사실이 아님: 쿠키 없이 호출한 소셜 로그인 nonce 관련 4개 API만 발급
- 이 쿠키는 부작용이 아니라 현재 로그인 흐름의 필수 요소(idToken nonce 검증)
- 코드 변경 없음, 발급 조건과 클라이언트 요구를 `.claude/rules/auth.md` 에 기록

## 확인 내용

### 실측 (2026-12-03, `@SpringBootTest(RANDOM_PORT)` 일회용 probe 테스트, 실행 후 삭제)

| 요청 | 쿠키 안 보냄 | 쿠키 보냄 |
|---|---|---|
| `POST /api/v1/auth/nonce` | 200, 매번 새 `JSESSIONID` | 200, 미발급 |
| `POST /api/v1/auth/login` | 401, 새 `JSESSIONID` | 401, 미발급 |
| `POST /api/v1/auth/registration`(빈 body) | 400, 미발급(검증 실패로 컨트롤러 진입 전) | - |
| `POST /api/v1/auth/refresh` | 401, 미발급 | - |
| `GET /api/v1/notices` | 200, 미발급 | - |
| `GET /api/v1/users/me`(토큰 없음) | 401, 미발급 | - |

- 쿠키 속성: `Path=/; HttpOnly`
- `registration` 정상 body와 소셜 계정 연결(`POST /api/v1/users/me/social-accounts`)은 같은 `HttpSession` 파라미터 구조라 login과 같은 동작(코드로 확인, 실측 안 함)

### 원인

- `SecurityConfig` 의 `SessionCreationPolicy.STATELESS` 는 Spring Security가 세션을 만들지 않는다는 뜻일 뿐, 컨트롤러가 만드는 세션은 막지 않음
- `UserAuthController`(`register`, `generateNonce`, `login`)와 `SocialAccountController.link` 의 `HttpSession` 파라미터가 세션을 생성(없으면 새로 생성) → nonce를 `SESSION_SOCIAL_NONCE` 속성에 저장, 사용 후 속성만 제거(세션은 유지)
- `KakaoVerifier.kt:56`, `GoogleVerifier.kt:57`, `AppleVerifier.kt:52`: nonce가 없거나 다르면 `NONCE_MISMATCH` 로 거부 → 클라이언트가 nonce 응답의 쿠키를 다음 요청에 돌려보내야 idToken 로그인 성공(Kakao access token 경로는 nonce 미검사)
- 쿠키 없는 nonce 호출마다 서버 메모리 세션이 생기지만 `AuthRateLimitFilter` 가 `auth/nonce` 를 IP당 10회로 제한

### 프론트 공유 문구

> 서버가 모든 응답에 JSESSIONID를 주는 건 아니고, 소셜 로그인용 4개 API(`auth/nonce`, `auth/login`, `auth/registration`, `users/me/social-accounts` 연결)에서 요청에 쿠키가 없을 때만 새로 발급합니다. 이 쿠키에 nonce가 묶여 있어서, `auth/nonce` 응답의 JSESSIONID를 이어지는 login/registration/연결 요청에 그대로 보내야 idToken 검증이 통과합니다. 지금 앱이 정상 동작하므로 이미 쿠키를 돌려보내고 있는 상태이고, 앱 쪽 변경은 필요 없습니다. 다른 API는 쿠키가 필요 없습니다.

## 변경 내용

- `.claude/rules/auth.md`: nonce 세션 쿠키 발급 조건과 클라이언트 쿠키 요구 한 줄 추가
- 코드 변경 없음
- 테스트 수(base와 비교, 없으면 0): 추가 0, 고침 0, 합침 0, 삭제 0

## 비평 결정

- S 태스크, 비평 생략(선택)

## 구현 후 검증

- S 태스크, 생략(선택). 코드 변경 없음

## gate 근거

- 실행 ID `20261203T135249Z-b2670504`, 2026-12-03T13:52:49Z 시작, 7.4초, 커밋 `f554af280e5c46065aac662b159184efe05a05a8`, tests passed(exit 0), gate exit 0
- base `origin/main` `ca038cd` 포함 확인
- 테스트 소스 입력이 base와 같아 Gradle `:test` 가 build cache에서 복원됨(`FROM-CACHE`)

## 핵심 결정과 기각한 대안

- 결정: 코드 변경 없이 결과 기록과 프론트 공유(요청의 "수정이 필요 없으면 결과만 기록" 분기, 사람 승인)
- 기각: 서버 서명 nonce를 body로 주고받는 stateless 방식. 쿠키 제거와 다중 인스턴스 대응이 되는 깔끔한 구조지만 앱 API 계약 변경(프론트 동시 수정과 배포 순서 조율)이 필요하고, 현재 장애와 scale-out 계획이 없어 보류
- 기각: 공유 저장소(DB 등)에 nonce 저장. 같은 이유로 scale-out 시점에 처리(auth.md 기존 Open issue)

## 남은 후속 작업

- 사람: 위 프론트 공유 문구를 프론트에 전달, 노션 작업 254 상태 갱신
- scale-out 전: nonce를 세션에서 공유 저장소나 서명 nonce로 이전(auth.md Open issue)
