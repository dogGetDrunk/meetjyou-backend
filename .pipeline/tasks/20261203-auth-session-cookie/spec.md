# Spec

## 요구사항

### REQ-001

- 요구사항: 엔드포인트별 JSESSIONID 발급 여부(실측 근거)와 원인 코드 위치, 프론트 공유 문구를 `result.md` 에 기록
- 수용 기준: 실측 표(쿠키 미전송, 전송 각각), 원인 위치(`UserAuthController`, `SocialAccountController` 의 `HttpSession` 파라미터, 각 verifier의 nonce 필수 검사), 프론트 공유 문구 포함
- 수용 테스트 ID: AT-001
- 테스트: 문서 요구사항이라 자동 테스트 없음. 실측은 일회용 RANDOM_PORT probe 테스트로 수행 후 삭제(코드에 남기지 않음, intent가 코드 변경 제외)

### REQ-002

- 요구사항: `.claude/rules/auth.md` 에 JSESSIONID 발급 조건과 클라이언트 쿠키 요구를 기록
- 수용 기준: 기존 nonce Open issue 옆에 발급 조건(쿠키 없는 nonce, login, registration, 연결 요청)과 "클라이언트가 nonce 응답의 쿠키를 돌려보내야 idToken 로그인 성공" 기록
- 수용 테스트 ID: AT-002
- 테스트: 문서 변경, 기존 테스트 그대로(`./gradlew test` gate로 회귀 없음 확인)

## 확정 인터페이스

### API 시그니처·DTO

- 변경 없음

### DB 스키마

- 변경 없음

## 마일스톤

1. auth.md 수정과 result.md 작성
2. base 병합, gate, PR, 머지
