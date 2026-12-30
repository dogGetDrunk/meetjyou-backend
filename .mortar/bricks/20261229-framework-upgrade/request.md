# Spring Boot 3.5.16과 Tomcat 10.1.63으로 올리기

원래 요청(원문): "fable 5.2 + ultracode로 meetjyou backend의 보안 취약점, 성능 누수 지점, 컨벤션 위반을 찾은 뒤 정리해서 아티팩트로 보고해. 근본 원인을 분석하고 수정 계획 수립한 후 수정해줘"

## 시작 전에 합의한 것

- 이슈: dogGetDrunk/meetjyou-backend#417. PR 본문에 `Closes #417`
- 미션: `20261229-security-perf-convention-mission` v1
- 바꿀 곳: `gradle.properties`, `build.gradle.kts`, `chat/connection` 의 오류 처리
- 상세 근거(코드 위치, 수정 부작용, 재현 테스트)는 푸시되지 않는 로컬 폴더 `/Users/serendipity/projects/meetjyou-backend/.git/private-audit-20261229` 에 있음. 레포가 공개라 재현 방법은 intent, spec, 커밋, PR, 테스트 이름에 적지 않고 고친 뒤의 동작만 적음
- 고치기 전에 실패하는 테스트로 문제를 먼저 재현함
- DB 마이그레이션은 예정 없음. 필요해지면 사람에게 먼저 확인받음
- 공유 인터페이스는 새로 정하지 않음. `ErrorResponse` 와 `ErrorCode` 는 지금 것을 씀

### 맡은 기준

- G12: Spring Boot 3.5.16과 Tomcat 10.1.63에서 전체 테스트와 dockerTest가 기대값을 바꾸지 않고 통과함

### 지킬 것과 경계

- 2026-12-29 실행: 3.5.16과 Tomcat 10.1.63에서 컴파일 성공, 2,221건 중 4건 실패(모두 `ChatStompFrameGuardIntegrationTest` 의 연결 중복 요청). 테스트 기대값은 바꾸지 않음
- Spring #37328이 고쳐진 버전인지 확인하고, 오류 전달 방식을 바꾸는 것은 범위 밖
