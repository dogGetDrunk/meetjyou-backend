# DB와 외부 서비스가 멈췄을 때의 응답 바로잡기

원래 요청(원문): "fable 5.2 + ultracode로 meetjyou backend의 보안 취약점, 성능 누수 지점, 컨벤션 위반을 찾은 뒤 정리해서 아티팩트로 보고해. 근본 원인을 분석하고 수정 계획 수립한 후 수정해줘"

## 시작 전에 합의한 것

- 이슈: dogGetDrunk/meetjyou-backend#414. PR 본문에 `Closes #414`
- 미션: `20261229-security-perf-convention-mission` v1
- 바꿀 곳: `auth/jwt`, `auth/social`, `config/SecurityConfig.kt`, `config/GoogleOidcConfig.kt`, `config/OpenInViewConfig.kt`, `terms`, `image`, `cloud/oracle`, `user/UserProfileImageService.kt`, `user/WithdrawnUserPurgeScheduler.kt`, `common/discord`, `.claude/rules/auth.md`
- 상세 근거(코드 위치, 수정 부작용, 재현 테스트)는 푸시되지 않는 로컬 폴더 `/Users/serendipity/projects/meetjyou-backend/.git/private-audit-20261229` 에 있음. 레포가 공개라 재현 방법은 intent, spec, 커밋, PR, 테스트 이름에 적지 않고 고친 뒤의 동작만 적음
- 고치기 전에 실패하는 테스트로 문제를 먼저 재현함
- DB 마이그레이션은 예정 없음. 필요해지면 사람에게 먼저 확인받음
- 공유 인터페이스는 새로 정하지 않음. `ErrorResponse` 와 `ErrorCode` 는 지금 것을 씀

### 맡은 기준

- G6: DB 연결을 못 얻으면 토큰이 있든 없든 5xx이고 운영 알림이 감. 잘못된 토큰은 계속 401
- G7: 약관 본문 주소를 만드는 동안 DB 연결을 쥐지 않음. Google 공개키 조회와 운영 알림 전송에 시간 제한이 있음. 소셜 제공자의 키 서버 장애는 몇 번째 요청이든 503
- G8: 볼 수 있는 모집글에만 이미지 주소를 발급함. 단건은 404, 묶음은 같은 자리에 null. 비공개 글, 이미지를 지운 글, 옛 파티 업로드는 지금과 같음. 저장소가 이미지를 지우지 못하면 503이고 사진 표시를 유지함. 탈퇴 정리는 사진 표시와 관계없이 프로필 파일을 지움

### 지킬 것과 경계

- `OpenInViewConfig` 의 제외 목록은 `OpenInViewExclusionTest` 가 고정함
- 다운로드 주소 발급에서 거르는 조건은 숨김뿐. 비공개 글은 계속 발급
- 새 실행기를 Spring 빈으로 만들면 채팅 채널 배선과 기본 실행기가 바뀜
- `UserController.kt` 의 목록은 request-limits 몫
