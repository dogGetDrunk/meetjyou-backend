# Intent

> 메인 설계 에이전트가 사람과 대화로 작성.
> 승인 기록은 `approval.json`(`agent-pipeline approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 프론트 문의: 서버가 응답마다 새 JSESSIONID를 내려준다
- 실측(RANDOM_PORT): 쿠키 없이 호출한 `auth/nonce`, `auth/login`(그리고 같은 구조인 `auth/registration`, 소셜 계정 연결)만 발급, 쿠키를 돌려보내면 미발급, 그 외 API는 발급 없음

## 근본 원인과 구조적 선택지

- 근본 원인: 소셜 로그인 nonce를 서버 메모리 `HttpSession` 에 저장하는 구조. 컨트롤러의 `HttpSession` 파라미터가 세션을 생성하며, 이 쿠키는 idToken nonce 검증에 필수

## 의도

- 코드는 바꾸지 않고, 확인 결과와 클라이언트 요구사항(nonce 응답의 쿠키를 login, registration, 연결 요청에 돌려보낼 것)을 기록하고 프론트에 공유할 글을 남김

## 포함 범위

- `result.md` 에 실측 결과, 원인, 프론트 공유 문구
- `.claude/rules/auth.md` 에 JSESSIONID 발급 조건과 클라이언트 쿠키 요구 한 줄 추가

## 제외 범위

- nonce 저장 방식 변경(서명 nonce, 공유 저장소): 앱 API 계약 변경 필요, scale-out 시점에 auth.md 기존 Open issue로 처리
- 노션 보드 상태 변경과 프론트 실제 전달(사람이 수행)

## 성공 기준

- `result.md` 에 엔드포인트별 발급 여부(실측 근거 포함)와 원인 코드 위치 기록
- `auth.md` 에 발급 조건과 클라이언트 요구 기록
- `./gradlew test` 통과(gate)

## 요청 원문과 다른 점

- 없음(요청의 "수정이 필요 없으면 결과만 기록" 분기)

## 작업 크기

S — 문서만 변경

## 출처

- 노션 태스크: https://app.notion.com/p/42256d9a97d981e481c3fd8f43146ffe
- GitHub 이슈: 없음
