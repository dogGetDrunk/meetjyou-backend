# 요청 제한, 정렬 허용 목록, 목록 최대 100건

원래 요청(원문): "fable 5.2 + ultracode로 meetjyou backend의 보안 취약점, 성능 누수 지점, 컨벤션 위반을 찾은 뒤 정리해서 아티팩트로 보고해. 근본 원인을 분석하고 수정 계획 수립한 후 수정해줘"

## 시작 전에 합의한 것

- 이슈: dogGetDrunk/meetjyou-backend#413. PR 본문에 `Closes #413`
- 미션: `20261229-security-perf-convention-mission` v1
- 바꿀 곳: 정렬을 받는 목록의 컨트롤러와 정렬 번역기(`post`, `companion`, `plan`, `notice`, `notificationcenter`, `user/UserController.kt`), `common/filter`, `common/exception/GlobalExceptionHandler.kt`, `application.yml`
- 상세 근거(코드 위치, 수정 부작용, 재현 테스트)는 푸시되지 않는 로컬 폴더 `/Users/serendipity/projects/meetjyou-backend/.git/private-audit-20261229` 에 있음. 레포가 공개라 재현 방법은 intent, spec, 커밋, PR, 테스트 이름에 적지 않고 고친 뒤의 동작만 적음
- 고치기 전에 실패하는 테스트로 문제를 먼저 재현함
- DB 마이그레이션은 예정 없음. 필요해지면 사람에게 먼저 확인받음
- 공유 인터페이스는 새로 정하지 않음. `ErrorResponse` 와 `ErrorCode` 는 지금 것을 씀

### 맡은 기준

- G3: 로그인 계열 요청 제한이 같은 경로로 처리되는 모든 요청과 소셜 계정 연결에 걸림
- G4: 클라이언트 정렬을 받는 모든 목록에서 허용 목록의 정렬만 받고 나머지와 형식 오류는 400. 허용 목록은 기존 테스트가 고정한 이름과 각 목록의 기본 정렬이고 그 결과는 지금과 같음. 서버가 정한 정렬의 결함은 계속 500
- G5: 목록 한 번에 최대 100건. 그보다 큰 요청은 100건으로 줄여 답함

### 지킬 것과 경계

- 두 앱의 가장 큰 목록 크기는 100건, 모집글 정렬은 작성일 내림차순
- 500건 이상을 받는 기존 수용 테스트는 고치지 않고 테스트 설정에서만 상한을 풂
- `user` 패키지에서는 `UserController.kt` 의 목록만 바꿈. 이미지와 탈퇴 정리는 outage-response 몫
